// out[q] = sum over k of probability[head][q][k] * value[k]. Every thread makes 4 queries by 4 channels; rows past the valid ones are zero.
StructuredBuffer<float4> scores : register(t0);
StructuredBuffer<float4> qkv : register(t1);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint rows, valid, valid4, dim4, head4; };

[numthreads(8, 8, 1)] void main(uint3 at : SV_DispatchThreadID) {
	uint q = at.y * 4;
	if (q >= rows || at.x >= dim4) return;
	uint4 s = ((at.x / head4) * valid + q + uint4(0, 1, 2, 3)) * valid4;
	uint value = dim4 * 2 + at.x, step = dim4 * 3;
	float4 a0 = 0, a1 = 0, a2 = 0, a3 = 0;
	for (uint k = 0; k < valid4; k++) {
		float4x4 m = { qkv[value], qkv[value + step], qkv[value + 2 * step], qkv[value + 3 * step] };
		value += 4 * step;
		if (k == valid4 - 1 && (valid & 3)) [unroll] for (uint j = 0; j < 4; j++) if (k * 4 + j >= valid) m[j] = 0;
		a0 += mul(scores[s.x + k], m); a1 += mul(scores[s.y + k], m); a2 += mul(scores[s.z + k], m); a3 += mul(scores[s.w + k], m);
	}
	float4 r[4] = { a0, a1, a2, a3 };
	for (uint i = 0; i < 4 && q + i < rows; i++) result[(q + i) * dim4 + at.x] = q + i < valid ? r[i] : 0;
}
