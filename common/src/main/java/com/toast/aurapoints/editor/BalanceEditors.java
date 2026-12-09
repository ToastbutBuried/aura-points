package com.toast.aurapoints.editor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.toast.aurapoints.AuraCommand;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.data.PlayerProgress;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import com.toast.aurapoints.shim.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who may use the Balance Tome, from config/aurapoints-editors.json: the owner always, plus
 * everyone on "whitelist" (names or UUIDs). Only the owner changes the list (/aura balance whitelist).
 * The file also remembers each editor's saving mode.
 */
public final class BalanceEditors {

	private BalanceEditors() {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final String INFO = "Aura Points - who may use the Balance Tome besides the owner. whitelist: player names or UUIDs. "
			+ "Change it with /aura balance whitelist add/remove (owner only). modes: each editor's saving mode.";

	private static List<String> whitelist;
	private static final Map<String, BalanceEditor.Mode> MODES = new LinkedHashMap<>();
	/** The file exists but could not be read: nothing is written over it until it reads cleanly (/aura reload). */
	private static String unreadable;

	private static Path file() {
		return FMLPaths.CONFIGDIR.get().resolve("aurapoints-editors.json");
	}

	private static synchronized void ensureLoaded() {
		if (whitelist != null) return;
		whitelist = new ArrayList<>();
		unreadable = null;
		Path path = file();
		if (!Files.exists(path)) return;
		try {
			JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
			if (json.has("whitelist")) for (JsonElement e : json.getAsJsonArray("whitelist")) whitelist.add(e.getAsString());
			if (json.has("modes")) {
				for (var e : json.getAsJsonObject("modes").entrySet()) {
					try {
						MODES.put(e.getKey(), BalanceEditor.Mode.valueOf(e.getValue().getAsString()));
					} catch (IllegalArgumentException ignored) {
					}
				}
			}
		} catch (Exception e) {
			// nothing half read: only the owner gets in, and save() leaves the file alone until it is fixed
			whitelist.clear();
			MODES.clear();
			unreadable = String.valueOf(e.getMessage());
			AuraPoints.LOGGER.error("Can't read {} - only the owner can use the Balance Tome, and the file is not overwritten, until it's fixed and /aura reload is run.", path, e);
		}
	}

	/** Null if config/aurapoints-editors.json reads fine (or doesn't exist), else why it doesn't. */
	public static synchronized String unreadable() {
		ensureLoaded();
		return unreadable;
	}

	private static synchronized void save() {
		if (unreadable != null) {
			AuraPoints.LOGGER.warn("Not saving {}: it couldn't be read ({}), fix it and run /aura reload.", file(), unreadable);
			return;
		}
		JsonObject json = new JsonObject();
		json.addProperty("_info", INFO);
		JsonArray list = new JsonArray();
		for (String s : whitelist) list.add(s);
		json.add("whitelist", list);
		JsonObject modes = new JsonObject();
		for (var e : MODES.entrySet()) modes.addProperty(e.getKey(), e.getValue().name());
		json.add("modes", modes);
		Path target = file();
		try {
			Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(json) + "\n", StandardCharsets.UTF_8);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			AuraPoints.LOGGER.error("Can't write {}", target, e);
		}
	}

	/** Re-read on /aura reload, so hand edits to the file count. Returns /aura reload report lines (an ERROR if unreadable). */
	public static synchronized List<String> reload() {
		whitelist = null;
		MODES.clear();
		ensureLoaded();
		return unreadable == null ? List.of()
				: List.of("ERROR: can't read aurapoints-editors.json (" + unreadable + ") - only the owner can use the Balance Tome until it's fixed.");
	}

	public static boolean allowed(Player player) {
		if (player == null) return false;
		if (AuraCommand.isOwner(player)) return true;
		return listed(player.getGameProfile().getName(), player.getUUID());
	}

	private static synchronized boolean listed(String name, UUID id) {
		ensureLoaded();
		for (String s : whitelist) if (s.equalsIgnoreCase(name) || s.equalsIgnoreCase(id.toString())) return true;
		return false;
	}

	public static synchronized List<String> whitelist() {
		ensureLoaded();
		return List.copyOf(whitelist);
	}

	/** False if already listed. Check {@link #unreadable()} first: nothing is saved while the file is unreadable. */
	public static synchronized boolean add(String who) {
		ensureLoaded();
		if (unreadable != null) return false;
		for (String s : whitelist) if (s.equalsIgnoreCase(who)) return false;
		whitelist.add(who);
		save();
		return true;
	}

	/**
	 * Takes the player off the list in every form {@link #listed} accepts: the name, the UUID the server knows for it
	 * (online, else its name cache) and the offline-mode UUID, or for a UUID the name behind it. Returns the entries
	 * removed (empty if none). Check {@link #unreadable()} first: nothing is saved while the file is unreadable.
	 */
	public static synchronized List<String> remove(MinecraftServer server, String who) {
		ensureLoaded();
		if (unreadable != null) return List.of();
		Set<String> forms = new LinkedHashSet<>();
		forms.add(who.toLowerCase(Locale.ROOT));
		UUID asId = null;
		try {
			asId = UUID.fromString(who);
		} catch (IllegalArgumentException notAUuid) {
			// a name
		}
		if (asId != null) {
			forms.add(asId.toString());
			String name = server == null ? null : PlayerProgress.nameOf(server, asId);
			if (name != null) {
				forms.add(name.toLowerCase(Locale.ROOT));
				forms.add(UUIDUtil.createOfflinePlayerUUID(name).toString());
			}
		} else {
			forms.add(UUIDUtil.createOfflinePlayerUUID(who).toString());
			if (server != null) PlayerProgress.idOf(server, who).ifPresent(id -> {
				forms.add(id.toString());
				String name = PlayerProgress.nameOf(server, id);
				if (name != null) {
					forms.add(name.toLowerCase(Locale.ROOT));
					forms.add(UUIDUtil.createOfflinePlayerUUID(name).toString()); // the offline id is case sensitive
				}
			});
		}
		List<String> removed = new ArrayList<>();
		whitelist.removeIf(s -> {
			boolean match = forms.contains(s.toLowerCase(Locale.ROOT));
			if (match) removed.add(s);
			return match;
		});
		if (!removed.isEmpty()) save();
		return removed;
	}

	/** Saving mode, "reload after closing" until the editor picks another. */
	public static synchronized BalanceEditor.Mode mode(UUID id) {
		ensureLoaded();
		return MODES.getOrDefault(id.toString().toLowerCase(Locale.ROOT), BalanceEditor.Mode.ON_CLOSE);
	}

	public static synchronized void setMode(UUID id, BalanceEditor.Mode mode) {
		ensureLoaded();
		MODES.put(id.toString().toLowerCase(Locale.ROOT), mode);
		save();
	}
}
