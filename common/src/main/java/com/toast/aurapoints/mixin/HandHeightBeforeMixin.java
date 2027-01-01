package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.anim.HandHeight;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. Notes how high the hands are, before PAL pushes them down (see {@link HandHeightAfterMixin}). Priority: PAL's own is 1000. */
@Mixin(value = ItemInHandRenderer.class, priority = 900)
public abstract class HandHeightBeforeMixin {

	@Shadow
	private float mainHandHeight;
	@Shadow
	private float offHandHeight;

	@Inject(method = "tick", at = @At("TAIL"))
	private void aurapoints$handsBefore(CallbackInfo ci) {
		HandHeight.main = mainHandHeight;
		HandHeight.off = offHandHeight;
	}
}
