package dev.resneak.gametest;

import dev.resneak.gametest.mixin.CameraAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Records the local player's state at the end of every tick and after every entity data or attributes packet for them. */
public final class Probe {
	/** eyeHeight is NaN for samples taken between ticks. */
	record Sample(Pose pose, boolean sprinting, boolean usingItem, boolean scoping, boolean glowing,
			boolean speedBoost, float eyeHeight) {
	}

	/** Client thread only, like every write to it. */
	private static final List<Sample> SAMPLES = new ArrayList<>();
	private static boolean recording;

	private Probe() {
	}

	public static void afterPacket(int entityId) {
		LocalPlayer player = Minecraft.getInstance().player;

		if (player != null && player.getId() == entityId) {
			add(player, Float.NaN);
		}
	}

	static void endOfTick(Minecraft client) {
		if (client.player != null) {
			//? if >=26.1 {
			Camera camera = client.gameRenderer.mainCamera();
			//?} else {
			/*Camera camera = client.gameRenderer.getMainCamera();
			*///?}
			add(client.player, ((CameraAccessor) camera).resneakTest$eyeHeight());
		}
	}

	/** Starts over, with the current state as the first sample. */
	static void start(Minecraft client) {
		SAMPLES.clear();
		recording = true;
		endOfTick(client);
	}

	static List<Sample> stop() {
		recording = false;
		return List.copyOf(SAMPLES);
	}

	private static void add(LocalPlayer player, float eyeHeight) {
		if (recording) {
			SAMPLES.add(new Sample(player.getPose(), player.isSprinting(), player.isUsingItem(), player.isScoping(),
					player.isCurrentlyGlowing(), hasSpeedBoost(player), eyeHeight));
		}
	}

	/** The sprint speed modifier, which the FOV follows. The server sends it apart from the sprint flag. */
	static boolean hasSpeedBoost(LocalPlayer player) {
		return player.getAttributeValue(Attributes.MOVEMENT_SPEED)
				> player.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) + 1.0E-4;
	}

	/** How many times the state went from off to on. */
	static int turnedOn(List<Sample> samples, Predicate<Sample> state) {
		int count = 0;

		for (int i = 1; i < samples.size(); i++) {
			if (!state.test(samples.get(i - 1)) && state.test(samples.get(i))) {
				count++;
			}
		}

		return count;
	}

	/** How many separate times the camera started moving down. */
	static int eyeDips(List<Sample> samples) {
		int dips = 0;
		float previous = Float.NaN;
		boolean falling = false;

		for (Sample sample : samples) {
			float height = sample.eyeHeight();

			if (Float.isNaN(height)) {
				continue;
			}

			boolean fallingNow = height < previous - 0.001F;

			if (fallingNow && !falling) {
				dips++;
			}

			falling = fallingNow;
			previous = height;
		}

		return dips;
	}

	/** The poses in order, without repeats. */
	static List<Pose> poses(List<Sample> samples) {
		List<Pose> poses = new ArrayList<>();

		for (Sample sample : samples) {
			if (poses.isEmpty() || poses.get(poses.size() - 1) != sample.pose()) {
				poses.add(sample.pose());
			}
		}

		return poses;
	}
}
