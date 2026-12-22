// [time][frequency][channel] to [time][channel][frequency]; frames past the valid ones are zero
StructuredBuffer<float4> x : register(t0);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint rows, valid, f3, channels4; };

[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) {
	uint width = f3 * channels4;
	if (at.x >= width) return;
	float4 r = 0;
	if (at.y < valid) [unroll] for (uint i = 0; i < 4; i++) {
		uint n = at.x * 4 + i, c = n / f3;
		r[i] = x[(at.y * f3 + n % f3) * channels4 + c / 4][c % 4];
	}
	result[at.y * width + at.x] = r;
}
