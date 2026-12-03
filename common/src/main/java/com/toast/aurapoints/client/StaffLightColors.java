package com.toast.aurapoints.client;

/**
 * CLIENT ONLY. Snaps a free colour to the shader pack's fixed light list (Photon / Complementary 1.4-style emitter
 * ids in item.properties, 10032+). The hex values are Photon's (ph_lights.json). White and gold come in strong, medium
 * and weak: the brightness setting picks one.
 */
public final class StaffLightColors {

	private StaffLightColors() {
	}

	/** One family of the list: ids (strong..weak, or a single one) and the colour the pack gives them. */
	public record Preset(String name, int rgb, int... ids) {
		int idFor(int brightness) {
			if (ids.length == 1) return ids[0];
			return brightness >= 10 ? ids[0] : brightness >= 5 ? ids[1] : ids[2];
		}
	}

	public static final Preset[] PRESETS = {
			new Preset("white", 0xFFFFFF, 10032, 10033, 10034),
			new Preset("gold", 0xFF914C, 10035, 10036, 10037),
			new Preset("orange", 0xFF7219, 10040),
			new Preset("ochre", 0xFFA54C, 10051),
			new Preset("lime", 0xDBFF70, 10052),
			new Preset("sea pickle", 0xBFFF7F, 10048),
			new Preset("mint", 0xBFFFD3, 10046),
			new Preset("soul blue", 0x72BAFF, 10043),
			new Preset("violet", 0xBF70FF, 10053),
			new Preset("magenta", 0x9919FF, 10047),
			new Preset("red", 0xFF2D19, 10038),
	};

	public static Preset nearest(int rgb) {
		Preset best = PRESETS[0];
		long bestD = Long.MAX_VALUE;
		for (Preset p : PRESETS) {
			int dr = ((rgb >> 16) & 255) - ((p.rgb >> 16) & 255), dg = ((rgb >> 8) & 255) - ((p.rgb >> 8) & 255), db = (rgb & 255) - (p.rgb & 255);
			long d = (long) dr * dr * 3 + (long) dg * dg * 4 + (long) db * db * 2;
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	public static int idFor(int rgb, int brightness) {
		return nearest(rgb).idFor(brightness);
	}
}
