package dev.resneak;

import dev.resneak.config.ReSneakConfig;
import net.fabricmc.api.ClientModInitializer;

public final class ReSneak implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ReSneakConfig.load();
	}
}
