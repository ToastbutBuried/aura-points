package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Rooted;
import com.toast.aurapoints.ability.Stun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.toast.aurapoints.arena.Arena.RING_FLOOR;
import static com.toast.aurapoints.arena.Arena.RING_R;
import static com.toast.aurapoints.arena.Arena.RING_Z;

/**
 * What moves in the ring mid-fight, per RingLayout: the pillars ({@link RingPillars}), Updraft's vents, Low Tide's water,
 * Clockwork's turning wall, Eruption's lava and Blackout's darkness. Duel and Match call {@link #reset} when a fight starts,
 * {@link #tick} while it runs and {@link #stop} when it is over. Everything big is announced a few seconds ahead.
 */
final class RingMotion {

	private RingMotion() {
	}

	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	private static final int WARNING = 60;

	/** When the fight began; MAX = nothing moves. */
	private static long began = Long.MAX_VALUE;

	/** A fight starts: everything back where the map has it. (ArenaBuilder.resetRing does that too; a wave that starts over comes without it.) */
	static void reset(ServerLevel level, long now) {
		RingPillars.reset(now);
		began = now;
		VENTED.clear();
		if (wet) dry(level, 0);
		wet = false;
		if (turn != FIRST_TURN && RingLayout.current == RingLayout.CLOCKWORK) turnTo(level, FIRST_TURN);
		turn = goal = FIRST_TURN;
		lava = RING_R + 1;
	}

	/** Between rounds and after a match: all quiet. */
	static void stop() {
		RingPillars.stop();
		began = Long.MAX_VALUE;
	}

	static void tick(ServerLevel level, long now) {
		RingPillars.tick(level, now);
		if (began == Long.MAX_VALUE) return;
		int t = (int) (now - began);
		switch (RingLayout.current) {
			case UPDRAFT -> vents(level, t);
			case LOW_TIDE -> tide(level, t);
			case CLOCKWORK -> clock(level, t);
			case ERUPTION -> eruption(level, t);
			case BLACKOUT -> blackout(level, t);
			default -> {
			}
		}
	}

	/** Everyone in the arena, the dev tests' fake players too. */
	private static List<ServerPlayer> players(ServerLevel level) {
		if (Duel.TEST_PLAYERS.isEmpty()) return level.players();
		List<ServerPlayer> all = new ArrayList<>(level.players());
		all.addAll(Duel.TEST_PLAYERS.values());
		return all;
	}

	private static Vec3 middle() {
		return new Vec3(0.5, RING_FLOOR + 2, RING_Z + 0.5);
	}

	/** Standing in the pit itself (not watching from the rim). */
	private static boolean inPit(LivingEntity e) {
		double x = e.getX() - 0.5, z = e.getZ() - RING_Z - 0.5;
		return !e.isSpectator() && x * x + z * z <= (RING_R + 0.5) * (RING_R + 0.5) && e.getY() < RING_FLOOR + 24;
	}

	private static void toPit(ServerLevel level, String text, net.minecraft.ChatFormatting color) {
		for (ServerPlayer p : players(level)) if (inPit(p)) ArenaFx.title(p, net.minecraft.network.chat.Component.empty(), net.minecraft.network.chat.Component.literal(text).withStyle(color));
	}

	// ---- Updraft ------------------------------------------------------------------------------

	/** Straight up this fast is about six blocks: the deck and a bit. */
	private static final double LIFT = 1.04;
	private static final int VENT_REST = 20;
	/** When a vent last threw this player. */
	private static final Map<UUID, Integer> VENTED = new HashMap<>();

	private static void vents(ServerLevel level, int t) {
		if (t % 3 == 0) {
			for (int[] v : RingMaps.VENTS) {
				// count 0 = one particle flying that way
				double x = v[0] + level.getRandom().nextDouble() * 2 - 0.5, z = RING_Z + v[1] + level.getRandom().nextDouble() * 2 - 0.5;
				AuraFx.particles(level, ParticleTypes.CLOUD, x, RING_FLOOR + 1.1, z, 0, 0, 1, 0, 0.45);
			}
		}
		for (ServerPlayer p : players(level)) {
			// sneak to stand on one
			if (!inPit(p) || p.isShiftKeyDown() || p.getY() > RING_FLOOR + 1.6 || Stun.isStunned(p) || Rooted.isRooted(p)) continue;
			Integer last = VENTED.get(p.getUUID());
			if (last != null && t - last < VENT_REST) continue;
			for (int[] v : RingMaps.VENTS) {
				if (Math.abs(p.getX() - v[0] - 0.5) > 1.5 || Math.abs(p.getZ() - RING_Z - v[1] - 0.5) > 1.5) continue;
				VENTED.put(p.getUUID(), t);
				Vec3 m = p.getDeltaMovement();
				p.setDeltaMovement(m.x, LIFT, m.z);
				p.hurtMarked = true;
				AuraFx.particles(level, ParticleTypes.GUST, v[0] + 0.5, RING_FLOOR + 1.5, RING_Z + v[1] + 0.5, 1, 0, 0, 0, 0);
				ArenaFx.sound(level, p.position(), AuraSounds.WIND_CHARGE_BURST.value(), 0.8f, 1.1f);
				break;
			}
		}
	}

	// ---- Low Tide -----------------------------------------------------------------------------

	private static final int DRY = 25 * 20, WET = 12 * 20, FLOW = RING_R;
	private static boolean wet;

	private static void tide(ServerLevel level, int t) {
		int at = t % (DRY + WET);
		if (at == DRY - WARNING) {
			toPit(level, "The tide is coming in", net.minecraft.ChatFormatting.AQUA);
			ArenaFx.sound(level, middle(), AuraSounds.GENERIC_SPLASH.value(), 1.2f, 0.6f);
		}
		if (at >= DRY - WARNING && at < DRY && at % 4 == 0) AuraFx.ring(level, 0.5, RING_FLOOR + 1.1, RING_Z + 0.5, RING_R - 1, ParticleTypes.SPLASH, 60);
		if (at >= DRY && at < DRY + FLOW) {
			// from the wall inward, a ring a tick
			if (at == DRY) ArenaFx.sound(level, middle(), AuraSounds.PLAYER_SPLASH_HIGH_SPEED.value(), 1.5f, 0.6f);
			wet = true;
			flood(level, RING_R - (at - DRY));
		} else if (at < FLOW && wet) {
			// and out again from the middle
			if (at == 0) ArenaFx.sound(level, middle(), AuraSounds.GENERIC_SPLASH.value(), 1.2f, 0.8f);
			dry(level, RING_R - at);
			if (at == FLOW - 1) {
				dry(level, 0);
				wet = false;
			}
		}
	}

	/** Water one deep on everything of the floor at least {@code from} out that has nothing on it. */
	private static void flood(ServerLevel level, double from) {
		for (int x = -RING_R; x <= RING_R; x++) {
			for (int dz = -RING_R; dz <= RING_R; dz++) {
				double d = Math.sqrt(x * x + dz * dz);
				if (d > RING_R + 0.5 || d <= from - 1 || d > from + 2) continue;
				BlockPos pos = new BlockPos(x, RING_FLOOR + 1, RING_Z + dz);
				BlockState state = level.getBlockState(pos);
				if (state.isAir()) level.setBlock(pos, Blocks.WATER.defaultBlockState(), FLAGS);
				else if (state.getBlock() instanceof SlabBlock) level.setBlock(pos, state.setValue(SlabBlock.WATERLOGGED, true), FLAGS);
			}
		}
	}

	/**
	 * No water (or a frost ability's ice on it) left within {@code RING_R - keep} of the middle; keep 0 = none at all, also where it
	 * ran into an open wave gate.
	 */
	private static void dry(ServerLevel level, double keep) {
		int out = RING_R + 5;
		double r = keep <= 0 ? out + 1 : RING_R - keep;
		for (int x = -out; x <= out; x++) {
			for (int dz = -out; dz <= out; dz++) {
				if (x * x + dz * dz > r * r) continue;
				BlockPos pos = new BlockPos(x, RING_FLOOR + 1, RING_Z + dz);
				BlockState state = level.getBlockState(pos);
				if (state.is(Blocks.WATER) || state.is(Blocks.FROSTED_ICE)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
				else if (state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.WATERLOGGED)) level.setBlock(pos, state.setValue(SlabBlock.WATERLOGGED, false), FLAGS);
			}
		}
	}

	// ---- Clockwork ----------------------------------------------------------------------------

	/** The wall's gaps start on the diagonals, toward the wave gates. */
	static final double FIRST_TURN = 45;
	private static final int TURN_EVERY = 15 * 20, TURN_STEP = 3;
	private static double turn = FIRST_TURN, goal = FIRST_TURN;

	private static void clock(ServerLevel level, int t) {
		int at = t % TURN_EVERY;
		if (at >= TURN_EVERY - 40 && at % 10 == 0) ArenaFx.sound(level, middle(), AuraSounds.NOTE_BLOCK_HAT.value(), 1.2f, 0.6f);
		if (at == 0 && t > 0) {
			goal = turn + 45;
			ArenaFx.sound(level, middle(), AuraSounds.PISTON_EXTEND.value(), 1.5f, 0.5f);
		}
		if (turn >= goal || t % TURN_STEP != 0) return;
		turnTo(level, turn + 3);
		if (t % (TURN_STEP * 3) == 0) ArenaFx.sound(level, middle(), AuraSounds.GRINDSTONE_USE.value(), 0.9f, 0.6f);
	}

	private static void turnTo(ServerLevel level, double to) {
		for (int x = -13; x <= 13; x++) {
			for (int dz = -13; dz <= 13; dz++) {
				double a = RingMaps.angle(x, dz);
				boolean stands = RingMaps.wall(a, to);
				if (!RingMaps.track(Math.sqrt(x * x + dz * dz)) || stands == RingMaps.wall(a, turn)) continue;
				BlockPos foot = new BlockPos(x, RING_FLOOR + 1, RING_Z + dz);
				if (stands) aside(level, foot);
				for (int h = 1; h <= RingMaps.WALL_H; h++) level.setBlock(foot.above(h - 1), stands ? RingMaps.wallBlock(h) : Blocks.AIR.defaultBlockState(), FLAGS);
			}
		}
		turn = to;
	}

	/** Whoever is where the wall comes is moved off its track, to the side they are nearer. */
	private static void aside(ServerLevel level, BlockPos foot) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(foot).expandTowards(0, RingMaps.WALL_H - 1, 0))) {
			if (e.isSpectator()) continue;
			double x = e.getX() - 0.5, z = e.getZ() - RING_Z - 0.5, d = Math.max(0.1, Math.hypot(x, z)), half = e.getBbWidth() / 2 + 0.1;
			double r = d < 12 ? 10.7 - half : 13.3 + half;
			e.teleportTo(0.5 + x / d * r, e.getY(), RING_Z + 0.5 + z / d * r);
		}
	}

	// ---- Eruption -----------------------------------------------------------------------------

	private static final int CALM = 20 * 20, BITE_EVERY = 10 * 20, BITE = 2, LAST_R = 7;
	/** Lava from here out. */
	private static int lava = RING_R + 1;

	private static void eruption(ServerLevel level, int t) {
		if (lava <= LAST_R || t < CALM - WARNING) return;
		int at = (t - CALM + BITE_EVERY) % BITE_EVERY, next = Math.max(LAST_R, lava - BITE - (lava > RING_R ? 1 : 0));
		if (at == BITE_EVERY - WARNING) {
			// the strip that goes next glows first
			ringBlocks(level, next, Blocks.MAGMA_BLOCK.defaultBlockState(), false);
			if (lava > RING_R) toPit(level, "Lava from the edge!", net.minecraft.ChatFormatting.RED);
			ArenaFx.sound(level, middle(), AuraSounds.LAVA_AMBIENT.value(), 1.5f, 0.6f);
		}
		if (at >= BITE_EVERY - WARNING && at % 5 == 0) AuraFx.ring(level, 0.5, RING_FLOOR + 1.1, RING_Z + 0.5, next + 1, ParticleTypes.FLAME, next * 4);
		if (at == 0 && t >= CALM) {
			ringBlocks(level, next, Blocks.LAVA.defaultBlockState(), true);
			AuraFx.ring(level, 0.5, RING_FLOOR + 1.3, RING_Z + 0.5, next + 1, ParticleTypes.LAVA, next * 2);
			ArenaFx.sound(level, middle(), AuraSounds.LAVA_POP.value(), 1.5f, 0.6f);
			lava = next;
		}
	}

	/** The floor from {@code next} out to the lava, and what stands on it gone if {@code clear}. */
	private static void ringBlocks(ServerLevel level, int next, BlockState floor, boolean clear) {
		for (int x = -RING_R; x <= RING_R; x++) {
			for (int dz = -RING_R; dz <= RING_R; dz++) {
				double d = Math.sqrt(x * x + dz * dz);
				if (d > RING_R + 0.5 || d <= next + 0.5 || d > lava + 0.5) continue;
				BlockPos pos = new BlockPos(x, RING_FLOOR, RING_Z + dz);
				level.setBlock(pos, floor, FLAGS);
				if (clear) for (int h = 1; h <= 5; h++) if (level.getBlockState(pos.above(h)).is(Blocks.BASALT) || level.getBlockState(pos.above(h)).is(Blocks.SHROOMLIGHT)) level.setBlock(pos.above(h), Blocks.AIR.defaultBlockState(), FLAGS);
			}
		}
	}

	// ---- Blackout -----------------------------------------------------------------------------

	private static final int LIGHT = 30 * 20, DARK = 8 * 20;

	private static void blackout(ServerLevel level, int t) {
		int at = t % (LIGHT + DARK);
		if (at == LIGHT - WARNING) {
			toPit(level, "The light is fading", net.minecraft.ChatFormatting.DARK_PURPLE);
			ArenaFx.sound(level, middle(), AuraSounds.BEACON_DEACTIVATE.value(), 1.5f, 0.6f);
		}
		if (at == LIGHT) {
			for (ServerPlayer p : players(level)) if (inPit(p)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, DARK, 0, true, false, false));
		}
		if (at == 0 && t > 0) ArenaFx.sound(level, middle(), AuraSounds.BEACON_ACTIVATE.value(), 1.2f, 1.2f);
		// the crystals show the way meanwhile
		if (at >= LIGHT && t % 3 == 0) {
			for (double[] c : RingMaps.CRYSTALS) {
				double x = Math.round(Math.cos(Math.toRadians(c[1])) * c[0]) + 0.5, z = RING_Z + Math.round(Math.sin(Math.toRadians(c[1])) * c[0]) + 0.5;
				AuraFx.particles(level, ParticleTypes.END_ROD, x, RING_FLOOR + 1 + c[2] / 2, z, 3, 0.6, c[2] / 3, 0.6, 0.01);
			}
		}
	}
}
