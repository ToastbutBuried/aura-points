package com.toast.aurapoints.mixin;

import net.minecraft.world.entity.projectile.ShulkerBullet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The heading a shulker bullet steers to: TimeScale caps a slowed bullet's speed by it. */
@Mixin(ShulkerBullet.class)
public interface ShulkerBulletAccessor {

	@Accessor("targetDeltaX")
	double aurapoints$tdx();

	@Accessor("targetDeltaY")
	double aurapoints$tdy();

	@Accessor("targetDeltaZ")
	double aurapoints$tdz();
}
