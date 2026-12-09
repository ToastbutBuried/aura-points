package com.toast.aurapoints.ability;

import com.mojang.math.Transformation;
import com.toast.aurapoints.AuraCommand;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.mixin.DisplayAccessor;
import com.toast.aurapoints.mixin.ItemDisplayAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mjölnir Summon (5.71.0, plan "Plan Mjolnir Summon" in the vault). Three parts:
 * <ul>
 * <li><b>Bond</b>: the hammer's stack carries {owner, id, gen} in its custom data (a vanilla component, so no client
 * update is needed); the owner's AuraPlayerData holds the current id + generation and where it was last seen. Every
 * summon raises the generation: a copy with an older one crumbles the moment it ticks (inventory, resting display).</li>
 * <li><b>Resting hammer</b>: a dropped Mjölnir (Q) stands head-down where it lands, an item display tagged
 * {@link #REST_TAG} that keeps the stack (so it survives restarts). Only its owner lifts it (walk into it); anyone
 * else gets "It won't budge." and a jolt. It twitches toward its owner and hums at the unworthy.</li>
 * <li><b>Summon</b> (Summon key, Thunder only): it rips free and flies in through walls (loaded, same dimension), comes
 * in from the horizon (far / unloaded), or drops out of a lightning bolt (another dimension). When its owner
 * dies it stands up a few blocks from the death point (5.74.1, ticket #20: out of the grave mod's way, never back in the
 * inventory by magic).</li>
 * </ul>
 */
public final class MjolnirSummon {
	private MjolnirSummon() {
	}

	public static final String REST_TAG = "aurapoints_mjolnir_rest";
	private static final String BOND = "aurapoints_mjolnir_bond";
	public static final int KIND_UNKNOWN = 0, KIND_REST = 1, KIND_INV = 2, KIND_AIR = 3;

	/** Resting hammers loaded right now: display id -> display. */
	private static final Map<UUID, Display.ItemDisplay> RESTS = new HashMap<>();
	/** Dropped hammers on their way down, turned into resting ones when they land. */
	private static final List<ItemEntity> FALLING = new ArrayList<>();
	/** Owner -> server tick their summon is ready again. */
	private static final Map<UUID, Long> READY = new HashMap<>();
	/** Unworthy holder -> ticks they have held one. */
	private static final Map<UUID, Integer> UNWORTHY = new HashMap<>();
	/** Rate limits for the little touches: display or player id -> next tick it may speak again. */
	private static final Map<UUID, Long> QUIET = new HashMap<>();

	// ---------------------------------------------------------------
	// Bond
	// ---------------------------------------------------------------

	/** {owner, id, gen} of a hammer stack, or null if it isn't bonded. */
	public record Bond(UUID owner, UUID id, int gen) {
	}

	public static Bond bond(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		CompoundTag tag = data.copyTag();
		if (!tag.contains(BOND)) return null;
		CompoundTag b = tag.getCompound(BOND);
		if (!b.hasUUID("owner") || !b.hasUUID("id")) return null;
		return new Bond(b.getUUID("owner"), b.getUUID("id"), b.getInt("gen"));
	}

	private static void stamp(ItemStack stack, UUID owner, UUID id, int gen) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			CompoundTag b = new CompoundTag();
			b.putUUID("owner", owner);
			b.putUUID("id", id);
			b.putInt("gen", gen);
			tag.put(BOND, b);
		});
	}

	private static AuraPlayerData data(MinecraftServer server, UUID id) {
		return AuraState.get(server).getOrCreate(id);
	}

	/** A new hammer for this player (/aura mjolnir, or the first worthy grip on an unbonded one): every older copy dies. */
	public static ItemStack bindNew(ServerPlayer owner, ItemStack stack) {
		AuraPlayerData d = data(owner.getServer(), owner.getUUID());
		d.mjolnirId = UUID.randomUUID();
		d.mjolnirGen++;
		stamp(stack, owner.getUUID(), d.mjolnirId, d.mjolnirGen);
		seen(d, KIND_INV, owner.level(), owner.blockPosition());
		AuraState.get(owner.getServer()).markDirty();
		return stack;
	}

	/** This copy is the owner's current hammer (not an older generation, not a replaced one). */
	static boolean current(MinecraftServer server, Bond b) {
		AuraPlayerData d = data(server, b.owner());
		return b.id().equals(d.mjolnirId) && b.gen() >= d.mjolnirGen;
	}

	private static void seen(AuraPlayerData d, int kind, net.minecraft.world.level.Level level, BlockPos pos) {
		d.mjolnirKind = kind;
		d.mjolnirDim = level.dimension().location().toString();
		d.mjolnirPos = pos.asLong();
	}

	/** An old copy: it goes up in sparks. */
	private static void crumble(ServerLevel level, Vec3 at, Entity holder) {
		AuraFx.burst(level, at.x, at.y, at.z, ParticleTypes.ELECTRIC_SPARK, 30, 0.3, 0.2);
		level.playSound(null, at.x, at.y, at.z, AuraSounds.CHAIN_BREAK.value(), SoundSource.PLAYERS, 1.0f, 0.6f);
		if (holder instanceof ServerPlayer p) p.displayClientMessage(Component.literal("The hammer answers someone else's call.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
	}

	/**
	 * Every tick for every Mjölnir in an inventory (MjolnirItem.inventoryTick, server side). Bonds an unbonded one to a
	 * worthy holder, kills an old copy, notes where the current one is, and jolts (then sheds) an unworthy holder.
	 */
	public static void inventoryTick(ItemStack stack, ServerPlayer holder, int slot) {
		MinecraftServer server = holder.getServer();
		if (server == null) return;
		Bond b = bond(stack);
		if (b == null) {
			if (AuraCommand.isWorthy(holder)) bindNew(holder, stack);
			return;
		}
		if (!current(server, b)) {
			crumble(holder.serverLevel(), holder.position().add(0, 1, 0), holder);
			stack.setCount(0);
			return;
		}
		if (holder.tickCount % 20 == 0) {
			AuraPlayerData d = data(server, b.owner());
			seen(d, KIND_INV, holder.level(), holder.blockPosition());
		}
		if (AuraCommand.isWorthy(holder)) {
			UNWORTHY.remove(holder.getUUID());
			return;
		}
		// not worthy: a jolt every few seconds, and after a while it drops itself and stands up where they are
		int held = UNWORTHY.merge(holder.getUUID(), 1, Integer::sum);
		if (held % 60 == 0) {
			holder.hurt(holder.damageSources().magic(), 1.0f);
			Thunderbolt.bolt(holder.serverLevel(), holder.position().add(0, 2.2, 0), holder.position().add(0, 1, 0), 0.3f, 0, 1);
			holder.serverLevel().playSound(null, holder.getX(), holder.getY(), holder.getZ(), AuraSounds.CHAIN_HIT.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
			holder.displayClientMessage(Component.literal("It won't be carried by you.").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
		}
		if (held >= Math.max(20, AuraConfig.MJOLNIR_UNWORTHY_DROP_TICKS)) {
			UNWORTHY.remove(holder.getUUID());
			ItemStack shed = stack.copy();
			stack.setCount(0);
			rest(holder.serverLevel(), holder.blockPosition(), shed);
			holder.displayClientMessage(Component.literal("It slips from your grip.").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
		}
	}

	// ---------------------------------------------------------------
	// Resting hammer
	// ---------------------------------------------------------------

	/** Head down in the ground; {@code lean} tips the handle toward a point (its owner), or null. */
	private static void pose(Display.ItemDisplay d, Vec3 lean) {
		Vector3f head = new Vector3f(0, -1, 0);
		if (lean != null) {
			Vec3 away = d.position().subtract(lean).multiply(1, 0, 1);
			if (away.lengthSqr() > 1.0e-4) {
				away = away.normalize().scale(0.18);
				head.add((float) away.x, 0, (float) away.z).normalize();
			}
		}
		Quaternionf q = new Quaternionf().rotationTo(Mjolnir.HEAD, head);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), q, new Vector3f(1.3f), null));
		acc.aurapoints$setInterpolationDuration(6);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** Sets a hammer down at {@code pos} (on the first solid block at or below it): a resting display. */
	public static Display.ItemDisplay rest(ServerLevel level, BlockPos pos, ItemStack stack) {
		BlockPos at = pos;
		for (int i = 0; i < 8 && at.getY() > level.getMinBuildHeight() && level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty(); i++) at = at.below();
		Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
		d.setPos(at.getX() + 0.5, at.getY() + 0.55, at.getZ() + 0.5); // the head sunk a little into the ground
		((ItemDisplayAccessor) d).aurapoints$setItemStack(stack.copy());
		((ItemDisplayAccessor) d).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setViewRange(4.0f);
		d.addTag(REST_TAG);
		pose(d, null);
		level.addFreshEntity(d);
		RESTS.put(d.getUUID(), d);
		Bond b = bond(stack);
		if (b != null && level.getServer() != null) {
			seen(data(level.getServer(), b.owner()), KIND_REST, level, at);
			AuraState.get(level.getServer()).markDirty();
		}
		level.playSound(null, d.getX(), d.getY(), d.getZ(), AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), SoundSource.PLAYERS, 0.9f, 0.8f);
		AuraFx.burst(level, d.getX(), at.getY(), d.getZ(), ParticleTypes.ELECTRIC_SPARK, 14, 0.3, 0.1);
		return d;
	}

	private static ItemStack stackOf(Display.ItemDisplay d) {
		return ((ItemDisplayAccessor) d).aurapoints$getItemStack();
	}

	/** EntityJoinLevel (both loaders): a resting hammer loads (registered, or crumbles if it's an old copy); a dropped one starts to fall. */
	public static void onJoin(Entity e) {
		if (!(e.level() instanceof ServerLevel level)) return;
		if (e instanceof Display.ItemDisplay d && d.getTags().contains(REST_TAG)) {
			Bond b = bond(stackOf(d));
			if (b != null && level.getServer() != null && !current(level.getServer(), b)) {
				// an old copy, met again: gone the moment it loads
				AuraFx.later(level.getServer(), 1, () -> {
					crumble(level, d.position(), null);
					d.discard();
				});
				return;
			}
			RESTS.put(d.getUUID(), d);
			return;
		}
		if (e instanceof ItemEntity item && item.getItem().is(AuraPoints.MJOLNIR_ITEM.get()) && !FALLING.contains(item)) FALLING.add(item);
	}

	/** Every server tick: dropped hammers land and stand up, resting ones watch who's near. */
	public static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		for (Iterator<ItemEntity> it = FALLING.iterator(); it.hasNext(); ) {
			ItemEntity item = it.next();
			if (item.isRemoved() || !item.getItem().is(AuraPoints.MJOLNIR_ITEM.get())) {
				it.remove();
				continue;
			}
			if (!(item.level() instanceof ServerLevel level)) continue;
			if (item.onGround() || item.isInWater() || item.isInLava() || item.tickCount > 100) {
				it.remove();
				ItemStack stack = item.getItem().copy();
				item.discard();
				Bond b = bond(stack);
				if (b != null && !current(server, b)) crumble(level, item.position(), null);
				else rest(level, item.blockPosition(), stack);
			}
		}
		for (Iterator<Map.Entry<UUID, Display.ItemDisplay>> it = RESTS.entrySet().iterator(); it.hasNext(); ) {
			Display.ItemDisplay d = it.next().getValue();
			if (d.isRemoved()) {
				it.remove();
				continue;
			}
			if (now % 2 == 0) watch(server, d, now);
		}
		if (now % 200 == 0) QUIET.values().removeIf(t -> t < now);
	}

	/** One resting hammer: its owner lifts it by walking into it; anyone else is pushed off; it stirs when they come near. */
	private static void watch(MinecraftServer server, Display.ItemDisplay d, long now) {
		ServerLevel level = (ServerLevel) d.level();
		ItemStack stack = stackOf(d);
		Bond b = bond(stack);
		if (b == null) {
			// an unbonded one: the first worthy hand takes it
			for (Player p : level.players()) {
				if (p instanceof ServerPlayer sp && AuraCommand.isWorthy(sp) && sp.distanceToSqr(d) < 2.0 && roomFor(sp, now)) {
					d.discard();
					Mjolnir.giveBack(sp, bindNew(sp, stack.copy()), sp.getInventory().selected);
					return;
				}
			}
			return;
		}
		ServerPlayer owner = server.getPlayerList().getPlayer(b.owner());
		Vec3 at = d.position();
		boolean ownerNear = owner != null && owner.level() == level && owner.distanceToSqr(at) < 8 * 8 && AuraCommand.isWorthy(owner);
		if (ownerNear && owner.distanceToSqr(at) < 1.6 && !owner.isSpectator() && roomFor(owner, now)) {
			d.discard();
			Mjolnir.giveBack(owner, stack.copy(), owner.getInventory().selected);
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), AuraSounds.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
			return;
		}
		// it knows its owner: it leans their way and crackles
		pose(d, ownerNear ? owner.position() : null);
		if (ownerNear && now % 10 == 0) {
			AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.3, at.z, 3, 0.15, 0.25, 0.15, 0.08);
			if (speak(owner.getUUID(), now, 200)) owner.displayClientMessage(Component.literal("It knows you.").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC), true);
		}
		for (Player p : level.players()) {
			if (!(p instanceof ServerPlayer sp) || sp == owner || sp.isSpectator() || sp.distanceToSqr(at) > 6 * 6) continue;
			if (sp.distanceToSqr(at) < 1.6) {
				// can't lift it: a jolt and a shove
				if (speak(sp.getUUID(), now, 20)) {
					Vec3 push = sp.position().subtract(at).multiply(1, 0, 1);
					push = push.lengthSqr() < 1.0e-4 ? new Vec3(0.6, 0, 0) : push.normalize().scale(0.7);
					sp.setDeltaMovement(push.x, 0.3, push.z);
					sp.hurtMarked = true;
					Thunderbolt.bolt(level, at.add(0, 0.4, 0), sp.position().add(0, 1, 0), 0.3f, 0, 1);
					level.playSound(null, at.x, at.y, at.z, AuraSounds.CHAIN_HIT.value(), SoundSource.PLAYERS, 0.9f, 0.5f);
					sp.displayClientMessage(Component.literal("It won't budge.").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
				}
			} else if (now % 40 == 0 && !AuraCommand.isWorthy(sp)) {
				// a low hum at the unworthy
				level.playSound(null, at.x, at.y, at.z, AuraSounds.BEACON_AMBIENT.value(), SoundSource.PLAYERS, 0.4f, 0.5f);
				AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.4, at.z, 4, 0.2, 0.3, 0.2, 0.1);
				if (speak(sp.getUUID(), now, 200)) sp.displayClientMessage(Component.literal("It hums.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
			}
		}
	}

	/**
	 * A free hand or bag slot to lift it into. Without one it stays resting (lifting it would only drop it again at their
	 * feet, where it stands up and is lifted again, in a loop).
	 */
	private static boolean roomFor(ServerPlayer p, long now) {
		var inv = p.getInventory();
		if (inv.getSelected().isEmpty() || inv.getFreeSlot() >= 0) return true;
		if (speak(p.getUUID(), now, 60)) p.displayClientMessage(Component.literal("Your hands are full.").withStyle(ChatFormatting.GRAY), true);
		return false;
	}

	private static boolean speak(UUID id, long now, int gap) {
		Long next = QUIET.get(id);
		if (next != null && now < next) return false;
		QUIET.put(id, now + gap);
		return true;
	}

	// ---------------------------------------------------------------
	// Summon
	// ---------------------------------------------------------------

	/**
	 * The Summon key went down. True if Mjölnir took it (Thunder, worthy, a bonded hammer): sneaking lets it go (Unleash),
	 * else it's called. The datapack score is set either way (NetworkHandler).
	 */
	public static boolean onSummonKey(ServerPlayer player) {
		if (!AuraConfig.MJOLNIR_SUMMON_ENABLED || player.getServer() == null) return false;
		AuraPlayerData d = data(player.getServer(), player.getUUID());
		if (d.aura != AuraType.THUNDER || d.mjolnirId == null || !AuraCommand.isWorthy(player)) return false;
		if (player.isShiftKeyDown() && AuraConfig.MJOLNIR_UNLEASH_ENABLED) {
			Mjolnir.unleash(player);
			return true;
		}
		summon(player, d);
		return true;
	}

	/** Calls the hammer to the player's hand. */
	static void summon(ServerPlayer player, AuraPlayerData d) {
		MinecraftServer server = player.getServer();
		long now = server.getTickCount();
		// in the air already (thrown, steered, unleashed): it comes home now
		if (Mjolnir.recall(player)) return;
		if (Mjolnir.holding(player) && isCurrent(server, player.getMainHandItem())) {
			player.displayClientMessage(Component.literal("It's already in your hand.").withStyle(ChatFormatting.GRAY), true);
			return;
		}
		Long ready = READY.get(player.getUUID());
		if (ready != null && now < ready && !AuraAbilities.cooldownsDisabled(player)) {
			player.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT, "Mjölnir is on its way back (%.1fs)", (ready - now) / 20.0)).withStyle(ChatFormatting.GRAY), true);
			return;
		}
		READY.put(player.getUUID(), now + Math.max(0, AuraConfig.MJOLNIR_SUMMON_COOLDOWN_TICKS));

		// somewhere in your own bags: into the hand
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (i != inv.selected && s.is(AuraPoints.MJOLNIR_ITEM.get()) && isCurrent(server, s)) {
				ItemStack hand = inv.getItem(inv.selected);
				inv.setItem(inv.selected, s);
				inv.setItem(i, hand);
				player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), AuraSounds.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
				return;
			}
		}

		// resting somewhere loaded
		for (Display.ItemDisplay r : new ArrayList<>(RESTS.values())) {
			Bond b = bond(stackOf(r));
			if (r.isRemoved() || b == null || !b.owner().equals(player.getUUID()) || !current(server, b)) continue;
			ItemStack stack = restamp(player, d, stackOf(r).copy());
			Vec3 from = r.position();
			ServerLevel level = (ServerLevel) r.level();
			RESTS.remove(r.getUUID());
			r.discard();
			fly(player, level, from, stack, true);
			return;
		}

		// in someone else's hands: it tears loose and smacks them on the way
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			if (other == player) continue;
			var oinv = other.getInventory();
			for (int i = 0; i < oinv.getContainerSize(); i++) {
				ItemStack s = oinv.getItem(i);
				if (!s.is(AuraPoints.MJOLNIR_ITEM.get()) || !isCurrent(server, s) || !player.getUUID().equals(bond(s).owner())) continue;
				ItemStack stack = restamp(player, d, s.copy());
				oinv.setItem(i, ItemStack.EMPTY);
				Thunderbolt.zap(player, other, AuraConfig.MJOLNIR_RETURN_DAMAGE);
				other.displayClientMessage(Component.literal("It tears out of your hands.").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
				fly(player, other.serverLevel(), Thunderbolt.hand(other, false), stack, true);
				return;
			}
		}

		// nowhere loaded: a new copy answers (the old one is dead from now on), from the direction it was last seen
		ItemStack stack = restamp(player, d, new ItemStack(AuraPoints.MJOLNIR_ITEM.get()));
		boolean sameDim = d.mjolnirKind != KIND_UNKNOWN && player.level().dimension().location().toString().equals(d.mjolnirDim);
		boolean otherDim = d.mjolnirKind != KIND_UNKNOWN && !sameDim;
		if (otherDim && AuraConfig.MJOLNIR_SUMMON_CROSS_DIM) {
			fromSky(player, stack);
			return;
		}
		Vec3 dir;
		if (sameDim) {
			BlockPos last = BlockPos.of(d.mjolnirPos);
			dir = Vec3.atCenterOf(last).subtract(player.position()).multiply(1, 0, 1);
		} else {
			double a = player.getRandom().nextDouble() * Math.PI * 2;
			dir = new Vec3(Math.cos(a), 0, Math.sin(a));
		}
		dir = dir.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : dir.normalize();
		Vec3 from = player.position().add(dir.scale(Math.max(8, AuraConfig.MJOLNIR_SUMMON_APPEAR_DIST))).add(0, 14, 0);
		ServerLevel level = player.serverLevel();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), AuraSounds.LIGHTNING_BOLT_THUNDER.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
		player.displayClientMessage(Component.literal("Mjölnir answers from afar.").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC), true);
		fly(player, level, from, stack, false);
	}

	private static boolean isCurrent(MinecraftServer server, ItemStack stack) {
		Bond b = bond(stack);
		return b != null && current(server, b);
	}

	/** One more generation: this stack is the hammer now, every other copy dies when it next ticks. */
	private static ItemStack restamp(ServerPlayer owner, AuraPlayerData d, ItemStack stack) {
		d.mjolnirGen++;
		stamp(stack, owner.getUUID(), d.mjolnirId, d.mjolnirGen);
		d.mjolnirKind = KIND_AIR;
		AuraState.get(owner.getServer()).markDirty();
		return stack;
	}

	/** Off it goes toward its owner: from a rest or someone's hand it tears loose first (half a second), else it just comes. */
	private static void fly(ServerPlayer owner, ServerLevel level, Vec3 from, ItemStack stack, boolean ripFree) {
		if (level != owner.serverLevel()) {
			fromSky(owner, stack);
			return;
		}
		double dist = from.distanceTo(owner.position());
		if (AuraConfig.MJOLNIR_SUMMON_RANGE > 0 && dist > AuraConfig.MJOLNIR_SUMMON_RANGE) {
			owner.displayClientMessage(Component.literal("Too far for it to hear you.").withStyle(ChatFormatting.GRAY), true);
			rest(level, BlockPos.containing(from), stack);
			return;
		}
		if (ripFree) {
			level.playSound(null, from.x, from.y, from.z, AuraSounds.WARDEN_DIG.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
			level.playSound(null, from.x, from.y, from.z, AuraSounds.CHAIN_BREAK.value(), SoundSource.PLAYERS, 1.0f, 0.7f);
		}
		// close by it just hops up into the hand
		Mjolnir.flyHome(owner, stack, from, ripFree && dist > 4 ? 10 : 0, dist <= 4);
	}

	/** Another dimension: a bolt beside you a moment later, and the hammer drops out of it into your hand. */
	private static void fromSky(ServerPlayer owner, ItemStack stack) {
		owner.displayClientMessage(Component.literal("The sky answers...").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC), true);
		AuraFx.later(owner.getServer(), 30, () -> {
			if (owner.isRemoved() || !owner.isAlive()) {
				restNearDeath(owner, stack);
				return;
			}
			ServerLevel level = owner.serverLevel();
			Vec3 at = owner.position().add(owner.getLookAngle().multiply(1.5, 0, 1.5));
			LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
			if (bolt != null) {
				bolt.moveTo(at.x, at.y, at.z);
				bolt.setVisualOnly(true);
				level.addFreshEntity(bolt);
			}
			Mjolnir.giveBack(owner, stack, owner.getInventory().selected);
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), AuraSounds.ANVIL_LAND.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), AuraSounds.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.7f);
		});
	}

	// ---------------------------------------------------------------
	// Death: it stands up next to where its owner fell
	// ---------------------------------------------------------------

	/**
	 * LivingDrops: the owner's own hammer leaves the drops (so a grave mod never swallows it) and stands up about
	 * {@link #DEATH_REST_DIST} blocks from the death point.
	 */
	public static void onDrops(ServerPlayer player, java.util.Collection<ItemEntity> drops) {
		for (Iterator<ItemEntity> it = drops.iterator(); it.hasNext(); ) {
			ItemEntity item = it.next();
			ItemStack s = item.getItem();
			if (!s.is(AuraPoints.MJOLNIR_ITEM.get())) continue;
			Bond b = bond(s);
			if (b != null && !b.owner().equals(player.getUUID())) continue; // someone else's: it drops and stands up
			restNearDeath(player, s.copy());
			it.remove();
		}
	}

	static final int DEATH_REST_DIST = 3;
	/** Spots around the death point, about 3 blocks out: the four sides first, then the corners. */
	private static final int[][] AROUND = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, 2}, {2, -2}, {-2, -2}};

	/**
	 * Its owner died: the hammer stands up a few blocks from where they fell. Where nothing near can take it (the void,
	 * sealed in rock) it waits for the respawn as before.
	 */
	static void restNearDeath(ServerPlayer owner, ItemStack stack) {
		BlockPos spot = deathSpot(owner.serverLevel(), owner.blockPosition());
		if (spot == null) {
			keep(owner, stack);
			return;
		}
		rest(owner.serverLevel(), spot, stack);
	}

	/** A free spot about 3 blocks from {@code death} with ground under it (within the 8 blocks {@link #rest} falls), or null. */
	public static BlockPos deathSpot(ServerLevel level, BlockPos death) {
		if (death.getY() <= level.getMinBuildHeight() || death.getY() >= level.getMaxBuildHeight()) return null;
		for (int dy : new int[]{0, 1, -1, 2}) {
			for (int[] o : AROUND) {
				BlockPos at = death.offset(o[0], dy, o[1]);
				if (open(level, at) && open(level, at.above()) && ground(level, at) != null) return at;
			}
		}
		return null;
	}

	/** Nothing to collide with and no lava. */
	private static boolean open(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && !level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA);
	}

	/** Where {@link #rest} would put it down from {@code at}: the first spot with a solid block under it within 8, or null. */
	private static BlockPos ground(ServerLevel level, BlockPos at) {
		for (int i = 0; i <= 8 && at.getY() > level.getMinBuildHeight(); i++, at = at.below()) {
			if (!level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) return level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA) ? null : at;
		}
		return null;
	}

	/** Kept for the respawn in the saved player data (a restart before the respawn must not lose it). */
	static void keep(ServerPlayer owner, ItemStack stack) {
		AuraPlayerData d = data(owner.getServer(), owner.getUUID());
		if (d.mjolnirKept == null) d.mjolnirKept = new net.minecraft.nbt.ListTag();
		d.mjolnirKept.add(stack.save(owner.registryAccess()));
		AuraState.get(owner.getServer()).markDirty();
	}

	/** Respawned, or logged in alive (they left while it was on its way): the kept hammers come back. */
	public static void onRespawn(ServerPlayer player) {
		if (!player.isAlive()) return;
		AuraPlayerData d = data(player.getServer(), player.getUUID());
		if (d.mjolnirKept == null) return;
		net.minecraft.nbt.ListTag kept = d.mjolnirKept;
		d.mjolnirKept = null;
		AuraState.get(player.getServer()).markDirty();
		for (int i = 0; i < kept.size(); i++) {
			ItemStack.parse(player.registryAccess(), kept.getCompound(i)).ifPresent(s -> Mjolnir.giveBack(player, s, player.getInventory().selected));
		}
	}

	public static void onLogout(ServerPlayer player) {
		UNWORTHY.remove(player.getUUID());
	}

	/** Server stopping: resting hammers stay in the world (saved with their display), the rest is memory. */
	public static void clearAll() {
		RESTS.clear();
		FALLING.clear();
		READY.clear();
		UNWORTHY.clear();
		QUIET.clear();
	}

	/** DEV: is this stack its owner's current hammer? */
	public static boolean devCurrent(MinecraftServer server, ItemStack stack) {
		return isCurrent(server, stack);
	}

	/** DEV: the summon as the key would do it, without the Thunder/worthy gate (null data = the player's own). */
	public static void devSummon(ServerPlayer player) {
		summon(player, data(player.getServer(), player.getUUID()));
	}

	/** DEV: keep a hammer for the respawn, as a death with nowhere to stand does. */
	public static void devKeep(ServerPlayer owner, ItemStack stack) {
		keep(owner, stack);
	}

	/** DEV: hammers kept for this player's respawn. */
	public static int devKept(MinecraftServer server, UUID id) {
		net.minecraft.nbt.ListTag k = data(server, id).mjolnirKept;
		return k == null ? 0 : k.size();
	}

	/** DEV: the resting hammer standing on this block, or null. */
	public static Display.ItemDisplay devRestAt(BlockPos pos) {
		for (Display.ItemDisplay d : RESTS.values()) if (!d.isRemoved() && d.blockPosition().equals(pos)) return d;
		return null;
	}

	/** DEV: how many resting hammers are loaded. */
	public static int restCount() {
		RESTS.values().removeIf(Entity::isRemoved);
		return RESTS.size();
	}
}
