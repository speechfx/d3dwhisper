import module java.base;
import static java.lang.foreign.ValueLayout.*;

/** Compiles every .hlsl of a folder with Windows' own d3dcompiler_47.dll and writes one Java class for each, holding the bytecode. */
class CompileShaders {
	static final Linker LINKER = Linker.nativeLinker();
	static final Arena ARENA = Arena.global();
	static final SymbolLookup DLL = SymbolLookup.libraryLookup("d3dcompiler_47", ARENA);
	static final MethodHandle
		COMPILE = LINKER.downcallHandle(DLL.findOrThrow("D3DCompile"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)),
		STRIP = LINKER.downcallHandle(DLL.findOrThrow("D3DStripShader"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT, ADDRESS));
	static final int OPTIMIZE_3 = 1 << 15, STRIP_ALL = 1 | 2 | 4;

	static byte[] blob(MemorySegment p) throws Throwable {
		var blob = p.get(ADDRESS, 0).reinterpret(8);
		var table = blob.get(ADDRESS, 0).reinterpret(40);
		var at = (MemorySegment) LINKER.downcallHandle(table.get(ADDRESS, 24), FunctionDescriptor.of(ADDRESS, ADDRESS)).invoke(blob);
		var size = (long) LINKER.downcallHandle(table.get(ADDRESS, 32), FunctionDescriptor.of(JAVA_LONG, ADDRESS)).invoke(blob);
		return at.reinterpret(size).toArray(JAVA_BYTE);
	}

	static byte[] compile(String name, String text) throws Throwable {
		var code = ARENA.allocate(8); var errors = ARENA.allocate(8);
		var source = ARENA.allocateFrom(text);
		var r = (int) COMPILE.invoke(source, source.byteSize() - 1, ARENA.allocateFrom(name), MemorySegment.NULL, MemorySegment.NULL, ARENA.allocateFrom("main"), ARENA.allocateFrom("cs_5_0"), OPTIMIZE_3, 0, code, errors);
		var said = errors.get(JAVA_LONG, 0) == 0 ? "" : new String(blob(errors)).replace("\0", "").strip();
		if (r < 0) throw new IllegalStateException(name + " (0x" + Integer.toHexString(r) + "):\n" + said);
		if (!said.isEmpty()) System.err.println(said);
		var whole = blob(code);
		var small = ARENA.allocate(8);
		return (int) STRIP.invoke(ARENA.allocateFrom(JAVA_BYTE, whole), (long) whole.length, STRIP_ALL, small) < 0 ? whole : blob(small);
	}

	static String literal(byte[] code) {
		var s = new StringBuilder();
		for (int i = 0; i < code.length; i += 2) s.append(String.format("\\u%02x%02x", i + 1 < code.length ? code[i + 1] : 0, code[i]));
		return s.toString().replace("\\u000a", "\\n").replace("\\u000d", "\\r").replace("\\u0022", "\\\"").replace("\\u005c", "\\\\");
	}

	/** A first line "// variants: NAME=DEFINE ..." makes several shaders from one file. */
	static Map<String, String> variants(Path file) throws IOException {
		var text = Pattern.compile("#include \"(.+?)\"").matcher(Files.readString(file)).replaceAll(m -> Matcher.quoteReplacement(read(file.resolveSibling(m.group(1))))); var base = file.getFileName().toString().replace(".hlsl", "");
		var r = new TreeMap<String, String>();
		if (!text.startsWith("// variants:")) { r.put(base, text); return r; }
		for (var v : text.lines().findFirst().get().substring(12).strip().split("\\s+")) {
			var p = v.split("=", 2);
			var defines = p.length < 2 ? "" : Arrays.stream(p[1].split(",")).map(d -> "#define " + d.replace(':', ' ') + "\n").collect(Collectors.joining());
			r.put(p[0], defines + "#line 1\n" + text);
		}
		return r;
	}

	public static void main(String[] args) throws Throwable {
		var out = Path.of(args[1], "littlejlib", "d3dwhisper"); Files.createDirectories(out);
		var names = new TreeMap<String, Integer>();
		try (var files = Files.list(Path.of(args[0]))) {
			for (var f : files.filter(p -> p.toString().endsWith(".hlsl")).sorted().toList())
				for (var v : variants(f).entrySet()) {
					var code = compile(v.getKey(), v.getValue()); names.put(v.getKey(), code.length);
					var type = "Hlsl_" + v.getKey();
					write(out.resolve(type + ".java"), "package littlejlib.d3dwhisper;\n\nfinal class " + type + " { static final int SIZE = " + code.length + "; static final String CODE = \"" + literal(code) + "\"; }\n");
				}
		}
		System.out.println(names.size() + " shaders, " + names.values().stream().mapToInt(i -> i).sum() + " bytes " + names);
	}
	static String read(Path p) { try { return Files.readString(p); } catch (IOException e) { throw new UncheckedIOException(e); } }
	static void write(Path p, String s) throws IOException { if (!Files.exists(p) || !Files.readString(p).equals(s)) Files.writeString(p, s); }
}
