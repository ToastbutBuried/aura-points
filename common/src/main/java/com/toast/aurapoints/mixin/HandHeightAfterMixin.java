package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.anim.HandHeight;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. PAL pushes the game's hands down while its arms show, so they come up again afterwards; after our moves they are simply back, so that is undone. Priority: PAL's own is 1000. */
@Mixin(value = ItemInHandRenderer.class, priority = 1100)
public abstract class HandHeightAfterMixin {

	@Shadow
	private float mainHandHeight;
	@Shadow
	private float offHandHeight;

	@Inject(method = "tick", at = @At("TAIL"))
	private void aurapoints$handsAfter(CallbackInfo ci) {
		if (!HandHeight.ours()) return;
		mainHandHeight = HandHeight.main;
		offHandHeight = HandHeight.off;
	}
}
