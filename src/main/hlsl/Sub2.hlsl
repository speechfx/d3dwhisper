// Depthwise 3x3 convolution with stride 2
StructuredBuffer<float4> x : register(t0);
Buffer<float4> taps : register(t1);
Buffer<float4> bias : register(t2);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { int t2, f2, t3, f3, channels4; };

[numthreads(8, 4, 2)] void main(uint3 at : SV_DispatchThreadID) {
	int c = at.x, f = at.y, t = at.z;
	if (c >= channels4 || f >= f3 || t >= t3) return;
	float4 sum = bias[c];
	for (int a = 0; a < 9; a++) {
		int it = 2 * t - 1 + a / 3, jf = 2 * f - 1 + a % 3;
		if (it >= 0 && it < t2 && jf >= 0 && jf < f2) sum += taps[a * channels4 + c] * x[(it * f2 + jf) * channels4 + c];
	}
	result[(t * f3 + f) * channels4 + c] = sum;
}
