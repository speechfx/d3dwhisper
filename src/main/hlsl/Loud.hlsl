// Whisper's picture: nothing quieter than 80 dB below the loudest, and then around zero. First pass: the loudest of each window. Second: the change.
RWStructuredBuffer<float> x : register(u0);
RWStructuredBuffer<float> loudest : register(u1);
cbuffer P : register(b0) { uint frames, bands, second; };
groupshared float part[64];

[numthreads(64, 1, 1)] void main(uint3 g : SV_GroupID, uint t : SV_GroupIndex) {
	float m = -1e30; uint i;
	if (second) for (i = t; i < frames; i += 64) m = max(m, loudest[i]);
	else for (i = t; i < bands; i += 64) m = max(m, x[g.x * bands + i]);
	part[t] = m;
	GroupMemoryBarrierWithGroupSync();
	[unroll] for (uint n = 32; n > 0; n >>= 1) { if (t < n) part[t] = max(part[t], part[t + n]); GroupMemoryBarrierWithGroupSync(); }
	if (!second) { if (t == 0) loudest[g.x] = part[0]; return; }
	for (i = t; i < bands; i += 64) x[g.x * bands + i] = (max(x[g.x * bands + i], part[0] - 8) + 4) / 4;
}
