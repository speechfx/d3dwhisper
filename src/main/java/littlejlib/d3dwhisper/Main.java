package littlejlib.d3dwhisper;

import java.util.*;

/** d3dwhisper model sound... */
public class Main {
	static final String USAGE = "d3dwhisper <model> <sound file>... [options]\n"
		+ "  model            a Parakeet TDT model (.gguf) or a Whisper model (ggml-*.bin)\n"
		+ "  sound file       anything Windows can play: wav, mp3, m4a, mp4, flac, wma\n"
		+ "  --srt            subtitles instead of plain text\n"
		+ "  --language en    what is spoken (Whisper; otherwise it finds out)\n"
		+ "  --gpu name       the graphics card whose name contains this\n"
		+ "  --tsv            file, samples, microseconds and text, a line for each file\n"
		+ "  --time           how long it took, on the error output\n"
		+ "  --profile        how long each shader took\n";

	public static void main(String[] args) {
		String model = null, gpu = null, language = null; var files = new ArrayList<String>(); boolean table = false, time = false, profile = false, subtitles = false;
		for (int i = 0; i < args.length; i++) switch (args[i]) {
			case "--gpu" -> gpu = value(args, ++i);
			case "--language" -> language = value(args, ++i);
			case "--srt" -> subtitles = true;
			case "--tsv" -> table = true;
			case "--time" -> time = true;
			case "--profile" -> profile = true;
			default -> { if (args[i].startsWith("--")) usage("unknown option " + args[i] + "\n"); if (model == null) model = args[i]; else files.add(args[i]); }
		}
		if (files.isEmpty()) usage("");
		try { run(model, gpu, language, files, table, subtitles, time, profile); }
		catch (IllegalArgumentException | IllegalStateException e) { Win.print(true, "d3dwhisper: " + e.getMessage() + "\n"); System.exit(1); }
	}
	private static String value(String[] args, int i) { if (i >= args.length) usage(args[i - 1] + " needs a value\n"); return args[i]; }
	private static void usage(String why) { Win.print(true, why + USAGE); System.exit(2); }

	private static void run(String path, String gpu, String language, List<String> files, boolean table, boolean subtitles, boolean time, boolean profile) {
		var start = System.nanoTime(); Gpu.open(gpu); Shaders.load(); var opened = System.nanoTime();
		var model = Model.open(path, language); var loaded = System.nanoTime(); var seconds = 0.0; var worked = 0L;
		if (time) Win.print(true, Gpu.card + ", card " + ms(opened - start) + ", model " + ms(loaded - opened) + ", " + Gpu.used / 1000000 + " MB on the card\n");
		if (profile) Profile.start();
		for (var f : files) {
			var sound = Audio.read(f); var a = System.nanoTime(); var pieces = model.transcribe(sound.samples, sound.count); var took = System.nanoTime() - a;
			seconds += sound.seconds(); worked += took; var text = Model.text(pieces);
			Win.print(table ? f + "\t" + sound.count + "\t" + took / 1000 + "\t" + text + "\n" : subtitles ? Lines.subtitles(model.lines() ? pieces : Lines.of(pieces)) : text + "\n"); sound.free();
		}
		if (profile) Win.print(true, Profile.report());
		if (time) Win.print(true, (long) seconds + " s of sound in " + ms(worked) + ", " + (long) (seconds * 1e9 / worked) + " times real time; " + Gpu.dispatches + " dispatches\n");
	}
	private static String ms(long nanos) { return nanos / 1000000 + " ms"; }
}
