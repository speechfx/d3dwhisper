// Each band to mean 0 and deviation 1 over the windows that hold sound; the others become 0. One group a band.
RWStructuredBuffer<float> x : register(u0);
cbuffer P : register(b0) { uint frames, valid, bands; };
groupshared float part[64];
#define SUM(t) { [unroll] for (uint n = 32; n > 0; n >>= 1) { if (t < n) part[t] += part[t + n]; GroupMemoryBarrierWithGroupSync(); } }

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	float s = 0; uint i;
	for (i = t; i < valid; i += 64) s += x[i * bands + g.x];
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	SUM(t)
	float mean = part[0] / max(valid, 1);
	GroupMemoryBarrierWithGroupSync();
	s = 0;
	for (i = t; i < valid; i += 64) { float d = x[i * bands + g.x] - mean; s += d * d; }
	part[t] = s;
	GroupMemoryBarrierWithGroupSync();
	SUM(t)
	float f = 1 / (sqrt(part[0] / max((int) valid - 1, 1)) + 1e-5);
	for (i = t; i < frames; i += 64) x[i * bands + g.x] = i < valid ? (x[i * bands + g.x] - mean) * f : 0;
}
