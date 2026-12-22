package littlejlib.d3dwhisper;

import j2n.*;

/** Methods of COM objects, called through the object's own table of addresses. The class names say the parameters: A address, I int, L long. */
final class Com {
	private Com() {}
	static abstract class A extends Function { abstract int call(Address self); }
	static abstract class AA extends Function { abstract int call(Address self, Address a); }
	static abstract class AAA extends Function { abstract int call(Address self, Address a, Address b); }
	static abstract class AAAA extends Function { abstract int call(Address self, Address a, Address b, Address c); }
	static abstract class AAI extends Function { abstract int call(Address self, Address a, int b); }
	static abstract class AAAI extends Function { abstract int call(Address self, Address a, Address b, int c); }
	static abstract class AAAII extends Function { abstract int call(Address self, Address a, Address b, int c, int d); }
	static abstract class AIA extends Function { abstract int call(Address self, int a, Address b); }
	static abstract class AII extends Function { abstract int call(Address self, int a, int b); }
	static abstract class AIAA extends Function { abstract int call(Address self, int a, Address b, Address c); }
	static abstract class AIIA extends Function { abstract int call(Address self, int a, int b, Address c); }
	static abstract class AIIAA extends Function { abstract int call(Address self, int a, int b, Address c, Address d); }
	static abstract class AIII extends Function { abstract int call(Address self, int a, int b, int c); }
	static abstract class ALAA extends Function { abstract int call(Address self, Address code, long size, Address a, Address b); }
	static abstract class AAIIIA extends Function { abstract int call(Address self, Address a, int b, int c, int d, Address e); }
	static abstract class AAIAAII extends Function { abstract int call(Address self, Address a, int b, Address c, Address d, int e, int f); }
	static abstract class AIIAAAA extends Function { abstract int call(Address self, int a, int b, Address c, Address d, Address e, Address f); }
	static abstract class Copy extends Function { abstract int call(Address self, Address to, int part, int x, int y, int z, Address from, int fromPart, Address box); }

	static Address method(Address object, int index) { return object.getAddress().add(index * 8).getAddress(); }

	static int check(int result, String what) {
		if (result < 0) throw new IllegalStateException(what + " failed: 0x" + Integer.toHexString(result));
		return result;
	}
	static void release(Address object) { if (object.toLong() != 0) ((A) (Object) method(object, 2)).call(object); }

	static void guid(Address p, int a, int b, int c, int d) { p.putInt(a); p.add(4).putInt(b); p.add(8).putInt(c); p.add(12).putInt(d); }
}
