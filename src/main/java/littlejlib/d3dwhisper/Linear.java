package littlejlib.d3dwhisper;

/** A matrix on the card: out = in * weight + bias. */
final class Linear {
	static final int NONE = 0, RELU = 1, SILU = 2, GELU = 3;
	/** How much of the input is worked on at a time, so that it stays in the card's cache. */
	static int CACHED = 1 << 20;
	Buf weight, scale, bias;
	int in4, out4;

	/** Rows of x to rows of y; with a factor the result is added to y, times the factor. */
	void run(Buf x, Buf y, int rows, int activation, float factor) { run(x, y, rows, 0, activation, factor); }
	void run(Buf x, Buf y, int rows, int yOffset, int activation, float factor) {
		Gpu.in(weight); Gpu.in(x); Gpu.in(bias); Gpu.in(scale); Gpu.out(y);
		Gpu.arg(rows); Gpu.arg(in4); Gpu.arg(out4); Gpu.arg(out4); Gpu.arg(yOffset); Gpu.arg(activation); Gpu.arg(factor); Gpu.arg(bias == null ? 0 : 1);
		int groups = (rows + 15) / 16, across = Math.min(groups, Math.max(1, CACHED / (in4 * 16 * 16)));
		Gpu.arg(across); Gpu.run(scale == null ? Shaders.MM : Shaders.MM_Q8, across, (out4 + 15) / 16, (groups + across - 1) / across);
	}
	/** The first row of x to a row of y that begins at the offset. */
	void row(Buf x, Buf y, int offset, int activation, float factor) {
		Gpu.in(weight); Gpu.in(x); Gpu.in(bias); Gpu.in(scale); Gpu.out(y);
		Gpu.arg(in4); Gpu.arg(out4); Gpu.arg(offset); Gpu.arg(activation); Gpu.arg(factor); Gpu.arg(bias == null ? 0 : 1); Gpu.run(scale == null ? Shaders.ROW : Shaders.ROW_Q8, (out4 + 15) / 16, 1, 1);
	}
}
