package littlejlib.d3dwhisper;

import j2n.*;

/** Parakeet's transducer on the processor: the same greedy loop as Step.hlsl. */
final class CpuDecoder {
	private final int hidden, layers, joint, tokens, blank, durations, most; private final int[] steps; private final Address embed;
	private final Grid[] input, before; private final Grid predict, out;
	/** Hidden and cell state of each layer, kept and tried. */
	private Address kept, tried; private final Address x, gates, more, predicted, fused, logits; final Address found = Win.room(Decoder.ROOM * 8L);
	private int last, frame, emitted, quiet, rescans;

	CpuDecoder(Gguf file, Weights w) {
		hidden = file.integer("parakeet.decoder.pred_hidden"); layers = file.integer("parakeet.decoder.pred_rnn_layers"); joint = file.integer("parakeet.joint.joint_hidden"); tokens = file.integer("parakeet.vocab_size") + 1; blank = file.integer("parakeet.blank_id"); most = file.integer("parakeet.decoding.max_symbols");
		durations = (int) file.value("parakeet.tdt.durations").size; steps = new int[durations]; for (int i = 0; i < durations; i++) steps[i] = file.item("parakeet.tdt.durations", i);
		var p = "decoder.prediction."; var l = p + "dec_rnn.lstm."; embed = w.host(p + "embed.weight"); input = new Grid[layers]; before = new Grid[layers];
		for (int i = 0; i < layers; i++) {
			input[i] = Grid.of(file, true, l + "weight_ih_l" + i); before[i] = Grid.of(file, true, l + "weight_hh_l" + i); var a = w.host(l + "bias_ih_l" + i); var b = w.host(l + "bias_hh_l" + i);
			for (int k = 0; k < hidden * 16; k += 4) input[i].bias.add(k).putFloat(a.add(k).getFloat() + b.add(k).getFloat()); Win.free(a); Win.free(b);
		}
		predict = Grid.of(file, true, "joint.pred"); out = Grid.of(file, true, "joint.joint_net.2");
		kept = Win.room(layers * hidden * 8L); tried = Win.room(layers * hidden * 8L); x = Win.room(hidden * 4L); gates = Win.room(hidden * 16L); more = Win.room(hidden * 16L); predicted = Win.room(joint * 4L + 16); fused = Win.room(joint * 4L); logits = Win.room((tokens + durations + 8) * 4L);
	}
	void begin() { Win.zero(kept, layers * hidden * 8L); last = -1; frame = emitted = quiet = rescans = 0; }

	private void predict() {
		if (last < 0) Win.zero(x, hidden * 4L); else Win.copy(x, embed.add((long) last * hidden * 4), hidden * 4L);
		var in = x;
		for (int l = 0; l < layers; l++) {
			Address h = kept.add((long) l * hidden * 8), c = h.add(hidden * 4), nh = tried.add((long) l * hidden * 8), nc = nh.add(hidden * 4);
			Work.single(input[l], in, gates); Work.single(before[l], h, more); step(gates, more, c, nh, nc, hidden * 4); in = nh;
		}
		Work.single(predict, in, predicted);
	}
	private static float tanh(float v) { return 1 - 2 / (1 + Vec.exp(2 * v)); }
	private static void step(Address z, Address y, Address c, Address nh, Address nc, int n) {
		for (int i = 0; i < n; i += 4) {
			float a = z.add(i).getFloat() + y.add(i).getFloat(), f = z.add(n + i).getFloat() + y.add(n + i).getFloat(), g = z.add(2 * n + i).getFloat() + y.add(2 * n + i).getFloat(), o = z.add(3 * n + i).getFloat() + y.add(3 * n + i).getFloat();
			float cell = c.add(i).getFloat() / (1 + Vec.exp(-f)) + tanh(g) / (1 + Vec.exp(-a)); nc.add(i).putFloat(cell); nh.add(i).putFloat(tanh(cell) / (1 + Vec.exp(-o)));
		}
	}
	private int best(int from, int to) { int r = from; var b = logits.add(from * 4).getFloat(); for (int i = from + 1; i < to; i++) { var v = logits.add(i * 4).getFloat(); if (v > b) { b = v; r = i; } } return r; }

	int run(Address frames, int first, int until) {
		int count = 0, t = frame; var ready = false;
		while (t < until) {
			if (t - quiet >= Decoder.WATCH) {
				if (rescans < 2) t = Math.max(first, emitted + 1);
				if (rescans > 0) { Win.zero(kept, layers * hidden * 8L); last = -1; }
				rescans = Math.min(rescans + 1, 2); quiet = t; ready = false;
			}
			int symbols = 0, skip = 0;
			do {
				if (!ready) { predict(); ready = true; }
				var row = frames.add((long) (t - first) * joint * 4); for (int i = 0; i < joint * 4; i += 4) { var v = row.add(i).getFloat() + predicted.add(i).getFloat(); fused.add(i).putFloat(v > 0 ? v : 0); }
				Work.single(out, fused, logits); int token = best(0, tokens); skip = steps[best(tokens, tokens + durations) - tokens];
				if (token != blank) {
					if (count < Decoder.ROOM) { found.add(count * 8L).putInt(token); found.add(count * 8L + 4).putInt(t << 8 | skip); count++; }
					last = token; emitted = quiet = t; rescans = 0; var old = kept; kept = tried; tried = old; ready = false;
				}
				symbols++; t += skip;
			} while (skip == 0 && symbols < most);
			if (symbols == most) t++;
		}
		frame = t; return count;
	}
}
