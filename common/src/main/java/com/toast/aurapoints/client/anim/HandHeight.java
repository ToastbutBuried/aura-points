package com.toast.aurapoints.client.anim;

import net.minecraft.client.Minecraft;

/** CLIENT ONLY. How high the game's hands were before PAL touched them (mixins HandHeightBeforeMixin, HandHeightAfterMixin). */
public final class HandHeight {
	private HandHeight() {
	}

	public static float main, off;

	/** One of our layers has the first person: the hands stay where they were. */
	public static boolean ours() {
		var p = Minecraft.getInstance().player;
		var m = p == null ? null : PlayerAnimations.manager(p);
		return m != null && PlayerAnimations.firstPersonOwner(m) == 1;
	}
}
