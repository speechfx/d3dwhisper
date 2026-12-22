package littlejlib.d3dwhisper;

import j2n.*;

/** The number formats of GGUF: how many bytes, and how to make floats of them. */
final class Quant {
	static final int F32 = 0, F16 = 1, Q8 = 8, Q4_K = 12, Q5_K = 13, Q6_K = 14;
	private Quant() {}

	static int block(int type) { return switch (type) { case F32, F16 -> 1; case Q8 -> 32; default -> 256; }; }
	static int blockBytes(int type) {
		return switch (type) {
			case F32 -> 4; case F16 -> 2; case Q8 -> 34; case Q4_K -> 144; case Q5_K -> 176; case Q6_K -> 210;
			default -> throw new IllegalArgumentException("numbers of GGUF's type " + type + " are not read yet");
		};
	}
	static long bytes(int type, long count) { return count / block(type) * blockBytes(type); }

	static float half(short h) { return Float.float16ToFloat(h); }

	/** Turns count numbers into floats. */
	static void floats(int type, Address from, Address to, long count) {
		if (type == F32) { Win.copy(to, from, count * 4); return; }
		if (type == F16) { for (long i = 0; i < count; i++) to.add(i * 4).putFloat(half(from.add(i * 2).getShort())); return; }
		int block = block(type), size = blockBytes(type);
		for (long i = 0; i < count; i += block) {
			var p = from.add(i / block * size); var o = to.add(i * 4);
			if (type == Q8) { var d = half(p.getShort()); for (int k = 0; k < 32; k++) o.add(k * 4).putFloat(p.add(2 + k).getByte() * d); }
			else if (type == Q6_K) six(p, o);
			else fourOrFive(p, o, type == Q5_K);
		}
	}

	private static void fourOrFive(Address p, Address o, boolean five) {
		float d = half(p.getShort()), least = half(p.add(2).getShort());
		var s = p.add(4); var high = p.add(16); var q = five ? high.add(32) : high;
		for (int b = 0; b < 8; b++) {
			int scale = b < 4 ? s.add(b).getByte() & 63 : s.add(b + 4).getByte() & 15 | (s.add(b - 4).getByte() & 0xC0) >> 2;
			int min = b < 4 ? s.add(b + 4).getByte() & 63 : (s.add(b + 4).getByte() & 0xF0) >> 4 | (s.add(b).getByte() & 0xC0) >> 2;
			float f = d * scale, m = least * min;
			for (int k = 0; k < 32; k++) {
				int v = q.add(b / 2 * 32 + k).getByte() >> (b & 1) * 4 & 15;
				if (five) v |= (high.add(k).getByte() >> b & 1) << 4;
				o.add((b * 32 + k) * 4).putFloat(f * v - m);
			}
		}
	}
	private static void six(Address p, Address o) {
		var high = p.add(128); var scales = p.add(192); var d = half(p.add(208).getShort());
		for (int i = 0; i < 256; i++) {
			int half = i / 128, k = i % 128;
			int v = p.add(half * 64 + k % 64).getByte() >> k / 64 * 4 & 15 | (high.add(half * 32 + k % 32).getByte() >> k / 32 * 2 & 3) << 4;
			o.add(i * 4).putFloat(d * scales.add(i / 16).getByte() * (v - 32));
		}
	}
}
