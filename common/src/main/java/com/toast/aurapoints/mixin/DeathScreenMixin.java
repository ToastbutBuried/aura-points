package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.DeathRecapCard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. The death recap card (5.74, client/DeathRecapCard) on top of the death screen. Vanilla's method: both loaders. */
@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin extends Screen {

	protected DeathScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void aurapoints$recap(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		DeathRecapCard.render(g, this.width, this.height);
	}
}
