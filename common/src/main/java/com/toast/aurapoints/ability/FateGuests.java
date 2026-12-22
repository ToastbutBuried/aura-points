package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.MobAccessor;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The creatures Fate's cards bring along: cows, chickens, bees, a goat, a creeper, a twin, a lawyer. Real mobs with an empty head:
 * their own goals are taken out and {@link #tick} walks them, so none of them ever does what its kind would (a creeper's own
 * explosion breaks blocks). They drop nothing, never change into anything and go again (FateCards.isDelivered counts them in).
 */
public final class FateGuests {

	private FateGuests() {
	}

	enum Kind { COW, WALL_COW, FAN, BEE, GOAT, CREEPER, TWIN, LAWYER }

	private static final class Guest {
		final Kind kind;
		final ServerPlayer p;
		/** Who it is about: the enemy, or its own dealer (tame). */
		final LivingEntity about;
		final boolean tame;
		final double power;
		final int all, nr;
		LivingEntity target;
		Vec3 spot, dash;
		int t, n, wait, nrWait;
		boolean down;

		Guest(Kind kind, ServerPlayer p, LivingEntity about, boolean tame, double power, int all, int nr) {
			this.kind = kind;
			this.p = p;
			this.about = about;
			this.tame = tame;
			this.power = power;
			this.all = all;
			this.nr = nr;
			target = tame ? null : about;
		}
	}

	private static final Map<Mob, Guest> GUESTS = new LinkedHashMap<>();

	static boolean none() {
		return GUESTS.isEmpty();
	}

	static boolean is(Entity e) {
		return e instanceof Mob m && GUESTS.containsKey(m);
	}

	static ServerPlayer ownerOf(Entity e) {
		Guest g = e instanceof Mob m ? GUESTS.get(m) : null;
		return g == null ? null : g.p;
	}

	private static Mob call(EntityType<? extends Mob> type, Guest g, Vec3 at, float yaw) {
		ServerLevel level = g.p.serverLevel();
		Mob m = type.create(level);
		if (m == null) return null;
		m.moveTo(at.x, at.y, at.z, yaw, 0);
		m.yBodyRot = m.yHeadRot = yaw;
		((MobAccessor) m).aurapoints$goals().removeAllGoals(goal -> true);
		((MobAccessor) m).aurapoints$targets().removeAllGoals(goal -> true);
		for (EquipmentSlot s : EquipmentSlot.values()) m.setDropChance(s, 0);
		m.addTag(FateCards.MOB_TAG);
		m.setPersistenceRequired();
		m.setCanPickUpLoot(false);
		GUESTS.put(m, g);
		level.addFreshEntity(m);
		AuraFx.particles(level, ParticleTypes.POOF, at.x, at.y + 0.5, at.z, 8, 0.3, 0.3, 0.3, 0.02);
		return m;
	}

	private static Vec3 round(LivingEntity e, double r, double angle) {
		return e.position().add(Math.cos(angle) * r, 0, Math.sin(angle) * r);
	}

	// ---- the cards ----

	/** Cow Weather: thrown = one after the other onto them; played = a ring of cows round you. */
	static void cows(ServerPlayer p, LivingEntity v, double power, boolean own) {
		int n = own ? AuraConfig.FATE_CARD_COW_WALL : AuraConfig.FATE_CARD_COWS;
		double up = Mth.clamp(FateCards.room(p.serverLevel(), v, v.position(), 9) - 1.8, 0, 7);
		for (int i = 0; i < n; i++) {
			int nr = i;
			AuraFx.later(p.getServer(), own ? i % 3 * 2 : i * 5, () -> {
				if (p.isRemoved() || !v.isAlive() || v.level() != p.level()) return;
				Guest g = new Guest(own ? Kind.WALL_COW : Kind.COW, p, v, own, power, (int) ((own ? AuraConfig.FATE_CARD_COW_WALL_TICKS : 90) * (own ? power : 1)), nr);
				double angle = own ? nr * Math.PI * 2 / n : p.getRandom().nextDouble() * Math.PI * 2;
				g.spot = own ? round(v, 2.6, angle) : round(v, p.getRandom().nextDouble() * 0.9, angle);
				call(EntityType.COW, g, g.spot.add(0, up, 0), (float) Math.toDegrees(angle));
			});
		}
	}

	/** Fan Club: ten chickens. */
	static void fans(ServerPlayer p, LivingEntity v, double power, boolean own) {
		for (int i = 0; i < AuraConfig.FATE_CARD_FANS; i++) {
			Guest g = new Guest(Kind.FAN, p, v, own, power, (int) (AuraConfig.FATE_CARD_FANS_TICKS * power), i);
			call(EntityType.CHICKEN, g, FateCards.clear(p.serverLevel(), v, round(v, 2.2, i * Math.PI * 2 / AuraConfig.FATE_CARD_FANS)), 0);
		}
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.CHICKEN_AMBIENT.value(), 1.2f, 1.2f);
	}

	static void bees(ServerPlayer p, LivingEntity v, double power, boolean own) {
		for (int i = 0; i < AuraConfig.FATE_CARD_BEES; i++) {
			Guest g = new Guest(Kind.BEE, p, v, own, power, (int) (AuraConfig.FATE_CARD_BEES_TICKS * power), i);
			g.wait = i * 5;
			Mob m = call(EntityType.BEE, g, FateCards.clear(p.serverLevel(), v, round(v, 1.6, i * 1.3)).add(0, 1.2, 0), 0);
			if (m != null) m.setNoGravity(true);
		}
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.BEE_LOOP_AGGRESSIVE.value(), 1.0f, 1.0f);
	}

	static void goat(ServerPlayer p, LivingEntity v, double power) {
		Guest g = new Guest(Kind.GOAT, p, v, false, power, 200, 0);
		g.n = AuraConfig.FATE_CARD_GOAT_RAMS;
		Vec3 back = v.position().subtract(p.position()).multiply(1, 0, 1);
		back = back.lengthSqr() < 1 ? new Vec3(1, 0, 0) : back.normalize();
		call(EntityType.GOAT, g, FateCards.clear(p.serverLevel(), v, v.position().add(back.scale(6))), 0);
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.GOAT_SCREAMING_PREPARE_RAM.value(), 1.2f, 1.0f);
	}

	/** Creeper Hug: real or confetti, nobody knows; your own is always real, but only for enemies. */
	static void creeper(ServerPlayer p, LivingEntity v, double power, boolean own) {
		Guest g = new Guest(Kind.CREEPER, p, v, own, power, own ? 300 : 160, 0);
		g.n = own || (FateCards.devHeads != null ? FateCards.devHeads : p.getRandom().nextBoolean()) ? 1 : 0;
		call(EntityType.CREEPER, g, FateCards.clear(p.serverLevel(), v, round(v, own ? 2 : 6, p.getRandom().nextDouble() * Math.PI * 2)), 0);
	}

	/** Twin: a player's is drawn as them (client/FateBodies), a mob's is one of its kind. */
	static void twin(ServerPlayer p, LivingEntity v, double power, boolean own) {
		boolean human = v instanceof Player;
		Guest g = new Guest(Kind.TWIN, p, v, own, power, (int) (AuraConfig.FATE_CARD_TWIN_TICKS * power), 0);
		@SuppressWarnings("unchecked") EntityType<? extends Mob> type = human || !(v instanceof Mob) || v.getType().is(com.toast.aurapoints.AuraTags.BOSSES) ? EntityType.HUSK : (EntityType<? extends Mob>) v.getType();
		Mob m = call(type, g, FateCards.clear(p.serverLevel(), v, round(v, 2, Math.toRadians(v.getYRot()))), v.getYRot());
		if (m == null) return;
		m.setSilent(human);
		if (human) NetworkHandler.sendFxTracking(p, FxPacket.FATE, m.getId(), "twin," + v.getId() + "," + (own ? 1 : 0));
		else if (v instanceof Mob like) {
			m.setBaby(like.isBaby());
			for (EquipmentSlot s : EquipmentSlot.values()) m.setItemSlot(s, like.getItemBySlot(s).copy());
			for (EquipmentSlot s : EquipmentSlot.values()) m.setDropChance(s, 0);
		}
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.0f, own ? 1.3f : 0.7f);
	}

	/** Lawyer: he stands by; what he does to hits is in FateStates (BILLED, OBJECTION). */
	static void lawyer(ServerPlayer p, LivingEntity v, double power, boolean own) {
		int ticks = (int) (AuraConfig.FATE_CARD_LAWYER_TICKS * power);
		Guest g = new Guest(Kind.LAWYER, p, v, own, power, ticks, 0);
		Vec3 look = v.getViewVector(1).multiply(1, 0, 1).normalize();
		Mob m = call(EntityType.VILLAGER, g, FateCards.clear(p.serverLevel(), v, v.position().add(look.scale(1.5))), v.getYRot());
		if (m instanceof net.minecraft.world.entity.npc.Villager him) {
			// spectacles, and the law in his hand
			him.setVillagerData(him.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.LIBRARIAN).setLevel(5));
			him.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WRITABLE_BOOK));
		}
		FateStates.begin(p, v, own ? FateStates.S.OBJECTION : FateStates.S.BILLED, ticks, own, power);
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.VILLAGER_TRADE.value(), 1.2f, 0.9f);
	}

	// ---- what they do ----

	/** The nearest one worth fighting round the dealer. */
	private static LivingEntity prey(Guest g, Mob m, double r) {
		LivingEntity found = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : Handhelds.enemies(g.p, g.p.serverLevel(), AuraFx.chest(g.p), r)) {
			if (FateCards.isDelivered(e) || !(e instanceof Player || e instanceof Enemy) || e.distanceToSqr(m) >= best) continue;
			best = e.distanceToSqr(m);
			found = e;
		}
		return found;
	}

	private static void hurt(Guest g, LivingEntity v, double damage) {
		if (v == null || !v.isAlive()) return;
		FateCards.sting(g.p, v, damage * g.power);
	}

	private static void face(Mob m, Vec3 at) {
		float yaw = (float) (Mth.atan2(at.z - m.getZ(), at.x - m.getX()) * Mth.RAD_TO_DEG) - 90;
		m.setYRot(yaw);
		m.yBodyRot = m.yHeadRot = yaw;
	}

	private static boolean near(Mob m, LivingEntity v, double r) {
		double reach = r + v.getBbWidth() / 2 + m.getBbWidth() / 2;
		return v.position().subtract(m.position()).horizontalDistanceSqr() < reach * reach && Math.abs(v.getY() - m.getY()) < 2.5;
	}

	private static boolean tick(Mob m, Guest g) {
		if (!m.isAlive() || m.isRemoved()) return true;
		ServerLevel level = (ServerLevel) m.level();
		if (g.t++ > g.all || g.p.isRemoved() || g.p.level() != level || g.about.isRemoved() || !g.about.isAlive() || g.about.level() != level) {
			FateCards.poof(m);
			return true;
		}
		m.fallDistance = 0;
		if (g.tame && (g.target == null || !g.target.isAlive() || g.t % 20 == 0)) g.target = g.kind == Kind.BEE || g.kind == Kind.TWIN || g.kind == Kind.CREEPER ? prey(g, m, 12) : null;
		switch (g.kind) {
			case COW, WALL_COW -> {
				if (!g.down) {
					// thrown ones follow a little, so walking on is not enough
					if (g.kind == Kind.COW) g.spot = g.spot.lerp(new Vec3(g.about.getX(), g.spot.y, g.about.getZ()), 0.12);
					m.setPos(g.spot.x, m.getY(), g.spot.z);
					m.setDeltaMovement(0, Math.min(-0.45, m.getDeltaMovement().y), 0);
					if (!m.onGround() && g.t < 50) return false;
					g.down = true;
					Fate.sound(level, m.position(), AuraSounds.COW_HURT.value(), 1.0f, 0.9f + level.random.nextFloat() * 0.3f);
					Fate.sound(level, m.position(), AuraSounds.MACE_SMASH_AIR.value(), 0.6f, 0.9f);
					AuraFx.particles(level, ParticleTypes.CLOUD, m.getX(), m.getY() + 0.1, m.getZ(), 10, 0.5, 0.05, 0.5, 0.04);
					for (LivingEntity e : FateCards.under(g.p, m.position(), 1.1, g.about == g.p && g.kind == Kind.COW)) if (!FateCards.isDelivered(e)) hurt(g, e, AuraConfig.FATE_CARD_COW_DAMAGE);
				}
				if (g.kind == Kind.COW) return false;
				// the wall stays where it is and lets nobody through
				m.setPos(g.spot.x, m.getY(), g.spot.z);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(0.5, 0, 0.5), e -> Handhelds.enemy(g.p, e) && !FateCards.isDelivered(e))) {
					FateCards.push(e, e.position().subtract(g.about.position()), 0.45, 0.12);
				}
			}
			case FAN -> {
				if (g.t % 6 == 0) {
					double a = g.nr * Math.PI * 2 / Math.max(1, AuraConfig.FATE_CARD_FANS) + g.t * 0.02;
					Vec3 to = round(g.about, g.tame ? 1.6 : 0.8, a);
					m.getNavigation().moveTo(to.x, to.y, to.z, 1.7);
				}
				if (!g.tame && g.nr == 0 && g.t % 10 == 0) {
					int close = 0;
					for (var e : GUESTS.entrySet()) if (e.getValue().kind == Kind.FAN && e.getValue().about == g.about && near(e.getKey(), g.about, 1.2)) close++;
					if (close >= 3) g.about.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, close >= 7 ? 2 : 1, true, false, true));
				}
				if (level.random.nextInt(90) == 0) Fate.sound(level, m.position(), AuraSounds.CHICKEN_AMBIENT.value(), 0.7f, 1.2f);
			}
			case BEE -> {
				LivingEntity v = g.target != null ? g.target : g.about;
				boolean calm = g.target == null || g.wait > 0;
				double a = g.nr * 1.3 + g.t * 0.12;
				Vec3 to = calm ? v.position().add(Math.cos(a) * 1.8, 1.6 + Math.sin(a * 1.7) * 0.4, Math.sin(a) * 1.8) : AuraFx.chest(v);
				Vec3 way = to.subtract(m.position());
				m.setDeltaMovement(m.getDeltaMovement().scale(0.6).add(way.lengthSqr() < 0.04 ? Vec3.ZERO : way.normalize().scale(Math.min(0.24, way.length() * 0.2))));
				face(m, to);
				if (g.wait > 0) g.wait--;
				else if (g.target != null && near(m, g.target, 0.6)) {
					hurt(g, g.target, AuraConfig.FATE_CARD_BEE_STING);
					if (g.target != g.p) g.target.addEffect(new MobEffectInstance(MobEffects.POISON, 40, 0));
					Fate.sound(level, m.position(), AuraSounds.BEE_STING.value(), 1.0f, 1.0f);
					g.wait = 30;
					if (++g.n >= AuraConfig.FATE_CARD_BEE_STINGS) g.t = Math.max(g.t, g.all - 12);
				}
			}
			case GOAT -> {
				LivingEntity v = g.about;
				if (g.dash == null) {
					// takes a run-up, lowers its head, and goes
					Vec3 off = m.position().subtract(v.position()).multiply(1, 0, 1);
					if (g.wait == 0 && off.length() < 4.5) {
						Vec3 back = v.position().add((off.lengthSqr() < 0.1 ? new Vec3(1, 0, 0) : off.normalize()).scale(7));
						if (g.t % 5 == 0) m.getNavigation().moveTo(back.x, back.y, back.z, 2.0);
						if (++g.nrWait < 40) return false;
					}
					g.nrWait = 0;
					m.getNavigation().stop();
					face(m, v.position());
					if (g.wait++ == 0) Fate.sound(level, m.position(), AuraSounds.GOAT_PREPARE_RAM.value(), 1.2f, 1.0f);
					if (g.wait < 14) return false;
					g.dash = v.position().subtract(m.position()).multiply(1, 0, 1).normalize();
					g.wait = 0;
					return false;
				}
				m.setDeltaMovement(g.dash.x * 0.85, m.horizontalCollision ? 0.42 : Math.min(0, m.getDeltaMovement().y), g.dash.z * 0.85);
				face(m, m.position().add(g.dash));
				AuraFx.particles(level, ParticleTypes.CLOUD, m.getX(), m.getY() + 0.1, m.getZ(), 2, 0.2, 0.05, 0.2, 0.01);
				boolean hit = near(m, v, 0.5);
				if (hit) {
					hurt(g, v, AuraConfig.FATE_CARD_GOAT_DAMAGE);
					FateCards.push(v, g.dash, 1.1, 0.45);
					Fate.sound(level, m.position(), AuraSounds.GOAT_RAM_IMPACT.value(), 1.3f, 1.0f);
				}
				if (hit || ++g.wait > 16) {
					g.dash = null;
					g.wait = 0;
					if (--g.n <= 0) g.t = g.all - 15;
				}
			}
			case CREEPER -> {
				LivingEntity v = g.target;
				if (v == null) {
					if (g.t % 10 == 0 && m.distanceToSqr(g.p) > 9) m.getNavigation().moveTo(g.p, 1.3);
					return false;
				}
				if (g.t % 5 == 0) m.getNavigation().moveTo(v, 1.35);
				Creeper c = (Creeper) m;
				if (g.wait == 0 && !near(m, v, 1.1) && g.t < g.all - 30) return false;
				if (g.wait++ == 0) {
					c.setSwellDir(1);
					Fate.sound(level, m.position(), AuraSounds.CREEPER_PRIMED.value(), 1.0f, 0.9f);
				}
				// its own fuse is 30 ticks and would break blocks: this one is always first
				if (g.wait < 22) return false;
				Vec3 at = AuraFx.chest(m);
				m.discard();
				if (g.n == 1) FateCards.boom(g.p, at, AuraConfig.FATE_CARD_CREEPER_DAMAGE * g.power, AuraConfig.FATE_CARD_CREEPER_RADIUS, !g.tame && g.about == g.p);
				else {
					Fate.sound(level, at, AuraSounds.FIREWORK_ROCKET_TWINKLE.value(), 1.4f, 1.0f);
					int[] paper = {0xE2525A, 0xFFD45A, 0x6FE08A, 0x4A8CDC, 0xD98AD0};
					for (int rgb : paper) AuraFx.burst(level, at.x, at.y, at.z, AuraFx.dust(rgb, 1.2f), 18, 0.6, 0.2);
				}
				return true;
			}
			case TWIN -> {
				LivingEntity v = g.target;
				if (v == null) {
					if (g.t % 10 == 0 && m.distanceToSqr(g.p) > 9) m.getNavigation().moveTo(g.p, 1.2);
					return false;
				}
				if (g.t % 5 == 0) m.getNavigation().moveTo(v, 1.35);
				if (g.wait > 0) g.wait--;
				else if (near(m, v, 0.9)) {
					face(m, v.position());
					m.swing(InteractionHand.MAIN_HAND);
					hurt(g, v, AuraConfig.FATE_CARD_TWIN_DAMAGE);
					Fate.sound(level, m.position(), AuraSounds.PLAYER_ATTACK_STRONG.value(), 0.8f, 1.0f);
					g.wait = 28;
				}
			}
			case LAWYER -> {
				Vec3 look = g.about.getViewVector(1).multiply(1, 0, 1).normalize(), to = g.about.position().add(look.scale(1.5));
				if (g.t % 5 == 0 && m.position().distanceToSqr(to) > 1) m.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
				m.getLookControl().setLookAt(g.about);
				if (!FateStates.has(g.about, g.tame ? FateStates.S.OBJECTION : FateStates.S.BILLED)) g.t = Math.max(g.t, g.all - 10);
			}
		}
		return false;
	}

	/** Fan Club on yourself: each chicken takes a bite of the hit and is gone. */
	static float takeHit(LivingEntity victim, float amount) {
		if (GUESTS.isEmpty()) return amount;
		Mob fan = null;
		for (var e : GUESTS.entrySet()) if (e.getValue().kind == Kind.FAN && e.getValue().tame && e.getValue().about == victim) fan = e.getKey();
		if (fan == null) return amount;
		GUESTS.remove(fan);
		Fate.sound((ServerLevel) fan.level(), fan.position(), AuraSounds.CHICKEN_HURT.value(), 1.0f, 1.1f);
		FateCards.poof(fan);
		return Math.max(0.1f, amount - (float) AuraConfig.FATE_CARD_FANS_TAKE);
	}

	static void tickAll() {
		if (GUESTS.isEmpty()) return;
		for (var e : new ArrayList<>(GUESTS.entrySet())) if (tick(e.getKey(), e.getValue())) GUESTS.remove(e.getKey());
	}

	static void forget(ServerPlayer p) {
		for (Mob m : List.copyOf(GUESTS.keySet())) {
			Guest g = GUESTS.get(m);
			if (g.p != p && g.about != p) continue;
			GUESTS.remove(m);
			FateCards.poof(m);
		}
	}

	static void clearAll() {
		for (Mob m : List.copyOf(GUESTS.keySet())) m.discard();
		GUESTS.clear();
	}

	static int count() {
		return GUESTS.size();
	}

	/** DEV ONLY. */
	public static int devCount(ServerPlayer p) {
		int n = 0;
		for (Guest g : GUESTS.values()) if (g.p == p) n++;
		return n;
	}
}
