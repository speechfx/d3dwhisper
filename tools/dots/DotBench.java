package dots;

import j2n.*;

/** The 16-bit kernel of j2asm in a program of j2llvm, on several threads. It times only the sums of whole numbers. */
public class DotBench {
	@Import(name = "VirtualAlloc") static native Address allocate(Address at, long size, int how, int access);
	@Import(name = "CreateThread") static native Address thread(Address security, long stack, Start start, Address given, int flags, Address id);
	@Import(name = "WaitForSingleObject") static native int join(Address handle, int millis);
	static abstract class Start extends Function { abstract int call(Address given); }

	static final int IN = 1024, OUT = 4096, ROWS = 120, STRIP = 32;
	static Address w, x, y; static int threads;
	static Address room(long size) { return allocate(Address.fromLong(0), size, 0x3000, 4); }

	@Import(name = "VirtualProtect") static native int protect(Address at, long size, int access, Address old);
	static abstract class Dots extends Function { abstract void call(Address w, Address x, long n, long m, Address sums); }
	static Address code;
	static void load() { code = room(4096); var s = Asm_Dots.CODE; for (int i = 0; i < s.length(); i++) code.add(i * 2).putChar(s.charAt(i)); protect(code, 4096, 0x20, code.add(4000)); }

	static int work(Address given) {
		int me = given.toInt(), from = OUT / threads * me, to = me == threads - 1 ? OUT : from + OUT / threads;
		var dots = (Dots) (Object) code; var sums = room(4096);
		for (int o = from; o < to; o += STRIP) for (int r = 0; r < ROWS; r += 4) for (int i = o; i < Math.min(to, o + STRIP); i++) {
			dots.call(w.add((long) i * IN * 2), x.add((long) r * IN * 2), IN, 4 * IN, sums);
			var at = y.add(((long) r * OUT + i) * 4); at.putFloat(sums.getInt()); at.add(OUT * 4).putFloat(sums.add(4).getInt()); at.add(OUT * 8).putFloat(sums.add(8).getInt()); at.add(OUT * 12).putFloat(sums.add(12).getInt());
		}
		return 0;
	}
	/** Where number k of row r lies when four rows are woven together, 16 numbers at a time. */
	static int woven(int r, int k) { return r / 4 * 4 * IN + k / 16 * 64 + r % 4 * 16 + k % 16; }

	public static void main(String[] args) {
		load(); w = room(2L * IN * OUT); x = room(2L * IN * (ROWS + 6)); y = room(4L * OUT * (ROWS + 6)); var handles = room(64 * 8);
		for (long i = 0; i < (long) IN * OUT; i++) w.add(i * 2).putShort((short) (i * 7919 % 2047 - 1023));
		for (int i = 0; i < IN * ROWS; i++) x.add(woven(i / IN, i % IN) * 2L).putShort((short) (i * 104729L % 4095 - 2047));
		for (int n : new int[] { 1, 4, 8, 8, 16, 1 }) {
			threads = n; long best = Long.MAX_VALUE;
			for (int turn = 0; turn < 8; turn++) {
				long t = System.nanoTime();
				for (int i = 1; i < n; i++) handles.add(i * 8).putAddress(thread(Address.fromLong(0), 0, Function.get(Start.class, DotBench.class, "work"), Address.fromInt(i), 0, Address.fromLong(0)));
				work(Address.fromInt(0)); for (int i = 1; i < n; i++) join(handles.add(i * 8).getAddress(), -1);
				best = Math.min(best, System.nanoTime() - t);
			}
			// one number against a slow sum
			long slow = 0; int r = 77, o = 4001; for (int k = 0; k < IN; k++) slow += w.add(((long) o * IN + k) * 2).getShort() * (long) x.add(woven(r, k) * 2L).getShort();
			System.out.println(n + " threads: " + (long) IN * OUT * ROWS / best + " thousand million products a second, right: " + (Math.abs(y.add(((long) r * OUT + o) * 4).getFloat() - slow) <= Math.abs(slow) * 1e-5 + 64));
		}
	}
}
