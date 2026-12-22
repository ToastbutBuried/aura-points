package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.IronHud;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. An Ironbound who sneaks and scrolls chooses one of their shards, a Fate one of the cards shown to them; the hotbar slot stays. */
@Mixin(Inventory.class)
public abstract class InventoryScrollMixin {

	@Inject(method = "swapPaint", at = @At("HEAD"), cancellable = true)
	private void aurapoints$chooseShard(double direction, CallbackInfo ci) {
		if (com.toast.aurapoints.client.FateFx.scroll((Inventory) (Object) this, direction) || IronHud.scroll((Inventory) (Object) this, direction)) ci.cancel();
	}
}
