package com.toast.aurapoints.entity;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;

/**
 * A Summoner's big minion (5.84.0): an armoured zombie brute, scaled up. Also the Soul Ritual's Giant (its own type,
 * scaled further by ability/Summoner).
 */
public class SummonBrute extends SummonZombie {

	public SummonBrute(EntityType<? extends Zombie> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return SummonZombie.createAttributes()
				.add(Attributes.MAX_HEALTH, AuraConfig.MAGE_SUMMON_BRUTE_HEALTH)
				.add(Attributes.ATTACK_DAMAGE, AuraConfig.MAGE_SUMMON_BRUTE_DAMAGE)
				.add(Attributes.MOVEMENT_SPEED, AuraConfig.MAGE_SUMMON_BRUTE_SPEED)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
				.add(Attributes.ARMOR, 8.0)
				.add(Attributes.SCALE, AuraConfig.MAGE_SUMMON_BRUTE_SCALE);
	}

	public static AttributeSupplier.Builder createGiantAttributes() {
		return SummonZombie.createAttributes()
				.add(Attributes.MAX_HEALTH, AuraConfig.MAGE_SUMMON_GIANT_HEALTH)
				.add(Attributes.ATTACK_DAMAGE, AuraConfig.MAGE_SUMMON_GIANT_DAMAGE)
				.add(Attributes.MOVEMENT_SPEED, 0.27)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
				.add(Attributes.ARMOR, 10.0)
				.add(Attributes.STEP_HEIGHT, 2.0)
				.add(Attributes.SCALE, AuraConfig.MAGE_SUMMON_GIANT_SCALE);
	}
}
