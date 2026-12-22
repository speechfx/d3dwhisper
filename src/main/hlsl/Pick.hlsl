// Chooses the next token by Whisper's rules for times: they come in pairs, never go back, and win when all of them together are likelier than any text
StructuredBuffer<float4> best : register(t0);
StructuredBuffer<float> sums : register(t1);
RWStructuredBuffer<int> tokens : register(u0);
cbuffer P : register(b0) { uint groups; int position, prompt, end, times, vocabulary; };
groupshared float4 part[64];
groupshared float total[64];
#include "Tokens.hlsli"

[numthreads(64, 1, 1)] void main(uint t : SV_GroupIndex) {
	float4 r = float4(-1e30, 0, -1e30, 0); float sum = 0; uint i;
	for (i = t; i < groups; i += 64) { float4 b = best[i]; if (b.x > r.x) r.xy = b.xy; if (b.z > r.z) r.zw = b.zw; sum += sums[i]; }
	part[t] = r; total[t] = sum;
	GroupMemoryBarrierWithGroupSync();
	if (t) return;
	for (i = 1; i < 64; i++) { float4 b = part[i]; if (b.x > r.x) r.xy = b.xy; if (b.z > r.z) r.zw = b.zw; sum += total[i]; }
	if (tokens[DONE]) { tokens[position + 1] = end; return; }
	bool isTime = sum > 0 && log(sum) > r.x || r.z > r.x; int token = isTime ? (int) r.w : (int) r.y;
	tokens[position + 1] = token;
	if (token == end) { tokens[DONE] = 1; return; }
	if (token < times) { tokens[TEXT] = 1; tokens[TIME_FROM] = tokens[LAST_TIME] + 1; tokens[TIME_TO] = vocabulary; return; }
	bool pair = position + 1 == prompt || tokens[position] >= times;
	tokens[LAST_TIME] = token; tokens[TEXT] = pair ? 1 : 0; tokens[TIME_FROM] = token; tokens[TIME_TO] = pair ? 0 : vocabulary;
}
