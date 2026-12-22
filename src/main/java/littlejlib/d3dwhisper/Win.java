package littlejlib.d3dwhisper;

import j2n.*;

/** The few functions of Windows and of C's library that are needed. */
final class Win {
	@Import(name = "VirtualAlloc") static native Address allocate(Address at, long size, int how, int access);
	@Import(name = "VirtualFree") static native int free(Address at, long size, int how);
	@Import(name = "CreateFileW") static native Address open(Address name, int access, int share, Address security, int how, int flags, Address template);
	@Import(name = "GetFileSizeEx") static native int fileSize(Address file, Address size);
	@Import(name = "CreateFileMappingW") static native Address mapping(Address file, Address security, int access, int high, int low, Address name);
	@Import(name = "MapViewOfFile") static native Address view(Address mapping, int access, int high, int low, long size);
	@Import(name = "UnmapViewOfFile") static native int unmap(Address view);
	@Import(name = "CloseHandle") static native int close(Address handle);
	@Import(name = "GetStdHandle") static native Address standard(int which);
	@Import(name = "WriteFile") static native int write(Address file, Address data, int size, Address written, Address overlapped);
	@Import(name = "sin", module = "ucrtbase") static native double sin(double x);
	@Import(name = "cos", module = "ucrtbase") static native double cos(double x);
	@Import(name = "exp", module = "ucrtbase") static native double exp(double x);
	@Import(name = "logf", module = "ucrtbase") static native float log(float x);
	@Import(name = "memcpy", module = "ucrtbase") static native Address copy(Address to, Address from, long size);

	private Win() {}

	static final int SCRATCH = 4096;
	static Address scratch;
	private static boolean ready;
	static long mappedSize;

	static Address none() { return Address.fromLong(0); }

	static Address room(long size) {
		var p = allocate(none(), size, 0x3000, 4);
		if (p.toLong() == 0) throw new IllegalStateException("out of memory: " + size + " bytes");
		return p;
	}
	static void zero(Address p, long size) { for (long i = 0; i < size; i += 1 << 30) Address.fillZero(p.add(i), (int) Math.min(size - i, 1 << 30)); }
	static void free(Address p) { if (p.toLong() != 0) free(p, 0, 0x8000); }

	/** One small block for the parameters of a call, valid until the next use. */
	static Address scratch() {
		if (!ready) { scratch = room(SCRATCH); ready = true; }
		Address.fillZero(scratch, 256);
		return scratch;
	}

	static Address wide(String s) {
		var p = room(s.length() * 2L + 2);
		for (int i = 0; i < s.length(); i++) p.add(i * 2).putChar(s.charAt(i));
		return p;
	}

	/** The whole file as memory, read as it is touched; its size is in mappedSize. */
	static Address map(String path) {
		var name = wide(path);
		var file = open(name, 0x80000000, 1, none(), 3, 0x08000000, none());
		free(name);
		if (file.toLong() == -1) throw new IllegalArgumentException("cannot open " + path);
		var size = scratch(); fileSize(file, size); mappedSize = size.getLong();
		var mapping = mapping(file, none(), 2, 0, 0, none());
		if (mapping.toLong() == 0) throw new IllegalArgumentException("cannot read " + path);
		var view = view(mapping, 4, 0, 0, 0);
		close(mapping); close(file);
		if (view.toLong() == 0) throw new IllegalArgumentException("cannot map " + path);
		return view;
	}

	static void write(boolean error, Address data, int size) { write(standard(error ? -12 : -11), data, size, scratch(), none()); }

	static void print(String s) { print(false, s); }
	static void print(boolean error, String s) {
		var p = room(s.length() * 3L + 1); write(error, p, utf8(s, p)); free(p);
	}
	/** Writes the text as UTF-8 and returns how many bytes it took. */
	static int utf8(String s, Address p) { var n = 0; for (int i = 0; i < s.length(); i++) n += utf8(p.add(n), s, i); return n; }
	private static int utf8(Address p, String s, int i) {
		int c = s.charAt(i);
		if (c >= 0xDC00 && c < 0xE000) return 0;
		if (c >= 0xD800 && c < 0xDC00 && i + 1 < s.length()) c = 0x10000 + ((c - 0xD800) << 10) + s.charAt(i + 1) - 0xDC00;
		if (c < 0x80) { p.putByte((byte) c); return 1; }
		if (c < 0x800) { p.putByte((byte) (0xC0 | c >> 6)); p.add(1).putByte((byte) (0x80 | c & 63)); return 2; }
		if (c < 0x10000) { p.putByte((byte) (0xE0 | c >> 12)); p.add(1).putByte((byte) (0x80 | c >> 6 & 63)); p.add(2).putByte((byte) (0x80 | c & 63)); return 3; }
		p.putByte((byte) (0xF0 | c >> 18)); p.add(1).putByte((byte) (0x80 | c >> 12 & 63)); p.add(2).putByte((byte) (0x80 | c >> 6 & 63)); p.add(3).putByte((byte) (0x80 | c & 63)); return 4;
	}

	static String text(Address p, int size) {
		var b = new StringBuilder();
		for (int i = 0; i < size;) {
			int c = p.add(i).getByte() & 255, more = c < 0x80 ? 0 : c < 0xE0 ? 1 : c < 0xF0 ? 2 : 3;
			if (more > 0) c &= 0x3F >> more;
			for (int k = 1; k <= more && i + k < size; k++) c = c << 6 | p.add(i + k).getByte() & 63;
			i += more + 1;
			if (c < 0x10000) b.append((char) c);
			else b.append((char) (0xD7C0 + (c >> 10))).append((char) (0xDC00 | c & 1023));
		}
		return b.toString();
	}
}
