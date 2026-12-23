import module java.base;
import j2asm.*;
import static j2asm.Asm.*;
import static j2asm.Cond.*;
import static j2asm.R32.*;
import static j2asm.R64.*;
import static j2asm.Xmm.*;
import static j2asm.Ymm.*;

/** The one loop that LLVM does not turn into the best vector code, written as machine code with j2asm, checked by its verifier, and kept as a Java class like the shaders. */
class CompileKernels {
	/**
	 * sums[r] = sum of w[k] * x[r][k] for four rows of x, which lie woven: 16 numbers of each row in turn.
	 * n numbers in w and m = 4 n in x, multiples of 16. The caller keeps the sums inside 32 bits.
	 */
	static final Fn<?> DOTS = fn(in(i16), in(i16), len(), len(), out(i32), retVoid, (w, x, n, m, sums) -> {
		var loop = new Label("loop"); var more = new Label("more"); var body = new Label("body"); var done = new Label("done");
		return code(
			block(xor(EAX, EAX), xor(EBX, EBX), vpxor(YMM0, YMM0, YMM0), vpxor(YMM1, YMM1, YMM1), vpxor(YMM2, YMM2, YMM2), vpxor(YMM3, YMM3, YMM3)).jmp(loop),
			block(loop, lea(R12, RAX, 16)).when(cmp(R12, n), A, done).orElse(more),
			block(more, lea(R13, RBX, 64)).when(cmp(R13, m), A, done).orElse(body),
			block(body,
				vmovdqu(YMM4, ymmword(w, RAX)),
				vpmaddwd(YMM5, YMM4, ymmword(x, RBX)), vpaddd(YMM0, YMM0, YMM5),
				vpmaddwd(YMM5, YMM4, ymmword(x, RBX, 16)), vpaddd(YMM1, YMM1, YMM5),
				vpmaddwd(YMM5, YMM4, ymmword(x, RBX, 32)), vpaddd(YMM2, YMM2, YMM5),
				vpmaddwd(YMM5, YMM4, ymmword(x, RBX, 48)), vpaddd(YMM3, YMM3, YMM5),
				mov(RAX, R12), mov(RBX, R13)).jmp(loop),
			block(done, vphaddd(YMM0, YMM0, YMM1), vphaddd(YMM2, YMM2, YMM3), vphaddd(YMM0, YMM0, YMM2), vextracti128(XMM1, YMM0, 1), vpaddd(XMM0, XMM0, XMM1), vmovdqu(xmmword(sums, 0), XMM0)).ret()
		).given(w.has(n), x.has(m), sums.has(4)).saving(R12, R13, RBX);
	});

	/**
	 * The same with bytes: w holds 0 to 127, x -127 to 127, so that two products together fit 16 bits. Four rows of x lie woven, 32 numbers of each in turn.
	 */
	static final Fn<?> BYTES = fn(in(i8), in(i8), len(), len(), out(i32), retVoid, (w, x, n, m, sums) -> {
		var loop = new Label("loop"); var more = new Label("more"); var body = new Label("body"); var done = new Label("done");
		return code(
			block(xor(EAX, EAX), xor(EBX, EBX), vpxor(YMM0, YMM0, YMM0), vpxor(YMM1, YMM1, YMM1), vpxor(YMM2, YMM2, YMM2), vpxor(YMM3, YMM3, YMM3), mov(R12D, 0x00010001), vmovd(XMM5, R12D), vpbroadcastd(YMM5, XMM5)).jmp(loop),
			block(loop, lea(R12, RAX, 32)).when(cmp(R12, n), A, done).orElse(more),
			block(more, lea(R13, RBX, 128)).when(cmp(R13, m), A, done).orElse(body),
			block(body,
				vmovdqu(YMM4, ymmword(w, RAX)), vpmaddubsw(YMM4, YMM4, ymmword(x, RBX)), vpmaddwd(YMM4, YMM4, YMM5), vpaddd(YMM0, YMM0, YMM4),
				vmovdqu(YMM4, ymmword(w, RAX)), vpmaddubsw(YMM4, YMM4, ymmword(x, RBX, 32)), vpmaddwd(YMM4, YMM4, YMM5), vpaddd(YMM1, YMM1, YMM4),
				vmovdqu(YMM4, ymmword(w, RAX)), vpmaddubsw(YMM4, YMM4, ymmword(x, RBX, 64)), vpmaddwd(YMM4, YMM4, YMM5), vpaddd(YMM2, YMM2, YMM4),
				vmovdqu(YMM4, ymmword(w, RAX)), vpmaddubsw(YMM4, YMM4, ymmword(x, RBX, 96)), vpmaddwd(YMM4, YMM4, YMM5), vpaddd(YMM3, YMM3, YMM4),
				mov(RAX, R12), mov(RBX, R13)).jmp(loop),
			block(done, vphaddd(YMM0, YMM0, YMM1), vphaddd(YMM2, YMM2, YMM3), vphaddd(YMM0, YMM0, YMM2), vextracti128(XMM1, YMM0, 1), vpaddd(XMM0, XMM0, XMM1), vmovdqu(xmmword(sums, 0), XMM0)).ret()
		).given(w.has(n), x.has(m), sums.has(4)).saving(RBX, R12, R13);
	});

	public static void main(String[] args) throws Exception {
		var out = Path.of(args[0], "littlejlib", "d3dwhisper"); Files.createDirectories(out);
		write(out, "Asm_Dots", asm(DOTS).bytes()); write(out, "Asm_Bytes", asm(BYTES).bytes());
	}
	static void write(Path out, String type, byte[] code) throws IOException {
		var s = new StringBuilder(); for (int i = 0; i < code.length; i += 2) s.append(String.format("\\u%02x%02x", i + 1 < code.length ? code[i + 1] : 0, code[i]));
		var text = s.toString().replace("\\u000a", "\\n").replace("\\u000d", "\\r").replace("\\u0022", "\\\"").replace("\\u005c", "\\\\");
		Files.writeString(out.resolve(type + ".java"), "package littlejlib.d3dwhisper;\n\nfinal class " + type + " { static final int SIZE = " + code.length + "; static final String CODE = \"" + text + "\"; }\n");
		System.out.println(type + ": " + code.length + " bytes");
	}
}
