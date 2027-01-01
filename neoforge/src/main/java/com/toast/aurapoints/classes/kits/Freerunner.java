package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parkour: slides, vaults and wall runs that fill Flow, and hits that keep the speed. The own client moves the player
 * (ClientFreerunner); here it is believed or not, and everything that touches others or the damage happens here.
 */
final class Freerunner extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("chain", "Chain three different moves without stopping", 5, "Wall Run"),
			new PlayerClass.Feat("wallhit", "Hit an enemy out of a wall run or slide", 10, "Free Dodge and Flow Kick"));

	private static final int NONE = 0, SLIDE = 1, WALL = 2, DODGE = 4, STEP = 5;

	private int doing;
	private long since, restUntil, sprinted = -100, grounded = -100, vaulted = -100, rollAsked = -100, handy = -100, kickAt = -1, movedAt = -1000;
	private int kickAim = -1, walls;
	private Vec3 way = Vec3.ZERO, was;
	private double pace;
	private int still;
	private boolean kicked;
	private float flow;
	/** Quick step: the next one from, watched until, where it began. */
	private long stepReady, stepUntil = -1;
	private Vec3 stepFrom = Vec3.ZERO;
	/** Flow kick in the air: at whom, since when. The finisher: at whom, when it lands, no fall damage until. */
	private int flyAim = -1, finishAim = -1;
	private long flySince, finishAt = -1, softUntil = -1;
	/** One of our own hits is being dealt right now: it is no click that could become the finisher. */
	private boolean hitting;
	/** What {@link #tellPals} said last, null = nothing yet. */
	private int[] pals;
	private String lastMove = "";
	private final Set<String> chain = new HashSet<>();
	private final Set<Integer> tripped = new HashSet<>(), counted = new HashSet<>();

	@Override
	public List<String> moves() {
		return List.of(
				"Sprint + sneak|Slide under and into things. Click: kick|1",
				"Hold jump at a ledge|Vault over it, 2 blocks high|1",
				"Sneak just before landing|Roll off a fall|1",
				"Double-tap left, right or back|Quick step, costs a quarter of the Flow|1",
				"Click a staggered enemy, empty hand|Kick off their chest, flip back|1",
				"Hold jump along a wall|Wall run. Jump again: off it|2",
				"Full Flow|The next hit misses you|3",
				"Full Flow, sprint + click, empty hand|Or spend it all: flying kick|3");
	}

	@Override
	protected void start() {
		was = player.position();
		CompoundTag t = new CompoundTag();
		t.putInt("st", Math.max(4, AuraConfig.RUNNER_SLIDE_TICKS));
		t.putInt("sr", Math.max(0, AuraConfig.RUNNER_SLIDE_REST));
		t.putInt("ro", Math.max(1, AuraConfig.RUNNER_ROLL_TICKS));
		t.putInt("wt", Math.max(1, AuraConfig.RUNNER_WALL_TICKS));
		t.putInt("wm", AuraConfig.RUNNER_WALL_MAX);
		t.putFloat("sb", Math.max(1, AuraConfig.RUNNER_SLIDE_BOOST));
		t.putFloat("dc", AuraConfig.RUNNER_STEP_COST);
		t.putFloat("db", Math.max(0, Math.min(8, AuraConfig.RUNNER_STEP_BLOCKS)));
		t.putInt("dt", AuraConfig.RUNNER_STEP_TAP);
		t.putInt("dr", Math.max(0, AuraConfig.RUNNER_STEP_REST));
		t.putFloat("kr", AuraConfig.RUNNER_FLOW_KICK_RANGE);
		Net.send(player, "runme", t);
	}

	@Override
	protected void stop() {
		if (doing != NONE) end(true);
	}

	// ---- what the client says

	private boolean able() {
		return MovesApi.impl.able(player) && MovesApi.impl.carried(player) == null && !player.isInWater() && !player.isInLava() && !player.getAbilities().flying && !player.onClimbable();
	}

	@Override
	protected void input(String action, CompoundTag t) {
		long now = now();
		switch (action) {
			case "slide" -> {
				// a little mercy: the client counts its own ticks and may be a step ahead
				if (doing == SLIDE) return;
				if (!able() || now < restUntil - 3 || now - sprinted > 10 || now - grounded > 10) {
					refuse();
					return;
				}
				if (doing != NONE) end(false);
				doing = SLIDE;
				since = now;
				way = way(t);
				kicked = false;
				tripped.clear();
				counted.clear();
				low();
				tell(SLIDE, 0);
				MovesApi.impl.showMove(player, Move.SLIDE, null);
				sound(player, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8f, 0.7f);
				sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.25f, 0.6f);
				did("slide");
			}
			case "kick" -> {
				if (doing != SLIDE || kicked || !player.getMainHandItem().isEmpty()) return;
				kicked = true;
				kickAt = now + Move.SLIDE_KICK.contact;
				kickAim = t.contains("id") ? t.getInt("id") : -1;
				MovesApi.impl.showMove(player, Move.SLIDE_KICK, null);
				sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.4f, 1.2f);
			}
			case "vault" -> {
				if (!able() || now - vaulted < 6 || !FreerunnerGround.edgeNear(player)) return;
				if (doing != NONE) end(false);
				vaulted = now;
				MovesApi.impl.showMove(player, Move.VAULT, null);
				sound(player, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7f, 1.2f);
				sound(player, SoundEvents.GOAT_STEP, 0.6f, 1.1f);
				did("vault");
			}
			case "roll" -> {
				// only the first press of a row counts: hammering the key is no timing
				if (able() && !player.onGround() && now - rollAsked > 12) rollAsked = now;
			}
			case "wall" -> {
				if (level() < 2 || !able() || walls >= AuraConfig.RUNNER_WALL_MAX || player.onGround() || now - sprinted > 10 || !FreerunnerGround.beside(player)) {
					refuse();
					return;
				}
				if (doing != NONE) end(false);
				doing = WALL;
				since = now;
				walls++;
				way = way(t);
				counted.clear();
				tell(WALL, t.getInt("side") < 0 ? -1 : 1);
				MovesApi.impl.showMove(player, Move.WALL_RUN, null);
				did("wall");
			}
			case "off" -> {
				if (now - handy > 6 || !able()) return;
				if (doing != NONE) end(false);
				player.resetFallDistance();
				MovesApi.impl.showMove(player, Move.WALL_KICK, null);
				sound(player, SoundEvents.GOAT_STEP, 0.7f, 0.8f);
				sound(player, SoundEvents.BREEZE_JUMP, 0.25f, 1.3f);
				did("off");
			}
			case "step" -> step(t.getInt("d"));
			case "fly" -> fly(t.getInt("id"));
			// the finisher, seen by the client before vanilla makes a punch of the click
			case "finish" -> {
				if (!tryFinish(MovesApi.impl.aimed(player))) refuse();
			}
			case "end" -> {
				if (doing != NONE) end(false);
			}
			default -> {
			}
		}
	}

	private Vec3 way(CompoundTag t) {
		Vec3 d = new Vec3(t.getFloat("x"), 0, t.getFloat("z"));
		return d.lengthSqr() > 0.5 && d.lengthSqr() < 1.5 ? d.normalize() : Vec3.directionFromRotation(0, player.getYRot());
	}

	private void refuse() {
		CompoundTag t = new CompoundTag();
		t.putBoolean("no", true);
		Net.send(player, "runme", t);
	}

	private void tell(int state, int side) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", player.getId());
		t.putInt("s", state);
		t.putInt("side", side);
		Net.sendTracking(player, "run", t);
	}

	// ---- quick step

	/** 1 = right, -1 = left, 2 = back. The client moves; here it is paid for. */
	private void step(int side) {
		long now = now();
		float cost = Math.max(0, AuraConfig.RUNNER_STEP_COST);
		// the bar the client sees is rounded: half a hundredth of mercy
		if (side != 1 && side != -1 && side != 2 || !able() || busy() || now < stepReady - 3 || flow + 0.006f < cost || now - grounded > 4
				|| player.isShiftKeyDown() || player.isUsingItem() || !FreerunnerGround.onBlocks(player)) {
			refuse();
			return;
		}
		flow = Math.max(0, flow - cost);
		stepReady = now + Math.max(0, AuraConfig.RUNNER_STEP_REST);
		stepUntil = now + 6;
		stepFrom = player.position();
		tell(STEP, side);
		MovesApi.impl.showMove(player, Move.STEP_DASH, null);
		way = Vec3.directionFromRotation(0, player.getYRot() + (side == 2 ? 180 : 90 * side)).scale(-0.6);
		dust();
		sound(player, SoundEvents.GOAT_STEP, 0.6f, 1.3f);
		sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.2f, 1.7f);
	}

	/** In the middle of a move that has the feet. */
	private boolean busy() {
		return doing != NONE || kickAt >= 0 || flyAim >= 0 || finishAt >= 0 || hitting;
	}

	// ---- Flow kick

	/** Somebody this near, in front, with nothing between. */
	private boolean ahead(LivingEntity e, double range) {
		if (e == player || !e.isAlive() || e instanceof ArmorStand || MovesApi.impl.held(e) || FreerunnerGround.gap(player.getBoundingBox(), e.getBoundingBox()) > range) return false;
		Vec3 to = e.position().subtract(player.position()).multiply(1, 0, 1);
		return (to.lengthSqr() < 0.25 || to.normalize().dot(Vec3.directionFromRotation(0, player.getYRot())) > 0.6) && foe(e) && player.hasLineOfSight(e);
	}

	/** An enemy, and nobody of the own party or team even where those may hurt each other: a click on them stays the plain punch it was. (Aura.friendly means every player outside the arena.) */
	private boolean foe(LivingEntity e) {
		return Aura.enemy(player, e) && !player.isAlliedTo(e) && !(e instanceof ServerPlayer o && Allies.allied(player, o));
	}

	private void fly(int id) {
		if (tryFinish(MovesApi.impl.aimed(player))) return;
		// their place on the client is a little behind: a block and a half of mercy
		if (level() < 3 || flow < 0.995f || !able() || busy() || !player.getMainHandItem().isEmpty() || now() - sprinted > 10
				|| !(player.level().getEntity(id) instanceof LivingEntity e) || !ahead(e, AuraConfig.RUNNER_FLOW_KICK_RANGE + 1.5)) {
			refuse();
			return;
		}
		flow = 0;
		flyAim = id;
		flySince = now();
		MovesApi.impl.showMove(player, Move.FLOW_KICK, e);
		sound(player, SoundEvents.BREEZE_JUMP, 0.5f, 1.2f);
		sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f, 0.7f);
	}

	/** In the air, foot first: it lands when they are close enough. */
	private void flying() {
		long age = now() - flySince;
		if (!able() || age > 12 || !(player.level().getEntity(flyAim) instanceof LivingEntity e) || !e.isAlive()) {
			flyAim = -1;
			return;
		}
		Vec3 at = player.getBoundingBox().getCenter();
		Aura.particles(player.serverLevel(), ParticleTypes.CLOUD, at.x, at.y - 0.2, at.z, 2, 0.15, 0.15, 0.15, 0.01);
		if (age < Move.FLOW_KICK.contact || !ahead(e, 1.5)) return;
		flyAim = -1;
		if (!strike(e, AuraConfig.RUNNER_FLOW_KICK_DAMAGE, AuraConfig.RUNNER_FLOW_KICK_BALANCE)) return;
		hurl(e, away(e), AuraConfig.RUNNER_FLOW_KICK_PUSH, 0.45);
		jolt(e, Move.FLOW_KICK);
		Vec3 c = e.getBoundingBox().getCenter();
		sound(e, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1, 0.7f);
		sound(e, SoundEvents.PLAYER_ATTACK_CRIT, 0.8f, 0.8f);
		sound(e, SoundEvents.MACE_SMASH_AIR, 0.8f, 0.9f);
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 20, 0.15, 0.2, 0.15, 0.8);
		Aura.particles(player.serverLevel(), ParticleTypes.CLOUD, c.x, c.y, c.z, 10, 0.1, 0.1, 0.1, 0.14);
	}

	private boolean strike(LivingEntity e, float damage, float balance) {
		hitting = true;
		try {
			return MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, damage, balance);
		} finally {
			hitting = false;
		}
	}

	/** From the player to them, flat. */
	private Vec3 away(LivingEntity e) {
		Vec3 d = e.position().subtract(player.position()).multiply(1, 0, 1);
		return d.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, player.getYRot()) : d.normalize();
	}

	/** Knocked away, and a wall behind them hurts. A boss hardly notices. */
	private void hurl(LivingEntity e, Vec3 dir, float push, double up) {
		boolean boss = Aura.boss(e);
		float k = boss ? Math.max(0, AuraConfig.RUNNER_BOSS_PUSH) : 1;
		MovesApi.impl.shove(e, dir.scale(push * k).add(0, up * k, 0));
		if (!boss) MovesApi.impl.watch(e, player);
	}

	/** Both stand still for a blink, the one who was hit jerks. */
	private void jolt(LivingEntity e, Move m) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putInt("by", player.getId());
		t.putInt("m", m.ordinal());
		Net.sendTracking(e, "hit", t);
	}

	// ---- the finisher: off their chest

	@Override
	protected boolean canFinish(LivingEntity e) {
		return able() && !busy() && stepUntil < 0 && player.getMainHandItem().isEmpty() && foe(e);
	}

	@Override
	protected void finish(LivingEntity e) {
		finishAim = e.getId();
		finishAt = now() + Move.FINISH_KICKOFF.contact;
		MovesApi.impl.showMove(player, Move.FINISH_KICKOFF, e);
		sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 0.8f);
		sound(player, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.7f, 1);
	}

	private void kickOff() {
		if (!able() || !(player.level().getEntity(finishAim) instanceof LivingEntity e)) return;
		Vec3 dir = away(e);
		boolean hit;
		hitting = true;
		try {
			hit = finisherHit(e);
		} finally {
			hitting = false;
		}
		if (!hit) return;
		if (e.isAlive()) hurl(e, dir, AuraConfig.RUNNER_FINISH_PUSH, 0.36);
		jolt(e, Move.FINISH_KICKOFF);
		// back and up in a flip; long enough for that and not for a cliff
		player.resetFallDistance();
		softUntil = now() + 24;
		CompoundTag t = new CompoundTag();
		t.putBoolean("off", true);
		t.putFloat("x", (float) -dir.x);
		t.putFloat("z", (float) -dir.z);
		Net.send(player, "runme", t);
		sound(e, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9f, 0.8f);
		sound(e, SoundEvents.WOOL_HIT, 1, 0.6f);
		sound(player, SoundEvents.BREEZE_JUMP, 0.4f, 1.4f);
		did("kickoff");
	}

	/** Whom the client must not take for an enemy: the rules (party, teams, own minions) are only known here. */
	private void tellPals() {
		int[] now = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(10), e -> e != player && e.isAlive() && (e instanceof ServerPlayer || e instanceof Enemy) && !foe(e))
				.stream().mapToInt(LivingEntity::getId).sorted().toArray();
		if (Arrays.equals(now, pals)) return;
		pals = now;
		CompoundTag t = new CompoundTag();
		t.putIntArray("pals", now);
		Net.send(player, "runme", t);
	}

	// ---- low

	/** Flat on the ground on this side too, at once: the next position of the client may already be under a slab. */
	private void low() {
		if (player.getForcedPose() != Pose.SWIMMING) player.setForcedPose(Pose.SWIMMING);
		if (player.getPose() != Pose.SWIMMING) player.setPose(Pose.SWIMMING);
	}

	private void end(boolean tellClient) {
		int what = doing;
		doing = NONE;
		if (what == SLIDE) {
			restUntil = now() + Math.max(0, AuraConfig.RUNNER_SLIDE_REST);
			// vanilla takes over: up if there is room, else as low as it must be. Somebody carried or down stays flat
			if (!MovesApi.impl.downed(player) && !MovesApi.impl.held(player) && player.getForcedPose() == Pose.SWIMMING) player.setForcedPose(null);
		}
		tell(NONE, 0);
		if (tellClient && !player.hasDisconnected()) refuse();
	}

	// ---- every tick

	@Override
	protected void tick() {
		long now = now();
		Vec3 at = player.position();
		double step = at.subtract(was).horizontalDistance();
		was = at;
		if (step > 4) step = 0;
		// positions come in packets, some ticks none: smooth
		pace = pace * 0.6 + step * 0.4;
		if (player.isSprinting()) sprinted = now;
		// the server's own guess of "on the ground" comes a moment early in a fall
		if (player.onGround() && player.fallDistance <= 0) {
			grounded = now;
			if (doing != WALL) walls = 0;
		}
		still = pace < 0.04 ? still + 1 : 0;

		if (doing == SLIDE) {
			if (!able() || now - since > 110) end(true);
			else {
				low();
				trip();
				if ((now - since) % 2 == 0 && player.onGround()) dust();
			}
		} else if (doing == WALL) {
			boolean wall = FreerunnerGround.beside(player);
			if (!able() || !wall && now - handy > 5 || now - since > AuraConfig.RUNNER_WALL_TICKS + 15) end(true);
			else {
				if (wall) handy = now;
				player.resetFallDistance();
				if ((now - since) % 4 == 0) {
					BlockState s = wallState();
					sound(player, s.getSoundType().getStepSound(), 0.35f, 1.1f);
					if (s.getRenderShape() != RenderShape.INVISIBLE) Aura.particles(player.serverLevel(), new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.1, at.z, 3, 0.15, 0.05, 0.15, 0.02);
				}
			}
		}
		if (kickAt >= 0 && now >= kickAt) {
			kickAt = -1;
			if (able()) kick();
		}

		if (flyAim >= 0) flying();
		if (finishAt >= 0 && now >= finishAt) {
			finishAt = -1;
			kickOff();
		}
		if (stepUntil >= 0) {
			// further than a step goes: whatever moves them now, it is not the step any more
			if (at.subtract(stepFrom).horizontalDistance() > AuraConfig.RUNNER_STEP_BLOCKS + 1.5) {
				stepUntil = -1;
				refuse();
			} else if (now > stepUntil) stepUntil = -1;
		}
		if (now % 10 == 0) tellPals();

		if (still > 20 || now - movedAt > 100) chain.clear();
		if (still > 10) flow -= AuraConfig.RUNNER_FLOW_DRAIN / 20;
		else if (now - movedAt > 60) flow -= AuraConfig.RUNNER_FLOW_FADE / 20;
		flow = Math.max(0, flow);
	}

	private BlockState wallState() {
		for (Vec3 side : List.of(new Vec3(0.6, 0, 0), new Vec3(-0.6, 0, 0), new Vec3(0, 0, 0.6), new Vec3(0, 0, -0.6))) {
			BlockState s = player.level().getBlockState(BlockPos.containing(player.position().add(side).add(0, 0.3, 0)));
			if (!s.isAir()) return s;
		}
		return player.level().getBlockState(player.blockPosition());
	}

	private void dust() {
		BlockState s = player.level().getBlockState(player.getOnPosLegacy());
		if (s.isAir() || s.getRenderShape() == RenderShape.INVISIBLE) return;
		Vec3 at = player.position().add(way.scale(0.5));
		Aura.particles(player.serverLevel(), new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.08, at.z, 5, 0.2, 0.03, 0.2, 0.05);
		if ((now() - since) % 4 == 0) sound(player, s.getSoundType().getHitSound(), 0.4f, 0.7f);
	}

	/** Whoever stands in the way of the feet falls over them. */
	private void trip() {
		AABB feet = player.getBoundingBox().expandTowards(way.scale(0.9)).inflate(0.3, 0.1, 0.3);
		for (LivingEntity e : targets(feet)) {
			if (!tripped.add(e.getId())) continue;
			if (!MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, AuraConfig.RUNNER_SLIDE_DAMAGE, AuraConfig.RUNNER_SLIDE_BALANCE)) continue;
			MovesApi.impl.shove(e, way.scale(0.15).add(0, 0.26, 0));
			MovesApi.impl.trip(e, player, e instanceof ServerPlayer ? Math.min(AuraConfig.RUNNER_TRIP_TICKS, AuraConfig.MOVES_STAGGER_PLAYER_TICKS) : AuraConfig.RUNNER_TRIP_TICKS);
			sound(e, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6f, 1.2f);
			sound(e, SoundEvents.WOOL_HIT, 0.8f, 0.8f);
		}
	}

	private List<LivingEntity> targets(AABB box) {
		return player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !MovesApi.impl.held(e)
				&& Aura.enemy(player, e) && player.hasLineOfSight(e));
	}

	private void kick() {
		Vec3 look = Vec3.directionFromRotation(0, player.getYRot()), from = player.position();
		LivingEntity best = null;
		double bestScore = 0.55;
		for (LivingEntity e : targets(player.getBoundingBox().inflate(2.6, 1, 2.6))) {
			Vec3 to = e.position().subtract(from).multiply(1, 0, 1);
			double far = to.length() - e.getBbWidth() / 2;
			if (far > 2.4) continue;
			double score = far < 0.5 ? 1 : to.normalize().dot(look) + (e.getId() == kickAim ? 0.5 : 0);
			if (score > bestScore) {
				bestScore = score;
				best = e;
			}
		}
		if (best == null || !strike(best, AuraConfig.RUNNER_KICK_DAMAGE, AuraConfig.RUNNER_KICK_BALANCE)) return;
		tripped.add(best.getId());
		Vec3 d = best.position().subtract(from).multiply(1, 0, 1);
		d = d.lengthSqr() < 0.01 ? look : d.normalize();
		MovesApi.impl.shove(best, d.scale(0.85).add(0, 0.42, 0));
		MovesApi.impl.watch(best, player);
		sound(best, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.7f, 0.9f);
		sound(best, SoundEvents.MACE_SMASH_AIR, 0.4f, 1.2f);
		Vec3 c = best.getBoundingBox().getCenter();
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 12, 0.15, 0.15, 0.15, 0.4);
		did("kick");
	}

	// ---- Flow

	/** A move was done. A different one than before fills Flow; three different ones in one go are the feat. */
	private void did(String move) {
		flow = Math.min(1, flow + (move.equals(lastMove) ? 0.25f : 1) * Math.max(0, AuraConfig.RUNNER_FLOW_MOVE));
		if (flow > 0.995f) flow = 1;
		lastMove = move;
		movedAt = now();
		chain.add(move);
		if (chain.size() >= 3) {
			chain.clear();
			feat("chain", 1);
			player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 1.4f);
		}
	}

	@Override
	protected float resource() {
		return flow;
	}

	/** Full Flow: the next blow goes past. */
	@Override
	protected void incoming(LivingIncomingDamageEvent event) {
		var s = event.getSource();
		if (level() < 3 || flow < 0.995f || !able() || s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || s.is(DamageTypeTags.IS_FALL)) return;
		if (!(s.getDirectEntity() instanceof LivingEntity) && !(s.getDirectEntity() instanceof Projectile)) return;
		event.setCanceled(true);
		flow = 0;
		tell(DODGE, player.getRandom().nextBoolean() ? 1 : -1);
		Vec3 c = player.getBoundingBox().getCenter();
		Aura.particles(player.serverLevel(), ParticleTypes.CLOUD, c.x, c.y, c.z, 10, 0.3, 0.4, 0.3, 0.05);
		sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 1.5f);
		sound(player, SoundEvents.BREEZE_JUMP, 0.4f, 1.6f);
	}

	@Override
	protected void fall(LivingFallEvent event) {
		if (now() <= softUntil) {
			event.setCanceled(true);
			return;
		}
		long ago = now() - rollAsked;
		if (event.getDistance() < 2.5f || ago > AuraConfig.RUNNER_ROLL_TICKS + 1 + Math.min(3, player.connection.latency() / 50) || !able()) return;
		rollAsked = -100;
		event.setDamageMultiplier(event.getDamageMultiplier() * Math.max(0, Math.min(1, AuraConfig.RUNNER_ROLL_KEEPS)));
		MovesApi.impl.showMove(player, Move.ROLL, null);
		sound(player, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.9f, 0.8f);
		sound(player, SoundEvents.WOOL_FALL, 1f, 0.8f);
		dust();
		did("roll");
	}

	// ---- feats

	/** Somebody a feat may count: a monster, whoever is after them, a player who hits back. Not a friend, a pet, a minion or a cow. */
	static boolean real(ServerPlayer p, LivingEntity e) {
		if (e == p || e instanceof ArmorStand || Aura.friendly(p, e) || !Aura.enemy(p, e)) return false;
		if (e instanceof ServerPlayer o) return o.getLastHurtMob() == p && o.tickCount - o.getLastHurtMobTimestamp() < 200;
		if (e instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return false;
		return e instanceof Enemy || e instanceof Mob m && m.getTarget() == p;
	}

	@Override
	protected void outgoing(LivingEntity target, LivingIncomingDamageEvent event) {
		if (event.isCanceled()) return;
		boolean out = doing != NONE || now() - Math.max(handy, restUntil - AuraConfig.RUNNER_SLIDE_REST) < 20;
		if (out && real(player, target) && counted.add(target.getId())) feat("wallhit", 1);
	}

	// ---- odds and ends

	private static void sound(LivingEntity at, SoundEvent s, float volume, float pitch) {
		if (at.level() instanceof ServerLevel l) l.playSound(null, at.getX(), at.getY(), at.getZ(), s, SoundSource.PLAYERS, volume, pitch * (0.96f + l.random.nextFloat() * 0.08f));
	}

	@Override
	protected String state() {
		return String.format(Locale.ROOT, "doing %d for %d, pose %s, pace %.2f, flow %.2f, last %s, chain %s, walls %d, fly %d, finish %d, y %.2f, at %.2f %.2f", doing, doing == NONE ? 0 : now() - since, player.getPose(), pace, flow, lastMove, chain, walls, flyAim, finishAt < 0 ? -1 : finishAim,
				player.getY(), player.getX(), player.getZ());
	}

	/** For the tests: 0 = nothing, 1 = slide, 2 = wall run. */
	int doing() {
		return doing;
	}

	/** For the test command: as after a run-up. */
	@Override
	protected void perform(String action) {
		if (action.startsWith("flow")) {
			flow = 1;
			return;
		}
		if (action.equals("run")) {
			sprinted = grounded = now();
			restUntil = 0;
			return;
		}
		if (action.startsWith("show ")) {
			// only the picture
			Move m = Move.valueOf(action.substring(5).toUpperCase(Locale.ROOT));
			if (m == Move.STEP_DASH) tell(STEP, 1);
			else tell(m == Move.WALL_RUN ? WALL : m == Move.SLIDE ? SLIDE : m == Move.NONE ? DODGE : NONE, 1);
			if (m != Move.NONE) MovesApi.impl.showMove(player, m, null);
			return;
		}
		super.perform(action);
	}
}
