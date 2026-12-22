// variants: Mm MmQ8=Q8:1
// out[row][o] = activation(sum over i of x[row][i] * w[o][i] + bias[o]), or added to what is there. Every thread makes 8 rows of 4 outputs.
// The weights lie in panels of 64 outputs, [panel][4 inputs][output], so that the threads of a group read side by side: up to twice as fast as rows on an RTX 3060, see tools/kernels.
#define ROWS 8
Buffer<float4> w : register(t0);
StructuredBuffer<float4> x : register(t1);
Buffer<float4> bias : register(t2);
#ifdef Q8
Buffer<float4> scale : register(t3);
#endif
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint rows, in4, out4, stride, offset, activation; float alpha; uint hasBias, across; };

float4 finish(float4 v) {
	if (activation == 1) return max(v, 0);
	if (activation == 2) return v / (1 + exp(-v));
	if (activation == 3) return 0.5 * v * (1 + tanh(clamp(0.7978846 * (v + 0.044715 * v * v * v), -15, 15)));
	return v;
}

// Groups run in the order x, y, z: first across the rows of a piece that fits the card's cache, then to the next outputs, so that weights are fetched once for many rows.
[numthreads(16, 2, 1)] void main(uint3 g : SV_GroupID, uint3 t : SV_GroupThreadID) {
	uint2 at = uint2(g.y * 16 + t.x, (g.z * across + g.x) * 2 + t.y);
	uint row = at.y * ROWS, r;
	if (row >= rows || at.x >= out4) return;
	float4 a[ROWS];
	[unroll] for (r = 0; r < ROWS; r++) a[r] = 0;
	uint wi = g.y * 64 * in4 + t.x * 4, xi = row * in4;
#ifdef Q8
	uint s = at.x * (in4 / 8);
	for (uint block = 0; block < in4 / 8; block++) {
		float4 f = scale[s++];
		[loop] for (uint k = 0; k < 8; k++, wi += 64, xi++) {
			float4x4 m = { w[wi] * f.x, w[wi + 1] * f.y, w[wi + 2] * f.z, w[wi + 3] * f.w };
			[unroll] for (r = 0; r < ROWS; r++) a[r] += mul(m, x[xi + r * in4]);
		}
	}
#else
	for (uint k = 0; k < in4; k++, wi += 64, xi++) {
		float4x4 m = { w[wi], w[wi + 1], w[wi + 2], w[wi + 3] };
		[unroll] for (r = 0; r < ROWS; r++) a[r] += mul(m, x[xi + r * in4]);
	}
#endif
	float4 b = hasBias ? bias[at.x] : 0;
	uint o = offset + row * stride + at.x;
	[unroll] for (r = 0; r < ROWS; r++) if (row + r < rows) { float4 v = finish(a[r] + b); result[o + r * stride] = alpha != 0 ? result[o + r * stride] + alpha * v : v; }
}
