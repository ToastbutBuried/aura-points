package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.BookClientOpt;
import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.shim.neoforge.common.ModConfigSpec;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;

/**
 * CLIENT ONLY. The Aura Book's Settings page (5.79.4) asks for and switches this client's aura options
 * (FxPacket.CLIENT_OPTS): value 0 = say what they are, 1 = switch the option named in the text first, 2 = open the
 * staff light screen (text = the staff look). The answer is a bit mask per {@link BookClientOpt} (RiftInputPacket.OPTS).
 */
public final class BookOptions {

	private BookOptions() {
	}

	static ModConfigSpec.BooleanValue value(BookClientOpt o) {
		return switch (o) {
			case TIME_SKIP_SCREEN -> AuraClientConfig.TIME_SKIP_SCREEN;
			case CHRONO_AFTERIMAGES -> AuraClientConfig.CHRONO_AFTERIMAGES;
			case CHRONO_AFTERIMAGES_FIRST_PERSON -> AuraClientConfig.CHRONO_AFTERIMAGES_FIRST_PERSON;
			case TIME_SKIP_MUFFLE -> AuraClientConfig.TIME_SKIP_MUFFLE;
			case SLATESKIN_SCREEN -> AuraClientConfig.SLATESKIN_SCREEN;
			case SHADER_STAFF_LIGHT -> AuraClientConfig.SHADER_HAND_LIGHT;
			case SHADER_SAFE_WIND_CHARGES -> AuraClientConfig.SHADER_SAFE_WIND_CHARGES;
			case BLACK_GHOST_SCREEN -> AuraClientConfig.BLACK_GHOST_SCREEN;
			case CORRUPTION_SCREEN -> AuraClientConfig.CORRUPTION_SCREEN;
			case ELEMENT_RUNES -> AuraClientConfig.ELEMENT_RUNES;
			case ELEMENT_TOME_HELD -> AuraClientConfig.ELEMENT_TOME_HELD;
			case ELEMENT_TOME_ORBIT_FIRST_PERSON -> AuraClientConfig.ELEMENT_TOME_ORBIT_FIRST_PERSON;
		};
	}

	static int mask() {
		int m = 0;
		for (BookClientOpt o : BookClientOpt.values()) if (value(o).get()) m |= o.bit();
		return m;
	}

	public static void onPacket(int value, String text) {
		if (value == 2) {
			int look = 0;
			try {
				look = Integer.parseInt(text.trim());
			} catch (NumberFormatException ignored) {
			}
			StaffLightScreen.requestOpen(look);
			return;
		}
		if (value == 1) {
			BookClientOpt o = BookClientOpt.byId(text);
			if (o != null) {
				ModConfigSpec.BooleanValue v = value(o);
				v.set(!v.get());
				AuraClientConfig.SPEC.save();
			}
		}
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.OPTS, 0, mask()));
	}
}
