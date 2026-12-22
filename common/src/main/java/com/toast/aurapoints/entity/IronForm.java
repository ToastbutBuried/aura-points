package com.toast.aurapoints.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Everything the Ironbound branch (Earth) shapes out of metal: one entity per form, all drawn from the same shard model
 * by client/IronFormRenderer. ability/Ironbound owns it: it moves it every tick, sets its {@link #state} and keeps it
 * alive; clients work out every motion themselves from the form's age, so it stays smooth whatever the ping.
 * Never saved, no physics, no hitbox; one its ability forgot removes itself (KEEPALIVE_TICKS).
 */
public class IronForm extends Entity {

	/** What it is. ORBIT: the shards round their owner. SHARD: one in flight or stuck. LINK: a cable or chain between two ends. */
	public static final int ORBIT = 0, SHARD = 1, LINK = 2, GRIP = 3, DOME = 4, BLADES = 5;
	/** State 0 = its normal look. SHARD: 1 stuck, 2 flying home. LINK: 1 drawn back into the hand. GRIP: 1 crushing, 2 sinking away. DOME, BLADES: 2 falling apart. */
	public static final int IDLE = 0, SECOND = 1, ENDING = 2;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> COUNT = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	/** LINK ends: an entity id (the owner's = their hand), or -1 for the fixed point. ORBIT, SHARD: A = the wear ({@link #wear}). */
	private static final EntityDataAccessor<Integer> END_A = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> END_B = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Vector3f> A = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.VECTOR3);
	/** LINK: the fixed point of end B. SHARD: the way it points. */
	private static final EntityDataAccessor<Vector3f> B = SynchedEntityData.defineId(IronForm.class, EntityDataSerializers.VECTOR3);

	private static final int KEEPALIVE_TICKS = 40;
	private int unattended;

	/** CLIENT: how far each orbiting shard has risen (0..1), now and a tick ago; the tick the state last changed. */
	public final float[] grown = new float[32], grownO = new float[32];
	public int stateTick;
	/** CLIENT, LINK: the tick end A last changed, and where it was before. */
	public int endTick = -100;
	public Vec3 endFrom;
	public Vec3 lastA;
	private int lastEnd = Integer.MIN_VALUE;

	public IronForm(EntityType<? extends IronForm> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, 0);
		builder.define(STATE, 0);
		builder.define(COUNT, 1);
		builder.define(SCALE, 1f);
		builder.define(OWNER, -1);
		builder.define(END_A, -1);
		builder.define(END_B, -1);
		builder.define(A, new Vector3f());
		builder.define(B, new Vector3f(0, 1, 0));
	}

	public int kind() {
		return entityData.get(KIND);
	}

	public void setKind(int kind) {
		entityData.set(KIND, kind);
	}

	public int state() {
		return entityData.get(STATE);
	}

	public void setState(int state) {
		entityData.set(STATE, state);
	}

	public int count() {
		return entityData.get(COUNT);
	}

	public void setCount(int count) {
		entityData.set(COUNT, count);
	}

	public float scale() {
		return entityData.get(SCALE);
	}

	public void setScale(float scale) {
		entityData.set(SCALE, scale);
	}

	public int ownerId() {
		return entityData.get(OWNER);
	}

	public void setOwnerId(int id) {
		entityData.set(OWNER, id);
	}

	public int endA() {
		return entityData.get(END_A);
	}

	public int endB() {
		return entityData.get(END_B);
	}

	public Vec3 pointA() {
		return new Vec3(entityData.get(A));
	}

	public Vec3 pointB() {
		return new Vec3(entityData.get(B));
	}

	/** End A: held by an entity (its id), or fixed at a point (id -1). */
	public void setEndA(int entity, Vec3 at) {
		entityData.set(A, at.toVector3f());
		entityData.set(END_A, entity);
	}

	public void setEndB(int entity, Vec3 at) {
		entityData.set(B, at.toVector3f());
		entityData.set(END_B, entity);
	}

	/** ORBIT: how worn shard {@code i} is; SHARD: {@code i} = 0. 0 fresh, 1 worn, 2 one throw left. */
	public int wear(int i) {
		return endA() < 0 ? 0 : endA() >> (2 * i) & 3;
	}

	/** SHARD: the way its tip points. */
	public Vec3 dir() {
		return pointB();
	}

	public void setDir(Vec3 dir) {
		entityData.set(B, dir.toVector3f());
	}

	/** The owning ability still runs this one. */
	public void keepAlive() {
		unattended = 0;
	}

	/** Thousand Blades: where blade {@code i} hangs behind someone standing at {@code feet} facing {@code yaw} (its middle). */
	public static Vec3 bladeSlot(Vec3 feet, float yaw, int i) {
		int row = i % 3, col = i / 3;
		double a = Math.toRadians(-70 + 140 * (col + (row == 1 ? 0.5 : 0)) / 7.5);
		double r = 1.35 + 0.62 * row;
		double side = Math.sin(a) * r, up = 1.0 + Math.cos(a) * r;
		double y = yaw * Mth.DEG_TO_RAD;
		double back = 0.95 + row * 0.12;
		return feet.add(-Math.cos(y) * side + Math.sin(y) * back, up, -Math.sin(y) * side - Math.cos(y) * back);
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide) {
			if (++unattended > KEEPALIVE_TICKS) discard();
			return;
		}
		int kind = kind();
		if (kind == ORBIT || kind == BLADES) {
			int n = count();
			for (int i = 0; i < grown.length; i++) {
				grownO[i] = grown[i];
				// they rise slowly and are gone at once when thrown
				grown[i] = i < n && (kind == ORBIT || tickCount > i / 3 + 1) ? Math.min(1f, grown[i] + 0.09f) : i < n ? 0f : Math.max(0f, grown[i] - 0.5f);
			}
		}
		if (kind == LINK && endA() != lastEnd) {
			if (lastEnd != Integer.MIN_VALUE) {
				endTick = tickCount;
				endFrom = lastA;
			}
			lastEnd = endA();
		}
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STATE.equals(key)) stateTick = tickCount;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 128 * 128;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isAttackable() {
		return false;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
