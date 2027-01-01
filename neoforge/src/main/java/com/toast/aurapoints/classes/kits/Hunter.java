package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Studies an enemy until weak spots show, then breaks them. Bodies: {@link HunterSpots}, what a broken spot does: {@link HunterWounds}. */
final class Hunter extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("break", "Break weak spots", 10, "Big Swing and Power Shot"),
			new PlayerClass.Feat("kinds", "Break a spot on different kinds of enemies", 5, "Trophies"));

	private static final ResourceLocation CHARGE = ClassesAddon.id("hunter_charge");

	/** One enemy that was read: its spots, which are broken, how far the others are. */
	static final class Study {
		final LivingEntity target;
		final List<HunterSpots.Point> points;
		final long until;
		final float[] bitten = new float[HunterSpots.ZONES];
		int gone;

		Study(LivingEntity target, List<HunterSpots.Point> points, long until) {
			this.target = target;
			this.points = points;
			this.until = until;
		}

		/** The spot on this line, -1 = none. */
		int at(Vec3 from, Vec3 dir, double slack) {
			return HunterSpots.hit(points, gone, target.position(), target.yBodyRot, target.getBbWidth(), target.getBbHeight(), target.getBoundingBox(), from, dir, slack);
		}

		boolean over() {
			for (HunterSpots.Point p : points) if ((gone >> p.zone() & 1) == 0) return false;
			return true;
		}
	}

	private float sharp = 1;
	private long sharpAt = -1000;
	@Nullable
	private Study study;
	// reading somebody right now
	@Nullable
	private LivingEntity eyeing;
	private int eyed, lost;
	private int nothingOn = -1;
	private long whetAt = -1;
	private long chargeAt = -1, swingReady, swingAt = -1;
	private int slot;
	private boolean perfect;
	// what the client says it aimed at with the click that is on its way
	private int claimId, claimZone = -1;
	private long claimAt = -1000;
	// what the hits have read of somebody
	private final Map<UUID, Known> known = new HashMap<>();
	// the bow: the arrow of this very tick is a strong one
	private long powerAt = -1, bowReady;
	// the finisher on its way
	private long finishAt = -1, finishedUntil;
	@Nullable
	private LivingEntity finishOn;
	@Nullable
	private UUID finished;

	private static final class Known {
		float share;
		long until;
	}

	@Nullable
	Study study() {
		return study;
	}

	@Override
	public List<String> moves() {
		return List.of(
				"Sneak + look, or hit it 3 times|Study: weak spots show|1",
				"Hit a spot|Break it: head dazes, arms weaken, legs trip|1",
				"Click a staggered enemy|Finisher, breaks a spot too (axe, sword)|1",
				"Sneak + hold right click|Sharpen your axe or sword|1",
				"Hold right click, axe|Big Swing, let go at the flash|2",
				"Keep a full bow drawn|Power Shot at the flash: one arrow breaks a spot|2",
				"Always|A trophy of your last big catch|3");
	}

	@Override
	protected void start() {
		CompoundTag t = new CompoundTag();
		t.putInt("s", AuraConfig.HUNTER_SWING_TICKS);
		t.putInt("f", AuraConfig.HUNTER_SWING_FLASH);
		t.putInt("m", AuraConfig.HUNTER_SWING_MAX);
		t.putFloat("bl", AuraConfig.HUNTER_BLUNT);
		t.putFloat("bb", AuraConfig.HUNTER_BITE_BLUNT);
		t.putFloat("ba", AuraConfig.HUNTER_BITE_ARROW);
		t.putInt("bh", AuraConfig.HUNTER_BOW_HOLD_TICKS);
		t.putInt("br", AuraConfig.HUNTER_BOW_REST_TICKS);
		t.putFloat("sr", AuraConfig.HUNTER_STUDY_RANGE);
		Net.send(player, "huncfg", t);
		sendTrophy(null);
	}

	@Override
	protected void stop() {
		endStudy(false);
		eye(null);
		unwhet();
		uncharge();
		swingAt = finishAt = powerAt = -1;
		finishOn = null;
		known.clear();
		HunterBow.endBy(player.getUUID());
		HunterWounds.endBy(player.getUUID());
		CompoundTag t = new CompoundTag();
		t.putInt("id", player.getId());
		Net.sendTracking(player, "huntrophy", t);
	}

	@Override
	protected void tick() {
		if (study != null) {
			LivingEntity e = study.target;
			if (!e.isAlive() || e.isRemoved() || e.level() != player.level() || now() >= study.until || study.over()) endStudy(study.gone != 0 && e.isAlive());
			else if (now() % 10 == 0) sendStudy(study, true);
		}
		if (whetAt >= 0) whet();
		if (chargeAt >= 0 && (!mayCharge() || player.getInventory().selected != slot || now() - chargeAt > AuraConfig.HUNTER_SWING_MAX + 10)) uncharge();
		if (swingAt >= 0 && now() >= swingAt) {
			swingAt = -1;
			if (MovesApi.impl.able(player) && HunterGear.axe(player.getMainHandItem())) swing();
		}
		if (finishAt >= 0 && now() >= finishAt) cleave();
		if (now() % 2 == 0) look();
		if (now() % 20 == 0) {
			credit();
			known.values().removeIf(k -> k.until <= now());
		}
	}

	@Override
	protected float resource() {
		if (!HunterGear.blade(player.getMainHandItem())) return -1;
		// sharp and nothing going on: no bar in the way
		return sharp > 0.999f && study == null && now() - sharpAt > 40 ? -1 : Math.max(0.02f, sharp);
	}

	@Override
	protected void input(String action, CompoundTag t) {
		switch (action) {
			case "aim" -> {
				claimId = t.getInt("id");
				claimZone = Mth.clamp(t.getInt("z"), 0, HunterSpots.ZONES - 1);
				claimAt = now();
			}
			case "whet" -> {
				if (whetAt < 0 && finishAt < 0 && sharp < 0.999f && chargeAt < 0 && MovesApi.impl.able(player) && HunterGear.blade(player.getMainHandItem()) && !HunterGear.acts(player, player.getOffhandItem())) {
					whetAt = now();
					slot = player.getInventory().selected;
					eye(null);
					MovesApi.impl.showMove(player, Move.WHET, null);
				}
			}
			case "unwhet" -> unwhet();
			case "charge" -> {
				if (chargeAt >= 0 || now() < swingReady - 2 || whetAt >= 0 || finishAt >= 0 || !mayCharge()) return;
				chargeAt = now();
				slot = player.getInventory().selected;
				eye(null);
				var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(CHARGE, -Mth.clamp(AuraConfig.HUNTER_SWING_SLOW, 0, 0.9f), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				MovesApi.impl.showMove(player, Move.BIG_CHARGE, null);
				play(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7f, 0.7f);
			}
			case "uncharge" -> uncharge();
			case "swing" -> {
				if (chargeAt < 0) return;
				// both packets took the same way, so the time between them is right but for a little jitter
				long seen = now() - chargeAt;
				int held = (int) Mth.clamp(t.getInt("t"), Math.max(0, seen - 4), seen + 4);
				quiet();
				if (held < 8 || held > AuraConfig.HUNTER_SWING_MAX || !mayCharge()) {
					MovesApi.impl.showMove(player, Move.NONE, null);
					return;
				}
				perfect = held >= AuraConfig.HUNTER_SWING_TICKS && held <= AuraConfig.HUNTER_SWING_TICKS + Math.max(1, AuraConfig.HUNTER_SWING_FLASH);
				swingAt = now() + Move.BIG_SWING.contact;
				swingReady = now() + Move.BIG_SWING.cooldown;
				player.resetAttackStrengthTicker();
				MovesApi.impl.showMove(player, Move.BIG_SWING, null);
				play(SoundEvents.PLAYER_ATTACK_SWEEP, 0.8f, perfect ? 0.6f : 0.85f);
				if (perfect) play(SoundEvents.WIND_CHARGE_THROW, 0.7f, 0.6f);
			}
			case "finish" -> {
				// their client already shows it
				if (finishAt < 0 && !tryFinish(MovesApi.impl.aimed(player))) MovesApi.impl.showMove(player, Move.NONE, null);
			}
			default -> {
			}
		}
	}

	private void play(SoundEvent s, float volume, float pitch) {
		player.serverLevel().playSound(null, player.getX(), player.getY() + 1, player.getZ(), s, SoundSource.PLAYERS, volume, pitch * (0.97f + player.getRandom().nextFloat() * 0.06f));
	}

	// ---- study

	/** Somebody to hunt: a monster, or whoever is in a fight with us. A friend who only stands there is not. */
	private boolean prey(LivingEntity e) {
		if (!Aura.enemy(player, e)) return false;
		if (e instanceof Player) return fought(e, 300) && !Aura.busy(player);
		if (e instanceof Enemy || Aura.boss(e)) return true;
		return e instanceof Mob m && m.getTarget() instanceof Player || fought(e, 200);
	}

	private boolean fought(LivingEntity e, int ticks) {
		return player.getLastHurtMob() == e && player.tickCount - player.getLastHurtMobTimestamp() < ticks || player.getLastHurtByMob() == e && player.tickCount - player.getLastHurtByMobTimestamp() < ticks;
	}

	/** Who is under the crosshair, a little generous far away. */
	@Nullable
	private LivingEntity looked() {
		Vec3 eye = player.getEyePosition(), dir = player.getLookAngle();
		double range = Math.max(1, AuraConfig.HUNTER_STUDY_RANGE), best = Double.MAX_VALUE;
		LivingEntity found = null;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(dir.scale(range)).inflate(1.5), e -> e != player && e.isAlive())) {
			AABB box = e.getBoundingBox();
			double d = Math.sqrt(box.distanceToSqr(eye));
			if (d >= best || d > range) continue;
			box = box.inflate(0.1 + d * 0.02);
			if ((box.contains(eye) || box.clip(eye, eye.add(dir.scale(range + 2))).isPresent()) && prey(e) && player.hasLineOfSight(e)) {
				best = d;
				found = e;
			}
		}
		return found;
	}

	private void look() {
		boolean may = player.isShiftKeyDown() && whetAt < 0 && chargeAt < 0 && finishAt < 0 && HunterGear.any(player.getMainHandItem()) && MovesApi.impl.able(player);
		LivingEntity e = may ? looked() : null;
		if (e != null && (study != null && study.target == e || HunterWounds.resting(e))) e = null;
		if (e == null || e != eyeing) {
			// a blink is no reason to begin again
			if (e == null && may && eyeing != null && eyeing.isAlive() && ++lost <= 3) return;
			if (e != null && HunterSpots.of(e).isEmpty()) {
				if (nothingOn != e.getId()) player.displayClientMessage(Component.literal("Nothing to read on this one"), true);
				nothingOn = e.getId();
				e = null;
			}
			eye(e);
			return;
		}
		lost = 0;
		eyed += 2;
		Known k = known.get(e.getUUID());
		// not forgotten in the middle of a look
		if (k != null && k.until > now()) k.until = Math.max(k.until, now() + 4);
		if (read(e) >= 0.999f) learn(e);
	}

	/** What the hits have read of somebody, 0..1. */
	float known(LivingEntity e) {
		Known k = known.get(e.getUUID());
		return k == null || k.until <= now() ? 0 : k.share;
	}

	/** Hits and the look of this moment together. */
	private float read(LivingEntity e) {
		return known(e) + (e == eyeing ? eyed / (float) Math.max(1, AuraConfig.HUNTER_STUDY_TICKS) : 0);
	}

	/** A real hit of our weapon on somebody who is not studied: one reads them by fighting, too. */
	void noted(LivingEntity e) {
		if (AuraConfig.HUNTER_STUDY_HIT <= 0 || study != null && study.target == e || !e.isAlive() || HunterWounds.resting(e) || !Aura.enemy(player, e) || HunterSpots.of(e).isEmpty()) return;
		Known k = known.computeIfAbsent(e.getUUID(), id -> new Known());
		k.share = Math.min(1, (k.until > now() ? k.share : 0) + AuraConfig.HUNTER_STUDY_HIT);
		k.until = now() + Math.max(1, AuraConfig.HUNTER_STUDY_HIT_SECONDS) * 20L;
		if (read(e) >= 0.999f) {
			learn(e);
			return;
		}
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putFloat("v", k.share);
		t.putInt("left", (int) (k.until - now()));
		Net.send(player, "hunread", t);
		player.playNotifySound(SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.5f, 1.1f + 0.5f * k.share);
	}

	/** Read to the end: the spots show. */
	private void learn(LivingEntity e) {
		List<HunterSpots.Point> points = HunterSpots.of(e);
		eye(null);
		known.remove(e.getUUID());
		if (points.isEmpty()) return;
		endStudy(study != null && study.gone != 0);
		study = new Study(e, points, now() + Math.max(1, AuraConfig.HUNTER_STUDY_SECONDS) * 20L);
		sendStudy(study, true);
		player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 1.3f);
		player.playNotifySound(SoundEvents.SPYGLASS_STOP_USING, SoundSource.PLAYERS, 0.8f, 1);
	}

	private void eye(@Nullable LivingEntity e) {
		lost = 0;
		eyed = 0;
		if (e == eyeing) return;
		if (eyeing != null && e == null && finishAt < 0) MovesApi.impl.showMove(player, Move.NONE, null);
		eyeing = e;
		CompoundTag t = new CompoundTag();
		t.putInt("id", e == null ? -1 : e.getId());
		t.putInt("t", Math.max(1, AuraConfig.HUNTER_STUDY_TICKS));
		Net.send(player, "hunlook", t);
		if (e != null) {
			MovesApi.impl.showMove(player, Move.STUDY, e);
			player.playNotifySound(SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.6f, 1.1f);
		}
	}

	private void endStudy(boolean rest) {
		if (study == null) return;
		Study s = study;
		study = null;
		if (rest) HunterWounds.rest(s.target);
		sendStudy(s, false);
	}

	/** To the hunter only, again and again: a lost one fades by itself. */
	private void sendStudy(Study s, boolean on) {
		CompoundTag t = new CompoundTag();
		t.putInt("by", player.getId());
		t.putInt("id", on ? s.target.getId() : -1);
		if (on) {
			t.putInt("left", (int) (s.until - now()));
			t.putInt("gone", s.gone);
			for (int z = 0; z < HunterSpots.ZONES; z++) t.putFloat("b" + z, s.bitten[z]);
			t.put("p", HunterSpots.save(s.points));
		} else if (HunterWounds.resting(s.target)) {
			// no hint about it meanwhile
			t.putInt("was", s.target.getId());
			t.putInt("rest", AuraConfig.HUNTER_STUDY_REST_SECONDS * 20);
		}
		Net.send(player, "hunspots", t);
	}

	// ---- breaking

	/** What the client aimed at when it clicked, if that can be true: between its picture and ours lie a few ticks. */
	int claimed(LivingEntity e) {
		if (study == null || claimZone < 0 || claimId != e.getId() || now() - claimAt > 1) return -1;
		int zone = claimZone;
		claimZone = -1;
		Vec3 eye = player.getEyePosition(), dir = player.getLookAngle();
		double slack = 0.25 + Math.min(0.5, e.getDeltaMovement().horizontalDistance() * (3 + player.connection.latency() / 50.0));
		for (HunterSpots.Point p : study.points) {
			Vec3 at = HunterSpots.at(p, e.position(), e.yBodyRot, e.getBbWidth(), e.getBbHeight());
			if (p.zone() == zone && (study.gone >> zone & 1) == 0 && HunterSpots.miss(at, eye, dir) <= p.r() + slack && HunterSpots.near(at, eye, e.getBoundingBox().inflate(0.15), e.getBbWidth() + 0.3f)) return zone;
		}
		return -1;
	}

	float sharpBite() {
		return sharp >= AuraConfig.HUNTER_BLUNT ? 1 : AuraConfig.HUNTER_BITE_BLUNT;
	}

	/** A full hit with the blade wears it down, on an enemy only. */
	void wear(LivingEntity e) {
		if (HunterGear.blade(player.getMainHandItem()) && Aura.enemy(player, e)) wear(AuraConfig.HUNTER_WEAR_HIT);
	}

	private void wear(float amount) {
		boolean was = sharp >= AuraConfig.HUNTER_BLUNT;
		sharp = Mth.clamp(sharp - Math.max(0, amount), 0, 1);
		sharpAt = now();
		if (was && sharp < AuraConfig.HUNTER_BLUNT) play(SoundEvents.ANVIL_LAND, 0.15f, 1.9f);
	}

	/** A hit of ours met this spot. */
	void bite(int zone, float amount) {
		Study s = study;
		if (s == null || (s.gone >> zone & 1) != 0 || !s.target.isAlive() || !Aura.enemy(player, s.target)) return;
		s.bitten[zone] += Math.max(0, amount);
		LivingEntity e = s.target;
		Vec3 at = spot(s, zone, player.getEyePosition());
		ServerLevel l = player.serverLevel();
		if (s.bitten[zone] < 0.999f) {
			l.playSound(null, at.x, at.y, at.z, SoundEvents.TURTLE_EGG_CRACK, SoundSource.PLAYERS, 0.9f, 0.8f + 0.3f * s.bitten[zone]);
			Aura.particles(l, ParticleTypes.CRIT, at.x, at.y, at.z, 5, 0.05, 0.05, 0.05, 0.25);
			sendStudy(s, true);
			return;
		}
		s.gone |= 1 << zone;
		if (HunterGear.blade(player.getMainHandItem())) wear(AuraConfig.HUNTER_WEAR_BREAK);
		HunterWounds.inflict(e, player, zone);
		l.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.8f);
		l.playSound(null, at.x, at.y, at.z, SoundEvents.TURTLE_EGG_BREAK, SoundSource.PLAYERS, 1, 0.6f);
		l.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8f, 0.7f);
		Aura.particles(l, ParticleTypes.CRIT, at.x, at.y, at.z, 16, 0.08, 0.08, 0.08, 0.6);
		Aura.particles(l, ParticleTypes.WAX_ON, at.x, at.y, at.z, 10, 0.12, 0.12, 0.12, 3);
		sendStudy(s, true);
		if (real(e)) {
			feat("break", 1);
			CompoundTag mine = mine();
			String kind = EntityType.getKey(e.getType()).toString();
			CompoundTag kinds = mine.getCompound("kinds");
			kinds.putBoolean(kind, true);
			mine.put("kinds", kinds);
			credit();
		}
	}

	/** Counts for a feat: a live enemy with a will of its own. Friends, own minions and dummies do not. */
	private boolean real(LivingEntity e) {
		return e instanceof Mob m && !m.isNoAi() && (e instanceof Enemy || m.getTarget() != null) && Aura.enemy(player, e);
	}

	private static Vec3 spot(Study s, int zone, Vec3 eye) {
		Vec3 best = s.target.getBoundingBox().getCenter();
		double d = Double.MAX_VALUE;
		for (HunterSpots.Point p : s.points) {
			if (p.zone() != zone) continue;
			Vec3 at = HunterSpots.at(p, s.target.position(), s.target.yBodyRot, s.target.getBbWidth(), s.target.getBbHeight());
			if (at.distanceToSqr(eye) < d) {
				d = at.distanceToSqr(eye);
				best = at;
			}
		}
		return best;
	}

	private CompoundTag mine() {
		CompoundTag all = Store.of(player), t = all.getCompound("hunter");
		all.put("hunter", t);
		return t;
	}

	/** Kinds met before the feat was open count as well, or somebody could run out of new ones. */
	private void credit() {
		PlayerClass.Feat f = Classes.next(player, PlayerClass.HUNTER);
		if (f == null || !f.id().equals("kinds")) return;
		CompoundTag t = mine();
		int have = t.getCompound("kinds").size(), counted = t.getInt("counted");
		if (have <= counted) return;
		t.putInt("counted", have);
		feat("kinds", have - counted);
	}

	// ---- sharpness

	private void whet() {
		long at = now() - whetAt;
		// the sneak key's own packet may come a moment after the click
		if (!player.isShiftKeyDown() && at > 3 || player.getInventory().selected != slot || !HunterGear.blade(player.getMainHandItem()) || !MovesApi.impl.able(player)) {
			unwhet();
			return;
		}
		if (at % 8 == 1) {
			play(SoundEvents.GRINDSTONE_USE, 0.9f, 1.25f + 0.1f * (at / 8));
			Vec3 v = player.getEyePosition().add(player.getLookAngle().scale(0.7)).add(0, -0.45, 0);
			Aura.particles(player.serverLevel(), ParticleTypes.CRIT, v.x, v.y, v.z, 5, 0.12, 0.05, 0.12, 0.2);
			// loud: whoever has nobody to chase comes to see
			for (Monster m : player.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(10, 5, 10), m -> m.getTarget() == null && !m.isNoAi() && !Aura.boss(m)))
				m.getNavigation().moveTo(player, 1);
		}
		if (at < Math.max(1, AuraConfig.HUNTER_WHET_TICKS)) return;
		sharp = 1;
		sharpAt = now();
		whetAt = -1;
		play(SoundEvents.ANVIL_USE, 0.25f, 1.9f);
		play(SoundEvents.AMETHYST_BLOCK_CHIME, 1, 1.6f);
	}

	private void unwhet() {
		if (whetAt < 0) return;
		whetAt = -1;
		MovesApi.impl.showMove(player, Move.NONE, null);
	}

	@Override
	protected void incoming(LivingIncomingDamageEvent event) {
		if (event.getAmount() > 0) unwhet();
	}

	// ---- Big Swing

	private boolean mayCharge() {
		return level() >= 2 && HunterGear.axe(player.getMainHandItem()) && !HunterGear.acts(player, player.getOffhandItem()) && MovesApi.impl.able(player) && !player.isUsingItem();
	}

	private void quiet() {
		chargeAt = -1;
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(CHARGE);
	}

	private void uncharge() {
		if (chargeAt < 0) return;
		quiet();
		MovesApi.impl.showMove(player, Move.NONE, null);
	}

	private void swing() {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle(), flat = Vec3.directionFromRotation(0, player.getYRot());
		double reach = player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + AuraConfig.HUNTER_SWING_REACH, cos = Math.cos(Math.toRadians(Mth.clamp(AuraConfig.HUNTER_SWING_ANGLE, 1, 180)));
		float power = perfect ? 1 : AuraConfig.HUNTER_SWING_EARLY;
		boolean any = false;
		for (LivingEntity e : new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach + 1), e -> e != player && e.isAlive()))) {
			AABB box = e.getBoundingBox();
			if (box.distanceToSqr(eye) > reach * reach || !player.hasLineOfSight(e) || !Aura.enemy(player, e)) continue;
			boolean aimed = box.inflate(0.2).clip(eye, eye.add(look.scale(reach + 1))).isPresent();
			Vec3 to = e.position().subtract(player.position()).multiply(1, 0, 1);
			if (!aimed && to.length() > 0.6 + e.getBbWidth() / 2 && to.normalize().dot(flat) < cos) continue;
			// the wide part of it leaves everybody alone who has no part in the fight: villagers, cows, a friend without a party
			if (!aimed && !prey(e)) continue;
			// before the hit: it moves them
			int zone = -1;
			if (perfect && study != null && study.target == e) {
				zone = claimed(e);
				if (zone < 0) zone = study.at(eye, look, aimed ? 0.35 : 0.6);
			}
			boolean reads = study != null && study.target == e;
			if (!MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, AuraConfig.HUNTER_SWING_DAMAGE * power, AuraConfig.HUNTER_SWING_BALANCE * power)) continue;
			any = true;
			Vec3 away = to.lengthSqr() < 1.0E-4 ? flat : to.normalize();
			if (e.isAlive()) MovesApi.impl.shove(e, away.scale(Aura.boss(e) ? 0.15 : 0.55 * power).add(0, Aura.boss(e) ? 0 : 0.22 * power, 0));
			if (perfect) MovesApi.impl.watch(e, player);
			if (zone >= 0) bite(zone, 1);
			// whoever only stands beside it is not looked at
			else if (perfect && aimed && !reads) noted(e);
			Vec3 c = box.getCenter();
			Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 8, 0.15, 0.2, 0.15, 0.4);
		}
		Vec3 m = eye.add(flat.scale(1.4)).add(0, -0.4, 0);
		Aura.particles(player.serverLevel(), ParticleTypes.SWEEP_ATTACK, m.x, m.y, m.z, 1, 0, 0, 0, 0);
		if (perfect) for (int i = -1; i <= 1; i += 2) {
			Vec3 s = eye.add(Vec3.directionFromRotation(0, player.getYRot() + 50 * i).scale(1.5)).add(0, -0.4 - 0.2 * i, 0);
			Aura.particles(player.serverLevel(), ParticleTypes.SWEEP_ATTACK, s.x, s.y, s.z, 1, 0, 0, 0, 0);
		}
		if (any) {
			wear(AuraConfig.HUNTER_WEAR_HIT * 2);
			play(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9f, 0.7f);
			if (perfect) play(SoundEvents.MACE_SMASH_AIR, 0.8f, 0.8f);
		}
	}

	// ---- Power Shot

	/** The string is let go: was it held long enough? The arrow itself comes a moment later, see {@link HunterBow}. */
	void loosed() {
		// two ticks of mercy: the client counts its own ticks
		powerAt = level() >= 2 && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND && HunterGear.longbow(player.getUseItem())
				&& player.getTicksUsingItem() >= HunterGear.DRAWN + Math.max(1, AuraConfig.HUNTER_BOW_HOLD_TICKS) - 2 && now() >= bowReady - 2 && MovesApi.impl.able(player) ? now() : -1;
	}

	/** Is this the strong arrow? Only the first one of a draw: with more on the string that is the middle one. */
	boolean strong(AbstractArrow a) {
		if (powerAt != now() || !a.isCritArrow() || a.getWeaponItem() == null || !HunterGear.longbow(a.getWeaponItem())) return false;
		powerAt = -1;
		bowReady = now() + AuraConfig.HUNTER_BOW_REST_TICKS;
		CompoundTag t = new CompoundTag();
		t.putInt("r", AuraConfig.HUNTER_BOW_REST_TICKS);
		Net.send(player, "hunbow", t);
		MovesApi.impl.showMove(player, Move.BOW_POWER, null);
		play(SoundEvents.CROSSBOW_SHOOT, 0.9f, 0.7f);
		play(SoundEvents.WIND_CHARGE_THROW, 0.7f, 0.6f);
		return true;
	}

	// ---- finisher

	/** The finisher is in the air: no other hit until it lands. */
	boolean cleaving() {
		return finishAt >= 0;
	}

	@Override
	protected boolean canFinish(LivingEntity e) {
		return finishAt < 0 && swingAt < 0 && HunterGear.blade(player.getMainHandItem()) && !(e.getUUID().equals(finished) && now() < finishedUntil);
	}

	@Override
	protected void finish(LivingEntity e) {
		finishAt = now() + Move.FINISH_CLEAVE.contact;
		finishOn = e;
		whetAt = -1;
		quiet();
		eye(null);
		player.resetAttackStrengthTicker();
		MovesApi.impl.showMove(player, Move.FINISH_CLEAVE, e);
		play(SoundEvents.PLAYER_ATTACK_SWEEP, 0.8f, 0.55f);
	}

	private void cleave() {
		LivingEntity e = finishOn;
		finishAt = -1;
		finishOn = null;
		if (e == null || !MovesApi.impl.able(player) || !HunterGear.blade(player.getMainHandItem())) return;
		boolean reads = study != null && study.target == e;
		// before the hit: it moves them
		int zone = reads ? nearest(study) : -1;
		if (!finisherHit(e)) return;
		// what breaks now may daze them again: no finisher after a finisher
		finished = e.getUUID();
		finishedUntil = now() + AuraConfig.HUNTER_FINISH_AGAIN_TICKS;
		wear(AuraConfig.HUNTER_WEAR_HIT * 2);
		play(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9f, 0.6f);
		play(SoundEvents.MACE_SMASH_AIR, 0.9f, 0.7f);
		if (!e.isAlive()) return;
		Vec3 to = e.position().subtract(player.position()).multiply(1, 0, 1);
		to = to.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, player.getYRot()) : to.normalize();
		boolean boss = Aura.boss(e);
		MovesApi.impl.shove(e, to.scale(AuraConfig.HUNTER_FINISH_PUSH * (boss ? 0.3 : 1)).add(0, boss ? 0 : 0.12, 0));
		if (zone >= 0) bite(zone, 1);
		else if (!reads && !HunterWounds.resting(e)) learn(e);
	}

	/** The whole spot nearest to the aim, however far off. */
	private int nearest(Study s) {
		Vec3 eye = player.getEyePosition(), dir = player.getLookAngle();
		int best = -1;
		double miss = Double.MAX_VALUE;
		for (HunterSpots.Point p : s.points) {
			if ((s.gone >> p.zone() & 1) != 0) continue;
			double d = HunterSpots.miss(HunterSpots.at(p, s.target.position(), s.target.yBodyRot, s.target.getBbWidth(), s.target.getBbHeight()), eye, dir) - p.r();
			if (d < miss) {
				miss = d;
				best = p.zone();
			}
		}
		return best;
	}

	// ---- trophies

	@Override
	protected void killed(LivingEntity e, LivingDeathEvent event) {
		if (study == null || study.target != e || study.gone == 0 || e.getMaxHealth() < AuraConfig.HUNTER_TROPHY_HEALTH || e instanceof Player || !(e instanceof Mob m) || m.isNoAi()) return;
		mine().putString("trophy", BuiltInRegistries.ITEM.getKey(trophy(e)).toString());
		sendTrophy(null);
	}

	private static final Map<EntityType<?>, Item> SIGNS = Map.ofEntries(Map.entry(EntityType.ZOMBIE, Items.ZOMBIE_HEAD), Map.entry(EntityType.HUSK, Items.ZOMBIE_HEAD), Map.entry(EntityType.ZOMBIE_VILLAGER, Items.ZOMBIE_HEAD),
			Map.entry(EntityType.DROWNED, Items.NAUTILUS_SHELL), Map.entry(EntityType.SKELETON, Items.SKELETON_SKULL), Map.entry(EntityType.STRAY, Items.SKELETON_SKULL), Map.entry(EntityType.BOGGED, Items.SKELETON_SKULL),
			Map.entry(EntityType.WITHER_SKELETON, Items.WITHER_SKELETON_SKULL), Map.entry(EntityType.WITHER, Items.WITHER_SKELETON_SKULL), Map.entry(EntityType.CREEPER, Items.CREEPER_HEAD),
			Map.entry(EntityType.PIGLIN, Items.PIGLIN_HEAD), Map.entry(EntityType.PIGLIN_BRUTE, Items.PIGLIN_HEAD), Map.entry(EntityType.ZOMBIFIED_PIGLIN, Items.PIGLIN_HEAD), Map.entry(EntityType.ENDER_DRAGON, Items.DRAGON_HEAD),
			Map.entry(EntityType.SPIDER, Items.SPIDER_EYE), Map.entry(EntityType.CAVE_SPIDER, Items.FERMENTED_SPIDER_EYE), Map.entry(EntityType.ENDERMAN, Items.ENDER_EYE), Map.entry(EntityType.BLAZE, Items.BLAZE_ROD),
			Map.entry(EntityType.BREEZE, Items.BREEZE_ROD), Map.entry(EntityType.GHAST, Items.GHAST_TEAR), Map.entry(EntityType.PHANTOM, Items.PHANTOM_MEMBRANE), Map.entry(EntityType.SLIME, Items.SLIME_BALL),
			Map.entry(EntityType.MAGMA_CUBE, Items.MAGMA_CREAM), Map.entry(EntityType.WITCH, Items.GLASS_BOTTLE), Map.entry(EntityType.VINDICATOR, Items.IRON_AXE), Map.entry(EntityType.PILLAGER, Items.CROSSBOW),
			Map.entry(EntityType.EVOKER, Items.TOTEM_OF_UNDYING), Map.entry(EntityType.RAVAGER, Items.GOAT_HORN), Map.entry(EntityType.GUARDIAN, Items.PRISMARINE_SHARD), Map.entry(EntityType.ELDER_GUARDIAN, Items.HEART_OF_THE_SEA),
			Map.entry(EntityType.WARDEN, Items.ECHO_SHARD), Map.entry(EntityType.HOGLIN, Items.LEATHER), Map.entry(EntityType.ZOGLIN, Items.ROTTEN_FLESH), Map.entry(EntityType.IRON_GOLEM, Items.POPPY));

	private static Item trophy(LivingEntity e) {
		Item i = SIGNS.get(e.getType());
		if (i != null) return i;
		return e instanceof net.minecraft.world.entity.monster.Zombie ? Items.ZOMBIE_HEAD : e instanceof net.minecraft.world.entity.monster.AbstractSkeleton ? Items.SKELETON_SKULL : Items.BONE;
	}

	/** To one player, or to everybody around. */
	void sendTrophy(@Nullable ServerPlayer to) {
		String item = level() >= 3 ? mine().getString("trophy") : "";
		if (item.isEmpty()) return;
		CompoundTag t = new CompoundTag();
		t.putInt("id", player.getId());
		t.putString("i", item);
		if (to == null) Net.sendTracking(player, "huntrophy", t);
		else Net.send(to, "huntrophy", t);
	}

	// ---- tests

	/** The dev command only: a blunt weapon for a picture. */
	@Override
	protected void perform(String action) {
		if (action.equals("blunt")) setSharp(0.1f);
		else super.perform(action);
	}

	void setSharp(float value) {
		sharp = Mth.clamp(value, 0, 1);
		sharpAt = now();
	}

	@Override
	protected String state() {
		return String.format(Locale.ROOT, "sharp %.2f, eyeing %s %d, study %s gone %d, whet %s, charge %s, finish %s, known %d, trophy '%s', kinds %d", sharp, eyeing == null ? "-" : eyeing.getName().getString(), eyed,
				study == null ? "-" : study.target.getName().getString(), study == null ? 0 : study.gone, whetAt >= 0, chargeAt >= 0, finishAt >= 0, known.size(), mine().getString("trophy"), mine().getCompound("kinds").size());
	}
}
