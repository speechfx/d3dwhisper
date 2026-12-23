package littlejlib.d3dwhisper;

import j2n.*;



/** Parakeet's encoder, a FastConformer: from the mel picture to one vector for every 80 ms. */
final class Encoder {
	final int dim, dim4, heads, head4, kernel, channels4, bands, feedForward;
	private final boolean scaled;
	private final Block[] blocks;
	private final Buf taps0, bias0, taps1, bias1, taps2, bias2;
	private final Linear mix1, mix2, flatten, projection;
	/** What is worked on, made for a number of frames and made again when more are needed. */
	private Buf first, second, x, normed, wide, qkv, scores, middle;
	Buf result;
	private int room, positions;

	Encoder(Gguf file, Weights w) {
		var p = "parakeet.encoder.";
		dim = file.integer(p + "d_model"); dim4 = dim / 4; heads = file.integer(p + "n_heads"); head4 = dim4 / heads; kernel = file.integer(p + "conv_kernel"); feedForward = file.integer(p + "ff_dim");
		var channels = file.integer(p + "subsampling_conv_channels"); channels4 = channels / 4; bands = file.integer("parakeet.preprocessor.n_mels");
		scaled = file.values.containsKey(p + "xscaling") && file.number(p + "xscaling") != 0;
		var s = "encoder.pre_encode.";
		taps0 = w.taps(s + "conv.0.weight", channels); bias0 = w.vector(s + "conv.0.bias"); taps1 = w.taps(s + "conv.2.weight", channels); bias1 = w.vector(s + "conv.2.bias"); mix1 = w.linear(s + "conv.3");
		taps2 = w.taps(s + "conv.5.weight", channels); bias2 = w.vector(s + "conv.5.bias"); mix2 = w.linear(s + "conv.6"); flatten = w.linear(s + "out");
		blocks = new Block[file.integer(p + "n_layers")];
		for (int i = 0; i < blocks.length; i++) blocks[i] = new Block(w, "encoder.layers." + i + ".", dim);
		projection = w.linear("joint.enc");
	}

	static int half(int n) { return (n - 1) / 2 + 1; }
	static int frames(int melFrames) { return half(half(half(melFrames))); }

	private static Buf again(Buf old, long count) { if (old != null) old.free(); return Gpu.room4(count); }
	private void reserve(int frames) {
		if (frames <= room) return;
		room = (frames + 63) / 64 * 64; long f1 = half(bands), f2 = half((int) f1), f3 = half((int) f2);

		first = again(first, 2L * room * f2 * channels4); second = again(second, 2L * room * f2 * channels4);
		x = again(x, (long) room * dim4); normed = again(normed, (long) room * dim4); middle = again(middle, (long) room * dim4);
		wide = again(wide, (long) room * Math.max(Math.max(feedForward / 4, 2 * dim4), f3 * channels4)); qkv = again(qkv, (long) (room + 3) * 3 * dim4);
		scores = again(scores, (long) heads * room * ((room + 3) / 4)); result = again(result, (long) room * projection.out4);
		place();
	}

	/** The sines and cosines of all distances from room - 1 down to 1 - room, and three rows of rest on both sides, through each layer's own matrix. */
	private void place() {
		positions = room + 3; int rows = 2 * positions - 1; var table = distances(positions, dim);
		var given = Gpu.room4((long) rows * dim4); Gpu.upload(given, table, 0, (long) rows * dim * 4); Win.free(table);
		for (var b : blocks) { b.positions = again(b.positions, (long) (rows + 3) * dim4); b.position.run(given, b.positions, rows, Linear.NONE, 0); }
		given.free();
	}

	/** [distance][dim]: sines and cosines from positions - 1 down to 1 - positions, each turned on from the one before. To be freed by the caller. */
	static Address distances(int positions, int dim) {
		var table = Win.room((2L * positions - 1) * dim * 4);
		for (int i = 0; i < dim / 2; i++) {
			double turn = Win.exp(-2 * i * 9.210340371976184 / dim), c = Win.cos(turn), s = Win.sin(turn), re = 1, im = 0;
			for (int d = 0; d < positions; d++) {
				var ahead = table.add(((long) (positions - 1 - d) * dim + 2 * i) * 4); var behind = table.add(((long) (positions - 1 + d) * dim + 2 * i) * 4);
				behind.putFloat((float) -im); behind.add(4).putFloat((float) re); ahead.putFloat((float) im); ahead.add(4).putFloat((float) re);
				var next = re * c - im * s; im = re * s + im * c; re = next;
			}
		}
		return table;
	}

	/** Leaves the frames, already projected for the joint network, in result, and says how many. */
	int run(Buf mel, int melFrames) {
		int frames = frames(melFrames), valid = frames(melFrames - 1);
		reserve(frames);
		subsample(mel, melFrames, frames, valid);
		for (var b : blocks) {
			feedForward(b, 0, b.up1, b.down1, frames);
			attend(b, frames, valid);
			norm(b, 4, frames); b.spread.run(normed, wide, frames, Linear.NONE, 0); convolve(b, frames, valid); b.joined.run(middle, x, frames, Linear.NONE, 1);
			feedForward(b, 6, b.up2, b.down2, frames);
			Gpu.in(b.norms[8]); Gpu.in(b.norms[9]); Gpu.out(x); Gpu.arg(frames); Gpu.arg(dim4); Gpu.run(Shaders.NORM_IN_PLACE, frames, 1, 1);
		}
		projection.run(x, result, frames, Linear.NONE, 0);
		return frames;
	}

	private void subsample(Buf mel, int melFrames, int frames, int valid) {
		int t1 = half(melFrames), t2 = half(t1), f1 = half(bands), f2 = half(f1), f3 = half(f2);
		Gpu.in(mel); Gpu.in(taps0); Gpu.in(bias0); Gpu.in(taps1); Gpu.in(bias1); Gpu.out(first);
		Gpu.arg(melFrames); Gpu.arg(bands); Gpu.arg(t1); Gpu.arg(f1); Gpu.arg(t2); Gpu.arg(f2); Gpu.arg(channels4);
		Gpu.run(Shaders.SUB1, (channels4 + 7) / 8, (f2 + 3) / 4, (t2 + 1) / 2);
		mix1.run(first, second, t2 * f2, Linear.RELU, 0);
		Gpu.in(second); Gpu.in(taps2); Gpu.in(bias2); Gpu.out(first);
		Gpu.arg(t2); Gpu.arg(f2); Gpu.arg(frames); Gpu.arg(f3); Gpu.arg(channels4);
		Gpu.run(Shaders.SUB2, (channels4 + 7) / 8, (f3 + 3) / 4, (frames + 1) / 2);
		mix2.run(first, second, frames * f3, Linear.RELU, 0);
		Gpu.in(second); Gpu.out(wide); Gpu.arg(frames); Gpu.arg(valid); Gpu.arg(f3); Gpu.arg(channels4);
		Gpu.run(Shaders.FLAT, (f3 * channels4 + 63) / 64, frames, 1);
		flatten.run(wide, x, frames, Linear.NONE, 0);
	}

	private void norm(Block b, int which, int frames) {
		Gpu.in(b.norms[which]); Gpu.in(b.norms[which + 1]); Gpu.in(x); Gpu.out(normed); Gpu.arg(frames); Gpu.arg(dim4); Gpu.run(Shaders.NORM, frames, 1, 1);
	}
	private void feedForward(Block b, int norm, Linear up, Linear down, int frames) {
		norm(b, norm, frames); up.run(normed, wide, frames, Linear.SILU, 0); down.run(wide, x, frames, Linear.NONE, 0.5f);
	}
	private void attend(Block b, int frames, int valid) {
		var valid4 = (valid + 3) / 4;
		norm(b, 2, frames); b.qkv.run(normed, qkv, frames, Linear.NONE, 0);
		Gpu.in(qkv); Gpu.in(b.positions); Gpu.in(b.u); Gpu.in(b.v); Gpu.out(scores);
		Gpu.arg(valid); Gpu.arg(valid4); Gpu.arg(dim4); Gpu.arg(head4); Gpu.arg(positions - 1); Gpu.arg((float) (1 / Math.sqrt(head4 * 4)));
		Gpu.run(Shaders.SCORES, (valid4 + 7) / 8, (valid4 + 7) / 8, heads);
		Gpu.out(scores); Gpu.arg(valid); Gpu.arg(valid4); Gpu.run(Shaders.SOFT_MAX, valid, heads, 1);
		Gpu.in(scores); Gpu.in(qkv); Gpu.out(middle); Gpu.arg(frames); Gpu.arg(valid); Gpu.arg(valid4); Gpu.arg(dim4); Gpu.arg(head4);
		Gpu.run(Shaders.MIX, (dim4 + 7) / 8, (frames + 31) / 32, 1);
		b.attended.run(middle, x, frames, Linear.NONE, 1);
	}
	private void convolve(Block b, int frames, int valid) {
		Gpu.in(wide); Gpu.in(b.taps); Gpu.in(b.scale); Gpu.in(b.shift); Gpu.out(middle); Gpu.arg(frames); Gpu.arg(valid); Gpu.arg(dim4); Gpu.arg(kernel);
		Gpu.run(Shaders.CONV, (dim4 + 7) / 8, (frames + 7) / 8, 1);
	}
}
