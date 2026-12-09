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
