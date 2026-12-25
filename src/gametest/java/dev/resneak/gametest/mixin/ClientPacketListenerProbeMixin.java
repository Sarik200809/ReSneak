package dev.resneak.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.resneak.gametest.Probe;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Samples the player right after an entity data or attributes packet, because the next tick can undo what the packet did before
 * the tick ends. The high priority makes this wrap whatever the mod itself does to the methods.
 */
@Mixin(value = ClientPacketListener.class, priority = 2000)
public abstract class ClientPacketListenerProbeMixin {
	@WrapMethod(method = "handleSetEntityData")
	private void resneakTest$sampleAfter(ClientboundSetEntityDataPacket packet, Operation<Void> original) {
		// Throws when called off the client thread, so only the real handling gets sampled
		original.call(packet);
		Probe.afterPacket(packet.id());
	}

	@WrapMethod(method = "handleUpdateAttributes")
	private void resneakTest$sampleAfterAttributes(ClientboundUpdateAttributesPacket packet, Operation<Void> original) {
		original.call(packet);
		Probe.afterPacket(packet.getEntityId());
	}
}
