package littlejlib.d3dwhisper;

import j2n.*;

/** A buffer in the graphics card's memory, with the views a shader reads and writes it through. */
final class Buf {
	Address resource, read, write;
	long bytes;
	Buf(Address resource, Address read, Address write, long bytes) { this.resource = resource; this.read = read; this.write = write; this.bytes = bytes; }
	void free() { Com.release(read); Com.release(write); Com.release(resource); Gpu.used -= bytes; }
}
