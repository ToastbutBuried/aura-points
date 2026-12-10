package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.ElementTome;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * CLIENT ONLY. Marks the first-person hand pass (5.83.2). Mods that redraw your first-person arms (Punchy) hold items
 * with the THIRD_PERSON display context there, so the tome treats it as its own gesture pass; but this pass draws in
 * view space (camera axes, its own fixed 70 deg FOV), not the world pass's camera-relative world axes. The flag tells
 * {@link ElementTome#faceEye} which axes to use. Vanilla's method, so one mixin covers NeoForge and Fabric.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererHandPassMixin {

	@Inject(method = "renderItemInHand", at = @At("HEAD"))
	private void aurapoints$handPassStart(CallbackInfo ci) {
		ElementTome.handPass = true;
	}

	@Inject(method = "renderItemInHand", at = @At("RETURN"))
	private void aurapoints$handPassEnd(CallbackInfo ci) {
		ElementTome.handPass = false;
	}
}
