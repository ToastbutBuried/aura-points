package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.ability.FateHouse;
import com.toast.aurapoints.ability.FateStates.S;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLivingEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. What Fate's lasting cards (ability/FateStates) look like on somebody: stone, gold and glass skins, lying down, the
 * treadmill, the thundercloud, the chain ... and the moves only the own client can make (mirrored keys, bouncing). Also the twin,
 * the doors, the flying weapon, the House of Cards and the two cards of Pick a Card. {@link FateFx} hands the packets on.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class FateBodies {

	private FateBodies() {
	}

	/** at = where they stood when it began. */
	private record State(int born, int until, boolean own, int other, Vec3 at, float yaw) {
	}

	private record Twin(int owner, int born) {
	}

	private record Door(Vec3 at, float yaw, int born, int ticks) {
	}

	private record Blade(Vec3 from, Vec3 to, int born, boolean back) {
	}

	private static final class House {
		final Vec3 at;
		final float yaw;
		final int born, until, all;
		int left;
		/** When each card fell out, 0 = still there. */
		final int[] fell;

		House(Vec3 at, float yaw, int ticks, int cards) {
			this.at = at;
			this.yaw = yaw;
			born = clock;
			until = clock + ticks;
			all = left = cards;
			fell = new int[cards];
		}
	}

	private static final class Offered {
		final Vec3 at;
		final float yaw;
		final Card card;
		final int born, until;
		/** 0 = still open, 1 = taken, 2 = left over; since when. */
		int fate, since;

		Offered(Vec3 at, float yaw, int ticks, Card card) {
			this.at = at;
			this.yaw = yaw;
			this.card = card;
			born = clock;
			until = clock + ticks;
		}
	}

	/** Bring Down the House: a card out of the wall on its way to someone. */
	private record Shard(Vec3 from, int to, int born, Card card) {
	}

	private static final List<Shard> SHARDS = new ArrayList<>();
	private static int clock;
	private static final Map<Integer, EnumMap<S, State>> ON = new HashMap<>();
	/** Away on a Short Trip, and whether they were invisible before. */
	private static final Map<Integer, Boolean> AWAY = new HashMap<>();
	private static final Map<Integer, Twin> TWINS = new HashMap<>();
	private static final Map<Integer, RemotePlayer> COPIES = new HashMap<>();
	private static final List<Door> DOORS = new ArrayList<>();
	private static final Map<Integer, Blade> BLADES = new HashMap<>();
	private static final Map<Integer, House> HOUSES = new HashMap<>();
	private static final Map<Integer, Offered[]> OFFERS = new HashMap<>();

	private static State get(Entity e, S s) {
		var all = ON.isEmpty() ? null : ON.get(e.getId());
		return all == null ? null : all.get(s);
	}

	static boolean onPacket(int id, String[] p) {
		switch (p[0]) {
			case "state" -> {
				S s = S.valueOf(p[1]);
				int ticks = Integer.parseInt(p[2]);
				var all = ON.computeIfAbsent(id, k -> new EnumMap<>(S.class));
				Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
				if (ticks <= 0) all.remove(s);
				else all.put(s, new State(clock, clock + ticks, p[3].equals("1"), Integer.parseInt(p[4]), e == null ? Vec3.ZERO : e.position(), e instanceof LivingEntity who ? who.yBodyRot : 0));
				if (all.isEmpty()) ON.remove(id);
			}
			case "twin" -> TWINS.put(id, new Twin(Integer.parseInt(p[1]), clock));
			case "door" -> DOORS.add(new Door(vec(p, 1), Float.parseFloat(p[4]), clock, Integer.parseInt(p[5])));
			case "blade" -> {
				Blade was = BLADES.get(id);
				Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
				Vec3 from = was != null ? was.to : e != null ? e.position().add(0, 1.2, 0) : null;
				if (from == null) break;
				BLADES.put(id, p[1].equals("back") ? new Blade(from, from, clock, true) : new Blade(from, vec(p, 1), clock, false));
			}
			case "house" -> HOUSES.put(id, new House(vec(p, 1), Float.parseFloat(p[4]), Integer.parseInt(p[5]), Integer.parseInt(p[6])));
			case "housecard" -> {
				House h = HOUSES.get(id);
				if (h == null) break;
				// from the top, not in a row
				for (h.left = Math.max(0, Integer.parseInt(p[1])); standing(h) > h.left; ) h.fell[next(h)] = clock;
			}
			case "housefalls" -> {
				House h = HOUSES.remove(id);
				if (h == null) break;
				int n = 1, cols = Math.max(1, Mth.ceil(h.all / 2f));
				float yaw = h.yaw * Mth.DEG_TO_RAD;
				for (int i = 0; i < h.all && n < p.length; i++) {
					if (h.fell[i] != 0) continue;
					double side = (i % cols - (cols - 1) / 2.0) * 4.4 / cols;
					SHARDS.add(new Shard(h.at.add(Mth.cos(yaw) * side, 0.74 + i / cols * 1.42, Mth.sin(yaw) * side), Integer.parseInt(p[n]), clock + (n - 1) * 2, Card.values()[(i * 5 + h.born) % Card.values().length]));
					n++;
				}
			}
			case "offer" -> {
				Offered[] two = OFFERS.computeIfAbsent(id, k -> new Offered[2]);
				two[Integer.parseInt(p[1])] = new Offered(vec(p, 2), Float.parseFloat(p[5]), Integer.parseInt(p[6]), Card.valueOf(p[7]));
			}
			case "picked" -> {
				Offered[] two = OFFERS.get(id);
				int took = Integer.parseInt(p[1]);
				for (int i = 0; two != null && i < 2; i++) if (two[i] != null) {
					two[i].fate = i == took ? 1 : 2;
					two[i].since = clock;
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static Vec3 vec(String[] p, int i) {
		return new Vec3(Double.parseDouble(p[i]), Double.parseDouble(p[i + 1]), Double.parseDouble(p[i + 2]));
	}

	private static int standing(House h) {
		int n = 0;
		for (int f : h.fell) if (f == 0) n++;
		return n;
	}

	private static int next(House h) {
		int[] order = {7, 5, 9, 6, 8, 2, 0, 4, 1, 3};
		for (int i : order) if (i < h.fell.length && h.fell[i] == 0) return i;
		for (int i = 0; i < h.fell.length; i++) if (h.fell[i] == 0) return i;
		return 0;
	}

	// ---------------------------------------------------------------
	// Ticks and the own movement
	// ---------------------------------------------------------------

	private static double fell;

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		clock++;
		Minecraft mc = Minecraft.getInstance();
		var level = mc.level;
		if (level == null) {
			ON.clear();
			AWAY.clear();
			TWINS.clear();
			COPIES.clear();
			DOORS.clear();
			BLADES.clear();
			HOUSES.clear();
			OFFERS.clear();
			SHARDS.clear();
			return;
		}
		if (!ON.isEmpty()) {
			ON.values().forEach(m -> m.values().removeIf(s -> clock > s.until));
			ON.entrySet().removeIf(e -> e.getValue().isEmpty() || level.getEntity(e.getKey()) == null);
			// running and not getting anywhere
			for (var e : ON.entrySet()) if (e.getValue().containsKey(S.TREADMILL) && level.getEntity(e.getKey()) instanceof LivingEntity who && who != mc.player) who.walkAnimation.update(1.1f, 0.5f);
		}
		// gone means no shadow either
		for (int id : ON.keySet()) if (ON.get(id).containsKey(S.GONE) && !AWAY.containsKey(id) && level.getEntity(id) instanceof LivingEntity who) {
			AWAY.put(id, who.isInvisible());
			who.setInvisible(true);
		}
		AWAY.entrySet().removeIf(a -> {
			var all = ON.get(a.getKey());
			if (all != null && all.containsKey(S.GONE)) return false;
			if (level.getEntity(a.getKey()) instanceof LivingEntity who) who.setInvisible(a.getValue());
			return true;
		});
		SHARDS.removeIf(s -> clock - s.born >= FateHouse.FALL);
		DOORS.removeIf(d -> clock - d.born > d.ticks + 6);
		BLADES.entrySet().removeIf(b -> clock - b.getValue().born > 30 || b.getValue().back && clock - b.getValue().born > 8);
		HOUSES.values().removeIf(h -> clock > h.until + 12 || h.left <= 0 && clock - h.fell[3 % h.fell.length] > 14);
		OFFERS.values().removeIf(two -> (two[0] == null || over(two[0])) && (two[1] == null || over(two[1])));
		TWINS.entrySet().removeIf(t -> level.getEntity(t.getKey()) == null && clock - t.getValue().born > 40);
		COPIES.entrySet().removeIf(c -> !TWINS.containsKey(c.getKey()) || c.getValue().level() != level);
		COPIES.forEach((id, copy) -> {
			if (!(level.getEntity(id) instanceof LivingEntity who)) return;
			double dx = who.getX() - who.xo, dz = who.getZ() - who.zo;
			copy.walkAnimation.update(Math.min(1, (float) Math.sqrt(dx * dx + dz * dz) * 4), 0.4f);
			copy.tickCount++;
		});
		LocalPlayer me = mc.player;
		if (me == null) return;
		State rubber = get(me, S.RUBBER), belt = get(me, S.TREADMILL);
		Vec3 m = me.getDeltaMovement();
		if (rubber != null && rubber.own && !me.isShiftKeyDown() && !me.getAbilities().flying) {
			if (me.onGround() && fell < -0.35) me.setDeltaMovement(m.x * 1.15, Math.min(1.5, -fell * 0.85), m.z * 1.15);
			else if (me.horizontalCollision && !me.onGround()) {
				Vec3 back = me.getLookAngle().multiply(-0.5, 0, -0.5);
				me.setDeltaMovement(back.x, Math.max(0.35, m.y), back.z);
			}
		}
		if (belt != null && belt.own && me.onGround() && !me.isShiftKeyDown()) {
			float yaw = me.getYRot() * Mth.DEG_TO_RAD;
			me.setDeltaMovement(m.x * 0.6 - Mth.sin(yaw) * 0.22, m.y, m.z * 0.6 + Mth.cos(yaw) * 0.22);
		}
		fell = me.getDeltaMovement().y;
	}

	private static boolean over(Offered o) {
		return clock > o.until || o.fate != 0 && clock - o.since > 9;
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		LocalPlayer me = Minecraft.getInstance().player;
		if (me == null || ON.isEmpty()) return;
		State mirror = get(me, S.MIRROR);
		if (mirror == null || mirror.own) return;
		var in = event.getInput();
		in.forwardImpulse = -in.forwardImpulse;
		in.leftImpulse = -in.leftImpulse;
		boolean up = in.up, left = in.left;
		in.up = in.down;
		in.down = up;
		in.left = in.right;
		in.right = left;
	}

	/** Butterfingers: the weapon is somewhere else (mixin/ItemInHandRendererMixin). */
	public static boolean handEmpty(LivingEntity e, ItemStack stack) {
		return !ON.isEmpty() && get(e, S.BUTTER) != null && stack == e.getMainHandItem();
	}

	// ---------------------------------------------------------------
	// Their bodies
	// ---------------------------------------------------------------

	private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("textures/block/stone.png"), GOLD = ResourceLocation.withDefaultNamespace("textures/block/gold_block.png"),
			PANE = ResourceLocation.withDefaultNamespace("textures/block/light_blue_stained_glass.png");
	private static boolean redrawing;

	/** Everything of a body in one block's texture, repeated small enough to look like that block. */
	private record Skin(MultiBufferSource buffers, ResourceLocation texture, boolean clear) implements MultiBufferSource {
		@Override
		public VertexConsumer getBuffer(RenderType type) {
			// what they hold stays what it is (its texture is the whole atlas)
			if (type.format() != DefaultVertexFormat.NEW_ENTITY || type.toString().contains("textures/atlas")) return buffers.getBuffer(type);
			return new Repeat(buffers.getBuffer(clear ? RenderType.entityTranslucent(texture) : RenderType.entityCutoutNoCull(texture)));
		}
	}

	private record Repeat(VertexConsumer to) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			to.setColor(r, g, b, a);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			to.setUv(u * 4, v * 4);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			to.setUv2(u, v);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			to.setNormal(x, y, z);
			return this;
		}
	}

	@SubscribeEvent
	public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
		if (redrawing || ON.isEmpty() && TWINS.isEmpty()) return;
		LivingEntity e = event.getEntity();
		if (get(e, S.GONE) != null) {
			event.setCanceled(true);
			return;
		}
		Twin twin = TWINS.get(e.getId());
		if (twin != null && twin(event, e, twin)) return;
		State stone = get(e, S.STATUE), gold = get(e, S.GOLDEN), glass = get(e, S.GLASS), flat = get(e, S.FLOORED), rubber = get(e, S.RUBBER);
		if (stone == null && gold == null && glass == null && flat == null && rubber == null) return;
		event.setCanceled(true);
		float partial = event.getPartialTick(), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource buffers = event.getMultiBufferSource();
		if (stone != null) buffers = new Skin(buffers, STONE, false);
		else if (gold != null) buffers = new Skin(buffers, GOLD, false);
		else if (glass != null) buffers = new Skin(buffers, PANE, true);
		pose.pushPose();
		if (flat != null) {
			// over backwards, and up again at the end
			float t = Math.min(ease((now - flat.born) / 6), ease((flat.until - now) / 6)), yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot) * Mth.DEG_TO_RAD;
			pose.translate(0, 0.14 * t, 0);
			pose.mulPose(new Quaternionf().rotationAxis(-t * Mth.HALF_PI, new Vector3f(Mth.cos(yaw), 0, Mth.sin(yaw))));
		}
		if (rubber != null) {
			float s = 0.13f * Mth.sin(now * 0.8f) * (e.onGround() ? 0.6f : 1.4f);
			pose.scale(1 - s * 0.6f, 1 + s, 1 - s * 0.6f);
		}
		redraw(event.getRenderer(), e, partial, pose, buffers, event.getPackedLight());
		pose.popPose();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void redraw(LivingEntityRenderer renderer, LivingEntity e, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
		redrawing = true;
		try {
			renderer.render(e, Mth.rotLerp(partial, e.yRotO, e.getYRot()), partial, pose, buffers, light);
		} finally {
			redrawing = false;
		}
	}

	private static boolean twin(RenderLivingEvent.Pre<?, ?> event, LivingEntity e, Twin twin) {
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.level.getEntity(twin.owner) instanceof AbstractClientPlayer who)) return false;
		RemotePlayer c = COPIES.computeIfAbsent(e.getId(), id -> new RemotePlayer(mc.level, who.getGameProfile()));
		event.setCanceled(true);
		c.setPos(e.position());
		c.xo = c.xOld = e.xo;
		c.yo = c.yOld = e.yo;
		c.zo = c.zOld = e.zo;
		c.yBodyRot = e.yBodyRot;
		c.yBodyRotO = e.yBodyRotO;
		c.yHeadRot = e.yHeadRot;
		c.yHeadRotO = e.yHeadRotO;
		c.setXRot(e.getXRot());
		c.xRotO = e.xRotO;
		c.hurtTime = e.hurtTime;
		c.hurtDuration = e.hurtDuration;
		c.attackAnim = e.attackAnim;
		c.oAttackAnim = e.oAttackAnim;
		c.swingingArm = e.swingingArm;
		for (EquipmentSlot s : EquipmentSlot.values()) if (c.getItemBySlot(s) != who.getItemBySlot(s)) c.setItemSlot(s, who.getItemBySlot(s));
		if (mc.getEntityRenderDispatcher().getRenderer(c) instanceof LivingEntityRenderer<?, ?> r) redraw(r, c, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
		return true;
	}

	// ---------------------------------------------------------------
	// What is round them
	// ---------------------------------------------------------------

	private static float ease(float t) {
		return FateFx.ease(t);
	}

	/** A block squeezed into a box: middle of its foot at x, y, z. */
	private static void box(PoseStack pose, MultiBufferSource buffers, Block block, double x, double y, double z, float w, float h, float d, int light) {
		pose.pushPose();
		pose.translate(x, y, z);
		pose.scale(w, h, d);
		pose.translate(-0.5, 0, -0.5);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	private static void item(PoseStack pose, MultiBufferSource buffers, ItemStack stack, float size, int light) {
		pose.pushPose();
		pose.scale(size, size, size);
		Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, Minecraft.getInstance().level, 0);
		pose.popPose();
	}

	/** The same number for the same i, 0 to 1. */
	private static float some(int i) {
		return Mth.frac(Mth.sin(i * 12.9898f) * 43758.547f);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		if (ON.isEmpty() && DOORS.isEmpty() && BLADES.isEmpty() && HOUSES.isEmpty() && OFFERS.isEmpty() && SHARDS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		boolean eyes = mc.options.getCameraType().isFirstPerson();
		ON.forEach((id, all) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e)) return;
			Vec3 at = e.getPosition(partial);
			int light = FateFx.light(at.add(0, 1, 0));
			boolean mine = eyes && e == mc.player;
			all.forEach((s, o) -> {
				float in = Math.min(ease((now - o.born) / 5), ease((o.until - now) / 5));
				pose.pushPose();
				pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
				draw(s, o, e, pose, buffers, now, partial, in, light, mine);
				pose.popPose();
			});
		});
		for (Door d : DOORS) door(d, now, pose, buffers, camera);
		BLADES.forEach((id, b) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e)) return;
			float t = ease((now - b.born) / (b.back ? 8 : 6));
			Vec3 at = b.from.lerp(b.back ? e.getPosition(partial).add(0, 1.1, 0) : b.to, t);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(now * 47));
			pose.mulPose(Axis.XP.rotationDegrees(90));
			item(pose, buffers, weapon(e), 1.1f, FateFx.lit(FateFx.light(at)));
			pose.popPose();
		});
		for (Shard s : SHARDS) {
			float t = Mth.clamp((now - s.born) / FateHouse.FALL, 0, 1);
			Entity e = mc.level.getEntity(s.to);
			Vec3 to = e == null ? s.from : e.getPosition(partial).add(0, e.getBbHeight() * 0.6, 0), at = s.from.lerp(to, t * t).add(0, Mth.sin(t * Mth.PI) * 0.9, 0);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(s.born * 40 + t * 300));
			pose.mulPose(Axis.XP.rotationDegrees(t * 420));
			FateFx.card(s.card, pose, buffers, 1.42f - 0.7f * t, FateFx.lit(FateFx.light(at)));
			pose.popPose();
		}
		HOUSES.values().forEach(h -> house(h, now, pose, buffers, camera));
		OFFERS.forEach((id, two) -> {
			for (Offered o : two) if (o != null && !over(o)) offered(o, id, now, partial, pose, buffers, camera);
		});
		buffers.endBatch();
	}

	private static ItemStack weapon(LivingEntity e) {
		return e.getMainHandItem().isEmpty() ? new ItemStack(Items.IRON_SWORD) : e.getMainHandItem();
	}

	/** One state of {@code e}, the origin at their feet. */
	private static void draw(S s, State o, LivingEntity e, PoseStack pose, MultiBufferSource buffers, float now, float partial, float in, int light, boolean mine) {
		float high = e.getBbHeight(), wide = Math.max(0.6f, e.getBbWidth()), yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
		switch (s) {
			case TREADMILL -> {
				pose.mulPose(Axis.YP.rotationDegrees(-yaw));
				float w = (wide + 0.5f) * in, len = (wide + 1.3f) * in;
				box(pose, buffers, Blocks.GRAY_CONCRETE, 0, 0.01, 0, w, 0.1f, len, light);
				for (int i = 0; i < 6; i++) box(pose, buffers, Blocks.BLACK_CONCRETE, 0, 0.1, (0.5 - Mth.frac(i / 6f + now * 0.09f)) * (len - 0.1), w * 0.86f, 0.02f, 0.08f, light);
				for (int side = -1; side <= 1; side += 2) {
					box(pose, buffers, Blocks.LIGHT_GRAY_CONCRETE, side * w / 2, 0.01, 0, 0.1f, 0.16f, len + 0.06f, light);
					if (!mine) box(pose, buffers, Blocks.LIGHT_GRAY_CONCRETE, side * w / 2, 0.1, len / 2 - 0.08, 0.07f, high * 0.55f * in, 0.07f, light);
				}
				if (!mine) box(pose, buffers, Blocks.RED_CONCRETE, 0, 0.1 + high * 0.55f * in, len / 2 - 0.08, w + 0.08f, 0.09f, 0.12f, light);
			}
			case FLOAT -> {
				float w = (wide + 0.9f) * in;
				box(pose, buffers, Blocks.IRON_BLOCK, 0, -0.16, 0, w, 0.12f, w, light);
				box(pose, buffers, Blocks.RED_WOOL, 0, -0.045, 0, w * 0.85f, 0.03f, w * 0.85f, light);
				for (int i = 0; i < 4; i++) box(pose, buffers, Blocks.GOLD_BLOCK, (i % 2 - 0.5) * (w - 0.08), -0.05, (i / 2 - 0.5) * (w - 0.08), 0.07f, (mine ? 0.5f : 0.95f) * in, 0.07f, light);
			}
			case CLOUD -> {
				double y = high + 1.0 + Mth.sin(now * 0.09f) * 0.06;
				if (mine) y += 0.6;
				boolean flash = (now - o.born) % 30 < 3 && now - o.born > 20;
				int l = flash ? LightTexture.FULL_BRIGHT : light;
				Block wool = flash ? Blocks.WHITE_WOOL : Blocks.GRAY_WOOL;
				box(pose, buffers, wool, 0, y, 0, 1.25f * in, 0.34f * in, 0.8f * in, l);
				box(pose, buffers, wool, -0.25, y + 0.2, 0.05, 0.62f * in, 0.36f * in, 0.6f * in, l);
				box(pose, buffers, Blocks.LIGHT_GRAY_WOOL, 0.26, y + 0.16, -0.04, 0.5f * in, 0.3f * in, 0.52f * in, l);
			}
			case SUN -> {
				if (mine) break;
				pose.translate(0, high + 0.75 + Mth.sin(now * 0.08f) * 0.05, 0);
				pose.mulPose(Axis.YP.rotationDegrees(now * 2));
				box(pose, buffers, Blocks.YELLOW_CONCRETE, 0, -0.17, 0, 0.34f * in, 0.34f * in, 0.34f * in, LightTexture.FULL_BRIGHT);
				for (int i = 0; i < 8; i++) {
					pose.mulPose(Axis.ZP.rotationDegrees(45));
					box(pose, buffers, Blocks.ORANGE_CONCRETE, 0, 0.25 + 0.03 * Mth.sin(now * 0.2f + i * Mth.PI), 0, 0.07f * in, 0.15f * in, 0.07f * in, LightTexture.FULL_BRIGHT);
				}
			}
			case PUFFER, SALMON -> {
				ItemStack fish = new ItemStack(s == S.PUFFER ? Items.PUFFERFISH : Items.COOKED_SALMON);
				for (int i = 0; i < 16; i++) {
					float age = now - o.born - i * 1.1f;
					if (age < 0) continue;
					int round = (int) (age / 16), k = i * 31 + round * 7;
					float t = (age % 16) / 14, a = some(k) * Mth.TWO_PI, r = Mth.sqrt(some(k + 5)) * 1.9f;
					if (now > o.until - 3 && t < 0.2f) continue;
					pose.pushPose();
					// down, then one flop on the ground
					double y = t < 0.8f ? 4.6 * (1 - t * t / 0.64) : 0.25 * Mth.sin((t - 0.8f) / 0.35f * Mth.PI);
					pose.translate(Mth.cos(a) * r, 0.15 + y, Mth.sin(a) * r);
					pose.mulPose(Axis.YP.rotationDegrees(some(k + 9) * 360));
					pose.mulPose(Axis.ZP.rotationDegrees(age * 23));
					item(pose, buffers, fish, 0.65f, light);
					pose.popPose();
				}
			}
			case SPOTLIGHT -> {
				if (mine) break;
				// colors only: anything that writes depth would hide what is inside the light
				VertexConsumer to = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
				var at = pose.last();
				float top = high + 3.4f, r0 = 0.12f, r1 = (wide * 0.75f + 0.55f) * in;
				for (int i = 0; i < 16; i++) {
					float a = i * Mth.TWO_PI / 16, b = (i + 1) * Mth.TWO_PI / 16;
					float ax = Mth.cos(a), az = Mth.sin(a), bx = Mth.cos(b), bz = Mth.sin(b);
					beam(to, at, ax * r0, top, az * r0, 130);
					beam(to, at, bx * r0, top, bz * r0, 130);
					beam(to, at, bx * r1, 0.03f, bz * r1, 35);
					beam(to, at, ax * r1, 0.03f, az * r1, 35);
					beam(to, at, 0, 0.04f, 0, 90);
					beam(to, at, ax * r1, 0.04f, az * r1, 60);
					beam(to, at, bx * r1, 0.04f, bz * r1, 60);
					beam(to, at, 0, 0.04f, 0, 90);
				}
				box(pose, buffers, Blocks.BLACK_CONCRETE, 0, top - 0.05, 0, 0.36f * in, 0.4f * in, 0.36f * in, light);
			}
			case CUFFED -> {
				if (!(Minecraft.getInstance().level.getEntity(o.other) instanceof LivingEntity other)) break;
				Vec3 a = new Vec3(0, high * 0.5, 0), b = other.getPosition(partial).add(0, other.getBbHeight() * 0.5, 0).subtract(e.getPosition(partial)), way = b.subtract(a);
				double far = way.length();
				if (far < 0.4 || far > 30) break;
				int n = Math.max(1, (int) Math.ceil(far / 0.55));
				Vec3 last = a;
				for (int i = 1; i <= n; i++) {
					double t = i / (double) n, sag = Math.max(0, 0.9 - far * 0.12);
					Vec3 next = a.add(way.scale(t)).add(0, -4 * sag * t * (1 - t), 0), step = next.subtract(last);
					pose.pushPose();
					pose.translate(last.x, last.y, last.z);
					pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) step.x, (float) step.y, (float) step.z));
					box(pose, buffers, Blocks.CHAIN, 0, 0, 0, 0.9f, (float) step.length(), 0.9f, FateFx.lit(light));
					pose.popPose();
					last = next;
				}
			}
			case BUTTER -> {
				if (o.own) break;
				// up in an arc, onto the ground, and back into the hand at the end
				float t = Mth.clamp((now - o.born) / 11, 0, 1), back = ease(1 - (o.until - now) / 6);
				Vec3 off = o.at.subtract(e.getPosition(partial)).add(Mth.cos(o.yaw * Mth.DEG_TO_RAD) * -1.5 * t, high * 0.6 * (1 - t) + 4.4 * t * (1 - t) + 0.05, Mth.sin(o.yaw * Mth.DEG_TO_RAD) * -1.5 * t);
				off = off.lerp(new Vec3(0, high * 0.6, 0), back);
				pose.translate(off.x, off.y, off.z);
				if (t < 1 || back > 0) pose.mulPose(Axis.YP.rotationDegrees(now * 40));
				pose.mulPose(Axis.XP.rotationDegrees(90));
				if (!e.getMainHandItem().isEmpty()) item(pose, buffers, e.getMainHandItem(), 1.0f, light);
			}
			case HORNS -> {
				if (mine) break;
				pose.translate(0, e.getEyeHeight() - 0.12, 0);
				pose.mulPose(Axis.YP.rotationDegrees(-e.getViewYRot(partial)));
				pose.mulPose(Axis.XP.rotationDegrees(e.getViewXRot(partial) * 0.7f));
				for (int side = -1; side <= 1; side += 2) {
					pose.pushPose();
					pose.translate(side * 0.17, 0.34, 0.08);
					pose.mulPose(Axis.ZP.rotationDegrees(-side * 14));
					for (int i = 0; i < 4; i++) {
						pose.mulPose(Axis.XP.rotationDegrees(-20));
						float w = (0.13f - i * 0.025f) * in;
						box(pose, buffers, Blocks.BONE_BLOCK, 0, 0, 0, w, 0.17f * in, w, light);
						pose.translate(0, 0.14, 0);
					}
					pose.popPose();
				}
			}
			case PRIVATE -> {
				float h = (mine || !o.own ? 0.55f : high + 0.25f) * in, r = wide / 2 + 0.75f;
				for (int i = 0; i < 12; i++) {
					pose.pushPose();
					pose.mulPose(Axis.YP.rotationDegrees(i * 30 + now * 0.7f));
					pose.translate(0, 0, r + 0.05 * Mth.sin(now * 0.12f + i * 2));
					box(pose, buffers, i % 2 == 0 ? Blocks.RED_WOOL : Blocks.NETHER_WART_BLOCK, 0, 0.02, 0, 0.42f, h, 0.05f, light);
					pose.popPose();
				}
			}
			case MIRROR, REVERSE, MIDAS, GLASS -> {
				if (!o.own || mine) break;
				pose.translate(0, high * 0.6, 0);
				pose.mulPose(Axis.YP.rotationDegrees(now * 4 + s.ordinal() * 90));
				pose.translate(0, Mth.sin(now * 0.08f) * 0.12, wide / 2 + 0.55);
				Card c = s == S.MIRROR ? Card.MIRROR_WORLD : s == S.REVERSE ? Card.REVERSE : s == S.MIDAS ? Card.MIDAS : Card.GLASS_CANNON;
				FateFx.card(c, pose, buffers, 0.4f * in, FateFx.lit(light));
			}
			default -> {
			}
		}
	}

	private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

	private static void beam(VertexConsumer to, PoseStack.Pose at, float x, float y, float z, int alpha) {
		to.addVertex(at, x, y, z).setColor(255, 226, 110, alpha).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(at, 0, 1, 0);
	}

	private static void door(Door d, float now, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		float age = now - d.born, s = Math.min(ease(age / 3), ease((d.ticks + 6 - age) / 5));
		if (s <= 0) return;
		int light = FateFx.lit(FateFx.light(d.at.add(0, 1, 0)));
		pose.pushPose();
		pose.translate(d.at.x - camera.x, d.at.y - camera.y, d.at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - d.yaw));
		pose.scale(s, s, s);
		// dark behind it, a frame round it, the door swinging open
		box(pose, buffers, Blocks.BLACK_CONCRETE, 0, 0, -0.62, 1.0f, 2.0f, 0.04f, light);
		for (int side = -1; side <= 1; side += 2) box(pose, buffers, Blocks.DARK_OAK_PLANKS, side * 0.56, 0, -0.55, 0.13f, 2.12f, 0.2f, light);
		box(pose, buffers, Blocks.DARK_OAK_PLANKS, 0, 2.0, -0.55, 1.25f, 0.13f, 0.2f, light);
		pose.translate(-0.5, 0, -0.5);
		pose.mulPose(Axis.YP.rotationDegrees(-105 * Math.min(ease((age - 2) / 5), ease((d.ticks - age) / 4))));
		for (int i = 0; i < 2; i++) {
			BlockState half = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, i == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
			pose.pushPose();
			// its panel lies at the south side of the block: onto the hinge
			pose.translate(0, i, -0.9);
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(half, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
		}
		pose.popPose();
	}

	/** Ten big cards in a folding screen, two rows of five; one falls out for every hit it stopped. */
	private static void house(House h, float now, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		Card[] deck = Card.values();
		int light = FateFx.lit(FateFx.light(h.at.add(0, 1.2, 0)));
		pose.pushPose();
		pose.translate(h.at.x - camera.x, h.at.y - camera.y, h.at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(-h.yaw));
		int cols = Math.max(1, Mth.ceil(h.all / 2f));
		float w = 4.4f / cols;
		for (int i = 0; i < h.all; i++) {
			int col = i % cols, row = i / cols;
			float in = ease((now - h.born - i * 0.9f) / 6), out = h.fell[i] == 0 ? Math.max(0, now - h.until) : now - h.fell[i];
			if (in <= 0 || out > 12) continue;
			pose.pushPose();
			float drop = out * out * 0.035f;
			pose.translate((col - (cols - 1) / 2f) * w, Math.max(0.1, 0.74 + row * 1.42 - drop + (1 - in) * -0.8), out * 0.06 * (i % 2 == 0 ? 1 : -1));
			pose.mulPose(Axis.YP.rotationDegrees((col % 2 == 0 ? 22 : -22) + (1 - in) * 180));
			pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(now * 0.07f + i) * 1.2f + out * 9 * (i % 2 == 0 ? 1 : -1)));
			FateFx.card(deck[(i * 5 + h.born) % deck.length], pose, buffers, 1.42f * in * (1 - ease((out - 7) / 5)), light);
			pose.popPose();
		}
		pose.popPose();
	}

	/** Backs to whoever has to choose, faces to the dealer. */
	private static void offered(Offered o, int dealer, float now, float partial, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		float in = ease((now - o.born) / 6), t = o.fate == 0 ? 0 : ease((now - o.since) / 9);
		float yaw = o.yaw * Mth.DEG_TO_RAD;
		Vec3 at = o.at;
		if (o.fate == 1) at = at.add(new Vec3(Mth.sin(yaw), -0.3, -Mth.cos(yaw)).scale(1.6 * t));
		else if (o.fate == 2 && Minecraft.getInstance().level.getEntity(dealer) instanceof LivingEntity e) at = at.lerp(e.getPosition(partial).add(0, 1.2, 0), t);
		pose.pushPose();
		pose.translate(at.x - camera.x, at.y - camera.y + Mth.sin(now * 0.12f + (float) o.at.x) * 0.04, at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(-o.yaw + (1 - in) * 360 + (o.fate == 1 ? t * 180 : 0)));
		FateFx.card(o.card, pose, buffers, 0.8f * in * (1 + (o.fate == 1 ? 0.5f * Mth.sin(t * Mth.PI) : 0)) * (1 - ease((t - 0.6f) / 0.4f)), FateFx.lit(FateFx.light(at)));
		pose.popPose();
	}
}
