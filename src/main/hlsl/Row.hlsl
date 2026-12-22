// variants: Row RowQ8=Q8:1
// Mm for a single row: 128 threads share the inputs of 64 outputs, as one after the other would take long
Buffer<float4> w : register(t0);
StructuredBuffer<float4> x : register(t1);
Buffer<float4> bias : register(t2);
#ifdef Q8
Buffer<float4> scale : register(t3);
#endif
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint in4, out4, offset, activation; float alpha; uint hasBias; };
groupshared float4 part[128];

float4 finish(float4 v) {
	if (activation == 3) return 0.5 * v * (1 + tanh(clamp(0.7978846 * (v + 0.044715 * v * v * v), -15, 15)));
	return v;
}

[numthreads(16, 8, 1)] void main(uint3 g : SV_GroupID, uint3 t : SV_GroupThreadID) {
	uint o = g.x * 16 + t.x, wi = g.x * 64 * in4 + t.x * 4, k;
	float4 a = 0;
#ifdef Q8
	for (uint block = t.y; block < in4 / 8; block += 8) {
		float4 b = 0;
		[loop] for (k = block * 8; k < block * 8 + 8; k++) { uint i = wi + k * 64; float4x4 m = { w[i], w[i + 1], w[i + 2], w[i + 3] }; b += mul(m, x[k]); }
		a += b * scale[o * (in4 / 8) + block];
	}
#else
	for (k = t.y; k < in4; k += 8) { uint i = wi + k * 64; float4x4 m = { w[i], w[i + 1], w[i + 2], w[i + 3] }; a += mul(m, x[k]); }
#endif
	part[t.y * 16 + t.x] = a;
	GroupMemoryBarrierWithGroupSync();
	if (t.y > 0 || o >= out4) return;
	a = hasBias ? bias[o] : 0;
	[unroll] for (k = 0; k < 8; k++) a += part[k * 16 + t.x];
	a = finish(a);
	result[offset + o] = alpha != 0 ? result[offset + o] + alpha * a : a;
}
