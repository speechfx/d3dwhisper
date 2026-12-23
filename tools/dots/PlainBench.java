package dots;

import j2n.*;

/** The same sums as a plain Java loop, which LLVM turns into vector code: j2llvm only. */
public class PlainBench {
	@Import(name = "VirtualAlloc") static native Address allocate(Address at, long size, int how, int access);
	@Import(name = "CreateThread") static native Address thread(Address security, long stack, Start start, Address given, int flags, Address id);
	@Import(name = "WaitForSingleObject") static native int join(Address handle, int millis);
	static abstract class Start extends Function { abstract int call(Address given); }

	static final int IN = 1024, OUT = 4096, ROWS = 120, CHUNK = 256, STRIP = 32;
	static Address w, x, y; static int threads;
	static Address room(long size) { return allocate(Address.fromLong(0), size, 0x3000, 4); }

	/** Six rows of x with one row of w; whole numbers, so that LLVM may add in any order. */
	static void six(Address w, Address x, long step, int n, Address out) {
		float f0 = 0, f1 = 0, f2 = 0, f3 = 0, f4 = 0, f5 = 0;
		Address x0 = x, x1 = x.add(step), x2 = x.add(2 * step), x3 = x.add(3 * step), x4 = x.add(4 * step), x5 = x.add(5 * step);
		for (long at = 0; at < n; at += CHUNK) {
			int s0 = 0, s1 = 0, s2 = 0, s3 = 0, s4 = 0, s5 = 0;
			for (long k = at; k < at + CHUNK; k++) {
				int v = w.add(k * 2).getShort();
				s0 += v * x0.add(k * 2).getShort(); s1 += v * x1.add(k * 2).getShort(); s2 += v * x2.add(k * 2).getShort();
				s3 += v * x3.add(k * 2).getShort(); s4 += v * x4.add(k * 2).getShort(); s5 += v * x5.add(k * 2).getShort();
			}
			f0 += s0; f1 += s1; f2 += s2; f3 += s3; f4 += s4; f5 += s5;
		}
		out.putFloat(f0); out.add(OUT * 4).putFloat(f1); out.add(OUT * 8).putFloat(f2); out.add(OUT * 12).putFloat(f3); out.add(OUT * 16).putFloat(f4); out.add(OUT * 20).putFloat(f5);
	}
	static int work(Address given) {
		int me = given.toInt(), from = OUT / threads * me, to = me == threads - 1 ? OUT : from + OUT / threads;
		for (int o = from; o < to; o += STRIP) for (int r = 0; r < ROWS; r += 6) for (int i = o; i < Math.min(to, o + STRIP); i++)
			six(w.add((long) i * IN * 2), x.add((long) r * IN * 2), IN * 2, IN, y.add(((long) r * OUT + i) * 4));
		return 0;
	}
	public static void main(String[] args) {
		w = room(2L * IN * OUT); x = room(2L * IN * (ROWS + 6)); y = room(4L * OUT * (ROWS + 6)); var handles = room(64 * 8);
		for (long i = 0; i < (long) IN * OUT; i++) w.add(i * 2).putShort((short) (i * 7919 % 4095 - 2047));
		for (long i = 0; i < (long) IN * ROWS; i++) x.add(i * 2).putShort((short) (i * 104729 % 8191 - 4095));
		for (int n : new int[] { 1, 4, 8, 8, 16, 1 }) {
			threads = n; long best = Long.MAX_VALUE;
			for (int turn = 0; turn < 8; turn++) {
				long t = System.nanoTime();
				for (int i = 1; i < n; i++) handles.add(i * 8).putAddress(thread(Address.fromLong(0), 0, Function.get(Start.class, PlainBench.class, "work"), Address.fromInt(i), 0, Address.fromLong(0)));
				work(Address.fromInt(0)); for (int i = 1; i < n; i++) join(handles.add(i * 8).getAddress(), -1);
				best = Math.min(best, System.nanoTime() - t);
			}
			// one number against a slow sum
			long slow = 0; int r = 77, o = 4001; for (int k = 0; k < IN; k++) slow += w.add(((long) o * IN + k) * 2).getShort() * (long) x.add(((long) r * IN + k) * 2).getShort();
			System.out.println(n + " threads: " + (long) IN * OUT * ROWS / best + " thousand million products a second, right: " + (Math.abs(y.add(((long) r * OUT + o) * 4).getFloat() - slow) <= Math.abs(slow) * 1e-5 + 64));
		}
	}
}
