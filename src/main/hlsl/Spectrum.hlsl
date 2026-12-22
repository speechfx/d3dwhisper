// The strength of each frequency in each window of the sound: a plain Fourier sum, one group for a window's 64 frequencies
StructuredBuffer<float> sound : register(t0);
Buffer<float> window : register(t1);
Buffer<float> cosine : register(t2);
RWStructuredBuffer<float> result : register(u0);
cbuffer P : register(b0) { int samples, size, hop, bins, power; float emphasis; int reflect; };
groupshared float part[512];

[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID, uint t : SV_GroupIndex) {
	int start = (int) at.y * hop - size / 2;
	for (int n = t; n < size; n += 64) {
		int i = start + n;
		if (reflect) { i = abs(i); if (i >= samples) i = 2 * (samples - 1) - i; }
		part[n] = i < 0 || i >= samples ? 0 : window[n] * (sound[i] - (i > 0 ? emphasis * sound[i - 1] : 0));
	}
	GroupMemoryBarrierWithGroupSync();
	if ((int) at.x >= bins) return;
	float re = 0, im = 0; int quarter = size / 4, turn = 0;
	for (int k = 0; k < size; k++) {
		int other = turn + quarter; if (other >= size) other -= size;
		re += part[k] * cosine[turn]; im += part[k] * cosine[other];
		turn += at.x; if (turn >= size) turn -= size;
	}
	float p = re * re + im * im;
	result[at.y * bins + at.x] = power ? p : sqrt(p);
}
