package com.toast.aurapoints.config;

/**
 * Client options the Aura Book's Settings page shows and switches (5.79.4), for the aura they belong to. The server
 * never reads the client's config: it asks with FxPacket.CLIENT_OPTS and the client answers with a bit mask
 * (RiftInputPacket.OPTS, bit = {@link #ordinal()}). APPEND-ONLY: the order is the wire format.
 * The client side (which config value each one is) lives in client/BookOptions.
 */
public enum BookClientOpt {
	TIME_SKIP_SCREEN("timeSkipScreen", "Time Skip screen", "The teal tint and strain glitch on your screen in a Time Skip"),
	CHRONO_AFTERIMAGES("chronoAfterimages", "Afterimages", "Coloured afterimages behind anyone in a Time Skip"),
	CHRONO_AFTERIMAGES_FIRST_PERSON("chronoAfterimagesFirstPerson", "Own afterimages in first person",
			"Your own trail in first person too (never over your crosshair or camera)"),
	TIME_SKIP_MUFFLE("timeSkipMuffle", "Time Skip muffle", "The world sounds slow and muffled in your Time Skip"),
	SLATESKIN_SCREEN("slateskinScreen", "Slateskin screen", "A stone-grey rim on your screen while Slateskin holds"),
	SHADER_STAFF_LIGHT("shaderStaffLight", "Shader staff light",
			"With a shader pack, the pack lights your staff from the hand instead of the moving light block. Off if it flashes"),
	SHADER_SAFE_WIND_CHARGES("shaderSafeWindCharges", "Shader-safe wind charges",
			"On if wind charges (Air Bending, Super Wind Charge) look black with your shaders"),
	BLACK_GHOST_SCREEN("blackGhostScreen", "Ghost screen", "A dark rim on your screen while you walk through walls"),
	CORRUPTION_SCREEN("corruptionScreen", "Corruption screen", "Violet veins on your screen as Corruption fills, a flash when a curse strikes"),
	ELEMENT_RUNES("elementRunes", "Tome runes", "Your screen edges flicker in the element's colour on a roll, and runes flash when the tome slams shut"),
	ELEMENT_TOME_HELD("elementTomeHeld", "Hold the tome", "Tomes float open over the palm of the hand holding them instead of circling their holder"),
	ELEMENT_TOME_ORBIT_FIRST_PERSON("elementTomeOrbitFirstPerson", "Circling tome in first person",
			"Your tome circles you in first person too (it crosses your view now and then)");

	/** The option's key in aurapoints-client.toml (also what the toggle request carries). */
	public final String id;
	public final String label;
	public final String what;

	BookClientOpt(String id, String label, String what) {
		this.id = id;
		this.label = label;
		this.what = what;
	}

	public int bit() {
		return 1 << ordinal();
	}

	public static BookClientOpt byId(String id) {
		for (BookClientOpt o : values()) if (o.id.equals(id)) return o;
		return null;
	}
}
