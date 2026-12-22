package littlejlib.d3dwhisper;

import j2n.*;
import static littlejlib.d3dwhisper.Com.*;
import static littlejlib.d3dwhisper.Win.*;

/** The sound of any file Windows can play (wav, mp3, m4a, mp4, flac, wma, ...), as 16 kHz mono floats, through Media Foundation. */
final class Audio {
	@Import(name = "CoInitializeEx", module = "ole32") static native int begin(Address reserved, int how);
	@Import(name = "MFStartup", module = "mfplat") static native int startup(int version, int flags);
	@Import(name = "MFCreateMediaType", module = "mfplat") static native int mediaType(Address out);
	@Import(name = "MFCreateSourceReaderFromURL", module = "mfreadwrite") static native int reader(Address url, Address attributes, Address out);

	static final int RATE = 16000, FIRST_AUDIO = 0xFFFFFFFD, ALL = 0xFFFFFFFE, END = 2;
	private static boolean started;
	final Address samples; final int count;
	private Audio(Address samples, int count) { this.samples = samples; this.count = count; }
	void free() { Win.free(samples); }
	double seconds() { return (double) count / RATE; }

	private static void set(Address type, int a, int b, int c, int d, int value) {
		var p = scratch(); guid(p, a, b, c, d); check(((AAI) (Object) method(type, 21)).call(type, p, value), "SetUINT32");
	}
	private static void setGuid(Address type, int a, int b, int c, int d, int value) {
		var p = scratch(); guid(p, a, b, c, d); guid(p.add(16), value, 0x00100000, 0xAA000080, 0x719B3800); check(((AAA) (Object) method(type, 24)).call(type, p, p.add(16)), "SetGUID");
	}

	static Audio read(String path) {
		if (!started) { begin(none(), 0); check(startup(0x20070, 1), "MFStartup"); started = true; }
		var name = wide(path); var p = scratch(); var r = reader(name, none(), p); Win.free(name);
		if (r < 0) throw new IllegalArgumentException("Windows cannot play " + path + " (0x" + Integer.toHexString(r) + ")");
		var reader = p.getAddress(); p = scratch(); check(mediaType(p), "MFCreateMediaType"); var type = p.getAddress();
		setGuid(type, 0x48eba18e, 0x4687f8c9, 0x740a11bf, 0x8f6af9c9, 0x73647561);
		setGuid(type, 0xf7e34c9a, 0x471442e8, 0x29cb4bb7, 0xe5352cd7, 3);
		set(type, 0x5faeeae7, 0x4c310290, 0x34c58a9e, 0xba9d8df6, RATE);
		set(type, 0x37e48bf5, 0x4c5b645e, 0xa9adde89, 0x6a699be2, 1);
		((AII) (Object) method(reader, 4)).call(reader, ALL, 0); check(((AII) (Object) method(reader, 4)).call(reader, FIRST_AUDIO, 1), "no sound in " + path + ", SetStreamSelection");
		check(((AIAA) (Object) method(reader, 7)).call(reader, FIRST_AUDIO, none(), type), "SetCurrentMediaType"); release(type);
		long size = 0, room = 1 << 22; var to = room(room);
		while (true) {
			p = scratch(); check(((AIIAAAA) (Object) method(reader, 9)).call(reader, FIRST_AUDIO, 0, p, p.add(8), p.add(16), p.add(24)), "ReadSample");
			var end = (p.add(8).getInt() & END) != 0; var sample = p.add(24).getAddress();
			if (sample.toLong() != 0) {
				p = scratch(); check(((AA) (Object) method(sample, 41)).call(sample, p), "ConvertToContiguousBuffer"); var buffer = p.getAddress();
				check(((AAAA) (Object) method(buffer, 3)).call(buffer, p.add(8), none(), p.add(16)), "Lock"); var bytes = p.add(16).getInt(); var from = p.add(8).getAddress();
				if (size + bytes > room) { var larger = room(room * 2); copy(larger, to, size); Win.free(to); to = larger; room *= 2; }
				copy(to.add(size), from, bytes); size += bytes;
				((A) (Object) method(buffer, 4)).call(buffer); release(buffer); release(sample);
			}
			if (end) break;
		}
		release(reader); return new Audio(to, (int) (size / 4));
	}
}
