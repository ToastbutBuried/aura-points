package com.toast.aurapoints.classes.moves;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** What the moves sound like: vanilla sounds in thin layers, each move its own mix. */
final class Sounds {
	private Sounds() {
	}

	private static void play(ServerLevel l, Vec3 at, SoundEvent s, float volume, float pitch) {
		l.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch * (0.96f + l.random.nextFloat() * 0.08f));
	}

	/** The air: when a move starts. */
	static void whoosh(ServerLevel l, Vec3 at, Move m) {
		switch (m) {
			case JAB -> play(l, at, SoundEvents.PLAYER_ATTACK_WEAK, 0.35f, 1.7f);
			case CROSS -> play(l, at, SoundEvents.PLAYER_ATTACK_WEAK, 0.45f, 1.25f);
			case HEAVY, SPIN_KICK -> play(l, at, SoundEvents.PLAYER_ATTACK_SWEEP, 0.4f, 0.8f);
			case FLYING -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_SWEEP, 0.4f, 1.25f);
				play(l, at, SoundEvents.BREEZE_JUMP, 0.25f, 1.5f);
			}
			case AXE -> play(l, at, SoundEvents.PLAYER_ATTACK_SWEEP, 0.45f, 0.6f);
			case UPPERCUT -> play(l, at, SoundEvents.PLAYER_ATTACK_SWEEP, 0.4f, 1.0f);
			case THROW, THROW_ARROW -> {
				play(l, at, SoundEvents.WIND_CHARGE_THROW, 0.45f, 0.75f);
				play(l, at, SoundEvents.PLAYER_ATTACK_SWEEP, 0.3f, 0.7f);
			}
			case REACH -> play(l, at, SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.25f, 1.4f);
			case WALL_KICK -> {
				play(l, at, SoundEvents.GOAT_STEP, 0.7f, 0.8f);
				play(l, at, SoundEvents.BREEZE_JUMP, 0.25f, 1.3f);
			}
			default -> {
			}
		}
	}

	/** The body: when it lands on somebody. */
	static void hit(ServerLevel l, Vec3 at, Move m) {
		switch (m) {
			case JAB -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_STRONG, 0.45f, 1.55f);
				play(l, at, SoundEvents.WOOL_HIT, 0.5f, 1.4f);
			}
			case CROSS -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_STRONG, 0.6f, 1.1f);
				play(l, at, SoundEvents.WOOL_HIT, 0.7f, 0.8f);
			}
			case HEAVY -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6f, 0.8f);
				play(l, at, SoundEvents.WOOD_HIT, 0.5f, 0.6f);
			}
			case FLYING, SPIN_KICK -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6f, 1.0f);
				play(l, at, SoundEvents.MACE_SMASH_AIR, 0.4f, 1.2f);
			}
			case UPPERCUT -> {
				play(l, at, SoundEvents.PLAYER_ATTACK_CRIT, 0.6f, 0.8f);
				play(l, at, SoundEvents.MACE_SMASH_AIR, 0.5f, 0.9f);
			}
			case AXE -> play(l, at, SoundEvents.PLAYER_ATTACK_CRIT, 0.5f, 0.7f);
			default -> play(l, at, SoundEvents.PLAYER_ATTACK_STRONG, 0.5f, 1f);
		}
	}

	static void ground(ServerLevel l, Vec3 at, float power) {
		play(l, at, SoundEvents.MACE_SMASH_GROUND, 0.35f + 0.35f * power, 1.15f - 0.25f * power);
	}

	static void slam(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 0.55f, 0.95f);
		play(l, at, SoundEvents.GENERIC_BIG_FALL, 0.7f, 0.7f);
	}

	static void wall(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.GENERIC_BIG_FALL, 0.8f, 0.8f);
		play(l, at, SoundEvents.WOOD_HIT, 0.7f, 0.5f);
	}

	static void body(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.GENERIC_SMALL_FALL, 0.7f, 0.8f);
		play(l, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.4f, 0.9f);
	}

	static void bowl(ServerLevel l, Vec3 at, int n) {
		play(l, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6f, 0.9f);
		// more pins, higher
		play(l, at, SoundEvents.BAMBOO_WOOD_HIT, 0.8f, Math.min(1.8f, 0.9f + 0.18f * n));
	}

	static void parry(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.SHIELD_BLOCK, 0.6f, 1.6f);
		play(l, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.5f);
	}

	static void block(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.SHIELD_BLOCK, 0.35f, 0.8f);
	}

	static void grab(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.9f, 0.8f);
		play(l, at, SoundEvents.WOOL_PLACE, 0.5f, 0.7f);
	}

	static void shake(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.DECORATED_POT_HIT, 0.7f, 1.3f);
		play(l, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.5f, 1.3f);
	}

	static void put(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.WOOL_PLACE, 0.7f, 0.9f);
	}

	static void caught(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1f, 1.2f);
		play(l, at, SoundEvents.NOTE_BLOCK_BELL.value(), 0.3f, 1.4f);
	}

	static void wriggle(ServerLevel l, Vec3 at, int n) {
		play(l, at, SoundEvents.WOOL_HIT, 0.8f, 1f + 0.15f * n);
	}

	static void free(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.WOOL_BREAK, 0.8f, 1.2f);
		play(l, at, SoundEvents.PLAYER_ATTACK_WEAK, 0.4f, 1.4f);
	}

	static void stagger(ServerLevel l, Vec3 at) {
		play(l, at, SoundEvents.GOAT_RAM_IMPACT, 0.45f, 1.25f);
		play(l, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, 0.8f);
	}

	static void takedown(ServerLevel l, Vec3 at) {
		// quiet on purpose
		play(l, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.5f, 0.6f);
		play(l, at, SoundEvents.WOOL_FALL, 0.5f, 0.7f);
	}
}
