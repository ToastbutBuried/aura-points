package com.toast.aurapoints.rift;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.phys.Vec3;

/**
 * The realm's guardian (5.46.0): what tears out of the altar when the relic is forged. Spawned with the run's health
 * scaling (RIFT_BOSS_HEALTH, +RIFT_BOSS_HEALTH_PER_PLAYER per extra player).
 */
final class Guardian {

	private Guardian() {
	}

	private static final ResourceLocation BOSS_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "rift_boss");

	static Mob spawn(ServerLevel rift, Rifts.Run run, Vec3 at, int players) {
		RelicWarden w = RelicWarden.create(rift, run, at);
		if (w == null) return null;
		health(w, players, run.difficulty);
		w.devEntrance(true);
		rift.addFreshEntity(w);
		return w;
	}

	static void health(Mob boss, int players, Difficulty d) {
		var hp = boss.getAttribute(Attributes.MAX_HEALTH);
		if (hp == null) return;
		double target = AuraConfig.RIFT_BOSS_HEALTH * d.bossHealth * (1 + AuraConfig.RIFT_BOSS_HEALTH_PER_PLAYER * (players - 1)), cur = hp.getValue();
		// vanilla clamps max health to 1024: health past that becomes damage reduction, so harder tiers and bigger parties still count
		double cap = Attributes.MAX_HEALTH.value() instanceof RangedAttribute r ? r.getMaxValue() : 1024;
		if (target > cap) {
			if (boss instanceof RelicWarden w) w.toughness = (float) (target / cap);
			target = cap;
		}
		if (cur > 0) hp.addPermanentModifier(new AttributeModifier(BOSS_ID, target / cur - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		boss.setHealth(boss.getMaxHealth());
	}
}
