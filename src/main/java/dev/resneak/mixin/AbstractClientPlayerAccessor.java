package dev.resneak.mixin;

import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractClientPlayer.class)
public interface AbstractClientPlayerAccessor {
	/** Vanilla caches this on the player, so it costs no map lookup after the first call. */
	@Invoker("getPlayerInfo")
	PlayerInfo resneak$playerInfo();
}
