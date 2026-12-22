package littlejlib.d3dwhisper;

import j2n.*;
import static littlejlib.d3dwhisper.Com.*;
import static littlejlib.d3dwhisper.Win.*;

/** Direct3D 11 for computing: one device, buffers, shaders. A call is in(..).out(..).arg(..) and then run(..). */
final class Gpu {
	@Import(name = "D3D11CreateDevice", module = "d3d11") static native int createDevice(Address adapter, int driver, Address software, int flags, Address levels, int count, int sdk, Address device, Address level, Address context);
	@Import(name = "CreateDXGIFactory1", module = "dxgi") static native int factory(Address id, Address out);

	static final int HALF4 = 10, FLOAT4 = 2, SNORM4 = 31, FLOAT = 41, WHOLE = 42;
	static final int SLOTS_IN = 8, SLOTS_OUT = 4;
	static Address device, context, constants, args, inputs, outputs, views;
	static int argCount, inCount, outCount, dispatches;
	static long used;
	static String card = "";
	private static boolean opened;

	private Gpu() {}

	/** Opens the card whose name contains the text, or else the one with the most memory of its own. */
	static void open(String wanted) {
		if (opened) return; opened = true;
		var adapter = choose(wanted); var out = scratch();
		var levels = out.add(32); levels.putInt(0xb100); levels.add(4).putInt(0xb000);
		var r = createDevice(adapter, 0, none(), 0x101, levels, 2, 7, out, out.add(16), out.add(8));
		if (r < 0) r = createDevice(adapter, 0, none(), 1, levels.add(4), 1, 7, out, out.add(16), out.add(8));
		check(r, "D3D11CreateDevice");
		device = out.getAddress(); context = out.add(8).getAddress();
		args = room(4096); inputs = args.add(256); outputs = args.add(512); views = args.add(1024);
		constants = create(64, 0, 4, 0, 0, 0, none());
		views.putAddress(constants);
		((AIIA) (Object) method(context, 71)).call(context, 0, 1, views);
	}

	private static Address choose(String wanted) {
		var p = scratch(); guid(p.add(16), 0x770aae78, 0x4dbaf26f, 0x3c2529a8, 0x87b3d183);
		check(factory(p.add(16), p), "CreateDXGIFactory1");
		var factory = p.getAddress(); var best = none(); var most = -1L; var d = room(512);
		for (int i = 0; ((AIA) (Object) method(factory, 12)).call(factory, i, p) >= 0; i++) {
			var a = p.getAddress(); check(((AA) (Object) method(a, 10)).call(a, d), "GetDesc1");
			var name = new StringBuilder(); for (int k = 0; k < 128 && d.add(k * 2).getChar() != 0; k++) name.append(d.add(k * 2).getChar());
			var fits = wanted != null && name.toString().toLowerCase().contains(wanted.toLowerCase());
			var memory = (d.add(304).getInt() & 2) != 0 ? 0 : d.add(272).getLong() + (fits ? 1L << 60 : 0);
			if (memory > most) { most = memory; best = a; card = name.toString(); }
		}
		return best;
	}

	static Address create(long bytes, int usage, int bind, int cpu, int misc, int stride, Address data) {
		var d = scratch();
		d.putInt((int) bytes); d.add(4).putInt(usage); d.add(8).putInt(bind); d.add(12).putInt(cpu); d.add(16).putInt(misc); d.add(20).putInt(stride);
		var first = d.add(32); first.putAddress(data);
		check(((AAAA) (Object) method(device, 3)).call(device, d, data.toLong() == 0 ? none() : first, d.add(64)), "CreateBuffer of " + bytes + " bytes");
		return d.add(64).getAddress();
	}
	private static Address view(int method, Address resource, Address how) {
		var out = scratch.add(128);
		check(((AAAA) (Object) method(device, method)).call(device, resource, how, out), "CreateView");
		return out.getAddress();
	}

	/** Working memory: elements of 16 bytes (float4) or of 4. */
	static Buf room4(long count) { return structured(count, 16); }
	static Buf room1(long count) { return structured(count, 4); }
	private static Buf structured(long count, int stride) {
		var r = create(count * stride, 0, 0x88, 0, 0x40, stride, none()); used += count * stride;
		return new Buf(r, view(7, r, none()), view(8, r, none()), count * stride);
	}
	/** Fixed numbers, turned into float4 by the card as they are read. */
	static Buf fixed(int format, long bytes, Address data) {
		var r = create(bytes, 1, 8, 0, 0, 0, data); used += bytes;
		var how = scratch(); how.putInt(format); how.add(4).putInt(1);
		how.add(12).putInt((int) (bytes / size(format)));
		return new Buf(r, view(7, r, how), none(), bytes);
	}
	/** Memory for one shader to write in one format and others to read in another. */
	static Buf blank(int format, int written, long bytes) {
		var r = create(bytes, 0, 0x88, 0, 0, 0, none()); used += bytes;
		var how = scratch(); how.putInt(format); how.add(4).putInt(1); how.add(12).putInt((int) (bytes / size(format))); var read = view(7, r, how);
		how = scratch(); how.putInt(written); how.add(4).putInt(1); how.add(12).putInt((int) (bytes / size(written))); return new Buf(r, read, view(8, r, how), bytes);
	}
	private static int size(int format) { return format == FLOAT4 ? 16 : format == HALF4 ? 8 : 4; }
	/** Memory both sides reach, to bring results back. */
	static Buf back(long bytes) { return new Buf(create(bytes, 3, 0, 0x20000, 0, 0, none()), none(), none(), bytes); }

	static Address shader(String code, int size) {
		var p = room(size + 1);
		for (int i = 0; i < code.length(); i++) p.add(i * 2).putChar(code.charAt(i));
		var out = scratch();
		check(((ALAA) (Object) method(device, 18)).call(device, p, size, none(), out), "CreateComputeShader");
		free(p); return out.getAddress();
	}

	static void in(Buf b) { inputs.add(8 * inCount++).putAddress(b == null ? none() : b.read); }
	static void out(Buf b) { outputs.add(8 * outCount++).putAddress(b.write); }
	static void arg(int v) { args.add(4 * argCount++).putInt(v); }
	static void arg(float v) { args.add(4 * argCount++).putFloat(v); }

	static void run(int shader, int x, int y, int z) {
		while (inCount < SLOTS_IN) in(null);
		while (outCount < SLOTS_OUT) outputs.add(8 * outCount++).putAddress(none());
		while (argCount < 16) arg(0);
		((AAIAAII) (Object) method(context, 48)).call(context, constants, 0, none(), args, 0, 0);
		((AIIAA) (Object) method(context, 68)).call(context, 0, SLOTS_OUT, outputs, none());
		((AIIA) (Object) method(context, 67)).call(context, 0, SLOTS_IN, inputs);
		((AAAI) (Object) method(context, 69)).call(context, Address.fromLong(Shaders.made[shader]), none(), 0);
		((AIII) (Object) method(context, 41)).call(context, x, y, z);
		argCount = inCount = outCount = 0; dispatches++; if (Profile.on) Profile.after(shader);
	}

	static void upload(Buf to, Address data, long offset, long bytes) {
		var box = scratch(); box.putInt((int) offset); box.add(12).putInt((int) (offset + bytes)); box.add(16).putInt(1); box.add(20).putInt(1);
		((AAIAAII) (Object) method(context, 48)).call(context, to.resource, 0, box, data, 0, 0);
	}
	static void copy(Buf to, long at, Buf from, long offset, long bytes) {
		var box = scratch(); box.putInt((int) offset); box.add(12).putInt((int) (offset + bytes)); box.add(16).putInt(1); box.add(20).putInt(1);
		((Copy) (Object) method(context, 46)).call(context, to.resource, 0, (int) at, 0, 0, from.resource, 0, box);
	}
	/** Waits until the card has filled the buffer. */
	static Address map(Buf b) {
		var out = scratch();
		var r = ((AAIIIA) (Object) method(context, 14)).call(context, b.resource, 0, 1, 0, out);
		if (r < 0) check(((A) (Object) method(device, 39)).call(device), "the graphics card was lost, it");
		check(r, "Map"); return out.getAddress();
	}
	static void unmap(Buf b) { ((AAI) (Object) method(context, 15)).call(context, b.resource, 0); }
	static void flush() { ((A) (Object) method(context, 111)).call(context); }
}
