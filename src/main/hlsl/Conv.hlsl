// The middle of the convolution module: GLU, depthwise convolution over time, batch norm as scale and shift, SiLU
StructuredBuffer<float4> x : register(t0);
Buffer<float4> taps : register(t1);
Buffer<float4> scale : register(t2);
Buffer<float4> shift : register(t3);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint rows, valid, dim4, kernel; };

[numthreads(8, 8, 1)] void main(uint3 at : SV_DispatchThreadID) {
	if (at.y >= rows || at.x >= dim4) return;
	float4 s = 0;
	for (uint k = 0; k < kernel; k++) {
		int t = (int) (at.y + k) - (int) (kernel / 2);
		if (t < 0 || t >= (int) valid) continue;
		uint i = t * dim4 * 2 + at.x;
		s += taps[k * dim4 + at.x] * x[i] / (1 + exp(-x[i + dim4]));
	}
	s = s * scale[at.x] + shift[at.x];
	result[at.y * dim4 + at.x] = s / (1 + exp(-s));
}
