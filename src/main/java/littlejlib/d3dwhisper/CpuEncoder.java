package littlejlib.d3dwhisper;

import j2n.*;

/** Parakeet's encoder on the processor. Same steps as Encoder; what follows a product is done on the way into the next one, while the rows are at hand. */
final class CpuEncoder {
	private static final int GROUP = 4;
	static int dim, heads, head, kernel, feedForward; private static CpuBlock[] blocks; private static Grid projection; private static float factor;
	static Address result = Win.none(); private static Address x = Win.none(), wide = Win.none(), qkv = Win.none(), mixed = Win.none(), y = Win.none(), gated = Win.none();
	private static int room, positions, valid, frames; private static CpuBlock now;
	private CpuEncoder() {}

	static void load(Gguf file, Weights w) {
		var p = "parakeet.encoder."; dim = file.integer(p + "d_model"); heads = file.integer(p + "n_heads"); head = dim / heads; kernel = file.integer(p + "conv_kernel"); feedForward = file.integer(p + "ff_dim"); factor = (float) (1 / Math.sqrt(head));
		if (file.values.containsKey(p + "xscaling") && file.number(p + "xscaling") != 0) throw new IllegalArgumentException("this Parakeet model scales its input, which is not supported yet");
		CpuSubsampling.load(file, w); blocks = new CpuBlock[file.integer(p + "n_layers")];
		for (int i = 0; i < blocks.length; i++) blocks[i] = new CpuBlock(file, w, "encoder.layers." + i + ".", dim, kernel);
		projection = Grid.of(file, false, "joint.enc");
	}
	private static Address again(Address old, long numbers) { Win.free(old); return Win.room(numbers * 4); }
	private static void reserve(int need) {
		if (need <= room) return;
		room = Math.max((need + 63) / 64 * 64, room * 5 / 4); long r = room + 4;
		x = again(x, r * dim); wide = again(wide, r * Math.max(feedForward, 2 * dim)); qkv = again(qkv, r * 3 * dim); mixed = again(mixed, r * dim); y = again(y, r * dim); gated = again(gated, r * dim); result = again(result, r * projection.out);
		positions = room; int rows = 2 * positions - 1; var table = Encoder.distances(positions, dim); var floats = Win.room((rows + 4L) * dim * 4); var none = Win.none();
		for (var b : blocks) {
			Win.free(b.places); Win.free(b.placeScales); b.places = Win.room((long) rows * dim * 2); b.placeScales = Win.room((long) rows * heads * 4);
			Work.product(b.position, table, rows, Linear.NONE, none, none, floats, dim); now = b; mixedPlaces = floats; Pool.run(Work.PLACES, rows);
		}
		Win.free(table); Win.free(floats);
	}
	private static Address mixedPlaces = Win.none();

	/** Leaves the frames, projected for the joint network, in result. */
	static int run(Address picture, int melFrames) {
		frames = Encoder.frames(melFrames); valid = Encoder.frames(melFrames - 1); reserve(frames); CpuSubsampling.run(picture, melFrames, valid, x); var none = Win.none();
		for (var b : blocks) {
			now = b;
			Work.product(b.up1, x, frames, Linear.NONE, b.weight1, b.bias1, wide, feedForward); Work.product(b.down1, wide, frames, Linear.SILU, none, none, y, dim);
			Work.before(y, 0.5f, none, none); Work.product(b.qkv, x, frames, Linear.NONE, b.weightA, b.biasA, qkv, 3 * dim); Pool.run(Work.HEAD, heads); Work.product(b.attended, mixed, frames, Linear.NONE, none, none, y, dim);
			Work.before(y, 1, none, none); Work.product(b.spread, x, frames, Linear.NONE, b.weightC, b.biasC, wide, 2 * dim); Pool.run(Work.GATE, (frames + GROUP - 1) / GROUP); Pool.run(Work.SPREAD, (frames + GROUP - 1) / GROUP); Work.product(b.joined, mixed, frames, Linear.NONE, none, none, y, dim);
			Work.before(y, 1, none, none); Work.product(b.up2, x, frames, Linear.NONE, b.weight2, b.bias2, wide, feedForward); Work.product(b.down2, wide, frames, Linear.SILU, none, none, y, dim);
			Work.before(y, 0.5f, b.weightEnd, b.biasEnd);
		}
		Work.product(projection, x, frames, Linear.NONE, none, none, result, projection.out); return frames;
	}

	static void job(int kind, int i, Address s) {
		if (kind == Work.HEAD) { attend(i, s); return; }
		if (kind == Work.PLACES) {
			for (int h = 0; h < heads; h++) { var from = mixedPlaces.add(((long) i * dim + h * head) * 4); var f = Vec.scale(from, head); Vec.small(from, f, now.places.add(((long) i * dim + h * head) * 2), 16, head); now.placeScales.add((i * heads + h) * 4).putFloat(f == 0 ? 0 : 1 / f); }
			return;
		}
		for (int t = i * GROUP; t < Math.min(frames, (i + 1) * GROUP); t++) if (kind == Work.GATE) gate(wide.add((long) t * dim * 8), gated.add((long) t * dim * 4)); else spread(t, mixed.add((long) t * dim * 4));
	}
	private static void gate(Address from, Address to) { int n = dim * 4; for (int c = 0; c < n; c += 4) to.add(c).putFloat(from.add(c).getFloat() / (1 + Vec.exp(-from.add(n + c).getFloat()))); }
	private static void spread(int t, Address to) {
		int n = dim * 4; for (int c = 0; c < n; c += 4) to.add(c).putFloat(0);
		for (int k = 0; k < kernel; k++) {
			int at = t + k - kernel / 2; if (at < 0 || at >= valid) continue; Address from = gated.add((long) at * n), w = now.taps.add((long) k * n);
			for (int c = 0; c < n; c += 4) to.add(c).putFloat(Math.fma(from.add(c).getFloat(), w.add(c).getFloat(), to.add(c).getFloat()));
		}
		Address scale = now.scale, shift = now.shift; for (int c = 0; c < n; c += 4) to.add(c).putFloat(Math.fma(to.add(c).getFloat(), scale.add(c).getFloat(), shift.add(c).getFloat()));
		Vec.silu(to, dim);
	}

	/** One head for all frames: four questions at a time against all keys and all distances. */
	private static void attend(int h, Address s) {
		int n = head, line = (valid + 31) / 16 * 16; Address sums = s, row = s.add(64), scaleU = s.add(2048), scaleV = s.add(2064), tileU = s.add(4096), tileV = tileU.add(n * 8), score = tileV.add(n * 8), keyScales = score.add(line * 16), keys = keyScales.add(line * 4);
		for (int k = 0; k < valid; k++) { var from = qkv.add(((long) k * 3 * dim + dim + h * n) * 4); var f = Vec.scale(from, n); Vec.small(from, f, keys.add((long) k * n * 2), 16, n); keyScales.add(k * 4).putFloat(f == 0 ? 0 : 1 / f); }
		for (int q = 0; q < frames; q += 4) {
			for (int j = 0; j < 4; j++) { weave(q + j, h, now.u, row, tileU.add(j * 32), scaleU.add(j * 4)); weave(q + j, h, now.v, row, tileV.add(j * 32), scaleV.add(j * 4)); }
			for (int k = 0; k < valid; k++) {
				Dots.four(keys.add((long) k * n * 2), tileU, n, sums); var f = keyScales.add(k * 4).getFloat() * factor;
				for (int j = 0; j < 4; j++) score.add((j * line + k) * 4).putFloat(sums.add(j * 4).getInt() * scaleU.add(j * 4).getFloat() * f);
			}
			for (int d = -q - 3; d < valid - q; d++) {
				long place = positions - 1 + d; if (place < 0) continue; Dots.four(now.places.add((place * dim + h * n) * 2), tileV, n, sums); var f = now.placeScales.add((place * heads + h) * 4).getFloat() * factor;
				for (int j = 0; j < 4; j++) { int k = q + j + d; if (k < 0 || k >= valid) continue; var at = score.add((j * line + k) * 4); at.putFloat(at.getFloat() + sums.add(j * 4).getInt() * scaleV.add(j * 4).getFloat() * f); }
			}
			for (int j = 0; j < 4 && q + j < frames; j++) {
				var to = mixed.add(((long) (q + j) * dim + h * n) * 4); for (int c = 0; c < n * 4; c += 4) to.add(c).putFloat(0);
				if (q + j < valid) { var p = score.add(j * line * 4); Vec.softmax(p, valid); mix(p, qkv.add((2L * dim + h * n) * 4), to, n * 4); }
			}
		}
	}
	private static void weave(int q, int h, Address bias, Address row, Address to, Address scale) {
		int n = head; if (q >= valid) { Vec.none(to, 64, n); scale.putFloat(0); return; }
		Address from = qkv.add(((long) q * 3 * dim + h * n) * 4), b = bias.add(h * n * 4); for (int c = 0; c < n * 4; c += 4) row.add(c).putFloat(from.add(c).getFloat() + b.add(c).getFloat());
		var f = Vec.scale(row, n); Vec.small(row, f, to, 64, n); scale.putFloat(f == 0 ? 0 : 1 / f);
	}
	private static void mix(Address p, Address values, Address to, int n) {
		long step = 12L * dim; int k = 0;
		for (; k + 4 <= valid; k += 4) {
			float a = p.add(k * 4).getFloat(), b = p.add(k * 4 + 4).getFloat(), c = p.add(k * 4 + 8).getFloat(), d = p.add(k * 4 + 12).getFloat(); Address w = values.add(k * step), x = w.add(step), y = x.add(step), z = y.add(step);
			for (int i = 0; i < n; i += 4) to.add(i).putFloat(Math.fma(a, w.add(i).getFloat(), Math.fma(b, x.add(i).getFloat(), Math.fma(c, y.add(i).getFloat(), Math.fma(d, z.add(i).getFloat(), to.add(i).getFloat())))));
		}
		for (; k < valid; k++) Vec.add(to, values.add(k * step), p.add(k * 4).getFloat(), n / 4);
	}
}
