package dev.resneak.mixin;

import dev.resneak.config.ReSneakConfig;
import dev.resneak.sync.LocalPlayerHooks;
import dev.resneak.sync.LocalPlayerSync;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin implements LocalPlayerHooks {
	@Unique
	private final LocalPlayerSync resneak$sync = new LocalPlayerSync();

	/** Notes what the client changed this tick, and applies held server values that are now due. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void resneak$reconcile(CallbackInfo ci) {
		long now = resneak$now();
		resneak$observe(now);
		if (!resneak$sync.hasPending()) {
			return;
		}
		LocalPlayer self = (LocalPlayer) (Object) this;
		SynchedEntityData data = self.getEntityData();
		long window = resneak$window();

		EntityDataAccessor<Byte> sharedId = EntityAccessor.resneak$sharedFlags();
		int shared = data.get(sharedId) & 0xFF;
		int nextShared = resneak$sync.expireShared(shared, now, window);
		if (nextShared != shared) {
			data.assignValues(List.of(SynchedEntityData.DataValue.create(sharedId, (byte) nextShared)));
			if (((nextShared ^ shared) & LocalPlayerSync.SPRINT) != 0) {
				// The data byte does not carry the speed modifier; make it agree with the flag.
				self.setSprinting(self.isSprinting());
			}
		}

		EntityDataAccessor<Byte> livingId = LivingEntityAccessor.resneak$livingFlags();
		int nextLiving = resneak$sync.expireLiving(data.get(livingId) & 0xFF, now, window);
		if (nextLiving >= 0) {
			// Starts or stops the item through LocalPlayer.onSyncedDataUpdated, like the held packet would have.
			data.assignValues(List.of(SynchedEntityData.DataValue.create(livingId, (byte) nextLiving)));
			resneak$sync.useApplied(resneak$useBits());
		}
	}

	@Override
	public List<?> resneak$filterData(List<?> items) {
		boolean fixPose = ReSneakConfig.fixPose;
		boolean fixSprint = ReSneakConfig.fixSprint;
		boolean fixItemUse = ReSneakConfig.fixItemUse;
		long now = resneak$now();
		resneak$observe(now);
		if (!fixPose && !fixSprint && !fixItemUse) {
			return items;
		}
		LocalPlayer self = (LocalPlayer) (Object) this;
		long window = resneak$window();

		// Stays null until an entry really has to change.
		List<Object> copy = null;
		for (int i = 0, size = items.size(); i < size; i++) {
			SynchedEntityData.DataValue<?> value = (SynchedEntityData.DataValue<?>) items.get(i);
			Object result = value;
			int id = value.id();
			if (fixPose && id == EntityAccessor.resneak$pose().id()) {
				// Both must be client poses: only the server can end one of its own, such as sleeping.
				if (value.value() != self.getPose() && resneak$isClientPose((Pose) value.value())
						&& resneak$isClientPose(self.getPose())) {
					result = null;
				}
			} else if (fixSprint && id == EntityAccessor.resneak$sharedFlags().id()) {
				int server = (Byte) value.value() & 0xFF;
				int kept = resneak$sync.filterShared(server, now, window);
				if (kept != server) {
					result = SynchedEntityData.DataValue.create(EntityAccessor.resneak$sharedFlags(), (byte) kept);
				}
			} else if (fixItemUse && id == LivingEntityAccessor.resneak$livingFlags().id()) {
				int server = (Byte) value.value() & 0xFF;
				int kept = resneak$sync.filterLiving(server, now, window);
				if (kept != server) {
					result = SynchedEntityData.DataValue.create(LivingEntityAccessor.resneak$livingFlags(), (byte) kept);
				}
				resneak$noteUseResult(kept);
			}
			if (copy == null && result != value) {
				copy = new ArrayList<>(items.subList(0, i));
			}
			if (copy != null && result != null) {
				copy.add(result);
			}
		}
		return copy == null ? items : copy;
	}

	@Override
	public void resneak$afterAttributes() {
		long now = resneak$now();
		resneak$observe(now);
		LocalPlayer self = (LocalPlayer) (Object) this;
		// Never the other way round: adding a boost the server took away would make the player faster than
		// the server allows. If it was only a late echo, the echo of the newer sprint brings the boost back.
		if (!self.isSprinting() && resneak$sync.sprintRecent(now, resneak$window())) {
			self.setSprinting(false);
		}
	}

	/** A disabled fix forgets its state, so that nothing held before can be applied later. */
	@Unique
	private void resneak$observe(long now) {
		if (ReSneakConfig.fixSprint) {
			LocalPlayer self = (LocalPlayer) (Object) this;
			resneak$sync.observeFlags(self.getEntityData().get(EntityAccessor.resneak$sharedFlags()) & 0xFF, now);
		} else {
			resneak$sync.resetFlags();
		}
		if (ReSneakConfig.fixItemUse) {
			resneak$sync.observeUse(resneak$useBits(), now);
		} else {
			resneak$sync.resetUse();
		}
	}

	/**
	 * A server "using" value does not always take effect: vanilla keeps a use that is already running in its
	 * hand, and will not start one with an empty hand. The gate must not take that for a local change.
	 */
	@Unique
	private void resneak$noteUseResult(int livingFlags) {
		if ((livingFlags & LocalPlayerSync.USING) == 0) {
			return;
		}
		LocalPlayer self = (LocalPlayer) (Object) this;
		InteractionHand hand = (livingFlags & LocalPlayerSync.OFFHAND) != 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		if (self.isUsingItem() || self.getItemInHand(hand).isEmpty()) {
			resneak$sync.useApplied(resneak$useBits());
		}
	}

	@Unique
	private int resneak$useBits() {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (!self.isUsingItem()) {
			return 0;
		}
		return self.getUsedItemHand() == InteractionHand.OFF_HAND
				? LocalPlayerSync.USING | LocalPlayerSync.OFFHAND
				: LocalPlayerSync.USING;
	}

	@Unique
	private long resneak$window() {
		PlayerInfo info = ((AbstractClientPlayerAccessor) this).resneak$playerInfo();
		return LocalPlayerSync.windowMillis(info == null ? 0 : info.getLatency());
	}

	@Unique
	private static long resneak$now() {
		return System.nanoTime() / 1_000_000L;
	}

	/** The poses Player.updatePlayerPose works out itself every tick. Dying and the rest are the server's. */
	@Unique
	private static boolean resneak$isClientPose(Pose pose) {
		// SLEEPING is left alone: only the server can put the player to sleep. No switch here: the
		// synthetic class it compiles to cannot live in a mixin package.
		return pose == Pose.STANDING || pose == Pose.CROUCHING || pose == Pose.SWIMMING
				|| pose == Pose.FALL_FLYING || pose == Pose.SPIN_ATTACK;
	}
}
