package littlejlib.d3dwhisper;

import j2n.*;

/** Brings tensors from the file to the card, in the form the shaders read. The card itself unpacks and orders the large ones. */
final class Weights {
	static final int GROUPS = 65535;
	final Gguf file;
	/** The bytes of a tensor on the card, before they are unpacked. */
	private Buf raw;

	Weights(Gguf file) { this.file = file; }
	void done() { if (raw != null) raw.free(); raw = null; }

	boolean has(String name) { return file.tensors.containsKey(name); }

	/** A matrix made of the rows of one or more tensors, with their biases when they have any. */
	Linear linear(String... names) { return linear(true, true, names); }
	/** A matrix in rows as in the file and never in 8 bits, for shaders that read it their own way. */
	Linear exact(String name) { return linear(false, false, name); }

	private Linear linear(boolean paneled, boolean small, String... names) {
		var first = file.tensor(names[0] + ".weight"); var r = new Linear(); var rows = 0L; var biased = false;
		for (var n : names) { rows += rows(n); biased |= has(n + ".bias"); }
		r.in4 = (int) columns(first) / 4; r.out4 = (int) (rows + 3) / 4; var room = paneled ? (rows + 63) / 64 * 64 : r.out4 * 4L;
		small &= first.type > Quant.F16 && r.in4 % 8 == 0;
		r.weight = small ? Gpu.blank(Gpu.SNORM4, Gpu.SNORM4, room * r.in4 * 4) : Gpu.blank(Gpu.HALF4, Gpu.HALF4, room * r.in4 * 8);
		if (small) r.scale = Gpu.blank(Gpu.FLOAT4, Gpu.FLOAT, room * r.in4 / 2);
		var at = 0L; for (var n : names) { unpack(file.tensor(n + ".weight"), r.weight, r.scale, r.in4, at, paneled); at += rows(n); }
		if (biased) r.bias = floats(rows, names, ".bias");
		return r;
	}
	/** A pointwise convolution's kernel is 1 wide, so its first dimension is not the input. */
	private static long columns(Gguf.Tensor t) { return t.columns == 1 ? t.inner : t.columns; }
	private long rows(String name) { var t = file.tensor(name + ".weight"); return t.count / columns(t); }

	private void unpack(Gguf.Tensor t, Buf to, Buf scale, int in4, long row, boolean paneled) {
		var bytes = Quant.bytes(t.type, t.count);
		if (raw == null || raw.bytes < bytes + 8) { if (raw != null) raw.free(); raw = Gpu.blank(Gpu.WHOLE, Gpu.WHOLE, (bytes + 11) / 4 * 4); }
		Gpu.upload(raw, t.data, 0, bytes);
		int groups = (int) ((t.count + 2047) / 2048), across = Math.min(groups, GROUPS);
		Gpu.in(raw); Gpu.out(to); if (scale != null) Gpu.out(scale);
		Gpu.arg(t.type); Gpu.arg(in4); Gpu.arg((int) row); Gpu.arg((int) (t.count / 4)); Gpu.arg(paneled ? 1 : 0); Gpu.arg(across);
		Gpu.run(scale == null ? Shaders.UNPACK_HALF : Shaders.UNPACK_BYTE, across, (groups + across - 1) / across, 1);
	}

	/** A convolution of width 3 as a matrix over three neighbours, [out][time][in] from [out][in][time]. */
	Linear convolution(String name) {
		var t = file.tensor(name + ".weight"); if (t.columns != 3) throw new IllegalArgumentException(name + " is not 3 wide");
		int out = (int) file.tensor(name + ".bias").count, in = (int) (t.count / 3 / out); var from = host(name + ".weight"); var to = Win.room(t.count * 4); long row = 3L * in;
		for (int o = 0; o < out; o++) for (int c = 0; c < in; c++) for (int k = 0; k < 3; k++) to.add((o * row + k * in + c) * 4).putFloat(from.add((o * row + c * 3 + k) * 4).getFloat());
		t.type = Quant.F32; t.columns = row; t.data = to; var r = linear(name); Win.free(from); Win.free(to); return r;
	}

	/** Rows of 16-bit floats as in the file, from a tensor by its whole name. */
	Buf matrix(String name) {
		var t = file.tensor(name); var r = Gpu.blank(Gpu.HALF4, Gpu.HALF4, t.count * 2); unpack(t, r, null, (int) t.columns / 4, 0, false); return r;
	}
	Buf half(String name) { return matrix(name + ".weight"); }

	/** Vectors one after another as floats, filled up with zeros to a multiple of four. */
	private Buf floats(long count, String[] names, String end) {
		var padded = (count + 3) / 4 * 4; var to = Win.room(padded * 4); var at = 0L;
		for (var n : names) {
			// of several matrices one may have no bias
			if (!has(n + end)) { at += rows(n); continue; }
			var t = file.tensor(n + end); Quant.floats(t.type, t.data, to.add(at * 4), t.count); at += t.count;
		}
		var r = Gpu.fixed(Gpu.FLOAT4, padded * 4, to); Win.free(to); return r;
	}
	Buf vector(String name) { return floats(file.tensor(name).count, new String[] { name }, ""); }
	/** The sum of two vectors. */
	Buf sum(String a, String b) {
		var p = host(a); var q = host(b); var n = file.tensor(a).count;
		for (long i = 0; i < n; i++) p.add(i * 4).putFloat(p.add(i * 4).getFloat() + q.add(i * 4).getFloat());
		var r = Gpu.fixed(Gpu.FLOAT4, n * 4, p); Win.free(p); Win.free(q); return r;
	}

	/** A tensor's numbers on this side, to be freed by the caller. */
	Address host(String name) { var t = file.tensor(name); var p = Win.room(t.count * 4); Quant.floats(t.type, t.data, p, t.count); return p; }

	/** Depthwise kernels [channel][tap] turned to [tap][channel]. */
	Buf taps(String name, int channels) {
		var t = file.tensor(name); var kernel = (int) (t.count / channels); var from = host(name); var to = Win.room(t.count * 4);
		for (int c = 0; c < channels; c++) for (int k = 0; k < kernel; k++) to.add((k * channels + c) * 4).putFloat(from.add((c * kernel + k) * 4).getFloat());
		var r = Gpu.fixed(Gpu.FLOAT4, t.count * 4, to); Win.free(from); Win.free(to); return r;
	}
}
