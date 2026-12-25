package dev.resneak.sync;

/**
 * Guards one piece of state that both the client and the server write. While a change the client made
 * itself is recent, a server value that disagrees is held back instead of applied. It is applied after all
 * once the change is old, or once the server has said nothing else for a whole window: a server that
 * accepted later changes would have echoed them by then. So the two sides cannot stay apart, not even
 * when the client keeps changing the value.
 */
final class EchoGate {
	private boolean primed;
	private boolean recent;
	private boolean pending;
	private int local;
	private int withheld;
	private long changedAt;
	private long withheldAt;

	/** Call with the client's current value. A difference from the last known one is a local change. */
	void observe(int current, long now) {
		if (primed && current != local) {
			recent = true;
			changedAt = now;
		}
		primed = true;
		local = current;
	}

	/** Returns the value to apply for a server value: the server's, or the local one to hold it back. */
	int filter(int server, long now, long window) {
		if (server != local && isRecent(now, window)) {
			if (!pending || withheld != server) {
				withheldAt = now;
			}
			pending = true;
			withheld = server;
			return local;
		}
		pending = false;
		primed = true;
		local = server;
		return server;
	}

	/** True once, when a held server value is due and still differs; {@link #local()} is then that value. */
	boolean expire(long now, long window) {
		if (!pending || isRecent(now, window) && now - withheldAt < window) {
			return false;
		}
		pending = false;
		if (withheld == local) {
			return false;
		}
		local = withheld;
		recent = false;
		return true;
	}

	/** Records what a server value really turned into, without counting it as a local change. */
	void applied(int actual) {
		local = actual;
	}

	boolean isRecent(long now, long window) {
		if (recent && now - changedAt >= window) {
			recent = false;
		}
		return recent;
	}

	boolean isPending() {
		return pending;
	}

	int local() {
		return local;
	}

	void reset() {
		primed = false;
		recent = false;
		pending = false;
		local = 0;
	}
}
