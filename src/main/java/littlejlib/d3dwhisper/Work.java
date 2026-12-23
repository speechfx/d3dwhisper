package littlejlib.d3dwhisper;

import j2n.*;

/** The jobs that the pool shares out. What they work on is set here before each job, as the threads cannot be handed objects. */
final class Work {
	static final int LOAD = 0, STRIP = 1, PREPARE = 2, HEAD = 3, GATE = 4, SPREAD = 5, SUB1 = 6, SUB2 = 7, FLAT = 8, MEL = 9, ONE = 10, PLACES = 11;
	static final int STRIP_WIDTH = 32, ROOM = 1 << 22, ALONE = 1_000_000;
	static final String[] NAMES = { "load", "products", "before products", "attention", "gates", "convolution", "subsampling 1", "subsampling 2", "flat", "mel", "decoder products", "places" };
	static final long[] nanos = new long[NAMES.length]; static final int[] rounds = new int[NAMES.length];
	static int kind;
	static Grid grid; static int type, first, count; static Address source; static boolean woven;
	/** Rows of floats that go into a product, and the results. */
	static Address x, y; static int rows, stride;
	/** For PREPARE: x += factor * y first; the layer's last norm over x; then the norm before the product into a copy; SiLU or ReLU. */
	static Address added, lastWeight, lastBias, weight, bias; static float factor; static int activation;
	static Address small, scales, totals; static int smallRoom, scaleRoom;
	private static Address scratch = Win.none(); private static int scratchRoom;
	private Work() {}

	static Address scratch(int me) { return scratch.add((long) me * ROOM); }
	static void start(int threads) { Pool.start(threads); if (scratchRoom < Pool.threads) { scratchRoom = Pool.threads; scratch = Win.room((long) ROOM * Pool.threads); } }

	static void run(int kind, int i, int me) {
		switch (kind) {
			case LOAD -> { for (int r = i * 32; r < Math.min(count, i * 32 + 32); r++) grid.load(type, source, r, first + r, woven, scratch(me)); }
			case STRIP -> strip(i, scratch(me));
			case PREPARE -> prepare(i, scratch(me));
			case MEL -> CpuMel.job(i, scratch(me));
			case SUB1, SUB2, FLAT -> CpuSubsampling.job(kind, i, scratch(me));
			case HEAD, GATE, SPREAD, PLACES -> CpuEncoder.job(kind, i, scratch(me));
			case ONE -> grid.one(small, scales.getFloat(), y, i * STRIP_WIDTH, Math.min(grid.out, (i + 1) * STRIP_WIDTH), scratch(me));
			default -> { }
		}
	}

	private static void strip(int i, Address sums) {
		int from = i * STRIP_WIDTH, to = Math.min(grid.out, from + STRIP_WIDTH), in = grid.in;
		for (int r = 0; r < rows; r += 4) {
			var tile = small.add((long) r * in); int height = Math.min(4, rows - r);
			for (int o = from; o < to; o++) {
				Dots.bytes(grid.numbers.add((long) o * in), tile, in, sums);
				float s = grid.scales.add(o * 4).getFloat(), b = grid.bias.add(o * 4).getFloat(); var at = y.add(((long) r * stride + o) * 4);
				for (int k = 0; k < height; k++) at.add((long) k * stride * 4).putFloat(Math.fma((sums.add(k * 4).getInt() - 64 * totals.add((r + k) * 4).getInt()) * s, scales.add((r + k) * 4).getFloat(), b));
			}
		}
	}
	/** Four rows on their way into a product: what was left to do with them, and then woven as whole numbers. */
	private static void prepare(int i, Address room) {
		int in = grid.in, r = i * 4;
		for (int k = 0; k < 4; k++) {
			var to = small.add((long) r * in + k * 32);
			if (r + k >= rows) { for (int n = 0; n < in; n += 32) for (int c = 0; c < 32; c += 4) to.add(n * 4 + c).putInt(0); continue; }
			var row = x.add((long) (r + k) * in * 4);
			if (added.toLong() != 0) Vec.add(row, added.add((long) (r + k) * in * 4), factor, in);
			if (lastWeight.toLong() != 0) Vec.norm(row, row, lastWeight, lastBias, in);
			if (weight.toLong() != 0) { Vec.norm(row, room, weight, bias, in); row = room; }
			if (activation == Linear.SILU) Vec.silu(row, in); else if (activation == Linear.RELU) Vec.relu(row, in);
			var s = 127 / Math.max(1e-30f, Vec.most(row, in)); totals.add((r + k) * 4).putInt(Vec.bytes(row, s, to, in)); scales.add((r + k) * 4).putFloat(1 / s);
		}
	}

	private static void reserve(int rows, int in) {
		int all = (rows + 3) / 4 * 4;
		if (all * in > smallRoom) { if (smallRoom > 0) Win.free(small); smallRoom = all * in * 5 / 4; small = Win.room(smallRoom * 2L); }
		if (all > scaleRoom) { if (scaleRoom > 0) { Win.free(scales); Win.free(totals); } scaleRoom = all * 5 / 4; scales = Win.room(scaleRoom * 4L); totals = Win.room(scaleRoom * 4L); }
	}
	/** What is added to the rows before the next product, and the norm that ends a layer; both hold for one product only. */
	static void before(Address add, float f, Address w, Address b) { added = add; factor = f; lastWeight = w; lastBias = b; }
	/** y = x * grid, for many rows. The rows of x are changed as asked for with before(..), the norm goes into a copy. */
	static void product(Grid g, Address from, int count, int act, Address w, Address b, Address to, int width) {
		reserve(count, g.in); grid = g; x = from; rows = count; activation = act; weight = w; bias = b;
		Pool.run(PREPARE, (count + 3) / 4); before(Win.none(), 0, Win.none(), Win.none());
		if (g.out == 0) return;
		y = to; stride = width; Pool.run(STRIP, (g.out + STRIP_WIDTH - 1) / STRIP_WIDTH);
	}
	/** y = x * grid for one row; the grid is woven. */
	static void single(Grid g, Address from, Address to) {
		reserve(4, Math.max(g.in, 1024)); var s = Vec.scale(from, g.in); Vec.small(from, s, small, 16, g.in); scales.putFloat(s == 0 ? 0 : 1 / s);
		grid = g; y = to; int jobs = (g.out + STRIP_WIDTH - 1) / STRIP_WIDTH;
		if ((long) g.in * g.out > ALONE) Pool.run(ONE, jobs); else for (int i = 0; i < jobs; i++) run(ONE, i, 0);
	}
}
