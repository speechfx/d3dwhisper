package littlejlib.d3dwhisper;

import j2n.*;

/** The mel picture on the processor, as Mel makes it for Parakeet. Two windows of sound go through one complex Fourier transform. */
final class CpuMel {
	private static int size, hop, bands, bins; private static boolean power; private static float emphasis, guard;
	private static Address window, filters, turns, order, ranges, pcm, result; private static int samples, frames; private static long room;
	private CpuMel() {}

	static void load(Gguf file, Weights weights) {
		var p = "parakeet.preprocessor.";
		size = file.integer(p + "n_fft"); hop = file.integer(p + "hop_length"); bands = file.integer(p + "n_mels"); bins = size / 2 + 1;
		if (Integer.bitCount(size) != 1) throw new IllegalArgumentException("a Fourier transform of " + size + " samples is not supported");
		power = file.number(p + "mag_power") == 2; emphasis = (float) file.number(p + "preemph"); guard = (float) file.number(p + "log_zero_guard");
		var length = file.integer(p + "win_length"); var given = weights.host("preprocessor.featurizer.window");
		window = Win.room(size * 4L); Win.copy(window.add((size - length) / 2 * 4), given, length * 4L); Win.free(given); filters = weights.host("preprocessor.featurizer.fb");
		order = Win.room(size * 4L); turns = Win.room(size * 8L); ranges = Win.room(bands * 8L); var bits = Integer.numberOfTrailingZeros(size);
		for (int i = 0; i < size; i++) order.add(i * 4).putInt(Integer.reverse(i) >>> 32 - bits);
		for (int half = 1; half < size; half *= 2) for (int k = 0; k < half; k++) { var a = -Math.PI * k / half; turns.add((half + k) * 4).putFloat((float) Win.cos(a)); turns.add((size + half + k) * 4).putFloat((float) Win.sin(a)); }
		for (int m = 0; m < bands; m++) {
			int from = bins, to = 0; for (int b = 0; b < bins; b++) if (filters.add((m * bins + b) * 4).getFloat() != 0) { from = Math.min(from, b); to = b + 1; }
			ranges.add(m * 8).putInt(from); ranges.add(m * 8 + 4).putInt(to);
		}
	}
	/** [frame][band], valid until the next call. */
	static Address run(Address sound, int count) {
		pcm = sound; samples = count; frames = 1 + count / hop; var need = (long) (frames + 1) * bands * 4;
		if (need > room) { if (room > 0) Win.free(result); room = need * 5 / 4; result = Win.room(room); }
		Pool.run(Work.MEL, (frames + 15) / 16); normalize(Math.min(samples / hop, frames)); return result;
	}
	static int frames() { return frames; }
	static int bands() { return bands; }

	static void job(int i, Address s) {
		Address re = s, im = s.add(size * 4), m = s.add(size * 8);
		for (int f = i * 16; f < Math.min(frames, i * 16 + 16); f += 2) {
			load(f, re); load(f + 1, im);
			for (int half = 1; half < size; half *= 2) for (int k = 0; k < size; k += 2 * half) turn(re.add(k * 4), im.add(k * 4), re.add((k + half) * 4), im.add((k + half) * 4), turns.add(half * 4), turns.add((size + half) * 4), half * 4);
			separate(re, im, m); filter(f, m); if (f + 1 < frames) filter(f + 1, m.add(bins * 4));
		}
	}
	private static void load(int frame, Address into) {
		int start = frame * hop - size / 2;
		for (int i = 0; i < size; i++) {
			int at = start + i; var v = at < 0 || at >= samples ? 0 : pcm.add(at * 4L).getFloat() - (at > 0 ? emphasis * pcm.add(at * 4L - 4).getFloat() : 0);
			into.add(order.add(i * 4).getInt() * 4).putFloat(v * window.add(i * 4).getFloat());
		}
	}
	private static void turn(Address ar, Address ai, Address br, Address bi, Address c, Address s, int n) {
		for (int k = 0; k < n; k += 4) {
			float x = br.add(k).getFloat(), y = bi.add(k).getFloat(), wr = c.add(k).getFloat(), wi = s.add(k).getFloat(), tr = x * wr - y * wi, ti = x * wi + y * wr, ur = ar.add(k).getFloat(), ui = ai.add(k).getFloat();
			ar.add(k).putFloat(ur + tr); ai.add(k).putFloat(ui + ti); br.add(k).putFloat(ur - tr); bi.add(k).putFloat(ui - ti);
		}
	}
	private static void separate(Address re, Address im, Address m) {
		for (int b = 0; b < bins; b++) {
			int c = size - b & size - 1; float xr = re.add(b * 4).getFloat(), xi = im.add(b * 4).getFloat(), yr = re.add(c * 4).getFloat(), yi = im.add(c * 4).getFloat();
			float ar = (xr + yr) / 2, ai = (xi - yi) / 2, br = (xi + yi) / 2, bi = (yr - xr) / 2, p = ar * ar + ai * ai, q = br * br + bi * bi;
			m.add(b * 4).putFloat(power ? p : (float) Math.sqrt(p)); m.add((bins + b) * 4).putFloat(power ? q : (float) Math.sqrt(q));
		}
	}
	private static void filter(int frame, Address m) {
		for (int k = 0; k < bands; k++) {
			var sum = 0f; var row = filters.add(k * bins * 4); int to = ranges.add(k * 8 + 4).getInt();
			for (int b = ranges.add(k * 8).getInt(); b < to; b++) sum += m.add(b * 4).getFloat() * row.add(b * 4).getFloat();
			result.add(((long) frame * bands + k) * 4).putFloat(Win.log(sum + guard));
		}
	}
	private static void normalize(int valid) {
		var step = bands * 4L;
		for (int k = 0; k < bands; k++) {
			double mean = 0, spread = 0; var column = result.add(k * 4);
			for (int t = 0; t < valid; t++) mean += column.add(t * step).getFloat();
			mean = valid > 0 ? mean / valid : 0;
			for (int t = 0; t < valid; t++) { var d = column.add(t * step).getFloat() - mean; spread += d * d; }
			var f = 1 / (Math.sqrt(valid > 1 ? spread / (valid - 1) : 0) + 1e-5);
			for (int t = 0; t < frames; t++) column.add(t * step).putFloat(t < valid ? (float) ((column.add(t * step).getFloat() - mean) * f) : 0);
		}
	}
}
