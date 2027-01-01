package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Thrown trinkets and the mobs that go and look. No entity: the whole way is worked out when it leaves the hand, the clients
 * draw it from that ({@code gobtoss}), and only this side knows who hears it land.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class GoblinToss {
	private GoblinToss() {
	}

	private record Flight(ServerPlayer by, ServerLevel level, GoblinTrinket what, Vec3 end, long lands) {
	}

	private record Look(Mob mob, Vec3 at, UUID by, long until) {
	}

	private static final List<Flight> FLYING = new ArrayList<>();
	private static final Map<UUID, Look> LOOKING = new HashMap<>();

	// ---- the way

	/** One point per tick, from the hand to where it lies. */
	private static List<Vec3> path(ServerPlayer p) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), at = eye.add(look.scale(0.5)).add(0, -0.25, 0);
		ClipContext.Fluid water = p.isEyeInFluid(FluidTags.WATER) ? ClipContext.Fluid.NONE : ClipContext.Fluid.ANY;
		if (p.level().clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) at = eye;
		Vec3 v = look.scale(Math.max(0.1f, AuraConfig.GOBLIN_TOSS_SPEED)).add(0, 0.2, 0);
		List<Vec3> way = new ArrayList<>();
		way.add(at);
		for (int i = 0; i < 60; i++) {
			BlockHitResult hit = p.level().clip(new ClipContext(at, at.add(v), ClipContext.Block.COLLIDER, water, p));
			if (hit.getType() == HitResult.Type.MISS) at = at.add(v);
			else if (hit.isInside() || hit.getDirection().getStepY() > 0) {
				way.add(hit.getLocation());
				break;
			} else {
				// off a wall or a ceiling
				Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
				at = hit.getLocation().add(n.scale(0.12));
				v = v.subtract(n.scale(v.dot(n) * 1.4)).scale(0.5);
			}
			way.add(at);
			v = v.scale(0.97).add(0, -0.06, 0);
		}
		return way;
	}

	static void go(ServerPlayer p, GoblinTrinket what) {
		List<Vec3> way = path(p);
		Vec3 from = way.get(0), end = way.get(way.size() - 1);
		FLYING.add(new Flight(p, p.serverLevel(), what, end, p.server.getTickCount() + way.size() - 1));
		// offsets in 1/256 of a block
		int[] steps = new int[way.size() * 3];
		for (int i = 0; i < way.size(); i++) {
			Vec3 d = way.get(i).subtract(from);
			steps[i * 3] = (int) Math.round(d.x * 256);
			steps[i * 3 + 1] = (int) Math.round(d.y * 256);
			steps[i * 3 + 2] = (int) Math.round(d.z * 256);
		}
		CompoundTag t = new CompoundTag();
		t.putInt("by", p.getId());
		t.putInt("k", what.ordinal());
		t.putDouble("x", from.x);
		t.putDouble("y", from.y);
		t.putDouble("z", from.z);
		t.putIntArray("w", steps);
		t.putInt("t", AuraConfig.GOBLIN_TOSS_LOOK_TICKS);
		t.putInt("rest", AuraConfig.GOBLIN_TOSS_REST_TICKS);
		Net.sendTracking(p, "gobtoss", t);
		p.serverLevel().playSound(null, from.x, from.y, from.z, SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6f, 0.8f);
		p.serverLevel().playSound(null, from.x, from.y, from.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
	}

	private static void land(Flight f) {
		Vec3 a = f.end;
		switch (f.what) {
			case DUCK, EGG, FISH -> {
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 1, 1.9f);
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 0.7f, 2);
			}
			case BELL, CROWN, SPOON, CLOCK, KEY -> {
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.CHAIN_FALL, SoundSource.PLAYERS, 1, 1.6f);
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1, 1.5f);
			}
			default -> {
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.WOOD_FALL, SoundSource.PLAYERS, 1, 1.5f);
				f.level.playSound(null, a.x, a.y, a.z, SoundEvents.NOTE_BLOCK_XYLOPHONE.value(), SoundSource.PLAYERS, 0.8f, 1.5f);
			}
		}
		Aura.particles(f.level, ParticleTypes.NOTE, a.x, a.y + 0.6, a.z, 3, 0.3, 0.2, 0.3, 1);
		double r = Math.max(0, AuraConfig.GOBLIN_TOSS_RADIUS);
		long until = f.lands + Math.max(1, AuraConfig.GOBLIN_TOSS_LOOK_TICKS);
		for (Mob m : f.level.getEntitiesOfClass(Mob.class, new AABB(a, a).inflate(r), m -> m.isAlive() && m.position().distanceToSqr(a) <= r * r && Goblin.wild(f.by, m))) {
			LOOKING.put(m.getUUID(), new Look(m, a, f.by.getUUID(), until));
			forget(m);
			Aura.particles(f.level, ParticleTypes.NOTE, m.getX(), m.getY() + m.getBbHeight() + 0.4, m.getZ(), 1, 0, 0, 0, 1);
		}
	}

	// ---- looking at it

	private static void forget(Mob m) {
		m.setTarget(null);
		m.setAggressive(false);
		m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
	}

	/** False = over. */
	private static boolean look(Look l, long now) {
		Mob m = l.mob;
		if (now >= l.until || !m.isAlive() || m.isRemoved()) return false;
		if (m.getTarget() != null) forget(m);
		if (MovesApi.impl.staggered(m) || MovesApi.impl.held(m)) return true;
		if (m.position().distanceToSqr(l.at) > 2.2 * 2.2) {
			if ((now + m.getId()) % 5 == 0) {
				m.getNavigation().moveTo(l.at.x, l.at.y, l.at.z, 1);
				// piglins and the like walk by their memories
				m.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(l.at, 1, 1));
				m.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(BlockPos.containing(l.at)));
			}
		} else m.getNavigation().stop();
		m.getLookControl().setLookAt(l.at.x, l.at.y + 0.2, l.at.z, 30, 30);
		return true;
	}

	static boolean looking(Mob m) {
		return LOOKING.containsKey(m.getUUID());
	}

	/** This goblin's class is over: nothing more lands, nobody looks any more. */
	static void end(ServerPlayer p) {
		LOOKING.values().removeIf(l -> l.by.equals(p.getUUID()));
		if (!FLYING.removeIf(f -> f.by == p) || p.hasDisconnected()) return;
		CompoundTag t = new CompoundTag();
		t.putInt("by", p.getId());
		t.putBoolean("over", true);
		Net.sendTracking(p, "gobtoss", t);
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (FLYING.isEmpty() && LOOKING.isEmpty()) return;
		long now = event.getServer().getTickCount();
		for (Flight f : List.copyOf(FLYING)) {
			if (now < f.lands) continue;
			FLYING.remove(f);
			land(f);
		}
		LOOKING.values().removeIf(l -> !look(l, now));
	}

	/** Nobody else is interesting meanwhile. */
	@SubscribeEvent
	public static void onTarget(LivingChangeTargetEvent event) {
		if (event.getNewAboutToBeSetTarget() != null && LOOKING.containsKey(event.getEntity().getUUID())) event.setCanceled(true);
	}

	/** Hit by somebody: awake, before it looks for who it was. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onHurt(LivingIncomingDamageEvent event) {
		if (!LOOKING.isEmpty() && event.getSource().getEntity() != null) LOOKING.remove(event.getEntity().getUUID());
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		FLYING.clear();
		LOOKING.clear();
	}
}
