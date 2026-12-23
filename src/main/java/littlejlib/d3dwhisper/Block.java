package littlejlib.d3dwhisper;

import j2n.*;

/** One layer of the Conformer: half a feed-forward, attention, convolution, the other half. */
final class Block {
	final Buf[] norms = new Buf[10];
	final Linear up1, down1, qkv, position, attended, spread, joined, up2, down2;
	final Buf u, v, taps, scale, shift;
	/** The relative positions, projected for this layer once and kept. */
	Buf positions;

	Block(Weights w, String p, int dim) {
		var names = new String[] { "norm_feed_forward1", "norm_self_att", "norm_conv", "norm_feed_forward2", "norm_out" };
		for (int i = 0; i < 5; i++) { norms[2 * i] = w.vector(p + names[i] + ".weight"); norms[2 * i + 1] = w.vector(p + names[i] + ".bias"); }
		up1 = w.linear(p + "feed_forward1.linear1"); down1 = w.linear(p + "feed_forward1.linear2");
		up2 = w.linear(p + "feed_forward2.linear1"); down2 = w.linear(p + "feed_forward2.linear2");
		var a = p + "self_attn.";
		qkv = w.linear(a + "linear_q", a + "linear_k", a + "linear_v"); position = w.linear(a + "linear_pos"); attended = w.linear(a + "linear_out");
		u = w.vector(a + "pos_bias_u"); v = w.vector(a + "pos_bias_v");
		var c = p + "conv.";
		spread = w.linear(c + "pointwise_conv1"); joined = w.linear(c + "pointwise_conv2"); taps = w.taps(c + "depthwise_conv.weight", dim);
		var a1 = Win.room(dim * 4L); var a2 = Win.room(dim * 4L); level(w, c, dim, a1, a2);
		scale = Gpu.fixed(Gpu.FLOAT4, dim * 4L, a1); shift = Gpu.fixed(Gpu.FLOAT4, dim * 4L, a2); Win.free(a1); Win.free(a2);
	}

	/** Batch norm, and the bias of the convolution before it, as one factor and one summand for each channel. */
	static void level(Weights w, String c, int dim, Address scale, Address shift) {
		var weight = w.host(c + "batch_norm.weight"); var bias = w.host(c + "batch_norm.bias"); var mean = w.host(c + "batch_norm.running_mean"); var spread = w.host(c + "batch_norm.running_var");
		var own = w.has(c + "depthwise_conv.bias") ? w.host(c + "depthwise_conv.bias") : Win.room(dim * 4L);
		for (int i = 0; i < dim * 4; i += 4) {
			var s = (float) (weight.add(i).getFloat() / Math.sqrt(spread.add(i).getFloat() + 1e-5f));
			scale.add(i).putFloat(s); shift.add(i).putFloat(bias.add(i).getFloat() + (own.add(i).getFloat() - mean.add(i).getFloat()) * s);
		}
		Win.free(weight); Win.free(bias); Win.free(mean); Win.free(spread); Win.free(own);
	}
}
