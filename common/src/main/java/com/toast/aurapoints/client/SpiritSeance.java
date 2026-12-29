package com.toast.aurapoints.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.client.SpiritDraw.Figure;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** CLIENT ONLY. The Seance: the last seconds of somebody's life once more, by ghosts who only exist here. */
final class SpiritSeance {

	private SpiritSeance() {
	}

	private record Sample(float t, Vec3 at, float yaw, float pitch, boolean swing) {
	}

	private static final class Actor {
		boolean victim;
		String name;
		UUID id;
		final List<Sample> samples = new ArrayList<>();
		LivingEntity body;
		int swing;
	}

	static final class Seance {
		int born, ticks, gone = -1;
		Vec3 at;
		SpiritLanterns.Edge edge;
		private final Map<String, Actor> actors = new HashMap<>();
	}

	static final Map<Integer, Seance> SEANCES = new HashMap<>();
	/** The breaths come in first, then they move (the opening sound); they fade at the end. */
	private static final int LEAD = 18, FADE = 14;

	private static Seance of(int id) {
		return SEANCES.computeIfAbsent(id, i -> {
			Seance s = new Seance();
			s.born = SpiritFx.clock;
			s.ticks = 100;
			return s;
		});
	}

	static void open(String[] p) {
		Seance s = of(SpiritFx.whole(p, 1));
		s.ticks = Mth.clamp(SpiritFx.whole(p, 2), 10, 1200);
		s.at = SpiritFx.vec(p, 3);
		s.edge = new SpiritLanterns.Edge(s.at, 1.6, 24);
		SpiritDraw.ring(SpiritDraw.MIST, s.at.add(0, 0.2, 0), 30, 3.2, -0.12);
	}

	/** trace,ID,ACTOR,ROLE,NAME_OR_TYPE,UUID,STEP;t:x:y:z:yaw:pitch:swing;... A long one comes in pieces. */
	static void trace(String text) {
		String[] parts = text.split(";"), p = parts[0].split(",");
		Seance s = of(SpiritFx.whole(p, 1));
		Actor a = s.actors.computeIfAbsent(p[2], k -> new Actor());
		a.victim = p[3].equals("v");
		a.name = p[4];
		if (p.length > 5 && p[5].length() == 36) a.id = UUID.fromString(p[5]);
		for (int i = 1; i < parts.length; i++) {
			String[] v = parts[i].split(":");
			if (v.length < 7) continue;
			a.samples.add(new Sample(Float.parseFloat(v[0]), new Vec3(SpiritFx.num(v, 1), SpiritFx.num(v, 2), SpiritFx.num(v, 3)), Float.parseFloat(v[4]), Float.parseFloat(v[5]), v[6].equals("1")));
		}
		a.samples.sort((x, y) -> Float.compare(x.t, y.t));
	}

	static void clear() {
		SEANCES.clear();
	}

	static boolean idle() {
		return SEANCES.isEmpty();
	}

	static void tick() {
		if (SEANCES.isEmpty()) return;
		int clock = SpiritFx.clock;
		SEANCES.values().removeIf(s -> s.gone >= 0 && clock - s.gone > FADE);
		for (Seance s : SEANCES.values()) {
			int t = clock - s.born - LEAD;
			if (s.gone < 0 && t > s.ticks + 10) s.gone = clock;
			for (Actor a : s.actors.values()) act(a, t);
			if (s.at != null && s.gone < 0 && clock % 5 == 0) SpiritDraw.ring(SpiritDraw.COLD, s.at.add(0, 0.1, 0), 3, 1.6, 0.01);
		}
	}

	private static LivingEntity make(Actor a) {
		var level = Minecraft.getInstance().level;
		if (a.name.contains(":")) {
			var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(a.name));
			if (type.isPresent() && type.get().create(level) instanceof LivingEntity e) {
				if (e instanceof Mob m) m.setNoAi(true);
				return e;
			}
			return null;
		}
		return Figure.of(level, new GameProfile(a.id == null ? new UUID(0, a.name.hashCode()) : a.id, a.name));
	}

	/** Where it was at this moment, between two samples. */
	private static void act(Actor a, int t) {
		if (a.samples.isEmpty()) return;
		Sample first = a.samples.getFirst(), last = a.samples.getLast();
		boolean fresh = a.body == null;
		if (fresh) a.body = make(a);
		LivingEntity e = a.body;
		if (e == null) {
			a.samples.clear();
			return;
		}
		Sample from = first, to = first;
		for (Sample s : a.samples) {
			to = s;
			if (s.t >= t) break;
			from = s;
		}
		float between = to.t > from.t ? Mth.clamp((t - from.t) / (to.t - from.t), 0, 1) : 1;
		Vec3 at = from.at.distanceToSqr(to.at) > 64 ? to.at : from.at.lerp(to.at, between);
		e.setOldPosAndRot();
		e.yBodyRotO = e.yBodyRot;
		e.yHeadRotO = e.yHeadRot;
		e.setPos(at);
		e.setYRot(Mth.rotLerp(between, from.yaw, to.yaw));
		e.setXRot(Mth.lerp(between, from.pitch, to.pitch));
		e.yHeadRot = e.getYRot();
		double dx = at.x - e.xo, dz = at.z - e.zo;
		boolean walks = !fresh && dx * dx + dz * dz > 0.0025;
		float turn = walks ? (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) : e.getYRot();
		// backwards is still forwards for the feet
		if (Math.abs(Mth.wrapDegrees(turn - e.getYRot())) > 95) turn += 180;
		e.yBodyRot = Mth.rotLerp(0.4f, e.yBodyRot, Mth.approachDegrees(e.getYRot(), turn, 50));
		if (fresh) {
			e.yBodyRot = e.getYRot();
			e.setOldPosAndRot();
			e.yBodyRotO = e.yBodyRot;
			e.yHeadRotO = e.yHeadRot;
		}
		e.walkAnimation.update(walks ? Math.min(1, (float) Math.sqrt(dx * dx + dz * dz) * 4) : 0, 0.4f);
		e.tickCount++;
		if (t >= 0 && from.swing && a.swing <= 0 && t - from.t < 2) a.swing = 7;
		e.swingingArm = InteractionHand.MAIN_HAND;
		if (a.swing > 0) a.swing--;
		e.oAttackAnim = e.attackAnim;
		e.attackAnim = a.swing > 0 ? (7 - a.swing) / 7f : 0;
		if (e.attackAnim < e.oAttackAnim) e.oAttackAnim = 0;
		// this is where it ended
		if (a.victim && t > last.t) e.deathTime = Math.min(20, e.deathTime + 1);
	}

	static void render(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Vec3 cam = camera.getPosition();
		for (Seance s : SEANCES.values()) {
			float in = SpiritDraw.ease((now - s.born - 3) / (LEAD - 3)), out = s.gone < 0 ? 1 : 1 - SpiritDraw.ease((now - s.gone) / FADE), there = in * out;
			if (s.edge != null) s.edge.render(SpiritDraw.band(buffers), pose.last(), cam, there, 0xFF8FE3CF, now);
			if (there < 0.1f) continue;
			for (Actor a : s.actors.values()) {
				if (a.body == null) continue;
				Vec3 at = a.body.getPosition(partial);
				if (at.distanceToSqr(cam) > 80 * 80 || SpiritDraw.inTheWay(at, a.body.getBbHeight(), cam, 0.8)) continue;
				// whose death it is stands out; the other one is thinner
				SpiritGhosts.draw(a.body, at.x - cam.x, at.y - cam.y, at.z - cam.z, partial, pose, buffers, new SpiritGhosts.Look(SpiritGhosts.level(there * (a.victim ? 11 : 8) / 16f), false, false));
				if (at.distanceToSqr(cam) < 24 * 24 && !Minecraft.getInstance().options.hideGui)
					SpiritDraw.sign(pose, buffers, camera, at.add(0, a.body.getBbHeight() + 0.45, 0), 0.75f, a.name.contains(":") ? a.body.getType().getDescription().getString() : a.name, a.victim ? 0xFFE6FFF8 : 0xFFE79A8E, null, 0);
			}
		}
	}
}
