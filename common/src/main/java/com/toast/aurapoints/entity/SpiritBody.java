package com.toast.aurapoints.entity;

import com.toast.aurapoints.ability.Spirit;
import net.minecraft.core.NonNullList;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * What a player leaves behind when their soul goes for a walk (ability/Spirit): it stands where they stood and can be hit; whatever hits it goes on to
 * the player, with the real source, and nothing is ever taken from its own health. The same entity as a {@link #bait}: the false player a haunted mob
 * goes for, which nobody can touch. Never saved, drawn as nothing (client/SpiritFx draws the body from the packets).
 */
public class SpiritBody extends LivingEntity {

	private static final EntityDataAccessor<Boolean> BAIT = SynchedEntityData.defineId(SpiritBody.class, EntityDataSerializers.BOOLEAN);

	private final NonNullList<ItemStack> noArmor = NonNullList.withSize(4, ItemStack.EMPTY);
	private UUID owner;
	private int unattended;

	public SpiritBody(EntityType<? extends SpiritBody> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(BAIT, false);
	}

	public void of(UUID player, boolean bait) {
		owner = player;
		entityData.set(BAIT, bait);
	}

	public UUID owner() {
		return owner;
	}

	public boolean bait() {
		return entityData.get(BAIT);
	}

	/** Spirit still knows this one. One that nobody asks after for two seconds goes. */
	public void keepAlive() {
		unattended = 0;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide && ++unattended > 40) discard();
	}

	// ------------------------------------------------------------ being hit

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return !level().isClientSide && !bait() && !isRemoved() && Spirit.bodyHurt(this, source, amount);
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return !level().isClientSide && !bait() && Spirit.bodyFell(this, distance, multiplier, source);
	}

	@Override
	public boolean addEffect(MobEffectInstance effect, Entity from) {
		return !level().isClientSide && !bait() && Spirit.bodyAffected(this, effect, from);
	}

	@Override
	public void kill() {
		Spirit.bodyGone(this);
		discard();
	}

	@Override
	public void die(DamageSource source) {
		setHealth(getMaxHealth());
	}

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
	}

	// ------------------------------------------------------------ it stays where it is

	@Override
	public boolean isPickable() {
		return !bait() && super.isPickable();
	}

	@Override
	public boolean canBeHitByProjectile() {
		return !bait() && super.canBeHitByProjectile();
	}

	@Override
	public boolean isAttackable() {
		return !bait();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity e) {
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public void knockback(double strength, double x, double z) {
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean passengers) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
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
}
