package dev.resneak.sync;

import java.util.List;

/** Implemented on the local player by a mixin, so that the packet listener mixin can reach it. */
public interface LocalPlayerHooks {
	/** Returns {@code items} itself unless something has to be held back; never modifies it. */
	List<?> resneak$filterData(List<?> items);

	/** Called after the server replaced the player's attribute modifiers; removes a stale sprint boost. */
	void resneak$afterAttributes();
}
