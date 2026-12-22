package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraTags;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What Fate's cards ({@link FateCards}) do to somebody for a while: small, huge, rubber, a statue, tied to someone ... One place
 * for all of it: {@link #begin} starts it, {@link #tick} runs it, {@link #end} takes every trace away again, and
 * {@link #onIncoming} is everything they change about hits. The client hears "state,NAME,ticks,own,other" and draws it
 * (client/FateBodies), and moves its own player where only it can (client/FateMoves).
 */
public final class FateStates {

	private FateStates() {
	}

	/** own = played on yourself (the good side), else thrown at someone. */
	public enum S {
		POCKET, BIG, RUBBER, BUTTER, STATUE, MIRROR, HICCUPS, TREADMILL, FLOAT, GONE, LAG, CUFFED, GLASS, PRIVATE, GOLDEN, MIDAS,
		SPOTLIGHT, FLOORED, UNSEEN, CLOUD, SUN, REVERSE, HORNS, PUFFER, SALMON, BILLED, OBJECTION
	}

	static final class On {
		final S s;
		final ServerPlayer p;
		final LivingEntity v;
		final boolean own;
		final double power;
		/** The other one it is about (tied to, private with). */
		LivingEntity other;
		int left, t;
		/** A count of its own: hits left, ticks of a hop. */
		int n;
		boolean stood;
		final ArrayDeque<Vec3> way = new ArrayDeque<>();

		On(S s, ServerPlayer p, LivingEntity v, boolean own, double power, int left) {
			this.s = s;
			this.p = p;
			this.v = v;
			this.own = own;
			this.power = power;
			this.left = left;
		}
	}

	private static final Map<LivingEntity, EnumMap<S, On>> ON = new HashMap<>();
	/** Reverse: what each player cast last. */
	private static final Map<UUID, Ability> LAST_CAST = new HashMap<>();

	public static void noteUsed(ServerPlayer p, Ability a) {
		if (a != Ability.DRAW && a != Ability.SLEEVE && a != Ability.PICK_A_CARD) LAST_CAST.put(p.getUUID(), a);
	}

	static Ability lastCast(LivingEntity e) {
		return LAST_CAST.get(e.getUUID());
	}

	static On get(Entity e, S s) {
		var all = ON.isEmpty() || !(e instanceof LivingEntity) ? null : ON.get(e);
		return all == null ? null : all.get(s);
	}

	public static boolean has(Entity e, S s) {
		return get(e, s) != null;
	}

	/** Mobs can't pick them as a target: gone, or out of sight (mixin/MobMixin). */
	public static boolean unseen(Player p) {
		return has(p, S.GONE) || has(p, S.UNSEEN);
	}

	/** Can't press an Ability key: whoever a thrown card holds still. */
	public static boolean holds(Player p) {
		On f = get(p, S.FLOORED), s = get(p, S.STATUE), g = get(p, S.GONE);
		return f != null || s != null || g != null;
	}

	private static boolean boss(LivingEntity e) {
		return e.getType().is(AuraTags.BOSSES);
	}

	// ---------------------------------------------------------------
	// Beginning and end
	// ---------------------------------------------------------------

	private static ResourceLocation id(S s) {
		return ResourceLocation.fromNamespaceAndPath("aurapoints", "fate_" + s.name().toLowerCase(java.util.Locale.ROOT));
	}

	private static void mod(LivingEntity e, S s, Holder<Attribute> what, double by, AttributeModifier.Operation how) {
		var a = e.getAttribute(what);
		if (a != null) a.addOrUpdateTransientModifier(new AttributeModifier(id(s), by, how));
	}

	private static final List<Holder<Attribute>> TOUCHED = List.of(Attributes.SCALE, Attributes.MOVEMENT_SPEED, Attributes.ENTITY_INTERACTION_RANGE, Attributes.ARMOR, Attributes.STEP_HEIGHT);

	private static final AttributeModifier.Operation TIMES = AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, PLUS = AttributeModifier.Operation.ADD_VALUE;

	static boolean roots(S s) {
		return s == S.STATUE || s == S.GONE || s == S.FLOORED;
	}

	static On begin(ServerPlayer p, LivingEntity v, S s, int ticks, boolean own, double power) {
		return begin(p, v, s, ticks, own, power, null);
	}

	/** Null = it does nothing to them (a boss can't be held still, moved or resized: they take a hit instead). */
	static On begin(ServerPlayer p, LivingEntity v, S s, int ticks, boolean own, double power, LivingEntity other) {
		if (!own && boss(v) && (roots(s) || s == S.POCKET || s == S.BIG || s == S.RUBBER || s == S.HICCUPS || s == S.TREADMILL || s == S.FLOAT || s == S.LAG || s == S.CUFFED)) {
			FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
			return null;
		}
		// held by something else already
		if (roots(s) && Rooted.isRooted(v) && !has(v, s)) {
			if (!own) FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
			return null;
		}
		end(v, s);
		// one size at a time
		if (s == S.POCKET || s == S.BIG) end(v, s == S.BIG ? S.POCKET : S.BIG);
		On o = new On(s, p, v, own, power, Math.max(1, ticks));
		o.other = other;
		ON.computeIfAbsent(v, k -> new EnumMap<>(S.class)).put(s, o);
		switch (s) {
			case POCKET -> {
				mod(v, s, Attributes.SCALE, -0.65, TIMES);
				if (own) mod(v, s, Attributes.MOVEMENT_SPEED, 0.4, TIMES);
			}
			case BIG -> {
				double want = own ? 0.6 : 0.9, room = FateCards.room((ServerLevel) v.level(), v, v.position(), v.getBbHeight() * (1 + want) + 0.2) - 0.1;
				double by = Math.min(want, room / v.getBbHeight() - 1);
				if (by > 0.05) mod(v, s, Attributes.SCALE, by, TIMES);
				if (own) mod(v, s, Attributes.ENTITY_INTERACTION_RANGE, AuraConfig.FATE_CARD_BIG_REACH, PLUS);
				else mod(v, s, Attributes.MOVEMENT_SPEED, -0.45, TIMES);
			}
			case RUBBER -> {
				if (own) v.addEffect(new MobEffectInstance(MobEffects.JUMP, ticks, 2, true, false, true));
			}
			case GOLDEN -> {
				mod(v, s, Attributes.MOVEMENT_SPEED, -0.35, TIMES);
				mod(v, s, Attributes.ARMOR, -0.3, TIMES);
			}
			case TREADMILL -> {
				if (own) mod(v, s, Attributes.STEP_HEIGHT, 0.5, PLUS);
				else mod(v, s, Attributes.MOVEMENT_SPEED, -0.95, TIMES);
			}
			case FLOAT -> v.addEffect(new MobEffectInstance(MobEffects.LEVITATION, ticks, own ? 3 : 2, true, false, false));
			case SPOTLIGHT -> v.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, true, false, false));
			case UNSEEN -> {
				v.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks, 0, true, false, true));
				forget(v);
			}
			case GONE -> forget(v);
			case HICCUPS -> o.n = 0;
			case HORNS -> o.n = AuraConfig.FATE_CARD_GOAT_HITS;
			case MIDAS -> o.n = AuraConfig.FATE_CARD_MIDAS_NUGGETS;
			case OBJECTION -> o.n = AuraConfig.FATE_CARD_LAWYER_BLOCKS;
			default -> {
			}
		}
		if (roots(s)) {
			Rooted.lock(v, v.onGround() ? v.position() : FateCards.ground((ServerLevel) v.level(), v, v.position()), false);
			if (v instanceof ServerPlayer o2) Stun.breakHolds(o2);
		}
		tell(o);
		return o;
	}

	private static void tell(On o) {
		NetworkHandler.sendFxTracking(o.p, FxPacket.FATE, o.v.getId(), "state," + o.s + "," + o.left + "," + (o.own ? 1 : 0) + "," + (o.other == null ? -1 : o.other.getId()));
		// thrown from far away: whoever it hit must know in any case (their own movement hangs on it)
		if (o.v instanceof ServerPlayer v && v != o.p) NetworkHandler.sendFx(v, FxPacket.FATE, v.getId(), "state," + o.s + "," + o.left + "," + (o.own ? 1 : 0) + "," + (o.other == null ? -1 : o.other.getId()));
	}

	/** Whoever hunts them loses them. */
	private static void forget(LivingEntity v) {
		for (Mob m : v.level().getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(32), m -> m.getTarget() == v)) m.setTarget(null);
	}

	static void end(LivingEntity v, S s) {
		var all = ON.get(v);
		On o = all == null ? null : all.remove(s);
		if (o == null) return;
		if (all.isEmpty()) ON.remove(v);
		for (var what : TOUCHED) {
			var a = v.getAttribute(what);
			if (a != null) a.removeModifier(id(s));
		}
		if (roots(s) && free(v)) Rooted.unlock(v);
		switch (s) {
			case RUBBER -> {
				if (o.own) v.removeEffect(MobEffects.JUMP);
			}
			case FLOAT -> v.removeEffect(MobEffects.LEVITATION);
			case SPOTLIGHT -> v.removeEffect(MobEffects.GLOWING);
			case UNSEEN -> v.removeEffect(MobEffects.INVISIBILITY);
			default -> {
			}
		}
		if (o.left > 0) {
			NetworkHandler.sendFxTracking(o.p, FxPacket.FATE, v.getId(), "state," + s + ",0,0,-1");
			if (v instanceof ServerPlayer q && q != o.p) NetworkHandler.sendFx(q, FxPacket.FATE, v.getId(), "state," + s + ",0,0,-1");
		}
	}

	private static boolean free(LivingEntity v) {
		for (S s : S.values()) if (roots(s) && has(v, s)) return false;
		return true;
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	private static void fx(LivingEntity v, ParticleOptions what, int n, double spread, double speed) {
		if (v.level() instanceof ServerLevel level) AuraFx.particles(level, what, v.getX(), v.getY() + v.getBbHeight() / 2, v.getZ(), n, spread, v.getBbHeight() / 3, spread, speed);
	}

	private static void sound(LivingEntity v, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		if (v.level() instanceof ServerLevel level) Fate.sound(level, v.position(), s, volume, pitch);
	}

	/** How they really move: a player's own movement is only known by its steps. */
	static Vec3 moving(LivingEntity v) {
		return v instanceof ServerPlayer p ? p.getKnownMovement() : v.getDeltaMovement();
	}

	private static void hop(LivingEntity v, double side, double up) {
		Vec3 m = moving(v);
		var r = v.getRandom();
		v.setDeltaMovement(m.x + (r.nextDouble() - 0.5) * 2 * side, up, m.z + (r.nextDouble() - 0.5) * 2 * side);
		v.hurtMarked = true;
	}

	/** Puts them somewhere, look and all. */
	static void go(LivingEntity v, Vec3 to) {
		if (v.isPassenger()) v.stopRiding();
		if (v instanceof ServerPlayer p) p.connection.teleport(to.x, to.y, to.z, p.getYRot(), p.getXRot());
		else v.teleportTo(to.x, to.y, to.z);
		v.fallDistance = 0;
	}

	/** One tick; true = it is over. */
	private static boolean tick(On o) {
		LivingEntity v = o.v;
		if (!v.isAlive() || v.isRemoved() || o.p.isRemoved() && !o.own) return true;
		ServerLevel level = (ServerLevel) v.level();
		o.t++;
		switch (o.s) {
			case RUBBER -> {
				v.fallDistance = 0;
				if (o.own) break;
				if (v.horizontalCollision && o.t % 4 == 0) {
					Vec3 m = v.getDeltaMovement();
					v.setDeltaMovement(-m.x * 1.5, Math.max(0.3, m.y), -m.z * 1.5);
					v.hurtMarked = true;
				}
				if (v.onGround() && o.t % 5 == 0) {
					hop(v, 0.45, 0.6);
					sound(v, AuraSounds.SLIME_JUMP.value(), 1.0f, 1.3f);
					fx(v, ParticleTypes.ITEM_SLIME, 6, 0.3, 0.05);
					FateCards.sting(o.p, v, AuraConfig.FATE_CARD_RUBBER_BOUNCE * o.power);
				}
			}
			case HICCUPS -> {
				if (o.n > 0) o.n--;
				if (o.t % 25 != 12) break;
				o.n = 12;
				hop(v, o.own ? 0 : 0.3, 0.42);
				sound(v, AuraSounds.PLAYER_BURP.value(), 0.9f, 1.7f);
				fx(v, ParticleTypes.BUBBLE_POP, 8, 0.3, 0.02);
			}
			case LAG -> {
				if (!o.own) {
					o.way.addLast(v.position());
					if (o.way.size() > 9) o.way.removeFirst();
					if (o.t % 14 == 0 && o.way.size() > 8) {
						fx(v, ParticleTypes.REVERSE_PORTAL, 10, 0.2, 0.02);
						go(v, o.way.peekFirst());
						o.way.clear();
						sound(v, AuraSounds.FATE_LAG.value(), 1.0f, 1.0f);
					}
				} else if (o.t % 14 == 0) {
					Vec3 m = moving(v).multiply(1, 0, 1);
					if (m.lengthSqr() < 0.006) break;
					Vec3 to = v.position().add(m.normalize().scale(AuraConfig.FATE_CARD_LAG_SKIP));
					Vec3 chest = AuraFx.chest(v), up = new Vec3(0, chest.y - v.getY(), 0);
					if (level.clip(new ClipContext(chest, to.add(up), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v)).getType() != HitResult.Type.MISS
							|| !level.noCollision(v, v.getBoundingBox().move(to.subtract(v.position())))) break;
					fx(v, ParticleTypes.REVERSE_PORTAL, 10, 0.2, 0.02);
					go(v, to);
					v.setDeltaMovement(m.x, 0, m.z);
					v.hurtMarked = true;
					sound(v, AuraSounds.FATE_LAG.value(), 0.8f, 1.0f);
				}
			}
			case MIRROR -> {
				// a mob runs the wrong way: from whoever it wants (a player's own keys are turned round by their client)
				if (o.own || o.t % 5 != 1 || !(v instanceof Mob m) || boss(v)) break;
				LivingEntity from = m.getTarget() != null ? m.getTarget() : o.p;
				Vec3 away = v.position().subtract(from.position()).multiply(1, 0, 1);
				if (away.lengthSqr() < 0.01) break;
				Vec3 to = v.position().add(away.normalize().scale(6));
				m.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
			}
			case CUFFED -> {
				if (o.other == null || !o.other.isAlive() || o.other.isRemoved() || o.other.level() != level) return true;
				Vec3 way = o.other.position().subtract(v.position());
				double far = way.length();
				if (far > 24) return true;
				if (far > AuraConfig.FATE_CARD_CUFFS_LENGTH && o.t % 3 == 0) {
					Vec3 pull = way.normalize().scale(Math.min(0.6, (far - AuraConfig.FATE_CARD_CUFFS_LENGTH) * 0.2 + 0.12));
					// a friend is not dragged about by you, and you not by them
					if (!o.own) tug(v, pull);
					if (!o.own || !(o.other instanceof Player)) tug(o.other, pull.scale(-1));
					if (o.t % 9 == 0) sound(v, AuraSounds.CHAIN_PLACE.value(), 0.7f, 1.2f);
				}
			}
			case FLOAT -> {
				v.fallDistance = 0;
				if (o.t % 5 == 0) music(level, v, o.t / 5);
				if (!v.isShiftKeyDown()) o.stood = true;
				else if (o.own && o.stood) return true;
			}
			case CLOUD -> {
				if (o.t % 4 == 0) AuraFx.particles(level, ParticleTypes.FALLING_WATER, v.getX(), v.getY() + v.getBbHeight() + 1.1, v.getZ(), 4, 0.45, 0.05, 0.45, 0);
				if (o.t % 30 != 0) break;
				Vec3 top = v.position().add(0, v.getBbHeight() + 1.2, 0);
				AuraFx.line(level, top, AuraFx.chest(v), ParticleTypes.ELECTRIC_SPARK, 14);
				FateCards.sting(o.p, v, AuraConfig.FATE_CARD_CLOUD_ZAP * o.power);
				sound(v, AuraSounds.TRIDENT_THUNDER.value(), 0.35f, 1.9f);
			}
			case SUN -> {
				if (o.t % 20 != 0) break;
				for (LivingEntity e : friends(v, 3)) {
					e.heal((float) (AuraConfig.FATE_CARD_SUN_HEAL * o.power));
					fx(e, ParticleTypes.HEART, 1, 0.3, 0);
				}
				sound(v, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.6f, 1.6f);
			}
			case PUFFER -> {
				if (o.t % 10 != 0) break;
				sound(v, AuraSounds.PUFFER_FISH_FLOP.value(), 1.0f, 1.0f);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(1.8, 0.5, 1.8), e -> e == v || Handhelds.enemy(o.p, e))) {
					FateCards.sting(o.p, e, AuraConfig.FATE_CARD_FISH_DAMAGE * o.power);
					if (e != o.p) e.addEffect(new MobEffectInstance(MobEffects.POISON, 50, 0));
				}
			}
			case SALMON -> {
				if (o.t % 10 != 0) break;
				sound(v, AuraSounds.GENERIC_EAT.value(), 0.7f, 1.1f);
				for (LivingEntity e : friends(v, 3)) {
					e.heal((float) (AuraConfig.FATE_CARD_SALMON_HEAL * o.power));
					if (e instanceof Player q) q.getFoodData().eat(1, 0.3f);
				}
			}
			case SPOTLIGHT, GLASS, PRIVATE -> {
				if (o.t % 10 == 0) fx(v, o.s == S.GLASS ? ParticleTypes.WAX_OFF : o.s == S.PRIVATE ? AuraFx.dust(0xC23240, 1.0f) : ParticleTypes.END_ROD, 2, 0.4, 0.01);
			}
			default -> {
			}
		}
		if (--o.left > 0) return false;
		over(o, level);
		return true;
	}

	private static void tug(LivingEntity e, Vec3 by) {
		if (boss(e)) return;
		e.setDeltaMovement(moving(e).add(by.x, Math.max(0, by.y) + 0.05, by.z));
		e.hurtMarked = true;
	}

	/** It ran out by itself (not broken off): what comes at the very end. */
	private static void over(On o, ServerLevel level) {
		LivingEntity v = o.v;
		switch (o.s) {
			case GONE -> {
				end(v, S.GONE);
				Fate.sound(level, v.position(), AuraSounds.CHORUS_FRUIT_TELEPORT.value(), 1.0f, 1.2f);
				fx(v, ParticleTypes.POOF, 16, 0.3, 0.03);
				FateCards.souvenir(o.p, v, o.own, o.power);
			}
			case FLOAT -> {
				if (o.own) v.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, false));
				else FateCards.fallFrom(o.p, v, o.power);
			}
			case STATUE -> {
				AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), v.getX(), v.getY() + v.getBbHeight() / 2, v.getZ(), 40, 0.3, v.getBbHeight() / 3, 0.3, 0.1);
				Fate.sound(level, v.position(), AuraSounds.STONE_BREAK.value(), 1.0f, 0.8f);
			}
			default -> {
			}
		}
	}

	private static final int[] LIFT = {9, 13, 16, 13, 18, 16, 13, 16, 8, 11, 15, 11, 18, 15, 11, 15};

	private static void music(ServerLevel level, LivingEntity v, int i) {
		int n = LIFT[Math.floorMod(i, LIFT.length)];
		// a bar of 20 ticks at a time, two of them taking turns
		if (i % 4 == 1) Fate.sound(level, v.position(), (i % 8 == 1 ? AuraSounds.FATE_LIFT_A : AuraSounds.FATE_LIFT_B).value(), 1.0f, 1.0f);
		AuraFx.particles(level, ParticleTypes.NOTE, v.getX(), v.getY() + v.getBbHeight() + 0.4, v.getZ(), 0, n / 24.0, 0, 0, 1);
	}

	/** They and their friends within {@code r}. */
	static List<LivingEntity> friends(LivingEntity v, double r) {
		List<LivingEntity> out = new ArrayList<>();
		out.add(v);
		if (v instanceof ServerPlayer p) for (Player q : p.level().players()) if (q != p && q.isAlive() && q.distanceToSqr(p) <= r * r && Light.friend(p, q)) out.add(q);
		return out;
	}

	static void tickAll() {
		if (ON.isEmpty()) return;
		List<On> all = new ArrayList<>();
		for (var m : ON.values()) all.addAll(m.values());
		for (On o : all) if (get(o.v, o.s) == o && tick(o) && get(o.v, o.s) == o) end(o.v, o.s);
	}

	// ---------------------------------------------------------------
	// Hits
	// ---------------------------------------------------------------

	/** A hit one of these made: it changes nothing any more (or two mirrors would never stop). */
	private static boolean nested;

	/** Damage as it is: no bonus against mobs, no waiting for the last hit's red flash. */
	private static void raw(LivingEntity from, LivingEntity v, float amount) {
		if (amount <= 0 || !v.isAlive()) return;
		nested = true;
		try {
			v.invulnerableTime = 0;
			v.hurt(from instanceof Player p ? p.damageSources().playerAttack(p) : from.damageSources().mobAttack(from), amount);
		} finally {
			nested = false;
		}
	}

	private static float factor(LivingEntity victim, float mob, float player) {
		return victim instanceof Player ? player : mob;
	}

	/** AuraPoints.onIncomingDamage: what is left of the hit, negative = no hit at all. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount, boolean ability) {
		if (nested || amount <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		amount = FateRules.onIncoming(victim, source, amount);
		if (!(amount <= 0 || ON.isEmpty() && FateHouse.none() && FateGuests.none())) {
			amount = changed(victim, source, amount, ability);
		}
		return amount;
	}

	private static float changed(LivingEntity victim, DamageSource source, float amount, boolean ability) {
		On o;
		if (has(victim, S.GONE)) return -1;
		if ((o = get(victim, S.STATUE)) != null) {
			sound(victim, AuraSounds.STONE_HIT.value(), 1.0f, 0.8f);
			if (o.own) return -1;
			amount *= 0.5f;
		}
		if (source.is(DamageTypes.IN_WALL) && (has(victim, S.BIG) || has(victim, S.POCKET))) return -1;
		if (source.is(DamageTypeTags.IS_FALL) && (has(victim, S.RUBBER) || has(victim, S.FLOAT))) return -1;
		if ((o = get(victim, S.HICCUPS)) != null && o.own && o.n > 0) {
			sound(victim, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.6f, 1.8f);
			return -1;
		}
		if (!(source.getEntity() instanceof LivingEntity by) || by == victim) return amount;
		boolean shot = source.getDirectEntity() != by, melee = !shot && !ability;

		// who may hit whom at all
		if (has(by, S.STATUE) || has(by, S.GONE) || has(by, S.FLOORED)) return -1;
		if ((o = get(by, S.HICCUPS)) != null && !o.own && o.n > 0) return -1;
		On pv = get(victim, S.PRIVATE), pb = get(by, S.PRIVATE);
		if (pv != null && pv.other != by || pb != null && pb.other != victim) {
			sound(victim, AuraSounds.WOOL_HIT.value(), 0.8f, 0.7f);
			return -1;
		}
		if (FateHouse.blocks(victim, by, source)) return -1;
		if ((o = get(victim, S.OBJECTION)) != null) {
			sound(victim, AuraSounds.FATE_OBJECTION.value(), 1.2f, 1.0f);
			if (victim instanceof ServerPlayer q) Fate.say(q, "Objection!", 0xFFD45A);
			if (--o.n <= 0) end(victim, S.OBJECTION);
			return -1;
		}
		if ((o = get(victim, S.MIRROR)) != null && o.own || ability | shot && (o = get(victim, S.REVERSE)) != null && o.own) {
			end(victim, o.s);
			sound(victim, AuraSounds.GLASS_BREAK.value(), 1.0f, 1.4f);
			fx(victim, ParticleTypes.WAX_OFF, 20, 0.5, 0.1);
			raw(victim, by, amount);
			return -1;
		}

		// how hard
		if ((o = get(by, S.BUTTER)) != null && melee) amount *= o.own ? 0.5f : 0.15f;
		if ((o = get(by, S.POCKET)) != null && !o.own) amount *= 0.4f;
		if ((o = get(by, S.BIG)) != null && o.own && melee) amount *= 1.3f;
		if ((o = get(victim, S.BIG)) != null && !o.own) amount *= 1.15f;
		if (has(victim, S.GLASS)) amount *= factor(victim, 2, 1.5f);
		if ((o = get(by, S.GLASS)) != null && o.own) amount *= factor(victim, 2, 1.5f);
		if ((o = get(victim, S.SPOTLIGHT)) != null && !o.own) amount *= 1.15f;
		if (by instanceof ServerPlayer q && !ON.isEmpty() && lit(q)) amount *= 1.25f;
		if ((o = get(by, S.HORNS)) != null && melee) {
			amount += (float) (AuraConfig.FATE_CARD_GOAT_DAMAGE * 0.5);
			FateCards.push(victim, victim.position().subtract(by.position()), 1.5, 0.5);
			sound(victim, AuraSounds.GOAT_RAM_IMPACT.value(), 1.2f, 1.0f);
			if (--o.n <= 0) end(by, S.HORNS);
		}
		if ((o = get(by, S.MIDAS)) != null && melee && o.n > 0) {
			o.n--;
			ItemEntity gold = new ItemEntity(victim.level(), victim.getX(), victim.getY() + victim.getBbHeight() / 2, victim.getZ(), new ItemStack(Items.GOLD_NUGGET));
			gold.setDefaultPickUpDelay();
			victim.level().addFreshEntity(gold);
			sound(victim, AuraSounds.EXPERIENCE_ORB_PICKUP.value(), 0.6f, 1.6f);
		}

		// what it costs
		if ((o = get(by, S.BILLED)) != null && o.p != by) {
			if (by instanceof ServerPlayer q) Fate.say(q, "You have been billed.", 0xC23240);
			sound(by, AuraSounds.FATE_REGISTER.value(), 1.0f, 1.0f);
			raw(o.p, by, (float) (AuraConfig.FATE_CARD_LAWYER_BILL * o.power));
		}
		amount = FateGuests.takeHit(victim, amount);
		if ((o = get(victim, S.RUBBER)) != null && o.own && melee) {
			raw(victim, by, amount * 0.4f);
			FateCards.push(by, by.position().subtract(victim.position()), 1.0, 0.4);
			sound(victim, AuraSounds.SLIME_ATTACK.value(), 1.0f, 1.2f);
			amount *= 0.6f;
		}
		if ((o = get(victim, S.CUFFED)) != null && o.other != null && o.other != by && o.other.isAlive()) {
			raw(o.p == victim ? by : o.p, o.other, amount * 0.5f);
			if (o.own) amount *= 0.5f;
		}
		return amount;
	}

	/** Beside a friend in the light: they hit harder. */
	private static boolean lit(ServerPlayer q) {
		for (var e : ON.entrySet()) {
			On o = e.getValue().get(S.SPOTLIGHT);
			if (o != null && o.own && e.getKey() != q && e.getKey() instanceof ServerPlayer p && p.level() == q.level() && p.distanceToSqr(q) < 64 && Light.friend(p, q)) return true;
		}
		return false;
	}

	// ---------------------------------------------------------------
	// Cleaning up
	// ---------------------------------------------------------------

	/** Logged out: what is on them and what they put on others. */
	static void forget(ServerPlayer p) {
		LAST_CAST.remove(p.getUUID());
		List<On> all = new ArrayList<>();
		for (var m : ON.values()) all.addAll(m.values());
		for (On o : all) if (o.v == p || o.p == p || o.other == p) end(o.v, o.s);
	}

	static void clearAll() {
		List<On> all = new ArrayList<>();
		for (var m : ON.values()) all.addAll(m.values());
		for (On o : all) end(o.v, o.s);
		ON.clear();
		LAST_CAST.clear();
	}

	/** DEV ONLY. */
	public static String devList(LivingEntity v) {
		var all = ON.get(v);
		return all == null ? "[]" : all.keySet().toString();
	}
}
