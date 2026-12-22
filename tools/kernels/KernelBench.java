package littlejlib.d3dwhisper;

import j2n.*;

/** Times shapes of the matrix shader on made-up numbers. */
public class KernelBench {
	static final int IN = 1024, OUT = 4096, TURNS = 12;
	static Buf w, scale, x, half, y;
	static Address numbers;

	static void one(String name, String code, int size, int rowsPerGroup, int rows) {
		Shaders.made[0] = Gpu.shader(code, size).toLong(); Profile.millis[0] = 0; Profile.calls[0] = 0; Profile.read(); var best = 1e9;
		for (int t = 0; t < TURNS; t++) {
			Gpu.in(w); Gpu.in(x); Gpu.in(null); Gpu.in(scale); Gpu.out(y); Gpu.arg(rows); Gpu.arg(IN / 4); Gpu.arg(OUT / 4); Gpu.arg(OUT / 4);
			var before = Profile.millis[0]; Gpu.run(0, (rows + rowsPerGroup - 1) / rowsPerGroup, (OUT / 4 + 15) / 16, 1); Profile.read();
			if (t > 1) best = Math.min(best, Profile.millis[0] - before);
		}
		Win.print("  " + name + " " + (long) (2.0 * rows * IN * OUT / best / 1e6) + " GFLOPS");
	}
	public static void main(String[] args) {
		Gpu.open(null); long count = (long) IN * OUT; numbers = Win.room(count * 4);
		for (long i = 0; i < count; i += 4) numbers.add(i).putInt((int) (i * 2654435761L >> 7) & 0x3F3F3F3F);
		w = Gpu.fixed(Gpu.SNORM4, count, numbers); half = Gpu.fixed(Gpu.HALF4, 1024L * IN * 2, numbers);
		for (long i = 0; i < count; i++) numbers.add(i * 4).putFloat(0.5f);
		scale = Gpu.fixed(Gpu.FLOAT4, count / 8, numbers); x = Gpu.room4(1024L * IN / 4); Gpu.upload(x, numbers, 0, 1024L * IN * 4); y = Gpu.room4(1024L * OUT / 4);
		Profile.start();
		for (var rows : new int[] { 128, 96, 128, 32, 768 }) {
			Win.print(rows + " rows:");
			one("Rows", Hlsl_KRows.CODE, Hlsl_KRows.SIZE, 32, rows);
			one("Panel16", Hlsl_KPanel16.CODE, Hlsl_KPanel16.SIZE, 32, rows);
			one("Panel8", Hlsl_KPanel8.CODE, Hlsl_KPanel8.SIZE, 32, rows);
			one("Panel8b", Hlsl_KPanel8b.CODE, Hlsl_KPanel8b.SIZE, 16, rows);
			one("Panel4", Hlsl_KPanel4.CODE, Hlsl_KPanel4.SIZE, 16, rows);
			Win.print("\n");
		}
	}
}
