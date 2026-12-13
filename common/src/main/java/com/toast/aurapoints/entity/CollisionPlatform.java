package com.toast.aurapoints.entity;

import com.toast.aurapoints.geo.DatapackPuppet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.animation.AnimatableManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * aurapoints:platform - a solid, flat box players stand on (like a shulker), made to give mounts and datapack models a
 * collision box. A saved LivingEntity without AI like the dragon head (see {@link DatapackPuppet}): driven by Motion,
 * Rotation, /tp, /ride, /data and /attribute ... generic.scale; only /kill and the void remove it.
 * <ul>
 * <li>Size: NBT Width/Height (or /aura platform size), times generic.scale. The box is axis-aligned and square (vanilla
 * hitboxes never turn); the yaw turns the seats, the facing arrow and what it carries.</li>
 * <li>Seats: up to Seats passengers, sitting at the box's middle height (+SeatY), in a ring of radius SeatSpread
 * around the centre (0 = all on the centre).</li>
 * <li>Riding something: its centre sits on the vehicle's seat point (+MountY), not its bottom like a shulker; with
 * FollowYaw it turns with the vehicle.</li>
 * <li>Carry: entities standing on top move and turn with it (the local player on the client, everything else on the
 * server).</li>
 * <li>Effects: only Invisibility (no model, no shadow, no hitbox, no swirl particles - the box stays solid) and Glowing.</li>
 * <li>Wider or taller than {@value #BIG} blocks: vanilla's entity lookup misses its edges, so these also go through
 * {@link #withBigPlatforms} (EntityMixin on Entity.collide).</li>
 * </ul>
 */
public class CollisionPlatform extends DatapackPuppet {

	public static final float MIN_SIZE = 0.0625f, MAX_SIZE = 64f, MAX_SPREAD = 32f, MAX_OFFSET = 64f;
	public static final int MAX_SEATS = 16;
	/** Box sides above this need the collide hook: vanilla only finds entities whose position is within 2 blocks of the searched box. */
	static final float BIG = 3.5f;

	private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> SEATS = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> SEAT_SPREAD = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> SEAT_Y = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> MOUNT_Y = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> CARRY = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> FOLLOW_YAW = SynchedEntityData.defineId(CollisionPlatform.class, EntityDataSerializers.BOOLEAN);

	/** Big platforms per side (each set is only touched by its own thread). */
	private static final Set<CollisionPlatform> BIG_SERVER = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Set<CollisionPlatform> BIG_CLIENT = Collections.newSetFromMap(new WeakHashMap<>());

	private Vec3 lastPos;
	private float lastYaw;

	public CollisionPlatform(EntityType<? extends CollisionPlatform> type, Level level) {
		super(type, level);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	// ------------------------------------------------------------ data

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(WIDTH, 2.0f);
		builder.define(HEIGHT, 0.5f);
		builder.define(SEATS, 4);
		builder.define(SEAT_SPREAD, 0f);
		builder.define(SEAT_Y, 0f);
		builder.define(MOUNT_Y, 0f);
		builder.define(CARRY, true);
		builder.define(FOLLOW_YAW, true);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (WIDTH.equals(key) || HEIGHT.equals(key)) refreshDimensions();
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putFloat("Width", width());
		tag.putFloat("Height", height());
		tag.putInt("Seats", seats());
		tag.putFloat("SeatSpread", seatSpread());
		tag.putFloat("SeatY", seatY());
		tag.putFloat("MountY", mountY());
		tag.putBoolean("Carry", carries());
		tag.putBoolean("FollowYaw", followsYaw());
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		// each key only when present, so /summon and /data merge can set just some of them
		if (tag.contains("Width", 99)) setSize(tag.getFloat("Width"), height());
		if (tag.contains("Height", 99)) setSize(width(), tag.getFloat("Height"));
		if (tag.contains("Seats", 99)) setSeats(tag.getInt("Seats"));
		if (tag.contains("SeatSpread", 99)) setSeatSpread(tag.getFloat("SeatSpread"));
		if (tag.contains("SeatY", 99)) setSeatY(tag.getFloat("SeatY"));
		if (tag.contains("MountY", 99)) setMountY(tag.getFloat("MountY"));
		if (tag.contains("Carry", 99)) setCarry(tag.getBoolean("Carry"));
		if (tag.contains("FollowYaw", 99)) setFollowYaw(tag.getBoolean("FollowYaw"));
	}

	public float width() { return entityData.get(WIDTH); }
	public float height() { return entityData.get(HEIGHT); }
	public int seats() { return entityData.get(SEATS); }
	public float seatSpread() { return entityData.get(SEAT_SPREAD); }
	public float seatY() { return entityData.get(SEAT_Y); }
	public float mountY() { return entityData.get(MOUNT_Y); }
	public boolean carries() { return entityData.get(CARRY); }
	public boolean followsYaw() { return entityData.get(FOLLOW_YAW); }

	public void setSize(float width, float height) {
		entityData.set(WIDTH, Mth.clamp(width, MIN_SIZE, MAX_SIZE));
		entityData.set(HEIGHT, Mth.clamp(height, MIN_SIZE, MAX_SIZE));
	}

	public void setSeats(int seats) { entityData.set(SEATS, Mth.clamp(seats, 0, MAX_SEATS)); }
	public void setSeatSpread(float spread) { entityData.set(SEAT_SPREAD, Mth.clamp(spread, 0f, MAX_SPREAD)); }
	public void setSeatY(float y) { entityData.set(SEAT_Y, Mth.clamp(y, -MAX_OFFSET, MAX_OFFSET)); }
	public void setMountY(float y) { entityData.set(MOUNT_Y, Mth.clamp(y, -MAX_OFFSET, MAX_OFFSET)); }
	public void setCarry(boolean on) { entityData.set(CARRY, on); }
	public void setFollowYaw(boolean on) { entityData.set(FOLLOW_YAW, on); }

	/** Turns it to {@code yaw}, body and head too (a LivingEntity renders and saves those apart). */
	public void setYaw(float yaw) {
		setYRot(yaw);
		setYBodyRot(yaw);
		setYHeadRot(yaw);
	}

	@Override
	protected EntityDimensions getDefaultDimensions(Pose pose) {
		// scalable, not fixed: LivingEntity multiplies this by generic.scale and fixed dimensions ignore that
		return EntityDimensions.scalable(width(), height());
	}

	// ------------------------------------------------------------ solid

	@Override
	public boolean canBeCollidedWith() {
		return isAlive();
	}

	// ------------------------------------------------------------ effects: Invisibility and Glowing only

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return effect.is(MobEffects.INVISIBILITY) || effect.is(MobEffects.GLOWING);
	}

	/** The client side only spawns the effect swirl here; the server keeps durations and the invisible/glowing flags. */
	@Override
	protected void tickEffects() {
		if (!level().isClientSide) super.tickEffects();
	}

	// ------------------------------------------------------------ tick, carry

	@Override
	public void tick() {
		if (lastPos == null) { // before the first move, or whatever stands on it at spawn falls through
			lastPos = position();
			lastYaw = getYRot();
		}
		super.tick();
		setYaw(getYRot());
		// forced riding (/ride, startRiding(.., true)) skips canAddPassenger: drop the riders over the seat count
		if (!level().isClientSide) {
			List<Entity> riders = getPassengers();
			for (int i = riders.size() - 1; i >= seats(); i--) riders.get(i).stopRiding();
		}
		if (!isPassenger()) carry();
	}

	@Override
	public void rideTick() {
		super.rideTick(); // tick(), then the vehicle puts it on its seat
		Entity vehicle = getVehicle();
		if (vehicle != null && followsYaw()) setYaw(vehicle.getYRot());
		carry();
	}

	/** Size changes (also NBT load and generic.scale) decide whether the collide hook must know it; not tick(), its chunk may not tick. */
	@Override
	public void refreshDimensions() {
		super.refreshDimensions();
		if (level() == null) return;
		Set<CollisionPlatform> big = level().isClientSide ? BIG_CLIENT : BIG_SERVER;
		if (getBbWidth() > BIG || getBbHeight() > BIG) big.add(this);
		else big.remove(this);
	}

	@Override
	public void remove(RemovalReason reason) {
		super.remove(reason);
		BIG_SERVER.remove(this);
		BIG_CLIENT.remove(this);
	}

	/**
	 * Moves and turns whatever stood on top before this tick's move by the same amount. Teleports (over 8 blocks) carry
	 * nothing. Uses move() so carried entities still stop at walls.
	 */
	private void carry() {
		Vec3 pos = position();
		float yaw = getYRot();
		Vec3 from = lastPos;
		float turn = Mth.wrapDegrees(yaw - lastYaw);
		lastPos = pos;
		lastYaw = yaw;
		if (from == null || !carries()) return;
		Vec3 move = pos.subtract(from);
		if (move.lengthSqr() > 64 || (move.lengthSqr() < 1.0E-10 && Math.abs(turn) < 1.0E-4f)) return;

		AABB old = getBoundingBox().move(move.reverse());
		AABB feet = new AABB(old.minX, old.maxY - 0.1, old.minZ, old.maxX, old.maxY + 0.3, old.maxZ);
		boolean client = level().isClientSide;
		double turnRad = -turn * Mth.DEG_TO_RAD;
		for (Entity e : level().getEntities(this, feet, e -> standsOn(e, client))) {
			AABB box = e.getBoundingBox();
			if (box.minY < feet.minY || box.minY > feet.maxY) continue; // feet, not some part of a tall entity
			Vec3 step = move;
			if (turn != 0) step = pos.add(e.position().subtract(from).yRot((float) turnRad)).subtract(e.position());
			e.move(MoverType.SHULKER, step);
			if (turn != 0) {
				e.setYRot(e.getYRot() + turn);
				e.yRotO += turn;
				e.setYHeadRot(e.getYHeadRot() + turn);
				if (e instanceof net.minecraft.world.entity.LivingEntity living) living.yBodyRot += turn;
			}
		}
	}

	/** Client: only the local player (the server can't move players). Server: everything but players. */
	private boolean standsOn(Entity e, boolean client) {
		if (e.isSpectator() || e.isPassenger() || e.noPhysics || e instanceof CollisionPlatform) return false;
		if (e.getRootVehicle() == getRootVehicle()) return false; // what it rides, or rides it
		return client ? e instanceof Player p && p.isLocalPlayer() : !(e instanceof Player);
	}

	// ------------------------------------------------------------ seats

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().size() < seats();
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		List<Entity> riders = getPassengers();
		double y = dimensions.height() * 0.5 + seatY() * scale;
		double r = seatSpread() * scale;
		if (riders.size() <= 1 || r <= 0) return new Vec3(0, y, 0);
		double a = Math.PI * 2 * Math.max(0, riders.indexOf(passenger)) / riders.size();
		return new Vec3(Math.sin(a) * r, y, Math.cos(a) * r).yRot(-getYRot() * Mth.DEG_TO_RAD);
	}

	/** Its centre goes on the vehicle's seat point (+MountY), not its bottom. */
	@Override
	public Vec3 getVehicleAttachmentPoint(Entity vehicle) {
		return new Vec3(0, getBbHeight() * 0.5 - mountY() * getScale(), 0);
	}

	// ------------------------------------------------------------ big platforms (EntityMixin)

	/**
	 * Adds the boxes of big platforms that vanilla's lookup missed to the entity collision shapes {@code entity} moves
	 * against. A platform vanilla did find comes twice; that changes nothing.
	 */
	public static List<VoxelShape> withBigPlatforms(Entity entity, AABB query, List<VoxelShape> shapes) {
		Set<CollisionPlatform> big = entity.level().isClientSide ? BIG_CLIENT : BIG_SERVER;
		if (big.isEmpty() || entity instanceof CollisionPlatform) return shapes;
		AABB area = query.inflate(1.0E-7);
		List<VoxelShape> out = null;
		for (var it = big.iterator(); it.hasNext(); ) {
			CollisionPlatform p = it.next();
			if (p.isRemoved()) { // chunk unloads only setRemoved(), no remove()
				it.remove();
				continue;
			}
			if (p.level() != entity.level() || !p.getBoundingBox().intersects(area) || !entity.canCollideWith(p)) continue;
			if (out == null) out = new ArrayList<>(shapes);
			out.add(Shapes.create(p.getBoundingBox()));
		}
		return out == null ? shapes : out;
	}
}
