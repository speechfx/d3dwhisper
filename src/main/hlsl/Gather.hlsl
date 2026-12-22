// variants: Gather GatherMel=SCALAR:1
// Three neighbours in time side by side, so that a convolution of width 3 is a matrix product
#ifdef SCALAR
StructuredBuffer<float> x : register(t0);
float4 load(uint i) { i *= 4; return float4(x[i], x[i + 1], x[i + 2], x[i + 3]); }
#else
StructuredBuffer<float4> x : register(t0);
float4 load(uint i) { return x[i]; }
#endif
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { int rows, width4, step, from; };

[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) {
	int c = at.x, row = at.y; if (c >= width4 * 3) return;
	int t = row * step + c / (uint) width4 - 1;
	result[row * width4 * 3 + c] = t < 0 || t >= from ? 0 : load(t * width4 + c % (uint) width4);
}
