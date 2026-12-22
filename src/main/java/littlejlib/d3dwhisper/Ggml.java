package littlejlib.d3dwhisper;

import j2n.*;

/** The older one-file format of whisper.cpp's models, brought into the form of a GGUF file: the same tensors, and the settings under their names there. */
final class Ggml {
	static final int MAGIC = 0x67676d6c;
	static final String[] SETTINGS = { "vocabulary", "audio.context", "audio.state", "audio.heads", "audio.layers", "text.context", "text.state", "text.heads", "text.layers", "mels", "type" };
	private Ggml() {}

	static Gguf read(Address start, long size) {
		var r = new Gguf(); var at = start.add(4); var end = start.add(size).toLong();
		for (var name : SETTINGS) { number(r, name, at.getInt()); at = at.add(4); }
		int mels = at.getInt(), bins = at.add(4).getInt(); at = at.add(8); number(r, "bins", bins);
		var f = new Gguf.Tensor(); f.name = "mel.filters"; f.columns = f.inner = bins; f.count = (long) mels * bins; f.data = at; r.tensors.put(f.name, f); at = at.add(f.count * 4);
		var words = at.getInt(); at = at.add(4); r.pieces = new long[words];
		for (int i = 0; i < words; i++) { r.pieces[i] = at.toLong(); at = at.add(4 + at.getInt()); }
		while (at.toLong() < end) {
			var t = new Gguf.Tensor(); int dims = at.getInt(), length = at.add(4).getInt(); t.type = at.add(8).getInt(); at = at.add(12); t.columns = t.inner = t.count = 1;
			for (int d = 0; d < dims; d++, at = at.add(4)) { var n = at.getInt(); if (d == 0) t.columns = n; if (t.inner == 1) t.inner = n; t.count *= n; }
			t.name = Win.text(at, length); t.data = at.add(length); at = t.data.add(Quant.bytes(t.type, t.count)); r.tensors.put(t.name, t);
		}
		return r;
	}
	private static void number(Gguf r, String name, int value) { var v = new Gguf.Value(); v.type = 5; v.number = value; v.data = Win.none(); r.values.put(name, v); }
}
