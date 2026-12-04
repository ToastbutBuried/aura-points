package com.toast.aurapoints.client;

import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;

/**
 * CLIENT ONLY. Moves that hold something the SERVER places in front of the player (Arcane Barrier's spell book,
 * Mage.poseBook) turn the body to face where the player looks while they play. The server places it from the head
 * yaw, the only facing both sides share: a server never turns a player's body toward where they walk (it resets the
 * old position right before the body math), so its body yaw can sit up to ~100 degrees off this client's after any
 * walking. The arms follow the body, so squaring the body to the head puts the hands under the book. Runs for every
 * player this client sees (the caster and onlookers alike); the body turns over one frame-blended tick.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class CastFacing {

	private CastFacing() {
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.isPaused()) return;
		for (AbstractClientPlayer p : mc.level.players()) {
			BendingAnimation anim = BendingAnimation.of(p);
			int[] g = anim == null ? null : anim.gesture();
			if (g != null && faceHead(g[0], g[1])) p.yBodyRot = p.yHeadRot;
		}
	}

	private static boolean faceHead(int kind, int variant) {
		return kind == BendingAnimPacket.GESTURE_MAGE && variant == 2; // Arcane Barrier
	}
}
