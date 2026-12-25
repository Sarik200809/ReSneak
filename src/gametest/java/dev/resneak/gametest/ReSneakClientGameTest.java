package dev.resneak.gametest;

import dev.resneak.config.ReSneakConfig;
import dev.resneak.gametest.mixin.ConnectionAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Plays each case against a real dedicated server with 150 ms of added latency each way, first with the fixes off,
 * which must show the vanilla bugs, then with them on. The "exactly once" checks for the second round only fail
 * the test with -Dresneak.gametest.assertFix=true (Gradle: -PassertFix=true); the counts are always logged.
 */
@SuppressWarnings("UnstableApiUsage")
public class ReSneakClientGameTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("ReSneak Game Test");
	private static final boolean ASSERT_FIX = Boolean.getBoolean("resneak.gametest.assertFix");
	/** Long enough for every packet of the case before to have made its round trip. */
	private static final int SETTLE_TICKS = 30;

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestDedicatedServerContext server;
	private LatencyHandler latency;
	private boolean fix;
	private List<Pose> vanillaDeathPoses;
	private int vanillaBoostTicks;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		Properties properties = new Properties();
		properties.setProperty("level-type", "minecraft:flat");
		properties.setProperty("generate-structures", "false");
		properties.setProperty("difficulty", "peaceful");
		properties.setProperty("gamemode", "survival");
		properties.setProperty("view-distance", "5");
		properties.setProperty("simulation-distance", "5");
		// So that several versions can be tested at the same time
		properties.setProperty("server-port", Integer.toString(freePort()));

		try (TestDedicatedServerContext dedicated = context.worldBuilder().createServer(properties);
				var connection = dedicated.connect()) {
			server = dedicated;
			//? if >=26.1 {
			connection.waitForChunksRender();
			//?} else {
			/*connection.getClientWorld().waitForChunksRender();
			*///?}
			latency = LatencyHandler.install(context.computeOnClient(client ->
					((ConnectionAccessor) client.getConnection().getConnection()).resneakTest$channel()));

			try {
				run(false);
				run(true);

				check(latency.entityDataPackets() > 0, "no entity data packets were seen");
				int changed = latency.changedEntityDataPackets();
				LOGGER.info("RESULT packets: {} entity data packets, {} changed by handling", latency.entityDataPackets(), changed);
				check(changed == 0, changed + " entity data packets had their packedItems changed");
			} finally {
				latency.uninstall();
			}
		}

		if (!failures.isEmpty()) {
			throw new AssertionError("ReSneak game test failed:\n  " + String.join("\n  ", failures));
		}
	}

	private static int freePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void run(boolean fixOn) {
		fix = fixOn;
		context.runOnClient(client -> {
			ReSneakConfig.fixPose = fixOn;
			ReSneakConfig.fixSprint = fixOn;
			ReSneakConfig.fixItemUse = fixOn;
		});

		tapSneak("tap sneak");
		tapSprint();
		useSpyglass();
		serverCancelsSettledSprint();
		serverCancelsNewSprint();
		restartSprint();
		serverGlows();
		serverGlowsDuringSprintTap();
		serverForcesDyingPose();
		serverEndsDyingPoseInsideBlocks();
		death();
		// The new player after a respawn must behave like the first one
		tapSneak("tap sneak after respawn");
	}

	private void tapSneak(String name) {
		List<Probe.Sample> samples = record(() -> {
			context.getInput().holdKey(options -> options.keyShift);
			ticks(2);
			context.getInput().releaseKey(options -> options.keyShift);
			ticks(SETTLE_TICKS);
		});

		expectOnce(name, "STANDING->CROUCHING", Probe.turnedOn(samples, sample -> sample.pose() == Pose.CROUCHING));
		expectOnce(name, "eye height dips", Probe.eyeDips(samples));
	}

	private void tapSprint() {
		List<Probe.Sample> samples = record(this::tapSprintKeys);
		expectOnce("tap sprint", "sprinting off->on", Probe.turnedOn(samples, Probe.Sample::sprinting));
		expectOnce("tap sprint", "speed boost off->on", Probe.turnedOn(samples, Probe.Sample::speedBoost));
		expectClient("tap sprint", "without a speed boost", client -> !Probe.hasSpeedBoost(client.player));
	}

	private void tapSprintKeys() {
		context.getInput().holdKey(options -> options.keyUp);
		ticks(5);
		context.getInput().holdKey(options -> options.keySprint);
		ticks(2);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		ticks(SETTLE_TICKS);
	}

	private void useSpyglass() {
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:spyglass");

		List<Probe.Sample> samples = record(() -> {
			context.getInput().holdKey(options -> options.keyUse);
			ticks(2);
			context.getInput().releaseKey(options -> options.keyUse);
			ticks(SETTLE_TICKS);
		});

		expectOnce("spyglass", "isUsingItem off->on", Probe.turnedOn(samples, Probe.Sample::usingItem));
		expectOnce("spyglass", "isScoping off->on", Probe.turnedOn(samples, Probe.Sample::scoping));
		server.runCommand("clear @a");
	}

	/** Starts a sprint that lasts after the sprint key is let go, for as long as forward stays held. */
	private void startSprinting() {
		context.getInput().holdKey(options -> options.keyUp);
		ticks(2);
		context.getInput().holdKey(options -> options.keySprint);
		ticks(2);
		context.getInput().releaseKey(options -> options.keySprint);
	}

	private void serverCancelsSettledSprint() {
		record(() -> {
			startSprinting();
			ticks(SETTLE_TICKS);
			check(clientIs(client -> client.player.isSprinting()), label("server cancel") + ": the client is not sprinting");
			onServerPlayer(player -> player.setSprinting(false));
			ticks(SETTLE_TICKS);
			expectClient("server cancels a settled sprint", "stopped sprinting", client -> !client.player.isSprinting());
			expectClient("server cancels a settled sprint", "without a speed boost", client -> !Probe.hasSpeedBoost(client.player));
			context.getInput().releaseKey(options -> options.keyUp);
			ticks(SETTLE_TICKS);
		});
	}

	/** The echo of the start is still on its way when the server says stop. */
	private void serverCancelsNewSprint() {
		record(() -> {
			startSprinting();

			for (int i = 0; i < 10 && !server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).isSprinting()); i++) {
				ticks(1);
			}

			onServerPlayer(player -> {
				check(player.isSprinting(), label("early server cancel") + ": the server never saw the sprint");
				player.setSprinting(false);
			});
			boostEndsAsSoonAsInVanilla();
			expectClient("server cancels a new sprint", "stopped sprinting", client -> !client.player.isSprinting());
			expectClient("server cancels a new sprint", "without a speed boost", client -> !Probe.hasSpeedBoost(client.player));
			context.getInput().releaseKey(options -> options.keyUp);
			ticks(SETTLE_TICKS);
		});
	}

	/** Keeping the speed boost after the server took it away would look like speed hacking. */
	private void boostEndsAsSoonAsInVanilla() {
		int boosted = 0;

		for (int i = 0; i < SETTLE_TICKS; i++) {
			ticks(1);

			if (clientIs(client -> Probe.hasSpeedBoost(client.player))) {
				boosted++;
			}
		}

		LOGGER.info("RESULT {}: speed boost lasted {} more ticks", label("server cancels a new sprint"), boosted);

		if (!fix) {
			vanillaBoostTicks = boosted;
		} else {
			check(boosted <= vanillaBoostTicks + 1, label("server cancels a new sprint") + ": the speed boost lasted "
					+ boosted + " ticks, in vanilla " + vanillaBoostTicks);
		}
	}

	/** The echo of the stop arrives after sprinting has started again. */
	private void restartSprint() {
		List<Probe.Sample> samples = record(() -> {
			startSprinting();
			ticks(SETTLE_TICKS);
			context.runOnClient(Probe::start);
			context.getInput().releaseKey(options -> options.keyUp);
			ticks(2);
			context.getInput().holdKey(options -> options.keyUp);
			context.getInput().holdKey(options -> options.keySprint);
			ticks(2);
			context.getInput().releaseKey(options -> options.keySprint);
			ticks(SETTLE_TICKS);

			if (fix) {
				expectClient("restart sprint", "sprinting", client -> client.player.isSprinting());
				expectClient("restart sprint", "with a speed boost", client -> Probe.hasSpeedBoost(client.player));
			}

			context.getInput().releaseKey(options -> options.keyUp);
			ticks(SETTLE_TICKS);
		});

		int count = Probe.turnedOn(samples, Probe.Sample::sprinting);
		LOGGER.info("RESULT {}: sprinting off->on = {}, speed boost off->on = {}", label("restart sprint"), count,
				Probe.turnedOn(samples, Probe.Sample::speedBoost));

		if (fix && ASSERT_FIX) {
			check(count == 1, label("restart sprint") + ": sprinting off->on = " + count + ", expected 1");
		}
	}

	private void serverGlows() {
		record(() -> {
			onServerPlayer(player -> player.setGlowingTag(true));
			ticks(SETTLE_TICKS);
			expectClient("server sets glowing", "glowing", client -> client.player.isCurrentlyGlowing());
			onServerPlayer(player -> player.setGlowingTag(false));
			ticks(SETTLE_TICKS);
			expectClient("server clears glowing", "not glowing", client -> !client.player.isCurrentlyGlowing());
		});
	}

	/** Glowing shares a byte with sprinting, so the packet carrying it can also carry a stale sprint bit. */
	private void serverGlowsDuringSprintTap() {
		List<Probe.Sample> samples = record(() -> {
			context.getInput().holdKey(options -> options.keyUp);
			ticks(5);
			context.getInput().holdKey(options -> options.keySprint);
			ticks(2);
			context.getInput().releaseKey(options -> options.keySprint);
			context.getInput().releaseKey(options -> options.keyUp);
			// The server has the start of the sprint by now, but not yet its end
			ticks(2);
			onServerPlayer(player -> player.setGlowingTag(true));
			ticks(SETTLE_TICKS);
		});

		expectClient("glow during a sprint tap", "glowing and not sprinting",
				client -> client.player.isCurrentlyGlowing() && !client.player.isSprinting());
		expectOnce("glow during a sprint tap", "sprinting off->on", Probe.turnedOn(samples, Probe.Sample::sprinting));
		onServerPlayer(player -> player.setGlowingTag(false));
		ticks(SETTLE_TICKS);
	}

	/** A pose the client never predicts itself has to reach it. */
	private void serverForcesDyingPose() {
		List<Probe.Sample> samples = record(() -> {
			onServerPlayer(player -> player.setPose(Pose.DYING));
			ticks(SETTLE_TICKS);
		});

		List<Pose> poses = Probe.poses(samples);
		LOGGER.info("RESULT {}: poses {}", label("server sets the DYING pose"), poses);
		check(poses.contains(Pose.DYING), label("server sets the DYING pose") + ": it never reached the client");
		expectClient("server sets the DYING pose", "standing again", client -> client.player.getPose() == Pose.STANDING);
	}

	/** Inside blocks the client can't work out a pose itself, so it depends on the server's. */
	private void serverEndsDyingPoseInsideBlocks() {
		record(() -> {
			server.runCommand("fill -2 -60 -2 2 -56 2 minecraft:stone");
			ticks(SETTLE_TICKS);
			onServerPlayer(player -> player.setPose(Pose.DYING));
			ticks(SETTLE_TICKS / 2);
			expectClient("pose inside blocks", "dying", client -> client.player.getPose() == Pose.DYING);
			onServerPlayer(player -> player.setPose(Pose.STANDING));
			ticks(SETTLE_TICKS / 2);
			expectClient("pose inside blocks", "standing", client -> client.player.getPose() == Pose.STANDING);
			server.runCommand("fill -2 -60 -2 2 -56 2 minecraft:air");
			ticks(SETTLE_TICKS);
		});
	}

	/**
	 * Vanilla does not give your own player the DYING pose on death (ServerPlayer skips the code that sets it), so
	 * what is checked is that the fixes change nothing compared with the run without them.
	 */
	private void death() {
		List<Probe.Sample> samples = record(() -> {
			server.runCommand("kill @a");
			ticks(SETTLE_TICKS);
			check(clientIs(client -> screen(client) instanceof DeathScreen), label("death") + ": no death screen");
			context.runOnClient(client -> client.player.respawn());
			ticks(SETTLE_TICKS * 2);
		});

		List<Pose> poses = Probe.poses(samples);
		LOGGER.info("RESULT fix={} death and respawn: poses {}", fix ? "on" : "off", poses);
		expectClient("respawn", "alive, standing, with no screen open", client ->
				screen(client) == null && client.player.isAlive() && client.player.getPose() == Pose.STANDING);

		if (!fix) {
			vanillaDeathPoses = poses;
		} else {
			check(poses.equals(vanillaDeathPoses), label("death") + ": poses " + poses + " differ from vanilla " + vanillaDeathPoses);
		}
	}

	private static Screen screen(Minecraft client) {
		//? if >=26.1 {
		return client.gui.screen();
		//?} else {
		/*return client.screen;
		*///?}
	}

	/** Puts the player back on the start spot, waits for the network to go quiet, then records the case. */
	private List<Probe.Sample> record(Runnable scenario) {
		server.runCommand("tp @a 0.5 -60 0.5 0 0");
		ticks(SETTLE_TICKS);
		context.runOnClient(Probe::start);
		scenario.run();
		return context.computeOnClient(client -> Probe.stop());
	}

	private void ticks(int count) {
		for (int i = 0; i < count; i++) {
			latency.advance();
			// The packets just released are on a real socket; give them time to land before both sides tick
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}

			context.waitTick();
			context.runOnClient(Probe::endOfTick);
		}
	}

	private void onServerPlayer(Consumer<ServerPlayer> action) {
		server.runOnServer(s -> action.accept(s.getPlayerList().getPlayers().get(0)));
	}

	private boolean clientIs(Predicate<Minecraft> predicate) {
		return context.computeOnClient(predicate::test);
	}

	private String label(String name) {
		return "fix=" + (fix ? "on" : "off") + " " + name;
	}

	/** For things that must hold with the fixes on or off. */
	private void expectClient(String name, String what, Predicate<Minecraft> predicate) {
		boolean holds = clientIs(predicate);
		LOGGER.info("RESULT {}: {} = {}", label(name), what, holds);
		check(holds, label(name) + ": expected the client to be " + what);
	}

	/** Vanilla does these twice or more; the fix must make it once. */
	private void expectOnce(String name, String what, int count) {
		LOGGER.info("RESULT {}: {} = {}", label(name), what, count);

		if (!fix) {
			check(count >= 2, label(name) + ": the vanilla bug did not reproduce, " + what + " = " + count);
		} else if (ASSERT_FIX) {
			check(count == 1, label(name) + ": " + what + " = " + count + ", expected 1");
		}
	}

	private void check(boolean condition, String message) {
		if (!condition) {
			LOGGER.error("FAILED {}", message);
			failures.add(message);
		}
	}
}
