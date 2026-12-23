package littlejlib.d3dwhisper;

import j2n.*;

final class CpuEngine implements Engine {
	static long melTime, encoderTime, decoderTime;
	private final CpuDecoder decoder;
	CpuEngine(Gguf file, int threads) { Work.start(threads); Dots.load(); Work.before(Win.none(), 0, Win.none(), Win.none()); var w = new Weights(file); CpuMel.load(file, w); CpuEncoder.load(file, w); decoder = new CpuDecoder(file, w); }
	public void begin() { decoder.begin(); }
	public int hear(Address pcm, int samples, int first, long until) {
		var a = System.nanoTime(); var picture = CpuMel.run(pcm, samples); var b = System.nanoTime(); var frames = CpuEncoder.run(picture, CpuMel.frames()); var c = System.nanoTime();
		var r = decoder.run(CpuEncoder.result, first, (int) Math.min(first + frames, until)); melTime += b - a; encoderTime += c - b; decoderTime += System.nanoTime() - c; return r;
	}
	public Address found() { return decoder.found; }
}
