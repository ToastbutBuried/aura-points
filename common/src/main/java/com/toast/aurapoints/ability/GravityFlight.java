package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * Re-entry, Gravity's Ultimate: you are gone into the sky, steer a shadow over the ground and come down on it as a meteor. The player stays where they left,
 * unseen (as a cloaked Shadow player, ability/ShadowCloak) and untouchable (Gravity.gone), until the hit; then they stand where it hit, or, with no room
 * there, where they began. Where the camera hangs is the client's own business; the shadow is only ever where that camera height can see straight down.
 */
final class GravityFlight {

	private GravityFlight() {
	}

	static final int UP_TICKS = 10;

	static final class Flight {
		Vec3 start, spot, told;
		double height, dx, dz;
		boolean moved, drop, unseen;
		int t, lock = -1;
	}

	static boolean start(ServerPlayer p, long now) {
		if (Gravity.gone(p)) return false;
		if (p.isPassenger()) return Spirit.no(p, "Get off first.");
		ServerLevel level = p.serverLevel();
		Flight f = new Flight();
		f.start = p.position();
		f.height = height(p);
		f.spot = below(p, f, f.start.x, f.start.z);
		if (f.spot == null) return Spirit.no(p, "No ground below you.");
		Gravity.State s = Gravity.state(p);
		Gravity.endMoves(p, s);
		p.stopFallFlying();
		p.stopUsingItem();
		p.setDeltaMovement(Vec3.ZERO);
		p.hurtMarked = true;
		s.flight = f;
		f.unseen = p.hasEffect(MobEffects.INVISIBILITY);
		vanish(p, f);
		Gravity.floats(p, s);
		Gravity.own(p, "range," + Spirit.num(Math.max(0, AuraConfig.GRAVITY_REENTRY_RANGE)));
		Gravity.tell(p, "up," + Gravity.xyz(f.start) + "," + UP_TICKS);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.RE_ENTRY));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ " + Ability.RE_ENTRY.displayName + " ✦").withStyle(x -> x.withColor(AuraType.GRAVITY.rgb).withBold(true)), 3, 26, 8);
		Gravity.sound(level, f.start, AuraSounds.GRAVITY_LEAVE.value(), 2f, 1f);
		AuraAbilities.markUsed(p, Ability.RE_ENTRY, now);
		return true;
	}

	/** As a potion, so that it ends by itself if anything goes wrong. */
	private static void vanish(ServerPlayer p, Flight f) {
		if (!f.unseen) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
	}

	/** How high up the look down starts: the full height, or right below the ceiling. */
	private static double height(ServerPlayer p) {
		Vec3 low = p.position().add(0, p.getBbHeight() * 0.9, 0), high = p.position().add(0, Math.max(4, AuraConfig.GRAVITY_REENTRY_HEIGHT), 0);
		HitResult hit = Gravity.clip(p, low, high);
		return hit.getType() == HitResult.Type.MISS ? high.y : Math.max(low.y, hit.getLocation().y - 0.3);
	}

	/** The ground (or water) under the camera at x, z; null: none, lava, or out of sight behind a wall. */
	private static Vec3 below(ServerPlayer p, Flight f, double x, double z) {
		ServerLevel level = p.serverLevel();
		if (!level.isLoaded(BlockPos.containing(x, f.height, z)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(x, f.height, z))) return null;
		Vec3 top = new Vec3(x, f.height, z);
		if (f.spot != null && Gravity.clip(p, new Vec3(f.spot.x, f.height, f.spot.z), top).getType() != HitResult.Type.MISS) return null;
		var hit = level.clip(new ClipContext(top, new Vec3(x, f.height - Math.max(4, AuraConfig.GRAVITY_REENTRY_HEIGHT) - 40, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		if (hit.getType() == HitResult.Type.MISS || hit.isInside() || level.getFluidState(BlockPos.containing(hit.getLocation().add(0, -0.1, 0))).is(FluidTags.LAVA)) return null;
		return hit.getLocation();
	}

	static void aim(Flight f, double dx, double dz) {
		if (f.lock >= 0) return;
		double far = Math.sqrt(dx * dx + dz * dz), most = Math.max(0, AuraConfig.GRAVITY_REENTRY_RANGE);
		if (far > most) {
			dx *= most / far;
			dz *= most / far;
		}
		f.dx = dx;
		f.dz = dz;
		f.moved = true;
	}

	static void tick(ServerPlayer p, Gravity.State s, long now) {
		Flight f = s.flight;
		f.t++;
		p.fallDistance = 0;
		p.invulnerableTime = 0;
		p.setAirSupply(p.getMaxAirSupply());
		if (p.isPassenger()) p.stopRiding();
		// somebody teleported them (a match is over, /tp): it ends where they are now
		if (p.position().distanceTo(f.start) > 10) {
			end(p, s);
			return;
		}
		Gravity.hold(p, f.start, f.t);
		if (f.t % 10 == 0) vanish(p, f);
		if (f.lock < 0) {
			steer(p, f);
			int left = Math.max(20, AuraConfig.GRAVITY_REENTRY_STEER_TICKS) - (f.t - UP_TICKS);
			if (f.t >= UP_TICKS && (f.drop || left <= 0)) {
				f.lock = Math.max(5, AuraConfig.GRAVITY_REENTRY_LOCK_TICKS);
				Gravity.tell(p, s.level, f.spot, "fall," + Gravity.xyz(f.spot) + "," + f.lock + "," + Spirit.num(AuraConfig.GRAVITY_REENTRY_RADIUS));
				return;
			}
			if (f.t >= UP_TICKS && (f.t - UP_TICKS) % 2 == 0 && (!f.spot.equals(f.told) || f.t % 10 == 0)) {
				f.told = f.spot;
				Gravity.own(p, "aim," + Gravity.xyz(f.spot) + "," + left);
			}
			return;
		}
		if (--f.lock > 0) return;
		impact(p, s, f);
	}

	private static void steer(ServerPlayer p, Flight f) {
		if (!f.moved) return;
		f.moved = false;
		// in small steps: a wall of the room stops it where it is
		double x = f.start.x + f.dx, z = f.start.z + f.dz, dx = x - f.spot.x, dz = z - f.spot.z;
		int n = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dz * dz)));
		double fromX = f.spot.x, fromZ = f.spot.z;
		for (int i = 1; i <= n; i++) {
			double tx = fromX + dx * i / n, tz = fromZ + dz * i / n;
			// nobody lands outside their ring, or in somebody else's
			if (!Flash.sameGround(p, new Vec3(tx, f.start.y, tz)) || Arena.in(p) && !inside(p, tx, tz)) return;
			Vec3 to = below(p, f, tx, tz);
			if (to == null) return;
			f.spot = to;
		}
	}

	/** In the duel ring: with a block to spare to its wall. */
	private static boolean inside(ServerPlayer p, double x, double z) {
		double dx = x - 0.5, dz = z - Arena.RING_Z - 0.5, sx = p.getX() - 0.5, sz = p.getZ() - Arena.RING_Z - 0.5;
		if (sx * sx + sz * sz > Arena.RING_R * Arena.RING_R) return true;
		return dx * dx + dz * dz <= (Arena.RING_R - 1) * (Arena.RING_R - 1);
	}

	private static void impact(ServerPlayer p, Gravity.State s, Flight f) {
		double r = Math.max(0.5, AuraConfig.GRAVITY_REENTRY_RADIUS);
		Vec3 at = f.spot;
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, r, r), e -> Handhelds.enemy(p, e))) {
			double far = e.position().subtract(at).horizontalDistance();
			if (far > r) continue;
			Gravity.burst(p, e, (float) Mth.lerp(far / r, AuraConfig.GRAVITY_REENTRY_DAMAGE, AuraConfig.GRAVITY_REENTRY_EDGE_DAMAGE), at);
			Gravity.push(e, Gravity.flat(e.position().subtract(at)).scale(1.0).add(0, 0.5, 0));
		}
		Gravity.tell(p, s.level, at, "impact," + Gravity.xyz(at) + "," + Spirit.num(r));
		ImpactFeel.frame(p, at, 32, AuraType.GRAVITY.rgb, 0);
		Gravity.sound(s.level, at, AuraSounds.GRAVITY_IMPACT.value(), 3f, 1f);
		Gravity.place(p, stand(p, at, f.start));
		end(p, s);
	}

	/** Where they can stand at the spot, or as near as it gets; else where they began. */
	private static Vec3 stand(ServerPlayer p, Vec3 at, Vec3 start) {
		Vec3 up = at.add(0, 0.01, 0);
		if (Flash.fits(p, up)) return up;
		var dims = p.getDimensions(p.getPose());
		Vec3 mid = up.add(0, dims.height() / 2.0, 0);
		return p.serverLevel().findFreePosition(p, Shapes.create(AABB.ofSize(mid, 4, 3, 4)), mid, dims.width(), dims.height(), dims.width())
				.map(v -> v.add(0, -dims.height() / 2.0, 0)).filter(v -> Flash.fits(p, v) && Flash.sameGround(p, v)).orElse(start);
	}

	/** Seen again, wherever they are now. */
	static void end(ServerPlayer p, Gravity.State s) {
		Flight f = s.flight;
		s.flight = null;
		if (!f.unseen) p.removeEffect(MobEffects.INVISIBILITY);
		Gravity.floats(p, s);
		Gravity.tell(p, "over");
		if (p.isAlive()) Earth.safeFall(p);
	}
}
