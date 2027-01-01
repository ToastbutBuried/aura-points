package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Gravity;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The Gravity aura on screen (ability/Gravity, FxPacket.GRAVITY): who falls where, the arrows that show it, the anchor, the ring with
 * its caught shots, the moon. The rolling moon is client/GravityRoll, Re-entry client/GravityReentry, your own movement client/GravityMove,
 * the bodies client/GravityPoses.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class GravityFx {

	private GravityFx() {
	}

	static final int PINK = 0xFF7DB4, HOT = 0xFFC2DA, WHITE = 0xFFF4F2, DARK = 0x2A2342;
	static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(1, 0.49f, 0.71f), 0.9f), MOONDUST = new DustParticleOptions(new Vector3f(0.72f, 0.69f, 0.75f), 1.1f);

	/** Somebody falls that way. */
	static final class Fall {
		Vec3 way;
		int born, end;
		/** 0..1, how far the body has given in, now and a tick ago. */
		float k, kO;

		float k(float partial) {
			return SpiritDraw.ease(Mth.lerp(partial, kO, k));
		}
	}

	/** The three arrows: with somebody, or left behind at a spot (entity -1). */
	private static final class Arrows {
		int entity = -1;
		Vec3 at, way;
		int born = clock, end = Integer.MAX_VALUE;
		/** They shoot off instead of hanging there. */
		boolean go;
	}

	static final class Shot {
		final EntityType<?> kind;
		/** Never in the world, only drawn. */
		Entity look;
		final int born = clock;

		Shot(EntityType<?> kind) {
			this.kind = kind;
		}
	}

	static final class Rig {
		Vec3 anchor;
		int anchorBorn, anchorEnd = -1, anchorGone = -100, pushed = -100;
		float pushYaw;
		int walkLeft, walkEnd = -1, walkBorn;
		int catchBorn, catchEnd = -1, catchGone = -100, caughtAt = -100;
		List<Shot> shots = new ArrayList<>();
		/** What was in the ring before it was emptied. */
		List<Shot> last = List.of();
		Moon moon;
		private final Object ringSound = new Object();

		boolean anchored() {
			return anchorEnd > clock;
		}

		boolean catching() {
			return catchEnd > clock;
		}
	}

	static final class Moon {
		Vec3 at;
		double radius;
		int born, end, gone = -1, pull = -100, fly = -100;
	}

	/** The ring over a target that lets the shots go. */
	private static final class Rain {
		Vec3 at, ground;
		int born, lands, over;
		List<Shot> shots;
	}

	static final Map<Integer, Rig> RIGS = new HashMap<>();
	static final Map<Integer, Fall> FALLS = new HashMap<>();
	private static final List<Arrows> ARROWS = new ArrayList<>();
	private static final List<Moon> OLD_MOONS = new ArrayList<>();
	private static final List<Rain> RAINS = new ArrayList<>();
	static int clock;
	private static ClientLevel world;
	private static Entity self;

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	private static Rig rig(int owner) {
		return RIGS.computeIfAbsent(owner, k -> new Rig());
	}

	static Entity entity(int id) {
		return SpiritFx.entity(id);
	}

	static boolean own(int id) {
		var p = Minecraft.getInstance().player;
		return p != null && p.getId() == id;
	}

	private static boolean ownEyes(int id) {
		return own(id) && Minecraft.getInstance().options.getCameraType().isFirstPerson();
	}

	/** Cooling down, but this press still does something: it stops the fall, lets go of the anchor, gives the shots back, swings round the moon. */
	static boolean takes(Ability ability) {
		var me = Minecraft.getInstance().player;
		if (me == null) return false;
		Rig r = RIGS.get(me.getId());
		return switch (ability) {
			case SHIFT -> GravityMove.stoppable();
			case WRONG_WAY -> r != null && !r.shots.isEmpty() && me.isShiftKeyDown();
			case MOON -> r != null && r.moon != null && me.isShiftKeyDown();
			default -> false;
		};
	}

	public static void onPacket(int owner, String text) {
		if (Minecraft.getInstance().level == null) return;
		look();
		try {
			String[] p = text.split(",", -1);
			switch (p[0]) {
				case "shift" -> {
					int left = SpiritFx.whole(p, 1), total = SpiritFx.whole(p, 2);
					Vec3 way = left <= 0 && p.length < 6 ? Vec3.ZERO : SpiritFx.vec(p, 3).normalize();
					fall(owner, left, way);
					if (own(owner)) GravityMove.shift(left, total, way);
				}
				case "stop" -> {
					fall(owner, 0, Vec3.ZERO);
					Entity e = entity(owner);
					if (e != null) SpiritDraw.ring(DUST, e.position().add(0, 0.9, 0), 12, 0.9, -0.03);
					if (own(owner)) GravityMove.hang(SpiritFx.whole(p, 1));
				}
				case "slam" -> slam(owner, SpiritFx.vec(p, 2));
				case "anchor" -> {
					Rig r = rig(owner);
					int left = SpiritFx.whole(p, 1);
					if (left > 0) {
						if (!r.anchored()) r.anchorBorn = clock - Math.max(0, SpiritFx.whole(p, 2) - left);
						r.anchorEnd = clock + left;
						r.anchor = SpiritFx.vec(p, 3);
					} else if (r.anchored()) {
						r.anchorEnd = -1;
						r.anchorGone = clock;
					}
					if (own(owner)) GravityMove.anchor(left, r.anchor);
				}
				case "walk" -> {
					Rig r = rig(owner);
					int jumps = SpiritFx.whole(p, 1), left = SpiritFx.whole(p, 2);
					if (r.walkEnd < clock) r.walkBorn = clock;
					r.walkLeft = jumps;
					r.walkEnd = left <= 0 ? -1 : clock + left;
					if (own(owner)) GravityMove.walk(jumps, left);
				}
				case "land" -> land(SpiritFx.vec(p, 1), SpiritFx.num(p, 4));
				case "grab" -> {
					int id = SpiritFx.whole(p, 1);
					Entity e = entity(id), by = entity(owner);
					if (e == null) return;
					Vec3 away = by == null ? new Vec3(0, -1, 0) : e.position().subtract(by.position()).multiply(1, 0, 1);
					follow(id, away.lengthSqr() < 1.0e-4 ? new Vec3(0, -1, 0) : away.normalize(), 30);
					SpiritDraw.shed(DUST, e, 10, 0.02, 0.02);
				}
				case "wrong" -> fall(SpiritFx.whole(p, 1), SpiritFx.whole(p, 2), p.length < 6 ? Vec3.ZERO : SpiritFx.vec(p, 3).normalize());
				case "crash" -> crash(SpiritFx.whole(p, 1), SpiritFx.vec(p, 2), SpiritFx.num(p, 5));
				case "catch" -> {
					Rig r = rig(owner);
					int left = SpiritFx.whole(p, 1);
					if (left > 0) {
						if (!r.catching()) r.catchBorn = clock - Math.max(0, SpiritFx.whole(p, 2) - left);
						r.catchEnd = clock + left;
					} else if (r.catching()) {
						r.catchEnd = -1;
						r.catchGone = clock;
					}
				}
				case "caught" -> caught(owner, SpiritFx.whole(p, 1), p.length > 2 ? p[2] : "");
				case "return" -> {
					Rig r = rig(owner);
					Rain rain = new Rain();
					rain.at = SpiritFx.vec(p, 1);
					Vec3 g = SpiritDraw.ground(rain.at, 0, 48);
					rain.ground = g == null ? rain.at.add(0, -12, 0) : g;
					rain.born = clock;
					rain.lands = SpiritFx.whole(p, 5);
					int n = SpiritFx.whole(p, 4);
					// the server may have emptied the list just before
					rain.shots = new ArrayList<>(r.shots.isEmpty() ? r.last : r.shots);
					while (rain.shots.size() > n) rain.shots.remove(rain.shots.size() - 1);
					while (rain.shots.size() < n) rain.shots.add(new Shot(EntityType.ARROW));
					rain.over = clock + rain.lands + 14;
					RAINS.add(rain);
					r.shots.clear();
				}
				case "moon" -> {
					Rig r = rig(owner);
					Vec3 at = SpiritFx.vec(p, 1);
					int left = SpiritFx.whole(p, 5);
					if (r.moon != null && r.moon.at.distanceToSqr(at) > 0.25) end(r);
					if (left <= 0) {
						end(r);
						return;
					}
					if (r.moon == null) {
						r.moon = new Moon();
						r.moon.born = clock - Math.max(0, SpiritFx.whole(p, 6) - left);
					}
					r.moon.at = at;
					r.moon.radius = SpiritFx.num(p, 4);
					r.moon.end = clock + left;
				}
				case "pull" -> {
					Moon m = rig(owner).moon;
					if (m == null) return;
					m.pull = clock;
					Entity e = entity(SpiritFx.whole(p, 1));
					if (e != null) SpiritDraw.shed(DUST, e, 6, 0.02, 0);
				}
				case "moonend" -> end(rig(owner));
				case "flyby" -> {
					Vec3 at = SpiritFx.vec(p, 1);
					int ticks = SpiritFx.whole(p, 4);
					Moon m = rig(owner).moon;
					// (from far away the moon turns along once you are there)
					if (m != null) m.fly = clock + Math.max(0, ticks - 12);
					Entity e = entity(owner);
					// feet away from the moon, as on a merry-go-round
					if (e != null) {
						Vec3 out = e.position().add(0, 0.9, 0).subtract(at);
						fall(owner, ticks + 8, out.lengthSqr() < 0.01 ? new Vec3(0, -1, 0) : out.normalize(), false).way = out.normalize();
						FLYBYS.put(owner, new Flyby(at, clock + ticks));
					}
					if (own(owner)) GravityMove.flyby(at, ticks);
				}
				case "roll" -> GravityRoll.roll(SpiritFx.whole(p, 1), SpiritFx.vec(p, 2), new Vec3(SpiritFx.num(p, 5), 0, SpiritFx.num(p, 6)), SpiritFx.num(p, 7), SpiritFx.whole(p, 8));
				case "rollend" -> GravityRoll.end(SpiritFx.whole(p, 1), SpiritFx.vec(p, 2), SpiritFx.num(p, 5));
				case "up", "aim", "fall", "impact" -> GravityReentry.onPacket(owner, p);
				case "over" -> over(owner);
				case "range" -> GravityHud.range(SpiritFx.num(p, 1));
				case "inertia" -> GravityHud.inertia(SpiritFx.whole(p, 1) / 10f);
				default -> {
				}
			}
		} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private record Flyby(Vec3 round, int until) {
	}

	private static final Map<Integer, Flyby> FLYBYS = new HashMap<>();

	/** Nothing of them runs any more, however it came to that. */
	private static void over(int owner) {
		Rig r = RIGS.get(owner);
		if (r != null) {
			end(r);
			if (r.anchored()) r.anchorGone = clock;
			if (r.catching()) r.catchGone = clock;
			r.anchorEnd = r.catchEnd = r.walkEnd = -1;
			r.shots.clear();
			r.last = List.of();
		}
		if (FALLS.containsKey(owner)) fall(owner, 0, Vec3.ZERO);
		FLYBYS.remove(owner);
		GravityReentry.over(owner);
		if (own(owner)) GravityMove.clear();
	}

	private static Fall fall(int id, int left, Vec3 way) {
		return fall(id, left, way, true);
	}

	/** Somebody starts, goes on or stops falling that way. */
	private static Fall fall(int id, int left, Vec3 way, boolean arrows) {
		Fall f = FALLS.get(id);
		if (left <= 0) {
			if (f != null) f.end = Math.min(f.end, clock);
			for (Arrows a : ARROWS) if (a.entity == id) a.end = Math.min(a.end, clock);
			return f;
		}
		boolean fresh = f == null || f.end <= clock;
		if (f == null) FALLS.put(id, f = new Fall());
		if (fresh) f.born = clock;
		f.way = way;
		f.end = clock + left;
		Entity e = entity(id);
		if (!arrows || e == null) return f;
		if (fresh) {
			// one set shoots off where it began, the other stays with them
			Arrows go = new Arrows();
			go.at = middle(e, 1).add(way.scale(0.4));
			go.way = way;
			go.go = true;
			go.end = clock + 20;
			ARROWS.add(go);
			Vec3 at = middle(e, 1);
			for (int i = 0; i < 14; i++) {
				Vec3 side = around(way, i / 14f * Mth.TWO_PI);
				SpiritDraw.mote(i % 3 == 0 ? ParticleTypes.CLOUD : DUST, at.x + side.x * 0.7, at.y + side.y * 0.7, at.z + side.z * 0.7, side.x * 0.08 - way.x * 0.05, side.y * 0.08 - way.y * 0.05, side.z * 0.08 - way.z * 0.05);
			}
		}
		follow(id, way, left);
		return f;
	}

	private static void follow(int id, Vec3 way, int ticks) {
		for (Arrows a : ARROWS) if (a.entity == id && a.end > clock) {
			a.way = way;
			a.end = clock + ticks;
			return;
		}
		Arrows a = new Arrows();
		a.entity = id;
		a.way = way;
		a.end = clock + ticks;
		ARROWS.add(a);
	}

	private static void end(Rig r) {
		if (r.moon == null) return;
		r.moon.gone = clock;
		OLD_MOONS.add(r.moon);
		r.moon = null;
	}

	private static void caught(int owner, int n, String kinds) {
		Rig r = rig(owner);
		if (n > r.shots.size()) r.caughtAt = clock;
		if (n < r.shots.size()) r.last = List.copyOf(r.shots);
		String[] ids = kinds.isEmpty() ? new String[0] : kinds.split(";");
		List<Shot> now = new ArrayList<>();
		for (int i = 0; i < Math.min(n, 64); i++) {
			EntityType<?> kind = i < ids.length ? EntityType.byString(ids[i]).orElse(EntityType.ARROW) : EntityType.ARROW;
			now.add(i < r.shots.size() && r.shots.get(i).kind == kind ? r.shots.get(i) : new Shot(kind));
		}
		r.shots = now;
	}

	// ---------------------------------------------------------------
	// Particles
	// ---------------------------------------------------------------

	static Vec3 middle(Entity e, float partial) {
		return e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
	}

	/** Square to {@code way}, {@code a} round it. */
	static Vec3 around(Vec3 way, double a) {
		Vec3 x = way.cross(Math.abs(way.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), y = way.cross(x);
		return x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
	}

	/** What the ground under a spot is made of, for its dust. */
	static BlockState under(Vec3 at) {
		BlockState s = Minecraft.getInstance().level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
		return s.isAir() ? Minecraft.getInstance().level.getBlockState(BlockPos.containing(at.x, at.y - 1.2, at.z)) : s;
	}

	private static void slam(int owner, Vec3 at) {
		Fall f = FALLS.get(owner);
		Vec3 way = f == null ? new Vec3(0, -1, 0) : f.way;
		fall(owner, 0, Vec3.ZERO);
		if (own(owner)) GravityMove.hit();
		for (int i = 0; i < 20; i++) {
			Vec3 side = around(way, i / 20f * Mth.TWO_PI);
			SpiritDraw.mote(i % 2 == 0 ? ParticleTypes.CLOUD : DUST, at.x + side.x * 0.5, at.y + side.y * 0.5, at.z + side.z * 0.5, side.x * 0.24, side.y * 0.24, side.z * 0.24);
		}
		SpiritDraw.burst(ParticleTypes.CRIT, at, 10, 0.2, 0.35);
	}

	private static void crash(int id, Vec3 at, double blocks) {
		fall(id, 0, Vec3.ZERO);
		int n = (int) Mth.clamp(6 + blocks * 1.5, 8, 26);
		BlockState s = under(at);
		SpiritDraw.burst(ParticleTypes.CLOUD, at, n / 2, 0.3, 0.12);
		SpiritDraw.burst(ParticleTypes.CRIT, at, n / 2, 0.2, 0.35);
		if (!s.isAir()) SpiritDraw.burst(new BlockParticleOption(ParticleTypes.BLOCK, s), at, n, 0.4, 0.2);
	}

	private static void land(Vec3 at, double radius) {
		SpiritDraw.ring(ParticleTypes.CLOUD, at.add(0, 0.12, 0), 14, 0.5, radius * 0.07);
		SpiritDraw.ring(DUST, at.add(0, 0.1, 0), 26, radius, -0.02);
		BlockState s = under(at);
		if (!s.isAir()) for (int i = 0; i < 24; i++) {
			double a = i / 24.0 * Math.PI * 2, r = radius * (0.3 + 0.6 * (i * 7 % 24) / 24);
			SpiritDraw.mote(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x + Math.cos(a) * r, at.y + 0.15, at.z + Math.sin(a) * r, 0, 0.25, 0);
		}
		WAVES.add(new Wave(at, radius, clock));
	}

	/** A pale ring that runs out over the ground. */
	private record Wave(Vec3 at, double radius, int born) {
	}

	private static final List<Wave> WAVES = new ArrayList<>();

	static void wave(Vec3 at, double radius) {
		WAVES.add(new Wave(at, radius, clock));
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	static void clear() {
		RIGS.clear();
		FALLS.clear();
		ARROWS.clear();
		OLD_MOONS.clear();
		RAINS.clear();
		FLYBYS.clear();
		WAVES.clear();
		GravityRoll.clear();
		GravityReentry.clear();
		GravityMove.clear();
		GravityHud.clear();
	}

	/** Another world (or none), or back from death: nothing of the old one is left. */
	private static void look() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == world && mc.player == self) return;
		world = mc.level;
		self = mc.player;
		clear();
	}

	private static boolean idle() {
		return RIGS.isEmpty() && FALLS.isEmpty() && ARROWS.isEmpty() && OLD_MOONS.isEmpty() && RAINS.isEmpty() && WAVES.isEmpty();
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		look();
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		clock++;
		GravityMove.after();
		GravityReentry.tick();
		GravityRoll.tick();
		if (idle()) return;
		FALLS.entrySet().removeIf(en -> !tick(en.getKey(), en.getValue()));
		ARROWS.removeIf(a -> clock >= a.end + (a.go ? 0 : 14) || a.entity != -1 && entity(a.entity) == null);
		OLD_MOONS.removeIf(m -> clock - m.gone > 12);
		RAINS.removeIf(r -> clock > r.over);
		WAVES.removeIf(w -> clock - w.born > 10);
		RAINS.forEach(GravityFx::tick);
		RIGS.entrySet().removeIf(en -> !tick(en.getKey(), en.getValue()));
	}

	private static boolean tick(int id, Fall f) {
		Entity e = entity(id);
		f.kO = f.k;
		boolean on = clock < f.end;
		f.k = Mth.clamp(f.k + (on ? 0.28f : -0.2f), 0, 1);
		if (e == null) return false;
		Flyby fly = FLYBYS.get(id);
		if (fly != null) {
			if (clock <= fly.until) {
				Vec3 out = middle(e, 1).subtract(fly.round);
				if (out.lengthSqr() > 0.01) f.way = out.normalize();
			} else {
				Vec3 v = e.position().subtract(e.xOld, e.yOld, e.zOld);
				if (v.lengthSqr() > 0.04) f.way = v.normalize();
				if (!on) FLYBYS.remove(id);
			}
		}
		if (on) {
			int start = f.born;
			SpiritSounds.loop(f, AuraSounds.GRAVITY_SHIFT_LOOP.value(), 1, 4, 4, () -> FALLS.get(id) == f && clock < f.end && !e.isRemoved() ? e.position() : null, null,
					() -> new float[]{1, (float) Mth.clamp(0.8 + 0.45 * (Gravity.shiftSpeed(clock - start) - 0.35) / 1.05, 0.8, 1.25)});
			if (clock % 2 == 0 && !ownEyes(id)) SpiritDraw.shed(DUST, e, 1, 0.01, 0);
		}
		return on || f.k > 0;
	}

	private static void tick(Rain r) {
		for (int i = 0; i < r.shots.size(); i++) if (clock - r.born == landsAt(r, i)) {
			Vec3 at = shotSpot(r, i);
			SpiritDraw.burst(ParticleTypes.CRIT, at.add(0, 0.1, 0), 4, 0.1, 0.2);
			SpiritDraw.mote(ParticleTypes.CLOUD, at.x, at.y + 0.1, at.z, 0, 0.03, 0);
		}
	}

	private static boolean tick(int id, Rig r) {
		Entity e = entity(id);
		if (r.anchored() && r.anchor != null) {
			Vec3 at = r.anchor;
			SpiritSounds.loop(r, AuraSounds.GRAVITY_ANCHOR_HOLD.value(), 0.8f, 5, 5, () -> r.anchored() && RIGS.get(id) == r ? at : null, null);
			// the weight takes the push instead
			if (e instanceof LivingEntity l && l.hurtTime == l.hurtDuration && l.hurtTime > 0 && clock - r.pushed > 6) {
				r.pushed = clock;
				Vec3 v = Vec3.directionFromRotation(0, l.getYRot());
				r.pushYaw = (float) Math.toDegrees(Math.atan2(v.x, v.z)) + l.getHurtDir();
			}
		}
		if (r.catching() && e != null) SpiritSounds.loop(r.ringSound, AuraSounds.GRAVITY_CATCH_LOOP.value(), 0.8f, 4, 4, () -> r.catching() && RIGS.get(id) == r && !e.isRemoved() ? e.getEyePosition() : null, null);
		if (r.walkEnd >= 0 && clock >= r.walkEnd) r.walkEnd = -1;
		if (r.walkEnd > clock && e != null && !ownEyes(id)) {
			// moon dust under the soles
			if (e.onGround() ? clock % 5 == 0 : true) SpiritDraw.mote(MOONDUST, e.getRandomX(0.5), e.getY() + 0.05, e.getRandomZ(0.5), 0, -0.01, 0);
		}
		Moon m = r.moon;
		if (m != null) {
			if (clock >= m.end + 10) end(r);
			else {
				SpiritSounds.loop(m, AuraSounds.GRAVITY_MOON_LOOP.value(), 1.2f, 5, 5, () -> r.moon == m && RIGS.get(id) == r ? m.at : null, null);
				if (clock - m.born < 12) for (int i = 0; i < 5; i++) {
					Vec3 d = around(new Vec3(0, 1, 0), world.random.nextFloat() * Mth.TWO_PI).add(0, world.random.nextFloat() * 1.6 - 0.8, 0).normalize().scale(2.4);
					SpiritDraw.mote(MOONDUST, m.at.x + d.x, m.at.y + d.y, m.at.z + d.z, -d.x * 0.12, -d.y * 0.12, -d.z * 0.12);
				}
			}
		}
		if (r.catchEnd >= 0 && clock >= r.catchEnd) {
			r.catchEnd = -1;
			r.catchGone = clock;
		}
		if (r.anchorEnd >= 0 && clock >= r.anchorEnd) {
			r.anchorEnd = -1;
			r.anchorGone = clock;
		}
		return r.moon != null || r.walkEnd > 0 || r.anchorEnd > 0 || r.catchEnd > 0 || clock - r.anchorGone < 10 || clock - r.catchGone < 8 || !r.shots.isEmpty();
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	/** The solid parts of one of the models, moved by one clip and, on top, by a second one. */
	private static void model(GravityModel model, String[] parts, String clip, float t, String over, float t2, Matrix4f base, MultiBufferSource buffers, int light) {
		VertexConsumer to = buffers.getBuffer(RenderType.entityCutout(model.texture));
		Matrix4f whole = new Matrix4f(base);
		if (model.parts.containsKey("whole") && (!model.move(whole, clip, t, "whole") || over != null && !model.move(whole, over, t2, "whole"))) return;
		for (String part : parts) {
			Matrix4f m = part.equals("whole") ? whole : new Matrix4f(whole);
			if (!part.equals("whole") && (!model.move(m, clip, t, part) || over != null && !model.move(m, over, t2, part))) continue;
			model.draw(part, m, to, light);
		}
	}

	private static final String[] MOON = {"whole", "cracks"}, ANCHOR = {"whole", "halo"}, CATCH = {"outer", "core"}, DOWN = {"c0", "c1", "c2"};

	/** The spot {@code at}, {@code size} times as big as the model file, its middle (in its pixels) there. */
	static Matrix4f base(PoseStack pose, Vec3 at, Vec3 cam, double size) {
		return new Matrix4f(pose.last().pose()).translate((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z)).scale((float) size / 16);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		boolean solid = event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
		if (!solid && event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.level != world || idle() && GravityRoll.idle() && GravityReentry.idle()) return;
		Vec3 cam = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		if (!solid) {
			air(pose, cam, partial, now);
			return;
		}
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		GravityModel moon = GravityModel.of("moon");
		if (moon == null) return;
		RIGS.forEach((id, r) -> {
			if (r.moon != null) moon(r.moon, moon, pose, buffers, cam, now);
			Entity e = entity(id);
			if (e == null) return;
			if (r.anchor != null && (r.anchored() || now - r.anchorGone < 9)) anchor(id, r, e, pose, buffers, cam, partial, now);
			shots(id, r, e, pose, buffers, cam, partial, now);
		});
		for (Moon m : OLD_MOONS) moon(m, moon, pose, buffers, cam, now);
		for (Arrows a : ARROWS) arrows(a, pose, buffers, cam, partial, now);
		for (Rain r : RAINS) rain(r, pose, buffers, cam, partial, now);
		GravityRoll.render(moon, pose, buffers, cam, partial, now);
		GravityReentry.render(pose, buffers, cam, partial, now);
		buffers.endBatch();
	}

	/** How many times the model file's size the moon hangs there. */
	static final double MOON_SIZE = 2.1;

	private static void moon(Moon m, GravityModel model, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		float age = now - m.born;
		String clip = m.gone >= 0 ? "gone" : age < 14 ? "appear" : "idle", over = m.gone >= 0 ? null : now >= m.fly && now - m.fly < 16 ? "flyby" : now - m.pull < 12 ? "pull" : null;
		float t = m.gone >= 0 ? now - m.gone : age < 14 ? age : age - 14, t2 = "flyby".equals(over) ? now - m.fly : now - m.pull;
		int light = SpiritDraw.light(m.at);
		// it is never quite dark on it
		light = LightTexture.pack(Math.max(9, LightTexture.block(light)), LightTexture.sky(light));
		model(model, MOON, clip, t, over, t2, base(pose, m.at, cam, MOON_SIZE).translate(-8, -8, -8), buffers, light);
	}

	private static void anchor(int id, Rig r, Entity e, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		GravityModel model = GravityModel.of("anchor");
		boolean on = r.anchored();
		float age = now - r.anchorBorn;
		String clip = !on ? "gone" : age < 12 ? "appear" : "idle", over = on && now - r.pushed < 20 ? "pushed" : null;
		float t = !on ? now - r.anchorGone : age < 12 ? age : age - 12;
		Vec3 feet = e.getPosition(partial), ground = SpiritDraw.ground(feet, 0.1, 2.4);
		int light = SpiritDraw.light(feet.add(0, 0.5, 0));
		float swing = (float) Math.toRadians(r.pushYaw);
		if (ground == null) {
			model(model, ANCHOR, clip, t, over, now - r.pushed, base(pose, feet, cam, 1).rotateY(swing).translate(-8, -19.7f, -8), buffers, light);
			return;
		}
		// no room under the feet: it stands behind them, its chain at the belt, and only the ring lies round the feet
		if (!ownEyes(id)) {
			float yaw = e instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot();
			Vec3 back = feet.subtract(Vec3.directionFromRotation(0, yaw).scale(0.5));
			model(model, new String[]{"whole"}, clip, t, over, now - r.pushed, base(pose, new Vec3(back.x, ground.y, back.z), cam, 0.6).rotateY(swing).translate(-8, 14, -8), buffers, light);
		}
		Matrix4f m = base(pose, new Vec3(feet.x, ground.y + 0.06, feet.z), cam, 1.25).translate(-8, 1.6f, -8);
		if (model.move(m, clip, t, "halo") && (over == null || model.move(m, over, now - r.pushed, "halo"))) model.draw("halo", m, buffers.getBuffer(RenderType.entityCutout(model.texture)), light);
	}

	private static void arrows(Arrows a, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		GravityModel model = GravityModel.of("down");
		Vec3 at = a.at;
		double size = 0.8;
		if (a.entity != -1) {
			Entity e = entity(a.entity);
			if (e == null || GravityReentry.away(a.entity)) return;
			// under their feet as they lie in the air; from your own eyes further down and ahead, so they never cover what you fall towards
			if (ownEyes(a.entity)) {
				at = e.getPosition(partial).add(0, 0.3, 0).add(a.way.scale(3.3));
				size = 0.75;
			} else {
				size = Mth.clamp(e.getBbHeight() * 0.42, 0.45, 1.6);
				at = middle(e, partial).add(a.way.scale(e.getBbHeight() * 0.55 + size * 0.95));
			}
		}
		String clip = a.go ? "go" : now >= a.end ? "gone" : now - a.born < 22 ? "appear" : "idle";
		float t = a.go ? now - a.born : now >= a.end ? now - a.end : now - a.born < 22 ? now - a.born : now - a.born - 22;
		// -y along the way, the flat side to whoever looks
		Vector3f y = a.way.scale(-1).toVector3f(), z = cam.subtract(at).toVector3f();
		z.sub(new Vector3f(y).mul(z.dot(y)));
		if (z.lengthSquared() < 1.0e-3f) z = around(a.way, 0).toVector3f();
		z.normalize();
		Vector3f x = new Vector3f(y).cross(z);
		Matrix4f turn = new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, 0, 0, 0, 1);
		model(model, DOWN, clip, t, null, 0, base(pose, at, cam, size).mul(turn).translate(-8, -4, -8), buffers, SpiritDraw.light(at));
	}

	// ---------------------------------------------------------------
	// Catch and Return
	// ---------------------------------------------------------------

	private static final Vector3f UP = new Vector3f(0, 1, 0);

	private static void shots(int id, Rig r, Entity e, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		boolean open = r.catching();
		float gone = now - r.catchGone;
		boolean eyes = ownEyes(id);
		Vec3 look = e.getViewVector(partial), at = e.getEyePosition(partial).add(look.scale(eyes ? 2.2 : 1.5));
		double size = eyes ? 1.25 : 1.6;
		if (open || gone < 6) {
			GravityModel model = GravityModel.of("catch");
			float age = now - r.catchBorn;
			String clip = !open ? "gone" : age < 7 ? "appear" : "idle";
			Matrix4f m = base(pose, at, cam, size).rotate(new org.joml.Quaternionf().rotationTo(UP, look.toVector3f())).translate(-8, -8, -8);
			model(model, CATCH, clip, !open ? gone : age < 7 ? age : age - 7, open && now - r.caughtAt < 8 ? "caught" : null, now - r.caughtAt, m, buffers, SpiritDraw.light(at));
		}
		int n = r.shots.size();
		if (n == 0 || GravityReentry.away(id)) return;
		for (int i = 0; i < n; i++) {
			Shot s = r.shots.get(i);
			double a = Math.PI * 2 * i / n;
			if (open) {
				// they hang between the claws and turn with them, nose towards you; a new one comes in from the front and just stops
				Vec3 side = around(look, a + Math.toRadians((now - r.catchBorn - 7) * 90 / 80));
				float in = Mth.clamp((now - s.born) / 2.5f, 0, 1);
				draw(s, at.add(side.scale(size * 0.53)).add(look.scale(2.2 * (1 - in) * (1 - in))), look.scale(-1), 1, pose, buffers, cam);
			} else if (!eyes) {
				float yaw = e instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot();
				Vec3 back = Vec3.directionFromRotation(0, yaw).scale(-1), side = around(back, a + now * 0.05);
				draw(s, e.getPosition(partial).add(0, e.getBbHeight() * 0.72, 0).add(back.scale(0.55)).add(side.scale(0.55)), side.cross(back), 0.5f, pose, buffers, cam);
			}
		}
	}

	/** Draws a caught shot flying that way, itself never in the world. */
	private static void draw(Shot s, Vec3 at, Vec3 way, float size, PoseStack pose, MultiBufferSource buffers, Vec3 cam) {
		if (s.look == null) {
			s.look = s.kind.create(world);
			if (s.look == null) return;
		}
		Entity e = s.look;
		e.setPos(at);
		// the way arrows count their angles
		e.setYRot((float) Math.toDegrees(Math.atan2(way.x, way.z)));
		e.setXRot((float) Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
		e.setOldPosAndRot();
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		pose.scale(size, size, size);
		Minecraft.getInstance().getEntityRenderDispatcher().render(e, 0, 0, 0, e.getYRot(), 0, pose, buffers, SpiritDraw.light(at));
		pose.popPose();
	}

	private static int landsAt(Rain r, int i) {
		return r.lands + i * AuraConfig.GRAVITY_RETURN_TICKS / Math.max(1, r.shots.size());
	}

	private static Vec3 shotSpot(Rain r, int i) {
		double a = i * 2.4, far = i == 0 ? 0 : 0.5 + 1.4 * Math.sqrt(i / (double) Math.max(1, r.shots.size()));
		return r.ground.add(Math.cos(a) * far, 0, Math.sin(a) * far);
	}

	private static final int DROP = 8;

	private static void rain(Rain r, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		float t = now - r.born, opens = r.lands - DROP - 6;
		GravityModel model = GravityModel.of("catch");
		boolean winds = t < opens + 12;
		if (winds) model(model, CATCH, t < opens ? "appear" : "return", t < opens ? t + Math.max(0, 7 - opens) : t - opens, null, 0, base(pose, r.at, cam, 2.4).translate(-8, -8, -8), buffers, SpiritDraw.light(r.at));
		for (int i = 0; i < r.shots.size(); i++) {
			float lands = landsAt(r, i), f = (t - (lands - DROP)) / DROP;
			if (f >= 1) continue;
			Vec3 to = shotSpot(r, i), from = r.at.add(around(new Vec3(0, 1, 0), Math.PI * 2 * i / r.shots.size() + t * 0.05).scale(1.25));
			if (f <= 0) draw(r.shots.get(i), from, new Vec3(0, -1, 0), 1, pose, buffers, cam);
			else draw(r.shots.get(i), new Vec3(Mth.lerp(f, from.x, to.x), Mth.lerp(f * f, from.y, to.y), Mth.lerp(f, from.z, to.z)), new Vec3(0, -1, 0), 1, pose, buffers, cam);
		}
	}

	// ---------------------------------------------------------------
	// What you can see through
	// ---------------------------------------------------------------

	private static float hash(int i, int s) {
		int n = i * 374761393 + s * 668265263;
		n = (n ^ n >>> 13) * 1274126177;
		return ((n ^ n >>> 16) & 0xFFFF) / 65535f;
	}

	private static void air(PoseStack pose, Vec3 cam, float partial, float now) {
		GravityReentry.air(pose, cam, partial, now);
		if (idle()) return;
		BufferBuilder to = GravityAir.white();
		float keep = AuraClientConfig.effectKeep();
		FALLS.forEach((id, f) -> {
			Entity e = entity(id);
			float k = f.k(partial);
			if (e == null || k <= 0 || GravityReentry.away(id)) return;
			boolean eyes = ownEyes(id);
			if (eyes && AuraClientConfig.calm()) return;
			int n = Math.round((eyes ? 26 : 18) * Math.max(0.35f, keep));
			Vec3 mid = (eyes ? e.getEyePosition(partial) : middle(e, partial)).subtract(cam);
			double fat = Math.max(0.6, e.getBbWidth());
			for (int i = 0; i < n; i++) {
				float run = (now * (0.05f + 0.03f * hash(i, 1)) + hash(i, 2)) % 1;
				int round = (int) (now * (0.05f + 0.03f * hash(i, 1)) + hash(i, 2));
				Vec3 side = around(f.way, (hash(i, 3) + round * 0.37) * Math.PI * 2);
				// from your own eyes only round the edge of the view
				double out = eyes ? 1.7 + 1.8 * hash(i, 4) : fat * (0.55 + 0.75 * hash(i, 4)), along = eyes ? 9 - 12 * run : 1.6 - 5 * run, length = 0.7 + 1.5 * hash(i, 5);
				Vec3 a = mid.add(side.scale(out)).add(f.way.scale(along));
				float shown = k * Math.min(1, Math.min(run, 1 - run) * 5) * (eyes ? 0.5f : 0.75f);
				// right at the camera (your own back) they would be planks
				if (!eyes) shown *= (float) Mth.clamp(a.length() / 2 - 1, 0, 1);
				GravityAir.streak(to, a, a.add(f.way.scale(-length)), eyes ? 0.022 : 0.05, GravityAir.argb(shown, i % 3 == 0 ? WHITE : HOT), GravityAir.argb(0, PINK));
			}
		});
		RIGS.values().forEach(r -> {
			if (r.moon != null) orbit(to, r.moon, cam, now, keep);
		});
		for (Wave w : WAVES) {
			float t = (now - w.born) / 10;
			if (t >= 1) continue;
			ring(to, w.at.add(0, 0.09, 0).subtract(cam), w.radius * (1 - (1 - t) * (1 - t)), 0.16 + 0.2 * (1 - t), GravityAir.argb(0.8f * (1 - t), HOT));
		}
		GravityAir.close();
	}

	/** A flat ring of blocky pieces. */
	static void ring(BufferBuilder to, Vec3 at, double radius, double wide, int argb) {
		int n = Mth.clamp((int) (radius * Math.PI * 2 / wide * 0.9), 12, 150);
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n;
			GravityAir.tile(to, at.x + Math.cos(a) * radius - wide / 2, at.y, at.z + Math.sin(a) * radius - wide / 2, wide, argb);
		}
	}

	/** Dust on its rounds where the moon holds things, and bits that are drawn in. */
	private static void orbit(BufferBuilder to, Moon m, Vec3 cam, float now, float keep) {
		float in = Mth.clamp((now - m.born - 8) / 10, 0, 1), left = Mth.clamp((m.end - now) / 10, 0, 1), show = in * left;
		if (show <= 0) return;
		Vec3 at = m.at.subtract(cam);
		double r = AuraConfig.GRAVITY_MOON_ORBIT;
		int n = Math.round(44 * Math.max(0.4f, keep));
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n + now * 0.06, b = a + 0.05 + 0.07 * hash(i, 6), up = Math.sin(a * 2 + now * 0.03) * 0.12;
			double far = r + (hash(i, 7) - 0.5) * 0.35;
			GravityAir.streak(to, at.add(Math.cos(a) * far, up, Math.sin(a) * far), at.add(Math.cos(b) * far, up, Math.sin(b) * far), 0.04, GravityAir.argb(0.1f * show, PINK), GravityAir.argb(0.6f * show, i % 4 == 0 ? WHITE : HOT));
		}
		for (int i = 0; i < n / 2; i++) {
			float run = (now * 0.022f + hash(i, 8)) % 1;
			double a = hash(i, 9) * Math.PI * 2 + run * 2.4, tilt = (hash(i, 10) - 0.5) * 1.6, far = m.radius * (1 - run * 0.8);
			Vec3 d = new Vec3(Math.cos(a), tilt, Math.sin(a)).normalize(), e = new Vec3(Math.cos(a - 0.12), tilt, Math.sin(a - 0.12)).normalize();
			GravityAir.streak(to, at.add(d.scale(far)), at.add(e.scale(far + 0.35)), 0.04, GravityAir.argb(0.55f * show * Math.min(1, run * 4), HOT), GravityAir.argb(0, PINK));
		}
	}
}
