package com.toast.aurapoints.classes.kits;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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
		Level l = p.level();
		AABB box = p.getBoundingBox().deflate(0.02, 0, 0.02);
		double up = 0;
		int n = Mth.ceil(far / 0.3);
		for (int i = 1; i <= n; i++) {
			AABB at = box.move(dir.x * far * i / n, up + 0.01, dir.z * far * i / n);
			if (!l.noBlockCollision(p, at)) {
				// a slab or a stair is no wall
				at = at.move(0, p.maxUpStep(), 0);
				up += p.maxUpStep();
				if (!l.noBlockCollision(p, at)) return false;
			}
			// down to the ground, one low step at most
			int down = 0;
			while (l.noBlockCollision(p, at.move(0, -0.1, 0))) {
				at = at.move(0, -0.1, 0);
				up -= 0.1;
				if (++down > 6) return false;
			}
			BlockPos feet = BlockPos.containing(at.getCenter().x, at.minY + 0.05, at.getCenter().z);
			if (!l.getFluidState(feet).isEmpty() || !l.getFluidState(feet.below()).isEmpty()) return false;
		}
		return true;
	}
}
