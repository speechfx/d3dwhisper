package littlejlib.d3dwhisper;

import j2n.*;

/** Loops over rows of floats, written so that LLVM can work on eight numbers at once. Lengths are multiples of 8. */
final class Vec {
	private static final float ROUND = 12582912f;
	private Vec() {}

	static float exp(float x) {
		x = x < -87 ? -87 : x > 88 ? 88 : x;
		float t = Math.fma(x, 1.44269504f, ROUND), n = t - ROUND, r = Math.fma(n, -1.42860677e-6f, Math.fma(n, -0.693145752f, x));
		float p = Math.fma(r, Math.fma(r, Math.fma(r, Math.fma(r, Math.fma(r, 0.00139304355f, 0.00833334f), 0.0416664853f), 0.166666672f), 0.5f), 1f);
		return Math.fma(p, r, 1f) * Float.intBitsToFloat((Float.floatToRawIntBits(t) << 23) + 0x3F800000);
	}
	static void silu(Address x, int n) { for (int i = 0; i < n * 4; i += 4) { var v = x.add(i).getFloat(); x.add(i).putFloat(v / (1 + exp(-v))); } }
	static void relu(Address x, int n) { for (int i = 0; i < n * 4; i += 4) { var v = x.add(i).getFloat(); x.add(i).putFloat(v > 0 ? v : 0); } }
	/** x += f * y */
	static void add(Address x, Address y, float f, int n) { for (int i = 0; i < n * 4; i += 4) x.add(i).putFloat(Math.fma(f, y.add(i).getFloat(), x.add(i).getFloat())); }

	static float sum(Address x, int n) {
		float a = 0, b = 0, c = 0, d = 0, e = 0, f = 0, g = 0, h = 0;
		for (int i = 0; i < n * 4; i += 32) {
			a += x.add(i).getFloat(); b += x.add(i + 4).getFloat(); c += x.add(i + 8).getFloat(); d += x.add(i + 12).getFloat();
			e += x.add(i + 16).getFloat(); f += x.add(i + 20).getFloat(); g += x.add(i + 24).getFloat(); h += x.add(i + 28).getFloat();
		}
		return a + b + c + d + (e + f + g + h);
	}
	/** The sum of (x - m) squared. */
	static float spread(Address x, float m, int n) {
		float a = 0, b = 0, c = 0, d = 0, e = 0, f = 0, g = 0, h = 0;
		for (int i = 0; i < n * 4; i += 32) {
			float p = x.add(i).getFloat() - m, q = x.add(i + 4).getFloat() - m, r = x.add(i + 8).getFloat() - m, s = x.add(i + 12).getFloat() - m;
			float t = x.add(i + 16).getFloat() - m, u = x.add(i + 20).getFloat() - m, v = x.add(i + 24).getFloat() - m, w = x.add(i + 28).getFloat() - m;
			a = Math.fma(p, p, a); b = Math.fma(q, q, b); c = Math.fma(r, r, c); d = Math.fma(s, s, d); e = Math.fma(t, t, e); f = Math.fma(u, u, f); g = Math.fma(v, v, g); h = Math.fma(w, w, h);
		}
		return a + b + c + d + (e + f + g + h);
	}
	static void norm(Address x, Address to, Address weight, Address bias, int n) {
		float mean = sum(x, n) / n, f = (float) (1 / Math.sqrt(spread(x, mean, n) / n + 1e-5f));
		for (int i = 0; i < n * 4; i += 4) to.add(i).putFloat(Math.fma((x.add(i).getFloat() - mean) * f, weight.add(i).getFloat(), bias.add(i).getFloat()));
	}
	/** Probabilities of n numbers; the room behind them up to a multiple of 8 may be written. */
	static void softmax(Address x, int n) {
		var most = -1e30f; for (int i = 0; i < n; i++) { var v = x.add(i * 4).getFloat(); most = v > most ? v : most; }
		int full = (n + 7) & ~7; for (int i = n; i < full; i++) x.add(i * 4).putFloat(-1e30f);
		for (int i = 0; i < full * 4; i += 4) x.add(i).putFloat(exp(x.add(i).getFloat() - most));
		for (int i = n; i < full; i++) x.add(i * 4).putFloat(0);
		var f = 1 / sum(x, full); for (int i = 0; i < full * 4; i += 4) x.add(i).putFloat(x.add(i).getFloat() * f);
	}

	/** The largest of the absolute values. Whole numbers compare as floats do, and LLVM may take them in any order. */
	static float most(Address x, int n) { int m = 0; for (int i = 0; i < n * 4; i += 4) m = Math.max(m, x.add(i).getInt() & 0x7FFFFFFF); return Float.intBitsToFloat(m); }

	/**
	 * What to multiply a row by before it is made of 16-bit numbers: as much as they hold, but so that the row's length stays under 46,000.
	 * The product of two such rows, and every part of it, then fits 32 bits, whatever the numbers are.
	 */
	static float scale(Address x, int n) {
		var most = most(x, n); if (most < 1e-30f) return 0;
		var rough = 511 / most; int squares = 0;
		for (int i = 0; i < n * 4; i += 4) { int v = (short) Float.floatToRawIntBits(Math.fma(x.add(i).getFloat(), rough, ROUND)); squares += v * v; }
		// each number was rounded by up to a half, which can hide length: at most half the root of n
		var length = (float) (Math.sqrt(squares) + 0.5 * Math.sqrt(n)) / rough;
		return Math.min(32000 / most, 46000 / length);
	}
	/** Whole numbers of a row in pieces of 16 that lie step numbers apart: 16 for a plain row, 64 for one of four woven ones. */
	static void small(Address x, float scale, Address to, int step, int n) {
		for (int k = 0; k < n; k += 16) { var p = to.add(k / 16 * step * 2); var q = x.add(k * 4); for (int i = 0; i < 16; i++) p.add(i * 2).putShort((short) Float.floatToRawIntBits(Math.fma(q.add(i * 4).getFloat(), scale, ROUND))); }
	}
	/** Numbers of 7 bits and a sign, in pieces of 32 that lie 128 apart; for one of four woven rows. Returns their sum. */
	static int bytes(Address x, float scale, Address to, int n) {
		int sum = 0;
		for (int k = 0; k < n; k += 32) { var p = to.add(k * 4); var q = x.add(k * 4); for (int i = 0; i < 32; i++) p.add(i).putByte((byte) Float.floatToRawIntBits(Math.fma(q.add(i * 4).getFloat(), scale, ROUND))); for (int i = 0; i < 32; i++) sum += p.add(i).getByte(); }
		return sum;
	}
	/** A row of weights as numbers from 1 to 127, where 64 stands for 0. */
	static void weights(Address x, float scale, Address to, int n) { for (int i = 0; i < n; i++) to.add(i).putByte((byte) (Float.floatToRawIntBits(Math.fma(x.add(i * 4).getFloat(), scale, ROUND)) + 64)); }
	static void none(Address to, int step, int n) { for (int k = 0; k < n; k += 16) for (int i = 0; i < 16; i++) to.add((k / 16 * step + i) * 2).putShort((short) 0); }
}
