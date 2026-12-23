package littlejlib.d3dwhisper;

import module java.base;
import module java.desktop;

/** The library from an ordinary JVM: LibraryCheck model sound.wav [threads] (16 kHz, mono, 16 bit). */
class LibraryCheck {
	public static void main(String[] args) throws Exception {
		var threads = args.length > 2 ? Integer.parseInt(args[2]) : -1;
		try (var arena = Arena.ofConfined()) {
			if (ApiNative.open(arena.allocateFrom("no such file"), MemorySegment.NULL, MemorySegment.NULL, threads) != 1) throw new AssertionError("a missing model was opened");
			System.out.println("refused: " + said());
			if (ApiNative.open(arena.allocateFrom(args[0]), MemorySegment.NULL, MemorySegment.NULL, threads) != 0) throw new AssertionError(said());
			System.out.println("card: " + said());
			try (var in = AudioSystem.getAudioInputStream(new File(args[1]))) {
				var bytes = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); var pcm = arena.allocate(bytes.remaining() * 4L, 4); var n = bytes.remaining();
				for (int i = 0; i < n; i++) pcm.setAtIndex(ValueLayout.JAVA_FLOAT, i, bytes.get(i) / 32768f);
				for (int turn = 0; turn < 3; turn++) { var t = System.nanoTime(); if (ApiNative.transcribe(pcm, n) != 0) throw new AssertionError(said()); System.out.print((System.nanoTime() - t) / 1000000 + " ms\t" + said()); }
			}
		}
	}
	static String said() { return ApiNative.answer().reinterpret(Long.MAX_VALUE).getString(0); }
}
