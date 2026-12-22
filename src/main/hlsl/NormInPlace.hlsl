// LayerNorm of each row, written over it
Buffer<float4> weight : register(t0);
Buffer<float4> bias : register(t1);
RWStructuredBuffer<float4> x : register(u0);
cbuffer P : register(b0) { uint rows, width; };
groupshared float part[64];
#define SUM(t) { [unroll] for (uint n = 32; n > 0; n >>= 1) { if (t < n) part[t] += part[t + n]; GroupMemoryBarrierWithGroupSync(); } }

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	uint row = g.x * width, i;
	float s = 0;
	for (i = t; i < width; i += 64) s += dot(x[row + i], 1);
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	SUM(t)
	float mean = part[0] / (width * 4);
	GroupMemoryBarrierWithGroupSync();
	s = 0;
	for (i = t; i < width; i += 64) { float4 d = x[row + i] - mean; s += dot(d, d); }
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	SUM(t)
	float f = 1 / sqrt(part[0] / (width * 4) + 1e-5);
	for (i = t; i < width; i += 64) x[row + i] = (x[row + i] - mean) * f * weight[i] + bias[i];
}
