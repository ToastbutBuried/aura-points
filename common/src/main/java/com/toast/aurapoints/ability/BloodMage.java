package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Mage's Blood Mage branch (5.89.0): health is the currency. Not the Blood aura, which makes others bleed.
 * <ul>
 * <li>Blood Lance (staff right-click): paid with health, never mana. Hold = more health for a harder hit.</li>
 * <li>Blood Boil (key 1): the target's blood boils. If it keeps moving (falling counts) it bursts over it and everyone
 * next to it; if it holds still it only takes half. Or get purified.</li>
 * <li>Blood Ward (key 2, Toast 2026-12-20): for a moment an enemy's hit does no damage and heals you. Whether you heal is up
 * to them, so it is made to be seen: turning blood crystals and rings round the caster.</li>
 * <li>Blood Pact (key 3): links you with an ally or an enemy and evens out your shares of health, both ways.</li>
 * <li>Borrowed Time (Ultimate): nothing hurts you for a few seconds; after that you owe all of it, less what you dealt.</li>
 * <li>Passive Last Drop: the lower your health, the harder your spells hit. And a spell you lack the mana for takes the
 * rest from your health (Mage.spendFlat / drainFlat ask {@link #pays}).</li>
 * </ul>
 * Paying health never takes the last MAGE_BLOOD_MIN_HEALTH. Numbers are drafts (AuraConfig MAGE_BLOOD_*).
 */
public final class BloodMage {

	private BloodMage() {
	}

	public static final int BLOOD = 0xC8102E, DARK = 0x6E0A18, BRIGHT = 0xFF5A66;

	public static final ResourceKey<DamageType> DEBT_DAMAGE =
			ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "blood_debt"));
	public static final ResourceKey<DamageType> PACT_DAMAGE =
			ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "blood_pact"));

	/** Dev test: fake players aren't in the player list, so lookups check here first (BloodMageDevTest). */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	private static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer t = TEST_PLAYERS.get(id);
		return t != null ? t : server.getPlayerList().getPlayer(id);
	}

	static boolean isBlood(ServerPlayer p) {
		return p.getServer() != null && Branch.is(p, Branch.BLOOD_MAGE) && Mage.data(p).aura == AuraType.MAGE;
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static String hearts(double health) {
		return String.format(Locale.ROOT, "%.1f", health / 2);
	}

	// ---------------------------------------------------------------
	// Paying with health
	// ---------------------------------------------------------------

	/** Takes {@code health} from the caster's own (no armor, no hit). False if it would leave less than MAGE_BLOOD_MIN_HEALTH. */
	static boolean payHealth(ServerPlayer p, double health) {
		if (health <= 0 || Mage.free(p)) return true;
		if (p.getHealth() - health < Math.max(1.0, AuraConfig.MAGE_BLOOD_MIN_HEALTH)) return false;
		p.setHealth((float) (p.getHealth() - health));
		return true;
	}

	/** Mage.spendFlat / drainFlat: a Blood Mage {@code missing} mana short pays the rest with health. True = paid. */
	static boolean pays(ServerPlayer p, double missing) {
		if (!isBlood(p) || AuraConfig.MAGE_BLOOD_HEALTH_PER_MANA <= 0) return false;
		if (!payHealth(p, missing * AuraConfig.MAGE_BLOOD_HEALTH_PER_MANA)) return false;
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), AuraFx.dust(BLOOD, 0.9f), c.x, c.y, c.z, 4, 0.25, 0.3, 0.25, 0);
		return true;
	}

	/** Last Drop (passive): what a Blood Mage's spell damage is multiplied with, 1 at full health. */
	static float power(ServerPlayer p) {
		if (!isBlood(p) || !AuraAbilities.hasAbility(Mage.data(p), Ability.LAST_DROP)) return 1f;
		double missing = 1 - Mth.clamp(p.getHealth() / Math.max(1f, p.getMaxHealth()), 0, 1);
		return (float) (1 + Math.max(0, AuraConfig.MAGE_BLOOD_LAST_DROP_BONUS) * missing);
	}

	// ---------------------------------------------------------------
	// Blood Lance (staff)
	// ---------------------------------------------------------------

	/** The staff was pressed: the lance's price in health, or a word why not. */
	static boolean lancePress(ServerPlayer p) {
		if (payHealth(p, Mage.price(p, Ability.BLOOD_LANCE, AuraConfig.MAGE_BLOOD_LANCE_HEALTH))) return true;
		say(p, "Too little blood left", ChatFormatting.RED);
		return false;
	}

	/** One held tick past the hold time: more health goes in. False = none left to give (it fires). */
	static boolean lanceCharge(ServerPlayer p, Vec3 tip, int t) {
		if (!payHealth(p, Mage.price(p, Ability.BLOOD_LANCE, AuraConfig.MAGE_BLOOD_LANCE_DRAIN_HEALTH))) return false;
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		double f = (t % 8) / 8.0;
		Vec3 at = c.lerp(tip, f);
		// blood runs from the chest up into the crystal
		AuraFx.particles(level, AuraFx.dust(BLOOD, 0.9f), at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0);
		AuraFx.particles(level, AuraFx.dust(BRIGHT, 0.7f), tip.x, tip.y, tip.z, 1, 0.06, 0.06, 0.06, 0);
		if (t % 10 == 0) sound(level, tip, AuraSounds.WARDEN_HEARTBEAT.value(), 0.7f, 1.4f);
		return true;
	}

	/** {@code charge} 0 (a tap) .. 1 (held to the end). */
	static void fireLance(ServerPlayer p, double charge, Vec3 tip, long now) {
		ServerLevel level = p.serverLevel();
		double range = Math.max(4, AuraConfig.MAGE_BLOOD_LANCE_RANGE);
		LivingEntity target = Mage.lockOn(p, range);
		Vec3 end;
		if (target == null) {
			Vec3 eye = p.getEyePosition();
			end = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		} else end = AuraFx.chest(target);
		float size = (float) (0.9 + charge * 0.9);
		int n = Math.max(4, (int) (end.distanceTo(tip) * 4));
		AuraFx.line(level, tip, end, AuraFx.dust(BLOOD, size), n);
		if (charge > 0) AuraFx.line(level, tip, end, AuraFx.dust(BRIGHT, size * 0.5f), n / 2);
		if (target != null) {
			Mage.hit(p, target, (float) Mth.lerp(charge, AuraConfig.MAGE_BLOOD_LANCE_DAMAGE, AuraConfig.MAGE_BLOOD_LANCE_CHARGED_DAMAGE));
			AuraFx.particles(level, ParticleTypes.DAMAGE_INDICATOR, end.x, end.y, end.z, 3 + (int) (charge * 6), 0.2, 0.25, 0.2, 0.1);
			sound(level, end, AuraSounds.PLAYER_ATTACK_STRONG.value(), 0.8f, charge > 0 ? 0.7f : 1.1f);
		}
		sound(level, tip, AuraSounds.TRIDENT_THROW.value(), 0.8f, charge > 0 ? 0.7f : 1.2f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charge > 0 ? 1 : 0);
		AuraAbilities.markUsed(p, Ability.BLOOD_LANCE, now);
	}

	// ---------------------------------------------------------------
	// Blood Boil (key 1)
	// ---------------------------------------------------------------

	private static final class Boil {
		final UUID owner;
		final LivingEntity target;
		final long counts;
		long ends;
		/** Where it was a tick ago, and the blocks it moved since it counts. */
		Vec3 last;
		double moved;
		int beat;

		Boil(UUID owner, LivingEntity target, long now, int ticks) {
			this.owner = owner;
			this.target = target;
			this.counts = now + Math.max(0, AuraConfig.MAGE_BLOOD_BOIL_GRACE_TICKS);
			this.ends = now + ticks;
			this.last = target.position();
		}
	}

	private static final List<Boil> BOILS = new ArrayList<>();

	static boolean boilPress(ServerPlayer p, long now) {
		if (!isBlood(p) || Mage.busy(p) || !Mage.castReady(p, now) || !Mage.wandReady(p)) return false;
		LivingEntity t = Mage.lockOn(p, Math.max(4, AuraConfig.MAGE_BLOOD_BOIL_RANGE));
		if (t == null) {
			say(p, "Look at whose blood should boil", ChatFormatting.GRAY);
			return false;
		}
		for (Boil b : BOILS) {
			if (b.target == t) {
				say(p, "Their blood is boiling already", ChatFormatting.GRAY);
				return false;
			}
		}
		if (!Mage.spend(p, Mage.price(p, Ability.BLOOD_BOIL, AuraConfig.MAGE_BLOOD_BOIL_COST))) return false;
		Mage.casted(p, now);
		boil(p, t, now);
		AuraAbilities.markUsed(p, Ability.BLOOD_BOIL, now);
		return true;
	}

	private static void boil(ServerPlayer p, LivingEntity t, long now) {
		int ticks = Math.max(10, AuraConfig.MAGE_BLOOD_BOIL_TICKS);
		BOILS.add(new Boil(p.getUUID(), t, now, ticks));
		SpellMark.put(t, SpellMark.Kind.BOIL, ticks);
		ServerLevel level = p.serverLevel();
		AuraFx.line(level, Mage.tipPointed(p), AuraFx.chest(t), AuraFx.dust(DARK, 0.9f), 16);
		sound(level, AuraFx.chest(t), AuraSounds.WARDEN_HEARTBEAT.value(), 1.2f, 0.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
	}

	/** False once it burst, cooled down (or can't any more). */
	private static boolean tickBoil(MinecraftServer server, Boil b, long now) {
		ServerPlayer p = online(server, b.owner);
		LivingEntity t = b.target;
		if (p == null || t.isRemoved() || !t.isAlive() || p.level() != t.level()) {
			SpellMark.clear(t, SpellMark.Kind.BOIL);
			return false;
		}
		ServerLevel level = (ServerLevel) t.level();
		Vec3 at = t.position();
		if (now >= b.counts) b.moved += at.distanceTo(b.last);
		b.last = at;
		double heat = b.moved / Math.max(0.5, t instanceof ServerPlayer ? AuraConfig.MAGE_BLOOD_BOIL_MOVE_BLOCKS : AuraConfig.MAGE_BLOOD_BOIL_MOB_MOVE_BLOCKS);
		double r = Math.max(0.5, AuraConfig.MAGE_BLOOD_BOIL_RADIUS);
		if (heat < 1 && now < b.ends) {
			// bubbling faster the more they move; from a third of the way on the burst's reach lies on the ground
			int every = heat > 0.66 ? 1 : heat > 0.33 ? 2 : 4;
			if (now % every == 0) AuraFx.particles(level, AuraFx.dust(now % 2 == 0 ? BLOOD : BRIGHT, 1.0f), t.getX(), t.getY() + t.getBbHeight() * 0.7, t.getZ(), 2, t.getBbWidth() * 0.4, t.getBbHeight() * 0.3, t.getBbWidth() * 0.4, 0);
			if (heat > 0.33 && now % 4 == 0) AuraFx.ring(level, t.getX(), t.getY() + 0.1, t.getZ(), r, AuraFx.dust(BLOOD, 1.2f), (int) (r * 10));
			int beat = heat > 0.66 ? 2 : heat > 0.33 ? 1 : 0;
			if (beat > b.beat) {
				b.beat = beat;
				sound(level, AuraFx.chest(t), AuraSounds.WARDEN_HEARTBEAT.value(), 1.3f, beat == 1 ? 1.1f : 1.5f);
			}
			return true;
		}
		SpellMark.clear(t, SpellMark.Kind.BOIL);
		Vec3 c = AuraFx.chest(t);
		if (heat < 1) {
			// held still: it cools down, no burst
			AuraFx.particles(level, AuraFx.dust(DARK, 1.2f), c.x, c.y, c.z, 12, t.getBbWidth() * 0.4, t.getBbHeight() * 0.25, t.getBbWidth() * 0.4, 0);
			sound(level, c, AuraSounds.PLAYER_SPLASH_HIGH_SPEED.value(), 0.6f, 1.3f);
			if (Handhelds.enemy(p, t)) {
				HitOrigin.mark(t, c);
				Mage.hit(p, t, AuraConfig.MAGE_BLOOD_BOIL_STILL_DAMAGE);
			}
			return false;
		}
		AuraFx.burst(level, c.x, c.y, c.z, AuraFx.dust(BLOOD, 1.8f), 40, r * 0.35, 0);
		AuraFx.ring(level, t.getX(), t.getY() + 0.1, t.getZ(), r, AuraFx.dust(BRIGHT, 1.5f), (int) (r * 14));
		AuraFx.particles(level, ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, 8, 0.4, 0.4, 0.4, 0.2);
		sound(level, c, AuraSounds.GENERIC_EXPLODE.value(), 0.6f, 1.6f);
		sound(level, c, AuraSounds.PLAYER_SPLASH_HIGH_SPEED.value(), 1.4f, 0.6f);
		List<LivingEntity> near = Handhelds.enemies(p, level, c, r);
		if (Handhelds.enemy(p, t)) {
			HitOrigin.mark(t, c);
			Mage.hit(p, t, AuraConfig.MAGE_BLOOD_BOIL_DAMAGE);
		}
		for (LivingEntity e : near) if (e != t) Mage.hit(p, e, AuraConfig.MAGE_BLOOD_BOIL_SPLASH);
		return false;
	}

	/** Purify (Healer) cools the blood: no damage, and a Pact on them breaks. */
	public static boolean purify(LivingEntity e) {
		boolean any = BOILS.removeIf(b -> b.target == e);
		if (any) SpellMark.clear(e, SpellMark.Kind.BOIL);
		for (Pact k : new ArrayList<>(PACTS.values())) {
			if (k.target != e) continue;
			PACTS.remove(k.owner);
			SpellMark.clear(e, SpellMark.Kind.PACT);
			any = true;
		}
		return any;
	}

	// ---------------------------------------------------------------
	// Blood Ward (key 2)
	// ---------------------------------------------------------------

	private static final class Ward {
		final long until;
		float healed;
		long lastHeal = Long.MIN_VALUE / 2;
		final List<Display.BlockDisplay> crystals = new ArrayList<>();

		Ward(long until) {
			this.until = until;
		}
	}

	private static final Map<UUID, Ward> WARDS = new HashMap<>();
	private static final Map<UUID, Long> WARD_LOCKOUT = new HashMap<>();
	private static final int CRYSTALS = 5;

	public static boolean warded(ServerPlayer p) {
		return WARDS.containsKey(p.getUUID());
	}

	static boolean wardPress(ServerPlayer p, long now) {
		if (!isBlood(p) || Mage.busy(p) || WARDS.containsKey(p.getUUID()) || !Mage.castReady(p, now) || !Mage.wandReady(p)) return false;
		Long lock = WARD_LOCKOUT.get(p.getUUID());
		if (lock != null && now < lock && !AuraAbilities.cooldownsDisabled(p)) {
			say(p, "Blood Ward again in " + (int) Math.ceil((lock - now) / 20.0) + "s", ChatFormatting.RED);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.BLOOD_WARD, AuraConfig.MAGE_BLOOD_WARD_COST))) return false;
		Mage.casted(p, now);
		int ticks = Math.max(5, AuraConfig.MAGE_BLOOD_WARD_TICKS);
		Ward w = new Ward(now + ticks);
		WARDS.put(p.getUUID(), w);
		WARD_LOCKOUT.put(p.getUUID(), now + ticks + Math.max(0, AuraConfig.MAGE_BLOOD_WARD_LOCKOUT_TICKS));
		ServerLevel level = p.serverLevel();
		for (int i = 0; i < CRYSTALS; i++) {
			Display.BlockDisplay d = Props.spawn(level, crystalSpot(p, i, now), Blocks.REDSTONE_BLOCK.defaultBlockState(),
					Props.cube(new Vector3f(), 0.26f, new Quaternionf().rotateXYZ(0.7f, i, 0.6f)), ticks + 20, 2);
			Props.glow(d);
			w.crystals.add(d);
		}
		AuraFx.telegraph(p, BLOOD, 1.6);
		sound(level, p.position(), AuraSounds.RESPAWN_ANCHOR_CHARGE.value(), 1.2f, 0.7f);
		sound(level, p.position(), AuraSounds.BEACON_ACTIVATE.value(), 0.8f, 1.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 3);
		AuraAbilities.markUsed(p, Ability.BLOOD_WARD, now);
		return true;
	}

	/** The crystals circle at chest and hip height, wide enough to read from across an arena. */
	private static Vec3 crystalSpot(ServerPlayer p, int i, long now) {
		double a = now * 0.22 + i * Math.PI * 2 / CRYSTALS;
		return p.position().add(Math.cos(a) * 1.15, 0.95 + 0.3 * Math.sin(now * 0.15 + i * 2.1), Math.sin(a) * 1.15);
	}

	private static boolean tickWard(ServerPlayer p, Ward w, long now) {
		if (!p.isAlive() || p.isSpectator() || !isBlood(p) || now >= w.until) return false;
		ServerLevel level = p.serverLevel();
		for (int i = 0; i < w.crystals.size(); i++) {
			Display.BlockDisplay d = w.crystals.get(i);
			if (d.level() != level) return false;
			Props.move(d, crystalSpot(p, i, now));
		}
		if (now % 2 == 0) {
			AuraFx.ring(level, p.getX(), p.getY() + 0.08, p.getZ(), 1.15, AuraFx.dust(BLOOD, 1.3f), 14);
			AuraFx.ring(level, p.getX(), p.getY() + 1.9, p.getZ(), 0.55, AuraFx.dust(BRIGHT, 0.9f), 8);
		}
		if (now % 10 == 0) sound(level, p.position(), AuraSounds.WARDEN_HEARTBEAT.value(), 1.0f, 1.2f);
		return true;
	}

	private static void endWard(ServerPlayer p, Ward w) {
		for (Display.BlockDisplay d : w.crystals) Props.remove(d);
		if (p == null) return;
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(level, AuraFx.dust(DARK, 1.2f), c.x, c.y, c.z, 20, 0.7, 0.5, 0.7, 0);
		sound(level, c, AuraSounds.GLASS_BREAK.value(), 0.9f, 0.7f);
		sound(level, c, AuraSounds.BEACON_DEACTIVATE.value(), 0.7f, 1.5f);
	}

	/**
	 * A hit on someone with their Ward up (LivingDamageEvent.Pre): an enemy's does nothing and heals them instead,
	 * WARD_HEAL_SHARE of it, at most WARD_HIT_CAP; after WARD_MAX_HEAL in all the Ward breaks. Falls, fire, poison
	 * and a teammate's hits go through as ever.
	 */
	public static float onWard(ServerPlayer victim, float damage, DamageSource source) {
		Ward w = WARDS.get(victim.getUUID());
		if (w == null || source == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
		long now = victim.getServer().getTickCount();
		if (now >= w.until || !(source.getEntity() instanceof LivingEntity by) || by == victim) return damage;
		if (by instanceof ServerPlayer mate && Allies.allied(victim, mate)) return damage;
		// two hits in half a second: the second is stopped too, but heals nothing
		if (now - w.lastHeal < Math.max(0, AuraConfig.MAGE_BLOOD_WARD_HEAL_GAP_TICKS)) return 0;
		w.lastHeal = now;
		double left = Math.max(0, AuraConfig.MAGE_BLOOD_WARD_MAX_HEAL - w.healed);
		float heal = (float) Math.min(left, Math.min(Math.max(0, AuraConfig.MAGE_BLOOD_WARD_HIT_CAP), damage * Math.max(0, AuraConfig.MAGE_BLOOD_WARD_HEAL_SHARE)));
		w.healed += heal;
		ServerLevel level = victim.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		if (by.level() == level) AuraFx.line(level, AuraFx.chest(by), c, AuraFx.dust(BRIGHT, 1.1f), 14);
		AuraFx.particles(level, ParticleTypes.HEART, c.x, c.y + 0.8, c.z, 4, 0.4, 0.2, 0.4, 0);
		AuraFx.particles(level, AuraFx.dust(BRIGHT, 1.6f), c.x, c.y, c.z, 24, 0.6, 0.6, 0.6, 0);
		sound(level, c, AuraSounds.RESPAWN_ANCHOR_SET_SPAWN.value(), 0.9f, 1.4f);
		if (by instanceof ServerPlayer hitter) say(hitter, "Blood Ward: your hit healed " + victim.getGameProfile().getName() + "!", ChatFormatting.RED);
		// after the hit is done with: a heal inside the damage event would be overwritten by it
		AuraFx.later(victim.getServer(), 0, () -> {
			if (!victim.isAlive() || heal <= 0) return;
			victim.heal(heal);
			var food = victim.getFoodData();
			food.setSaturation(Math.max(food.getSaturationLevel(), Math.min(food.getFoodLevel(), food.getSaturationLevel() + (float) Math.max(0, AuraConfig.MAGE_BLOOD_WARD_SATURATION))));
		});
		if (w.healed >= AuraConfig.MAGE_BLOOD_WARD_MAX_HEAL - 1.0e-3) {
			WARDS.remove(victim.getUUID());
			endWard(victim, w);
		}
		return 0;
	}

	// ---------------------------------------------------------------
	// Blood Pact (key 3)
	// ---------------------------------------------------------------

	private static final class Pact {
		final UUID owner;
		final LivingEntity target;
		final boolean ally;
		final long until;
		double moved;
		int t;

		Pact(UUID owner, LivingEntity target, boolean ally, long until) {
			this.owner = owner;
			this.target = target;
			this.ally = ally;
			this.until = until;
		}
	}

	private static final Map<UUID, Pact> PACTS = new HashMap<>();
	private static final int PACT_PULSE = 10;

	/** The teammate or party member nearest the crosshair, in sight. */
	private static ServerPlayer lockAlly(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		ServerPlayer best = null;
		double bestDot = Math.cos(Math.toRadians(Math.max(0.5, AuraConfig.MAGE_BOLT_LOCK_DEGREES)));
		for (ServerPlayer mate : p.serverLevel().players()) {
			if (mate == p || !mate.isAlive() || mate.isSpectator() || !Allies.allied(p, mate)) continue;
			Vec3 to = AuraFx.chest(mate).subtract(eye);
			double len = to.length();
			if (len < 1.0e-3 || len > range) continue;
			double dot = to.scale(1 / len).dot(look);
			if (dot <= bestDot || !sees(p, mate)) continue;
			best = mate;
			bestDot = dot;
		}
		return best;
	}

	private static boolean sees(ServerPlayer p, LivingEntity e) {
		return p.serverLevel().clip(new ClipContext(p.getEyePosition(), AuraFx.chest(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	static boolean pactPress(ServerPlayer p, long now) {
		if (!isBlood(p) || Mage.busy(p) || !Mage.castReady(p, now)) return false;
		Pact running = PACTS.remove(p.getUUID());
		if (running != null) {
			endPact(p, running, "You cut the pact");
			Mage.casted(p, now);
			return false;
		}
		if (!Mage.wandReady(p)) return false;
		double range = Math.max(4, AuraConfig.MAGE_BLOOD_PACT_RANGE);
		LivingEntity ally = lockAlly(p, range), t = ally != null ? ally : Mage.lockOn(p, range);
		if (t == null) {
			say(p, "Look at who you want to bind", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.BLOOD_PACT, AuraConfig.MAGE_BLOOD_PACT_COST))) return false;
		Mage.casted(p, now);
		bind(p, t, ally != null, now);
		AuraAbilities.markUsed(p, Ability.BLOOD_PACT, now);
		return true;
	}

	private static void bind(ServerPlayer p, LivingEntity t, boolean ally, long now) {
		int ticks = Math.max(PACT_PULSE, AuraConfig.MAGE_BLOOD_PACT_TICKS);
		PACTS.put(p.getUUID(), new Pact(p.getUUID(), t, ally, now + ticks));
		SpellMark.put(t, SpellMark.Kind.PACT, ticks);
		ServerLevel level = p.serverLevel();
		sound(level, p.position(), AuraSounds.CHAIN_PLACE.value(), 1.0f, 0.7f);
		sound(level, AuraFx.chest(t), AuraSounds.WARDEN_HEARTBEAT.value(), 1.2f, 0.8f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 1);
	}

	private static double pactCap(Pact k) {
		if (k.ally) return AuraConfig.MAGE_BLOOD_PACT_ALLY_CAP;
		if (k.target instanceof ServerPlayer) return AuraConfig.MAGE_BLOOD_PACT_PLAYER_CAP;
		return TimeScale.isBoss(k.target) ? AuraConfig.MAGE_BLOOD_PACT_BOSS_CAP : AuraConfig.MAGE_BLOOD_PACT_MOB_CAP;
	}

	/**
	 * How much health goes from the target to the caster to even out their shares (negative = the other way). Nothing is made
	 * or lost: both end at (a + b) / (maxA + maxB).
	 */
	static double pactMove(double a, double maxA, double b, double maxB) {
		return (a + b) / Math.max(1, maxA + maxB) * maxA - a;
	}

	private static boolean tickPact(ServerPlayer p, Pact k, long now) {
		LivingEntity t = k.target;
		double range = Math.max(4, AuraConfig.MAGE_BLOOD_PACT_RANGE) * 1.25;
		if (!p.isAlive() || p.isSpectator() || !isBlood(p) || !t.isAlive() || t.isRemoved() || t.level() != p.level() || now >= k.until || t.distanceToSqr(p) > range * range
				|| t.isSpectator()) return false;
		ServerLevel level = p.serverLevel();
		k.t++;
		Vec3 a = AuraFx.chest(p), b = AuraFx.chest(t);
		double move = pactMove(p.getHealth(), p.getMaxHealth(), t.getHealth(), t.getMaxHealth());
		if (k.t % 2 == 0) {
			// the cord, and drops running along it to whoever gains
			AuraFx.line(level, a, b, AuraFx.dust(DARK, 0.8f), Math.max(4, (int) (a.distanceTo(b) * 1.5)));
			double f = (k.t % 20) / 20.0;
			Vec3 drop = move >= 0 ? b.lerp(a, f) : a.lerp(b, f);
			AuraFx.particles(level, AuraFx.dust(BRIGHT, 1.3f), drop.x, drop.y, drop.z, 2, 0.04, 0.04, 0.04, 0);
		}
		if (k.t % PACT_PULSE != 0) return true;
		double left = Math.max(0, pactCap(k) - k.moved);
		double flow = Math.min(Math.min(Math.abs(move), Math.max(0, AuraConfig.MAGE_BLOOD_PACT_FLOW)), left);
		if (left <= 1.0e-3) return false;
		if (flow < 0.25) return true;
		float gained;
		if (move > 0) {
			float before = t.getHealth();
			if (k.ally) t.setHealth((float) Math.max(1, before - flow));
			else {
				// exactly this much, whoever it is: no mob factor, no Last Drop, no knockback, and not eaten by the hit before it
				int immune = t.invulnerableTime;
				t.invulnerableTime = 0;
				t.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(PACT_DAMAGE), p), (float) flow);
				t.invulnerableTime = immune;
			}
			gained = Math.min((float) flow, Math.max(0, before - Math.max(0, t.getHealth())));
			if (gained > 0) p.heal(gained);
		} else {
			float give = (float) Math.min(flow, p.getHealth() - 1);
			if (give <= 0) return true;
			p.setHealth(p.getHealth() - give);
			t.heal(give);
			gained = give;
		}
		k.moved += gained;
		if (gained > 0) sound(level, move > 0 ? a : b, AuraSounds.WARDEN_HEARTBEAT.value(), 0.7f, 1.5f);
		return true;
	}

	private static void endPact(ServerPlayer p, Pact k, String why) {
		SpellMark.clear(k.target, SpellMark.Kind.PACT);
		if (p == null) return;
		sound(p.serverLevel(), p.position(), AuraSounds.CHAIN_BREAK.value(), 0.8f, 0.9f);
		if (why != null) say(p, why, ChatFormatting.RED);
	}

	// ---------------------------------------------------------------
	// Borrowed Time (Ultimate)
	// ---------------------------------------------------------------

	private static final class Debt {
		final long until;
		double owed;

		Debt(long until) {
			this.until = until;
		}
	}

	private static final Map<UUID, Debt> DEBTS = new HashMap<>();

	static boolean borrow(ServerPlayer p, long now) {
		if (!isBlood(p) || Mage.busy(p) || DEBTS.containsKey(p.getUUID())) return false;
		if (!Mage.spend(p, Mage.price(p, Ability.BORROWED_TIME, AuraConfig.MAGE_BLOOD_TIME_COST))) return false;
		DEBTS.put(p.getUUID(), new Debt(now + Math.max(20, AuraConfig.MAGE_BLOOD_TIME_TICKS)));
		ServerLevel level = p.serverLevel();
		Vec3 c = p.position();
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.BORROWED_TIME));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Borrowed Time ✦").withStyle(s -> s.withColor(BRIGHT).withBold(true)), 3, 26, 8);
		AuraFx.telegraph(p, BLOOD, 3.0);
		AuraFx.ring(level, c.x, c.y + 0.1, c.z, 3.0, AuraFx.dust(BLOOD, 1.5f), 44);
		AuraFx.helix(p, AuraFx.dust(BRIGHT, 1.2f), 24, 0.9, 2.2);
		sound(level, c, AuraSounds.TOTEM_USE.value(), 0.7f, 0.6f);
		sound(level, c, AuraSounds.WARDEN_HEARTBEAT.value(), 1.6f, 0.6f);
		ImpactFeel.frame(p, c.add(0, 1, 0), 4, BRIGHT, 60);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Borrowed Time", p.getGameProfile().getName());
		AuraAbilities.markUsed(p, Ability.BORROWED_TIME, now);
		return true;
	}

	private static boolean tickDebt(ServerPlayer p, Debt d, long now) {
		if (!p.isAlive() || p.isSpectator()) return false;
		long left = d.until - now;
		if (left <= 0) {
			settle(p, d);
			return false;
		}
		ServerLevel level = p.serverLevel();
		if (now % 3 == 0) {
			// sand running out: a ring that sinks from over the head to the feet
			double share = left / (double) Math.max(20, AuraConfig.MAGE_BLOOD_TIME_TICKS);
			AuraFx.ring(level, p.getX(), p.getY() + 0.1 + 2.1 * share, p.getZ(), 0.8, AuraFx.dust(BLOOD, 1.4f), 14);
			AuraFx.particles(level, AuraFx.dust(BRIGHT, 1.0f), p.getX(), p.getY() + 1, p.getZ(), 2, 0.35, 0.6, 0.35, 0);
		}
		if (now % 20 == 0) sound(level, p.position(), AuraSounds.WARDEN_HEARTBEAT.value(), 1.2f, 0.8f);
		if (now % 5 == 0) say(p, String.format(Locale.ROOT, "Borrowed Time %.1fs  ·  you owe %s hearts", left / 20.0, hearts(d.owed)), ChatFormatting.RED);
		return true;
	}

	/** Time's up: what is still owed is taken at once, and it can kill (MAGE_BLOOD_TIME_LETHAL). */
	private static void settle(ServerPlayer p, Debt d) {
		ServerLevel level = p.serverLevel();
		if (d.owed < 0.05) {
			say(p, "Debt paid", ChatFormatting.GREEN);
			sound(level, p.position(), AuraSounds.PLAYER_LEVELUP.value(), 0.5f, 0.8f);
			return;
		}
		float owed = (float) d.owed;
		if (!AuraConfig.MAGE_BLOOD_TIME_LETHAL) owed = Math.min(owed, p.getHealth() + p.getAbsorptionAmount() - 1f);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(level, ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, 10, 0.3, 0.4, 0.3, 0.1);
		AuraFx.burst(level, c.x, c.y, c.z, AuraFx.dust(DARK, 1.6f), 24, 0.5, 0);
		say(p, "You pay " + hearts(owed) + " hearts", ChatFormatting.RED);
		if (owed <= 0) return;
		p.invulnerableTime = 0;
		p.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DEBT_DAMAGE)), owed);
	}

	/** Damage a Blood Mage just dealt with a spell: it pays off part of a running debt. */
	static void dealt(ServerPlayer p, float damage) {
		Debt d = DEBTS.get(p.getUUID());
		if (d != null && damage > 0) d.owed = Math.max(0, d.owed - damage * Math.max(0, AuraConfig.MAGE_BLOOD_TIME_PAYBACK));
	}

	/** LivingDamageEvent.Pre, last in the chain: Borrowed Time writes down what is left of the hit instead of letting it land. */
	public static float onDebt(ServerPlayer victim, float damage, DamageSource source) {
		if (DEBTS.isEmpty() || victim.getServer() == null) return damage;
		Debt d = DEBTS.get(victim.getUUID());
		if (d == null || damage <= 0 || source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || victim.getServer().getTickCount() >= d.until) return damage;
		d.owed += damage;
		return 0;
	}

	// ---------------------------------------------------------------
	// Lifecycle
	// ---------------------------------------------------------------

	private static void sound(ServerLevel level, Vec3 at, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		Mage.sound(level, at, sound, volume, pitch);
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		if (!BOILS.isEmpty()) for (Boil b : new ArrayList<>(BOILS)) if (BOILS.contains(b) && !tickBoil(server, b, now)) BOILS.remove(b);
		if (!WARDS.isEmpty()) {
			for (var e : new ArrayList<>(WARDS.entrySet())) {
				ServerPlayer p = online(server, e.getKey());
				if (p != null && tickWard(p, e.getValue(), now)) continue;
				WARDS.remove(e.getKey());
				endWard(p, e.getValue());
			}
		}
		if (!PACTS.isEmpty()) {
			for (Pact k : new ArrayList<>(PACTS.values())) {
				ServerPlayer p = online(server, k.owner);
				if (p != null && tickPact(p, k, now)) continue;
				PACTS.remove(k.owner, k);
				endPact(p, k, "The pact is over");
			}
		}
		if (!DEBTS.isEmpty()) {
			for (var e : new ArrayList<>(DEBTS.entrySet())) {
				ServerPlayer p = online(server, e.getKey());
				Debt d = e.getValue();
				// out of the map first: the payment must not be borrowed again
				if (p != null && p.isAlive() && now < d.until) tickDebt(p, d, now);
				else {
					DEBTS.remove(e.getKey());
					if (p != null) tickDebt(p, d, now);
				}
			}
		}
		if (now % 200 == 0 && !WARD_LOCKOUT.isEmpty()) WARD_LOCKOUT.values().removeIf(t -> now > t);
	}

	/** Left the server or the branch: no way out of a debt (it never kills here, the player is on their way out). */
	private static void drop(ServerPlayer p, boolean pay) {
		UUID id = p.getUUID();
		Ward w = WARDS.remove(id);
		if (w != null) for (Display.BlockDisplay d : w.crystals) Props.remove(d);
		Pact k = PACTS.remove(id);
		if (k != null) SpellMark.clear(k.target, SpellMark.Kind.PACT);
		BOILS.removeIf(b -> {
			if (!b.owner.equals(id)) return false;
			SpellMark.clear(b.target, SpellMark.Kind.BOIL);
			return true;
		});
		Debt d = DEBTS.remove(id);
		if (pay && d != null && d.owed > 0 && p.isAlive()) p.setHealth((float) Math.max(1, p.getHealth() - d.owed));
	}

	static void onLogout(ServerPlayer p) {
		drop(p, true);
	}

	static void onRespawn(ServerPlayer p) {
		drop(p, false);
		WARD_LOCKOUT.remove(p.getUUID());
	}

	static void endBranch(ServerPlayer p) {
		drop(p, true);
	}

	/** Arena: a fresh round starts (or someone was knocked out): nothing carries over, the debt neither. */
	public static void forget(ServerPlayer p) {
		drop(p, false);
		WARD_LOCKOUT.remove(p.getUUID());
	}

	static void clearAll() {
		for (Ward w : WARDS.values()) for (Display.BlockDisplay d : w.crystals) Props.remove(d);
		WARDS.clear();
		WARD_LOCKOUT.clear();
		BOILS.clear();
		PACTS.clear();
		DEBTS.clear();
	}

	// ---------------------------------------------------------------
	// Dev test hooks (BloodMageDevTest)
	// ---------------------------------------------------------------

	public static boolean devBoil(ServerPlayer p, LivingEntity t, long now) {
		boil(p, t, now);
		return true;
	}

	public static boolean devWard(ServerPlayer p, long now) {
		return wardPress(p, now);
	}

	public static boolean devPactPress(ServerPlayer p, long now) {
		return pactPress(p, now);
	}

	public static void devBind(ServerPlayer p, LivingEntity t, boolean ally, long now) {
		bind(p, t, ally, now);
	}

	public static boolean devBorrow(ServerPlayer p, long now) {
		return borrow(p, now);
	}

	public static void devLance(ServerPlayer p, double charge, long now) {
		fireLance(p, charge, Mage.tipPointed(p), now);
	}

	public static boolean devLancePress(ServerPlayer p) {
		return lancePress(p);
	}

	public static boolean devSpend(ServerPlayer p, double mana) {
		return Mage.spendFlat(p, mana);
	}

	public static float devPower(ServerPlayer p) {
		return power(p);
	}

	public static double devOwed(ServerPlayer p) {
		Debt d = DEBTS.get(p.getUUID());
		return d == null ? -1 : d.owed;
	}

	public static boolean devBoiling(LivingEntity e) {
		for (Boil b : BOILS) if (b.target == e) return true;
		return false;
	}

	public static boolean devBound(ServerPlayer p) {
		return PACTS.containsKey(p.getUUID());
	}

	/** The time of the boil on {@code t} is over now. */
	public static void endForTest(LivingEntity t) {
		for (Boil b : BOILS) if (b.target == t) b.ends = 0;
	}

	public static float devWardHealed(ServerPlayer p) {
		Ward w = WARDS.get(p.getUUID());
		return w == null ? -1 : w.healed;
	}

	/** Lets the next hit on the Ward heal again at once. */
	public static void devWardGap(ServerPlayer p) {
		Ward w = WARDS.get(p.getUUID());
		if (w != null) w.lastHeal = Long.MIN_VALUE / 2;
	}

	public static void devEndBranch(ServerPlayer p) {
		endBranch(p);
	}

	public static void devTickAll(MinecraftServer server) {
		tickAll(server);
	}
}
