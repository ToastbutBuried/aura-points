package com.toast.aurapoints.classes.moves;

/**
 * Every move there is, with its clock in ticks. Shared by the server (which decides) and the client (which already shows it
 * while the packet travels), so both always mean the same thing. Sent as its ordinal: only add at the end.
 */
public enum Move {
	NONE(0, 0, 0),
	/** The string: left, right, heavy kick. */
	JAB(1, 7, 5), CROSS(1, 8, 6), HEAVY(3, 13, 11),
	/** In the air until something is hit or the ground comes. */
	FLYING(1, 14, 10), AXE(1, 40, 8), AXE_LAND(0, 12, 8),
	UPPERCUT(4, 17, 14), SPIN_KICK(4, 18, 14), TAKEDOWN(5, 20, 18),
	/** Reaching for somebody who is not there / lifting them / the throw / slamming them down / putting down. */
	REACH(0, 8, 6), LIFT(0, 9, 6), THROW(1, 11, 8), SLAM(0, 14, 10), PUT(0, 9, 6), CATCH(0, 10, 6),
	PARRY(0, 9, 3), BLOCK(0, 6, 0), WALL_KICK(0, 9, 4), THROW_ARROW(1, 9, 6),
	// ---- classes (each builder tunes the numbers of their own line; nobody changes the order)
	SHIELD_BASH(2, 11, 9), SHIELD_THROW(3, 13, 10), SHIELD_CATCH(0, 9, 4), COVER_LEAP(0, 14, 10), SPRING(0, 10, 6),
	SLIDE(0, 20, 6), VAULT(0, 11, 4), WALL_RUN(0, 20, 0), ROLL(0, 12, 6), SLIDE_KICK(2, 11, 8),
	STUDY(0, 34, 0), BIG_CHARGE(0, 70, 0), BIG_SWING(2, 15, 14), WHET(0, 26, 10),
	STIR(0, 16, 0), DISH_TOSS(2, 11, 8), BONK(2, 11, 9),
	PICKPOCKET(0, 60, 0), CAUGHT(0, 16, 8), SLAP(1, 10, 8),
	SWORD_PARRY(0, 9, 2), PARRY_MISS(0, 14, 14), RIPOSTE(2, 12, 9), DRAW_CUT(3, 14, 12),
	/** Duelist: the tap itself, blade up; SWORD_PARRY is the clash. */
	SWORD_READY(0, 10, 0),
	// ---- 6.5.0: finishers on a staggered enemy, one per class, and each class's new moves. Everybody tunes only their own lines.
	FINISH_CUT(2, 18, 12), RIPOSTE_PASS(1, 13, 9), RIPOSTE_FALL(1, 14, 10),
	FINISH_SHIELD(3, 18, 12), BASH_WIDE(3, 16, 12),
	FINISH_KICKOFF(3, 18, 12), STEP_DASH(0, 8, 5), FLOW_KICK(2, 15, 11),
	FINISH_CLEAVE(3, 18, 13), BOW_POWER(0, 12, 6),
	FINISH_PAN(2, 17, 12), PAN_UP(0, 10, 0), PAN_CLANG(0, 9, 2),
	FINISH_SWIPE(3, 18, 12), DISARM(2, 14, 9), TRINKET_TOSS(2, 12, 8);

	/** When it hits, how long it shows, when the next move may start. */
	public final int contact, length, cooldown;

	Move(int contact, int length, int cooldown) {
		this.contact = contact;
		this.length = length;
		this.cooldown = cooldown;
	}

	private static final Move[] ALL = values();

	public static Move of(int i) {
		return i < 0 || i >= ALL.length ? NONE : ALL[i];
	}

	/** What the client leaves of the walking keys while a load is too heavy to sprint (below 0.8 the game starts no sprint). */
	public static final float NO_SPRINT = 0.79f;

	/** Ticks after a punch in which the next click goes on with the string. */
	public static final int STRING = 16;

	/** The next move of the string. */
	public static Move next(Move last, long since) {
		if (since > STRING + last.cooldown) return JAB;
		return last == JAB ? CROSS : last == CROSS ? HEAVY : JAB;
	}
}
