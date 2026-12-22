package littlejlib.d3dwhisper;

import j2n.*;
import java.util.*;
import static littlejlib.d3dwhisper.Com.*;

/** How long the card works on each shader, measured by the card itself. Only with --profile, as it holds the card up. */
final class Profile {
	static final int ROOM = 8192;
	static boolean on;
	private static long[] queries; private static int[] which; private static int count; private static Address disjoint;
	static final double[] millis = new double[Shaders.NAMES.length]; static final int[] calls = new int[Shaders.NAMES.length];
	private Profile() {}

	private static Address query(int kind) {
		var p = Win.scratch(); p.putInt(kind);
		check(((AAA) (Object) method(Gpu.device, 24)).call(Gpu.device, p, p.add(8)), "CreateQuery"); return p.add(8).getAddress();
	}
	private static void end(Address q) { ((AA) (Object) method(Gpu.context, 28)).call(Gpu.context, q); }

	static void start() {
		queries = new long[ROOM + 1]; which = new int[ROOM]; for (int i = 0; i <= ROOM; i++) queries[i] = query(2).toLong();
		disjoint = query(3); on = true; begin();
	}
	private static void begin() { count = 0; ((AA) (Object) method(Gpu.context, 27)).call(Gpu.context, disjoint); end(Address.fromLong(queries[0])); }

	static void after(int shader) { which[count++] = shader; end(Address.fromLong(queries[count])); if (count == ROOM) read(); }

	private static long value(Address q, int size) {
		var p = Win.scratch(); while (((AAAII) (Object) method(Gpu.context, 29)).call(Gpu.context, q, p, size, 0) == 1) { } return p.getLong();
	}
	static void read() {
		if (!on) return;
		end(disjoint); var perMilli = value(disjoint, 16) / 1000.0; var last = value(Address.fromLong(queries[0]), 8);
		for (int i = 0; i < count; i++) { var now = value(Address.fromLong(queries[i + 1]), 8); millis[which[i]] += (now - last) / perMilli; calls[which[i]]++; last = now; }
		begin();
	}
	static String report() {
		read(); var b = new StringBuilder();
		for (int i = 0; i < millis.length; i++) if (calls[i] > 0) b.append("  ").append(Shaders.NAMES[i]).append(" ").append((long) millis[i]).append(" ms in ").append(calls[i]).append(" calls\n");
		return b.toString();
	}
}
