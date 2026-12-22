package littlejlib.d3dwhisper;

import j2n.*;
import java.util.*;

/** NVIDIA's Parakeet TDT models. Long sound is heard in windows of 60 seconds, of which the middle 46 count, while the decoder goes on from window to window. */
final class Parakeet implements Model {
	static final int LEFT = 125, CHUNK = 575, RIGHT = 50;
	private final Mel mel; private final Encoder encoder; private final Decoder decoder; private final long[] pieces;
	final int frameSamples;

	Parakeet(Gguf file) {
		if (!file.string("general.architecture").equals("parakeet")) throw new IllegalArgumentException("not a Parakeet model");
		var w = new Weights(file);
		mel = Mel.parakeet(file, w); encoder = new Encoder(file, w); decoder = new Decoder(file, w); w.done();
		pieces = file.texts("parakeet.tokenizer.pieces"); frameSamples = mel.hop * file.integer("parakeet.encoder.subsampling_factor");
	}

	public boolean lines() { return false; }

	public List<Piece> transcribe(Address pcm, int samples) {
		var found = new ArrayList<Piece>(); decoder.begin();
		long chunk = (long) CHUNK * frameSamples, right = (long) RIGHT * frameSamples, left = (long) LEFT * frameSamples, from = 0, end = chunk;
		while (samples >= end + right) { window(pcm, from, end + right, end, found); end += chunk; from = Math.max(0, end - chunk - left); }
		if (samples > from) window(pcm, from, samples, Long.MAX_VALUE, found);
		return found;
	}
	private void window(Address pcm, long from, long to, long until, List<Piece> found) {
		int size = (int) (to - from), first = (int) (from / frameSamples);
		mel.run(pcm.add(from * 4), size);
		var frames = encoder.run(mel.result, mel.frames(size)); Gpu.flush();
		var count = decoder.run(encoder.result, first, (int) Math.min(first + frames, until / frameSamples));
		for (int i = 0; i < count; i++) { var p = decoder.found.add(i * 8L); var when = p.add(4).getInt(); var text = text(p.getInt()); if (!text.isEmpty()) found.add(new Piece(text, (when >>> 8) * frameSamples / 16, ((when >>> 8) + (when & 255)) * frameSamples / 16)); }
	}

	/** Pieces in angle or square brackets are signs to the model, not text; the low line stands for a space. */
	private String text(int token) {
		var p = Address.fromLong(pieces[token]); var s = Win.text(p.add(8), (int) p.getLong());
		return s.startsWith("<") && s.endsWith(">") || s.startsWith("[") && s.endsWith("]") ? "" : s.replace('\u2581', ' ');
	}
}
