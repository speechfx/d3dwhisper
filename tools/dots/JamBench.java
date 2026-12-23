import module java.base;
import com.qxotic.jam.JAM;

/** The matrix product of jam, the kernels of jinfer, in the same size: java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp jinfer-cli-0.4.1.jar JamBench.java */
public class JamBench {
	public static void main(String[] a) {
		int m = 4096, k = 1024, n = 120; var arena = Arena.ofShared(); var random = new Random(1);
		for (var p : JAM.providers()) for (int type : new int[] { 8, 12 }) for (int width : new int[] { 1, 8, 8, 1 }) {
			long bytes = type == 8 ? (long) m * k / 32 * 34 : (long) m * k / 256 * 144;
			var w = arena.allocate(bytes, 64); for (long i = 0; i < bytes; i++) w.set(ValueLayout.JAVA_BYTE, i, (byte) (random.nextInt() & 0x3b));
			var x = arena.allocate(4L * k * n, 64); for (long i = 0; i < (long) k * n; i++) x.setAtIndex(ValueLayout.JAVA_FLOAT, i, random.nextFloat() - .5f);
			var y = arena.allocate(4L * m * n, 64); var pool = com.qxotic.jinfer.Parallel.of(width);
			var jam = p.create(width == 1 ? JAM.Parallel.INLINE : new JAM.Parallel() { public void run(int jobs, Job body) { pool.run(jobs, body::run); } public int width() { return width; } });
			long best = Long.MAX_VALUE; int status = 0; var until = System.nanoTime() + 1_500_000_000L;
			while (System.nanoTime() < until) { var t = System.nanoTime(); status = jam.mm(w, x, y, type, m, n, k); best = Math.min(best, System.nanoTime() - t); }
			System.out.println(p.id() + " " + (type == 8 ? "Q8_0" : "Q4_K") + " " + width + " threads: " + (long) m * k * n / best + " thousand million products a second" + (status != 0 ? " status " + status : ""));
			pool.close();
		}
	}
}
