package com.toast.aurapoints.geo;

import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Spore;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.NonNullList;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * The walking mushroom of Spore's Ultimate (ability/Spore; geo/entity/shroom_titan.geo.json). It grows out of the ground under its caster,
 * who rides on the cap and steers it like a horse: their own client moves it, so nothing lags. It has health of its own and sinks away when
 * that is gone, its time is up or the rider gets off. When it stomps and what that does is Spore's; a clip is synced data (as for the Reaper).
 */
public class ShroomTitan extends LivingEntity implements GeoEntity {

	/** Clip lengths in ticks, and when the foot comes down; keep in sync with the model's animations (it walks on before the stomp's last ticks). */
	public static final int GROW = 40, STOMP = 17, STOMP_HIT = 10, SINK = 30;
	/** The top of the cap, in blocks. */
	public static final double SEAT = 3.94;
	/** A step every this many blocks (23 pixels in the model), and how fast the walk clip goes: two steps in 12 ticks. */
	private static final double STRIDE = 1.44;

	private static final int WALK = 0, GROWS = 1, STOMPS = 2, SINKS = 3;
	/** serial * 4 + clip: the serial changes with every start, so the same clip twice in a row plays twice. */
	private static final EntityDataAccessor<Integer> PLAY = SynchedEntityData.defineId(ShroomTitan.class, EntityDataSerializers.INT);

	private static final RawAnimation A_GROW = RawAnimation.begin().thenPlayAndHold("animation.shroom_titan.grow");
	private static final RawAnimation A_STOMP = RawAnimation.begin().thenPlayAndHold("animation.shroom_titan.stomp");
	private static final RawAnimation A_SINK = RawAnimation.begin().thenPlayAndHold("animation.shroom_titan.sink");
	private static final RawAnimation A_WALK = RawAnimation.begin().thenLoop("animation.shroom_titan.walk");
	private static final RawAnimation A_IDLE = RawAnimation.begin().thenLoop("animation.shroom_titan.idle");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final NonNullList<ItemStack> noArmor = NonNullList.withSize(4, ItemStack.EMPTY);
	private UUID owner;
	private int clipTicks, lastPlay = -1;
	private boolean down;
	private double walked;
	/** Dev test: it walks this way by itself (a fake player can't ride). */
	private Vec3 devWalk;

	public ShroomTitan(EntityType<? extends ShroomTitan> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PLAY, GROWS);
	}

	// ------------------------------------------------------------ what Spore does with it

	public void grow(ServerPlayer p, Vec3 at) {
		owner = p.getUUID();
		moveTo(at.x, at.y, at.z, p.getYRot(), 0);
		yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = getYRot();
		base(Attributes.MAX_HEALTH, Math.max(1, AuraConfig.VERDANT_SPORE_ULT_HEALTH));
		base(Attributes.MOVEMENT_SPEED, Mth.clamp(AuraConfig.VERDANT_SPORE_ULT_SPEED, 0, 1.5));
		setHealth(getMaxHealth());
	}

	private void base(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
		var inst = getAttribute(attribute);
		if (inst != null) inst.setBaseValue(value);
	}

	public UUID owner() {
		return owner;
	}

	public void stomp() {
		if (clip() == WALK) play(STOMPS);
	}

	/** Back into the ground; it is gone when the clip is over. */
	public void sink() {
		down = true;
		if (clip() != SINKS) play(SINKS);
	}

	/** Beaten or sinking. */
	public boolean isDown() {
		return down;
	}

	public void devWalk(Vec3 way) {
		devWalk = way;
	}

	private int clip() {
		return entityData.get(PLAY) & 3;
	}

	private void play(int clip) {
		entityData.set(PLAY, (entityData.get(PLAY) / 4 + 1) % 100000 * 4 + clip);
		clipTicks = 0;
	}

	// ------------------------------------------------------------ moving

	@Override
	public void tick() {
		super.tick();
		int clip = clip();
		if (level().isClientSide) {
			if (clip != SINKS && clip != GROWS && onGround()) steps();
			return;
		}
		clipTicks++;
		if (clip == GROWS && clipTicks >= GROW || clip == STOMPS && clipTicks >= STOMP) play(WALK);
		else if (clip == SINKS && clipTicks >= SINK) discard();
		if (devWalk != null && getControllingPassenger() == null && !rooted()) setPos(position().add(devWalk));
	}

	private void steps() {
		walked += position().subtract(xo, yo, zo).horizontalDistance();
		if (walked < STRIDE) return;
		walked = 0;
		boolean mine = getFirstPassenger() instanceof Player p && p.isLocalPlayer();
		level().playLocalSound(getX(), getY(), getZ(), AuraSounds.SPORE_TITAN_STEP.value(), net.minecraft.sounds.SoundSource.PLAYERS, mine ? 0.6f : 1.2f, 0.95f + random.nextFloat() * 0.1f, false);
	}

	/** While it grows, stomps or sinks it stands still. */
	private boolean rooted() {
		return clip() != WALK;
	}

	/** Its rider's own client moves it. */
	@Override
	public LivingEntity getControllingPassenger() {
		return clip() != SINKS && getFirstPassenger() instanceof Player p ? p : null;
	}

	@Override
	protected void tickRidden(Player rider, Vec3 input) {
		super.tickRidden(rider, input);
		// it is heavy: it comes round after the look, a few degrees a tick
		float turn = Mth.clamp(Mth.wrapDegrees(rider.getYRot() - getYRot()), -9, 9);
		if (!rooted()) setYRot(getYRot() + turn);
		setXRot(0);
		yRotO = yBodyRot = yHeadRot = getYRot();
	}

	@Override
	protected Vec3 getRiddenInput(Player rider, Vec3 input) {
		if (rooted()) return Vec3.ZERO;
		return new Vec3(0, 0, rider.zza > 0 ? 1 : rider.zza < 0 ? -0.35 : 0);
	}

	@Override
	protected float getRiddenSpeed(Player rider) {
		// the attribute is blocks a tick; on normal ground the game gets 1 / 0.454 times what it is given
		return (float) getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.454f;
	}

	// ------------------------------------------------------------ the rider

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().isEmpty() && passenger.getUUID().equals(owner);
	}

	/** Up with the cap while it grows. */
	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		float t = clip() == GROWS ? Mth.clamp((tickCount - 4) / (GROW - 6f), 0, 1) : 1;
		return new Vec3(0, Mth.lerp(t * t * (3 - 2 * t), 0.1, SEAT) * scale, 0);
	}

	/** Sneak = off, and down at its side instead of from the top. */
	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		for (int turn : new int[]{0, 180, 90, 270, 45, 315, 135, 225}) {
			Vec3 side = position().add(Vec3.directionFromRotation(0, getYRot() + turn).scale(1.8));
			AABB body = passenger.getDimensions(passenger.getPose()).makeBoundingBox(side.add(0, 0.05, 0));
			if (level().noCollision(passenger, body) && !level().noCollision(passenger, body.move(0, -1.2, 0))) return side.add(0, 0.05, 0);
		}
		return new Vec3(getX(), getY() + SEAT, getZ());
	}

	// ------------------------------------------------------------ being hit

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return super.isInvulnerableTo(source) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DROWN) || source.is(DamageTypeTags.IS_FALL);
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (level().isClientSide) return false;
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			down = true;
			discard();
			return true;
		}
		if (down) return false;
		ServerPlayer rider = Spore.riderOf(this);
		// nobody of its own side hurts it by accident
		if (rider != null && source.getEntity() instanceof LivingEntity by && (by == rider || Allies.friendly(rider, by))) return false;
		return super.hurt(source, amount);
	}

	/** Beaten: no body that tips over, it sinks away (Spore sees isDown and lets the rider off). */
	@Override
	public void die(DamageSource source) {
		setHealth(1);
		if (!down) sink();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity e) {
	}

	@Override
	public boolean canBeSeenAsEnemy() {
		return !down && super.canBeSeenAsEnemy();
	}

	@Override
	public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) {
		return false;
	}

	@Override
	protected void dropAllDeathLoot(net.minecraft.server.level.ServerLevel level, DamageSource source) {
	}

	// ------------------------------------------------------------ LivingEntity's hands and armour: none

	@Override
	public Iterable<ItemStack> getArmorSlots() {
		return noArmor;
	}

	@Override
	public ItemStack getItemBySlot(EquipmentSlot slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
	}

	@Override
	public HumanoidArm getMainArm() {
		return HumanoidArm.RIGHT;
	}

	// ------------------------------------------------------------ GeckoLib

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "main", 3, state -> {
			int play = entityData.get(PLAY);
			if (play != lastPlay) {
				lastPlay = play;
				// no blending into the first clip: that would show the grown mushroom for a moment
				state.getController().transitionLength((play & 3) == GROWS ? 0 : 3);
				if ((play & 3) != WALK) state.getController().forceAnimationReset();
			}
			state.getController().setAnimationSpeed((play & 3) == WALK && state.isMoving() ? Mth.clamp(position().subtract(xo, yo, zo).horizontalDistance() / (STRIDE / 6), 0.4, 1.8) : 1);
			return state.setAndContinue(switch (play & 3) {
				case GROWS -> A_GROW;
				case STOMPS -> A_STOMP;
				case SINKS -> A_SINK;
				default -> state.isMoving() ? A_WALK : A_IDLE;
			});
		}));
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return super.getBoundingBoxForCulling().inflate(1.5);
	}
}
