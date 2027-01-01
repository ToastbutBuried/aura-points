package com.toast.aurapoints.neoforge.mixin;

import com.toast.aurapoints.neoforge.PunchyCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CLIENT ONLY, only with the mod Punchy before its 3.1: off while our own hands are drawn ({@link PunchyCompat}). */
@Pseudo
@Mixin(targets = "punchy.config.PunchyConfig", remap = false)
public class PunchyConfigMixin {
	@Inject(method = "isModEnabled", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private static void aurapoints$stepAside(CallbackInfoReturnable<Boolean> cir) {
		if (PunchyCompat.off()) cir.setReturnValue(false);
	}
}
