package com.toast.aurapoints.mixin;

import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.phys.Vec3;

/**
 * Fire sight outlines are fire-colored instead of the usual white/team color (client side only). Slowed time (5.82.2):
 * a slowed mob moves only its time scale's share of its velocity in its travel step (TimeScale.beforeTravel).
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void aurapoints$fireSightColor(CallbackInfoReturnable<Integer> cir) {
		Entity self = (Entity) (Object) this;
		if (self.level().isClientSide() && ClientAuraState.isHighlighted(self.getId())) cir.setReturnValue(ClientAuraState.aura == AuraType.RESONANCE ? AuraType.RESONANCE.rgb : AuraType.FIRE.rgb);
	}

	@ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Vec3 aurapoints$slowMove(Vec3 movement) {
		return com.toast.aurapoints.ability.TimeScale.scaleMove((Entity) (Object) this, movement);
	}

	/**
	 * Big aurapoints:platform boxes: vanilla only finds entities whose position is within 2 blocks of the searched box,
	 * so the edges of a wide platform would let you fall through. require = 0: a mod that rewrites collide only loses
	 * the edges of platforms over 3.5 blocks.
	 */
	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "collide", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private java.util.List<net.minecraft.world.phys.shapes.VoxelShape> aurapoints$bigPlatforms(net.minecraft.world.level.Level level, Entity entity,
			net.minecraft.world.phys.AABB box, com.llamalad7.mixinextras.injector.wrapoperation.Operation<java.util.List<net.minecraft.world.phys.shapes.VoxelShape>> original) {
		return com.toast.aurapoints.entity.CollisionPlatform.withBigPlatforms((Entity) (Object) this, box, original.call(level, entity, box));
	}

	@Inject(method = "move", at = @At("RETURN"))
	private void aurapoints$afterSlowMove(CallbackInfo ci) {
		com.toast.aurapoints.ability.TimeScale.afterMove((Entity) (Object) this);
	}
}
