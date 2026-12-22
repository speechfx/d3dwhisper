// How well each token fits, 64 tokens a group: keeps the best text token, the best time, and the sum over times
Buffer<float4> embedding : register(t0);
StructuredBuffer<float4> x : register(t1);
StructuredBuffer<int> tokens : register(t2);
RWStructuredBuffer<float4> best : register(u0);
RWStructuredBuffer<float> sums : register(u1);
cbuffer P : register(b0) { uint dim4, vocabulary; int end; };
groupshared float4 part[64];
#include "Tokens.hlsli"

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	uint slice = t >> 4, unit = t & 15, i; int o = (g.x * 16 + unit) * 4;
	uint4 row = (o + uint4(0, 1, 2, 3)) * dim4; float4 s = 0;
	for (uint k = slice; k < dim4; k += 4) { float4x4 a = { embedding[row.x + k], embedding[row.y + k], embedding[row.z + k], embedding[row.w + k] }; s += mul(a, x[k]); }
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	if (t) { if (t > 15) return; }
	else {
		float4 r = float4(-1e30, 0, -1e30, 0); float sum = 0; int from = g.x * 64; bool text = tokens[TEXT] > 0, over = tokens[TEXT] >= 0;
		for (i = 0; i < 64; i++) {
			int n = from + i; if (n >= (int) vocabulary) break;
			uint u = i / 4, c = i % 4; float l = part[u][c] + part[u + 16][c] + part[u + 32][c] + part[u + 48][c];
			if (n < end ? text : n == end ? over : false) { if (l > r.x) r.xy = float2(l, n); }
			else if (n >= tokens[TIME_FROM] && n < tokens[TIME_TO]) { sum += exp(l); if (l > r.z) r.zw = float2(l, n); }
		}
		best[g.x] = r; sums[g.x] = sum;
	}
}
