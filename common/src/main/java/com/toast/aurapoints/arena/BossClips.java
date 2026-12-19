package com.toast.aurapoints.arena;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The wave bosses' clips (5.88.0): length, strike ticks and whether they loop, out of aurapoints-boss-clips.json. The
 * model generators write that file together with the animations, so the server's timing and the pictures can't differ.
 */
final class BossClips {

	private BossClips() {
	}

	record Clip(String name, int ticks, int[] strikes, boolean loop) {
	}

	private static final JsonObject ALL = read();

	private static JsonObject read() {
		try (InputStream in = BossClips.class.getResourceAsStream("/aurapoints-boss-clips.json")) {
			if (in == null) throw new IllegalStateException("aurapoints-boss-clips.json is missing");
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** In the file's order: a clip's place is its number on the wire. */
	static List<Clip> of(String model) {
		List<Clip> out = new ArrayList<>();
		for (var e : ALL.getAsJsonObject(model).entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			var s = o.getAsJsonArray("strikes");
			int[] strikes = new int[s.size()];
			for (int i = 0; i < strikes.length; i++) strikes[i] = s.get(i).getAsInt();
			out.add(new Clip(e.getKey(), o.get("ticks").getAsInt(), strikes, o.get("loop").getAsBoolean()));
		}
		return out;
	}
}
