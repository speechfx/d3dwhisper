package littlejlib.d3dwhisper;

import j2n.*;

/** The machine code of tools/CompileKernels.java: four sums of products of whole numbers at once. */
final class Dots {
	@Import(name = "VirtualProtect") static native int protect(Address at, long size, int access, Address old);
	static abstract class Four extends Function { abstract void call(Address one, Address woven, long n, long m, Address sums); }
	static Address code, bytes; private static boolean ready;
	private Dots() {}
	static void load() {
		if (ready) return; ready = true;
		code = ready(Asm_Dots.CODE); bytes = ready(Asm_Bytes.CODE);
		// on the JVM j2n 0.1 fails when two threads are the first to call through the same class, so both are called once here
		four(code, code, 0, Win.scratch()); bytes(code, code, 0, Win.scratch());
	}
	private static Address ready(String s) {
		var p = Win.room(4096); for (int i = 0; i < s.length(); i++) p.add(i * 2).putChar(s.charAt(i));
		protect(p, 4096, 0x20, Win.scratch()); return p;
	}
	/** Rows of 16-bit numbers. */
	static void four(Address one, Address woven, int n, Address sums) { ((Four) (Object) code).call(one, woven, n, 4L * n, sums); }
	/** Rows of bytes; one holds weights with 64 for 0. */
	static void bytes(Address one, Address woven, int n, Address sums) { ((Four) (Object) bytes).call(one, woven, n, 4L * n, sums); }
}
