package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Sand: slippery and blinding. Sand Slip (Burrow, Dust Devil), Sand Blast (Quicksand, Glass Spear) and Sand Wall (Tomb, Dune
 * Wave) on the Ability keys, Desert Born and Crumble always on, Sandstorm as its Ultimate. Two of them hold people, and neither
 * works like a root: Quicksand never holds anybody fast (panic sinks you, walking calmly brings you out), and a Tomb takes one
 * enemy out of the fight, but protects them too, until a Glass Spear breaks it. No block is placed or broken.
 */
public final class Sand {

	private Sand() {
	}

	private static final BlockState SAND = Blocks.SAND.defaultBlockState(), STONE = Blocks.SANDSTONE.defaultBlockState();
	/** Drawn as the Tomb's hand and the Glass Spear (client/EffectModels). */
	private static final BlockState HAND = Blocks.CHISELED_SANDSTONE.defaultBlockState(), SPEAR = Blocks.CHISELED_RED_SANDSTONE.defaultBlockState();
	private static final ParticleOptions GRAINS = new BlockParticleOption(ParticleTypes.BLOCK, SAND), PLUME = new BlockParticleOption(ParticleTypes.DUST_PILLAR, SAND),
			GOLD = AuraFx.dust(0xE3C07A, 1.5f), FALLING = new BlockParticleOption(ParticleTypes.FALLING_DUST, SAND), SHARDS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState());

	// ---------------------------------------------------------------
	// Shared
	// ---------------------------------------------------------------

	private static void say(ServerPlayer p, String text) {
		p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GRAY), true);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.96f + 0.08f * level.random.nextFloat()));
	}

	private static Vec3 flatLook(ServerPlayer p) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
	}

	/** The Dune branch hits softer. */
	private static boolean hurt(ServerPlayer p, LivingEntity e, float damage) {
		return Handhelds.hurt(p, e, Branch.is(p, Branch.DUNE) ? (float) (damage * AuraConfig.SAND_BRANCH_DUNE_DAMAGE) : damage);
	}

	private static void push(LivingEntity e, Vec3 way, double strength, double lift) {
		double kept = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		if (kept <= 0) return;
		Vec3 flat = new Vec3(way.x, 0, way.z);
		flat = flat.lengthSqr() < 1.0e-4 ? Vec3.ZERO : flat.normalize();
		e.setDeltaMovement(e.getDeltaMovement().scale(0.3).add(flat.scale(strength * kept)).add(0, lift * kept, 0));
		e.hurtMarked = true;
	}

	private static void modifier(LivingEntity e, Holder<Attribute> kind, ResourceLocation id, double amount) {
		var a = e.getAttribute(kind);
		if (a == null) return;
		var had = a.getModifier(id);
		if (amount == 0) {
			if (had != null) a.removeModifier(id);
		} else if (had == null || Math.abs(had.amount() - amount) > 0.01) {
			a.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath("aurapoints", name);
	}

	// ---------------------------------------------------------------
	// Sand Slip, Burrow, Dust Devil: moves of the player themselves
	// ---------------------------------------------------------------

	private enum Move { SLIP, BURROW, DEVIL }

	private static final class Going {
		final Move move;
		final Vec3 dir;
		final List<Display.BlockDisplay> mound = new ArrayList<>();
		/** An invisibility of their own that was already running (Burrow and Slip leave it on). */
		final boolean unseen;
		int age;

		Going(Move move, Vec3 dir, boolean unseen) {
			this.move = move;
			this.dir = dir;
			this.unseen = unseen;
		}
	}

	private static final Map<UUID, Going> GOING = new HashMap<>();
	private static final ResourceLocation BURROW = id("sand_burrow");

	/** Not to be seen at all, armor and held items included, by players or mobs (ShadowCloak): sand, under the ground, or in their own storm. */
	static boolean hidden(ServerPlayer p) {
		return loose(p) || STORMS.containsKey(p.getUUID());
	}

	/** Nothing but sand right now: no damage in, no blows out. */
	private static boolean loose(Entity e) {
		Going g = GOING.isEmpty() ? null : GOING.get(e.getUUID());
		return g != null && g.move != Move.DEVIL;
	}

	/** Under the ground every Sand key means: come up. */
	public static boolean surfaced(ServerPlayer p) {
		Going g = GOING.get(p.getUUID());
		if (g == null || g.move != Move.BURROW) return false;
		// not in the very moment they went down
		if (g.age > 5) stop(p, g, true);
		return true;
	}

	private static void begin(ServerPlayer p, Move move) {
		MobEffectInstance had = p.getEffect(MobEffects.INVISIBILITY);
		Going g = new Going(move, flatLook(p), had != null);
		GOING.put(p.getUUID(), g);
		if (move != Move.DEVIL && !g.unseen) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, AuraConfig.SAND_BURROW_TICKS + 40, 0, false, false, false));
	}

	static boolean slip(ServerPlayer p, long now, CastMode mode) {
		if (surfaced(p)) return true;
		if (GOING.containsKey(p.getUUID()) || !AuraAbilities.checkCooldown(p, Ability.SAND_SLIP, AuraConfig.SAND_SLIP_COOLDOWN_TICKS, now)) return false;
		ServerLevel level = p.serverLevel();
		p.stopRiding();
		if (mode == CastMode.SNEAK) {
			if (!p.onGround()) {
				say(p, "You have to stand on the ground.");
				return false;
			}
			begin(p, Move.BURROW);
			modifier(p, Attributes.MOVEMENT_SPEED, BURROW, AuraConfig.SAND_BURROW_SPEED);
			modifier(p, Attributes.JUMP_STRENGTH, BURROW, -1);
			burst(level, p.position(), 40, 0.5);
			sound(level, p.position(), AuraSounds.SAND_BREAK.value(), 1.3f, 0.6f);
			sound(level, p.position(), AuraSounds.WARDEN_DIG.value(), 0.7f, 1.3f);
			say(p, "Press again to come up.");
			NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ENTANGLE, 0);
			// the cooldown starts when they are up again
			return true;
		}
		if (mode == CastMode.CHARGED) {
			begin(p, Move.DEVIL);
			Vec3 at = p.position();
			for (LivingEntity e : Handhelds.enemies(p, level, at.add(0, 0.8, 0), AuraConfig.SAND_DEVIL_RADIUS)) {
				hurt(p, e, AuraConfig.SAND_DEVIL_DAMAGE);
				push(e, e.position().subtract(at), 0.3, AuraConfig.SAND_DEVIL_LIFT);
			}
			burst(level, at, 40, 0.8);
			sound(level, at, AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), 1.0f, 0.7f);
			sound(level, at, AuraSounds.SAND_BREAK.value(), 1.2f, 0.7f);
			NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_HEAT_WAVE, 1);
			Casts.used(p, Ability.SAND_SLIP, now, CastMode.CHARGED);
			return true;
		}
		begin(p, Move.SLIP);
		burst(level, p.position().add(0, 0.9, 0), 45, 0.35);
		sound(level, p.position(), AuraSounds.SAND_BREAK.value(), 1.3f, 0.9f);
		sound(level, p.position(), AuraSounds.PHANTOM_FLAP.value(), 0.7f, 1.3f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_DASH, 0);
		Casts.used(p, Ability.SAND_SLIP, now, CastMode.TAP);
		return true;
	}

	private static void burst(ServerLevel level, Vec3 at, int count, double spread) {
		AuraFx.particles(level, GRAINS, at.x, at.y + 0.2, at.z, count, spread, 0.4, spread, 0.12);
		AuraFx.particles(level, PLUME, at.x, at.y + 0.1, at.z, count / 2, spread, 0.1, spread, 0.1);
		// the grains of a block are drawn dark: some that shine
		AuraFx.particles(level, GOLD, at.x, at.y + 0.4, at.z, count / 3, spread, 0.4, spread, 0);
	}

	/** One tick of a move; true = over. */
	private static boolean tickGoing(ServerPlayer p, Going g) {
		g.age++;
		if (!p.isAlive() || p.isSpectator()) return true;
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position();
		p.resetFallDistance();
		switch (g.move) {
			case SLIP -> {
				p.setDeltaMovement(g.dir.x * AuraConfig.SAND_SLIP_SPEED, Math.min(0.05, p.getDeltaMovement().y * 0.5), g.dir.z * AuraConfig.SAND_SLIP_SPEED);
				p.hurtMarked = true;
				AuraFx.particles(level, GRAINS, at.x, at.y + 0.7, at.z, 14, 0.25, 0.4, 0.25, 0.03);
				AuraFx.particles(level, FALLING, at.x, at.y + 0.9, at.z, 8, 0.3, 0.5, 0.3, 0);
				AuraFx.particles(level, GOLD, at.x, at.y + 0.6, at.z, 9, 0.22, 0.4, 0.22, 0);
				return g.age >= AuraConfig.SAND_SLIP_TICKS;
			}
			case BURROW -> {
				mound(p, g);
				if (g.age % 3 == 0) sound(level, at, AuraSounds.SAND_STEP.value(), 0.8f, 0.6f);
				return g.age >= AuraConfig.SAND_BURROW_TICKS || Stun.isBusy(p) || IceSpike.isFrozen(p);
			}
			case DEVIL -> {
				double left = 1 - (double) g.age / Math.max(1, AuraConfig.SAND_DEVIL_TICKS);
				Vec3 look = flatLook(p);
				p.setDeltaMovement(look.x * AuraConfig.SAND_DEVIL_DRIFT, AuraConfig.SAND_DEVIL_RISE * Math.min(1, 0.35 + left), look.z * AuraConfig.SAND_DEVIL_DRIFT);
				p.hurtMarked = true;
				// a funnel from the ground up to the waist, wider at the top: two arms that turn
				double tall = Math.min(4, 0.6 + g.age * AuraConfig.SAND_DEVIL_RISE);
				for (int i = 0; i < 20; i++) {
					double f = i / 20.0, a = g.age * 0.9 + f * 7 + (i % 2) * Math.PI, r = 0.25 + 1.05 * f;
					AuraFx.particles(level, i % 5 == 4 ? GRAINS : GOLD, at.x + Math.cos(a) * r, at.y + 0.8 - tall * (1 - f), at.z + Math.sin(a) * r, 1, 0.03, 0.03, 0.03, 0);
				}
				if (g.age % 4 == 0) sound(level, at, AuraSounds.BREEZE_IDLE_AIR.value(), 0.8f, 0.9f);
				return g.age >= AuraConfig.SAND_DEVIL_TICKS || Stun.isBusy(p);
			}
		}
		return true;
	}

	/** What everyone sees of somebody who burrows: a hump of sand that wanders. */
	private static void mound(ServerPlayer p, Going g) {
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position();
		if (g.mound.isEmpty()) {
			float[] size = {1.15f, 0.8f, 0.55f};
			for (int i = 0; i < size.length; i++) {
				var d = Props.spawn(level, at, SAND, Props.box(0, -0.6, 0, size[i], 0.1f, size[i]), -1, 2);
				float w = size[i], h = 0.18f + 0.13f * i;
				Props.setLater(d, 1, Props.box(0, -0.02, 0, w, h, w), 4);
				g.mound.add(d);
			}
		}
		for (Display.BlockDisplay d : g.mound) Props.move(d, at);
		if (g.age % 2 == 0) AuraFx.particles(level, PLUME, at.x, at.y + 0.2, at.z, 4, 0.35, 0.05, 0.35, 0.05);
	}

	private static void stop(ServerPlayer p, Going g, boolean erupt) {
		GOING.remove(p.getUUID());
		for (Display.BlockDisplay d : g.mound) Props.remove(d);
		if (g.move != Move.DEVIL && !g.unseen) p.removeEffect(MobEffects.INVISIBILITY);
		if (g.move == Move.DEVIL) {
			Earth.safeFall(p);
			return;
		}
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position();
		if (g.move == Move.SLIP) {
			p.setDeltaMovement(p.getDeltaMovement().scale(0.35));
			p.hurtMarked = true;
			burst(level, at.add(0, 0.6, 0), 30, 0.3);
			sound(level, at, AuraSounds.SAND_PLACE.value(), 1.0f, 1.0f);
			return;
		}
		modifier(p, Attributes.MOVEMENT_SPEED, BURROW, 0);
		modifier(p, Attributes.JUMP_STRENGTH, BURROW, 0);
		if (p.getServer() != null) Casts.used(p, Ability.SAND_SLIP, p.getServer().getTickCount(), AuraConfig.SAND_BURROW_COOLDOWN_FACTOR);
		if (!erupt || !p.isAlive()) return;
		for (LivingEntity e : Handhelds.enemies(p, level, at.add(0, 0.8, 0), AuraConfig.SAND_BURROW_RADIUS)) {
			HitOrigin.mark(e, at);
			hurt(p, e, AuraConfig.SAND_BURROW_DAMAGE);
			push(e, e.position().subtract(at), 0.45, AuraConfig.SAND_BURROW_LIFT);
		}
		burst(level, at, 80, 0.9);
		AuraFx.ring(level, at.x, at.y + 0.15, at.z, AuraConfig.SAND_BURROW_RADIUS, PLUME, 26);
		sound(level, at, AuraSounds.MACE_SMASH_GROUND.value(), 1.1f, 0.8f);
		sound(level, at, AuraSounds.SAND_BREAK.value(), 1.4f, 0.6f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 7);
	}

	/** Stunned or frozen: whatever they were in the middle of is over. */
	static void breakHolds(ServerPlayer p) {
		Going g = GOING.get(p.getUUID());
		if (g != null) stop(p, g, false);
	}

	// ---------------------------------------------------------------
	// Sand Blast
	// ---------------------------------------------------------------

	static boolean blast(ServerPlayer p, long now, CastMode mode) {
		if (surfaced(p)) return true;
		if (!AuraAbilities.checkCooldown(p, Ability.SAND_BLAST, AuraConfig.SAND_BLAST_COOLDOWN_TICKS, now)) return false;
		if (mode == CastMode.SNEAK) return quicksand(p, now);
		if (mode == CastMode.CHARGED) return spear(p, now);
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition().add(0, -0.3, 0), look = p.getLookAngle();
		double range = Math.max(1, AuraConfig.SAND_BLAST_RANGE), wide = Math.cos(Math.toRadians(Mth.clamp(AuraConfig.SAND_BLAST_ANGLE, 1, 90)));
		for (LivingEntity e : Handhelds.enemies(p, level, eye, range + 0.5)) {
			Vec3 to = AuraFx.chest(e).subtract(eye);
			// right in front of the nose the cone is too thin to be fair
			if (to.lengthSqr() > 2.25 && to.normalize().dot(look) < wide || !p.hasLineOfSight(e)) continue;
			HitOrigin.mark(e, eye);
			hurt(p, e, AuraConfig.SAND_BLAST_DAMAGE);
			blind(e, AuraConfig.SAND_BLAST_BLIND_TICKS);
			push(e, look, AuraConfig.SAND_BLAST_KNOCKBACK, 0.2);
		}
		for (int i = 1; i <= 8; i++) {
			double far = range * i / 8, r = 0.1 + far * 0.3;
			Vec3 at = eye.add(look.scale(far));
			AuraFx.particles(level, GRAINS, at.x, at.y, at.z, 6 + 3 * i, r, r * 0.6, r, 0.05);
			AuraFx.particles(level, AuraFx.dust(0xE3C07A, 1.6f), at.x, at.y, at.z, 3 + i, r, r * 0.6, r, 0);
		}
		sound(level, eye, AuraSounds.SAND_BREAK.value(), 1.4f, 0.8f);
		sound(level, eye, AuraSounds.BREEZE_SHOOT.value(), 0.8f, 0.8f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_WIND_CHARGE, 0);
		Casts.used(p, Ability.SAND_BLAST, now, CastMode.TAP);
		return true;
	}

	/** Sand in the eyes: players see next to nothing, mobs lose whoever they were after and stumble. */
	private static void blind(LivingEntity e, int ticks) {
		if (ticks <= 0 || !e.isAlive()) return;
		if (e instanceof Mob mob) {
			if (TimeScale.isBoss(mob)) return;
			mob.setTarget(null);
			mob.getNavigation().stop();
			e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 1, false, false, true));
			BLINDED.put(mob.getUUID(), (long) mob.getServer().getTickCount() + ticks);
		} else e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0, false, false, true));
	}

	private static final Map<UUID, Long> BLINDED = new HashMap<>();

	/** Mob.setTarget (mixin/MobMixin): a mob with sand in its eyes finds nobody. */
	public static boolean isBlinded(Mob mob) {
		Long until = BLINDED.isEmpty() || mob.getServer() == null ? null : BLINDED.get(mob.getUUID());
		return until != null && until > mob.getServer().getTickCount();
	}

	// ---------------------------------------------------------------
	// Quicksand (sneak + Sand Blast)
	// ---------------------------------------------------------------

	private static final class Pit {
		final ServerLevel level;
		final Vec3 at;
		final double radius;
		int left;

		Pit(ServerLevel level, Vec3 at, double radius, int left) {
			this.level = level;
			this.at = at;
			this.radius = radius;
			this.left = left;
		}
	}

	/** Somebody in a pit. */
	private static final class Sinker {
		final LivingEntity e;
		final List<Display.BlockDisplay> heap = new ArrayList<>();
		double sunk;
		/** Ticks since their last panicky key; the keys they hold. */
		int calm, keys, out, age;
		Vec3 last;

		Sinker(LivingEntity e) {
			this.e = e;
			this.last = e.position();
		}
	}

	private static final Map<UUID, Pit> PITS = new HashMap<>();
	private static final Map<UUID, Sinker> SINKERS = new HashMap<>();
	private static final ResourceLocation SINKING = id("sand_sinking");
	private static final int JUMP = 1 << 4, SHIFT = 1 << 5;

	private static boolean quicksand(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 aim = Handhelds.aim(p, AuraConfig.SAND_QUICK_RANGE);
		double y = RootCanvas.surfaceY(level, aim, 1, 8);
		if (Double.isNaN(y)) {
			say(p, "No ground there.");
			return false;
		}
		Vec3 at = new Vec3(aim.x, y, aim.z);
		openPit(p, at);
		sound(level, at, AuraSounds.SAND_BREAK.value(), 1.5f, 0.5f);
		sound(level, at, AuraSounds.WARDEN_DIG.value(), 0.9f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VIPER, 0);
		Casts.used(p, Ability.SAND_BLAST, now, CastMode.SNEAK);
		return true;
	}

	private static void openPit(ServerPlayer p, Vec3 at) {
		boolean dune = Branch.is(p, Branch.DUNE);
		double r = Math.max(1, dune ? AuraConfig.SAND_BRANCH_DUNE_QUICK_RADIUS : AuraConfig.SAND_QUICK_RADIUS);
		int ticks = Math.max(20, dune ? AuraConfig.SAND_BRANCH_DUNE_QUICK_TICKS : AuraConfig.SAND_QUICK_TICKS);
		ServerLevel level = p.serverLevel();
		PITS.put(p.getUUID(), new Pit(level, at, r, ticks));
		// a skin of sand over every block of ground in it, spreading from the middle
		int n = (int) Math.ceil(r);
		BlockPos mid = BlockPos.containing(at);
		for (int x = -n; x <= n; x++) {
			for (int z = -n; z <= n; z++) {
				double cx = mid.getX() + x + 0.5, cz = mid.getZ() + z + 0.5, far = Math.hypot(cx - at.x, cz - at.z);
				if (far > r) continue;
				double top = RootCanvas.surfaceY(level, new Vec3(cx, at.y, cz), 1, 2);
				if (Double.isNaN(top)) continue;
				float high = 0.03f + 0.02f * level.random.nextFloat();
				var d = Props.spawn(level, new Vec3(cx, top, cz), SAND, Props.box(0, -0.04, 0, 0.02f, 0.02f, 0.02f), ticks, 0);
				Props.setLater(d, 1 + (int) far, Props.box(0, 0, 0, 1f, high, 1f), 4);
				Props.setLater(d, ticks - 8, Props.box(0, -0.04, 0, 0.02f, 0.02f, 0.02f), 8);
			}
		}
	}

	private static boolean tickPit(ServerPlayer p, Pit pit) {
		if (pit.left-- <= 0 || p.serverLevel() != pit.level) return true;
		if (pit.left % 2 == 0) {
			// it turns slowly inwards
			double a = pit.left * 0.17, f = (pit.left % 40) / 40.0;
			for (int i = 0; i < 3; i++) {
				double b = a + i * Mth.TWO_PI / 3;
				AuraFx.particles(pit.level, GRAINS, pit.at.x + Math.cos(b) * pit.radius * f, pit.at.y + 0.1, pit.at.z + Math.sin(b) * pit.radius * f, 2, 0.1, 0, 0.1, 0);
			}
		}
		if (pit.left % 25 == 0) sound(pit.level, pit.at, AuraSounds.SAND_STEP.value(), 1.0f, 0.5f);
		for (LivingEntity e : pit.level.getEntitiesOfClass(LivingEntity.class, new AABB(pit.at, pit.at).inflate(pit.radius, 1.2, pit.radius), e -> Handhelds.enemy(p, e))) {
			if (e.position().subtract(pit.at).horizontalDistanceSqr() > pit.radius * pit.radius || !e.onGround() && !SINKERS.containsKey(e.getUUID())) continue;
			Sinker s = SINKERS.computeIfAbsent(e.getUUID(), k -> new Sinker(e));
			if (s.age == 0 && e instanceof ServerPlayer v) v.displayClientMessage(Component.literal("Quicksand! Don't struggle: walk out calmly.").withStyle(ChatFormatting.GOLD), true);
			s.out = 0;
			// once a second up to the neck it hurts
			if (s.sunk >= 1 && pit.left % 20 == 0) {
				HitOrigin.mark(e, e.position());
				hurt(p, e, AuraConfig.SAND_QUICK_DAMAGE);
			}
		}
		return false;
	}

	/** The movement keys a player holds changed (they come with every change): in quicksand each new one is panic. */
	public static void keys(ServerPlayer p, int mask) {
		Sinker s = SINKERS.isEmpty() ? null : SINKERS.get(p.getUUID());
		if (s == null) return;
		int pressed = mask & ~s.keys & ~SHIFT;
		s.keys = mask;
		if (pressed == 0) return;
		// the first step out of standing still is no panic
		boolean firstStep = s.calm > 10 && (pressed & JUMP) == 0;
		s.calm = 0;
		if (firstStep) return;
		s.sunk = Math.min(1, s.sunk + ((pressed & JUMP) != 0 ? AuraConfig.SAND_QUICK_JUMP : AuraConfig.SAND_QUICK_STRUGGLE));
		AuraFx.particles(p.serverLevel(), GRAINS, p.getX(), p.getY() + 0.3, p.getZ(), 8, 0.35, 0.1, 0.35, 0.08);
		sound(p.serverLevel(), p.position(), AuraSounds.SAND_HIT.value(), 0.9f, 0.7f);
	}

	/** One tick for somebody in a pit; true = they are out of it. */
	private static boolean tickSinker(Sinker s) {
		LivingEntity e = s.e;
		s.age++;
		if (!e.isAlive() || e.isRemoved() || ++s.out > 3) return true;
		s.calm++;
		boolean moving = e.position().subtract(s.last).horizontalDistanceSqr() > 1.0e-5;
		s.last = e.position();
		// calm: a while without a new key, on the move and not running. Mobs don't know the trick
		boolean calmly = e instanceof ServerPlayer && s.calm > 10 && moving && !e.isSprinting();
		s.sunk = Mth.clamp(s.sunk + (calmly ? -AuraConfig.SAND_QUICK_CALM : AuraConfig.SAND_QUICK_SINK * (e instanceof ServerPlayer ? 1 : 2)), 0, 1);
		double least = AuraConfig.SAND_QUICK_SLOW_MIN, most = Math.min(0.95, AuraConfig.SAND_QUICK_SLOW_MAX);
		// in steps, so that the attribute isn't sent every tick
		double slow = Math.round(Mth.lerp(s.sunk, least, Math.max(least, most)) * 20) / 20.0;
		if (TimeScale.isBoss(e)) slow *= 0.5;
		modifier(e, Attributes.MOVEMENT_SPEED, SINKING, -slow);
		modifier(e, Attributes.JUMP_STRENGTH, SINKING, -1);
		heap(s);
		return false;
	}

	/** The sand round them rises as they go down. */
	private static void heap(Sinker s) {
		LivingEntity e = s.e;
		ServerLevel level = (ServerLevel) e.level();
		float w = Math.max(0.6f, e.getBbWidth());
		if (s.heap.isEmpty()) for (int i = 0; i < 2; i++) s.heap.add(Props.spawn(level, e.position(), SAND, Props.box(0, 0, 0, w, 0.02f, w), -1, 2));
		for (int i = 0; i < 2; i++) {
			var d = s.heap.get(i);
			Props.move(d, e.position());
			if (s.age % 5 != 1) continue;
			float high = (float) (e.getBbHeight() * 0.72 * s.sunk * (i == 0 ? 1 : 0.55)) + 0.04f, size = w * (i == 0 ? 1.35f : 1.9f);
			Props.set(d, Props.box(0, -0.02, 0, size, high, size), 5);
		}
	}

	private static void freed(Sinker s) {
		for (Display.BlockDisplay d : s.heap) Props.remove(d);
		modifier(s.e, Attributes.MOVEMENT_SPEED, SINKING, 0);
		modifier(s.e, Attributes.JUMP_STRENGTH, SINKING, 0);
	}

	// ---------------------------------------------------------------
	// Glass Spear (hold Sand Blast)
	// ---------------------------------------------------------------

	private static final class Shot {
		final UUID owner;
		final ServerLevel level;
		final Display.BlockDisplay d;
		Vec3 at, vel;
		double flown;
		int age;

		Shot(UUID owner, ServerLevel level, Display.BlockDisplay d, Vec3 at, Vec3 vel) {
			this.owner = owner;
			this.level = level;
			this.d = d;
			this.at = at;
			this.vel = vel;
		}
	}

	private static final List<Shot> SHOTS = new ArrayList<>();
	private static final float SPEAR_SCALE = 0.75f;

	private static boolean spear(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6)).add(0, -0.15, 0);
		Vec3 to = Handhelds.aim(p, AuraConfig.SAND_SPEAR_RANGE).subtract(from);
		Vec3 vel = (to.lengthSqr() < 0.01 ? p.getLookAngle() : to.normalize()).scale(Math.max(0.3, AuraConfig.SAND_SPEAR_SPEED));
		var d = Props.spawn(level, from, SPEAR, lying(vel), -1, 1);
		Props.glow(d);
		SHOTS.add(new Shot(p.getUUID(), level, d, from, vel));
		AuraFx.particles(level, ParticleTypes.FLAME, from.x, from.y, from.z, 14, 0.15, 0.15, 0.15, 0.04);
		AuraFx.particles(level, GRAINS, from.x, from.y, from.z, 16, 0.2, 0.2, 0.2, 0.05);
		sound(level, from, AuraSounds.FIRECHARGE_USE.value(), 0.7f, 1.4f);
		sound(level, from, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 1.2f, 1.5f);
		sound(level, from, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.9f, 1.3f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ICE_SPIKE, 0);
		Casts.used(p, Ability.SAND_BLAST, now, CastMode.CHARGED);
		return true;
	}

	/** The spear's model stands upright, tip up, its middle at (0.5, 0.5, 0.5): laid along the way it flies. */
	private static com.mojang.math.Transformation lying(Vec3 way) {
		Vec3 n = way.normalize();
		return Props.cube(new Vector3f(), SPEAR_SCALE, new Quaternionf().rotationTo(0f, 1f, 0f, (float) n.x, (float) n.y, (float) n.z));
	}

	/** One tick of flight; true = gone. */
	private static boolean tickShot(MinecraftServer server, Shot s) {
		ServerPlayer p = Handhelds.player(server, s.owner);
		if (p == null || p.serverLevel() != s.level || s.age++ > 100) return true;
		Vec3 next = s.at.add(s.vel);
		HitResult wall = s.level.clip(new ClipContext(s.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
		var met = ProjectileUtil.getEntityHitResult(s.level, p, s.at, end, new AABB(s.at, end).inflate(1), e -> Handhelds.enemy(p, e), 0.4f);
		if (met != null && met.getEntity() instanceof LivingEntity e) {
			pierce(p, s, e);
			return true;
		}
		if (wall.getType() != HitResult.Type.MISS) {
			shatter(p, s, end, null, AuraConfig.SAND_SPEAR_DAMAGE);
			return true;
		}
		s.at = next;
		s.flown += s.vel.length();
		s.vel = s.vel.add(0, -0.012, 0);
		Props.move(s.d, s.at);
		Props.set(s.d, lying(s.vel), 1);
		AuraFx.particles(s.level, AuraFx.dust(0xBFF3EC, 0.8f), s.at.x, s.at.y, s.at.z, 2, 0.05, 0.05, 0.05, 0);
		return s.flown > AuraConfig.SAND_SPEAR_RANGE;
	}

	/** Whose Tomb the spear hitting right now has just broken. */
	private static LivingEntity broken;

	/** Chains.Effect.SHATTER: this very hit breaks a Tomb. */
	static boolean shatters(LivingEntity e) {
		return broken == e;
	}

	private static void pierce(ServerPlayer p, Shot s, LivingEntity e) {
		float damage = AuraConfig.SAND_SPEAR_DAMAGE * (Branch.is(p, Branch.GLASS) ? (float) AuraConfig.SAND_BRANCH_GLASS_SPEAR : 1);
		// a Tomb is what it is made for: it breaks open first, so nothing of the hit is held back (the bonus is the chain's)
		Grave g = GRAVES.remove(e.getUUID());
		if (g != null) {
			opened(g);
			e.invulnerableTime = 0;
			broken = e;
			sound(s.level, e.position(), AuraSounds.GLASS_BREAK.value(), 1.6f, 0.6f);
		}
		HitOrigin.flying(e, s.vel);
		hurt(p, e, damage);
		broken = null;
		push(e, s.vel, 0.4, 0.15);
		shatter(p, s, AuraFx.chest(e), e, damage);
	}

	private static void shatter(ServerPlayer p, Shot s, Vec3 at, LivingEntity hit, float damage) {
		AuraFx.particles(s.level, SHARDS, at.x, at.y, at.z, 40, 0.25, 0.25, 0.25, 0.25);
		AuraFx.particles(s.level, ParticleTypes.END_ROD, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.08);
		sound(s.level, at, AuraSounds.GLASS_BREAK.value(), 1.3f, 1.1f);
		if (!Branch.is(p, Branch.GLASS)) return;
		for (LivingEntity e : Handhelds.enemies(p, s.level, at, AuraConfig.SAND_BRANCH_GLASS_RADIUS)) {
			if (e == hit) continue;
			hurt(p, e, (float) (damage * AuraConfig.SAND_BRANCH_GLASS_SPLINTERS));
			AuraFx.line(s.level, at, AuraFx.chest(e), AuraFx.dust(0xBFF3EC, 1.0f), 10);
		}
	}

	// ---------------------------------------------------------------
	// Sand Wall
	// ---------------------------------------------------------------

	private static final double THICK = 0.7;

	private static final class Wall {
		final ServerLevel level;
		final Vec3 base, fwd, right;
		final double height, half;
		final RootCanvas canvas;
		/** What is still standing, the lowest blocks first. */
		final List<Display.BlockDisplay> bricks = new ArrayList<>();
		final List<Interaction> boxes = new ArrayList<>();
		final int size;
		int age, hits;

		Wall(ServerLevel level, Vec3 base, Vec3 fwd, int width, int height) {
			this.level = level;
			this.base = base;
			this.fwd = fwd;
			this.right = new Vec3(-fwd.z, 0, fwd.x);
			this.height = height;
			this.half = width / 2.0;
			this.size = width * height;
			this.canvas = new RootCanvas(level, BlockPos.containing(base).above(1));
		}
	}

	private static final Map<UUID, Wall> WALLS = new HashMap<>();

	static boolean wall(ServerPlayer p, long now, CastMode mode) {
		if (surfaced(p)) return true;
		if (!AuraAbilities.checkCooldown(p, Ability.SAND_WALL, AuraConfig.SAND_WALL_COOLDOWN_TICKS, now)) return false;
		if (mode == CastMode.SNEAK) return tomb(p, now);
		if (mode == CastMode.CHARGED) return dune(p, now);
		ServerLevel level = p.serverLevel();
		Vec3 fwd = flatLook(p), at = p.position().add(fwd.scale(2.2));
		double y = RootCanvas.surfaceY(level, at, 2, 5);
		if (Double.isNaN(y)) {
			say(p, "No ground there.");
			return false;
		}
		Wall old = WALLS.remove(p.getUUID());
		if (old != null) fall(old);
		int width = Math.max(1, AuraConfig.SAND_WALL_WIDTH), rows = Math.max(1, AuraConfig.SAND_WALL_HEIGHT);
		Wall w = new Wall(level, new Vec3(at.x, y, at.z), fwd, width, rows);
		WALLS.put(p.getUUID(), w);
		Quaternionf turn = new Quaternionf().rotateY(-p.getYRot() * Mth.DEG_TO_RAD);
		var random = level.random;
		double[] ground = new double[width];
		for (int col = 0; col < width; col++) {
			Vec3 foot = w.base.add(w.right.scale(col - (width - 1) / 2.0));
			double under = RootCanvas.surfaceY(level, foot, 2, 4);
			ground[col] = Double.isNaN(under) ? y : under;
			w.boxes.add(w.canvas.hitbox(new Vec3(foot.x, ground[col], foot.z), 1.0f, rows));
		}
		for (int row = 0; row < rows; row++) {
			for (int col = 0; col < width; col++) {
				double x = col - (width - 1) / 2.0;
				Vec3 foot = w.base.add(w.right.scale(x));
				boolean top = row == rows - 1;
				float high = top ? 0.65f + random.nextFloat() * 0.5f : 1.03f;
				Vec3 c = new Vec3(foot.x, ground[col] + row + high / 2, foot.z);
				var d = w.canvas.piece(row == 0 || random.nextInt(4) == 0 ? STONE : SAND, new Vec3(c.x, ground[col] - 1, c.z));
				Vector3f size = new Vector3f(1.03f, high, (float) THICK + 0.25f - 0.13f * row);
				RootCanvas.cube(d, new Vec3(c.x, ground[col] - 0.7, c.z), turn, new Vector3f(size.x, 0.05f, size.z), 0);
				AuraFx.later(level.getServer(), 1 + (int) Math.abs(x) + row, () -> {
					if (!d.isRemoved()) RootCanvas.cube(d, c, turn, size, 4);
				});
				w.bricks.add(d);
			}
		}
		AuraFx.particles(level, PLUME, at.x, y + 0.1, at.z, 50, Math.abs(w.right.x) * w.half * 0.6 + 0.2, 0.1, Math.abs(w.right.z) * w.half * 0.6 + 0.2, 0.1);
		sound(level, w.base, AuraSounds.SAND_PLACE.value(), 1.5f, 0.6f);
		sound(level, w.base, AuraSounds.WARDEN_DIG.value(), 0.8f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_WINTERS_GATE, 0);
		Casts.used(p, Ability.SAND_WALL, now, CastMode.TAP);
		return true;
	}

	/** Somebody hit one of the wall's hitboxes; true if it was a wall's. */
	public static boolean onHitbox(ServerPlayer attacker, Entity box) {
		for (Map.Entry<UUID, Wall> e : new ArrayList<>(WALLS.entrySet())) {
			Wall w = e.getValue();
			if (!(box instanceof Interaction hit) || !w.boxes.contains(hit)) continue;
			ServerPlayer owner = attacker == null || attacker.getServer() == null ? null : Handhelds.player(attacker.getServer(), e.getKey());
			// its own maker and their friends don't break it
			if (owner != null && (owner == attacker || !Handhelds.enemy(owner, attacker))) return true;
			struck(w, hit.position().add(0, 1, 0));
			return true;
		}
		return false;
	}

	/** One hit: part of it falls to sand, from the top down. */
	private static void struck(Wall w, Vec3 at) {
		w.hits++;
		int stay = (int) Math.ceil(w.size * (1 - (double) w.hits / Math.max(1, AuraConfig.SAND_WALL_HITS)));
		while (w.bricks.size() > Math.max(0, stay)) w.canvas.remove(w.bricks.remove(w.bricks.size() - 1));
		AuraFx.particles(w.level, GRAINS, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.1);
		sound(w.level, at, AuraSounds.SAND_BREAK.value(), 1.1f, 0.9f);
	}

	private static void fall(Wall w) {
		w.canvas.discardAll();
		Vec3 mid = w.base.add(0, w.height / 2, 0);
		AuraFx.particles(w.level, GRAINS, mid.x, mid.y, mid.z, 80, Math.abs(w.right.x) * w.half * 0.6 + 0.2, w.height / 4, Math.abs(w.right.z) * w.half * 0.6 + 0.2, 0.08);
		sound(w.level, mid, AuraSounds.SAND_BREAK.value(), 1.4f, 0.5f);
	}

	private static boolean tickWall(ServerPlayer p, Wall w) {
		if (++w.age > AuraConfig.SAND_WALL_TICKS || p.serverLevel() != w.level || w.hits >= Math.max(1, AuraConfig.SAND_WALL_HITS)) return true;
		Vec3 mid = w.base.add(0, w.height / 2, 0);
		AABB area = new AABB(mid, mid).inflate(w.half + 2, w.height / 2 + 1, w.half + 2);
		for (Projectile shot : w.level.getEntitiesOfClass(Projectile.class, area, s -> s.getOwner() == null || Handhelds.enemy(p, s.getOwner()))) {
			Vec3 a = shot.position().subtract(w.base), b = a.add(shot.getDeltaMovement());
			double za = a.dot(w.fwd), zb = b.dot(w.fwd);
			// an arrow already lying or stuck there is no shot
			if (shot.getDeltaMovement().lengthSqr() < 0.01 || Math.abs(a.dot(w.right)) > w.half + 0.3 || Math.min(Math.abs(za), Math.abs(zb)) > THICK && za * zb > 0) continue;
			struck(w, shot.position());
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
			e.setDeltaMovement(w.fwd.scale(side * 0.1).add(0, Math.min(0, e.getDeltaMovement().y), 0));
			e.hurtMarked = true;
			// mobs claw their way through it
			if (e instanceof Mob && (w.age + e.getId()) % 30 == 0) struck(w, AuraFx.chest(e));
		}
		return false;
	}

	// ---------------------------------------------------------------
	// Tomb (sneak + Sand Wall)
	// ---------------------------------------------------------------

	private static final class Grave {
		final LivingEntity e;
		final ServerLevel level;
		final Vec3 at;
		final Display.BlockDisplay hand;
		int left;

		Grave(LivingEntity e, ServerLevel level, Vec3 at, Display.BlockDisplay hand, int left) {
			this.e = e;
			this.level = level;
			this.at = at;
			this.hand = hand;
			this.left = left;
		}
	}

	private static final Map<UUID, Grave> GRAVES = new HashMap<>();
	private static final ResourceLocation TOMB = id("sand_tomb");

	public static boolean entombed(Entity e) {
		return !GRAVES.isEmpty() && GRAVES.containsKey(e.getUUID());
	}

	private static LivingEntity aimed(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
		Vec3 to = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		var hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, to, new AABB(eye, to).inflate(1), e -> Handhelds.enemy(p, e), 0.6f);
		return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
	}

	private static boolean tomb(ServerPlayer p, long now) {
		LivingEntity e = aimed(p, Math.max(2, AuraConfig.SAND_TOMB_RANGE));
		if (e == null) {
			say(p, "No enemy in your sights (" + Math.round(AuraConfig.SAND_TOMB_RANGE) + " blocks).");
			return false;
		}
		ServerLevel level = p.serverLevel();
		double y = RootCanvas.surfaceY(level, e.position(), 1, 4);
		if (Double.isNaN(y)) {
			say(p, "They are too far off the ground.");
			return false;
		}
		if (entombed(e)) return false;
		entomb(p, e, new Vec3(e.getX(), y, e.getZ()));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_GRASP, 0);
		Casts.used(p, Ability.SAND_WALL, now, CastMode.SNEAK);
		return true;
	}

	private static void entomb(ServerPlayer p, LivingEntity e, Vec3 at) {
		ServerLevel level = p.serverLevel();
		boolean dune = Branch.is(p, Branch.DUNE);
		int ticks = TimeScale.isBoss(e) ? AuraConfig.SAND_TOMB_BOSS_TICKS
				: e instanceof ServerPlayer ? dune ? AuraConfig.SAND_BRANCH_DUNE_TOMB_PLAYER_TICKS : AuraConfig.SAND_TOMB_PLAYER_TICKS
				: dune ? AuraConfig.SAND_BRANCH_DUNE_TOMB_TICKS : AuraConfig.SAND_TOMB_TICKS;
		if (ticks <= 0) return;
		e.stopRiding();
		if (e instanceof ServerPlayer v) {
			v.connection.teleport(at.x, at.y, at.z, v.getYRot(), v.getXRot());
			Stun.stun(v, ticks);
			v.displayClientMessage(Component.literal("Entombed: you take less damage until the sand lets go.").withStyle(ChatFormatting.GOLD), true);
		} else e.teleportTo(at.x, at.y, at.z);
		e.setDeltaMovement(Vec3.ZERO);
		e.hurtMarked = true;
		// the palm behind them, the fingers closing over them, towards whoever cast it
		float scale = Math.max(1.4f, Math.max(e.getBbHeight() * 0.95f, e.getBbWidth() * 2.2f));
		Vec3 to = p.position().subtract(at);
		Quaternionf turn = new Quaternionf().rotateY((float) (Math.atan2(to.x, to.z) + Math.PI));
		var hand = Props.spawn(level, at, HAND, hand(turn, scale, -1.4f * scale), -1, 1);
		Props.setLater(hand, 1, hand(turn, scale, 0), 5);
		GRAVES.put(e.getUUID(), new Grave(e, level, at, hand, ticks));
		modifier(e, Attributes.MOVEMENT_SPEED, TOMB, -1);
		modifier(e, Attributes.JUMP_STRENGTH, TOMB, -1);
		burst(level, at, 60, 0.7);
		sound(level, at, AuraSounds.SAND_BREAK.value(), 1.5f, 0.5f);
		sound(level, at, AuraSounds.WARDEN_DIG.value(), 1.0f, 0.8f);
	}

	/** The hand's model stands on y = 0 with its middle at (0.5, 0, 0.5). */
	private static com.mojang.math.Transformation hand(Quaternionf turn, float scale, float y) {
		Vector3f t = turn.transform(new Vector3f(-0.5f * scale, 0, -0.5f * scale)).add(0, y, 0);
		return new com.mojang.math.Transformation(t, new Quaternionf(turn), new Vector3f(scale), null);
	}

	/** One tick; true = it lets go. */
	private static boolean tickGrave(Grave g) {
		LivingEntity e = g.e;
		if (g.left-- <= 0 || !e.isAlive() || e.isRemoved() || e.level() != g.level || e.distanceToSqr(g.at) > 9) return true;
		// a stun somebody took off them (Purify) takes the sand along
		if (e instanceof ServerPlayer v && !Stun.isStunned(v) && g.left > 1) return true;
		if (e instanceof Mob mob) {
			mob.setTarget(null);
			if (e.position().subtract(g.at).horizontalDistanceSqr() > 0.0025) e.setPos(g.at.x, e.getY(), g.at.z);
			e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
		}
		if (g.left % 4 == 0) AuraFx.particles(g.level, FALLING, g.at.x, g.at.y + e.getBbHeight(), g.at.z, 4, 0.5, 0.2, 0.5, 0);
		return false;
	}

	private static void opened(Grave g) {
		modifier(g.e, Attributes.MOVEMENT_SPEED, TOMB, 0);
		modifier(g.e, Attributes.JUMP_STRENGTH, TOMB, 0);
		// broken open early: they are free now
		if (g.left > 0 && g.e instanceof ServerPlayer v) Stun.purify(v);
		Props.remove(g.hand);
		burst(g.level, g.at.add(0, 0.8, 0), 60, 0.6);
		sound(g.level, g.at, AuraSounds.SAND_BREAK.value(), 1.3f, 0.7f);
	}

	// ---------------------------------------------------------------
	// Dune Wave (hold Sand Wall)
	// ---------------------------------------------------------------

	private static final class Dune {
		final ServerLevel level;
		final Vec3 fwd, right;
		final Map<LivingEntity, Double> carried = new HashMap<>();
		final Set<UUID> hit = new HashSet<>();
		Vec3 at;
		double rolled, row = -1;

		Dune(ServerLevel level, Vec3 at, Vec3 fwd) {
			this.level = level;
			this.at = at;
			this.fwd = fwd;
			this.right = new Vec3(-fwd.z, 0, fwd.x);
		}
	}

	private static final Map<UUID, Dune> DUNES = new HashMap<>();

	private static boolean dune(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 fwd = flatLook(p), at = p.position().add(fwd.scale(1.2));
		double y = RootCanvas.surfaceY(level, at, 2, 4);
		if (Double.isNaN(y)) {
			say(p, "No ground there.");
			return false;
		}
		DUNES.put(p.getUUID(), new Dune(level, new Vec3(at.x, y, at.z), fwd));
		sound(level, at, AuraSounds.SAND_BREAK.value(), 1.6f, 0.5f);
		sound(level, at, AuraSounds.MACE_SMASH_GROUND.value(), 0.9f, 0.6f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 4);
		Casts.used(p, Ability.SAND_WALL, now, CastMode.CHARGED);
		return true;
	}

	/** One tick of the wave; true = it has run out. */
	private static boolean tickDune(ServerPlayer p, Dune w) {
		if (p.serverLevel() != w.level) return true;
		double speed = Math.max(0.1, AuraConfig.SAND_DUNE_SPEED), half = Math.max(1, AuraConfig.SAND_DUNE_WIDTH) / 2;
		w.rolled += speed;
		if (w.rolled > AuraConfig.SAND_DUNE_RANGE) return true;
		Vec3 next = w.at.add(w.fwd.scale(speed));
		double y = RootCanvas.surfaceY(w.level, new Vec3(next.x, w.at.y, next.z), 2, 5);
		// a wall or a cliff
		if (Double.isNaN(y) || y - w.at.y > 1.6) return true;
		w.at = new Vec3(next.x, y, next.z);
		// a row of sand heaves up at every block of the way and drops back behind it
		if (Math.floor(w.rolled) > w.row) {
			w.row = Math.floor(w.rolled);
			for (double x = -half + 0.5; x <= half - 0.4; x++) {
				Vec3 c = w.at.add(w.right.scale(x));
				double top = RootCanvas.surfaceY(w.level, new Vec3(c.x, w.at.y, c.z), 2, 4);
				if (Double.isNaN(top)) continue;
				// highest in the middle
				float high = (float) (1.7 - 0.9 * (x / half) * (x / half)) + 0.2f * w.level.random.nextFloat();
				float yaw = -p.getYRot() * Mth.DEG_TO_RAD;
				var d = Props.spawn(w.level, new Vec3(c.x, top, c.z), SAND, Props.box(0, -0.1, 0, 1f, 0.05f, 1f), 12, 0);
				Props.setLater(d, 1, Props.box(0, -0.05, 0, 1.04f, high, 1.04f), 3);
				Props.setLater(d, 5, Props.box(0, -0.1, 0, 1f, 0.05f, 1f), 6);
				AuraFx.particles(w.level, GRAINS, c.x, top + high, c.z, 5, 0.3, 0.1, 0.3, 0.08);
			}
			sound(w.level, w.at, AuraSounds.SAND_STEP.value(), 1.5f, 0.5f);
		}
		AABB area = new AABB(w.at, w.at).inflate(half + 1, 2.5, half + 1);
		for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, area, e -> Handhelds.enemy(p, e))) {
			Vec3 l = e.position().subtract(w.at);
			if (w.hit.contains(e.getUUID()) || Math.abs(l.dot(w.right)) > half + e.getBbWidth() / 2 || Math.abs(l.dot(w.fwd)) > 1 + e.getBbWidth() / 2 || l.y > 2) continue;
			w.hit.add(e.getUUID());
			HitOrigin.mark(e, w.at.subtract(w.fwd));
			hurt(p, e, AuraConfig.SAND_DUNE_DAMAGE);
			if (e.isAlive() && !TimeScale.isBoss(e) && !entombed(e) && e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 1) {
				e.stopRiding();
				w.carried.put(e, l.dot(w.right));
			}
		}
		for (Iterator<Map.Entry<LivingEntity, Double>> it = w.carried.entrySet().iterator(); it.hasNext(); ) {
			var c = it.next();
			LivingEntity e = c.getKey();
			Vec3 way = w.at.add(w.right.scale(c.getValue())).add(w.fwd.scale(0.6)).add(0, 0.6, 0).subtract(e.position());
			// stuck behind something, or carried off by something else
			if (!e.isAlive() || e.level() != w.level || way.lengthSqr() > 16) {
				it.remove();
				continue;
			}
			e.setDeltaMovement(way.scale(0.4).add(w.fwd.scale(speed)));
			e.hurtMarked = true;
			e.resetFallDistance();
		}
		return false;
	}

	private static void ebb(Dune w) {
		for (LivingEntity e : w.carried.keySet()) {
			if (e.isAlive() && AuraConfig.SAND_DUNE_SLOW_TICKS > 0) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, AuraConfig.SAND_DUNE_SLOW_TICKS, 1));
		}
		double half = AuraConfig.SAND_DUNE_WIDTH / 2;
		AuraFx.particles(w.level, GRAINS, w.at.x, w.at.y + 0.6, w.at.z, 90, Math.abs(w.right.x) * half * 0.6 + 0.4, 0.4, Math.abs(w.right.z) * half * 0.6 + 0.4, 0.12);
		sound(w.level, w.at, AuraSounds.SAND_BREAK.value(), 1.5f, 0.6f);
	}

	// ---------------------------------------------------------------
	// Sandstorm
	// ---------------------------------------------------------------

	private static final class Storm {
		final boolean unseen;
		final Set<UUID> told = new HashSet<>();
		int age;

		Storm(boolean unseen) {
			this.unseen = unseen;
		}
	}

	private static final Map<UUID, Storm> STORMS = new HashMap<>();

	/** The Ultimate key. */
	static boolean storm(ServerPlayer p, long now) {
		if (STORMS.containsKey(p.getUUID())) return false;
		STORMS.put(p.getUUID(), new Storm(p.hasEffect(MobEffects.INVISIBILITY)));
		AuraFx.telegraph(p, AuraType.SAND.rgb, 4);
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Sandstorm ✦").withStyle(s -> s.withColor(AuraType.SAND.rgb).withBold(true)), 3, 26, 8);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.SANDSTORM));
		sound(p.serverLevel(), p.position(), AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), 1.6f, 0.5f);
		sound(p.serverLevel(), p.position(), AuraSounds.SAND_BREAK.value(), 1.6f, 0.4f);
		ImpactFeel.frame(p, AuraFx.chest(p), Math.max(2, AuraConfig.SAND_STORM_RADIUS), AuraType.SAND.rgb, 170);
		AuraAbilities.markUsed(p, Ability.SANDSTORM, now);
		return true;
	}

	private static boolean tickStorm(ServerPlayer p, Storm s) {
		if (!p.isAlive() || p.isSpectator() || ++s.age > AuraConfig.SAND_STORM_TICKS) return true;
		ServerLevel level = p.serverLevel();
		Vec3 c = p.position();
		// it takes a second to reach its full size
		double r = Math.max(2, AuraConfig.SAND_STORM_RADIUS) * Math.min(1, 0.3 + s.age / 28.0);
		if (!s.unseen && !GOING.containsKey(p.getUUID())) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 30, 0, false, false, false));
		if (s.age % 10 == 1) {
			for (ServerPlayer v : level.players()) {
				double far = v.position().distanceTo(c);
				if (far < r + 1) NetworkHandler.sendFx(v, com.toast.aurapoints.network.FxPacket.SANDSTORM, 22, v == p || !Handhelds.enemy(p, v) ? "own" : "caught");
			}
		}
		for (int i = 0; i < 22; i++) {
			double a = s.age * 0.35 + i * 2.4, far = r * Math.sqrt((i + 0.5) / 22), y = 0.3 + (i * 7 + s.age) % 11 * 0.4;
			AuraFx.particles(level, i % 4 == 0 ? FALLING : GRAINS, c.x + Math.cos(a) * far, c.y + y, c.z + Math.sin(a) * far, 2, 0.5, 0.3, 0.5, 0.02);
			if (i % 3 == 0) AuraFx.particles(level, AuraFx.dust(0xD9B36A, 3.2f), c.x + Math.cos(a) * r, c.y + y, c.z + Math.sin(a) * r, 2, 0.4, 0.5, 0.4, 0);
		}
		if (s.age % 12 == 0) sound(level, c, AuraSounds.BREEZE_IDLE_AIR.value(), 1.8f, 0.5f);
		if (s.age % 7 == 0) sound(level, c, AuraSounds.SAND_HIT.value(), 1.2f, 0.5f);
		if (s.age % 20 != 10) return false;
		for (LivingEntity e : Handhelds.enemies(p, level, AuraFx.chest(p), r)) {
			hurt(p, e, AuraConfig.SAND_STORM_DAMAGE);
			if (e instanceof Mob mob) {
				e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false, true));
			} else e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 45, 0, false, false, true));
		}
		return false;
	}

	private static void calm(ServerPlayer p, Storm s) {
		if (p != null && !s.unseen && !loose(p)) p.removeEffect(MobEffects.INVISIBILITY);
		if (p != null) burst(p.serverLevel(), p.position().add(0, 0.8, 0), 60, 1.5);
	}

	// ---------------------------------------------------------------
	// Damage in and out, passives
	// ---------------------------------------------------------------

	private static final Map<UUID, Long> CRUMBLED = new HashMap<>();
	private static final ResourceLocation DESERT = id("sand_desert_born");

	/** The incoming-damage event: what is left of the hit, -1 = none of it. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount, boolean abilityHit) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		if (loose(victim)) return -1;
		Entity from = source.getEntity();
		// whoever is sand, or lies in a tomb, strikes nobody (what they set off before goes on)
		if (!abilityHit && from != null && source.getDirectEntity() == from && (loose(from) || entombed(from))) return -1;
		if (entombed(victim)) amount *= (float) Mth.clamp(AuraConfig.SAND_TOMB_DAMAGE_TAKEN, 0, 1);
		return amount;
	}

	/** Crumble: a heavy hit takes sand with it, not flesh. */
	public static float crumble(ServerPlayer p, AuraPlayerData data, DamageSource source, float amount) {
		if (amount < AuraConfig.SAND_CRUMBLE_MIN_DAMAGE || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !AuraAbilities.hasAbility(data, Ability.CRUMBLE) || p.getServer() == null) return amount;
		long now = p.getServer().getTickCount();
		Long ready = CRUMBLED.get(p.getUUID());
		if (ready != null && now < ready) return amount;
		// hit immunity swallows this one anyway: don't waste it
		if (p.invulnerableTime > 10) return amount;
		CRUMBLED.put(p.getUUID(), now + Math.max(0, AuraConfig.SAND_CRUMBLE_RECOVER_TICKS));
		burst(p.serverLevel(), p.position().add(0, 0.9, 0), 40, 0.3);
		sound(p.serverLevel(), p.position(), AuraSounds.SAND_BREAK.value(), 1.2f, 1.1f);
		double off = Branch.current(data) == Branch.GLASS ? AuraConfig.SAND_BRANCH_GLASS_CRUMBLE : AuraConfig.SAND_CRUMBLE_REDUCTION;
		return amount * (float) (1 - Mth.clamp(off, 0, 1));
	}

	/** Desert Born: harder hits in the desert, softer ones in the wet. */
	public static float desertBorn(ServerPlayer p, AuraPlayerData data, float amount) {
		if (amount <= 0 || !AuraAbilities.hasAbility(data, Ability.DESERT_BORN)) return amount;
		if (p.isInWaterOrRain()) return amount * (float) (1 - Mth.clamp(AuraConfig.SAND_DESERT_WET_DAMAGE, 0, 1));
		var biome = p.level().getBiome(p.blockPosition());
		return biome.is(Biomes.DESERT) || biome.is(BiomeTags.IS_BADLANDS) ? amount * (float) (1 + Math.max(0, AuraConfig.SAND_DESERT_DAMAGE)) : amount;
	}

	/** Every server tick for every player (so losing the aura takes the speed off again). */
	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		if (now % 5 != 0) return;
		boolean on = AuraAbilities.hasAbility(data, Ability.DESERT_BORN) && !p.isSpectator() && p.level().getBlockState(p.getOnPos()).is(BlockTags.SAND);
		// a jump keeps it
		if (!on && !p.onGround() && AuraAbilities.hasAbility(data, Ability.DESERT_BORN)) return;
		modifier(p, Attributes.MOVEMENT_SPEED, DESERT, on ? AuraConfig.SAND_DESERT_SPEED : 0);
	}

	// ---------------------------------------------------------------
	// Life
	// ---------------------------------------------------------------

	private interface Step<T> {
		boolean over(ServerPlayer p, T what);
	}

	/** Ticks one thing per player; {@code end} gets the player too (null = gone). */
	private static <T> void run(MinecraftServer server, Map<UUID, T> all, Step<T> step, java.util.function.BiConsumer<ServerPlayer, T> end) {
		if (all.isEmpty()) return;
		for (Map.Entry<UUID, T> e : new ArrayList<>(all.entrySet())) {
			// a hit in this very loop may have ended it
			if (all.get(e.getKey()) != e.getValue()) continue;
			ServerPlayer p = Handhelds.player(server, e.getKey());
			boolean over = true;
			try {
				over = p == null || step.over(p, e.getValue());
			} catch (Exception ex) {
				AuraPoints.LOGGER.error("A Sand ability failed", ex);
			}
			if (over && all.remove(e.getKey(), e.getValue())) end.accept(p, e.getValue());
		}
	}

	public static void tickAll(MinecraftServer server) {
		run(server, GOING, Sand::tickGoing, (p, g) -> {
			if (p != null) stop(p, g, true);
			else for (Display.BlockDisplay d : g.mound) Props.remove(d);
		});
		run(server, PITS, Sand::tickPit, (p, pit) -> {
		});
		run(server, WALLS, Sand::tickWall, (p, w) -> fall(w));
		run(server, DUNES, Sand::tickDune, (p, w) -> ebb(w));
		run(server, STORMS, Sand::tickStorm, Sand::calm);
		if (!SHOTS.isEmpty()) {
			for (Shot s : new ArrayList<>(SHOTS)) {
				boolean over = true;
				try {
					over = tickShot(server, s);
				} catch (Exception ex) {
					AuraPoints.LOGGER.error("Glass Spear failed", ex);
				}
				if (!over) continue;
				Props.remove(s.d);
				SHOTS.remove(s);
			}
		}
		for (Sinker s : SINKERS.isEmpty() ? List.<Sinker>of() : new ArrayList<>(SINKERS.values())) {
			if (tickSinker(s) && SINKERS.remove(s.e.getUUID(), s)) freed(s);
		}
		for (Grave g : GRAVES.isEmpty() ? List.<Grave>of() : new ArrayList<>(GRAVES.values())) {
			if (tickGrave(g) && GRAVES.remove(g.e.getUUID(), g)) opened(g);
		}
		if (!BLINDED.isEmpty() && server.getTickCount() % 100 == 0) BLINDED.values().removeIf(t -> t < server.getTickCount());
	}

	public static void forget(ServerPlayer p) {
		UUID id = p.getUUID();
		Going g = GOING.get(id);
		if (g != null) stop(p, g, false);
		PITS.remove(id);
		Wall w = WALLS.remove(id);
		if (w != null) fall(w);
		DUNES.remove(id);
		Storm s = STORMS.remove(id);
		if (s != null) calm(p, s);
		Sinker k = SINKERS.remove(id);
		if (k != null) freed(k);
		Grave v = GRAVES.remove(id);
		if (v != null) opened(v);
		CRUMBLED.remove(id);
		SHOTS.removeIf(shot -> {
			if (!shot.owner.equals(id)) return false;
			Props.remove(shot.d);
			return true;
		});
	}

	/** The server stops: Props clears its own displays. */
	public static void clearAll() {
		for (Wall w : WALLS.values()) w.canvas.discardAll();
		for (Sinker s : SINKERS.values()) {
			modifier(s.e, Attributes.MOVEMENT_SPEED, SINKING, 0);
			modifier(s.e, Attributes.JUMP_STRENGTH, SINKING, 0);
		}
		for (Grave g : GRAVES.values()) {
			modifier(g.e, Attributes.MOVEMENT_SPEED, TOMB, 0);
			modifier(g.e, Attributes.JUMP_STRENGTH, TOMB, 0);
		}
		GOING.clear();
		PITS.clear();
		SINKERS.clear();
		SHOTS.clear();
		WALLS.clear();
		GRAVES.clear();
		DUNES.clear();
		STORMS.clear();
		BLINDED.clear();
		CRUMBLED.clear();
	}

	// ---------------------------------------------------------------
	// Dev tests
	// ---------------------------------------------------------------

	/** DEV: this fake player counts as online from now on (null: nobody). */
	public static void devPlayer(ServerPlayer p) {
		Handhelds.devPlayer = p;
	}

	/** DEV: a pit at a given spot, as if it had been aimed there. */
	public static void devPit(ServerPlayer p, Vec3 at) {
		openPit(p, at);
	}

	public static void devTomb(ServerPlayer p, LivingEntity e) {
		entomb(p, e, e.position());
	}

	/** DEV: how deep somebody has sunk (-1 = not in a pit). */
	public static double devSunk(LivingEntity e) {
		Sinker s = SINKERS.get(e.getUUID());
		return s == null ? -1 : s.sunk;
	}

	/** DEV: what is going on right now. */
	public static String devState(ServerPlayer p) {
		UUID id = p.getUUID();
		return (GOING.containsKey(id) ? GOING.get(id).move + " " : "") + (PITS.containsKey(id) ? "pit " : "") + (WALLS.containsKey(id) ? "wall(" + WALLS.get(id).bricks.size() + ") " : "")
				+ (DUNES.containsKey(id) ? "dune " : "") + (STORMS.containsKey(id) ? "storm " : "") + "spears=" + SHOTS.size() + " tombs=" + GRAVES.size() + " sinking=" + SINKERS.size();
	}
}
