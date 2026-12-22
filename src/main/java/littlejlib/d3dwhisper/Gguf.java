package littlejlib.d3dwhisper;

import j2n.*;
import java.util.*;

/** A GGUF model file, mapped into memory: its settings and its tensors by name. */
final class Gguf {
	static final class Tensor {
		String name; int type; long columns, inner, count; Address data;
	}
	/** A setting: a number, or the address of a text or of a list's first element. */
	static final class Value {
		int type, itemType; long size; double number; Address data;
	}

	final Map<String, Tensor> tensors = new HashMap<>();
	final Map<String, Value> values = new HashMap<>();
	private Address at;
	/** Where the texts of a ggml file's tokens are, each preceded by its length in 4 bytes. */
	long[] pieces;

	Gguf() {}
	/** Opens a model file of either format. */
	static Gguf open(String path) {
		var start = Win.map(path);
		return start.getInt() == Ggml.MAGIC ? Ggml.read(start, Win.mappedSize) : new Gguf(start, path);
	}

	private Gguf(Address start, String path) {
		at = start;
		if (int4() != 0x46554747) throw new IllegalArgumentException("not a GGUF file: " + path);
		if (int4() < 2) throw new IllegalArgumentException("a GGUF file of version 1: " + path);
		var tensorCount = int8(); var valueCount = int8();
		for (long i = 0; i < valueCount; i++) { var name = text(); values.put(name, value(int4())); }
		for (long i = 0; i < tensorCount; i++) {
			var t = new Tensor(); t.name = text(); var dims = int4(); t.columns = t.inner = t.count = 1;
			for (int d = 0; d < dims; d++) { var n = int8(); if (d == 0) t.columns = n; if (t.inner == 1) t.inner = n; t.count *= n; }
			t.type = int4(); t.data = Address.fromLong(int8()); tensors.put(t.name, t);
		}
		var alignment = values.containsKey("general.alignment") ? (long) number("general.alignment") : 32;
		var base = (at.diff(start) + alignment - 1) / alignment * alignment;
		for (var t : tensors.values()) t.data = start.add(base + t.data.toLong());
	}

	private int int4() { var v = at.getInt(); at = at.add(4); return v; }
	private long int8() { var v = at.getLong(); at = at.add(8); return v; }
	private String text() { var n = (int) int8(); var s = Win.text(at, n); at = at.add(n); return s; }
	private static int size(int type) { return switch (type) { case 0, 1, 7 -> 1; case 2, 3 -> 2; case 4, 5, 6 -> 4; default -> 8; }; }

	private Value value(int type) {
		var v = new Value(); v.type = type; v.data = at;
		if (type == 8) { v.size = int8(); v.data = at; at = at.add(v.size); return v; }
		if (type == 9) {
			v.itemType = int4(); v.size = int8(); v.data = at;
			if (v.itemType != 8) at = at.add(v.size * size(v.itemType));
			else for (long i = 0; i < v.size; i++) { var n = int8(); at = at.add(n); }
			return v;
		}
		v.number = number(type, at); at = at.add(size(type)); return v;
	}
	private static double number(int type, Address p) {
		return switch (type) {
			case 0, 7 -> p.getByte() & 255; case 1 -> p.getByte(); case 2 -> p.getShort() & 65535; case 3 -> p.getShort();
			case 4 -> p.getInt() & 0xFFFFFFFFL; case 5 -> p.getInt(); case 6 -> p.getFloat(); case 12 -> p.getDouble(); default -> p.getLong();
		};
	}

	Value value(String name) {
		var v = values.get(name);
		if (v == null) throw new IllegalArgumentException("the model does not say " + name);
		return v;
	}
	double number(String name) { return value(name).number; }
	int integer(String name) { return (int) number(name); }
	int item(String name, int i) { var v = value(name); return (int) number(v.itemType, v.data.add((long) i * size(v.itemType))); }
	String string(String name) { var v = value(name); return Win.text(v.data, (int) v.size); }

	Tensor tensor(String name) {
		var t = tensors.get(name);
		if (t == null) throw new IllegalArgumentException("the model has no tensor " + name);
		return t;
	}
	/** The addresses of a list of texts, each preceded by its length. */
	long[] texts(String name) {
		var v = value(name); var r = new long[(int) v.size]; var p = v.data;
		for (int i = 0; i < r.length; i++) { r[i] = p.toLong(); p = p.add(8 + p.getLong()); }
		return r;
	}
}
