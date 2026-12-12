package com.toast.aurapoints.entity;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.level.Level;

/** A Summoner's spider (5.84.0): fast, climbs, leaps at its target; never saved, no drops. */
public class SummonSpider extends Spider {

	public SummonSpider(EntityType<? extends Spider> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Spider.createAttributes()
				.add(Attributes.MAX_HEALTH, AuraConfig.MAGE_SUMMON_SPIDER_HEALTH)
				.add(Attributes.ATTACK_DAMAGE, AuraConfig.MAGE_SUMMON_SPIDER_DAMAGE)
				.add(Attributes.MOVEMENT_SPEED, AuraConfig.MAGE_SUMMON_SPIDER_SPEED)
				.add(Attributes.FOLLOW_RANGE, 40.0);
	}

	@Override
	protected void registerGoals() {
		MinionGoals.install(this, goalSelector, targetSelector, true);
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
