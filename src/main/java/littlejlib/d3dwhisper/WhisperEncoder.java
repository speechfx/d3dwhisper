package littlejlib.d3dwhisper;

/** Whisper's encoder: 30 seconds of sound to 1500 vectors, and those to the keys and values that each layer of the decoder looks things up in. */
final class WhisperEncoder {
	private static final class Layer { Buf[] norms = new Buf[4]; Linear qkv, out, up, down; }
	final int frames, dim4, heads;
	private final int mels4;
	private final Linear conv1, conv2; private final Buf places, normWeight, normBias; private final Layer[] layers;
	private final Buf wide, x, normed, qkv, scores, middle;

	WhisperEncoder(Gguf file, Weights w) {
		frames = file.integer("audio.context"); dim4 = file.integer("audio.state") / 4; heads = file.integer("audio.heads"); mels4 = file.integer("mels") / 4;
		conv1 = w.convolution("encoder.conv1"); conv2 = w.convolution("encoder.conv2"); places = w.vector("encoder.positional_embedding");
		normWeight = w.vector("encoder.ln_post.weight"); normBias = w.vector("encoder.ln_post.bias"); layers = new Layer[file.integer("audio.layers")];
		for (int i = 0; i < layers.length; i++) {
			var l = layers[i] = new Layer(); var p = "encoder.blocks." + i + ".";
			l.norms[0] = w.vector(p + "attn_ln.weight"); l.norms[1] = w.vector(p + "attn_ln.bias"); l.norms[2] = w.vector(p + "mlp_ln.weight"); l.norms[3] = w.vector(p + "mlp_ln.bias");
			l.qkv = w.linear(p + "attn.query", p + "attn.key", p + "attn.value"); l.out = w.linear(p + "attn.out"); l.up = w.linear(p + "mlp.0"); l.down = w.linear(p + "mlp.2");
		}
		x = Gpu.room4((long) frames * dim4); normed = Gpu.room4((long) frames * dim4); middle = Gpu.room4(2L * frames * dim4); qkv = Gpu.room4((frames + 3L) * dim4 * 3);
		wide = Gpu.room4((long) frames * Math.max(dim4 * 4, Math.max(dim4 * 3, mels4 * 6))); scores = Gpu.room4((long) heads * frames * ((frames + 3) / 4));
	}

	private void norm(Buf weight, Buf bias) { Gpu.in(weight); Gpu.in(bias); Gpu.in(x); Gpu.out(normed); Gpu.arg(frames); Gpu.arg(dim4); Gpu.run(Shaders.NORM, frames, 1, 1); }
	private void gather(int shader, Buf from, int rows, int width4, int step, int count) {
		Gpu.in(from); Gpu.out(wide); Gpu.arg(rows); Gpu.arg(width4); Gpu.arg(step); Gpu.arg(count); Gpu.run(shader, (width4 * 3 + 63) / 64, rows, 1);
	}

	/** Leaves the result in normed. */
	Buf run(Buf mel) {
		var cells = (frames + 3) / 4;
		gather(Shaders.GATHER_MEL, mel, 2 * frames, mels4, 1, 2 * frames); conv1.run(wide, middle, 2 * frames, Linear.GELU, 0);
		gather(Shaders.GATHER, middle, frames, dim4, 2, 2 * frames); conv2.run(wide, x, frames, Linear.GELU, 0);
		Gpu.in(places); Gpu.out(x); Gpu.arg(frames * dim4); Gpu.run(Shaders.ADD, 64, (frames * dim4 + 4095) / 4096, 1);
		for (var l : layers) {
			norm(l.norms[0], l.norms[1]); l.qkv.run(normed, qkv, frames, Linear.NONE, 0);
			Gpu.in(qkv); Gpu.out(scores); Gpu.arg(frames); Gpu.arg(cells); Gpu.arg(dim4); Gpu.arg(dim4 / heads); Gpu.arg(0); Gpu.arg((float) (1 / Math.sqrt(dim4 / heads * 4)));
			Gpu.run(Shaders.DOTS, (cells + 7) / 8, (cells + 7) / 8, heads);
			Gpu.out(scores); Gpu.arg(frames); Gpu.arg(cells); Gpu.run(Shaders.SOFT_MAX, frames, heads, 1);
			Gpu.in(scores); Gpu.in(qkv); Gpu.out(middle); Gpu.arg(frames); Gpu.arg(frames); Gpu.arg(cells); Gpu.arg(dim4); Gpu.arg(dim4 / heads); Gpu.run(Shaders.MIX, (dim4 + 7) / 8, (frames + 31) / 32, 1);
			l.out.run(middle, x, frames, Linear.NONE, 1);
			norm(l.norms[2], l.norms[3]); l.up.run(normed, wide, frames, Linear.GELU, 0); l.down.run(wide, x, frames, Linear.NONE, 1);
		}
		norm(normWeight, normBias); return normed;
	}
}
