package com.toast.aurapoints.classes.kits;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a body has its head, arms and legs, in shares of its hitbox and turned with its body. The server picks them once per
 * study ({@link #of}) and sends them; both sides use the same sums, so a marker is where the hit counts.
 */
public final class HunterSpots {
	private HunterSpots() {
	}

	public static final int HEAD = 0, ARMS = 1, LEGS = 2, ZONES = 3;

	/** x to the right and z ahead in widths, y in heights, r in blocks. */
	public record Point(int zone, float x, float y, float z, float r) {
	}

	/** Empty = nothing we know anything about: no guess. */
	public static List<Point> of(LivingEntity e) {
		List<Point> l = new ArrayList<>();
		float w = Math.max(0.05f, e.getBbWidth()), h = Math.max(0.05f, e.getBbHeight()), eye = Mth.clamp(e.getEyeHeight() / h, 0.2f, 0.94f);
		if (e instanceof Shulker) return l;
		boolean tall = h >= 1.7f * w, player = e instanceof Player;
		if (player && h < 1.2f) return l; // crawling, swimming, gliding
		if (h < 0.7f && w < 0.7f) {
			head(l, eye, 0.3f, 0.45f * Math.max(w, h));
			return l;
		}
		if (e instanceof Slime || e instanceof WaterAnimal || e instanceof Guardian) {
			head(l, eye, 0.4f, 0.32f * w);
			return l;
		}
		if (e instanceof Spider) {
			head(l, 0.55f, 0.45f, 0.24f * w);
			for (int s = -1; s <= 1; s += 2) l.add(new Point(LEGS, 0.42f * s, 0.32f, 0, r(0.2f * w)));
			return l;
		}
		boolean flies = e instanceof FlyingMob || e instanceof FlyingAnimal || e instanceof AmbientCreature || e instanceof Blaze || e instanceof Vex || e.isNoGravity()
				|| e instanceof Mob m && !(e instanceof Zombie) && !(m.getNavigation() instanceof GroundPathNavigation);
		// a model we know nothing about, even whether it stands on legs: only the eyes are sure to be in the head
		boolean strange = e instanceof GeoEntity;
		boolean arms = player || e instanceof Zombie || e instanceof AbstractSkeleton || e instanceof AbstractIllager || e instanceof AbstractPiglin || e instanceof EnderMan
				|| e instanceof IronGolem || e instanceof Giant || e instanceof Vex;
		if (tall || arms) {
			head(l, eye, 0.08f, 0.42f * w);
			if (arms) for (int s = -1; s <= 1; s += 2) l.add(new Point(ARMS, 0.48f * s, 0.62f, 0, r(0.31f * w)));
			if (!flies && !strange) l.add(new Point(LEGS, 0, 0.2f, 0, r(0.45f * w)));
			return l;
		}
		// on four legs: the head is at the front edge, the big ones carry it low
		boolean low = e instanceof Hoglin || e instanceof Zoglin || e instanceof Ravager;
		head(l, low ? 0.6f : Math.min(eye, 0.88f), 0.48f, 0.3f * w);
		if (!flies && !strange && h >= 0.7f)
			for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) l.add(new Point(LEGS, 0.32f * a, 0.2f, 0.32f * b, r(0.2f * w)));
		return l;
	}

	private static void head(List<Point> l, float y, float z, float r) {
		l.add(new Point(HEAD, 0, y, z, r(r)));
	}

	private static float r(float r) {
		return Mth.clamp(r, 0.17f, 0.9f);
	}

	// ---- in the world

	public static Vec3 at(Point p, Vec3 feet, float bodyYaw, float width, float height) {
		float a = bodyYaw * Mth.DEG_TO_RAD, s = Mth.sin(a), c = Mth.cos(a);
		double x = p.x * width, z = p.z * width;
		return feet.add(-c * x - s * z, p.y * height, -s * x + c * z);
	}

	/** On the side of the body that is turned to {@code eye}: a head cannot be hit through the back. */
	public static boolean near(Vec3 at, Vec3 eye, AABB box, float width) {
		if (box.contains(eye)) return true;
		Vec3 in = box.clip(eye, at.add(at.subtract(eye).normalize().scale(0.01))).orElse(at);
		return in.distanceTo(at) <= 0.55 * width + 0.1;
	}

	/** The spot this line goes through (or misses by less than {@code slack}), -1 = none. {@code gone}: a bit per broken zone. */
	public static int hit(List<Point> points, int gone, Vec3 feet, float bodyYaw, float width, float height, AABB box, Vec3 eye, Vec3 dir, double slack) {
		int best = -1;
		double bestMiss = slack;
		for (Point p : points) {
			if ((gone >> p.zone & 1) != 0) continue;
			Vec3 at = at(p, feet, bodyYaw, width, height);
			double miss = miss(at, eye, dir) - p.r;
			if (miss <= bestMiss && near(at, eye, box, width)) {
				bestMiss = miss;
				best = p.zone;
			}
		}
		return best;
	}

	/** How far this line passes a place. */
	public static double miss(Vec3 at, Vec3 eye, Vec3 dir) {
		double t = Math.max(0, at.subtract(eye).dot(dir));
		return eye.add(dir.scale(t)).distanceTo(at);
	}

	// ---- packets

	static ListTag save(List<Point> points) {
		ListTag l = new ListTag();
		for (Point p : points) {
			CompoundTag t = new CompoundTag();
			t.putByte("k", (byte) p.zone);
			t.putFloat("x", p.x);
			t.putFloat("y", p.y);
			t.putFloat("z", p.z);
			t.putFloat("r", p.r);
			l.add(t);
		}
		return l;
	}

	public static List<Point> load(CompoundTag from) {
		List<Point> l = new ArrayList<>();
		for (Tag x : from.getList("p", Tag.TAG_COMPOUND)) {
			CompoundTag t = (CompoundTag) x;
			l.add(new Point(Mth.clamp(t.getByte("k"), 0, ZONES - 1), t.getFloat("x"), t.getFloat("y"), t.getFloat("z"), t.getFloat("r")));
		}
		return l;
	}
}
