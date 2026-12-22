// relu(frame + prediction) times the joint network's matrix. One group makes 64 outputs and keeps the best token of them.
Buffer<float4> w : register(t0);
Buffer<float4> bias : register(t1);
StructuredBuffer<float4> frames : register(t2);
StructuredBuffer<float4> predicted : register(t3);
StructuredBuffer<int> state : register(t4);
RWStructuredBuffer<float4> best : register(u0);
cbuffer P : register(b0) { uint joint4, tokens, durations, first; };
groupshared float4 part[64];
#include "State.hlsli"

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	if (state[DONE]) return;
	uint slice = t >> 4, unit = t & 15, o = (g.x * 16 + unit) * 4, i;
	uint4 row = (o + uint4(0, 1, 2, 3)) * joint4;
	uint frame = (state[FRAME] - first) * joint4;
	float4 s = 0;
	for (uint k = slice; k < joint4; k += 4) {
		float4x4 a = { w[row.x + k], w[row.y + k], w[row.z + k], w[row.w + k] };
		s += mul(a, max(frames[frame + k] + predicted[k], 0));
	}
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	if (slice == 0) {
		s = part[t] + part[t + 16] + part[t + 32] + part[t + 48] + bias[o / 4];
		float4 r = float4(-1e30, 0, -1e30, 0);
		[unroll] for (i = 0; i < 4; i++) {
			if (o + i < tokens) { if (s[i] > r.x) r.xy = float2(s[i], o + i); }
			else if (o + i < tokens + durations) { if (s[i] > r.z) r.zw = float2(s[i], o + i - tokens); }
		}
		part[t] = r;
	}
	GroupMemoryBarrierWithGroupSync();
	if (t) return;
	float4 r = part[0];
	for (i = 1; i < 16; i++) { if (part[i].x > r.x) r.xy = part[i].xy; if (part[i].z > r.z) r.zw = part[i].zw; }
	best[g.x] = r;
}
