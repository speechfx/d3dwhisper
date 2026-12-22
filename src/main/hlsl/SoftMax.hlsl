// softmax of each row of scores, in place; one group a row
RWStructuredBuffer<float4> scores : register(u0);
cbuffer P : register(b0) { uint valid, valid4; };
groupshared float part[64];

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	uint row = (g.y * valid + g.x) * valid4, i, n;
	float4 last = valid4 * 4 == valid ? 1 : (uint4(0, 1, 2, 3) < (valid & 3));
	float m = -1e30;
	for (i = t; i < valid4; i += 64) {
		float4 s = scores[row + i];
		if (i == valid4 - 1) s = last ? s : -1e30;
		m = max(m, max(max(s.x, s.y), max(s.z, s.w)));
	}
	part[t] = m;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (n = 32; n > 0; n >>= 1) { if (t < n) part[t] = max(part[t], part[t + n]); GroupMemoryBarrierWithGroupSync(); }
	m = part[0];
	GroupMemoryBarrierWithGroupSync();
	float sum = 0;
	for (i = t; i < valid4; i += 64) {
		float4 e = exp(scores[row + i] - m);
		if (i == valid4 - 1) e *= last;
		scores[row + i] = e; sum += dot(e, 1);
	}
	part[t] = sum;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (n = 32; n > 0; n >>= 1) { if (t < n) part[t] += part[t + n]; GroupMemoryBarrierWithGroupSync(); }
	float f = 1 / part[0];
	for (i = t; i < valid4; i += 64) scores[row + i] *= f;
}
