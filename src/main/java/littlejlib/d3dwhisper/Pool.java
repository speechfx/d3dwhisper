package littlejlib.d3dwhisper;

import j2n.*;

/**
 * Threads that share out the pieces of one job after another. j2llvm knows no threads, so they come straight from Windows; what is shared is read and written
 * only between taking and giving back Windows' own lock. A piece of work must not make objects, as the heap belongs to the first thread.
 */
final class Pool {
	@Import(name = "CreateThread") static native Address thread(Address security, long stack, Start start, Address given, int flags, Address id);
	@Import(name = "CreateSemaphoreW") static native Address semaphore(Address security, int first, int most, Address name);
	@Import(name = "ReleaseSemaphore") static native int release(Address semaphore, int count, Address before);
	@Import(name = "WaitForSingleObject") static native int await(Address handle, int millis);
	/** Does next to nothing; what matters is that the compiler must read shared memory again after it. */
	@Import(name = "GetCurrentThreadId") static native int look();
	@Import(name = "SwitchToThread") static native int rest();
	@Import(name = "AcquireSRWLockExclusive") static native void lock(Address lock);
	@Import(name = "ReleaseSRWLockExclusive") static native void unlock(Address lock);
	@Import(name = "GetActiveProcessorCount") static native int processors(short group);
	static abstract class Start extends Function { abstract int call(Address given); }

	private static final int NEXT = 8, JOBS = 12, DONE = 16, ROUND = 20, ASLEEP = 24, SPINS = 20000;
	static int threads = 1;
	private static Address shared, bell; private static boolean started;
	private Pool() {}

	/** 0 threads: one for each core, taking two processors for a core. */
	static void start(int wanted) {
		if (started) return; started = true;
		threads = wanted > 0 ? wanted : Math.max(1, processors((short) 0xFFFF) / 2);
		shared = Win.room(4096); bell = semaphore(Win.none(), 0, 1024, Win.none());
		for (int i = 1; i < threads; i++) thread(Win.none(), 0, Function.get(Start.class, Pool.class, "serve"), Address.fromInt(i), 0, Win.none());
	}

	private static int field(int at) { return shared.add(at).getInt(); }
	private static void set(int at, int v) { shared.add(at).putInt(v); }

	static int serve(Address given) {
		int me = given.toInt(), seen = 0;
		while (true) {
			for (int spin = 0; field(ROUND) == seen; spin++) {
				look(); if (spin < SPINS) continue;
				lock(shared); var sleep = field(ROUND) == seen; if (sleep) set(ASLEEP, field(ASLEEP) + 1); unlock(shared);
				if (sleep) await(bell, -1); spin = 0;
			}
			seen = field(ROUND); work(me);
		}
	}
	private static void work(int me) {
		while (true) {
			lock(shared); int i = field(NEXT), kind = Work.kind; if (i < field(JOBS)) set(NEXT, i + 1); else i = -1; unlock(shared);
			if (i < 0) return;
			Work.run(kind, i, me);
			lock(shared); set(DONE, field(DONE) + 1); unlock(shared);
		}
	}
	/** Runs Work.run(kind, 0 .. jobs - 1) on all threads and returns when all is done. */
	static void run(int kind, int jobs) { if (jobs <= 0) return; var start = System.nanoTime(); hand(kind, jobs); Work.nanos[kind] += System.nanoTime() - start; Work.rounds[kind]++; }
	private static void hand(int kind, int jobs) {
		lock(shared); Work.kind = kind; set(NEXT, 0); set(JOBS, jobs); set(DONE, 0); set(ROUND, field(ROUND) + 1); int asleep = field(ASLEEP); set(ASLEEP, 0); unlock(shared);
		if (asleep > 0) release(bell, asleep, Win.none());
		work(0);
		for (int spin = 1; field(DONE) != jobs; spin++) { look(); if (spin % SPINS == 0) rest(); }
	}
}
