package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.anim.PlayerAnimations;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. The pose layers tick before anything else of the player does (PAL would do it at the end, a tick's turn later). */
@Mixin(Player.class)
public abstract class PlayerPoseTickMixin {

	@Inject(method = "tick", at = @At("HEAD"))
	private void aurapoints$poses(CallbackInfo ci) {
		if ((Object) this instanceof AbstractClientPlayer p) PlayerAnimations.tick(p);
	}
}
