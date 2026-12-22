// The vector of the token at a position, plus the position's own
Buffer<float4> embedding : register(t0);
Buffer<float4> places : register(t1);
StructuredBuffer<int> tokens : register(t2);
RWStructuredBuffer<float4> x : register(u0);
cbuffer P : register(b0) { uint dim4, position; };
[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) { if (at.x < dim4) x[at.x] = embedding[tokens[position] * dim4 + at.x] + places[position * dim4 + at.x]; }
