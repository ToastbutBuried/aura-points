package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.FateRules;
import com.toast.aurapoints.ability.FateRules.Rule;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. House Rules (ability/FateRules): the giant Dealer, the rule card he lays down, the ring of cards that runs out like a
 * clock, and what each rule puts on the table (chairs, traffic light, hot floor). Everything in the Dealer's own space: +x to his
 * left, +y up, +z towards whoever called him; the middle of the table is at z = STANDS.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class FateDealer {

	private FateDealer() {
	}

	private static final int RING = 40, SPOTS = 34;
	private static final float BODY = 3.4f, HAND = 2.7f, CARD = 9;

	private static final class Table {
		final Rule rule;
		final Vec3 at, stand;
		final float yaw, radius;
		final int born, ticks;
		/** Where the ground is under the ring's cards and the hot spots. */
		final Vec3[] ring = new Vec3[RING], spots = new Vec3[SPOTS];
		final List<Vec3> chairs = new ArrayList<>();
		int chairsBorn, chairsStop, chairsGone, light = -1, seat = -1, seatBorn, collect = -1, target = -1, leaves = -1;
		Vec3 falls;

		Table(Rule rule, Vec3 at, float yaw, float radius, int ticks) {
			this.rule = rule;
			this.at = at;
			this.yaw = yaw;
			this.radius = radius;
			this.ticks = ticks;
			born = clock;
			float r = yaw * Mth.DEG_TO_RAD;
			stand = at.add(-Mth.sin(r) * FateRules.STANDS, 0, Mth.cos(r) * FateRules.STANDS);
			for (int i = 0; i < RING; i++) {
				double a = Math.PI * 2 * i / RING;
				ring[i] = ground(at.add(Math.cos(a) * radius, 0, Math.sin(a) * radius));
			}
			for (int i = 0; i < SPOTS; i++) {
				double a = i * 2.39996, far = Math.sqrt((i + 1.0) / SPOTS) * (radius - 1);
				spots[i] = ground(at.add(Math.cos(a) * far, 0, Math.sin(a) * far));
			}
		}

		/** Ticks since the rule began (negative before). */
		float run(float now) {
			return now - born - FateRules.BEGINS;
		}
	}

	private static int clock;
	private static final Map<Integer, Table> TABLES = new HashMap<>();

	private static Vec3 ground(Vec3 at) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return at;
		HitResult hit = mc.level.clip(new ClipContext(at.add(0, 3, 0), at.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
		return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
	}

	static void onPacket(int id, String[] p) {
		if (p[0].equals("rule")) {
			TABLES.put(id, new Table(Rule.valueOf(p[1]), new Vec3(Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4])), Float.parseFloat(p[5]), Float.parseFloat(p[6]), Integer.parseInt(p[7])));
			return;
		}
		Table t = TABLES.get(id);
		if (t == null) return;
		switch (p[0]) {
			case "rulechairs" -> {
				if (p.length == 1) {
					t.chairsGone = clock;
					break;
				}
				t.chairs.clear();
				for (int i = 1; i < p.length; i++) {
					String[] c = p[i].split("/");
					t.chairs.add(new Vec3(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2])));
				}
				t.chairsBorn = clock;
				t.chairsStop = t.chairsGone = 0;
			}
			case "rulestop" -> t.chairsStop = clock;
			case "rulelight" -> t.light = Integer.parseInt(p[1]);
			case "ruleseat" -> {
				t.seat = Integer.parseInt(p[1]);
				t.seatBorn = clock;
			}
			case "rulecollect" -> {
				t.collect = clock;
				t.target = Integer.parseInt(p[1]);
			}
			case "ruleend" -> {
				if (t.leaves < 0) t.leaves = clock;
			}
			default -> {
			}
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		clock++;
		if (TABLES.isEmpty()) return;
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			TABLES.clear();
			return;
		}
		for (Table t : TABLES.values()) {
			if (t.collect < 0) continue;
			int age = clock - t.collect;
			if (age <= FateRules.FALLS - FateRules.LOCK && level.getEntity(t.target) instanceof LivingEntity e && e.isAlive()) t.falls = e.position();
			if (age == FateRules.GONE - 18 && t.leaves < 0) t.leaves = clock;
		}
		// a lost "ruleend" (out of sight) must not leave him standing there
		TABLES.values().removeIf(t -> t.leaves >= 0 && clock - t.leaves > 20 || clock - t.born > FateRules.BEGINS + t.ticks + FateRules.GONE + 20);
	}

	private static float ease(float t) {
		return FateFx.ease(t);
	}

	private static void model(ModelResourceLocation what, PoseStack pose, MultiBufferSource buffers, float size, int light) {
		pose.pushPose();
		pose.scale(size, size, size);
		pose.translate(-0.5, -0.5, -0.5);
		EffectModels.render(what, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	private static void box(Block block, PoseStack pose, MultiBufferSource buffers, double x, double y, double z, float w, float h, float d, int light) {
		pose.pushPose();
		pose.translate(x, y, z);
		pose.scale(w, h, d);
		pose.translate(-0.5, 0, -0.5);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || TABLES.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (Table t : TABLES.values()) {
			dealer(t, now, pose, buffers, camera);
			table(t, now, partial, pose, buffers, camera);
		}
		buffers.endBatch();
	}

	/** A point of the world in the Dealer's own space. */
	private static Vec3 inside(Table t, Vec3 at) {
		float r = t.yaw * Mth.DEG_TO_RAD;
		Vec3 d = at.subtract(t.stand);
		return new Vec3(-(d.x * Mth.cos(r) + d.z * Mth.sin(r)), d.y, d.x * Mth.sin(r) - d.z * Mth.cos(r));
	}

	private static void dealer(Table t, float now, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		float age = now - t.born, gone = t.leaves < 0 ? 0 : ease((now - t.leaves) / 18), up = ease(age / 24) * (1 - gone), run = t.run(now);
		if (up <= 0) return;
		int light = FateFx.lit(FateFx.light(t.stand.add(0, 4, 0)));
		float hit = t.collect < 0 ? -1 : now - t.collect;
		Vec3 falls = t.falls == null ? null : inside(t, t.falls);
		double sink = (1 - up) * -14, sway = Mth.sin(now * 0.07f);
		pose.pushPose();
		pose.translate(t.stand.x - camera.x, t.stand.y - camera.y, t.stand.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - t.yaw));

		// out of the ground to the belt
		pose.pushPose();
		pose.translate(0, sink + sway * 0.12 + BODY * 0.72, 0);
		float lean = 9 * ease((age - 20) / 8) * (1 - ease((age - 40) / 10)) + (hit < 0 || falls == null ? 0 : 12 * ease((hit - 12) / 6) * (1 - ease((hit - 26) / 8)));
		pose.mulPose(Axis.XP.rotationDegrees(lean));
		model(EffectModels.FATE_BODY, pose, buffers, BODY, light);
		// his head follows what matters: the card, then the players' side to side, then whoever pays
		float look = falls != null ? (float) (Mth.atan2(falls.x, falls.z) * Mth.RAD_TO_DEG) : 14 * Mth.sin(now * 0.045f) * ease(run / 20);
		float nod = age < FateRules.BEGINS ? 16 * ease((age - 18) / 10) : falls != null ? 14 : 6 + sway2(now) * 3;
		// nobody broke it: he tips his hat
		if (hit >= 0 && t.target < 0) nod = 26 * Mth.sin(Mth.clamp(hit / 22, 0, 1) * Mth.PI);
		pose.translate(0, BODY * 1.24, 0);
		pose.mulPose(Axis.YP.rotationDegrees(Mth.clamp(look, -50, 50)));
		pose.mulPose(Axis.XP.rotationDegrees(nod));
		pose.translate(0, BODY * 0.42, 0);
		model(EffectModels.FATE_HEAD, pose, buffers, BODY * 1.12f, light);
		pose.popPose();

		// the hand that shows the rule: palm up, the card over it
		float show = ease((age - 32) / 10);
		pose.pushPose();
		pose.translate(6.6, sink + 3.6 + sway2(now) * 0.25, 3.4);
		pose.mulPose(Axis.YP.rotationDegrees(-16));
		pose.pushPose();
		pose.mulPose(Axis.ZP.rotationDegrees(180 * show));
		model(EffectModels.FATE_HAND_L, pose, buffers, HAND, light);
		pose.popPose();
		if (show > 0 && gone <= 0 && hit < 0) {
			pose.translate(0, 2.9 + sway * 0.15, 0.3);
			if (t.rule == Rule.LIGHT && t.light >= 0) lamp(t, pose, buffers, light);
			else {
				pose.mulPose(Axis.YP.rotationDegrees(10 * Mth.sin(now * 0.06f) + (1 - show) * 360));
				model(EffectModels.FATE_RULES.get(t.rule.name()), pose, buffers, 3.6f * show, LightTexture.FULL_BRIGHT);
			}
		}
		pose.popPose();

		// the hand that deals: up with the card, down with it, back; and at the end down on whoever broke it most
		Vec3 idle = new Vec3(-6.6, 3.2 - sway * 0.25, 3.8), high = new Vec3(-3, 10.5, 5), down = new Vec3(0, 0.75, FateRules.STANDS - 1.2);
		Vec3 hand;
		float pitch;
		if (hit >= 0 && falls != null) {
			Vec3 over = falls.add(0, 10, -1.5), on = falls.add(0, 0.9, -0.8);
			if (hit < FateRules.FALLS - 4) {
				hand = idle.lerp(over, ease(hit / 11));
				pitch = -35 * ease(hit / 11);
			} else {
				float f = Mth.clamp((hit - FateRules.FALLS + 4) / 4, 0, 1), back = ease((hit - FateRules.FALLS - 7) / 8);
				hand = over.lerp(on, f * f).lerp(idle, back);
				pitch = -35 * (1 - f);
			}
		} else if (age < FateRules.LAID) {
			float lift = ease((age - 6) / 14), f = Mth.clamp((age - FateRules.LAID + 6) / 6, 0, 1);
			hand = idle.lerp(high, lift).lerp(down, f * f);
			pitch = -55 * lift * (1 - f);
		} else {
			hand = down.lerp(idle, ease((age - FateRules.LAID - 6) / 14));
			pitch = 0;
		}
		pose.pushPose();
		pose.translate(hand.x, hand.y + sink, hand.z);
		pose.mulPose(Axis.XP.rotationDegrees(pitch));
		model(EffectModels.FATE_HAND_R, pose, buffers, HAND, light);
		if (age < FateRules.LAID) {
			// under the palm, bigger and bigger
			float f = Mth.clamp((age - FateRules.LAID + 6) / 6, 0, 1), size = Mth.lerp(f * f, 4, CARD) * ease((age - 4) / 8);
			// first its face to the players, in front of his hand; then flat under it
			pose.mulPose(Axis.XP.rotationDegrees(-pitch - 90 * f));
			pose.translate(0, 0.4 * (1 - f), 2.1 * (1 - f) - 0.5 * f);
			model(EffectModels.FATE_RULES.get(t.rule.name()), pose, buffers, size, LightTexture.FULL_BRIGHT);
		}
		pose.popPose();
		pose.popPose();
	}

	private static float sway2(float now) {
		return Mth.sin(now * 0.09f + 1.3f);
	}

	private static void lamp(Table t, PoseStack pose, MultiBufferSource buffers, int light) {
		box(Blocks.BLACK_CONCRETE, pose, buffers, 0, -1.9, 0, 2.1f, 4.2f, 1.2f, light);
		box(Blocks.GOLD_BLOCK, pose, buffers, 0, 2.3, 0, 2.4f, 0.25f, 1.5f, light);
		box(t.light == 1 ? Blocks.RED_CONCRETE : Blocks.GRAY_CONCRETE, pose, buffers, 0, 0.45, 0.2, 1.4f, 1.4f, 1.2f, t.light == 1 ? LightTexture.FULL_BRIGHT : light);
		box(t.light == 0 ? Blocks.LIME_CONCRETE : Blocks.GRAY_CONCRETE, pose, buffers, 0, -1.45, 0.2, 1.4f, 1.4f, 1.2f, t.light == 0 ? LightTexture.FULL_BRIGHT : light);
	}

	private static void table(Table t, float now, float partial, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		float age = now - t.born, run = t.run(now), gone = Math.max(ease((run - t.ticks) / 10), t.leaves < 0 ? 0 : ease((now - t.leaves) / 8));
		if (gone >= 1) return;
		int light = FateFx.lit(FateFx.light(t.at.add(0, 1, 0)));
		if (age >= FateRules.LAID) {
			pose.pushPose();
			pose.translate(t.at.x - camera.x, t.at.y - camera.y + 0.09, t.at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - t.yaw));
			pose.mulPose(Axis.XP.rotationDegrees(-90));
			model(EffectModels.FATE_RULES.get(t.rule.name()), pose, buffers, CARD * (1 - gone), light);
			pose.popPose();
		}
		// round the edge, one after the other; and one after the other they go, like a clock
		float left = RING * (1 - Mth.clamp(run / t.ticks, 0, 1));
		for (int i = 0; i < RING; i++) {
			float in = ease((age - FateRules.LAID - i * 0.35f) / 5) * Mth.clamp(left - i, 0, 1) * (1 - gone);
			if (in <= 0) continue;
			Vec3 at = t.ring[i];
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y + 0.07 + (1 - in) * 1.2, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(-90 - 360f * i / RING));
			if (t.rule == Rule.LIGHT && t.light >= 0) box(t.light == 1 ? Blocks.RED_CONCRETE : Blocks.LIME_CONCRETE, pose, buffers, 0, -0.04, 0, 1.7f, 0.1f, 0.3f, LightTexture.FULL_BRIGHT);
			pose.mulPose(Axis.XP.rotationDegrees(90));
			model(EffectModels.FATE_RULES.get(t.rule.name()), pose, buffers, 1.5f * in, light);
			pose.popPose();
		}
		if (t.rule == Rule.LAVA) for (int i = 0; i < SPOTS; i++) {
			float in = ease((age - FateRules.LAID - i * 0.4f) / 8) * (1 - gone), s = in * (1.5f + 0.7f * Mth.sin(now * 0.05f + i * 1.7f));
			if (s > 0.05f) box(Blocks.MAGMA_BLOCK, pose, buffers, t.spots[i].x - camera.x, t.spots[i].y - camera.y - 0.02, t.spots[i].z - camera.z, s, 0.07f + (i % 5) * 0.004f, s, LightTexture.FULL_BRIGHT);
		}
		for (int i = 0; i < t.chairs.size(); i++) {
			float in = ease((now - t.chairsBorn - i * 2) / 6) * (t.chairsGone == 0 ? 1 : 1 - ease((now - t.chairsGone - 4) / 6)) * (1 - gone);
			if (in <= 0) continue;
			Vec3 at = t.chairs.get(i);
			boolean plays = t.chairsStop == 0;
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y + (plays ? Math.abs(Mth.sin((now + i * 4) * Mth.PI / 8)) * 0.3 : 0), at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(at.x - t.at.x, at.z - t.at.z) * Mth.RAD_TO_DEG)));
			if (plays) pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin((now + i * 4) * Mth.PI / 8) * 8));
			pose.translate(0, 0.62 * in, 0);
			model(EffectModels.FATE_CHAIR, pose, buffers, 1.24f * in, light);
			pose.popPose();
		}
		Minecraft mc = Minecraft.getInstance();
		if (t.rule == Rule.SEAT && t.seat >= 0 && mc.level != null && mc.level.getEntity(t.seat) instanceof LivingEntity e && e.isAlive() && !(e == mc.player && mc.options.getCameraType().isFirstPerson())) {
			Vec3 at = e.getPosition(partial).add(0, e.getBbHeight() + 0.95 + Mth.sin(now * 0.3f) * 0.08, 0);
			float in = ease((now - t.seatBorn) / 5) * (1 - gone);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - mc.gameRenderer.getMainCamera().getYRot()));
			pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(now * 0.9f) * 5));
			model(EffectModels.FATE_RULES.get(Rule.SEAT.name()), pose, buffers, 1.1f * in, LightTexture.FULL_BRIGHT);
			pose.popPose();
		}
	}
}
