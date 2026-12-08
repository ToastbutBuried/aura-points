package com.toast.aurapoints.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The Chronomancer staff's hourglass turns over each time its holder casts (5.79.1, Toast 2026-12-08): the
 * server sends "flip" (FxPacket.CHRONO, Chronomancer.flipStaff) to everyone near, and every flip queues one more half
 * turn, so three quick casts turn it three times. Drawn through the item property {@link #PROPERTY} (0..1 of the turn
 * running now) and the frame models staff_chrono_hg1..7 (22.5 degrees apart) picked by apprentice_wand.json.
 */
public final class StaffHourglass {

	private StaffHourglass() {
	}

	public static final ResourceLocation PROPERTY = ResourceLocation.fromNamespaceAndPath("aurapoints", "hourglass");
	/** One half turn; at most MAX_QUEUED turns wait, so a burst of casts doesn't spin it for seconds. */
	private static final long TURN_MS = 320;
	private static final int MAX_QUEUED = 4;

	private static final class Turning {
		long start, until;
	}

	/** entity id -> its turns in progress. */
	private static final Map<Integer, Turning> TURNING = new HashMap<>();

	static void flip(int entityId) {
		long now = System.currentTimeMillis();
		Turning t = TURNING.get(entityId);
		if (t == null || now >= t.until) {
			t = new Turning();
			t.start = now;
			t.until = now + TURN_MS;
			TURNING.put(entityId, t);
			return;
		}
		// one more half turn after the ones already queued (whole turns from the start, so each ends upright)
		t.until = Math.min(t.until + TURN_MS, t.start + ((now - t.start) / TURN_MS + MAX_QUEUED) * TURN_MS);
	}

	/** The item property: how far (0..1, eased) the hourglass of the staff this entity holds is through its turn. */
	public static float value(LivingEntity entity) {
		if (entity == null || TURNING.isEmpty()) return 0f;
		Turning t = TURNING.get(entity.getId());
		if (t == null) return 0f;
		long now = System.currentTimeMillis();
		if (now >= t.until) {
			TURNING.remove(entity.getId());
			return 0f;
		}
		float f = ((now - t.start) % TURN_MS) / (float) TURN_MS;
		// slow out, fast through the middle, slow in: a hand turning it over
		return Mth.clamp(f * f * (3f - 2f * f), 0f, 0.999f);
	}

	/** Forget everything (a new world). */
	static void clear() {
		TURNING.clear();
	}
}
