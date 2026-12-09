package com.toast.aurapoints.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The Chronomancer staff's hourglass turns over each time its holder casts (5.79.1, Toast 2026-12-08): the
 * server sends "flip" (FxPacket.CHRONO, Chronomancer.flipStaff) to everyone near, and every flip queues one more half
 * turn, so three quick casts turn it three times. Since 5.81.0 it is drawn by GeckoLib (client/GeoItems): the glass
 * tips over forward smoothly, and afterwards the sand runs down from the top half into the bottom one (Toast
 * 2026-12-09). A cast while it still runs turns over whatever sand is left, like a real hourglass.
 */
public final class StaffHourglass {

	private StaffHourglass() {
	}

	/** One half turn; at most MAX_QUEUED turns wait, so a burst of casts doesn't spin it for seconds. */
	private static final long TURN_MS = 320;
	private static final int MAX_QUEUED = 4;
	/** How long a full top half takes to run down (less sand on top = shorter). */
	private static final long DRAIN_MS = 2000;
	/**
	 * Stage heights in px (from models/item/staff_chrono.json, ~/blockbench-models/.../geo/staff_geo.py SAND_STAGES):
	 * each half is a wide stage and a narrow one by the neck.
	 */
	private static final float LO_WIDE = 0.9f, LO_NARROW = 1.1f, HI_NARROW = 1.1f, HI_WIDE = 0.9f;

	/** How far the glass is through a half turn (0..1, eased) and the share of the sand in its bottom half (0..1). */
	public record Pose(float turn, float down) {
	}

	private static final Pose REST = new Pose(0f, 1f);

	private static final class Glass {
		/** Turns run from start to until (none while until <= now and !turning). */
		long start, until;
		boolean turning;
		/** Share of the sand in the bottom half: as it was when the turns started, or when the drain started (since). */
		float down = 1f;
		long since;
	}

	/** entity id -> its hourglass, while it turns or drains. */
	private static final Map<Integer, Glass> GLASSES = new HashMap<>();

	static void flip(int entityId) {
		long now = System.currentTimeMillis();
		Glass g = GLASSES.computeIfAbsent(entityId, id -> new Glass());
		settle(g, now);
		if (!g.turning) {
			// the sand stops where it is and turns over with the glass
			g.down = drained(g, now);
			g.turning = true;
			g.start = now;
			g.until = now + TURN_MS;
			return;
		}
		// one more half turn after the ones already queued (whole turns from the start, so each ends upright)
		g.until = Math.min(g.until + TURN_MS, g.start + ((now - g.start) / TURN_MS + MAX_QUEUED) * TURN_MS);
	}

	/** The hourglass of the staff this entity holds, now. */
	public static Pose pose(LivingEntity entity) {
		if (entity == null || GLASSES.isEmpty()) return REST;
		Glass g = GLASSES.get(entity.getId());
		if (g == null) return REST;
		long now = System.currentTimeMillis();
		settle(g, now);
		if (g.turning) {
			long done = (now - g.start) / TURN_MS;
			float f = ((now - g.start) % TURN_MS) / (float) TURN_MS;
			// each finished half turn swaps the halves (the glass is drawn upright again, the sand now on the other side)
			return new Pose(ease(f), done % 2 == 0 ? g.down : 1f - g.down);
		}
		float down = drained(g, now);
		if (down >= 1f) {
			GLASSES.remove(entity.getId());
			return REST;
		}
		return new Pose(0f, down);
	}

	/** Once the last queued turn is over: the sand ends on the side the turns left it, and starts to run down. */
	private static void settle(Glass g, long now) {
		if (!g.turning || now < g.until) return;
		if ((g.until - g.start) / TURN_MS % 2 == 1) g.down = 1f - g.down;
		g.turning = false;
		g.since = g.until;
	}

	/** The share of the sand in the bottom half at `now`, running down since g.since (eased at both ends). */
	private static float drained(Glass g, long now) {
		if (g.down >= 1f) return 1f;
		float u = (now - g.since) / (DRAIN_MS * (1f - g.down));
		if (u >= 1f) return 1f;
		return g.down + (1f - g.down) * ease(Math.max(0f, u));
	}

	/**
	 * How full each stage is (0..1) for a share `down` of the sand in the bottom half: [bottom wide, bottom narrow,
	 * top narrow, top wide]. One sand surface per half, so a stage only fills or empties once the one under (bottom
	 * half) or above it (top half) is done.
	 */
	public static void fills(float down, float[] out) {
		float top = (HI_NARROW + HI_WIDE) * (1f - down), bot = (LO_WIDE + LO_NARROW) * down;
		out[0] = Mth.clamp(bot / LO_WIDE, 0f, 1f);
		out[1] = Mth.clamp((bot - LO_WIDE) / LO_NARROW, 0f, 1f);
		out[2] = Mth.clamp(top / HI_NARROW, 0f, 1f);
		out[3] = Mth.clamp((top - HI_NARROW) / HI_WIDE, 0f, 1f);
	}

	/** Slow out, fast through the middle, slow in: a hand turning it over (and the sand starting and stopping). */
	private static float ease(float f) {
		f = Mth.clamp(f, 0f, 1f);
		return f * f * (3f - 2f * f);
	}

	/** DEV ONLY (-Paurapoints.hgdemo=true): everyone holding a staff (players, armor stands) flips it every 4 s. */
	private static final boolean DEV_DEMO = Boolean.getBoolean("aurapoints.hgdemo");

	static void devTick(Minecraft mc) {
		if (!DEV_DEMO || mc.level == null || mc.level.getGameTime() % 80 != 0) return;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && (l.getMainHandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem
					|| l.getOffhandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem)) flip(l.getId());
		}
	}

	/** Forget everything (a new world). */
	static void clear() {
		GLASSES.clear();
	}
}
