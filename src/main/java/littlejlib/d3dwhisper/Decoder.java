package littlejlib.d3dwhisper;

import j2n.*;

/** Parakeet's transducer: which token, and for how many frames. The whole greedy loop runs on the card, this side only hands out turns and looks now and then. */
final class Decoder {
	static final int ROOM = 16384, TURNS = 24, AHEAD = 1, WATCH = 60, STATE = 16;
	static final int DONE = 3, COUNT = 4, STEPS = 11;
	static long wanted, given;
	private final int hidden4, layers, joint4, tokens, blank, durations, most, groups;
	private int steps, more;
	private final Buf embed;
	private final Buf[] input, before, biases;
	private final Linear predict, out;
	private final Buf memory, state, predicted, best, emitted, tokensBack;
	private final Buf[] back = new Buf[AHEAD + 1];
	/** The tokens of the last window: number, then frame << 8 | duration. */
	final Address found = Win.room(ROOM * 8L);

	Decoder(Gguf file, Weights w) {
		hidden4 = file.integer("parakeet.decoder.pred_hidden") / 4; layers = file.integer("parakeet.decoder.pred_rnn_layers"); joint4 = file.integer("parakeet.joint.joint_hidden") / 4;
		tokens = file.integer("parakeet.vocab_size") + 1; blank = file.integer("parakeet.blank_id"); most = file.integer("parakeet.decoding.max_symbols");
		durations = (int) file.value("parakeet.tdt.durations").size;
		if (durations > 8) throw new IllegalArgumentException("more than 8 durations");
		for (int i = 0; i < durations; i++) { var d = file.item("parakeet.tdt.durations", i) << 8 * (i & 3); if (i < 4) steps |= d; else more |= d; }
		groups = (tokens + durations + 63) / 64;
		var p = "decoder.prediction."; var l = p + "dec_rnn.lstm.";
		embed = w.half(p + "embed"); input = new Buf[layers]; before = new Buf[layers]; biases = new Buf[layers];
		for (int i = 0; i < layers; i++) { input[i] = w.matrix(l + "weight_ih_l" + i); before[i] = w.matrix(l + "weight_hh_l" + i); biases[i] = w.sum(l + "bias_ih_l" + i, l + "bias_hh_l" + i); }
		predict = w.exact("joint.pred"); out = w.exact("joint.joint_net.2");
		memory = Gpu.room4(4L * layers * hidden4); state = Gpu.room1(STATE); predicted = Gpu.room4(joint4); best = Gpu.room4(groups); emitted = Gpu.room1(ROOM * 2L);
		for (int i = 0; i < back.length; i++) back[i] = Gpu.back(STATE * 4); tokensBack = Gpu.back(ROOM * 8L);
	}

	/** Forgets everything heard so far. */
	void begin() {
		var s = Win.scratch.add(1024); Address.fillZero(s, STATE * 4); s.add(4).putInt(-1); s.add(40).putInt(1);
		Gpu.upload(state, s, 0, STATE * 4);
	}

	/** Decodes the frames up to until; frames holds them from first on. Returns the number of tokens found. */
	int run(Buf frames, int first, int until) {
		turn(null, 0, first, until); var turns = (until - first) * 3 / 4 + TURNS;
		for (int asked = 0, seen = 0; ; asked++) {
			given += turns;
			for (int i = 0; i < turns; i++) {
				for (int l = 0; l < layers; l++) {
					Gpu.in(input[l]); Gpu.in(before[l]); Gpu.in(biases[l]); Gpu.in(embed); Gpu.in(state); Gpu.out(memory);
					Gpu.arg(hidden4); Gpu.arg(l); Gpu.arg(layers); Gpu.run(Shaders.LSTM, hidden4, 1, 1);
				}
				Gpu.in(predict.weight); Gpu.in(predict.bias); Gpu.in(memory); Gpu.in(state); Gpu.out(predicted);
				Gpu.arg(hidden4); Gpu.arg(layers); Gpu.run(Shaders.PREDICT, (joint4 + 3) / 4, 1, 1);
				Gpu.in(out.weight); Gpu.in(out.bias); Gpu.in(frames); Gpu.in(predicted); Gpu.in(state); Gpu.out(best);
				Gpu.arg(joint4); Gpu.arg(tokens); Gpu.arg(durations); Gpu.arg(first); Gpu.run(Shaders.JOINT, groups, 1, 1);
				turn(best, groups, first, until);
			}
			Gpu.copy(back[asked % back.length], 0, state, 0, STATE * 4); Gpu.flush(); turns = TURNS;
			if (asked - seen < AHEAD) continue;
			var b = back[seen++ % back.length]; var s = Gpu.map(b); int done = s.add(DONE * 4).getInt(), count = s.add(COUNT * 4).getInt(), total = s.add(STEPS * 4).getInt(); Gpu.unmap(b);
			if (done != 0) { wanted = total; return fetch(count); }
		}
	}
	private void turn(Buf best, int groups, int first, int until) {
		Gpu.in(best); Gpu.out(state); Gpu.out(emitted);
		Gpu.arg(groups); Gpu.arg(blank); Gpu.arg(first); Gpu.arg(until); Gpu.arg(most); Gpu.arg(WATCH); Gpu.arg(ROOM); Gpu.arg(steps); Gpu.arg(more);
		Gpu.run(Shaders.STEP, 1, 1, 1);
	}
	private int fetch(int count) {
		if (count == 0) return 0;
		Gpu.copy(tokensBack, 0, emitted, 0, count * 8L); Win.copy(found, Gpu.map(tokensBack), count * 8L); Gpu.unmap(tokensBack);
		return count;
	}
}
