package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * House of Cards (Fate's third key, held): a wall of cards. Hits and shots through it stop there, each takes a card out of the wall,
 * and that card goes off on whoever it came from. Drawn by client/FateFx.
 */
public final class FateHouse {

	private FateHouse() {
	}

	public static final double HALF = 2.2, HIGH = 2.9;
	/** Bring Down the House: how long a card flies; the next one follows two ticks later. */
	public static final int FALL = 9;

	private static final class Wall {
		final ServerPlayer p;
		final ServerLevel level;
		/** The middle of its foot, which way it faces, and along it. */
		final Vec3 at, face, side;
		int left, cards;

		Wall(ServerPlayer p, Vec3 at, Vec3 face) {
			this.p = p;
			this.at = at;
			this.face = face;
			side = new Vec3(-face.z, 0, face.x);
			level = p.serverLevel();
			left = AuraConfig.FATE_HOUSE_TICKS;
			cards = AuraConfig.FATE_HOUSE_CARDS;
		}

		/** Does the way from a to b go through it? */
		boolean crosses(Vec3 a, Vec3 b) {
			double da = a.subtract(at).dot(face), db = b.subtract(at).dot(face);
			if (da * db > 0 || Math.abs(da - db) < 1.0e-6) return false;
			Vec3 c = a.lerp(b, da / (da - db)).subtract(at);
			return Math.abs(c.dot(side)) <= HALF && c.y >= -0.3 && c.y <= HIGH;
		}
	}

	private static final List<Wall> WALLS = new ArrayList<>();
	private static final Card[] SMALL = {Card.HEADS_UP, Card.CHICKEN, Card.HICCUPS, Card.POCKET_SIZE, Card.BOAT, Card.RUBBER, Card.WEATHER_GIRL, Card.BUTTERFINGERS, Card.FISH_FORECAST};

	static boolean none() {
		return WALLS.isEmpty();
	}

	static void build(ServerPlayer p) {
		WALLS.removeIf(w -> w.p == p);
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 face = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 at = FateCards.ground(p.serverLevel(), p, p.position().add(face.scale(2.2)));
		if (Math.abs(at.y - p.getY()) > 2.5) at = new Vec3(at.x, p.getY(), at.z);
		Wall w = new Wall(p, at, face);
		WALLS.add(w);
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), String.format(Locale.ROOT, "house,%.3f,%.3f,%.3f,%.2f,%d,%d", at.x, at.y, at.z, p.getYRot(), w.left, w.cards));
		for (int i = 0; i < 5; i++) AuraFx.later(p.getServer(), i * 2, () -> Fate.sound(w.level, w.at, AuraSounds.FATE_DEAL.value(), 1.0f, 1.0f));
	}

	/** A card falls out of it and goes off. */
	private static void loses(Wall w, LivingEntity by, Vec3 where) {
		w.cards--;
		NetworkHandler.sendFxTracking(w.p, FxPacket.FATE, w.p.getId(), "housecard," + w.cards);
		Fate.sound(w.level, where, (w.cards <= 0 ? AuraSounds.FATE_HOUSE_DOWN : AuraSounds.FATE_HOUSE_CARD).value(), 1.2f, 1.0f);
		if (by != null && by.isAlive() && by.level() == w.level && Handhelds.enemy(w.p, by)) {
			FateCards.thrown(w.p, by, SMALL[w.level.random.nextInt(SMALL.length)], AuraConfig.FATE_HOUSE_POWER);
		}
		if (w.cards <= 0) WALLS.remove(w);
	}

	static boolean blocks(LivingEntity victim, LivingEntity by, DamageSource source) {
		if (WALLS.isEmpty()) return false;
		for (Wall w : WALLS) {
			if (w.level != victim.level() || victim != w.p && !(victim instanceof ServerPlayer q && Light.friend(w.p, q)) || !Handhelds.enemy(w.p, by)) continue;
			Vec3 from = source.getDirectEntity() != null && source.getDirectEntity() != by ? source.getDirectEntity().position() : by.getEyePosition();
			if (!w.crosses(from, AuraFx.chest(victim))) continue;
			loses(w, by, w.at.add(0, 1.4, 0));
			return true;
		}
		return false;
	}

	static void tickAll() {
		if (WALLS.isEmpty()) return;
		for (Wall w : List.copyOf(WALLS)) {
			if (--w.left <= 0 || w.p.isRemoved() || w.p.level() != w.level) {
				WALLS.remove(w);
				if (w.left > 0) NetworkHandler.sendFxTracking(w.p, FxPacket.FATE, w.p.getId(), "housecard,0");
				continue;
			}
			AABB box = new AABB(w.at, w.at.add(0, HIGH, 0)).inflate(HALF + 2, 0.5, HALF + 2);
			for (Projectile s : w.level.getEntitiesOfClass(Projectile.class, box)) {
				if (s.getOwner() == w.p || !(s.getOwner() instanceof LivingEntity by) || !Handhelds.enemy(w.p, by)) continue;
				if (!w.crosses(s.position().subtract(s.getDeltaMovement().scale(0.5)), s.position().add(s.getDeltaMovement()))) continue;
				Vec3 where = s.position();
				s.discard();
				loses(w, by, where);
				if (w.cards <= 0) break;
			}
			// nobody walks through either
			for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, box, e -> Handhelds.enemy(w.p, e))) {
				Vec3 o = e.position().subtract(w.at);
				double d = o.dot(w.face);
				if (Math.abs(d) < 0.55 + e.getBbWidth() / 2 && Math.abs(o.dot(w.side)) < HALF && o.y < HIGH && o.y > -1) FateCards.push(e, w.face.scale(d >= 0 ? 1 : -1), 0.35, 0.1);
			}
		}
	}

	/** Bring Down the House (Chains): every card left flies at an enemy, round and round. No wall or nobody there: it stays as it is. */
	static void falls(ServerPlayer p, double damage) {
		Wall w = null;
		for (Wall o : WALLS) if (o.p == p) w = o;
		if (w == null) return;
		List<LivingEntity> all = new ArrayList<>(Handhelds.enemies(p, w.level, w.at.add(0, 1.4, 0), 12));
		all.removeIf(FateCards::isDelivered);
		if (all.isEmpty()) return;
		Vec3 at = w.at;
		all.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(at)));
		WALLS.remove(w);
		StringBuilder s = new StringBuilder("housefalls");
		for (int i = 0; i < w.cards; i++) {
			LivingEntity e = all.get(i % all.size());
			s.append(',').append(e.getId());
			ServerLevel level = w.level;
			AuraFx.later(p.getServer(), i * 2 + FALL, () -> {
				if (!e.isAlive() || e.level() != level || p.isRemoved()) return;
				FateCards.sting(p, e, damage);
				AuraFx.particles(level, net.minecraft.core.particles.ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.2, 0.3, 0.2, 0.2);
			});
		}
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), s.toString());
		Fate.sound(w.level, at, AuraSounds.FATE_HOUSE_FALLS.value(), 1.4f, 1);
	}

	static void forget(ServerPlayer p) {
		WALLS.removeIf(w -> w.p == p);
	}

	static void clearAll() {
		WALLS.clear();
	}

	/** DEV ONLY: the cards left in their wall, -1 = none. */
	public static int devCards(ServerPlayer p) {
		for (Wall w : WALLS) if (w.p == p) return w.cards;
		return -1;
	}
}
