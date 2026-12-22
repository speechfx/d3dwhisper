// variants: Scores Dots=PLAIN:1
// Transformer-XL scores before softmax: ((q + u) . k + (q + v) . position[q - k]) * scale. Every thread makes 4 queries by 4 keys of one head.
StructuredBuffer<float4> qkv : register(t0);
#ifndef PLAIN
StructuredBuffer<float4> position : register(t1);
Buffer<float4> u : register(t2);
Buffer<float4> v : register(t3);
#endif
RWStructuredBuffer<float4> scores : register(u0);
cbuffer P : register(b0) { uint valid, valid4, dim4, head4, zero; float factor; };

[numthreads(8, 8, 1)] void main(uint3 at : SV_DispatchThreadID) {
	uint q = at.y * 4, k = at.x * 4, h = at.z * head4;
	if (q >= valid || k >= valid) return;
	uint4 qi = (q + uint4(0, 1, 2, 3)) * dim4 * 3 + h;
	uint4 ki = (k + uint4(0, 1, 2, 3)) * dim4 * 3 + dim4 + h;
	uint p = (zero + k - q - 3) * dim4 + h;
	float4 a0 = 0, a1 = 0, a2 = 0, a3 = 0;
	for (uint i = 0; i < head4; i++) {
#ifndef PLAIN
		float4 ui = u[h + i], vi = v[h + i];
#endif
		float4 q0 = qkv[qi.x + i], q1 = qkv[qi.y + i], q2 = qkv[qi.z + i], q3 = qkv[qi.w + i];
		float4x4 m = { qkv[ki.x + i], qkv[ki.y + i], qkv[ki.z + i], qkv[ki.w + i] };
#ifdef PLAIN
		a0 += mul(m, q0); a1 += mul(m, q1); a2 += mul(m, q2); a3 += mul(m, q3);
#else
		float4 p0 = position[p + i], p1 = position[p + dim4 + i], p2 = position[p + 2 * dim4 + i], p3 = position[p + 3 * dim4 + i], p4 = position[p + 4 * dim4 + i], p5 = position[p + 5 * dim4 + i], p6 = position[p + 6 * dim4 + i];
		float4x4 m0 = { p3, p4, p5, p6 }, m1 = { p2, p3, p4, p5 }, m2 = { p1, p2, p3, p4 }, m3 = { p0, p1, p2, p3 };
		a0 += mul(m, q0 + ui) + mul(m0, q0 + vi);
		a1 += mul(m, q1 + ui) + mul(m1, q1 + vi);
		a2 += mul(m, q2 + ui) + mul(m2, q2 + vi);
		a3 += mul(m, q3 + ui) + mul(m3, q3 + vi);
#endif
	}
	uint o = (at.z * valid + q) * valid4 + at.x;
	float4 r[4] = { a0, a1, a2, a3 };
	for (uint j = 0; j < 4 && q + j < valid; j++, o += valid4) scores[o] = r[j] * factor;
}
