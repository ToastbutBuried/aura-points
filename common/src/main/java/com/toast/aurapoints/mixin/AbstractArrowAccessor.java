package com.toast.aurapoints.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether an arrow is stuck: TimeScale leaves a stuck arrow's velocity alone. */
@Mixin(AbstractArrow.class)
public interface AbstractArrowAccessor {

	@Accessor("inGround")
	boolean aurapoints$inGround();
}
