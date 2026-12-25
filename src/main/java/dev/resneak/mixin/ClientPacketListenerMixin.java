package dev.resneak.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.resneak.config.ReSneakConfig;
import dev.resneak.sync.LocalPlayerHooks;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	/** The packet and its list may be shared with LAN guests, so this only ever passes a different list on. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	@ModifyArg(
			method = "handleSetEntityData",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/network/syncher/SynchedEntityData;assignValues(Ljava/util/List;)V"))
	private List<SynchedEntityData.DataValue<?>> resneak$filterOwnData(
			List<SynchedEntityData.DataValue<?>> items, @Local(ordinal = 0) Entity entity) {
		if (entity != Minecraft.getInstance().player) {
			return items;
		}
		return (List) ((LocalPlayerHooks) entity).resneak$filterData(items);
	}

	/** The server echoes the sprint speed modifier too, in this packet, and it arrives just as late. */
	@Inject(method = "handleUpdateAttributes", at = @At("TAIL"))
	private void resneak$dropStaleSprintBoost(ClientboundUpdateAttributesPacket packet, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (ReSneakConfig.fixSprint && player != null && packet.getEntityId() == player.getId()) {
			((LocalPlayerHooks) player).resneak$afterAttributes();
		}
	}
}
