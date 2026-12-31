package com.toast.aurapoints.mixin;

import com.toast.aurapoints.AccessorySlots;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The accessory slot ids (see SlotRangesMixin) point at the player's accessory items. */
@Mixin(Player.class)
public abstract class PlayerMixin {

	@Inject(method = "getSlot", at = @At("HEAD"), cancellable = true)
	private void aurapoints$accessorySlot(int id, CallbackInfoReturnable<SlotAccess> cir) {
		SlotAccess access = AccessorySlots.slotAccess((Player) (Object) this, id);
		if (access != null) cir.setReturnValue(access);
	}

	/** Sneaking on skates is the tuck (client/SkateDrive): it must not stop you at every edge. */
	@Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
	private void aurapoints$tuckOverEdges(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		if (com.toast.aurapoints.ability.SkateState.skating((Player) (Object) this)) cir.setReturnValue(false);
	}

	/** Spirit: a soul or a ghost (or Gravity's Re-entry) picks nothing up (items, xp, arrows). */
	@Inject(method = "touch", at = @At("HEAD"), cancellable = true)
	private void aurapoints$touchesNothing(net.minecraft.world.entity.Entity thing, CallbackInfo ci) {
		if (com.toast.aurapoints.ability.Spirit.hollow((Player) (Object) this) || com.toast.aurapoints.ability.Gravity.gone((Player) (Object) this)) ci.cancel();
	}

	/** Ice skates (ability/SkateState) make no footsteps: the scrape of their blades is client/Skating's. */
	@Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
	private void aurapoints$skatesDontStep(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, CallbackInfo ci) {
		if (com.toast.aurapoints.ability.SkateState.skating((Player) (Object) this)) ci.cancel();
	}

	/** Nor vanilla's thud on landing (client/Skating has its own). Only the client, where a fall is nothing but its sound; the server decides the damage. */
	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void aurapoints$skatesDontThud(float distance, float multiplier, net.minecraft.world.damagesource.DamageSource source, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		Player self = (Player) (Object) this;
		if (self.level().isClientSide && com.toast.aurapoints.ability.SkateState.skating(self)) cir.setReturnValue(false);
	}

	/**
	 * 5.81.0, the Black Mage's Ghost (ability/GhostState): Player.tick sets {@code noPhysics = isSpectator()} every tick;
	 * right after it a ghost gets no collision back (both sides, so the client doesn't push itself out of walls and the
	 * server doesn't send it back for "moving wrongly").
	 */
	@Inject(method = "tick", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Player;noPhysics:Z", opcode = 181 /* PUTFIELD */, shift = At.Shift.AFTER))
	private void aurapoints$ghost(CallbackInfo ci) {
		Player self = (Player) (Object) this;
		if (com.toast.aurapoints.ability.GhostState.ghosted(self)) self.noPhysics = true;
	}
}
