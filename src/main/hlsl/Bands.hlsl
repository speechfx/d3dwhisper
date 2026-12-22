// The model's filters over the frequencies, as logarithms: [window][band]
StructuredBuffer<float> spectrum : register(t0);
Buffer<float> filters : register(t1);
StructuredBuffer<int> ranges : register(t2);
RWStructuredBuffer<float> result : register(u0);
cbuffer P : register(b0) { uint bands, bins; float guard; uint decimal; };

[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) {
	if (at.x >= bands) return;
	float s = 0; uint to = ranges[at.x * 2 + 1];
	for (uint b = ranges[at.x * 2]; b < to; b++) s += spectrum[at.y * bins + b] * filters[at.x * bins + b];
	result[at.y * bands + at.x] = decimal ? log(max(s, guard)) * 0.4342944819 : log(s + guard);
}
