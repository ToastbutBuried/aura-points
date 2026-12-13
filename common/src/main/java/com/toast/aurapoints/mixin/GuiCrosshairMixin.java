package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.toast.aurapoints.client.AimAssist;
import com.toast.aurapoints.client.CrosshairState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * CLIENT ONLY. Notes that the vanilla crosshair ran this frame (5.67.1): the mod's crosshair marks only draw with it, so
 * whatever hides the crosshair (Zoomify while zooming, other mods) hides them too. A cancelled call never reaches TAIL.
 * <p>
 * 5.85.0: the crosshair turns red over an enemy a ready ability locks onto ({@link AimAssist#red}). Vanilla draws it
 * with an inverting blend, which can't take a colour: the vanilla one stays as it is and a see-through red copy goes on
 * top with the normal blend (colour and strength set in /crosshair, CrosshairColorScreen); the inverting blend goes back right after for the attack indicator.
 */
@Mixin(Gui.class)
public abstract class GuiCrosshairMixin {
	@Inject(method = "renderCrosshair", at = @At("TAIL"))
	private void aurapoints$crosshairDrawn(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
		CrosshairState.mark();
	}

	@WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"))
	private void aurapoints$redCrosshair(GuiGraphics g, ResourceLocation sprite, int x, int y, int w, int h, Operation<Void> original) {
		// the crosshair first in vanilla's inverting look (Toast 2026-12-13), in the style picked in /crosshair (5.85.1)
		sprite = com.toast.aurapoints.client.CrosshairColorScreen.styleSprite(sprite);
		original.call(g, sprite, x, y, w, h);
		if (!AimAssist.red()) return;
		// then a see-through red copy on top: it reads red but still lets the vanilla look through
		// colour and strength from /crosshair (default red, 60 %)
		int rgb = com.toast.aurapoints.config.AuraClientConfig.aimHintRgb();
		RenderSystem.defaultBlendFunc();
		g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f,
				com.toast.aurapoints.config.AuraClientConfig.AIM_HINT_STRENGTH.get() / 100f);
		original.call(g, sprite, x, y, w, h);
		g.setColor(1f, 1f, 1f, 1f);
		RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
	}
}
