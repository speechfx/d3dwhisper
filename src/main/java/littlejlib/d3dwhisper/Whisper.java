package littlejlib.d3dwhisper;

import j2n.*;
import java.util.*;

/** OpenAI's Whisper models. Sound is heard 30 seconds at a time; the next window begins where the last whole sentence ended. */
final class Whisper implements Model {
	static final int WINDOW = 480000, TICK = 320;
	static final String LANGUAGES = "en zh de es ru ko fr ja pt tr pl ca nl ar sv it id hi fi vi he uk el ms cs ro da hu ta no th ur hr bg lt la mi ml cy sk te fa lv bn sr az sl kn et mk br eu is hy ne mn bs kk sq sw gl mr pa si km sn yo so af oc ka be tg sd gu am yi lo uz fo ht ps tk nn mt sa lb my bo tl mg as tt haw ln ha ba jw su yue";
	private final Mel mel; private final WhisperEncoder encoder; private final WhisperDecoder decoder; private final long[] pieces; private final int language;
	private final Address window = Win.room(WINDOW * 4L), bytes = Win.room(1 << 16);

	Whisper(Gguf file, String spoken) {
		var w = new Weights(file); mel = Mel.whisper(file, w); encoder = new WhisperEncoder(file, w); decoder = new WhisperDecoder(file, w); w.done(); pieces = file.pieces;
		var at = -1; var names = LANGUAGES.split(" ");
		if (spoken != null) { for (int i = 0; i < decoder.languages && i < names.length; i++) if (names[i].equals(spoken)) at = i; if (at < 0) throw new IllegalArgumentException("Whisper does not know the language " + spoken); }
		language = at;
	}
	public boolean lines() { return true; }

	public List<Piece> transcribe(Address pcm, int samples) {
		var found = new ArrayList<Piece>(); var prompt = new int[3]; prompt[0] = decoder.begin; prompt[2] = decoder.transcribe; var spoken = language < 0 ? 0 : decoder.begin + 1 + language;
		// less than a tenth of a second at the end holds no words, but tempts the model to make some up
		for (int from = 0; from + 1600 < samples;) {
			var size = Math.min(WINDOW, samples - from); Address.fillZero(window, WINDOW * 4); Win.copy(window, pcm.add(from * 4L), size * 4L);
			mel.run(window, WINDOW); decoder.hear(encoder.run(mel.result));
			if (decoder.many && spoken == 0) spoken = decoder.language();
			prompt[1] = spoken; from += read(decoder.run(prompt, decoder.many ? 3 : 1), decoder.many ? 3 : 1, from, size, found);
		}
		return found;
	}

	/** Makes pieces of the tokens between two times. Returns how far to go on. */
	private int read(int count, int first, int from, int size, List<Piece> found) {
		int opened = -1, start = first, last = 0; var said = decoder.said;
		for (int i = first; i < count; i++) {
			if (said[i] < decoder.times) continue;
			var time = (said[i] - decoder.times) * TICK;
			if (opened >= 0 && i > start) { add(start, i, from + opened, from + Math.min(time, size), found); last = time; opened = -1; }
			else { opened = time; start = i + 1; }
		}
		// words after the last time: heard again in the next window, unless nothing would be gained
		if (opened >= 0 && start < count && last == 0) { add(start, count, from + opened, from + size, found); return size; }
		// one time alone at the end says that nothing more is said in this window
		return last == 0 || opened < 0 ? size : last;
	}

	/** Letters outside ASCII may be split between tokens, so the bytes are joined before they are read. */
	private void add(int start, int end, int from, int to, List<Piece> found) {
		var n = 0;
		for (int i = start; i < end; i++) { var token = decoder.said[i]; if (token >= decoder.end) continue; var p = Address.fromLong(pieces[token]); Win.copy(bytes.add(n), p.add(4), p.getInt()); n += p.getInt(); }
		var text = Win.text(bytes, n); if (!text.strip().isEmpty()) found.add(new Piece(text, from / 16, to / 16));
	}
}
