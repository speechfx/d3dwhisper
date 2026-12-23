package littlejlib.d3dwhisper;

import j2n.*;

/** The first part of Parakeet's encoder on the processor: three convolutions with stride 2 and what mixes their channels. Everything lies as [time][frequency][channel]. */
final class CpuSubsampling {
	private static final int PIECE = 8;
	private static Address taps0, bias0, taps1, bias1, taps2, bias2; private static Grid mix1, mix2, out; private static int channels, bands;
	private static Address mel, first = Win.none(), second = Win.none(), wide = Win.none(); private static int frames, t1, t2, t3, f1, f2, f3, valid, room;
	private CpuSubsampling() {}

	static void load(Gguf file, Weights w) {
		var s = "encoder.pre_encode."; channels = file.integer("parakeet.encoder.subsampling_conv_channels"); bands = file.integer("parakeet.preprocessor.n_mels"); f1 = Encoder.half(bands); f2 = Encoder.half(f1); f3 = Encoder.half(f2);
		taps0 = taps(w, s + "conv.0.weight"); bias0 = w.host(s + "conv.0.bias"); taps1 = taps(w, s + "conv.2.weight"); bias1 = w.host(s + "conv.2.bias"); taps2 = taps(w, s + "conv.5.weight"); bias2 = w.host(s + "conv.5.bias");
		mix1 = Grid.of(file, false, s + "conv.3"); mix2 = Grid.of(file, false, s + "conv.6"); out = Grid.of(file, false, s + "out");
	}
	private static Address taps(Weights w, String name) {
		var from = w.host(name); var to = Win.room(channels * 36L);
		for (int c = 0; c < channels; c++) for (int k = 0; k < 9; k++) to.add((k * channels + c) * 4).putFloat(from.add((c * 9 + k) * 4).getFloat());
		Win.free(from); return to;
	}

	static void run(Address picture, int melFrames, int validFrames, Address x) {
		mel = picture; frames = melFrames; t1 = Encoder.half(frames); t2 = Encoder.half(t1); t3 = Encoder.half(t2); valid = validFrames; var none = Win.none();
		if (t2 > room) { Win.free(first); Win.free(second); Win.free(wide); room = t2 * 5 / 4 + 4; first = Win.room((long) room * f2 * channels * 4); second = Win.room((long) room * f2 * channels * 4); wide = Win.room((long) room * f3 * channels * 2 + 65536); }
		Pool.run(Work.SUB1, (t2 + PIECE - 1) / PIECE); Work.product(mix1, first, t2 * f2, Linear.NONE, none, none, second, channels);
		Pool.run(Work.SUB2, (t3 + PIECE - 1) / PIECE); Work.product(mix2, first, t3 * f3, Linear.NONE, none, none, second, channels);
		Pool.run(Work.FLAT, t3); Work.product(out, wide, t3, Linear.NONE, none, none, x, out.out);
	}
	static void job(int kind, int i, Address s) {
		if (kind == Work.FLAT) { flat(i); return; }
		if (kind == Work.SUB2) { for (int t = i * PIECE; t < Math.min(t3, (i + 1) * PIECE); t++) for (int f = 0; f < f3; f++) deep(second, 0, t2, f2, t, f, taps2, bias2, first.add(((long) t * f3 + f) * channels * 4), true); return; }
		// the rows of the first convolution that this piece needs, made here, so that they never all lie in memory
		int from = Math.max(0, 2 * i * PIECE - 1), to = Math.min(t1, 2 * (i + 1) * PIECE);
		for (int t = from; t < to; t++) for (int f = 0; f < f1; f++) plain(t, f, s.add(((long) (t - from) * f1 + f) * channels * 4));
		for (int t = i * PIECE; t < Math.min(t2, (i + 1) * PIECE); t++) for (int f = 0; f < f2; f++) deep(s, from, t1, f1, t, f, taps1, bias1, first.add(((long) t * f2 + f) * channels * 4), false);
	}
	private static void plain(int t, int f, Address to) {
		for (int c = 0; c < channels * 4; c += 4) to.add(c).putFloat(bias0.add(c).getFloat());
		for (int k = 0; k < 9; k++) {
			int mt = 2 * t - 1 + k / 3, mf = 2 * f - 1 + k % 3;
			if (mt >= 0 && mt < frames && mf >= 0 && mf < bands) Vec.add(to, taps0.add(k * channels * 4), mel.add(((long) mt * bands + mf) * 4).getFloat(), channels);
		}
		Vec.relu(to, channels);
	}
	/** A channel by itself. The rows given begin with number start; with positive only what is above 0 counts. */
	private static void deep(Address x, int start, int timeIn, int bandsIn, int t, int f, Address taps, Address bias, Address to, boolean positive) {
		for (int c = 0; c < channels * 4; c += 4) to.add(c).putFloat(bias.add(c).getFloat());
		for (int k = 0; k < 9; k++) {
			int it = 2 * t - 1 + k / 3, jf = 2 * f - 1 + k % 3; if (it < 0 || it >= timeIn || jf < 0 || jf >= bandsIn) continue;
			var from = x.add(((long) (it - start) * bandsIn + jf) * channels * 4); var w = taps.add(k * channels * 4);
			if (positive) for (int c = 0; c < channels * 4; c += 4) { var v = from.add(c).getFloat(); to.add(c).putFloat(Math.fma(v > 0 ? v : 0, w.add(c).getFloat(), to.add(c).getFloat())); }
			else for (int c = 0; c < channels * 4; c += 4) to.add(c).putFloat(Math.fma(from.add(c).getFloat(), w.add(c).getFloat(), to.add(c).getFloat()));
		}
	}
	private static void flat(int t) {
		var to = wide.add((long) t * f3 * channels * 4);
		for (int c = 0; c < channels; c++) for (int f = 0; f < f3; f++) { var v = second.add((((long) t * f3 + f) * channels + c) * 4).getFloat(); to.add((c * f3 + f) * 4).putFloat(t < valid && v > 0 ? v : 0); }
	}
}
