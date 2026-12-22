// One layer of the prediction network, one step. Reads the kept half of the memory, writes the other half. One group makes 4 units.
Buffer<float4> wi : register(t0);
Buffer<float4> wh : register(t1);
Buffer<float4> bias : register(t2);
Buffer<float4> embed : register(t3);
RWStructuredBuffer<float4> memory : register(u0);
StructuredBuffer<int> state : register(t4);
cbuffer P : register(b0) { uint hidden4, layer, layers; };
groupshared float4 part[64];
#include "State.hlsli"

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	if (!state[NEED] || state[DONE]) return;
	uint kept = state[HALF] * layers * 2 * hidden4, other = (1 - state[HALF]) * layers * 2 * hidden4;
	uint from = kept + layer * 2 * hidden4, below = other + (layer - 1) * 2 * hidden4;
	bool zero = state[ZERO]; int token = state[LAST];
	uint slice = t & 15, gate = t >> 4;
	uint4 row = ((gate * hidden4 + g.x) * 4 + uint4(0, 1, 2, 3)) * hidden4;
	float4 s = 0;
	for (uint k = slice; k < hidden4; k += 16) {
		float4 x = layer > 0 ? memory[below + k] : token < 0 ? 0 : embed[token * hidden4 + k];
		float4 h = zero ? 0 : memory[from + k];
		float4x4 a = { wi[row.x + k], wi[row.y + k], wi[row.z + k], wi[row.w + k] };
		float4x4 b = { wh[row.x + k], wh[row.y + k], wh[row.z + k], wh[row.w + k] };
		s += mul(a, x) + mul(b, h);
	}
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (uint n = 8; n > 0; n >>= 1) { if (slice < n) part[t] += part[t + n]; GroupMemoryBarrierWithGroupSync(); }
	if (t) return;
	float4 z[4] = { part[0], part[16], part[32], part[48] };
	[unroll] for (uint i = 0; i < 4; i++) z[i] += bias[i * hidden4 + g.x];
	float4 cell = zero ? 0 : memory[from + hidden4 + g.x];
	cell = cell / (1 + exp(-z[1])) + tanh(z[2]) / (1 + exp(-z[0]));
	uint to = other + layer * 2 * hidden4 + g.x;
	memory[to + hidden4] = cell;
	memory[to] = tanh(cell) / (1 + exp(-z[3]));
}
