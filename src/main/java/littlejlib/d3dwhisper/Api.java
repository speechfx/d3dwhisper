package littlejlib.d3dwhisper;

import j2n.*;

/** The same as a library for other programs: d3dwhisper.dll. Texts come and go as UTF-8 with a 0 at the end. One thread at a time. */
final class Api {
	private static Model model; private static boolean open;
	private static Address answer = Address.fromLong(0); private static int state;
	private Api() {}

	private static String text(Address p) { if (p.toLong() == 0) return null; int n = 0; while (p.add(n).getByte() != 0) n++; return Win.text(p, n); }
	private static Address say(String s) { Win.free(answer); answer = Win.room(s.length() * 3L + 1); Win.utf8(s, answer); return answer; }

	/** Loads a model. threads: -1 for the graphics card, 0 for the processor with a thread for each core, or how many threads. 0 when it is ready, else 1, and answer() says why. */
	@Export(name = "d3dw_open") static int open(Address path, Address gpu, Address language, int threads) {
		try {
			if (threads < 0) { Gpu.open(text(gpu)); Shaders.load(); }
			model = Model.open(text(path), text(language), threads); open = true; say(threads < 0 ? Gpu.card : "processor, " + Pool.threads + " threads"); return state = 0;
		}
		catch (IllegalArgumentException | IllegalStateException e) { say(e.getMessage()); return state = 1; }
	}
	/** What is said in 16 kHz mono sound: lines of begin and end in milliseconds and text, separated by tabs. 0 when it went well. */
	@Export(name = "d3dw_transcribe") static int transcribe(Address samples, int count) {
		if (!open) { say("no model is open"); return 1; }
		try {
			var pieces = model.transcribe(samples, count); var b = new StringBuilder();
			for (var l : model.lines() ? pieces : Lines.of(pieces)) b.append(l.from()).append('\t').append(l.to()).append('\t').append(l.text().strip()).append('\n');
			say(b.toString()); return 0;
		} catch (IllegalArgumentException | IllegalStateException e) { say(e.getMessage()); return 1; }
	}
	/** The result or the error of the last call; it stays until the next one. */
	@Export(name = "d3dw_answer") static Address answer() { return answer; }
}
