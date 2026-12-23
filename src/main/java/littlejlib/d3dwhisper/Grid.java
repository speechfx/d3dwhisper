package littlejlib.d3dwhisper;

import j2n.*;

/** A matrix for the processor: rows of whole numbers, each row with what to multiply its sums by. Rows for many inputs are bytes, woven rows for a single input have 16 bits. */
final class Grid {
	int in, out; Address numbers, scales, bias;

	/** From the rows of one or more tensors. Woven rows are for a single input, plain ones for many. */
	static Grid of(Gguf file, boolean woven, String... names) {
		var r = new Grid(); var first = file.tensor(names[0] + (file.tensors.containsKey(names[0] + ".weight") ? ".weight" : "")); r.in = (int) (first.columns == 1 ? first.inner : first.columns);
		for (var n : names) r.out += (int) (tensor(file, n).count / r.in);
		if (r.in % 32 != 0) throw new IllegalArgumentException(names[0] + " has rows of " + r.in);
		int room = (r.out + 3) / 4 * 4; r.numbers = Win.room((long) room * r.in * (woven ? 2 : 1)); r.scales = Win.room(room * 4L); r.bias = Win.room((room + 8) * 4L); int at = 0;
		for (var n : names) {
			var t = tensor(file, n); int rows = (int) (t.count / r.in);
			Work.grid = r; Work.type = t.type; Work.source = t.data; Work.first = at; Work.count = rows; Work.woven = woven; Pool.run(Work.LOAD, (rows + 31) / 32);
			var b = file.tensors.get(n + ".bias"); if (b != null) Quant.floats(b.type, b.data, r.bias.add(at * 4), b.count); at += rows;
		}
		return r;
	}
	private static Gguf.Tensor tensor(Gguf file, String n) { return file.tensor(file.tensors.containsKey(n + ".weight") ? n + ".weight" : n); }

	void load(int type, Address source, int row, int to, boolean woven, Address room) {
		Quant.floats(type, source.add(Quant.bytes(type, (long) row * in)), room, in); var s = woven ? Vec.scale(room, in) : 63 / Math.max(1e-30f, Vec.most(room, in));
		scales.add(to * 4).putFloat(s == 0 ? 0 : 1 / s);
		if (woven) Vec.small(room, s, numbers.add(((long) (to / 4) * 4 * in + to % 4 * 16) * 2), 64, in); else Vec.weights(room, s, numbers.add((long) to * in), in);
	}
	/** All outputs for one row x, which is given in whole numbers, from the output first on. For woven rows. */
	void one(Address x, float scale, Address y, int first, int last, Address sums) {
		for (int o = first; o < last; o += 4) {
			Dots.four(x, numbers.add((long) o * in * 2), in, sums);
			for (int i = 0; i < 4; i++) y.add((o + i) * 4).putFloat(sums.add(i * 4).getInt() * scale * scales.add((o + i) * 4).getFloat() + bias.add((o + i) * 4).getFloat());
		}
	}
}
