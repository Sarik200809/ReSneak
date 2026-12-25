package dev.resneak.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Read on the client thread only. Plain static fields so the packet path does no lookups. */
public final class ReSneakConfig {
	/** MC-159163: ignore late echoes of the local player's own pose. */
	public static boolean fixPose = true;
	/** MC-248973: hold back late echoes of the local player's own sprint and swim flags. */
	public static boolean fixSprint = true;
	/** MC-248973: hold back late echoes of the local player's own item use (spyglass and others). */
	public static boolean fixItemUse = true;

	private static final Logger LOGGER = LoggerFactory.getLogger("ReSneak");

	private ReSneakConfig() {
	}

	public static void load() {
		load(FabricLoader.getInstance().getConfigDir().resolve("resneak.json"));
	}

	/** An existing file is never rewritten, so a user's typo is not lost. */
	static void load(Path file) {
		fixPose = true;
		fixSprint = true;
		fixItemUse = true;

		if (Files.notExists(file)) {
			writeDefaults(file);
			return;
		}

		try {
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));

			if (!root.isJsonObject()) {
				LOGGER.warn("{} is not a JSON object, using the default settings", file);
				return;
			}

			JsonObject json = root.getAsJsonObject();
			fixPose = readBoolean(json, "fixPose", file);
			fixSprint = readBoolean(json, "fixSprint", file);
			fixItemUse = readBoolean(json, "fixItemUse", file);
		} catch (IOException | JsonParseException e) {
			LOGGER.warn("Could not read {}, using the default settings", file, e);
		}
	}

	/** Every setting defaults to true. */
	private static boolean readBoolean(JsonObject json, String key, Path file) {
		JsonElement value = json.get(key);

		if (value == null) {
			return true;
		}

		if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
			return value.getAsBoolean();
		}

		LOGGER.warn("\"{}\" in {} must be true or false, using true", key, file);
		return true;
	}

	private static void writeDefaults(Path file) {
		JsonObject json = new JsonObject();
		json.addProperty("fixPose", true);
		json.addProperty("fixSprint", true);
		json.addProperty("fixItemUse", true);

		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n", StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.warn("Could not write {}", file, e);
		}
	}
}
