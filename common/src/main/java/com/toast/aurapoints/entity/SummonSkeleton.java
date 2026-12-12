package com.toast.aurapoints.entity;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** A Summoner's skeleton archer (5.84.0): never saved, no drops, no sun burn, no stray conversion. */
public class SummonSkeleton extends Skeleton {

	public SummonSkeleton(EntityType<? extends Skeleton> type, Level level) {
		super(type, level);
		setCanPickUpLoot(false);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Skeleton.createAttributes()
				.add(Attributes.MAX_HEALTH, AuraConfig.MAGE_SUMMON_SKELETON_HEALTH)
				.add(Attributes.MOVEMENT_SPEED, AuraConfig.MAGE_SUMMON_SKELETON_SPEED)
				.add(Attributes.FOLLOW_RANGE, 40.0)
				.add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected void registerGoals() {
		MinionGoals.install(this, goalSelector, targetSelector, true);
	}

	@Override
	protected AbstractArrow getArrow(ItemStack arrow, float velocity, @Nullable ItemStack weapon) {
		AbstractArrow shot = super.getArrow(arrow, velocity, weapon);
		shot.setBaseDamage(AuraConfig.MAGE_SUMMON_SKELETON_ARROW_DAMAGE);
		shot.pickup = AbstractArrow.Pickup.DISALLOWED;
		return shot;
	}

	@Override
	protected boolean isSunBurnTick() {
		return false;
	}

	@Override
	protected void doFreezeConversion() {
	}

	@Override
	protected boolean shouldDropLoot() {
		return false;
	}

	@Override
	public boolean shouldDropExperience() {
		return false;
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public void checkDespawn() {
	}
}
