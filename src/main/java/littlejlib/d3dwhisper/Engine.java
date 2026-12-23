package littlejlib.d3dwhisper;

import j2n.*;

/** What works out a Parakeet model: the graphics card or the processor. */
interface Engine {
	/** Forgets what was heard. */
	void begin();
	/** Hears a window of sound that begins with frame first, and decodes up to the frame until. Returns the number of tokens. */
	int hear(Address pcm, int samples, int first, long until);
	/** Those tokens: number, then frame << 8 | duration. */
	Address found();
}
