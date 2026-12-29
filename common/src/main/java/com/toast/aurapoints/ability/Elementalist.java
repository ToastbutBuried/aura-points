package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The Mage's Elementalist branch (5.82.0): a floating tome rolls the elements' abilities (Fire, Water, Wind, Frost,
 * Verdant, Thunder, Earth, Light; keyed actives only, no Ultimates). A rolled ability is cast as a borrowed cast
 * ({@link BlackMage#borrowedCast}: no cooldown, stats or chain counts for the caster). Staff look 6 (the tome).
 * <ul>
 * <li>Tome Bolt (staff right-click, the Mage's Bolt): tap = roll (a reroll in a row costs more); hold = cast the roll at full power.</li>
 * <li>Page (key 1): swap your roll with the next banked one. Keep (key 2): bank the roll. Conjure (key 3): cast the roll.</li>
 * <li>Wild Roll (Ultimate): three tap-cast rolls cast one after the other.</li>
 * <li>Pity (passive): weak rolls make a strong one likelier.</li>
 * </ul>
 * Mana like the rest of the Mage; the roll never expires but is lost on death, logout or leaving the branch.
 */
public final class Elementalist {

	private Elementalist() {
	}

	/** Roll animation on the server: no cast until the tome has slammed shut (the client plays the same beat). */
	public static final int ROLL_ANIM_TICKS = 28;

	/** The elements whose keyed actives are in the pool. */
	static final AuraType[] ELEMENTS = {AuraType.FIRE, AuraType.WATER, AuraType.WIND, AuraType.FROST, AuraType.VERDANT, AuraType.THUNDER, AuraType.EARTH, AuraType.LIGHT};

	/** Strong rolls: the ones that hurt or control. Everything else in the pool is utility (weak for Pity). */
	private static final Set<Ability> STRONG = EnumSet.of(Ability.FIREBALL, Ability.HEAT_WAVE, Ability.SHOCKWAVE, Ability.ICE_SPIKE, Ability.ENTANGLEMENT,
			Ability.VERDANT_VIPER, Ability.THUNDERBOLT, Ability.CHIDORI, Ability.BOULDER_TOSS, Ability.QUAKE, Ability.RADIANT_PULSE, Ability.SOLAR_FLASH, Ability.PRISM_BEAM);

	/** Hold and multi-press abilities: they can be rolled and conjured with their key, but not in a Wild Roll or a full-power cast from the staff. */
	private static final Set<Ability> HELD = EnumSet.of(Ability.FIRE_BENDING, Ability.VERDANT_VIPER, Ability.BOULDER_TOSS, Ability.THUNDERBOLT, Ability.CHIDORI,
			Ability.ICE_SPIKE, Ability.ABYSSAL_BUBBLE, Ability.PRISM_BEAM);

	private static final Random RNG = new Random();

	private static final class Tome {
		Ability roll;
		/** The tick the tome has slammed shut and the roll can be cast. */
		long readyAt;
		final List<Ability> kept = new ArrayList<>();
		int streak;
		long lastRoll = -100000;
		double pity;
	}

	private static final Map<UUID, Tome> TOMES = new HashMap<>();
	/** player -> until (tick): their next element hits do more (a full-power cast of an ability without a charged cast). */
	private static final Map<UUID, Long> EMPOWER = new HashMap<>();
	private static final class Wild {
		int left;
		long next;
	}

	private static final Map<UUID, Wild> WILD = new HashMap<>();

	static boolean isElem(ServerPlayer p) {
		return p.getServer() != null && Branch.is(p, Branch.ELEMENTALIST) && Mage.data(p).aura == AuraType.MAGE;
	}

	private static Tome tome(ServerPlayer p) {
		return TOMES.computeIfAbsent(p.getUUID(), k -> new Tome());
	}

	private static boolean canAfford(ServerPlayer p, double need) {
		if (Mage.free(p) || Mage.mana(p) + 1.0e-6 >= need) return true;
		p.displayClientMessage(Component.literal(String.format(Locale.ROOT, "Not enough mana: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(need)))
				.withStyle(ChatFormatting.BLUE), true);
		return false;
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	// ---------------------------------------------------------------
	// The pool
	// ---------------------------------------------------------------

	/** The element an ability belongs to (null: not in the pool). */
	public static AuraType elementOf(Ability a) {
		for (AuraType t : ELEMENTS) if (t.keySlots().contains(a)) return t;
		return null;
	}

	public static List<Ability> pool() {
		List<Ability> out = new ArrayList<>();
		for (AuraType t : ELEMENTS) {
			for (Ability a : t.keySlots()) if (a.active && Ultimates.auraOf(a) == null && !out.contains(a)) out.add(a);
		}
		return out;
	}

	/** Any one of the pool that hurts or controls and needs no key held down (Fate's Borrowed Talent). */
	static List<Ability> attacks() {
		List<Ability> all = wildPool();
		all.retainAll(STRONG);
		return all;
	}

	private static List<Ability> wildPool() {
		List<Ability> out = new ArrayList<>(pool());
		out.removeAll(HELD);
		return out;
	}

	/** A strong roll (hurts or controls): Pity's target, and the slam is bigger (client ElementFx too). */
	public static boolean isStrong(Ability a) {
		return STRONG.contains(a);
	}

	public static int color(Ability a) {
		AuraType t = elementOf(a);
		return t == null ? Mage.VIOLET : t.rgb;
	}

	/** One weighted roll: strong abilities weigh 1 + pity, the others 1; never the same ability twice in a row. */
	static Ability pick(List<Ability> from, double pity, Ability not) {
		double total = 0;
		double[] w = new double[from.size()];
		for (int i = 0; i < w.length; i++) {
			Ability a = from.get(i);
			w[i] = a == not ? 0 : STRONG.contains(a) ? 1.0 + Math.max(0, pity) : 1.0;
			total += w[i];
		}
		if (total <= 0) return from.get(RNG.nextInt(from.size()));
		double r = RNG.nextDouble() * total;
		for (int i = 0; i < w.length; i++) {
			r -= w[i];
			if (r < 0) return from.get(i);
		}
		return from.get(from.size() - 1);
	}

	/** Pity bookkeeping after a roll: a weak roll adds, a strong one clears. */
	private static void settlePity(Tome t, Ability rolled) {
		if (STRONG.contains(rolled)) t.pity = 0;
		else t.pity = Math.min(Math.max(0, AuraConfig.MAGE_ELEM_PITY_MAX), t.pity + Math.max(0, AuraConfig.MAGE_ELEM_PITY_STEP));
	}

	// ---------------------------------------------------------------
	// Tome Bolt: roll, or cast at full power
	// ---------------------------------------------------------------

	static void fireBolt(ServerPlayer p, boolean charged, long now) {
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		if (!isElem(p)) return;
		if (charged) castRolled(p, true, now);
		else roll(p, now);
	}

	/** The mana a roll costs now: the base, plus a step for every reroll in a row, up to the cap. */
	public static double rollCost(ServerPlayer p, long now) {
		Tome t = TOMES.get(p.getUUID());
		int streak = t == null || now - t.lastRoll > Math.max(20, AuraConfig.MAGE_ELEM_ROLL_RESET_TICKS) ? 0 : t.streak;
		return Math.min(Math.max(AuraConfig.MAGE_ELEM_ROLL_COST, AuraConfig.MAGE_ELEM_ROLL_MAX), AuraConfig.MAGE_ELEM_ROLL_COST + AuraConfig.MAGE_ELEM_ROLL_STEP * streak);
	}

	static boolean roll(ServerPlayer p, long now) {
		Tome t = tome(p);
		if (now < t.readyAt) return false;
		double cost = Mage.price(p, Ability.ELEMENT_BOLT, rollCost(p, now));
		if (!canAfford(p, cost) || !Mage.spend(p, cost)) return false;
		List<Ability> pool = pool();
		Ability rolled = pick(pool, t.pity, t.roll);
		boolean again = now - t.lastRoll <= Math.max(20, AuraConfig.MAGE_ELEM_ROLL_RESET_TICKS);
		t.streak = again ? t.streak + 1 : 1;
		t.lastRoll = now;
		t.roll = rolled;
		t.readyAt = now + ROLL_ANIM_TICKS;
		settlePity(t, rolled);
		int rgb = color(rolled);
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		level.playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_ROLL.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
		// no name yet: the client spins a reel of the pool's names that lands on this one at the slam, then shows the
		// "Name (ELEMENT)" toast (client ElementFx)
		NetworkHandler.sendFxTracking(p, FxPacket.ELEMENT, p.getId(), "roll," + rgb + "," + rolled.name());
		syncHeld(p, t);
		Mage.casted(p, now);
		com.toast.aurapoints.AuraPoints.LOGGER.debug("[elementalist] {} rolled {} (pity {})", p.getGameProfile().getName(), rolled, t.pity);
		return true;
	}

	/**
	 * While the tome rolls ({@code f} 0..1 to the slam): neutral glyphs and white motes spiral in on the tome from a
	 * shrinking ring, more of them and faster towards the slam. No element colour: that is the slam's to show.
	 */
	private static void rollFx(ServerPlayer p, double f, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p).add(p.getLookAngle().scale(0.6));
		double r = 1.6 - 1.1 * f, spin = now * (0.25 + 0.35 * f);
		int arms = f < 0.5 ? 2 : 3;
		for (int i = 0; i < arms; i++) {
			double a = spin + Math.PI * 2 * i / arms;
			double y = c.y - 0.35 + 0.7 * ((now / 2 + i) % 4) / 4.0;
			AuraFx.particles(level, ParticleTypes.ENCHANT, c.x + Math.cos(a) * r, y, c.z + Math.sin(a) * r, 2, 0.05, 0.05, 0.05, 0.3);
		}
		if (f > 0.55) AuraFx.particles(level, AuraFx.dust(0xFFF2C8, 0.6f), c.x, c.y, c.z, 2, 0.25 * (1 - f) + 0.05, 0.2, 0.25 * (1 - f) + 0.05, 0);
	}

	/**
	 * At the slam (ROLL_ANIM_TICKS after the roll): runes in the element's colour burst from the tome, sparks of
	 * light, a ring at the feet and a column of the element's colour; a strong roll bursts bigger and booms deeper.
	 */
	private static void slamFx(ServerPlayer p, Ability rolled) {
		int rgb = color(rolled);
		boolean strong = STRONG.contains(rolled);
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p).add(p.getLookAngle().scale(0.6));
		AuraFx.ring(level, c.x, c.y, c.z, 1.1, AuraFx.dust(rgb, 1.2f), 28);
		if (strong) AuraFx.ring(level, c.x, c.y, c.z, 1.7, AuraFx.dust(rgb, 1.5f), 36);
		AuraFx.particles(level, ParticleTypes.ENCHANT, c.x, c.y, c.z, strong ? 50 : 30, 0.5, 0.4, 0.5, 0.6);
		AuraFx.particles(level, AuraFx.dust(rgb, 1.0f), c.x, c.y, c.z, strong ? 26 : 16, 0.4, 0.3, 0.4, 0.02);
		AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.END_ROD, strong ? 20 : 8, 0.1, 0.14);
		AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), 1.3, AuraFx.dust(rgb, 1.3f), 24);
		for (int i = 0; i < 6; i++) AuraFx.particles(level, AuraFx.dust(rgb, 1.1f), p.getX(), p.getY() + 0.3 + i * 0.4, p.getZ(), 2, 0.15, 0.1, 0.15, 0);
		level.playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_SLAM.value(), SoundSource.PLAYERS, 1.3f, 1.0f);
		if (strong) level.playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_SLAM.value(), SoundSource.PLAYERS, 0.9f, 0.7f);
		NetworkHandler.sendFxTracking(p, FxPacket.ELEMENT, p.getId(), "slam," + rgb + "," + rolled.name());
	}

	/** The held roll and the banked ones, for the HUD: "held,ABILITY|none" and "keep,A|B|C". */
	private static void syncHeld(ServerPlayer p, Tome t) {
		NetworkHandler.sendFx(p, FxPacket.ELEMENT, p.getId(), "held," + (t.roll == null ? "none" : t.roll.name()));
		StringBuilder sb = new StringBuilder("keep,");
		for (int i = 0; i < t.kept.size(); i++) sb.append(i > 0 ? "|" : "").append(t.kept.get(i).name());
		NetworkHandler.sendFx(p, FxPacket.ELEMENT, p.getId(), sb.toString());
	}

	// ---------------------------------------------------------------
	// Casting the roll
	// ---------------------------------------------------------------

	/** Casts the held roll once. {@code full} = at full power: the charged cast where it has one, else more damage for a while. */
	static boolean castRolled(ServerPlayer p, boolean full, long now) {
		Tome t = tome(p);
		if (t.roll == null) {
			say(p, "Nothing rolled: right-click your tome", ChatFormatting.GRAY);
			return false;
		}
		if (now < t.readyAt) return false;
		Ability a = t.roll;
		double cost = Mage.price(p, Ability.CONJURE, AuraConfig.MAGE_ELEM_CONJURE_COST * (full ? Math.max(1.0, AuraConfig.MAGE_ELEM_FULL_FACTOR) : 1.0));
		if (!canAfford(p, cost)) return false;
		CastMode mode = full && CastMode.has(a, CastMode.CHARGED) ? CastMode.CHARGED : CastMode.TAP;
		boolean empower = full && mode == CastMode.TAP;
		if (empower) EMPOWER.put(p.getUUID(), now + Math.max(20, AuraConfig.MAGE_ELEM_FULL_TICKS));
		boolean fired = BlackMage.borrowedCast(p, a, now, mode);
		if (!fired) {
			if (empower) EMPOWER.remove(p.getUUID());
			say(p, a.displayName + " found nothing to hit", ChatFormatting.GRAY);
			return false;
		}
		Mage.spend(p, cost);
		if (!full) WaveEcho.pressed(p, a);
		Mage.casted(p, now);
		t.roll = null;
		t.streak = 0;
		syncHeld(p, t);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), AuraFx.dust(color(a), 1.0f), c.x, c.y, c.z, 12, 0.4, 0.5, 0.4, 0);
		return true;
	}

	static boolean conjurePress(ServerPlayer p, long now) {
		if (!isElem(p)) return false;
		// a held or multi-press roll still running: the key keeps driving it
		if (BlackMage.borrowOpen(p)) return BlackMage.borrowPress(p, now);
		if (Mage.busy(p) || !Mage.castReady(p, now)) return false;
		return castRolled(p, false, now);
	}

	public static void conjureRelease(ServerPlayer p, long now) {
		BlackMage.borrowRelease(p, now);
	}

	static boolean keepPress(ServerPlayer p, long now) {
		if (!isElem(p) || Mage.busy(p) || !Mage.castReady(p, now)) return false;
		Tome t = tome(p);
		if (t.roll == null) {
			say(p, "Nothing rolled to keep", ChatFormatting.GRAY);
			return false;
		}
		if (now < t.readyAt) return false;
		if (t.kept.size() >= Math.max(1, AuraConfig.MAGE_ELEM_KEEP_SLOTS)) {
			say(p, "Every page is kept: cast or turn one first", ChatFormatting.GRAY);
			return false;
		}
		if (!canAfford(p, Mage.price(p, Ability.KEEP, AuraConfig.MAGE_ELEM_KEEP_COST)) || !Mage.spend(p, Mage.price(p, Ability.KEEP, AuraConfig.MAGE_ELEM_KEEP_COST))) return false;
		t.kept.add(t.roll);
		say(p, "Kept: " + t.roll.displayName, ChatFormatting.GOLD);
		t.roll = null;
		t.streak = 0;
		Mage.casted(p, now);
		Vec3 c = AuraFx.chest(p);
		p.serverLevel().playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_KEEP.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
		syncHeld(p, t);
		return true;
	}

	static boolean pagePress(ServerPlayer p, long now) {
		if (!isElem(p) || Mage.busy(p) || !Mage.castReady(p, now)) return false;
		Tome t = tome(p);
		if (t.kept.isEmpty()) {
			say(p, "No kept pages", ChatFormatting.GRAY);
			return false;
		}
		if (now < t.readyAt) return false;
		if (!canAfford(p, Mage.price(p, Ability.PAGE_TURN, AuraConfig.MAGE_ELEM_PAGE_COST)) || !Mage.spend(p, Mage.price(p, Ability.PAGE_TURN, AuraConfig.MAGE_ELEM_PAGE_COST))) return false;
		Ability next = t.kept.remove(0);
		if (t.roll != null) t.kept.add(t.roll);
		t.roll = next;
		t.readyAt = now + 8;
		say(p, "Page: " + next.displayName, color(next) == 0 ? ChatFormatting.GRAY : ChatFormatting.GOLD);
		Mage.casted(p, now);
		Vec3 c = AuraFx.chest(p);
		p.serverLevel().playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_PAGE.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
		NetworkHandler.sendFxTracking(p, FxPacket.ELEMENT, p.getId(), "slam," + color(next) + "," + next.name());
		syncHeld(p, t);
		return true;
	}

	// ---------------------------------------------------------------
	// Wild Roll (Ultimate)
	// ---------------------------------------------------------------

	static boolean wildRoll(ServerPlayer p, long now) {
		if (!isElem(p) || Mage.busy(p) || WILD.containsKey(p.getUUID())) return false;
		if (!canAfford(p, Mage.price(p, Ability.WILD_ROLL, AuraConfig.MAGE_ELEM_WILD_COST)) || !Mage.spend(p, Mage.price(p, Ability.WILD_ROLL, AuraConfig.MAGE_ELEM_WILD_COST))) return false;
		Wild w = new Wild();
		w.left = Math.max(1, AuraConfig.MAGE_ELEM_WILD_CASTS);
		w.next = now + ROLL_ANIM_TICKS;
		WILD.put(p.getUUID(), w);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.WILD_ROLL));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Wild Roll ✦").withStyle(s -> s.withColor(0xFFC857).withBold(true)), 3, 24, 8);
		NetworkHandler.sendFxTracking(p, FxPacket.ELEMENT, p.getId(), "roll," + 0xFFC857 + ",WILD_ROLL");
		Vec3 c = p.position();
		AuraFx.ring(p.serverLevel(), c.x, c.y + 0.1, c.z, 2.2, AuraFx.dust(0xFFC857, 1.3f), 36);
		p.serverLevel().playSound(null, c.x, c.y + 1, c.z, AuraSounds.ELEM_WILD.value(), SoundSource.PLAYERS, 1.5f, 1.0f);
		ImpactFeel.frame(p, c.add(0, 1, 0), 4, 0xFFC857, 60);
		AuraAbilities.markUsed(p, Ability.WILD_ROLL, now);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Wild Roll", p.getGameProfile().getName());
		return true;
	}

	private static void wildStep(ServerPlayer p, Wild w, long now) {
		Tome t = tome(p);
		Ability a = pick(wildPool(), t.pity, null);
		settlePity(t, a);
		Vec3 c = AuraFx.chest(p);
		p.serverLevel().playSound(null, c.x, c.y, c.z, AuraSounds.ELEM_SLAM.value(), SoundSource.PLAYERS, 1.1f, 1.0f);
		NetworkHandler.sendFxTracking(p, FxPacket.ELEMENT, p.getId(), "slam," + color(a) + "," + a.name());
		say(p, "Wild: " + a.displayName, ChatFormatting.GOLD);
		// the rolled ability fires like a tap, then lets go at once (none of the pool's tap casts needs the key held)
		boolean fired = BlackMage.borrowedCast(p, a, now, CastMode.TAP);
		if (fired) BlackMage.borrowRelease(p, now);
		w.left--;
		w.next = now + Math.max(4, AuraConfig.MAGE_ELEM_WILD_GAP_TICKS);
	}

	// ---------------------------------------------------------------
	// Full power and lifecycle
	// ---------------------------------------------------------------

	/** The damage a hit by {@code attacker} gets from a full-power cast (1 = none). */
	public static float empower(LivingEntity attacker) {
		if (EMPOWER.isEmpty() || !(attacker instanceof ServerPlayer p) || p.getServer() == null) return 1f;
		Long until = EMPOWER.get(p.getUUID());
		if (until == null) return 1f;
		if (p.getServer().getTickCount() > until) {
			EMPOWER.remove(p.getUUID());
			return 1f;
		}
		return Math.max(1f, AuraConfig.MAGE_ELEM_FULL_DAMAGE_FACTOR);
	}

	/** Charging the tome (a held right-click): runes gather in the rolled ability's colour and the pages riffle. */
	static void chargeFx(ServerLevel level, Vec3 tip, ServerPlayer p, int t) {
		Tome tm = TOMES.get(p.getUUID());
		int rgb = tm == null || tm.roll == null ? Mage.VIOLET : color(tm.roll);
		AuraFx.particles(level, ParticleTypes.ENCHANT, tip.x, tip.y, tip.z, 3, 0.15, 0.15, 0.15, 0.4);
		if (t % 2 == 0) AuraFx.particles(level, AuraFx.dust(rgb, 0.7f), tip.x, tip.y, tip.z, 1, 0.08, 0.08, 0.08, 0);
		if (t % 6 == 0) level.playSound(null, tip.x, tip.y, tip.z, AuraSounds.ELEM_RIFFLE.value(), SoundSource.PLAYERS, 0.7f, 1.0f);
	}

	static boolean busy(ServerPlayer p) {
		return !WILD.isEmpty() && WILD.containsKey(p.getUUID());
	}

	static void dropHeld(ServerPlayer p) {
		// a roll is not a hold: nothing to drop (a Wild Roll runs on)
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		if (!TOMES.isEmpty() && now % 2 == 0) {
			for (var e : TOMES.entrySet()) {
				Tome t = e.getValue();
				// the roll building up: glyphs spiral in on the tome, faster and tighter towards the slam
				if (t.roll != null && t.readyAt > now) {
					ServerPlayer p = BlackMage.online(server, e.getKey());
					if (p != null && p.isAlive()) rollFx(p, 1.0 - (t.readyAt - now) / (double) ROLL_ANIM_TICKS, now);
				}
				// the slam lands the tick the roll becomes castable
				if (t.roll != null && t.readyAt > 0 && now >= t.readyAt && now - t.readyAt < 2) {
					ServerPlayer p = BlackMage.online(server, e.getKey());
					if (p != null && p.isAlive()) slamFx(p, t.roll);
					t.readyAt = 0;
				}
			}
		}
		if (!WILD.isEmpty()) {
			for (var e : new ArrayList<>(WILD.entrySet())) {
				Wild w = e.getValue();
				ServerPlayer p = BlackMage.online(server, e.getKey());
				if (p == null || !p.isAlive() || !isElem(p)) {
					WILD.remove(e.getKey());
					continue;
				}
				if (now < w.next) continue;
				try {
					wildStep(p, w, now);
				} catch (RuntimeException ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Wild Roll failed", ex);
					w.left = 0;
				}
				if (w.left <= 0) WILD.remove(e.getKey());
			}
		}
		if (!EMPOWER.isEmpty()) EMPOWER.values().removeIf(until -> now > until + 40);
	}

	/** Logged out, died or left the branch: the roll and the pages are gone. */
	static void onLogout(ServerPlayer p) {
		UUID id = p.getUUID();
		TOMES.remove(id);
		EMPOWER.remove(id);
		WILD.remove(id);
	}

	static void endBranch(ServerPlayer p) {
		onLogout(p);
		BlackMage.borrowEnd(p);
		NetworkHandler.sendFx(p, FxPacket.ELEMENT, p.getId(), "held,none");
		NetworkHandler.sendFx(p, FxPacket.ELEMENT, p.getId(), "keep,");
	}

	static void clearAll() {
		TOMES.clear();
		EMPOWER.clear();
		WILD.clear();
	}

	// ---------------------------------------------------------------
	// Dev test hooks (ElementalistDevTest)
	// ---------------------------------------------------------------

	public static boolean devRoll(ServerPlayer p, long now) {
		return roll(p, now);
	}

	public static boolean devConjure(ServerPlayer p, boolean full, long now) {
		tome(p).readyAt = 0;
		return castRolled(p, full, now);
	}

	public static boolean devKeep(ServerPlayer p, long now) {
		tome(p).readyAt = 0;
		return keepPress(p, now);
	}

	public static boolean devPage(ServerPlayer p, long now) {
		return pagePress(p, now);
	}

	public static boolean devWild(ServerPlayer p, long now) {
		return wildRoll(p, now);
	}

	public static void devTick(MinecraftServer server, long now) {
		if (!WILD.isEmpty()) {
			for (var e : new ArrayList<>(WILD.entrySet())) {
				ServerPlayer p = BlackMage.online(server, e.getKey());
				Wild w = e.getValue();
				if (p == null) continue;
				if (now >= w.next) wildStep(p, w, now);
				if (w.left <= 0) WILD.remove(e.getKey());
			}
		}
	}

	public static Ability devHeld(ServerPlayer p) {
		Tome t = TOMES.get(p.getUUID());
		return t == null ? null : t.roll;
	}

	public static void devSet(ServerPlayer p, Ability a) {
		Tome t = tome(p);
		t.roll = a;
		t.readyAt = 0;
	}

	public static int devKept(ServerPlayer p) {
		Tome t = TOMES.get(p.getUUID());
		return t == null ? 0 : t.kept.size();
	}

	public static final Set<Ability> STRONG_FOR_TEST = STRONG;

	public static Ability devPick(List<Ability> pool, double pity) {
		return pick(pool, pity, null);
	}

	public static boolean devWildRunning(ServerPlayer p) {
		return WILD.containsKey(p.getUUID());
	}

	public static double devPity(ServerPlayer p) {
		Tome t = TOMES.get(p.getUUID());
		return t == null ? 0 : t.pity;
	}
}
