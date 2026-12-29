package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.SpiritFx;
import com.toast.aurapoints.client.SpiritGhosts;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CLIENT ONLY. The outline of whoever a Spirit's soul has seen is pale teal, whatever their team. */
@Mixin(Entity.class)
public abstract class EntityOutlineMixin {

	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void aurapoints$soulSight(CallbackInfoReturnable<Integer> cir) {
		Entity self = (Entity) (Object) this;
		if (self.level().isClientSide && SpiritFx.outlined(self)) cir.setReturnValue(SpiritGhosts.PALE);
	}
}
