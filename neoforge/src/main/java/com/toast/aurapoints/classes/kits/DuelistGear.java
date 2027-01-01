package com.toast.aurapoints.classes.kits;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What counts as a duelist's sword, and whether there is a free way to somebody. Both sides ask the same. */
public final class DuelistGear {
	private DuelistGear() {
	}

	/** How near a dash ends: this far from the edge of whoever it is for. */
	public static final double STOP = 1.3;

	private static final Map<Class<?>, Boolean> OWN = new ConcurrentHashMap<>();

	/** Does this kind of item do something of its own on a right click (a shield, a bow, somebody's magic sword)? */
	private static boolean ownUse(Item item) {
		return OWN.computeIfAbsent(item.getClass(), c -> {
			for (Class<?> k = c; k != null && k != Item.class; k = k.getSuperclass()) {
				try {
					k.getDeclaredMethod("use", Level.class, Player.class, InteractionHand.class);
					return true;
				} catch (NoSuchMethodException ignored) {
					// not here
				} catch (LinkageError | RuntimeException e) {
					return true;
				}
			}
			return false;
		});
	}

	/** Would a right click into the air use this item? Then the click is its own. */
	public static boolean acts(Player p, ItemStack s) {
		if (s.isEmpty()) return false;
		var food = s.getFoodProperties(p);
		return food != null && p.canEat(food.canAlwaysEat()) || ownUse(s.getItem());
	}

	/** A sword without a right click of its own. Aura Points' weapons have their own clicks and keys: never ours. */
	public static boolean sword(ItemStack s) {
		return !s.isEmpty() && (s.getItem() instanceof SwordItem || s.is(ItemTags.SWORDS))
				&& !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("aurapoints") && !ownUse(s.getItem());
	}

	/** Somebody to fight: hostile, angry right now, or another player. Cows, villagers and pets get plain clicks only. */
	public static boolean foe(Player p, Entity e) {
		if (e == p || !(e instanceof LivingEntity) || !e.isAlive() || e.isSpectator() || e instanceof TamableAnimal t && t.isTame()) return false;
		return e instanceof Player || e instanceof Enemy || e instanceof Mob m && m.isAggressive();
	}

	/** Blocks between {@code p} and the place where a dash at {@code e} ends (0 = already there). */
	public static double gap(Player p, Entity e) {
		return Math.max(0, e.position().subtract(p.position()).horizontalDistance() - e.getBbWidth() / 2 - STOP);
	}

	/** Is the ground between free, flat enough and really there? No walls, no edges, no water, no lava. */
	public static boolean clear(Player p, Entity e) {
		double gap = gap(p, e);
		return gap <= 0 || clear(p, e.position().subtract(p.position()).multiply(1, 0, 1).normalize(), gap);
	}

	public static boolean clear(Player p, Vec3 dir, double far) {
		double up = 0;
		int n = Mth.ceil(far / 0.3);
		for (int i = 1; i <= n; i++) {
			up = foot(p, dir.x * far * i / n, dir.z * far * i / n, up);
			if (Double.isNaN(up)) return false;
		}
		return true;
	}

	/** One step of a dash: may they stand so far from here, coming from a place that is {@code up} higher? How high that one is, NaN = no. */
	private static double foot(Player p, double x, double z, double up) {
		Level l = p.level();
		AABB at = p.getBoundingBox().deflate(0.02, 0, 0.02).move(x, up + 0.01, z);
		if (!l.noBlockCollision(p, at)) {
			// a slab or a stair is no wall
			at = at.move(0, p.maxUpStep(), 0);
			up += p.maxUpStep();
			if (!l.noBlockCollision(p, at)) return Double.NaN;
		}
		// down to the ground, one low step at most
		int down = 0;
		while (l.noBlockCollision(p, at.move(0, -0.1, 0))) {
			at = at.move(0, -0.1, 0);
			up -= 0.1;
			if (++down > 6) return Double.NaN;
		}
		BlockPos feet = BlockPos.containing(at.getCenter().x, at.minY + 0.05, at.getCenter().z);
		return l.getFluidState(feet).isEmpty() && l.getFluidState(feet.below()).isEmpty() ? up : Double.NaN;
	}

	// ---- the other two ripostes

	/** Really in the air: a jump or a fall, not swimming, climbing or flying. */
	public static boolean air(Player p) {
		return !p.onGround() && !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.getAbilities().flying && !p.isFallFlying() && !p.isPassenger()
				&& p.level().noBlockCollision(p, p.getBoundingBox().move(0, -0.2, 0));
	}

	/** To the left of where they look; {@code side} -1 = to the right. */
	public static Vec3 left(Player p, int side) {
		return Vec3.directionFromRotation(0, p.getYRot() - 90).scale(side);
	}

	/**
	 * The way past somebody, round their left side as seen from here (1) or the right one (-1), to a place behind them.
	 * Points on the ground, measured from the enemy (they may still slide). Null = no room: every step is checked, and a bit beyond the last one.
	 */
	@Nullable
	public static Vec3[] pass(Player p, Entity e, int side) {
		if (!p.onGround() || p.isInWater() || p.isPassenger() || e.getBbWidth() > 2.5 || Math.abs(e.getY() - p.getY()) > 1.2) return null;
		Vec3 from = p.position().subtract(e.position()).multiply(1, 0, 1);
		double far = from.length(), beside = e.getBbWidth() / 2 + p.getBbWidth() / 2 + 0.2, behind = e.getBbWidth() / 2 + 1.1, up = 0;
		if (far < 0.3 || far > 8) return null;
		Vec3 on = from.scale(-1 / far), out = new Vec3(on.z, 0, -on.x).scale(side), last = from;
		int n = 20;
		Vec3[] way = new Vec3[n];
		for (int i = 1; i <= n + 1; i++) {
			// two quarters of an ellipse, then half a block straight on: nobody slides over an edge at the end
			double a = Math.PI * Math.min(i, n) / n;
			Vec3 at = on.scale(-Math.cos(a) * (a < Math.PI / 2 ? far : behind) + (i > n ? 0.5 : 0)).add(out.scale(Math.sin(a) * beside));
			int parts = Math.max(1, Mth.ceil(at.distanceTo(last) / 0.25));
			for (int k = 1; k <= parts; k++) {
				Vec3 step = last.lerp(at, k / (double) parts).subtract(from);
				up = foot(p, step.x, step.z, up);
				if (Double.isNaN(up) || nasty(p, step.x, up, step.z)) return null;
			}
			if (i <= n) way[i - 1] = at;
			last = at;
		}
		return way;
	}

	/** Nothing to be led through: fire, thorns, webs. */
	private static boolean nasty(Player p, double x, double up, double z) {
		BlockState s = p.level().getBlockState(BlockPos.containing(p.getX() + x, p.getY() + up + 0.1, p.getZ() + z));
		return s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.COBWEB);
	}

	/** May somebody in the air be pulled so far that way: nothing in between, and ground (no liquid) not far below? */
	public static boolean landing(Player p, Vec3 step) {
		AABB at = p.getBoundingBox().deflate(0.02, 0, 0.02).move(step.x, 0, step.z);
		Level l = p.level();
		if (!l.noBlockCollision(p, at)) return false;
		for (int i = 0; i < 8; i++) {
			at = at.move(0, -0.5, 0);
			if (!l.getFluidState(BlockPos.containing(at.getCenter().x, at.minY, at.getCenter().z)).isEmpty()) return false;
			if (!l.noBlockCollision(p, at)) return true;
		}
		return false;
	}
}
