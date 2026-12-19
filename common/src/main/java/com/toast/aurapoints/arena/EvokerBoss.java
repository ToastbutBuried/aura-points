package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Evoker Champion (waves 10, 15): keeps its distance, sends rows and rings of fangs along marks on the floor and
 * calls vexes. At 70% and 35% it tears itself into four: the real one casts first, with its right hand, and its fangs
 * bite; a copy casts late, with its left, and all it can do is turn into a vex when you hit it.
 */
public final class EvokerBoss extends WaveBoss {

	enum Mode {ENTER, IDLE, CAST, SUMMON, SPLIT, STUNNED, RECOVER, MOUNT, RIDE, RIDE_CAST, THROWN, WARD, SNARE, RAGE, DISSOLVE}

	enum Shape {ROW, RING, CROSS, LANE, SNARE}

	/** Where a fang comes up and how many ticks after the first. */
	record Bite(Vec3 at, int delay) {
	}

	Mode mode = Mode.ENTER;
	private int m;
	private Shape shape = Shape.ROW;
	private ServerPlayer prey;
	private final List<Bite> bites = new ArrayList<>();
	/** Splits done; what is left of its copies; ticks they have been out; its health when they came. */
	int splits;
	final List<EvokerBoss> copies = new ArrayList<>();
	private int copyTicks;
	private float copyHealth;
	private int casts, strafe = 1;
	boolean raged, alone;
	/** A copy: can't do anything but look the part. */
	boolean fake;
	EvokerBoss real;

	public EvokerBoss(EntityType<? extends EvokerBoss> type, Level level) {
		super(type, level, "wave_evoker");
	}

	void go(Mode to, String clip) {
		mode = to;
		m = 0;
		play(clip);
	}

	void idle(int rest) {
		go(Mode.IDLE, "idle");
		wait = rest;
		bites.clear();
	}

	@Override
	boolean busy() {
		return mode != Mode.IDLE && mode != Mode.STUNNED && mode != Mode.RECOVER && mode != Mode.RIDE;
	}

	@Override
	boolean open() {
		return mode == Mode.STUNNED || mode == Mode.THROWN;
	}

	@Override
	boolean untouchable() {
		return mode == Mode.ENTER || mode == Mode.SPLIT || mode == Mode.DISSOLVE;
	}

	@Override
	void alone() {
		alone = true;
		wait = 0;
	}

	@Override
	void think() {
		m++;
		if (fake) {
			copy();
			return;
		}
		copies.removeIf(c -> c.isRemoved() || !c.isAlive() || c.mode == Mode.DISSOLVE);
		if (!copies.isEmpty()) {
			boolean hurt = getHealth() < copyHealth - getMaxHealth() * AuraConfig.WAVES_EVOKER_MERGE_DAMAGE;
			if (hurt || ++copyTicks > Math.max(2, AuraConfig.WAVES_EVOKER_COPY_SECONDS) * 20) merge();
		}
		switch (mode) {
			case ENTER -> {
				if (m == 1) play("entrance");
				stay();
				ServerPlayer p = nearest();
				if (p != null) face(p.position(), 8);
				if (strike(0)) {
					sound(AuraSounds.EVOKER_PREPARE_SUMMON.value(), 1.8f, 0.7f);
					sound(AuraSounds.BELL_RESONATE.value(), 1.4f, 0.6f);
					flare(1.6);
					shake(position(), 45);
				}
				if (done()) idle(25);
			}
			case IDLE -> idling();
			case CAST, RIDE_CAST, SNARE -> casting();
			case SUMMON -> {
				stay();
				if (t > 0 && t < 24 && t % 3 == 0) AuraFx.ring(arena(), getX(), getY() + 0.2, getZ(), 0.6 + t * 0.07, ParticleTypes.SOUL_FIRE_FLAME, 10);
				if (strike(0)) {
					int n = Math.max(1, AuraConfig.WAVES_EVOKER_VEXES) + (fighters.size() - 1) / 2;
					for (int i = 0; i < n; i++) vex(position().add(Math.cos(i * 2.4) * 1.6, 1.4, Math.sin(i * 2.4) * 1.6));
					flare(1);
				}
				if (done()) idle(30);
			}
			case SPLIT -> splitting();
			case STUNNED -> {
				stay();
				stars();
				if (m >= 60) go(Mode.RECOVER, "recover");
			}
			case RECOVER -> {
				stay();
				if (done()) idle(20);
			}
			case MOUNT -> {
				setDeltaMovement(Vec3.ZERO);
				if (fight == null || fight.rav == null || !fight.rav.isAlive()) {
					idle(20);
					return;
				}
				turn(fight.rav.getYRot(), 20);
				if (strike(0)) {
					startRiding(fight.rav, true);
					sound(AuraSounds.PLAYER_ATTACK_SWEEP.value(), 1.0f, 0.7f);
				}
				if (done()) go(Mode.RIDE, "ride");
			}
			case RIDE -> {
				if (!isPassenger()) {
					idle(20);
					return;
				}
				turn(((Entity) getVehicle()).getYRot(), 40);
			}
			case THROWN -> {
				setDeltaMovement(getDeltaMovement().x * 0.8, getDeltaMovement().y, getDeltaMovement().z * 0.8);
				if (strike(0)) {
					dust(position(), 0.6, 30);
					shake(position(), 40);
					sound(AuraSounds.MACE_SMASH_GROUND.value(), 1.2f, 0.9f);
				}
				if (done()) go(Mode.STUNNED, "stunned");
			}
			case WARD -> {
				stay();
				if (fight != null && fight.rav != null) face(fight.rav.position(), 10);
				if (plays("ward") && strike(0)) {
					sound(AuraSounds.BEACON_ACTIVATE.value(), 1.6f, 0.8f);
					if (fight != null) fight.wardUp();
				}
				if (plays("ward") && done()) play("ward_hold");
			}
			case RAGE -> {
				stay();
				if (strike(0)) {
					raged = true;
					sound(AuraSounds.ENDERMAN_SCREAM.value(), 1.4f, 0.5f);
					sound(AuraSounds.EVOKER_PREPARE_ATTACK.value(), 1.8f, 0.6f);
					flare(2);
					shake(position(), 60);
				}
				if (done()) idle(10);
			}
			case DISSOLVE -> stay();
		}
	}

	private void idling() {
		if (fight == null) return;
		if (alone && !raged) {
			go(Mode.RAGE, "rage");
			return;
		}
		// in pairs it only splits once it is alone
		boolean may = fight.rav == null || alone;
		float f = getHealth() / getMaxHealth();
		if (may && copies.isEmpty() && (fight.rav == null ? splits == 0 && f <= 0.7f || splits == 1 && f <= 0.35f : splits == 0)) {
			splits++;
			go(Mode.SPLIT, "split");
			sound(AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.6f, 0.6f);
			return;
		}
		ServerPlayer p = nearest();
		if (p == null) {
			stay();
			loop("idle");
			return;
		}
		wander(p);
		if (--wait > 0 || !fight.may(this)) return;
		double d = distanceTo(p);
		if (d > 16 && wait > -80) return; // the fangs would end before you: it walks closer first
		casts++;
		int vexes = 0;
		for (var e : fight.run.extras) if (e instanceof Vex && e.isAlive()) vexes++;
		if (casts % 4 == 0 && copies.isEmpty() && vexes < 2 + fighters.size()) {
			go(Mode.SUMMON, "summon");
			sound(AuraSounds.EVOKER_PREPARE_SUMMON.value(), 1.4f, 0.9f);
			return;
		}
		cast(d < 5 ? Shape.RING : fight.round > 0 && casts % 3 == 0 ? Shape.CROSS : Shape.ROW, anyone());
	}

	/** Keeps 7 to 13 blocks away, never standing still for long. */
	private void wander(ServerPlayer p) {
		double d = distanceTo(p);
		if (tickCount % 70 == 0) strafe = -strafe;
		Vec3 away = position().subtract(p.position()).multiply(1, 0, 1).normalize();
		Vec3 to = d < 7 ? WaveMobs.awayFrom(position(), p.position(), 6) : d > 13 ? p.position().add(away.scale(9)) : position().add(side(away).scale(4 * strafe)).add(away);
		walk(ground(to), d < 7 ? 1.15 : 0.8);
		face(p.position(), 10);
	}

	// ---------------------------------------------------------------
	// Fangs
	// ---------------------------------------------------------------

	/** The ticks of a cast in which its marks still follow the target. */
	private static final int AIM = 7;

	void cast(Shape s, ServerPlayer at) {
		shape = s;
		prey = at;
		bites.clear();
		go(Mode.CAST, fake ? "cast_fake" : "cast");
		sound(AuraSounds.EVOKER_PREPARE_ATTACK.value(), 1.5f, fake ? 1.15f : 0.95f);
	}

	/** Fangs at these spots, whatever it is doing (Fang Lane, Roar and Snare, from the saddle). */
	void castAt(Mode as, String clip, Shape s, List<Bite> where) {
		shape = s;
		prey = null;
		go(as, clip);
		bites.clear();
		bites.addAll(where);
		sound(AuraSounds.EVOKER_PREPARE_ATTACK.value(), 1.5f, 0.85f);
	}

	private void casting() {
		if (mode != Mode.RIDE_CAST) stay();
		else if (isPassenger()) turn(getVehicle().getYRot(), 40);
		if (prey != null) {
			face(prey.position(), 14);
			if (t <= AIM || bites.isEmpty()) plan();
		}
		int strike = clip().strikes()[0];
		if (t < strike) {
			if (t >= 0 && t % 2 == 0) for (Bite b : bites) spot(b, (t + 2) / (double) strike);
			if (t % 4 == 0) {
				Vec3 h = position().add(0, getBbHeight() * 1.05, 0);
				AuraFx.particles(arena(), AuraFx.dust(tint(), 1.4f), h.x, h.y, h.z, 4, 0.35, 0.25, 0.35, 0);
			}
		}
		// a fang snaps 8 ticks after it was placed: so the first ones close on the strike
		if (t == strike - 8) for (Bite b : bites) {
			if (fake) continue;
			arena().addFreshEntity(new EvokerFangs(arena(), b.at.x, b.at.y, b.at.z, (float) Math.toRadians(getYRot()), b.delay, this));
		}
		if (t == strike) {
			sound(AuraSounds.EVOKER_CAST_SPELL.value(), 1.4f, fake ? 1.2f : 0.9f);
			shake(position(), fake ? 0 : 25);
			if (fake) for (Bite b : bites) AuraFx.particles(arena(), ParticleTypes.POOF, b.at.x, b.at.y + 0.1, b.at.z, 2, 0.1, 0.05, 0.1, 0.01);
		}
		if (!done()) return;
		if (mode == Mode.RIDE_CAST && isPassenger()) go(Mode.RIDE, "ride");
		else idle(alone ? 14 : copies.isEmpty() ? 34 : 22);
	}

	/** For the dev test: spots of the cast it is in. */
	int planned() {
		return bites.size();
	}

	private void spot(Bite b, double f) {
		dot(AuraFx.dust(heat(f), 1.5f), b.at.x, b.at.z, 0.12);
	}

	private void plan() {
		bites.clear();
		Vec3 to = prey.position().subtract(position()).multiply(1, 0, 1);
		Vec3 d = to.lengthSqr() < 0.01 ? ahead() : to.normalize();
		switch (shape) {
			case RING -> {
				ring(1.9, 8, 0);
				ring(3.3, 14, 3);
			}
			case CROSS -> {
				Vec3 c = prey.position();
				for (int k = 0; k < 4; k++) {
					double a = Math.atan2(d.z, d.x) + Math.PI / 4 + k * Math.PI / 2;
					for (int i = 0; i < 7; i++) add(c.add(Math.cos(a) * (0.4 + i * 1.15), 0, Math.sin(a) * (0.4 + i * 1.15)), i);
				}
			}
			default -> {
				row(position().add(d.scale(1.4)), d, 15, 1.15, 1);
				if (alone || fight != null && fight.round > 0) for (int i = -1; i <= 1; i += 2) row(position().add(d.scale(1.4)), d.yRot(i * 0.42f), 13, 1.15, 1);
			}
		}
	}

	private void ring(double r, int n, int delay) {
		for (int i = 0; i < n; i++) add(position().add(Math.cos(i * 2 * Math.PI / n) * r, 0, Math.sin(i * 2 * Math.PI / n) * r), delay);
	}

	private void row(Vec3 from, Vec3 d, int n, double step, int each) {
		for (int i = 0; i < n; i++) add(from.add(d.scale(i * step)), i * each);
	}

	private void add(Vec3 at, int delay) {
		bite(this, bites, at, delay);
	}

	/** Only where there is floor to come out of. */
	static void bite(WaveBoss b, List<Bite> into, Vec3 at, int delay) {
		if (fromMiddle(at) > Arena.RING_R - 1.2 || b.pillar(at)) return;
		into.add(new Bite(new Vec3(at.x, b.top(at.x, at.z), at.z), delay));
	}

	// ---------------------------------------------------------------
	// Splitting
	// ---------------------------------------------------------------

	private void splitting() {
		stay();
		if (t > 8 && t < 26 && t % 2 == 0) AuraFx.burst(arena(), getX(), getY() + getBbHeight() * 0.5, getZ(), AuraFx.dust(tint(), 1.4f), 6, 0.5, 0);
		if (strike(0)) {
			flare(2);
			shake(position(), 70);
			sound(AuraSounds.GLASS_BREAK.value(), 1.4f, 0.6f);
			sound(AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.8f, 0.8f);
			// four places round the ring, who stands where is drawn
			int n = Math.max(0, AuraConfig.WAVES_EVOKER_COPIES);
			List<Vec3> spots = new ArrayList<>();
			double a0 = random.nextDouble() * Math.PI * 2;
			for (int i = 0; i <= n; i++) {
				double a = a0 + i * 2 * Math.PI / (n + 1);
				Vec3 at = new Vec3(0.5 + Math.cos(a) * 17, 0, Arena.RING_Z + 0.5 + Math.sin(a) * 17);
				for (int k = 0; k < 8 && pillar(at); k++) at = new Vec3(0.5 + Math.cos(a) * (16 - k), 0, Arena.RING_Z + 0.5 + Math.sin(a) * (16 - k));
				spots.add(ground(at));
			}
			Collections.shuffle(spots, new java.util.Random(random.nextLong()));
			for (int i = 1; i <= n && fight != null; i++) {
				EvokerBoss c = fight.copyOf(this, spots.get(i));
				if (c != null) copies.add(c);
			}
			poof();
			blink(spots.get(0));
			poof();
			copyTicks = 0;
			copyHealth = getHealth();
		}
		if (done()) {
			idle(6);
			for (EvokerBoss c : copies) c.idle(0); // theirs comes 14 ticks behind its first one (copy())
		}
	}

	/** The copies go; what is left of them is smoke. */
	void merge() {
		for (EvokerBoss c : List.copyOf(copies)) c.dissolve(false);
		copies.clear();
	}

	/** A copy: follows what the real one does, late and with the other hand. */
	private void copy() {
		if (mode == Mode.DISSOLVE) {
			stay();
			if (done()) discard();
			return;
		}
		if (real == null || !real.isAlive() || real.isRemoved() || real.mode == Mode.STUNNED) {
			dissolve(false);
			return;
		}
		if (mode == Mode.CAST) {
			casting();
			return;
		}
		if (mode != Mode.IDLE) {
			stay();
			if (done()) idle(0);
			return;
		}
		ServerPlayer p = nearest();
		if (p == null) return;
		wander(p);
		if (real.mode == Mode.CAST && real.t == 14) cast(Shape.ROW, p);
	}

	void dissolve(boolean vex) {
		if (!fake || mode == Mode.DISSOLVE || isRemoved()) return;
		go(Mode.DISSOLVE, "dissolve");
		poof();
		sound(AuraSounds.SOUL_ESCAPE.value(), 1.4f, 0.8f);
		if (vex) {
			sound(AuraSounds.VEX_CHARGE.value(), 1.4f, 0.9f);
			vex(position().add(0, 1.2, 0));
			if (fight != null) fight.copiesPopped++;
		}
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!fake || level().isClientSide) return super.hurt(source, amount);
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			discard();
			return true;
		}
		// fire, storms and other mobs don't give it away
		if (amount <= 0 || isNoAi() || !(source.getEntity() instanceof ServerPlayer)) return false;
		dissolve(true);
		return true;
	}

	private void vex(Vec3 at) {
		Vex v = EntityType.VEX.create(arena());
		if (v == null) return;
		v.moveTo(at.x, at.y, at.z, getYRot(), 0);
		v.finalizeSpawn(arena(), arena().getCurrentDifficultyAt(blockPosition()), MobSpawnType.MOB_SUMMONED, null);
		v.setOwner(real != null ? real : this);
		v.setLimitedLife(20 * 25);
		arena().addFreshEntity(v); // Waves.onJoin makes it one of the wave's extras
		AuraFx.burst(arena(), at.x, at.y, at.z, ParticleTypes.POOF, 10, 0.2, 0.03);
	}

	// ---------------------------------------------------------------

	void stun() {
		stopRiding();
		merge();
		bites.clear();
		go(Mode.STUNNED, "stunned");
	}

	/** Off the Ravager's back, over its tail. */
	void thrown(Vec3 dir) {
		stopRiding();
		bites.clear();
		go(Mode.THROWN, "thrown");
		blink(ground(position().subtract(dir.scale(3))));
		setDeltaMovement(dir.x * -0.3, 0.3, dir.z * -0.3);
		sound(SoundEvents.EVOKER_HURT, 1.6f, 0.8f);
	}

	void dismount() {
		if (!isPassenger()) return;
		Vec3 s = side(((WaveBoss) getVehicle()).ahead());
		stopRiding();
		blink(ground(position().add(s.scale(2.6))));
		poof();
		idle(40);
	}

	void poof() {
		AuraFx.burst(arena(), getX(), getY() + 1, getZ(), ParticleTypes.POOF, 24, 0.4, 0.04);
		AuraFx.burst(arena(), getX(), getY() + 1, getZ(), AuraFx.dust(tint(), 1.6f), 16, 0.5, 0);
	}

	private void flare(double k) {
		for (int i = 1; i <= 3; i++) AuraFx.ring(arena(), getX(), getY() + 0.3 + i * 0.5, getZ(), k * (0.6 + i * 0.4), AuraFx.dust(tint(), 1.8f), 18);
		AuraFx.burst(arena(), getX(), getY() + 1.4, getZ(), ParticleTypes.ENCHANT, 40, 0.8, 0.6);
	}

	@Override
	void deathCry() {
		merge();
		sound(AuraSounds.WARDEN_DEATH.value(), 1.0f, 1.5f);
		sound(AuraSounds.BELL_RESONATE.value(), 1.2f, 0.5f);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.EVOKER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.EVOKER_DEATH;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.EVOKER_AMBIENT;
	}

	@Override
	public float getVoicePitch() {
		return 0.8f;
	}

	/** Sits in the saddle, not on the hitbox. */
	@Override
	public void rideTick() {
		super.rideTick();
		if (getVehicle() instanceof WaveBoss b) {
			setYRot(Mth.rotLerp(0.5f, getYRot(), b.getYRot()));
			fallDistance = 0;
		}
	}
}
