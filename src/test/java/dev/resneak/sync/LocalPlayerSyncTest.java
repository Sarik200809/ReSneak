package dev.resneak.sync;

import static dev.resneak.sync.LocalPlayerSync.OFFHAND;
import static dev.resneak.sync.LocalPlayerSync.SPRINT;
import static dev.resneak.sync.LocalPlayerSync.SWIM;
import static dev.resneak.sync.LocalPlayerSync.USING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LocalPlayerSyncTest {
	private static final long WINDOW = 500;
	private static final int ON_FIRE = 1;
	private static final int ELYTRA = 1 << 7;
	private static final int RIPTIDE = 4;

	private final LocalPlayerSync sync = started();

	private static LocalPlayerSync started() {
		LocalPlayerSync sync = new LocalPlayerSync();
		sync.observeFlags(0, 0);
		sync.observeUse(0, 0);
		return sync;
	}

	@Test
	void staleSprintEchoIsHeldAndTheFinalEchoSettlesIt() {
		sync.observeFlags(SPRINT, 100);
		sync.observeFlags(0, 150);
		assertEquals(0, sync.filterShared(SPRINT, 300, WINDOW));
		assertTrue(sync.hasPending());
		assertEquals(0, sync.filterShared(0, 350, WINDOW));
		assertFalse(sync.hasPending());
		assertEquals(0, sync.expireShared(0, 5000, WINDOW));
	}

	@Test
	void repeatedTapsNeverShowAStaleValue() {
		int local = 0;
		for (int tap = 0; tap < 20; tap++) {
			local ^= SPRINT;
			long now = 100 + tap * 100L;
			sync.observeFlags(local, now);
			// The echo of the previous tap arrives only now, always the opposite of the local value.
			assertEquals(local, sync.filterShared(local ^ SPRINT, now + 50, WINDOW));
			assertEquals(local, sync.expireShared(local, now + 60, WINDOW));
		}
		assertEquals(local, sync.filterShared(local, 2200, WINDOW));
		assertFalse(sync.hasPending());
	}

	@Test
	void windowRunsFromTheLatestChange() {
		sync.observeFlags(SPRINT, 100);
		sync.observeFlags(0, 500);
		assertEquals(0, sync.filterShared(SPRINT, 900, WINDOW));
	}

	@Test
	void unchangedObservationsDoNotExtendTheWindow() {
		sync.observeFlags(SPRINT, 100);
		sync.observeFlags(SPRINT, 590);
		assertEquals(0, sync.filterShared(0, 600, WINDOW));
	}

	@Test
	void overrideDuringTheWindowIsAppliedWhenItEnds() {
		sync.observeFlags(SPRINT, 100);
		assertEquals(SPRINT, sync.filterShared(SPRINT, 200, WINDOW));
		assertEquals(SPRINT, sync.filterShared(0, 250, WINDOW));
		assertEquals(SPRINT, sync.expireShared(SPRINT, 599, WINDOW));
		assertEquals(0, sync.expireShared(SPRINT, 600, WINDOW));
		assertFalse(sync.hasPending());
		// Applying it was not a local change, so the server can set it again at once.
		sync.observeFlags(0, 650);
		assertEquals(SPRINT, sync.filterShared(SPRINT, 700, WINDOW));
	}

	@Test
	void overrideAfterTheWindowPassesAtOnce() {
		sync.observeFlags(SPRINT, 100);
		assertEquals(0, sync.filterShared(0, 600, WINDOW));
		assertFalse(sync.hasPending());
	}

	@Test
	void withoutALocalChangeTheServerIsAlwaysObeyed() {
		assertEquals(SPRINT | SWIM, sync.filterShared(SPRINT | SWIM, 100, WINDOW));
		sync.observeFlags(SPRINT | SWIM, 110);
		assertEquals(0, sync.filterShared(0, 120, WINDOW));
	}

	@Test
	void otherBitsPassWhileSprintAndSwimAreHeld() {
		sync.observeFlags(SPRINT | SWIM, 100);
		assertEquals(ON_FIRE | ELYTRA | SPRINT | SWIM, sync.filterShared(ON_FIRE | ELYTRA, 200, WINDOW));
		assertEquals(ON_FIRE | SPRINT | SWIM, sync.filterShared(ON_FIRE | SPRINT | SWIM, 210, WINDOW));
		assertFalse(sync.hasPending());
	}

	@Test
	void sprintAndSwimHaveTheirOwnWindows() {
		sync.observeFlags(SWIM, 100);
		assertEquals(SPRINT | SWIM, sync.filterShared(SPRINT, 200, WINDOW));
		assertEquals(SPRINT, sync.expireShared(SPRINT | SWIM, 600, WINDOW));
	}

	@Test
	void staleItemUseEchoDoesNotRestartTheItem() {
		sync.observeUse(USING | OFFHAND, 100);
		sync.observeUse(0, 150);
		assertEquals(0, sync.filterLiving(USING | OFFHAND, 300, WINDOW));
		// Vanilla leaves the hand bit set after a use ends.
		assertEquals(OFFHAND, sync.filterLiving(OFFHAND, 350, WINDOW));
		assertFalse(sync.hasPending());
		assertEquals(-1, sync.expireLiving(OFFHAND, 5000, WINDOW));
	}

	@Test
	void staleStopDoesNotEndASecondUse() {
		sync.observeUse(USING, 100);
		sync.observeUse(0, 150);
		sync.observeUse(USING, 200);
		assertEquals(USING, sync.filterLiving(USING, 400, WINDOW));
		assertEquals(USING | RIPTIDE, sync.filterLiving(RIPTIDE, 450, WINDOW));
		assertEquals(USING, sync.filterLiving(USING, 500, WINDOW));
		assertFalse(sync.hasPending());
	}

	@Test
	void shieldDisabledRightAfterRaisingItIsAppliedLate() {
		sync.observeUse(USING, 100);
		assertEquals(USING, sync.filterLiving(0, 200, WINDOW));
		assertEquals(-1, sync.expireLiving(USING, 599, WINDOW));
		assertEquals(0, sync.expireLiving(USING, 600, WINDOW));
		assertEquals(-1, sync.expireLiving(0, 700, WINDOW));
	}

	@Test
	void dueItemUseIsAppliedEvenIfTheByteAlreadyMatches() {
		sync.observeUse(USING, 100);
		assertEquals(USING, sync.filterLiving(0, 200, WINDOW));
		// The client never wrote its predicted use into the byte.
		assertEquals(0, sync.expireLiving(0, 600, WINDOW));
	}

	@Test
	void foodFinishedLongAfterStartingStopsAtOnce() {
		sync.observeUse(USING, 100);
		assertEquals(0, sync.filterLiving(0, 1800, WINDOW));
	}

	@Test
	void useThatCouldNotStartIsNotMistakenForALocalChange() {
		assertEquals(USING, sync.filterLiving(USING, 100, WINDOW));
		sync.useApplied(0);
		sync.observeUse(0, 150);
		assertEquals(USING, sync.filterLiving(USING, 200, WINDOW));
	}

	@Test
	void lagBeyondTheCapFallsBackToVanillaAndStillConverges() {
		long window = LocalPlayerSync.windowMillis(10_000);
		assertEquals(LocalPlayerSync.CAP_MILLIS, window);
		sync.observeFlags(SPRINT, 100);
		sync.observeFlags(0, 200);
		long late = 200 + window;
		assertEquals(SPRINT, sync.filterShared(SPRINT, late, window));
		sync.observeFlags(SPRINT, late);
		assertEquals(0, sync.filterShared(0, late + 100, window));
	}

	@Test
	void constantTappingCannotHoldAServerValueForever() {
		sync.observeFlags(SPRINT, 100);
		assertEquals(SPRINT, sync.filterShared(0, 200, WINDOW));
		// The server says nothing more, while the player taps on.
		sync.observeFlags(0, 300);
		sync.observeFlags(SPRINT, 400);
		sync.observeFlags(0, 550);
		sync.observeFlags(SPRINT, 650);
		assertEquals(SPRINT, sync.expireShared(SPRINT, 699, WINDOW));
		assertEquals(0, sync.expireShared(SPRINT, 700, WINDOW));
		assertFalse(sync.hasPending());
	}

	@Test
	void repeatingAHeldValueDoesNotHoldItLonger() {
		sync.observeFlags(SPRINT, 100);
		sync.filterShared(0, 200, WINDOW);
		sync.observeFlags(0, 300);
		sync.observeFlags(SPRINT, 400);
		sync.filterShared(ON_FIRE, 600, WINDOW);
		assertEquals(0, sync.expireShared(SPRINT, 700, WINDOW));
	}

	@Test
	void windowFollowsLatency() {
		assertEquals(LocalPlayerSync.MARGIN_MILLIS, LocalPlayerSync.windowMillis(-1));
		assertEquals(650, LocalPlayerSync.windowMillis(200));
		assertEquals(LocalPlayerSync.CAP_MILLIS, LocalPlayerSync.windowMillis(Integer.MAX_VALUE));
	}

	@Test
	void resetForgetsChangesAndHeldValues() {
		sync.observeFlags(SPRINT, 100);
		sync.observeUse(USING, 100);
		sync.filterShared(0, 200, WINDOW);
		sync.filterLiving(0, 200, WINDOW);
		sync.resetFlags();
		sync.resetUse();
		assertFalse(sync.hasPending());
		assertFalse(sync.sprintRecent(200, WINDOW));
		assertEquals(SPRINT, sync.expireShared(SPRINT, 5000, WINDOW));
		// The first observation after a reset is a starting point, not a change.
		sync.observeFlags(SPRINT, 300);
		assertEquals(0, sync.filterShared(0, 310, WINDOW));
	}
}
