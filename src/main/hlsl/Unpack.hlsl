// variants: UnpackHalf UnpackByte=BYTES:1
// The numbers of a GGUF file, as they lie there, to what the matrix shaders read. Every thread unpacks 32 numbers.
// As bytes each 32 numbers get a scale of their own; for the K formats that is a second rounding, some twenty times finer than theirs.
Buffer<uint> source : register(t0);
#ifdef BYTES
RWBuffer<snorm float4> result : register(u0);
RWBuffer<float> scales : register(u1);
#else
RWBuffer<float4> result : register(u0);
#endif
cbuffer P : register(b0) { uint type, in4, firstRow, count4, paneled, across; };

uint four(uint at) { uint a = source[at >> 2], s = (at & 3) * 8; return s ? a >> s | source[(at >> 2) + 1] << (32 - s) : a; }
uint one(uint at) { return source[at >> 2] >> ((at & 3) * 8) & 255; }
int small(uint at) { return (int) (one(at) << 24) >> 24; }
float halfAt(uint at) { return f16tof32(four(at) & 65535); }

void unpack(uint n, out float v[32]) {
	uint i;
	if (type == 0) { [loop] for (i = 0; i < 32; i++) v[i] = asfloat(four((n * 32 + i) * 4)); }
	else if (type == 1) { [loop] for (i = 0; i < 32; i++) v[i] = halfAt((n * 32 + i) * 2); }
	else if (type == 8) { float d = halfAt(n * 34); [loop] for (i = 0; i < 32; i++) v[i] = small(n * 34 + 2 + i) * d; }
	else if (type == 14) {
		uint base = n / 8 * 210, b = n % 8; float d = halfAt(base + 208);
		[loop] for (i = 0; i < 32; i++) {
			uint e = b * 32 + i, h = e / 128, k = e % 128;
			int q = one(base + h * 64 + k % 64) >> (k / 64 * 4) & 15 | (one(base + 128 + h * 32 + k % 32) >> (k / 32 * 2) & 3) << 4;
			v[i] = d * small(base + 192 + e / 16) * (q - 32);
		}
	}
	else {
		bool five = type == 13; uint base = n / 8 * (five ? 176 : 144), b = n % 8, s = base + 4, high = base + 16, q = high + (five ? 32 : 0) + b / 2 * 32;
		uint scale = b < 4 ? one(s + b) & 63 : one(s + b + 4) & 15 | (one(s + b - 4) & 0xC0) >> 2;
		uint least = b < 4 ? one(s + b + 4) & 63 : one(s + b + 4) >> 4 | (one(s + b) & 0xC0) >> 2;
		float f = halfAt(base) * scale, m = halfAt(base + 2) * least;
		[loop] for (i = 0; i < 32; i++) { uint x = one(q + i) >> ((b & 1) * 4) & 15; if (five) x |= (one(high + i) >> b & 1) << 4; v[i] = f * x - m; }
	}
}

[numthreads(64, 1, 1)] void main(uint3 at : SV_DispatchThreadID) {
	uint n = at.y * across * 64 + at.x, i; if (n * 8 >= count4) return;
	float v[32]; unpack(n, v);
#ifdef BYTES
	float m = 0;
	if (type == 8) m = abs(halfAt(n * 34)) * 127; else [loop] for (i = 0; i < 32; i++) m = max(m, abs(v[i]));
	uint r = firstRow + n * 8 / in4, block = n * 8 % in4 / 8;
	scales[(r / 4 * (in4 / 8) + block) * 4 + r % 4] = m; float f = m > 0 ? 1 / m : 0;
#endif
	[loop] for (i = 0; i < 8; i++) {
		uint k = n * 8 + i; if (k >= count4) break;
		uint row = firstRow + k / in4, column = k % in4, to = paneled ? (row / 64 * in4 + column) * 64 + row % 64 : row * in4 + column;
		float4 x = float4(v[i * 4], v[i * 4 + 1], v[i * 4 + 2], v[i * 4 + 3]);
#ifdef BYTES
		result[to] = x * f;
#else
		result[to] = x;
#endif
	}
}
