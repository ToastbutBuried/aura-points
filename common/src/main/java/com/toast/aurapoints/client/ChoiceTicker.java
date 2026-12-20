package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;

/**
 * CLIENT ONLY. The tick of {@link ChoiceScreen}. Apart from it on purpose: AuraBus loads every subscriber class to read its
 * annotation, also on a dedicated server, and a class that extends Screen can't be loaded there.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ChoiceTicker {

	private ChoiceTicker() {
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		ChoiceScreen.clientTick();
	}
}
