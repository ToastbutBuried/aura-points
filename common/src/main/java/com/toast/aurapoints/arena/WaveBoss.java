package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.TimeScale;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/**
 * A Wave Survival boss (5.88.0, arena/WaveBosses): what Ravager, Evoker and Reaper share. Each one is a list of modes
 * run by {@link #think()}, once per tick its AI may run, with {@link #t} ticks into the clip that plays. Clips and their
 * strike ticks come from {@link BossClips}.
 * <p>
 * Time: the server tells the clients how fast it runs ({@link #RATE}: paused 0, in a Tempo Field its share), and the
 * animation clock of the client runs at just that pace, so the picture and the blow stay together in slow motion and a
 * pause freezes both.
 */
public abstract class WaveBoss extends PathfinderMob implements GeoEntity {

	/** serial * 64 + clip: the serial changes with every start, so the same clip twice in a row restarts. */
	private static final EntityDataAccessor<Integer> PLAY = SynchedEntityData.defineId(WaveBoss.class, EntityDataSerializers.INT);
	/** Percent of normal speed. */
	private static final EntityDataAccessor<Integer> RATE = SynchedEntityData.defineId(WaveBoss.class, EntityDataSerializers.INT);
	/** The colour of the runes: its aura's. */
	private static final EntityDataAccessor<Integer> TINT = SynchedEntityData.defineId(WaveBoss.class, EntityDataSerializers.INT);
	/** The client blends this many ticks into every clip; the server waits for it. */
	static final int BLEND = 2;

	final String model;
	private final List<BossClips.Clip> clips;
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	/** Ticks into the clip (starts at -BLEND). */
	int t = -BLEND;
	/** Ticks until it may attack again. */
	int wait = 20;
	/** The run's standing players, from WaveBosses every tick. */
	List<ServerPlayer> fighters = List.of();
	/** The fight it belongs to; null = not in a run (summoned by a command): it just stands there. */
	WaveBosses.Fight fight;
	/** Attacks landed and attacks that hit nobody, for the dev test. */
	int hits, misses;

	/** CLIENT: the animation clock, and the PLAY value the controller last started. */
	private double clock;
	private int lastPlay = -1;

	protected WaveBoss(EntityType<? extends WaveBoss> type, Level level, String model) {
		super(type, level);
		this.model = model;
		clips = BossClips.of(model);
		xpReward = 0;
		setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 100).add(Attributes.ATTACK_DAMAGE, 8).add(Attributes.MOVEMENT_SPEED, 0.28)
				.add(Attributes.FOLLOW_RANGE, 80).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ARMOR, 4).add(Attributes.STEP_HEIGHT, 2.05);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PLAY, 0);
		builder.define(RATE, 100);
		builder.define(TINT, 0xFFFFFF);
	}

	// ---------------------------------------------------------------
	// Clips
	// ---------------------------------------------------------------

	BossClips.Clip clip() {
		return clips.get(Math.min(entityData.get(PLAY) & 63, clips.size() - 1));
	}

	boolean plays(String name) {
		return clip().name().equals(name);
	}

	/** Starts this clip from the beginning. */
	void play(String name) {
		for (int i = 0; i < clips.size(); i++) {
			if (!clips.get(i).name().equals(name)) continue;
			entityData.set(PLAY, ((entityData.get(PLAY) >> 6) + 1 & 0xFFFF) << 6 | i);
			t = -BLEND;
			return;
		}
		throw new IllegalArgumentException(model + " has no clip " + name);
	}

	/** A loop that only starts when it isn't running already. */
	void loop(String name) {
		if (!plays(name)) play(name);
	}

	/** This tick is the clip's {@code n}-th strike. */
	boolean strike(int n) {
		int[] s = clip().strikes();
		return n < s.length && t == s[n];
	}

	boolean done() {
		return t >= clip().ticks();
	}

	int tint() {
		return entityData.get(TINT);
	}

	void tint(int rgb) {
		entityData.set(TINT, rgb);
	}

	// ---------------------------------------------------------------
	// Ticks
	// ---------------------------------------------------------------

	@Override
	public void tick() {
		if (!level().isClientSide) {
			int rate = isNoAi() ? 0 : (int) Math.round(100 * Mth.clamp(TimeScale.scale(this), 0, 1));
			if (entityData.get(RATE) != rate) entityData.set(RATE, rate);
		}
		super.tick();
		if (level().isClientSide) clock += entityData.get(RATE) / 100.0;
	}

	@Override
	protected void customServerAiStep() {
		super.customServerAiStep();
		if (fight == null || !isAlive()) return;
		// it can be shoved and lifted a little, never thrown out of its own move or over the wall
		Vec3 v = getDeltaMovement();
		double h = v.horizontalDistance(), max = 0.35;
		if (h > max || v.y > max) setDeltaMovement(h > max ? v.x * max / h : v.x, Math.min(v.y, max), h > max ? v.z * max / h : v.z);
		t++;
		think();
	}

	abstract void think();

	/** In the middle of something (its partner waits with its own). */
	abstract boolean busy();

	/** Takes half as much again right now (stunned, staggering). */
	boolean open() {
		return false;
	}

	/** Can't be hurt right now (entrance, splitting). */
	boolean untouchable() {
		return false;
	}

	/** The fight's other boss is dead. */
	void alone() {
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!level().isClientSide && untouchable() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		return super.hurt(source, amount);
	}

	// ---------------------------------------------------------------
	// Moving and looking
	// ---------------------------------------------------------------

	static float yawTo(Vec3 from, Vec3 to) {
		return (float) Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90f;
	}

	void turn(float yaw, float most) {
		float y = Mth.approachDegrees(getYRot(), yaw, most);
		setYRot(y);
		setYBodyRot(y);
		setYHeadRot(y);
	}

	void face(Vec3 at, float most) {
		if (at.distanceToSqr(position()) > 0.04) turn(yawTo(position(), at), most);
	}

	Vec3 ahead() {
		double a = Math.toRadians(getYRot());
		return new Vec3(-Math.sin(a), 0, Math.cos(a));
	}

	void stay() {
		getNavigation().stop();
		setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
	}

	/** Walks there and plays its walk; idles once it is there. */
	void walk(Vec3 to, double speed) {
		if (tickCount % 5 == 0 || getNavigation().isDone()) getNavigation().moveTo(to.x, to.y, to.z, speed);
		loop(getDeltaMovement().horizontalDistanceSqr() > 2.0e-4 || !getNavigation().isDone() ? "walk" : "idle");
		if (getDeltaMovement().horizontalDistanceSqr() > 2.0e-4) turn(yawTo(Vec3.ZERO, getDeltaMovement()), 12);
	}

	/** Gone here, there at once (it stays level). */
	void blink(Vec3 to) {
		to = ground(to);
		teleportTo(to.x, to.y, to.z);
		setDeltaMovement(Vec3.ZERO);
		getNavigation().stop();
		fallDistance = 0;
	}

	ServerPlayer nearest() {
		ServerPlayer best = null;
		double bd = Double.MAX_VALUE;
		for (ServerPlayer p : fighters) {
			double d = p.distanceToSqr(this);
			if (d < bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	/** One of them; the farther away, the likelier. */
	ServerPlayer anyone() {
		if (fighters.isEmpty()) return null;
		double sum = 0;
		for (ServerPlayer p : fighters) sum += 4 + p.distanceTo(this);
		double r = random.nextDouble() * sum;
		for (ServerPlayer p : fighters) if ((r -= 4 + p.distanceTo(this)) <= 0) return p;
		return fighters.get(fighters.size() - 1);
	}

	static double fromMiddle(Vec3 at) {
		return Math.hypot(at.x - 0.5, at.z - Arena.RING_Z - 0.5);
	}

	/** How far it is from {@code from} along {@code dir} (flat, length 1) to the ring's wall or a pillar. */
	double room(Vec3 from, Vec3 dir) {
		double max = Arena.RING_R - 2.2;
		for (double d = 0.5; d < 60; d += 0.5) {
			Vec3 at = from.add(dir.scale(d));
			if (fromMiddle(at) > max) return d;
			if (pillar(at)) return Math.max(0.5, d - 0.9);
		}
		return 60;
	}

	/** Something stands there that it can't step onto (the Terraces' dais and steps are floor, not walls). */
	boolean pillar(Vec3 at) {
		return solid(at.x, Arena.RING_FLOOR + 3, at.z) || solid(at.x, Arena.RING_FLOOR + 4, at.z);
	}

	private boolean solid(double x, int y, double z) {
		BlockPos p = BlockPos.containing(x, y + 0.5, z);
		return !level().getBlockState(p).getCollisionShape(level(), p).isEmpty();
	}

	/** Height of what you stand on there: the floor, a step, the dais. Beside a pillar's foot it is the floor. */
	double top(double x, double z) {
		if (!solid(x, Arena.RING_FLOOR + 3, z)) for (int y = Arena.RING_FLOOR + 2; y > Arena.RING_FLOOR; y--) {
			BlockPos p = BlockPos.containing(x, y + 0.5, z);
			var shape = level().getBlockState(p).getCollisionShape(level(), p);
			if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
		}
		return Arena.RING_FLOOR + 1;
	}

	/** This spot on the ring's floor, never outside the wall. */
	Vec3 ground(Vec3 at) {
		Vec3 in = WaveMobs.onFloor(at);
		return new Vec3(in.x, top(in.x, in.z), in.z);
	}

	/** One dot of a mark, lying on whatever the floor is there. */
	void dot(net.minecraft.core.particles.ParticleOptions what, double x, double z, double spread) {
		AuraFx.particles(arena(), what, x, top(x, z) + 0.12, z, 1, spread, 0, spread, 0);
	}

	/** A circle on the floor, over steps and all. */
	void circle(net.minecraft.core.particles.ParticleOptions what, Vec3 at, double r, int points) {
		for (int i = 0; i < points; i++) dot(what, at.x + Math.cos(i * 2 * Math.PI / points) * r, at.z + Math.sin(i * 2 * Math.PI / points) * r, 0);
	}

	// ---------------------------------------------------------------
	// Hitting
	// ---------------------------------------------------------------

	/** Scaled like every mob's damage by wave, modifier and twists. */
	float dealt(double base) {
		return (float) (base * WaveMobs.power(this));
	}

	void push(LivingEntity e, Vec3 dir, double strength, double up) {
		Vec3 d = dir.multiply(1, 0, 1);
		d = d.lengthSqr() < 1.0e-4 ? ahead() : d.normalize();
		e.setDeltaMovement(d.x * strength, up, d.z * strength);
		e.hurtMarked = true;
	}

	/** Everyone standing within {@code r} of {@code at} (and, with {@code cos} > -1, in front of it). */
	int smite(Vec3 at, double r, double cos, double damage, double push, double up) {
		int n = 0;
		Vec3 f = ahead();
		for (ServerPlayer p : List.copyOf(fighters)) {
			Vec3 d = p.position().subtract(at);
			double h = d.horizontalDistance();
			if (h > r + 0.3 || d.y > 2.4 || d.y < -2) continue;
			if (cos > -1 && h > 0.8 && (d.x * f.x + d.z * f.z) / h < cos) continue;
			n++;
			p.hurt(damageSources().mobAttack(this), dealt(damage));
			if (push > 0) push(p, d, push, up);
		}
		if (n > 0) hits++;
		else misses++;
		return n;
	}

	// ---------------------------------------------------------------
	// Looks and sounds
	// ---------------------------------------------------------------

	ServerLevel arena() {
		return (ServerLevel) level();
	}

	void sound(SoundEvent s, float volume, float pitch) {
		AuraFx.sound(arena(), this, s, volume, pitch);
	}

	/** Shakes the view of everyone near {@code at}: 100 = a hard blow right next to you. */
	void shake(Vec3 at, int strength) {
		for (ServerPlayer p : arena().players()) {
			double d = Math.sqrt(p.distanceToSqr(at));
			int v = (int) (strength * Mth.clamp(1.15 - d / 34, 0, 1));
			if (v > 0) NetworkHandler.sendFx(p, FxPacket.WAVE_BOSS, v, "shake");
		}
	}

	void dust(Vec3 at, double spread, int count) {
		BlockState floor = arena().getBlockState(BlockPos.containing(at.x, Arena.RING_FLOOR + 0.5, at.z));
		if (!floor.isAir()) AuraFx.particles(arena(), new BlockParticleOption(ParticleTypes.BLOCK, floor), at.x, at.y + 0.15, at.z, count, spread, 0.1, spread, 0.12);
		AuraFx.particles(arena(), ParticleTypes.CLOUD, at.x, at.y + 0.15, at.z, count / 4, spread, 0.05, spread, 0.04);
	}

	/** A spot that is about to be hit; {@code f} 0..1 = how soon (it fills from the rim inwards and turns red). */
	void mark(Vec3 at, double r, double f) {
		int rgb = heat(f);
		circle(AuraFx.dust(rgb, 1.5f), at, r, (int) (10 + r * 6));
		if (f > 0.15) circle(AuraFx.dust(rgb, 1.1f), at, r * (1 - 0.85 * f), (int) (8 + r * 3));
	}

	/** Yellow to red. */
	static int heat(double f) {
		return 0xFF << 16 | (int) Mth.lerp(Mth.clamp(f, 0, 1), 200, 25) << 8 | (int) Mth.lerp(Mth.clamp(f, 0, 1), 70, 30);
	}

	static Vec3 side(Vec3 dir) {
		return new Vec3(-dir.z, 0, dir.x);
	}

	/** A lane on the floor with arrows running along it. */
	void lane(Vec3 from, Vec3 dir, double length, double half, double f) {
		Vec3 s = side(dir);
		var edge = AuraFx.dust(heat(f), 1.4f);
		int n = Math.max(2, (int) (length / 0.9));
		for (int i = -1; i <= 1; i += 2) {
			Vec3 a = from.add(s.scale(half * i));
			for (int k = 0; k <= n; k++) dot(edge, a.x + dir.x * length * k / n, a.z + dir.z * length * k / n, 0);
		}
		double shift = tickCount * 0.35 % 3;
		for (double d = shift; d < length; d += 3) {
			Vec3 tip = from.add(dir.scale(d));
			for (int i = -1; i <= 1; i += 2) for (int k = 1; k <= 2; k++) {
				Vec3 q = tip.add(s.scale(half * 0.3 * k * i)).subtract(dir.scale(0.3 * k));
				dot(AuraFx.dust(heat(f), 1.0f), q.x, q.z, 0);
			}
		}
	}

	/** Stars round its head while it can be hit hardest. */
	void stars() {
		if (tickCount % 3 != 0) return;
		for (int k = 0; k < 3; k++) {
			double a = tickCount * 0.25 + k * Math.PI * 2 / 3, r = 0.45 * getBbWidth();
			AuraFx.particles(arena(), AuraFx.dust(0xFFE45A, 1.3f), getX() + Math.cos(a) * r, getY() + getBbHeight() + 0.3, getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
	}

	// ---------------------------------------------------------------
	// Death
	// ---------------------------------------------------------------

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level().isClientSide || !dead) return;
		ejectPassengers();
		stopRiding();
		setDeltaMovement(Vec3.ZERO);
		play("death");
		deathCry();
	}

	abstract void deathCry();

	/** Lies there until its clip is over, then goes up in smoke. The wave doesn't wait for it. */
	@Override
	protected void tickDeath() {
		deathTime++;
		if (level().isClientSide || isRemoved()) return;
		t++;
		for (int s : clip().strikes()) if (t == s) {
			shake(position(), 70);
			dust(position(), getBbWidth() * 0.6, 40);
			sound(AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), 1.4f, 0.6f);
		}
		if (!done()) return;
		AuraFx.burst(arena(), getX(), getY() + 0.6, getZ(), ParticleTypes.LARGE_SMOKE, 30, getBbWidth() * 0.4, 0.03);
		AuraFx.burst(arena(), getX(), getY() + 0.6, getZ(), AuraFx.dust(tint(), 2f), 30, getBbWidth() * 0.4, 0);
		sound(AuraSounds.SOUL_ESCAPE.value(), 1.5f, 0.8f);
		remove(RemovalReason.KILLED);
	}

	// ---------------------------------------------------------------
	// What bosses don't do
	// ---------------------------------------------------------------

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity e) {
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double d) {
		return false;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	/** Fangs and vexes leave their own side alone. */
	@Override
	public boolean isAlliedTo(Entity e) {
		return Waves.isWaveMob(e) || super.isAlliedTo(e);
	}

	@Override
	protected boolean shouldDropLoot() {
		return false;
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return super.getBoundingBoxForCulling().inflate(3.5 * getScale());
	}

	// ---------------------------------------------------------------
	// GeckoLib
	// ---------------------------------------------------------------

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	/** CLIENT: the boss's own clock; the renderer adds the part of the tick at {@link #pace()}. */
	@Override
	public double getTick(Object entity) {
		return clock;
	}

	/** 1 = normal speed, 0 = frozen. */
	public float pace() {
		return entityData.get(RATE) / 100f;
	}

	/** CLIENT: the colour its runes burn in. */
	public int glow() {
		return tint();
	}

	public String model() {
		return model;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "main", BLEND, state -> {
			int play = entityData.get(PLAY);
			if (play != lastPlay) {
				lastPlay = play;
				state.getController().forceAnimationReset();
			}
			BossClips.Clip c = clip();
			String id = "animation." + model + "." + c.name();
			return state.setAndContinue(c.loop() ? RawAnimation.begin().thenLoop(id) : RawAnimation.begin().thenPlayAndHold(id));
		}));
	}
}
