package dev.resneak.sync;

/**
 * Which parts of a late server echo the local player should ignore for now. One instance belongs to
 * one player object, so a respawn, dimension change or reconnect starts from nothing.
 *
 * <p>"Shared flags" and "living flags" are the entity data bytes of those names. "Use bits" are the
 * client's own item use in living flag form: 0 when idle, {@link #USING} in the main hand,
 * {@code USING | OFFHAND} in the other. All times are milliseconds from one monotonic clock.
 */
public final class LocalPlayerSync {
	public static final int SPRINT = 1 << 3;
	public static final int SWIM = 1 << 4;
	public static final int USING = 1;
	public static final int OFFHAND = 2;

	/** Server tick, client tick and jitter on top of the round trip; also covers a still unknown ping. */
	static final long MARGIN_MILLIS = 350;
	/** A held server value is applied at most this long after the client's last change of it. */
	static final long CAP_MILLIS = 2000;

	private final EchoGate sprint = new EchoGate();
	private final EchoGate swim = new EchoGate();
	private final EchoGate use = new EchoGate();

	public static long windowMillis(int latencyMillis) {
		long latency = Math.max(latencyMillis, 0);
		return Math.min(latency + latency / 2 + MARGIN_MILLIS, CAP_MILLIS);
	}

	public void observeFlags(int sharedFlags, long now) {
		sprint.observe(sharedFlags & SPRINT, now);
		swim.observe(sharedFlags & SWIM, now);
	}

	public void observeUse(int useBits, long now) {
		use.observe(useBits, now);
	}

	/** The shared flags to apply for the server's; every bit but sprint and swim passes through. */
	public int filterShared(int server, long now, long window) {
		int kept = sprint.filter(server & SPRINT, now, window) | swim.filter(server & SWIM, now, window);
		return server & ~(SPRINT | SWIM) | kept;
	}

	/** The living flags to apply for the server's; only item use and its hand can be held back. */
	public int filterLiving(int server, long now, long window) {
		int bits = (server & USING) != 0 ? server & (USING | OFFHAND) : 0;
		int kept = use.filter(bits, now, window);
		return kept == bits ? server : server & ~(USING | OFFHAND) | kept;
	}

	/** Tell the gate what item use really is when applying a server value did not produce it. */
	public void useApplied(int useBits) {
		use.applied(useBits);
	}

	public boolean hasPending() {
		return sprint.isPending() || swim.isPending() || use.isPending();
	}

	/** The shared flags after applying held values that are now due; {@code current} if none are. */
	public int expireShared(int current, long now, long window) {
		if (sprint.expire(now, window)) {
			current = current & ~SPRINT | sprint.local();
		}
		if (swim.expire(now, window)) {
			current = current & ~SWIM | swim.local();
		}
		return current;
	}

	/**
	 * The living flags to apply for a held item use that is now due, or -1 if none is. It can equal
	 * {@code current} and still needs applying: the client predicts item use without writing the byte.
	 */
	public int expireLiving(int current, long now, long window) {
		return use.expire(now, window) ? current & ~(USING | OFFHAND) | use.local() : -1;
	}

	/** Whether the client changed sprinting so recently that the server's view of it may be stale. */
	public boolean sprintRecent(long now, long window) {
		return sprint.isRecent(now, window);
	}

	public void resetFlags() {
		sprint.reset();
		swim.reset();
	}

	public void resetUse() {
		use.reset();
	}
}
