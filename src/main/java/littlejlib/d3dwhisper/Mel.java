package littlejlib.d3dwhisper;

import j2n.*;

/** The mel picture of the sound: windows, frequencies, the model's own filters, logarithms, and each model family's way to bring them to one level. */
final class Mel {
	static final int WHISPER_WINDOW = 400, WHISPER_HOP = 160;
	final int size, hop, bands, bins;
	private final boolean whisper; private int power = 1; private float emphasis, guard = 1e-10f;
	private Buf window, cosine, filters, ranges, sound, spectrum, loudest; private long soundRoom, spectrumRoom, resultRoom;
	Buf result;

	private Mel(boolean whisper, int size, int hop, int bands) { this.whisper = whisper; this.size = size; this.hop = hop; this.bands = bands; bins = size / 2 + 1; if (size > 512) throw new IllegalArgumentException("a Fourier transform of " + size + " samples is not supported"); }

	static Mel parakeet(Gguf file, Weights weights) {
		var p = "parakeet.preprocessor."; var r = new Mel(false, file.integer(p + "n_fft"), file.integer(p + "hop_length"), file.integer(p + "n_mels"));
		r.power = file.number(p + "mag_power") == 2 ? 1 : 0; r.emphasis = (float) file.number(p + "preemph"); r.guard = (float) file.number(p + "log_zero_guard");
		var length = file.integer(p + "win_length"); var given = weights.host("preprocessor.featurizer.window"); var room = Win.room(r.size * 4L);
		Win.copy(room.add((r.size - length) / 2 * 4), given, length * 4L); r.tables(room, weights.host("preprocessor.featurizer.fb")); Win.free(given); Win.free(room); return r;
	}
	static Mel whisper(Gguf file, Weights weights) {
		var r = new Mel(true, WHISPER_WINDOW, WHISPER_HOP, file.integer("mels")); var room = Win.room(r.size * 4L);
		for (int i = 0; i < r.size; i++) room.add(i * 4).putFloat((float) (0.5 - 0.5 * Win.cos(2 * Math.PI * i / r.size)));
		r.tables(room, weights.host("mel.filters")); Win.free(room); return r;
	}
	private void tables(Address shape, Address f) {
		window = Gpu.fixed(Gpu.FLOAT, size * 4L, shape); var room = Win.room(4096);
		for (int i = 0; i < size; i++) room.add(i * 4).putFloat((float) Win.cos(2 * Math.PI * i / size));
		cosine = Gpu.fixed(Gpu.FLOAT, size * 4L, room); filters = Gpu.fixed(Gpu.FLOAT, (long) bands * bins * 4, f);
		for (int m = 0; m < bands; m++) {
			int from = bins, to = 0;
			for (int b = 0; b < bins; b++) if (f.add((m * bins + b) * 4).getFloat() != 0) { from = Math.min(from, b); to = b + 1; }
			room.add(m * 8).putInt(from); room.add(m * 8 + 4).putInt(to);
		}
		ranges = Gpu.room1(bands * 2L); Gpu.upload(ranges, room, 0, bands * 8L); Win.free(f); Win.free(room);
	}

	int frames(int samples) { return whisper ? samples / hop : 1 + samples / hop; }

	private static Buf grown(Buf old, long count) { if (old != null) old.free(); return Gpu.room1(count); }

	/** Leaves [frame][band] in result. */
	void run(Address pcm, int samples) {
		int frames = frames(samples);
		if (samples > soundRoom) { soundRoom = samples * 5L / 4; sound = grown(sound, soundRoom); }
		if ((long) frames * bins > spectrumRoom) { spectrumRoom = frames * 5L / 4 * bins; spectrum = grown(spectrum, spectrumRoom); loudest = grown(loudest, frames * 5L / 4); }
		if ((long) frames * bands > resultRoom) { resultRoom = frames * 5L / 4 * bands; result = grown(result, resultRoom); }
		Gpu.upload(sound, pcm, 0, samples * 4L);
		Gpu.in(sound); Gpu.in(window); Gpu.in(cosine); Gpu.out(spectrum);
		Gpu.arg(samples); Gpu.arg(size); Gpu.arg(hop); Gpu.arg(bins); Gpu.arg(power); Gpu.arg(emphasis); Gpu.arg(whisper ? 1 : 0); Gpu.run(Shaders.SPECTRUM, (bins + 63) / 64, frames, 1);
		Gpu.in(spectrum); Gpu.in(filters); Gpu.in(ranges); Gpu.out(result);
		Gpu.arg(bands); Gpu.arg(bins); Gpu.arg(guard); Gpu.arg(whisper ? 1 : 0); Gpu.run(Shaders.BANDS, (bands + 63) / 64, frames, 1);
		if (whisper) for (int pass = 0; pass < 2; pass++) { Gpu.out(result); Gpu.out(loudest); Gpu.arg(frames); Gpu.arg(bands); Gpu.arg(pass); Gpu.run(Shaders.LOUD, frames, 1, 1); }
		else { Gpu.out(result); Gpu.arg(frames); Gpu.arg(Math.min(samples / hop, frames)); Gpu.arg(bands); Gpu.run(Shaders.LEVEL, bands, 1, 1); }
	}
}
