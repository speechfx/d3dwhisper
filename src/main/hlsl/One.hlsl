// Attention of one query to all keys, whole: scores, softmax and mix. One group a head of 64 channels; keys and values lie side by side.
StructuredBuffer<float4> query : register(t0);
StructuredBuffer<float4> kv : register(t1);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint keys, dim4; };
groupshared float score[1536];
groupshared float4 part[64];

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	uint h = g.x * 16, k, i, n; float m = -1e30;
	for (k = t; k < keys; k += 64) {
		float s = 0; uint at = k * dim4 * 2 + h;
		for (i = 0; i < 16; i++) s += dot(query[h + i], kv[at + i]);
		s *= 0.125; score[k] = s; m = max(m, s);
	}
	part[t] = m;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (n = 32; n > 0; n >>= 1) { if (t < n) part[t].x = max(part[t].x, part[t + n].x); GroupMemoryBarrierWithGroupSync(); }
	m = part[0].x;
	GroupMemoryBarrierWithGroupSync();
	float sum = 0;
	for (k = t; k < keys; k += 64) { score[k] = exp(score[k] - m); sum += score[k]; }
	part[t] = sum;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (n = 32; n > 0; n >>= 1) { if (t < n) part[t].x += part[t + n].x; GroupMemoryBarrierWithGroupSync(); }
	sum = part[0].x;
	GroupMemoryBarrierWithGroupSync();
	uint c = t & 15; float4 v = 0;
	for (k = t >> 4; k < keys; k += 4) v += score[k] * kv[k * dim4 * 2 + dim4 + h + c];
	part[t] = v;
	GroupMemoryBarrierWithGroupSync();
	if (t < 16) result[h + c] = (part[t] + part[t + 16] + part[t + 32] + part[t + 48]) / sum;
}
