package com.toast.aurapoints.mixin;

import com.toast.aurapoints.arena.Waves;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cloaked Shadow players are never a mob's target. Wave Survival mobs never turn on each other: a stray arrow or blast can still hurt another wave mob, but it can't make
 * it the new target (HurtByTargetGoal, zombies calling for help, ...), so they keep after the players.
 */
@Mixin(Mob.class)
public abstract class MobMixin {

	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$noWaveInfighting(LivingEntity target, CallbackInfo ci) {
		Mob self = (Mob) (Object) this;
		if (target != null && target != self && !self.level().isClientSide() && Waves.isWaveMob(self) && Waves.isWaveMob(target)
				&& !com.toast.aurapoints.ability.Spore.isSteered(self)) ci.cancel();
	}

	/** Spirit: a soul is not there, its body is; nobody goes for a ghost; the haunted go for the false one. */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
	private LivingEntity aurapoints$whoIsThere(LivingEntity target) {
		Mob self = (Mob) (Object) this;
		return target == null || self.level().isClientSide() ? target : com.toast.aurapoints.ability.Spirit.target(self, target);
	}

	/** Spirit's Last Kill: the raised ghost only goes for whom it is shown. */
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$raised(LivingEntity target, CallbackInfo ci) {
		if (target != null && !((Mob) (Object) this).level().isClientSide() && com.toast.aurapoints.ability.Spirit.refusesTarget((Mob) (Object) this, target)) ci.cancel();
	}

	/** Spirit: its soul is knocked out, or somebody else's sits in it. */
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void aurapoints$mindless(CallbackInfo ci) {
		if (com.toast.aurapoints.ability.Spirit.mindless((Mob) (Object) this)) ci.cancel();
	}

	/** Slowed time (5.78.0, Chronomancer): a slowed mob thinks, aims and attacks only on its share of ticks; a stopped one not at all. */
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void aurapoints$slowTime(CallbackInfo ci) {
		if (com.toast.aurapoints.ability.TimeScale.skipAi((Mob) (Object) this)) ci.cancel();
	}

	/** A Summoner's minion (5.84.0) never takes a target its owner may not harm (party, pets, villagers, other minions...). */
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$minionTarget(LivingEntity target, CallbackInfo ci) {
		Mob self = (Mob) (Object) this;
		if (target != null && !self.level().isClientSide() && com.toast.aurapoints.ability.Summoner.refusesTarget(self, target)) ci.cancel();
	}

	/** Hijacked or on a Bad Trip (Spore): it only goes for whoever the spores show it. */
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$steered(LivingEntity target, CallbackInfo ci) {
		if (target != null && com.toast.aurapoints.ability.Spore.refusesTarget((Mob) (Object) this, target)) ci.cancel();
	}

	/** Minions don't burn in daylight (5.84.0). */
	@Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
	private void aurapoints$minionNoSun(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		if (com.toast.aurapoints.ability.Summoner.isMinion((Mob) (Object) this) || com.toast.aurapoints.ability.FateCards.isDelivered((Mob) (Object) this)
				|| com.toast.aurapoints.ability.Spirit.isRaised((Mob) (Object) this)) cir.setReturnValue(false);
	}

	/** Minions never turn into another mob (a raised zombie under water, a skeleton in powder snow): the new one would be wild. */
	@Inject(method = "convertTo", at = @At("HEAD"), cancellable = true)
	private <T extends Mob> void aurapoints$minionNoConvert(net.minecraft.world.entity.EntityType<T> type, boolean keepEquipment,
			org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<T> cir) {
		if (com.toast.aurapoints.ability.Summoner.isMinion((Mob) (Object) this) || com.toast.aurapoints.ability.FateCards.isDelivered((Mob) (Object) this)
				|| com.toast.aurapoints.ability.Spirit.isRaised((Mob) (Object) this)) cir.setReturnValue(null);
	}

	/** Sand in its eyes (Sand Blast): it finds nobody for a while. */
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$blinded(LivingEntity target, CallbackInfo ci) {
		if (target != null && !((Mob) (Object) this).level().isClientSide() && com.toast.aurapoints.ability.Sand.isBlinded((Mob) (Object) this)) ci.cancel();
	}

	/** A cloaked Shadow player can't be taken as a target at all, not even by a mob they just hit (5.42.1). */
	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void aurapoints$notCloaked(LivingEntity target, CallbackInfo ci) {
		if (target instanceof net.minecraft.server.level.ServerPlayer p && (com.toast.aurapoints.ability.ShadowCloak.isCloaked(p) || com.toast.aurapoints.ability.FateCards.isPlainChicken(p)
				|| com.toast.aurapoints.ability.Trigger.fools((Mob) (Object) this, p))) ci.cancel();
	}
}
