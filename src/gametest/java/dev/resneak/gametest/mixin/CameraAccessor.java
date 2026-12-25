package dev.resneak.gametest.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Camera.class)
public interface CameraAccessor {
	/** The smoothed eye height the player sees, which is what dips. */
	@Accessor("eyeHeight")
	float resneakTest$eyeHeight();
}
