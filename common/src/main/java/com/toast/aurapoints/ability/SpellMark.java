package com.toast.aurapoints.ability;

import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Shows that a Mage's spell is on someone (5.89.0). Two parts:
 * <ul>
 * <li>In the world: a small ring (its colour and place per {@link Kind}) round the target for as long as the spell lasts,
 * so everyone sees who is hexed, slowed, chained or linked. Not on invisible targets: it would give them away.</li>
 * <li>On a target player's own screen: coloured edges and the spell's name with the time left (FxPacket.SPELLED,
 * client/SpellMarks).</li>
 * </ul>
 * Only a display: what the spell does stays in its own class. A spell that renews itself calls {@link #put} again.
 */
public final class SpellMark {

	private SpellMark() {
	}

	/** What is on the target: its colour, the words on its screen, and where the ring sits (share of the body height). */
	public enum Kind {
		HEX(BlackMage.HEX, "Hexed: no healing", 0.95),
		DRAIN(0xC01830, "Drain Life", 0.55),
		SLOW(Chronomancer.AMBER, "Slowed", 0.5),
		STASIS(Chronomancer.PALE_GOLD, "Stasis", 0.5),
		SHACKLE(Warden.RUNE, "Shackled", 0.12),
		STAGGER(Warden.RUNE, "Staggered", 1.05),
		HUNTED(Summoner.SOUL, "Minions hunt you", 0.08),
		BOIL(BloodMage.BLOOD, "Blood boiling: hold still", 0.75),
		PACT(BloodMage.BRIGHT, "Blood Pact", 0.55);

		final int rgb;
		final String label;
		final double height;

		Kind(int rgb, String label, double height) {
			this.rgb = rgb;
			this.label = label;
			this.height = height;
		}
	}

	private static final class Mark {
		long until, told;
	}

	/** Entity -> its marks. Identity keys, server thread only; entries go when they run out or the entity does. */
	private static final Map<LivingEntity, EnumMap<Kind, Mark>> MARKS = new HashMap<>();
	private static final Map<LivingEntity, Long> STRUCK = new HashMap<>();

	private static long now(LivingEntity e) {
		return e.getServer() == null ? 0 : e.getServer().getTickCount();
	}

	/** {@code kind} is on {@code e} for {@code ticks} (longer wins; calling it every tick is fine). */
	public static void put(LivingEntity e, Kind kind, int ticks) {
		if (e == null || ticks <= 0 || !e.isAlive() || e.level().isClientSide || e.getServer() == null) return;
		long now = now(e);
		Mark m = MARKS.computeIfAbsent(e, k -> new EnumMap<>(Kind.class)).computeIfAbsent(kind, k -> new Mark());
		m.until = Math.max(m.until, now + ticks);
		// a spell that renews itself every tick tells the screen only now and then
		if (kind.label != null && e instanceof ServerPlayer p && m.until > m.told && (m.told - now <= 5 || m.until - m.told >= 10)) {
			m.told = m.until;
			NetworkHandler.sendFx(p, FxPacket.SPELLED, (int) (m.until - now), Integer.toHexString(kind.rgb) + "," + kind.name() + "," + kind.label);
		}
	}

	/** The spell ended early (purified, let go). */
	public static void clear(LivingEntity e, Kind kind) {
		EnumMap<Kind, Mark> marks = MARKS.get(e);
		if (marks == null || marks.remove(kind) == null) return;
		if (marks.isEmpty()) MARKS.remove(e);
		if (kind.label != null && e instanceof ServerPlayer p) NetworkHandler.sendFx(p, FxPacket.SPELLED, 0, Integer.toHexString(kind.rgb) + "," + kind.name() + "," + kind.label);
	}

	public static boolean has(LivingEntity e, Kind kind) {
		EnumMap<Kind, Mark> marks = MARKS.get(e);
		Mark m = marks == null ? null : marks.get(kind);
		return m != null && now(e) < m.until;
	}

	/**
	 * A Mage's spell just hit {@code target}: a quick ring bursting off it in the branch's colour, and for a player a short
	 * flash at the screen edges. At most twice a second per target (beams and channels hit far more often).
	 */
	static void struck(ServerPlayer by, LivingEntity target) {
		if (target.level().isClientSide || target.getServer() == null) return;
		long now = now(target);
		Long last = STRUCK.get(target);
		if (last != null && now >= last && now - last < 10) return;
		STRUCK.put(target, now);
		int rgb = rgbOf(by);
		if (!target.isInvisible()) {
			double r = target.getBbWidth() * 0.6 + 0.35;
			AuraFx.ring((ServerLevel) target.level(), target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(), r, AuraFx.dust(rgb, 1.2f), 12);
		}
		if (target instanceof ServerPlayer p) NetworkHandler.sendFx(p, FxPacket.SPELLED, 0, Integer.toHexString(rgb) + ",HIT,");
	}

	/** The colour of a Mage's spells, by branch. */
	static int rgbOf(ServerPlayer by) {
		Branch b = Branch.current(by);
		if (b == null) return Mage.VIOLET;
		return switch (b) {
			case HEALER -> Healer.GREEN;
			case CHRONOMANCER -> Chronomancer.AMBER;
			case WARDEN -> Warden.RUNE;
			case BLACK_MAGE -> BlackMage.HEX;
			case SUMMONER -> Summoner.SOUL;
			case BLOOD_MAGE -> BloodMage.BLOOD;
			default -> Mage.VIOLET;
		};
	}

	/** A charged bolt is held on whoever the caster aims at: they get a ring at their feet while it stays on them. */
	static void aimedAt(ServerPlayer by, double range, int t) {
		if (t % 5 != 0) return;
		LivingEntity target = Mage.lockOn(by, range);
		if (target == null || target.isInvisible()) return;
		double r = target.getBbWidth() * 0.5 + 0.55 + 0.2 * Math.abs(Mth.sin(t * 0.15f));
		AuraFx.ring((ServerLevel) target.level(), target.getX(), target.getY() + 0.08, target.getZ(), r, AuraFx.dust(rgbOf(by), 1.0f), 14);
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		if (now % 200 == 0 && !STRUCK.isEmpty()) STRUCK.entrySet().removeIf(e -> now < e.getValue() || now - e.getValue() > 20 || e.getKey().isRemoved());
		if (MARKS.isEmpty()) return;
		for (var entry : new ArrayList<>(MARKS.entrySet())) {
			LivingEntity e = entry.getKey();
			EnumMap<Kind, Mark> marks = entry.getValue();
			marks.values().removeIf(m -> now >= m.until);
			if (marks.isEmpty() || !e.isAlive() || e.isRemoved()) {
				MARKS.remove(e);
				continue;
			}
			if (now % 3 != 0 || e.isInvisible() || e.isSpectator()) continue;
			for (Kind k : marks.keySet()) draw(e, k, now);
		}
	}

	/** One frame of a mark: motes on a turning ring, so a few particles read as a whole circle. */
	private static void draw(LivingEntity e, Kind k, long now) {
		ServerLevel level = (ServerLevel) e.level();
		double r = e.getBbWidth() * 0.55 + 0.35, y = e.getY() + e.getBbHeight() * k.height + 0.05;
		int n = 5;
		double turn = now * (k == Kind.STASIS ? 0.02 : k == Kind.SLOW ? 0.05 : k == Kind.HEX ? -0.16 : 0.12);
		for (int i = 0; i < n; i++) {
			double a = turn + i * Math.PI * 2 / n;
			AuraFx.particles(level, AuraFx.dust(k.rgb, 1.1f), e.getX() + Math.cos(a) * r, y, e.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
		switch (k) {
			// the hex hangs over the head: sick violet swirls, the sign that nothing heals here
			case HEX -> {
				if (now % 6 == 0) AuraFx.particles(level, ParticleTypes.WITCH, e.getX(), e.getY() + e.getBbHeight() + 0.25, e.getZ(), 2, 0.15, 0.05, 0.15, 0);
			}
			case DRAIN -> AuraFx.particles(level, AuraFx.dust(k.rgb, 0.9f), e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 2, e.getBbWidth() * 0.4, 0.3, e.getBbWidth() * 0.4, 0);
			// two hands of a clock, barely moving
			case SLOW, STASIS -> {
				for (int i = 1; i <= 3; i++) {
					double f = r * i / 3.5;
					AuraFx.particles(level, AuraFx.dust(Chronomancer.BRASS, 0.7f), e.getX() + Math.cos(turn * 3) * f, y, e.getZ() + Math.sin(turn * 3) * f, 1, 0, 0, 0, 0);
				}
			}
			default -> {
			}
		}
	}

	static void onLogout(ServerPlayer p) {
		MARKS.remove(p);
		STRUCK.remove(p);
	}

	static void clearAll() {
		MARKS.clear();
		STRUCK.clear();
	}
}
