package com.toast.aurapoints.classes.client.kits;

import net.minecraft.client.player.LocalPlayer;

/** CLIENT ONLY. Does a class draw what is in your own hand by itself right now (the RenderHandEvent handlers of the kits)? */
public final class OwnHand {
	private OwnHand() {
	}

	public static boolean draws(LocalPlayer p) {
		return ClientDuelistLook.draws(p) || ClientCookPan.draws(p) || ClientHunterLook.draws(p) || BulwarkShield.draws(p) || GoblinDraw.draws(p);
	}
}
