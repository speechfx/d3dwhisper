// The greedy loop over tokens and durations, one turn of it. With groups = 0 it only begins a window.
StructuredBuffer<float4> best : register(t0);
RWStructuredBuffer<int> state : register(u0);
RWStructuredBuffer<int> emitted : register(u1);
cbuffer P : register(b0) { uint groups; int blank, first, until, most, watch, room; uint durations; uint more; };
#include "State.hlsli"

void head() {
	if (state[FRAME] >= until) { state[DONE] = 1; return; }
	if (state[FRAME] - state[QUIET] < watch) return;
	if (state[RESCANS] < 2) state[FRAME] = max(first, state[EMITTED] + 1);
	if (state[RESCANS] > 0) { state[ZERO] = 1; state[LAST] = -1; }
	state[RESCANS] = min(state[RESCANS] + 1, 2);
	state[QUIET] = state[FRAME]; state[NEED] = 1;
}

[numthreads(1, 1, 1)] void main() {
	if (groups == 0) { state[DONE] = 0; state[COUNT] = 0; state[SYMBOLS] = 0; state[NEED] = 1; head(); return; }
	if (state[DONE]) return;
	float4 r = best[0];
	for (uint i = 1; i < groups; i++) { float4 b = best[i]; if (b.x > r.x) r.xy = b.xy; if (b.z > r.z) r.zw = b.zw; }
	int token = (int) r.y, d = (int) r.w, skip = ((d < 4 ? durations : more) >> (8 * (d & 3))) & 255, t = state[FRAME];
	state[NEED] = 0; state[STEPS]++;
	if (token != blank) {
		if (state[COUNT] < room) { emitted[state[COUNT] * 2] = token; emitted[state[COUNT] * 2 + 1] = t << 8 | skip; state[COUNT]++; }
		state[LAST] = token; state[EMITTED] = t; state[QUIET] = t; state[RESCANS] = 0;
		state[HALF] = 1 - state[HALF]; state[ZERO] = 0; state[NEED] = 1;
	}
	t += skip; int symbols = state[SYMBOLS] + 1;
	if (skip == 0 && symbols < most) { state[SYMBOLS] = symbols; return; }
	state[FRAME] = symbols == most ? t + 1 : t; state[SYMBOLS] = 0; head();
}
