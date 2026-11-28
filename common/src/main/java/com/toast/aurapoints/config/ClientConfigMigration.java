package com.toast.aurapoints.config;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.shim.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * 5.68.0 moved the client options into six sections (hud, bars, combat, effects, sound, accessibility). The key
 * names stayed the same, so an old aurapoints-client.toml is read BEFORE the loader loads it (the loader would drop
 * keys that changed section), a backup is kept next to it, and on the first client tick every value is put back
 * under its new section by its key name.
 */
public final class ClientConfigMigration {
	private ClientConfigMigration() {
	}

	/** The section that only exists in the new layout: a file that has it needs nothing. */
	private static final String NEW_MARKER = "[accessibility]";

	/** key name -> raw TOML text of the old file's value. */
	private static final Map<String, String> OLD = new HashMap<>();

	/** Before the loader registers the client config: remember an old-layout file's values. */
	public static void stash(Path file) {
		try {
			if (!Files.exists(file)) return;
			String text = Files.readString(file, StandardCharsets.UTF_8);
			if (text.contains(NEW_MARKER)) return;
			for (String line : text.split("\n")) {
				String t = line.strip();
				if (t.isEmpty() || t.startsWith("#") || t.startsWith("[")) continue;
				int eq = t.indexOf('=');
				if (eq < 0) continue;
				String value = t.substring(eq + 1).strip();
				if (!value.startsWith("\"")) {
					int hash = value.indexOf('#');
					if (hash >= 0) value = value.substring(0, hash).strip();
				}
				OLD.put(t.substring(0, eq).strip(), value);
			}
			Files.copy(file, file.resolveSibling(file.getFileName() + ".pre-5.68.bak"), StandardCopyOption.REPLACE_EXISTING);
			AuraPoints.LOGGER.info("Aura Points: {} has the old layout, {} values will move to the new sections", file.getFileName(), OLD.size());
		} catch (IOException e) {
			AuraPoints.LOGGER.warn("Could not read {} for the 5.68 move: {}", file, e.toString());
		}
	}

	/** First client tick (the config is loaded by then on both loaders): put the old values in their new places. */
	public static void apply() {
		if (OLD.isEmpty()) return;
		int moved = 0;
		for (ModConfigSpec.Op op : AuraClientConfig.SPEC.ops()) {
			if (!(op instanceof ModConfigSpec.Value v)) continue;
			ModConfigSpec.ConfigValue<?> cv = v.value();
			String raw = OLD.get(cv.getPath().get(cv.getPath().size() - 1));
			if (raw != null && set(cv, raw)) moved++;
		}
		OLD.clear();
		AuraClientConfig.SPEC.save();
		AuraPoints.LOGGER.info("Aura Points: moved {} client settings into the new sections", moved);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static boolean set(ModConfigSpec.ConfigValue cv, String text) {
		try {
			Object value;
			if (cv instanceof ModConfigSpec.BooleanValue) {
				if (!text.equals("true") && !text.equals("false")) return false;
				value = Boolean.parseBoolean(text);
			} else if (cv instanceof ModConfigSpec.IntValue) value = Integer.parseInt(text);
			else if (cv instanceof ModConfigSpec.DoubleValue) value = Double.parseDouble(text);
			else if (cv instanceof ModConfigSpec.EnumValue ev) value = Enum.valueOf(ev.type, unquote(text));
			else value = unquote(text);
			if (!cv.valid(value)) return false;
			cv.set(value);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static String unquote(String s) {
		if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
			return s.substring(1, s.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
		}
		return s;
	}
}
