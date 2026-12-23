package littlejlib.d3dwhisper;

import j2n.*;
import java.util.*;

/** A speech model on the card. */
interface Model {
	/** What is said in 16 kHz mono sound. */
	List<Piece> transcribe(Address pcm, int samples);
	/** Whether each piece is a line of its own, or a part of a word. */
	boolean lines();

	static Model open(String path, String language, int threads) {
		var file = Gguf.open(path);
		if (file.pieces != null && threads >= 0) throw new IllegalArgumentException("Whisper models run on the graphics card only");
		return file.pieces != null ? new Whisper(file, language) : new Parakeet(file, threads);
	}
	static String text(List<Piece> pieces) {
		var b = new StringBuilder(); for (var p : pieces) b.append(p.text()); return b.toString().strip();
	}
}
