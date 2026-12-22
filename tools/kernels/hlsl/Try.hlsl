// variants: KRows=ROWS:16,GX:16,GY:2 KPanel16=ROWS:16,GX:16,GY:2,PANEL:1 KPanel8=ROWS:8,GX:16,GY:4,PANEL:1 KPanel8b=ROWS:8,GX:16,GY:2,PANEL:1 KPanel4=ROWS:4,GX:16,GY:4,PANEL:1
Buffer<float4> w : register(t0);
StructuredBuffer<float4> x : register(t1);
Buffer<float4> scale : register(t3);
RWStructuredBuffer<float4> result : register(u0);
cbuffer P : register(b0) { uint rows, in4, out4, stride; };

[numthreads(GX, GY, 1)] void main(uint3 g : SV_GroupID, uint3 t : SV_GroupThreadID) {
	uint row = (g.x * GY + t.y) * ROWS, col = g.y * GX + t.x, r;
	if (row >= rows || col >= out4) return;
	float4 a[ROWS];
	[unroll] for (r = 0; r < ROWS; r++) a[r] = 0;
	uint xi = row * in4, s = col * (in4 / 8);
#ifdef PANEL
	uint wi = g.y * GX * 4 * in4 + t.x * 4; const uint step = GX * 4, next = 1;
#else
	uint wi = col * 4 * in4; const uint step = 1, next = in4;
#endif
	for (uint block = 0; block < in4 / 8; block++) {
		float4 f = scale[s++];
		[loop] for (uint k = 0; k < 8; k++, wi += step, xi++) {
			float4x4 m = { w[wi] * f.x, w[wi + next] * f.y, w[wi + 2 * next] * f.z, w[wi + 3 * next] * f.w };
			[unroll] for (r = 0; r < ROWS; r++) a[r] += mul(m, x[xi + r * in4]);
		}
	}
	[unroll] for (r = 0; r < ROWS; r++) if (row + r < rows) result[(row + r) * stride + col] = a[r];
}
