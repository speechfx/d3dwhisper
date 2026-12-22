package littlejlib.d3dwhisper;

import j2n.*;

/** Whisper's decoder. The card chooses each token itself and goes on with it; this side hands out positions and looks now and then whether the end was reached. */
final class WhisperDecoder {
	private static final class Layer { Buf[] norms = new Buf[6]; Linear query, keyValue, out, crossQuery, crossKeyValue, crossOut, up, down; Buf own, heard; }
	static final int ROOM = 512, TURNS = 16, MOST = 224, DONE = 460, LAST_TIME = 461, TEXT = 462, TIME_FROM = 463, TIME_TO = 464;
	final int vocabulary, end, begin, languages, transcribe, translate, times; final boolean many;
	private final int dim4, heads, groups, frames;
	private final Layer[] layers; private final Buf embedding, places, normWeight, normBias, x, normed, query, mixed, wide, best, sums, tokens;
	private final Buf[] back = { Gpu.back(ROOM * 4), Gpu.back(ROOM * 4) };
	/** The tokens of the last window, the prompt among them. */
	final int[] said = new int[ROOM];

	WhisperDecoder(Gguf file, Weights w) {
		vocabulary = file.integer("vocabulary"); many = vocabulary >= 51865; var more = many ? 1 : 0; languages = vocabulary - 51765 - more;
		end = 50256 + more; begin = end + 1; translate = 50357 + (many ? languages - 98 : 0); transcribe = translate + 1; times = transcribe + 5;
		dim4 = file.integer("text.state") / 4; heads = file.integer("text.heads"); frames = file.integer("audio.context"); groups = (vocabulary + 63) / 64;
		if (dim4 / heads != 16) throw new IllegalArgumentException("a Whisper model with heads of " + dim4 * 4 / heads + " channels");
		embedding = w.half("decoder.token_embedding"); places = w.vector("decoder.positional_embedding"); normWeight = w.vector("decoder.ln.weight"); normBias = w.vector("decoder.ln.bias");
		layers = new Layer[file.integer("text.layers")];
		for (int i = 0; i < layers.length; i++) {
			var l = layers[i] = new Layer(); var p = "decoder.blocks." + i + "."; var names = new String[] { "attn_ln", "cross_attn_ln", "mlp_ln" };
			for (int n = 0; n < 3; n++) { l.norms[2 * n] = w.vector(p + names[n] + ".weight"); l.norms[2 * n + 1] = w.vector(p + names[n] + ".bias"); }
			l.query = w.linear(p + "attn.query"); l.keyValue = w.linear(p + "attn.key", p + "attn.value"); l.out = w.linear(p + "attn.out");
			l.crossQuery = w.linear(p + "cross_attn.query"); l.crossKeyValue = w.linear(p + "cross_attn.key", p + "cross_attn.value"); l.crossOut = w.linear(p + "cross_attn.out");
			l.up = w.linear(p + "mlp.0"); l.down = w.linear(p + "mlp.2"); l.own = Gpu.room4(448L * 2 * dim4); l.heard = Gpu.room4((long) frames * 2 * dim4);
		}
		x = Gpu.room4(dim4); normed = Gpu.room4(dim4); query = Gpu.room4(dim4); mixed = Gpu.room4(dim4); wide = Gpu.room4(4L * dim4); best = Gpu.room4(groups); sums = Gpu.room1(groups); tokens = Gpu.room1(ROOM);
	}

	/** Prepares for a window of sound. */
	void hear(Buf encoded) { for (var l : layers) l.crossKeyValue.run(encoded, l.heard, frames, Linear.NONE, 0); }

	private void norm(Buf weight, Buf bias) { Gpu.in(weight); Gpu.in(bias); Gpu.in(x); Gpu.out(normed); Gpu.arg(1); Gpu.arg(dim4); Gpu.run(Shaders.NORM, 1, 1, 1); }
	private void attend(Buf from, int keys) { Gpu.in(query); Gpu.in(from); Gpu.out(mixed); Gpu.arg(keys); Gpu.arg(dim4); Gpu.run(Shaders.ONE, heads, 1, 1); }

	private void turn(int position, int prompt) {
		Gpu.in(embedding); Gpu.in(places); Gpu.in(tokens); Gpu.out(x); Gpu.arg(dim4); Gpu.arg(position); Gpu.run(Shaders.EMBED, (dim4 + 63) / 64, 1, 1);
		for (var l : layers) {
			norm(l.norms[0], l.norms[1]); l.query.row(normed, query, 0, Linear.NONE, 0); l.keyValue.row(normed, l.own, position * 2 * dim4, Linear.NONE, 0); attend(l.own, position + 1); l.out.row(mixed, x, 0, Linear.NONE, 1);
			norm(l.norms[2], l.norms[3]); l.crossQuery.row(normed, query, 0, Linear.NONE, 0); attend(l.heard, frames); l.crossOut.row(mixed, x, 0, Linear.NONE, 1);
			norm(l.norms[4], l.norms[5]); l.up.row(normed, wide, 0, Linear.GELU, 0); l.down.row(wide, x, 0, Linear.NONE, 1);
		}
		if (position + 1 < prompt) return;
		norm(normWeight, normBias);
		Gpu.in(embedding); Gpu.in(normed); Gpu.in(tokens); Gpu.out(best); Gpu.out(sums); Gpu.arg(dim4); Gpu.arg(vocabulary); Gpu.arg(end); Gpu.run(Shaders.LOGITS, groups, 1, 1);
		Gpu.in(best); Gpu.in(sums); Gpu.out(tokens); Gpu.arg(groups); Gpu.arg(position); Gpu.arg(prompt); Gpu.arg(end); Gpu.arg(times); Gpu.arg(vocabulary); Gpu.run(Shaders.PICK, 1, 1, 1);
	}
	private void start(int[] prompt, int count, int from, int to) {
		var p = Win.scratch.add(2048); Address.fillZero(p, 2048); for (int i = 0; i < count; i++) p.add(i * 4).putInt(prompt[i]);
		p.add(LAST_TIME * 4).putInt(times - 1); p.add(TEXT * 4).putInt(-1); p.add(TIME_FROM * 4).putInt(from); p.add(TIME_TO * 4).putInt(to); Gpu.upload(tokens, p, 0, 2048);
	}
	/** Which language is spoken: the likeliest of the language tokens after the first one. */
	int language() {
		start(new int[] { begin }, 1, begin + 1, begin + 1 + languages); turn(0, 1); Gpu.copy(back[0], 0, tokens, 0, ROOM * 4); var r = Gpu.map(back[0]).add(4).getInt(); Gpu.unmap(back[0]); return r;
	}
	/** Fills said and returns how many tokens there are before the end; the first ones are the prompt. */
	int run(int[] prompt, int count) {
		start(prompt, count, times, times + 51); int position = 0, last = count + MOST;
		for (int asked = 0; ; asked++) {
			for (int i = 0; i < TURNS && position < last; i++) turn(position++, count);
			var b = back[asked & 1]; Gpu.copy(b, 0, tokens, 0, ROOM * 4); Gpu.flush();
			if (asked == 0) continue;
			var over = position >= last; var look = over ? b : back[asked - 1 & 1];
			var p = Gpu.map(look); var done = p.add(DONE * 4).getInt() != 0; if (done || over) for (int i = 0; i <= position; i++) said[i] = p.add(i * 4).getInt(); Gpu.unmap(look);
			if (!done && !over) continue;
			for (int i = count; i <= position; i++) if (said[i] == end) return i;
			return position + 1;
		}
	}
}
