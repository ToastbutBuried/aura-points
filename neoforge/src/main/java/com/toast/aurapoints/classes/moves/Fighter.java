package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.core.Store;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the server remembers about one player's bare hands. Forgotten on logout; the two settings live in {@link Store}. */
final class Fighter {
	private static final Map<UUID, Fighter> ALL = new HashMap<>();

	static Fighter of(ServerPlayer p) {
		return ALL.computeIfAbsent(p.getUUID(), k -> new Fighter());
	}

	static void forget(ServerPlayer p) {
		ALL.remove(p.getUUID());
	}

	static void clear() {
		ALL.clear();
	}

	// the string and the move that is about to land
	Move last = Move.NONE;
	long lastAt = -1000, ready;
	Move pending = Move.NONE;
	int pendingTarget = -1;
	long pendingAt;
	boolean finisherFlip;

	// flying kick and axe kick
	long flyingUntil = -1, flyingReady;
	final Set<Integer> flyingHit = new HashSet<>();
	Vec3 flyingDir = Vec3.ZERO;
	boolean axe;
	long axeReady;
	float axeFall;
	long softFallUntil = -1;

	// guard
	boolean guard;
	long guardSince = -1000, guardEnded = -1000;
	int caughtArrows;
	long caughtAt;

	boolean downed;

	// in somebody's arms: jump taps to get free
	int taps;
	long tapAt = -1000;
	boolean jumping;
	/** Nobody grabs them again until then. */
	long noGrabUntil = -1;

	// carrying
	long grabPressed = -1000;
	long chargeSince = -1;
	boolean slam;
	double slamTop;
	int slamAir;

	long sprinted = -1000;
	/** What their client was told last: any item counts as an empty hand here; a mob is after them. */
	boolean anyHands, hunted;
	String hint = "";

	/** /hands off: this player's clicks stay vanilla. */
	static boolean on(ServerPlayer p) {
		return !Store.of(p).getBoolean("handsOff");
	}

	/** /hands grabme off: friends cannot pick this player up. */
	static boolean grabMe(ServerPlayer p) {
		return !Store.of(p).getBoolean("noGrab");
	}

	void calm() {
		last = Move.NONE;
		pending = Move.NONE;
		pendingTarget = -1;
		flyingUntil = -1;
		flyingHit.clear();
		axe = false;
		guard = false;
		caughtArrows = 0;
		taps = 0;
		chargeSince = -1;
		slam = false;
	}
}
