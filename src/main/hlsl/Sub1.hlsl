// The first two convolutions of the subsampling in one: 3x3 stride 2 to all channels, ReLU, then depthwise 3x3 stride 2
StructuredBuffer<float> mel : register(t0);
Buffer<float4> taps0 : register(t1);
Buffer<float4> bias0 : register(t2);
Buffer<float4> taps1 : register(t3);
Buffer<float4> bias1 : register(t4);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { int frames, mels, t1, f1, t2, f2, channels4; };

[numthreads(8, 4, 2)] void main(uint3 at : SV_DispatchThreadID) {
	int c = at.x, f = at.y, t = at.z;
	if (c >= channels4 || f >= f2 || t >= t2) return;
	float4 sum = bias1[c];
	for (int a = 0; a < 9; a++) {
		int it = 2 * t - 1 + a / 3, jf = 2 * f - 1 + a % 3;
		if (it < 0 || it >= t1 || jf < 0 || jf >= f1) continue;
		float4 s = bias0[c];
		for (int b = 0; b < 9; b++) {
			int mt = 2 * it - 1 + b / 3, mf = 2 * jf - 1 + b % 3;
			if (mt >= 0 && mt < frames && mf >= 0 && mf < mels) s += taps0[b * channels4 + c] * mel[mt * mels + mf];
		}
		sum += taps1[a * channels4 + c] * max(s, 0);
	}
	result[(t * f2 + f) * channels4 + c] = sum;
}
