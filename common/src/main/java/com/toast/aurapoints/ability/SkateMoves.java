package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a Skater (ability/Skater) does with their speed: Hard Stop and Ramp on Glide's key, Skate Slash with Spin and Ice Lance,
 * Slick with Trail Burst and Ice Wall; and the two chains, Drop In and Clean Sweep (called from ability/Chains). The server decides who is hit; the skater's own client does the moving (a launch, a stop)
 * when told to by the same packet that plays the pose for everybody (FxPacket.SKATE, client/Skating.onPacket). No block is placed.
 */
public final class SkateMoves {

	private SkateMoves() {
	}

	private static final BlockState ICE = Blocks.PACKED_ICE.defaultBlockState();
	private static final int RUSH_SLASH = 9, RUSH_LANCE = 14, LANCE_MOST = 60;

	// ---------------------------------------------------------------
	// Shared
	// ---------------------------------------------------------------

	private static void say(ServerPlayer p, String text) {
		p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GRAY), true);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void crumbs(ServerLevel level, Vec3 at, int count, double spread, double speed) {
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, ICE), at.x, at.y, at.z, count, spread, spread * 0.6, spread, speed);
		AuraFx.particles(level, ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, count / 2 + 1, spread, spread * 0.6, spread, 0.05);
	}

	private static Vec3 flatLook(ServerPlayer p) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
	}

	/** The pose for everyone, and for the skater's own client the order to move ({@code force}: what it means depends on the move). */
	private static void play(ServerPlayer p, String move, double force, int gesture, int variant) {
		if (Skater.skating(p)) NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), String.format(Locale.ROOT, "move,%s,%.3f", move, force));
		else NetworkHandler.sendGesture(p, gesture, variant);
	}

	/** Something of ice standing in the world for a while: ramp, slick or wall. Order: client/SkateForms.add. */
	private static void prop(ServerPlayer p, String kind, Vec3 at, float yaw, double size, double height, int ticks) {
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), String.format(Locale.ROOT, "prop,%s,%.3f,%.3f,%.3f,%.2f,%.3f,%.3f,%d", kind, at.x, at.y, at.z, yaw, size, height, ticks));
	}

	private static float byspeed(double momentum, double slow, double fast) {
		return (float) Mth.lerp(momentum, slow, fast);
	}

	private static void chill(LivingEntity e, int ticks, int amplifier) {
		if (ticks <= 0 || !e.isAlive()) return;
		e.setTicksFrozen(Math.max(e.getTicksFrozen(), Math.min(ticks * 2, e.getTicksRequiredToFreeze() - 1)));
		e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, amplifier, false, true, true));
	}

	private static void push(LivingEntity e, Vec3 away, double strength, double lift) {
		double kept = 1 - e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
		if (kept <= 0) return;
		Vec3 flat = new Vec3(away.x, 0, away.z);
		flat = flat.lengthSqr() < 1.0e-4 ? Vec3.ZERO : flat.normalize();
		e.setDeltaMovement(e.getDeltaMovement().scale(0.3).add(flat.scale(strength * kept)).add(0, lift * kept, 0));
		e.hurtMarked = true;
	}

	private static boolean noSkates(ServerPlayer p) {
		// on the avalanche there is no stopping and no ramp
		if (Avalanche.riding(p)) return true;
		if (Skater.skating(p)) return false;
		say(p, "You need your skates on.");
		return true;
	}

	// ---------------------------------------------------------------
	// Glide's key: Hard Stop, Ramp
	// ---------------------------------------------------------------

	/** Sneak + Glide: the blades across, and the ice they shave off flies at everyone in front. */
	static boolean hardStop(ServerPlayer p, long now) {
		if (noSkates(p) || !AuraAbilities.checkCooldown(p, Ability.GLIDE, AuraConfig.FROST_SKATER_STOP_COOLDOWN_TICKS, now)) return false;
		double m = Skater.momentum(p);
		Vec3 dir = flatLook(p), feet = p.position();
		double range = Mth.lerp(m, AuraConfig.FROST_SKATER_STOP_RANGE * 0.6, AuraConfig.FROST_SKATER_STOP_RANGE);
		ServerLevel level = p.serverLevel();
		for (LivingEntity e : Handhelds.enemies(p, level, AuraFx.chest(p), range + 0.5)) {
			Vec3 to = e.position().subtract(feet);
			Vec3 flat = new Vec3(to.x, 0, to.z);
			if (flat.lengthSqr() > 1 && flat.normalize().dot(dir) < 0.5 || !p.hasLineOfSight(e)) continue;
			Handhelds.hurt(p, e, byspeed(m, AuraConfig.FROST_SKATER_STOP_DAMAGE_MIN, AuraConfig.FROST_SKATER_STOP_DAMAGE));
			chill(e, AuraConfig.FROST_SKATER_STOP_CHILL_TICKS, 2);
			push(e, dir, 0.25 + 0.35 * m, 0.12);
		}
		play(p, "stop", 0, 0, 0);
		// a fan of shaved ice, higher the further it flies
		for (int i = 1; i <= 7; i++) {
			double far = range * i / 7, wide = 0.15 + far * 0.38;
			Vec3 at = feet.add(dir.scale(far)).add(0, 0.2 + 0.13 * i, 0);
			AuraFx.particles(level, ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 8 + 2 * i, wide, 0.2, wide, 0.04);
			AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, 6, wide, 0.15, wide, 0.08);
		}
		Skater.say(p, AuraSounds.SKATE_STOP, 0.6 + 0.4 * m);
		AuraAbilities.startCooldown(p, Ability.GLIDE, AuraConfig.FROST_SKATER_STOP_COOLDOWN_TICKS, now);
		return true;
	}

	private static boolean onIce(ServerPlayer p) {
		return p.onGround() || p.level().getFluidState(p.blockPosition()).is(FluidTags.WATER) || p.level().getFluidState(p.blockPosition().below()).is(FluidTags.WATER);
	}

	/** Hold Glide: a ramp of ice under the blades throws you up; the faster, the higher. */
	static boolean ramp(ServerPlayer p, long now) {
		if (noSkates(p) || !AuraAbilities.checkCooldown(p, Ability.GLIDE, AuraConfig.FROST_SKATER_RAMP_COOLDOWN_TICKS, now)) return false;
		if (!onIce(p)) {
			say(p, "You have to be on the ground.");
			return false;
		}
		double m = Skater.momentum(p);
		Vec3 at = p.position().add(flatLook(p).scale(0.9 + 0.6 * m));
		play(p, "ramp", Mth.lerp(m, AuraConfig.FROST_SKATER_RAMP_LAUNCH_MIN, AuraConfig.FROST_SKATER_RAMP_LAUNCH), 0, 0);
		prop(p, "ramp", at, p.getYRot(), 1.5, 1, 34);
		crumbs(p.serverLevel(), at.add(0, 0.3, 0), 24, 0.7, 0.1);
		Skater.say(p, AuraSounds.SKATE_RAMP, 1);
		p.resetFallDistance();
		AuraAbilities.startCooldown(p, Ability.GLIDE, AuraConfig.FROST_SKATER_RAMP_COOLDOWN_TICKS, now);
		return true;
	}

	// ---------------------------------------------------------------
	// Skate Slash, Spin, Ice Lance
	// ---------------------------------------------------------------

	/** A slash or a lance on its way: it hits what the skater passes. */
	private static final class Rush {
		final boolean lance;
		double momentum;
		int age;
		final Set<Integer> hit = new HashSet<>();
		Vec3 last;
		int left;

		Rush(boolean lance, double momentum, Vec3 last) {
			this.lance = lance;
			this.momentum = momentum;
			this.last = last;
			this.left = lance ? RUSH_LANCE : RUSH_SLASH;
		}
	}

	private static final Map<UUID, Rush> RUSHES = new HashMap<>();

	static boolean slash(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SKATE_SLASH, AuraConfig.FROST_SKATER_SLASH_COOLDOWN_TICKS, now)) return false;
		RUSHES.put(p.getUUID(), new Rush(false, Skater.momentum(p), p.position()));
		play(p, "slash", AuraConfig.FROST_SKATER_SLASH_BOOST / 20, BendingAnimPacket.GESTURE_DASH, 0);
		Skater.say(p, AuraSounds.SKATE_SLASH, 1);
		Casts.used(p, Ability.SKATE_SLASH, now, CastMode.TAP);
		return true;
	}

	/** The Drop In chain on its way down. */
	private static final class Drop {
		final float damage;
		int age;

		Drop(float damage) {
			this.damage = damage;
		}
	}

	private static final Map<UUID, Drop> DROPS = new HashMap<>();
	private static final int DROP_MOST = 80;

	/** The Drop In chain (Ramp, then Skate Slash): still in the air, the slash becomes a dive, blades first. On the ground it stays a slash. */
	static void dropIn(ServerPlayer p, double damage) {
		if (!Skater.skating(p) || Avalanche.riding(p) || onIce(p)) return;
		RUSHES.remove(p.getUUID());
		DROPS.put(p.getUUID(), new Drop((float) Math.max(0, damage)));
		play(p, "drop", AuraConfig.FROST_SKATER_DROP_SPEED / 20, 0, 0);
		Skater.say(p, AuraSounds.SKATE_DIVE, 1);
	}

	/** One tick of the dive; true = landed. */
	private static boolean tickDrop(ServerPlayer p, Drop d) {
		if (!p.isAlive() || !Skater.skating(p) || d.age++ > DROP_MOST) return true;
		if (d.age < 2 || !onIce(p)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position();
		double r = AuraConfig.FROST_SKATER_DROP_RADIUS;
		for (LivingEntity e : Handhelds.enemies(p, level, at.add(0, 0.5, 0), r)) {
			HitOrigin.mark(e, at);
			Handhelds.hurt(p, e, d.damage);
			chill(e, AuraConfig.FROST_SKATER_DROP_CHILL_TICKS, 1);
			push(e, e.position().subtract(at), 0.45, AuraConfig.FROST_SKATER_DROP_LIFT);
		}
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), "slam");
		Skater.say(p, AuraSounds.SKATE_SLAM, 1.5);
		prop(p, "print", at, p.getYRot(), r * 0.8, 0, 40);
		for (int i = 1; i <= 3; i++) AuraFx.ring(level, at.x, at.y + 0.15 + 0.12 * i, at.z, r * i / 3, ParticleTypes.SNOWFLAKE, 10 + 8 * i);
		crumbs(level, at.add(0, 0.3, 0), 50, r * 0.35, 0.3);
		return true;
	}

	/** The Clean Sweep chain: is {@code e} slipping on {@code p}'s Slick? Then its feet are cut from under it too. */
	static boolean sweep(ServerPlayer p, LivingEntity e) {
		Patch s = PATCHES.get(p.getUUID());
		if (s == null || e.level() != s.level || Math.abs(e.getY() - s.at.y) > 1.5) return false;
		double dx = e.getX() - s.at.x, dz = e.getZ() - s.at.z, r = AuraConfig.FROST_SKATER_SLICK_RADIUS + e.getBbWidth() / 2;
		if (dx * dx + dz * dz > r * r) return false;
		push(e, e.position().subtract(p.position()), 0.3, 0.34);
		crumbs(s.level, e.position().add(0, 0.2, 0), 18, 0.35, 0.18);
		sound(s.level, e.position(), AuraSounds.SKATE_SWEEP.value(), 1.0f, 1.0f);
		return true;
	}

	static boolean lance(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SKATE_SLASH, AuraConfig.FROST_SKATER_SLASH_COOLDOWN_TICKS, now)) return false;
		RUSHES.put(p.getUUID(), new Rush(true, Skater.momentum(p), p.position()));
		play(p, "lance", AuraConfig.FROST_SKATER_LANCE_THRUST / 20, BendingAnimPacket.GESTURE_ICE_SPIKE, 0);
		Skater.say(p, AuraSounds.SKATE_LANCE, 1);
		Casts.used(p, Ability.SKATE_SLASH, now, CastMode.CHARGED);
		return true;
	}

	/** Sneak + Skate Slash: once round on one blade, and everybody close is kicked away. */
	static boolean whirl(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SKATE_SLASH, AuraConfig.FROST_SKATER_SLASH_COOLDOWN_TICKS, now)) return false;
		double m = Skater.momentum(p), r = AuraConfig.FROST_SKATER_WHIRL_RADIUS;
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		for (LivingEntity e : Handhelds.enemies(p, level, c, r + 0.4)) {
			Handhelds.hurt(p, e, byspeed(m, AuraConfig.FROST_SKATER_WHIRL_DAMAGE_MIN, AuraConfig.FROST_SKATER_WHIRL_DAMAGE));
			push(e, e.position().subtract(p.position()), AuraConfig.FROST_SKATER_WHIRL_KNOCKBACK, 0.32);
		}
		play(p, "whirl", 0, BendingAnimPacket.GESTURE_HEAT_WAVE, 1);
		for (int i = 0; i < 3; i++) AuraFx.ring(level, p.getX(), p.getY() + 0.25 + 0.35 * i, p.getZ(), r * (0.55 + 0.2 * i), ParticleTypes.SNOWFLAKE, 26);
		Skater.say(p, AuraSounds.SKATE_WHIRL, 1);
		Casts.used(p, Ability.SKATE_SLASH, now, CastMode.SNEAK);
		return true;
	}

	/** One tick of a rush; true = over. */
	private static boolean tickRush(ServerPlayer p, Rush r) {
		if (!p.isAlive() || r.left-- <= 0 || r.age++ > LANCE_MOST) return true;
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position(), way = at.subtract(r.last), dir = flatLook(p);
		if (way.lengthSqr() > 25) way = Vec3.ZERO;
		double reach = r.lance ? AuraConfig.FROST_SKATER_LANCE_REACH : AuraConfig.FROST_SKATER_SLASH_REACH;
		// everything along this tick's way, not only where it ended: at full speed that is more than a block
		AABB box = p.getBoundingBox().expandTowards(way.scale(-1)).inflate(reach, 0.6, reach);
		record Ahead(LivingEntity e, double d) {
		}
		List<Ahead> ahead = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> Handhelds.enemy(p, e))) {
			if (r.hit.contains(e.getId())) continue;
			Vec3 to = e.position().subtract(r.last);
			double along = way.lengthSqr() < 1.0e-4 ? 0 : Mth.clamp(to.dot(way) / way.lengthSqr(), 0, 1);
			Vec3 off = e.position().subtract(r.last.add(way.scale(along)));
			double d = Math.sqrt(off.x * off.x + off.z * off.z) - e.getBbWidth() / 2;
			if (d > reach || !p.hasLineOfSight(e)) continue;
			if (r.lance) {
				// only straight ahead
				double front = off.x * dir.x + off.z * dir.z, side = Math.abs(off.x * dir.z - off.z * dir.x) - e.getBbWidth() / 2;
				// measured from the closest point of this tick's way: whoever was passed within it still counts, nobody behind
				if (front < -0.5 || side > 0.8) continue;
				ahead.add(new Ahead(e, to.dot(dir)));
				continue;
			}
			r.hit.add(e.getId());
			HitOrigin.mark(e, AuraFx.chest(p));
			if (!Handhelds.hurt(p, e, byspeed(r.momentum, AuraConfig.FROST_SKATER_SLASH_DAMAGE_MIN, AuraConfig.FROST_SKATER_SLASH_DAMAGE))) continue;
			chill(e, AuraConfig.FROST_SKATER_SLASH_CHILL_TICKS, 0);
			Vec3 c = AuraFx.chest(e);
			AuraFx.particles(level, ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
			crumbs(level, c, 12, 0.3, 0.1);
			sound(level, c, AuraSounds.SKATE_CUT.value(), 1.0f, 1.0f);
		}
		r.last = at;
		ahead.sort(java.util.Comparator.comparingDouble(Ahead::d));
		for (Ahead next : ahead) if (pierce(p, r, next.e, dir)) return true;
		return false;
	}

	/** The lance meets someone; true = it broke on them, and all the speed with it. */
	private static boolean pierce(ServerPlayer p, Rush r, LivingEntity e, Vec3 dir) {
		r.hit.add(e.getId());
		ServerLevel level = p.serverLevel();
		boolean mob = !(e instanceof net.minecraft.world.entity.player.Player);
		boolean top = Math.max(r.momentum, Skater.momentum(p)) >= AuraConfig.FROST_SKATER_LANCE_PIERCE_AT;
		float damage = byspeed(r.momentum, AuraConfig.FROST_SKATER_LANCE_DAMAGE_MIN, AuraConfig.FROST_SKATER_LANCE_DAMAGE);
		Vec3 c = AuraFx.chest(e);
		HitOrigin.mark(e, AuraFx.chest(p));
		if (mob) {
			damage *= (float) AuraConfig.FROST_SKATER_LANCE_MOB_DAMAGE;
			// a hit just before must not make it bounce off
			e.invulnerableTime = 0;
		}
		Handhelds.hurt(p, e, damage);
		boolean through = mob && (top || !e.isAlive());
		chill(e, AuraConfig.FROST_SKATER_LANCE_CHILL_TICKS, 2);
		if (through) {
			// thrown aside, out of the way
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			push(e, side.scale(e.position().subtract(p.position()).dot(side) >= 0 ? 1 : -1).add(dir.scale(0.5)), 0.55, 0.3);
		} else push(e, dir, 0.4 + 0.8 * r.momentum, 0.25);
		crumbs(level, c, through ? 22 : 40, 0.4, 0.25);
		sound(level, c, through ? AuraSounds.SKATE_PIERCE.value() : AuraSounds.SKATE_LANCE_BREAK.value(), through ? 1.0f : 1.4f, 1.0f);
		if (!through) {
			NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), "spent");
			return true;
		}
		double keep = top ? 1 : Mth.clamp(AuraConfig.FROST_SKATER_LANCE_KILL_KEEP, 0, 1);
		r.momentum *= keep;
		// and on to the next one
		r.left = Math.max(r.left, 9);
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), String.format(Locale.ROOT, "pierce,%.3f", keep));
		return false;
	}

	// ---------------------------------------------------------------
	// Slick, Trail Burst, Ice Wall
	// ---------------------------------------------------------------

	private static final class Patch {
		final ServerLevel level;
		final Vec3 at;
		int left = AuraConfig.FROST_SKATER_SLICK_TICKS;

		Patch(ServerLevel level, Vec3 at) {
			this.level = level;
			this.at = at;
		}
	}

	private static final Map<UUID, Patch> PATCHES = new HashMap<>();

	static boolean slick(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SLICK, AuraConfig.FROST_SKATER_SLICK_COOLDOWN_TICKS, now)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 aim = Handhelds.aim(p, AuraConfig.FROST_SKATER_SLICK_RANGE);
		double y = RootCanvas.surfaceY(level, aim, 1, 8);
		if (Double.isNaN(y)) {
			say(p, "No ground there.");
			return false;
		}
		Vec3 at = new Vec3(aim.x, y, aim.z);
		PATCHES.put(p.getUUID(), new Patch(level, at));
		play(p, "slick", 0, BendingAnimPacket.GESTURE_VIPER, 0);
		prop(p, "slick", at, p.getYRot(), AuraConfig.FROST_SKATER_SLICK_RADIUS, 0, AuraConfig.FROST_SKATER_SLICK_TICKS);
		AuraFx.particles(level, ParticleTypes.SNOWFLAKE, at.x, at.y + 0.2, at.z, 40, AuraConfig.FROST_SKATER_SLICK_RADIUS / 2, 0.1, AuraConfig.FROST_SKATER_SLICK_RADIUS / 2, 0.03);
		// aimed up to 14 blocks away: loud enough to reach back
		sound(level, at, AuraSounds.SKATE_SLICK.value(), 1.5f, 1.0f);
		Casts.used(p, Ability.SLICK, now, CastMode.TAP);
		return true;
	}

	/** No grip on it: whoever walks there slides on the way they were going, now and then off to a side. */
	private static boolean tickPatch(ServerPlayer p, Patch s) {
		if (s.left-- <= 0 || p.serverLevel() != s.level) return true;
		double r = AuraConfig.FROST_SKATER_SLICK_RADIUS;
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(s.at, s.at).inflate(r, 1, r), e -> Handhelds.enemy(p, e))) {
			double dx = e.getX() - s.at.x, dz = e.getZ() - s.at.z;
			if (dx * dx + dz * dz > r * r || !e.onGround()) continue;
			chill(e, 15, AuraConfig.FROST_SKATER_SLICK_SLOW_AMPLIFIER);
			if (s.left % 12 != Math.floorMod(e.getId(), 12)) continue;
			double kept = 1 - e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
			float way = (e.getYRot() + (e.getRandom().nextFloat() - 0.5f) * 150) * Mth.DEG_TO_RAD;
			double slide = AuraConfig.FROST_SKATER_SLICK_SLIDE * kept;
			e.setDeltaMovement(-Mth.sin(way) * slide, 0.06, Mth.cos(way) * slide);
			e.hurtMarked = true;
			AuraFx.particles(s.level, ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + 0.1, e.getZ(), 5, 0.25, 0.05, 0.25, 0.03);
			sound(s.level, e.position(), AuraSounds.SKATE_SLIP.value(), 0.8f, 0.95f + 0.1f * s.level.random.nextFloat());
		}
		return false;
	}

	/** Sneak + Slick: the ice you left behind breaks up and cuts whoever stands on it. */
	static boolean trailBurst(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SLICK, AuraConfig.FROST_SKATER_SLICK_COOLDOWN_TICKS, now)) return false;
		List<Vec3> trail = Skater.takeTrail(p, now);
		if (trail.isEmpty()) {
			say(p, "You left no ice to break.");
			return false;
		}
		ServerLevel level = p.serverLevel();
		AABB all = new AABB(trail.get(0), trail.get(0));
		for (Vec3 v : trail) all = all.minmax(new AABB(v, v));
		double r = AuraConfig.FROST_SKATER_BURST_REACH;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, all.inflate(r + 1, 2, r + 1), e -> Handhelds.enemy(p, e))) {
			for (Vec3 v : trail) {
				double dx = e.getX() - v.x, dz = e.getZ() - v.z, near = r + e.getBbWidth() / 2;
				if (dx * dx + dz * dz > near * near || e.getY() < v.y - 1 || e.getY() > v.y + 1.8) continue;
				HitOrigin.mark(e, v);
				Handhelds.hurt(p, e, AuraConfig.FROST_SKATER_BURST_DAMAGE);
				chill(e, AuraConfig.FROST_SKATER_BURST_CHILL_TICKS, 1);
				push(e, Vec3.ZERO, 0, 0.35);
				crumbs(level, e.position().add(0, 0.4, 0), 16, 0.35, 0.2);
				break;
			}
		}
		play(p, "burst", 0, BendingAnimPacket.GESTURE_VIPER, 0);
		// the clients break the ice they see (Skating.onPacket): the server only knows about where it is
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), "shatter");
		// the crack runs down the trail, away from the skater
		int pieces = Math.min(5, trail.size());
		for (int i = 0; i < pieces; i++) {
			Vec3 at = trail.get(trail.size() - 1 - i * (trail.size() - 1) / Math.max(1, pieces - 1));
			float volume = 1.2f - 0.1f * i;
			if (i == 0) sound(level, at, AuraSounds.SKATE_BURST.value(), volume, 1.0f);
			else AuraFx.later(level.getServer(), i, () -> sound(level, at, AuraSounds.SKATE_BURST.value(), volume, 1.0f));
		}
		Casts.used(p, Ability.SLICK, now, CastMode.SNEAK);
		return true;
	}

	private static final double THICK = 0.7;

	private static final class Wall {
		final ServerLevel level;
		final Vec3 base, fwd, right;
		final double height, half;
		final RootCanvas canvas;
		final Set<Integer> touched = new HashSet<>();
		int age;

		Wall(ServerLevel level, Vec3 base, Vec3 fwd) {
			this.level = level;
			this.base = base;
			this.fwd = fwd;
			this.right = new Vec3(-fwd.z, 0, fwd.x);
			this.height = Math.max(1, AuraConfig.FROST_SKATER_WALL_HEIGHT);
			this.half = Math.max(1, AuraConfig.FROST_SKATER_WALL_WIDTH) / 2.0;
			this.canvas = new RootCanvas(level, BlockPos.containing(base).above(1));
		}
	}

	private static final Map<UUID, Wall> WALLS = new HashMap<>();

	/** Hold Slick: a wall across your way. It stops enemies and what they shoot; you ride along it without losing speed. */
	static boolean wall(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SLICK, AuraConfig.FROST_SKATER_SLICK_COOLDOWN_TICKS, now)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 fwd = flatLook(p), at = p.position().add(fwd.scale(3 + 4 * Skater.momentum(p)));
		double y = RootCanvas.surfaceY(level, at, 2, 5);
		if (Double.isNaN(y)) {
			say(p, "No ground there.");
			return false;
		}
		dropWall(WALLS.remove(p.getUUID()));
		Wall w = new Wall(level, new Vec3(at.x, y, at.z), fwd);
		WALLS.put(p.getUUID(), w);
		int n = Math.max(1, AuraConfig.FROST_SKATER_WALL_WIDTH), rows = (int) w.height;
		Quaternionf turn = new Quaternionf().rotateY(-p.getYRot() * Mth.DEG_TO_RAD);
		var rnd = level.random;
		for (int col = 0; col < n; col++) {
			double x = col - (n - 1) / 2.0;
			Vec3 foot = w.base.add(w.right.scale(x));
			double gy = RootCanvas.surfaceY(level, foot, 2, 4), y0 = Double.isNaN(gy) ? y : gy;
			for (int row = 0; row < rows; row++) {
				boolean top = row == rows - 1;
				float high = top ? 0.7f + rnd.nextFloat() * 0.6f : 1.04f;
				Vec3 c = new Vec3(foot.x, y0 + row + high / 2, foot.z);
				Quaternionf rot = new Quaternionf(turn).rotateZ((rnd.nextFloat() - 0.5f) * (top ? 0.16f : 0.04f));
				var d = w.canvas.piece(row == 0 || rnd.nextInt(4) == 0 ? ICE : rnd.nextInt(3) == 0 ? Blocks.BLUE_ICE.defaultBlockState() : Blocks.ICE.defaultBlockState(), new Vec3(c.x, y0 - 1, c.z));
				Vector3f size = new Vector3f(1.03f, high, (float) THICK - 0.12f * row);
				RootCanvas.cube(d, new Vec3(c.x, y0 - 0.7, c.z), rot, new Vector3f(size.x, 0.05f, size.z), 0);
				AuraFx.later(level.getServer(), 1 + (int) Math.abs(x) + row, () -> {
					if (!d.isRemoved()) RootCanvas.cube(d, c, rot, size, 4);
				});
			}
		}
		play(p, "wall", 0, BendingAnimPacket.GESTURE_WINTERS_GATE, 0);
		prop(p, "wall", w.base, p.getYRot(), w.half, w.height, AuraConfig.FROST_SKATER_WALL_TICKS);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, ICE), at.x, y + 0.2, at.z, 40, Math.abs(w.right.x) * w.half * 0.6 + 0.2, 0.15, Math.abs(w.right.z) * w.half * 0.6 + 0.2, 0.15);
		sound(level, w.base, AuraSounds.SKATE_WALL.value(), 1.5f, 1.0f);
		Casts.used(p, Ability.SLICK, now, CastMode.CHARGED);
		return true;
	}

	private static void dropWall(Wall w) {
		if (w == null) return;
		w.canvas.discardAll();
		Vec3 mid = w.base.add(0, w.height / 2, 0);
		AuraFx.particles(w.level, new BlockParticleOption(ParticleTypes.BLOCK, ICE), mid.x, mid.y, mid.z, 90, Math.abs(w.right.x) * w.half * 0.6 + 0.2, w.height / 4, Math.abs(w.right.z) * w.half * 0.6 + 0.2, 0.2);
		sound(w.level, mid, AuraSounds.SKATE_WALL_BREAK.value(), 1.4f, 1.0f);
	}

	private static boolean tickWall(ServerPlayer p, Wall w) {
		if (++w.age > AuraConfig.FROST_SKATER_WALL_TICKS || p.serverLevel() != w.level) return true;
		Vec3 mid = w.base.add(0, w.height / 2, 0);
		AABB area = new AABB(mid, mid).inflate(w.half + 2, w.height / 2 + 1, w.half + 2);
		for (Projectile shot : w.level.getEntitiesOfClass(Projectile.class, area, s -> s.getOwner() == null || Handhelds.enemy(p, s.getOwner()))) {
			Vec3 a = shot.position().subtract(w.base), b = a.add(shot.getDeltaMovement());
			double za = a.dot(w.fwd), zb = b.dot(w.fwd);
			if (Math.abs(a.dot(w.right)) > w.half + 0.3 || Math.min(Math.abs(za), Math.abs(zb)) > THICK && za * zb > 0) continue;
			crumbs(w.level, shot.position(), 8, 0.15, 0.1);
			sound(w.level, shot.position(), AuraSounds.SKATE_WALL_HIT.value(), 1.0f, 1.0f);
			shot.discard();
		}
		for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, area, e -> Handhelds.enemy(p, e))) {
			Vec3 l = e.position().subtract(w.base);
			double x = l.dot(w.right), z = l.dot(w.fwd), near = THICK / 2 + e.getBbWidth() / 2;
			if (Math.abs(x) > w.half + e.getBbWidth() / 2 || Math.abs(z) > near || l.y > w.height || l.y + e.getBbHeight() < 0) continue;
			double side = z >= 0 ? 1 : -1;
			Vec3 to = e.position().add(w.fwd.scale(side * (near + 0.05) - z));
			if (!w.level.noCollision(e, e.getBoundingBox().move(to.subtract(e.position())))) continue;
			if (e instanceof ServerPlayer enemy) enemy.connection.teleport(to.x, to.y, to.z, enemy.getYRot(), enemy.getXRot());
			else e.teleportTo(to.x, to.y, to.z);
			e.setDeltaMovement(w.fwd.scale(side * 0.12).add(0, Math.min(0, e.getDeltaMovement().y), 0));
			e.hurtMarked = true;
			if (w.touched.add(e.getId())) chill(e, AuraConfig.FROST_SKATER_WALL_CHILL_TICKS, 1);
		}
		return false;
	}

	// ---------------------------------------------------------------
	// Life
	// ---------------------------------------------------------------

	private interface Step<T> {
		boolean over(ServerPlayer p, T what);
	}

	private static <T> void run(MinecraftServer server, Map<UUID, T> all, Step<T> step, java.util.function.Consumer<T> end) {
		for (Iterator<Map.Entry<UUID, T>> it = all.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, T> e = it.next();
			ServerPlayer p = Handhelds.player(server, e.getKey());
			boolean over = true;
			try {
				over = p == null || step.over(p, e.getValue());
			} catch (Exception ex) {
				AuraPoints.LOGGER.error("A skating move failed", ex);
			}
			if (!over) continue;
			it.remove();
			end.accept(e.getValue());
		}
	}

	public static void tickAll(MinecraftServer server) {
		if (!RUSHES.isEmpty()) run(server, RUSHES, SkateMoves::tickRush, r -> {
		});
		if (!DROPS.isEmpty()) run(server, DROPS, SkateMoves::tickDrop, d -> {
		});
		if (!PATCHES.isEmpty()) run(server, PATCHES, SkateMoves::tickPatch, s -> {
		});
		if (!WALLS.isEmpty()) run(server, WALLS, SkateMoves::tickWall, SkateMoves::dropWall);
	}

	/** Stunned: a slash or lance under way is over (what already stands stays). */
	static void breakHolds(ServerPlayer p) {
		RUSHES.remove(p.getUUID());
		DROPS.remove(p.getUUID());
	}

	public static void forget(ServerPlayer p) {
		RUSHES.remove(p.getUUID());
		DROPS.remove(p.getUUID());
		PATCHES.remove(p.getUUID());
		dropWall(WALLS.remove(p.getUUID()));
	}

	public static void clearAll() {
		RUSHES.clear();
		DROPS.clear();
		PATCHES.clear();
		for (Wall w : new ArrayList<>(WALLS.values())) w.canvas.discardAll();
		WALLS.clear();
	}

	/** DEV: Slick at a given spot, as if it had been aimed there. */
	public static void devSlick(ServerPlayer p, Vec3 at) {
		PATCHES.put(p.getUUID(), new Patch(p.serverLevel(), at));
		prop(p, "slick", at, p.getYRot(), AuraConfig.FROST_SKATER_SLICK_RADIUS, 0, AuraConfig.FROST_SKATER_SLICK_TICKS);
		Chains.onPressed(p, Ability.SLICK, CastMode.TAP);
	}

	/** DEV: what stands right now. */
	public static String devState(ServerPlayer p) {
		return (RUSHES.containsKey(p.getUUID()) ? "rush " : "") + (DROPS.containsKey(p.getUUID()) ? "drop " : "") + (PATCHES.containsKey(p.getUUID()) ? "slick " : "") + (WALLS.containsKey(p.getUUID()) ? "wall" : "");
	}
}
