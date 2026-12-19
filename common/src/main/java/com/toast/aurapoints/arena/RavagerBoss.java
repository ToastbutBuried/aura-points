package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Ravager Champion (waves 5, 15): marks a lane and charges down it. The wall (or a pillar) stuns it, that is the
 * moment to hit it; below half health it charges twice in a row and only the last one ends in the wall. Up close it
 * gores and stomps. From the second round of bosses on rocks come down where it crashes.
 */
public final class RavagerBoss extends WaveBoss {

	enum Mode {ENTER, IDLE, PAW, CHARGE, BRAKE, CRASH, STUNNED, RECOVER, GORE, STOMP, ROAR, RAGE, KNEEL}

	Mode mode = Mode.ENTER;
	/** Where it charges, from where, how far. */
	Vec3 dir = new Vec3(0, 0, 1), from = Vec3.ZERO;
	double length;
	/** Charges still to come after this one; charges and crashes so far (dev test). */
	int more, charges, crashes;
	/** Ticks of this mode (a loop's own t starts over with every clip). */
	private int m;
	private ServerPlayer prey;
	private boolean locked, raged, quick;
	boolean angry, alone;
	/** Fang Lane: the wind-up is this long. 0 = the clip's own. */
	int windup;
	private final Set<UUID> struck = new HashSet<>();

	private record Rock(Vec3 at, int[] t) {
	}

	private final List<Rock> rocks = new ArrayList<>();

	public RavagerBoss(EntityType<? extends RavagerBoss> type, Level level) {
		super(type, level, "wave_ravager");
	}

	void go(Mode to, String clip) {
		mode = to;
		m = 0;
		play(clip);
	}

	@Override
	boolean busy() {
		return mode != Mode.IDLE && mode != Mode.STUNNED && mode != Mode.RECOVER && (mode != Mode.BRAKE || more > 0 || isVehicle());
	}

	@Override
	boolean open() {
		return mode == Mode.CRASH || mode == Mode.STUNNED;
	}

	@Override
	boolean untouchable() {
		return mode == Mode.ENTER;
	}

	@Override
	void alone() {
		alone = true;
		wait = 0;
	}

	double half() {
		return 0.62 * getBbWidth();
	}

	@Override
	void think() {
		m++;
		rocks();
		switch (mode) {
			case ENTER -> {
				if (m == 1) play("entrance");
				stay();
				ServerPlayer p = nearest();
				if (p != null && t > 20) face(p.position(), 6);
				for (int i = 0; i < 3; i++) if (strike(i)) step(45);
				if (strike(3)) roar(false);
				if (done()) idle(25);
			}
			case IDLE -> idling();
			case PAW -> paw();
			case CHARGE -> charge();
			case BRAKE -> {
				setDeltaMovement(dir.scale(Math.max(0, 0.55 * (1 - m / 9.0))));
				if (m < 10 && m % 2 == 0) dust(position(), 0.8, 12);
				if (m == 1) sound(AuraSounds.GRINDSTONE_USE.value(), 1.2f, 0.5f);
				if (!done()) return;
				if (more > 0 && (!isVehicle() || m >= 40) && (fight == null || fight.rested())) aim(anyone(), more - 1, true); // its rider's fangs get their own 1.5 s
				else if (more <= 0) idle(30);
			}
			case CRASH -> {
				stay();
				if (done()) go(Mode.STUNNED, "stunned");
			}
			case STUNNED -> {
				stay();
				stars();
				if (m >= Math.max(1, AuraConfig.WAVES_RAVAGER_STUN_TICKS)) go(Mode.RECOVER, "recover");
			}
			case RECOVER -> {
				stay();
				if (done()) idle(25);
			}
			case GORE -> {
				stay();
				ServerPlayer p = nearest();
				if (p != null && t < 8) face(p.position(), 9);
				Vec3 c = position().add(ahead().scale(1.5));
				if (t < 12 && t % 2 == 0) fan(getBbWidth() * 0.5 + 2.6, t / 12.0);
				if (strike(0)) {
					smite(position(), getBbWidth() * 0.5 + 2.6, 0.2, AuraConfig.WAVES_RAVAGER_GORE_DAMAGE, 1.0, 0.45);
					sound(AuraSounds.RAVAGER_ATTACK.value(), 1.6f, 0.8f);
					sound(AuraSounds.PLAYER_ATTACK_SWEEP.value(), 1.3f, 0.5f);
					AuraFx.particles(arena(), ParticleTypes.SWEEP_ATTACK, c.x, c.y + 1.2, c.z, 4, 0.9, 0.2, 0.9, 0);
				}
				if (done()) idle(22);
			}
			case STOMP -> {
				stay();
				double r = AuraConfig.WAVES_RAVAGER_STOMP_RADIUS;
				if (t >= 0 && t < 20 && t % 2 == 0) mark(position(), r, t / 20.0);
				if (strike(0)) {
					smite(position(), r, -1, AuraConfig.WAVES_RAVAGER_STOMP_DAMAGE, 0.7, 0.6);
					for (double q = 1; q <= r; q += 1.1) AuraFx.ring(arena(), getX(), getY() + 0.15, getZ(), q, ParticleTypes.CLOUD, (int) (q * 7));
					dust(position(), r * 0.5, 60);
					shake(position(), 90);
					sound(AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), 1.7f, 0.6f);
					sound(AuraSounds.ANVIL_LAND.value(), 0.5f, 0.5f);
				}
				if (done()) idle(26);
			}
			case ROAR -> {
				stay();
				if (strike(0)) {
					roar(false);
					if (fight != null) fight.snarePush(this);
				}
				if (done()) idle(30);
			}
			case RAGE -> {
				stay();
				if (strike(0) || strike(1)) step(55);
				if (strike(2)) {
					roar(true);
					var speed = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
					if (speed != null && !angry) speed.setBaseValue(speed.getBaseValue() * 1.2);
					angry = true;
				}
				if (done()) idle(12);
			}
			case KNEEL -> {
				stay();
				if (done() && m > 60) idle(10); // nobody got on
			}
		}
	}

	void idle(int rest) {
		go(Mode.IDLE, "idle");
		wait = rest;
		prey = null;
		windup = 0;
	}

	private void idling() {
		if (!raged && (alone || getHealth() <= getMaxHealth() * 0.5f)) {
			raged = true;
			go(Mode.RAGE, "rage");
			return;
		}
		ServerPlayer p = nearest();
		if (p == null) {
			stay();
			loop("idle");
			return;
		}
		double d = Math.sqrt(distanceToSqr(p)), reach = getBbWidth() * 0.5 + 2.2;
		if (d > reach) walk(p.position(), 1.0);
		else {
			getNavigation().stop();
			loop("idle");
			face(p.position(), 8);
		}
		if (--wait > 0 || fight == null || !fight.may(this)) return;
		int r = fight.ward ? 9 : random.nextInt(10); // shielded it only charges: that is how the shield breaks
		if (d < reach + 0.6 && r < 5) {
			go(Mode.GORE, "gore");
			return;
		}
		if (d < AuraConfig.WAVES_RAVAGER_STOMP_RADIUS && r < 8) {
			go(Mode.STOMP, "stomp");
			sound(AuraSounds.RAVAGER_ROAR.value(), 0.9f, 1.3f);
			return;
		}
		aim(anyone(), alone ? 2 : angry ? 1 : 0, false);
	}

	/** Paws the floor and marks the lane to {@code at}. */
	void aim(ServerPlayer at, int more, boolean quick) {
		if (at == null) {
			idle(20);
			return;
		}
		prey = at;
		this.more = more;
		this.quick = quick;
		locked = false;
		if (fight != null) fight.marked();
		go(Mode.PAW, quick ? "paw_quick" : "paw");
		sound(AuraSounds.RAVAGER_ROAR.value(), 0.8f, 1.5f);
	}

	/** It has made up its mind which way to run. */
	boolean settled() {
		return locked;
	}

	void roarNow() {
		go(Mode.ROAR, "roar");
	}

	private void paw() {
		stay();
		int total = windup > 0 ? windup : clip().ticks();
		if (windup > 0 && done() && total - m > 12) play(total - m > 24 ? "paw" : "paw_quick");
		// the last third it stands by its choice: that is the time to step aside
		if (m < total * 0.62 && prey != null && fighters.contains(prey)) {
			Vec3 to = prey.position().subtract(position()).multiply(1, 0, 1);
			if (to.lengthSqr() > 0.5) {
				dir = to.normalize();
				face(prey.position(), 14);
			}
		} else if (!locked) {
			locked = true;
			sound(AuraSounds.NOTE_BLOCK_BASS.value(), 1.5f, 0.6f);
			turn(yawTo(Vec3.ZERO, dir), 180);
		}
		from = position();
		length = room(from, dir);
		if (m % 2 == 0) lane(from, dir, length, half(), locked ? 1 : m / (double) total * 0.7);
		if (m % 6 == 1) {
			dust(position().add(ahead().scale(getBbWidth() * 0.5)), 0.4, 10);
			sound(AuraSounds.STONE_HIT.value(), 1.2f, 0.6f);
		}
		if (m < total) return;
		struck.clear();
		charges++;
		go(Mode.CHARGE, "charge");
		sound(AuraSounds.RAVAGER_ROAR.value(), 1.5f, 0.9f);
	}

	private void charge() {
		double v = Math.max(0.2, AuraConfig.WAVES_RAVAGER_CHARGE_SPEED);
		getNavigation().stop();
		turn(yawTo(Vec3.ZERO, dir), 180);
		double gone = position().subtract(from).horizontalDistance(), ahead = room(position(), dir);
		setDeltaMovement(dir.x * v, Math.min(0, getDeltaMovement().y), dir.z * v);
		if (m % 2 == 0) dust(position().subtract(dir), 0.5, 10);
		if (m % 3 == 0) {
			sound(AuraSounds.MACE_SMASH_GROUND.value(), 0.8f, 0.6f);
			shake(position(), 22);
		}
		for (ServerPlayer p : List.copyOf(fighters)) {
			Vec3 d = p.position().subtract(position());
			if (struck.contains(p.getUUID()) || d.horizontalDistance() > half() + 0.5 || Math.abs(d.y) > getBbHeight()) continue;
			struck.add(p.getUUID());
			p.hurt(damageSources().mobAttack(this), dealt(AuraConfig.WAVES_RAVAGER_CHARGE_DAMAGE));
			// out of the lane, to the side they are on
			Vec3 s = side(dir);
			push(p, s.scale(d.dot(s) >= 0 ? 1 : -1).add(dir.scale(0.6)), 1.3, 0.5);
			sound(AuraSounds.RAVAGER_ATTACK.value(), 1.6f, 0.7f);
			shake(position(), 60);
		}
		if (fight != null && fight.ranIntoEvoker(this)) {
			crash();
			return;
		}
		boolean rock = ahead <= getBbWidth() * 0.5 + v && pillar(position().add(dir.scale(ahead + 1.4)));
		if (more > 0 || isVehicle()) {
			if (rock) {
				crash();
				return;
			}
			if (ahead < 5.5) {
				if (struck.isEmpty()) misses++;
				else hits++;
				go(Mode.BRAKE, "brake");
				if (fight != null) fight.braked(this);
				return;
			}
		} else if (ahead <= getBbWidth() * 0.5 + v || rock) {
			crash();
			return;
		}
		if (m > 90 || gone > 60 || m > 12 && horizontalCollision && getDeltaMovement().horizontalDistanceSqr() < 0.01) crash();
	}

	/** Headlong into the wall. */
	void crash() {
		if (struck.isEmpty()) misses++;
		else hits++;
		crashes++;
		more = 0;
		Vec3 nose = position().add(dir.scale(getBbWidth() * 0.6));
		go(Mode.CRASH, "crash");
		stay();
		shake(position(), 100);
		dust(nose, 0.9, 70);
		AuraFx.particles(arena(), ParticleTypes.CRIT, nose.x, nose.y + 1.6, nose.z, 30, 0.6, 0.6, 0.6, 0.4);
		sound(AuraSounds.ANVIL_LAND.value(), 1.0f, 0.5f);
		sound(AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), 1.8f, 0.5f);
		if (fight == null) return;
		fight.crashed(this);
		if (fight.round < 1) return;
		for (ServerPlayer p : fighters) rocks.add(new Rock(ground(p.position()), new int[]{-random.nextInt(8)}));
		for (int i = 0; i < 3; i++) {
			double a = random.nextDouble() * Math.PI * 2, r = 3 + random.nextDouble() * 6;
			rocks.add(new Rock(ground(nose.add(Math.cos(a) * r, 0, Math.sin(a) * r)), new int[]{-random.nextInt(16)}));
		}
	}

	private static final int ROCK_FALL = 36;
	private static final double ROCK_R = 2.0;

	/** Shaken loose by the crash (second round of bosses on). */
	private void rocks() {
		if (rocks.isEmpty()) return;
		for (Rock r : List.copyOf(rocks)) {
			int k = ++r.t[0];
			if (k > 0 && k < ROCK_FALL && k % 2 == 0) {
				mark(r.at, ROCK_R, k / (double) ROCK_FALL);
				double y = r.at.y + 14 * (1 - k / (double) ROCK_FALL);
				AuraFx.particles(arena(), new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()), r.at.x, y, r.at.z, 12, 0.35, 0.35, 0.35, 0);
			}
			if (k < ROCK_FALL) continue;
			rocks.remove(r);
			smite(r.at, ROCK_R, -1, AuraConfig.WAVES_RAVAGER_ROCK_DAMAGE, 0.4, 0.3);
			dust(r.at, 0.9, 40);
			ArenaFx.sound(arena(), r.at, AuraSounds.MACE_SMASH_GROUND.value(), 1.4f, 0.6f);
		}
	}

	private void fan(double r, double f) {
		float yaw = getYRot();
		for (int k = -6; k <= 6; k++) {
			double a = Math.toRadians(yaw + k * 12.5);
			AuraFx.particles(arena(), AuraFx.dust(heat(f), 1.4f), getX() - Math.sin(a) * r, getY() + 0.12, getZ() + Math.cos(a) * r, 1, 0, 0, 0, 0);
		}
	}

	private void step(int strength) {
		shake(position(), strength);
		dust(position().add(ahead()), 0.6, 18);
		sound(AuraSounds.MACE_SMASH_GROUND.value(), 1.3f, 0.5f);
	}

	private void roar(boolean big) {
		sound(AuraSounds.RAVAGER_ROAR.value(), big ? 2.4f : 1.8f, big ? 0.6f : 0.75f);
		sound(AuraSounds.ENDER_DRAGON_GROWL.value(), big ? 0.9f : 0.6f, 0.8f);
		shake(position(), big ? 110 : 80);
		Vec3 mouth = position().add(ahead().scale(getBbWidth() * 0.8)).add(0, getBbHeight() * 0.6, 0);
		AuraFx.particles(arena(), AuraFx.dust(tint(), 2.2f), mouth.x, mouth.y, mouth.z, 24, 0.5, 0.4, 0.5, 0);
		for (double q = 2; q <= 7; q += 1.6) AuraFx.ring(arena(), getX(), getY() + 0.2, getZ(), q, ParticleTypes.CLOUD, (int) (q * 5));
	}

	@Override
	void deathCry() {
		rocks.clear();
		sound(AuraSounds.RAVAGER_ROAR.value(), 2.2f, 0.5f);
		sound(AuraSounds.WARDEN_DEATH.value(), 1.2f, 0.8f);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}
}
