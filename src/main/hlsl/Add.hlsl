// x += fixed numbers
Buffer<float4> y : register(t0);
RWStructuredBuffer<float4> x : register(u0);
cbuffer P : register(b0) { uint count; };
[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) { uint i = at.y * 4096 + at.x; if (i < count) x[i] += y[i]; }
