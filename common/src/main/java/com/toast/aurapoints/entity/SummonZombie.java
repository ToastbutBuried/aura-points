package com.toast.aurapoints.entity;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;

/**
 * A Summoner's zombie (5.84.0; the Brute and the Giant are bigger ones): never saved, no drops, no sun burn, no
 * drowned conversion, no door breaking, no reinforcements. ability/Summoner owns it and picks its targets.
 */
public class SummonZombie extends Zombie {

	public SummonZombie(EntityType<? extends Zombie> type, Level level) {
		super(type, level);
		setCanPickUpLoot(false);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Zombie.createAttributes()
				.add(Attributes.MAX_HEALTH, AuraConfig.MAGE_SUMMON_ZOMBIE_HEALTH)
				.add(Attributes.ATTACK_DAMAGE, AuraConfig.MAGE_SUMMON_ZOMBIE_DAMAGE)
				.add(Attributes.MOVEMENT_SPEED, AuraConfig.MAGE_SUMMON_ZOMBIE_SPEED)
				.add(Attributes.FOLLOW_RANGE, 40.0)
				.add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected void registerGoals() {
		MinionGoals.install(this, goalSelector, targetSelector, true);
	}

	@Override
	protected void addBehaviourGoals() {
	}

	@Override
	protected boolean isSunSensitive() {
		return false;
	}

	@Override
	protected boolean convertsInWater() {
		return false;
	}

	@Override
	public boolean canBreakDoors() {
		return false;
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
