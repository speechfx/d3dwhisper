// The joint network's side of the prediction: w . hidden + bias. One group makes 16 outputs.
Buffer<float4> w : register(t0);
Buffer<float4> bias : register(t1);
StructuredBuffer<float4> memory : register(t2);
StructuredBuffer<int> state : register(t3);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint hidden4, layers; };
groupshared float4 part[64];
#include "State.hlsli"

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	if (!state[NEED] || state[DONE]) return;
	uint from = ((1 - state[HALF]) * layers + layers - 1) * 2 * hidden4;
	uint slice = t & 15, o = g.x * 4 + (t >> 4);
	uint4 row = (o * 4 + uint4(0, 1, 2, 3)) * hidden4;
	float4 s = 0;
	for (uint k = slice; k < hidden4; k += 16) {
		float4x4 a = { w[row.x + k], w[row.y + k], w[row.z + k], w[row.w + k] };
		s += mul(a, memory[from + k]);
	}
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (uint n = 8; n > 0; n >>= 1) { if (slice < n) part[t] += part[t + n]; GroupMemoryBarrierWithGroupSync(); }
	if (slice == 0) result[o] = part[t] + bias[o];
}
