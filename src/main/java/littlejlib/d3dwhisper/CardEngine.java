package littlejlib.d3dwhisper;

import j2n.*;

final class CardEngine implements Engine {
	private final Mel mel; private final Encoder encoder; private final Decoder decoder;
	CardEngine(Gguf file) { var w = new Weights(file); mel = Mel.parakeet(file, w); encoder = new Encoder(file, w); decoder = new Decoder(file, w); w.done(); }
	public void begin() { decoder.begin(); }
	public int hear(Address pcm, int samples, int first, long until) {
		mel.run(pcm, samples); var frames = encoder.run(mel.result, mel.frames(samples)); Gpu.flush();
		return decoder.run(encoder.result, first, (int) Math.min(first + frames, until));
	}
	public Address found() { return decoder.found; }
}
