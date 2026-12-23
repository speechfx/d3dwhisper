package littlejlib.d3dwhisper;

import j2n.*;

/** One layer of the Conformer for the processor. */
final class CpuBlock {
	final Address weight1, bias1, weightA, biasA, weightC, biasC, weight2, bias2, weightEnd, biasEnd, u, v, taps, scale, shift;
	final Grid up1, down1, qkv, position, attended, spread, joined, up2, down2;
	/** The relative positions, projected for this layer: whole numbers, and a scale for each row and head. */
	Address places = Win.none(), placeScales = Win.none();

	CpuBlock(Gguf file, Weights w, String p, int dim, int kernel) {
		weight1 = w.host(p + "norm_feed_forward1.weight"); bias1 = w.host(p + "norm_feed_forward1.bias"); weightA = w.host(p + "norm_self_att.weight"); biasA = w.host(p + "norm_self_att.bias");
		weightC = w.host(p + "norm_conv.weight"); biasC = w.host(p + "norm_conv.bias"); weight2 = w.host(p + "norm_feed_forward2.weight"); bias2 = w.host(p + "norm_feed_forward2.bias"); weightEnd = w.host(p + "norm_out.weight"); biasEnd = w.host(p + "norm_out.bias");
		up1 = Grid.of(file, false, p + "feed_forward1.linear1"); down1 = Grid.of(file, false, p + "feed_forward1.linear2"); up2 = Grid.of(file, false, p + "feed_forward2.linear1"); down2 = Grid.of(file, false, p + "feed_forward2.linear2");
		var a = p + "self_attn."; qkv = Grid.of(file, false, a + "linear_q", a + "linear_k", a + "linear_v"); position = Grid.of(file, false, a + "linear_pos"); attended = Grid.of(file, false, a + "linear_out"); u = w.host(a + "pos_bias_u"); v = w.host(a + "pos_bias_v");
		var c = p + "conv."; spread = Grid.of(file, false, c + "pointwise_conv1"); joined = Grid.of(file, false, c + "pointwise_conv2");
		var from = w.host(c + "depthwise_conv.weight"); taps = Win.room((long) dim * kernel * 4);
		for (int i = 0; i < dim; i++) for (int k = 0; k < kernel; k++) taps.add((k * dim + i) * 4).putFloat(from.add((i * kernel + k) * 4).getFloat());
		scale = Win.room(dim * 4L); shift = Win.room(dim * 4L); Block.level(w, c, dim, scale, shift); Win.free(from);
	}
}
