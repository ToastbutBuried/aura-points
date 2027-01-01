package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.anim.PlayerAnimations;
import com.zigythebird.playeranim.animation.PlayerAnimManager;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CLIENT ONLY. PAL swaps the game's hands for the model's arms (and back) only once a tick; for our layers it is the very frame, or both or none show. */
@Mixin(value = PlayerAnimManager.class, remap = false)
public abstract class PlayerAnimManagerMixin {

	/** The last tick's first person was one of ours. */
	@Unique
	private boolean aurapoints$ours;

	@Inject(method = "tick", at = @At("TAIL"))
	private void aurapoints$whose(AnimationData state, CallbackInfo ci) {
		aurapoints$ours = PlayerAnimations.firstPersonOwner((PlayerAnimManager) (Object) this) == 1;
	}

	@Inject(method = "getFirstPersonTransitionProgress", at = @At("HEAD"), cancellable = true)
	private void aurapoints$atOnce(CallbackInfoReturnable<Float> cir) {
		PlayerAnimManager self = (PlayerAnimManager) (Object) this;
		int owner = PlayerAnimations.firstPersonOwner(self);
		if (owner == 1) cir.setReturnValue(self.getFirstPersonMode() == FirstPersonMode.THIRD_PERSON_MODEL ? 1f : 0f);
		else if (owner == 0 && aurapoints$ours) cir.setReturnValue(0f);
	}
}
