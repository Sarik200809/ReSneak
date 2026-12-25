package dev.resneak.config;

/** Read on the client thread only. Plain static fields so the packet path does no lookups. */
public final class ReSneakConfig {
	/** MC-159163: ignore late echoes of the local player's own pose. */
	public static boolean fixPose = true;
	/** MC-248973: hold back late echoes of the local player's own sprint and swim flags. */
	public static boolean fixSprint = true;
	/** MC-248973: hold back late echoes of the local player's own item use (spyglass and others). */
	public static boolean fixItemUse = true;

	private ReSneakConfig() {
	}

	public static void load() {
	}
}
