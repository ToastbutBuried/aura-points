package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.FateCards;
import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLivingEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything you see of Fate's cards (ability/Fate, FateCards): the card at someone's left hand, the thrown one, what
 * falls out of the sky, who is a chicken or sits in a boat, the coin, the countdown. The server only says what happens.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class FateFx {

	private FateFx() {
	}

	/** Something that belongs to an entity for a while: until = the tick it ends. */
	private record Timed(int born, int until, String what) {
	}

	private record Held(Card card, int born) {
	}

	private record Flying(Card card, Vec3 from, Vec3 dir, double speed, int born) {
	}

	private static final class Falling {
		final int over;
		final String kind;
		final BlockState block;
		final float height, yaw;
		final int fall, stays, born;
		Vec3 at, atO;

		Falling(int over, String kind, Vec3 at, float height, int fall, int stays, float yaw) {
			this.over = over;
			this.kind = kind;
			this.at = atO = at;
			this.height = height;
			this.fall = Math.max(1, fall);
			this.stays = stays;
			this.yaw = yaw;
			born = clock;
			block = kind.equals("piano") ? null : block(kind);
		}
	}

	private record Table(Card card, Vec3 at, float yaw, int born) {
	}

	private static int clock;
	private static final Map<Integer, Held> HELD = new HashMap<>();
	private static final Map<Integer, Flying> FLYING = new HashMap<>();
	private static final Map<Integer, Held> PLAYED = new HashMap<>();
	private static final List<Falling> FALLING = new ArrayList<>();
	private static final List<Table> TABLES = new ArrayList<>();
	private static final Map<Integer, Timed> HATS = new HashMap<>(), CHICKENS = new HashMap<>(), BOATS = new HashMap<>(), COINS = new HashMap<>(), DOOMS = new HashMap<>(), WARDS = new HashMap<>();
	private static final List<Map<Integer, Timed>> TIMED = List.of(HATS, CHICKENS, BOATS, COINS, DOOMS, WARDS);
	/** The bodies that are drawn instead, never in the world. */
	private static final Map<Integer, Chicken> COOP = new HashMap<>();
	private static Boat boat;

	/** Turn Over: since when a card is upside down (negative = the right way up again). */
	private static final Map<Integer, Integer> TURNED = new HashMap<>();
	/** Raised: their next card counts double. */
	private static final java.util.Set<Integer> RAISED = new java.util.HashSet<>();
	/** Only your own: what is up the sleeve, and the cards to choose from. */
	private static Card sleeve;
	private static final List<Card> CHOICE = new ArrayList<>();
	private static int at, opened;

	/** The mouse wheel while there is something to choose: true = it turned to the next card, the hotbar stays (mixin/InventoryScrollMixin). */
	public static boolean scroll(net.minecraft.world.entity.player.Inventory inv, double direction) {
		var me = Minecraft.getInstance().player;
		if (CHOICE.isEmpty() || me == null || inv != me.getInventory() || direction == 0) return false;
		at = Math.floorMod(at - (int) Math.signum(direction), CHOICE.size());
		com.toast.aurapoints.shim.neoforge.network.PacketDistributor.sendToServer(new com.toast.aurapoints.network.AbilityKeyPacket(com.toast.aurapoints.network.AbilityKeyPacket.FATE_PICK + at, true));
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(AuraSounds.FATE_SCROLL.value(), 1.0f, 1.0f));
		name();
		return true;
	}

	private static void name() {
		Card c = CHOICE.get(at);
		Minecraft.getInstance().gui.setOverlayMessage(net.minecraft.network.chat.Component.literal(c.title).withStyle(s -> s.withColor(c.rgb).withBold(true))
				.append(net.minecraft.network.chat.Component.literal(" " + (at + 1) + "/" + CHOICE.size() + "  scroll, then press the card key").withStyle(s -> s.withColor(0xC8C8D0).withBold(false))), false);
	}

	/** How far round a turned card is, in degrees. */
	private static float turned(int id, float now) {
		Integer since = TURNED.get(id);
		if (since == null) return 0;
		float t = ease((now - Math.abs(since)) / 6);
		return since >= 0 ? 180 * t : 180 * (1 - t);
	}

	/** Raised cards can hardly wait. */
	private static void raised(PoseStack pose, int id, float now) {
		if (!RAISED.contains(id)) return;
		float s = 1.18f + 0.06f * Mth.sin(now * 0.5f);
		pose.scale(s, s, s);
		pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(now * 1.7f) * 3));
	}

	private static final int REVEAL = 8, PLAY = 9, TABLE = 22;

	private static BlockState block(String id) {
		ResourceLocation at = ResourceLocation.tryParse(id);
		return at == null ? null : BuiltInRegistries.BLOCK.get(at).defaultBlockState();
	}

	private static void timed(Map<Integer, Timed> map, int id, int ticks, String what) {
		if (ticks <= 0) map.remove(id);
		else map.put(id, new Timed(clock, clock + ticks, what));
	}

	static void onPacket(int id, String text) {
		String[] p = text.split(",");
		try {
			switch (p[0]) {
				case "draw" -> {
					HELD.put(id, new Held(Card.valueOf(p[1]), clock));
					TURNED.remove(id);
				}
				case "hold" -> {
					if (p.length > 2 && p[2].equals("1")) TURNED.putIfAbsent(id, clock - 20);
					else TURNED.remove(id);
					if (p[1].equals("none")) HELD.remove(id);
					else if (!HELD.containsKey(id) || HELD.get(id).card != Card.valueOf(p[1])) HELD.put(id, new Held(Card.valueOf(p[1]), clock - REVEAL));
				}
				case "throw" -> {
					RAISED.remove(id);
					FLYING.put(p.length > 9 && p[9].equals("1") ? -id - 1 : id, new Flying(Card.valueOf(p[1]), vec(p, 2), vec(p, 5), Double.parseDouble(p[8]), clock));
				}
				case "land" -> FLYING.remove(p.length > 1 ? -id - 1 : id);
				case "play" -> {
					RAISED.remove(id);
					PLAYED.put(id, new Held(Card.valueOf(p[1]), clock));
				}
				case "slam" -> {
					RAISED.remove(id);
					TABLES.add(new Table(Card.valueOf(p[1]), vec(p, 2), Float.parseFloat(p[5]), clock));
				}
				case "drop" -> {
					var me = Minecraft.getInstance().player;
					Vec3 at = vec(p, 2);
					// the keys towards whoever watches
					float yaw = me == null ? 0 : (float) (Mth.atan2(me.getZ() - at.z, me.getX() - at.x) * Mth.RAD_TO_DEG) - 90;
					FALLING.add(new Falling(id, p[1], at, Float.parseFloat(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7]), yaw));
				}
				case "hat" -> timed(HATS, id, Integer.parseInt(p[2]), p[1]);
				case "chicken" -> timed(CHICKENS, id, Integer.parseInt(p[1]), "");
				case "boat" -> timed(BOATS, id, Integer.parseInt(p[1]), "");
				case "coin" -> timed(COINS, id, Integer.parseInt(p[2]) + 16, p[1]);
				case "doom" -> timed(DOOMS, id, Integer.parseInt(p[1]), "");
				case "ward" -> timed(WARDS, id, Integer.parseInt(p[1]), "");
				case "turn" -> TURNED.put(id, p[1].equals("1") ? clock : -clock);
				case "raise" -> RAISED.add(id);
				case "sleeve" -> sleeve = p[1].equals("none") ? null : Card.valueOf(p[1]);
				case "choose" -> {
					CHOICE.clear();
					at = 0;
					if (p.length > 1) for (String c : p[1].split("\\|")) CHOICE.add(Card.valueOf(c));
					opened = clock;
					if (!CHOICE.isEmpty()) name();
				}
				default -> {
					if (!FateBodies.onPacket(id, p)) FateDealer.onPacket(id, p);
				}
			}
		} catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static Vec3 vec(String[] p, int i) {
		return new Vec3(Double.parseDouble(p[i]), Double.parseDouble(p[i + 1]), Double.parseDouble(p[i + 2]));
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		clock++;
		var level = Minecraft.getInstance().level;
		if (level == null) {
			HELD.clear();
			FLYING.clear();
			PLAYED.clear();
			FALLING.clear();
			TABLES.clear();
			TIMED.forEach(Map::clear);
			COOP.clear();
			boat = null;
			TURNED.clear();
			RAISED.clear();
			CHOICE.clear();
			sleeve = null;
			return;
		}
		for (var map : TIMED) if (!map.isEmpty()) map.entrySet().removeIf(e -> clock > e.getValue().until || level.getEntity(e.getKey()) == null);
		HELD.keySet().removeIf(id -> level.getEntity(id) == null);
		FLYING.values().removeIf(f -> clock - f.born > 60);
		PLAYED.values().removeIf(h -> clock - h.born > PLAY);
		TABLES.removeIf(t -> clock - t.born > TABLE);
		for (Iterator<Falling> it = FALLING.iterator(); it.hasNext(); ) {
			Falling f = it.next();
			int age = clock - f.born;
			f.atO = f.at;
			if (age > f.fall + f.stays) it.remove();
			else if (age < f.fall - FateCards.LOCK && level.getEntity(f.over) instanceof LivingEntity e) f.at = new Vec3(e.getX(), f.at.y, e.getZ());
		}
		for (Iterator<Map.Entry<Integer, Chicken>> it = COOP.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Entity who = level.getEntity(e.getKey());
			Chicken c = e.getValue();
			if (!CHICKENS.containsKey(e.getKey()) || who == null || c.level() != level) {
				it.remove();
				continue;
			}
			double dx = who.getX() - who.xo, dz = who.getZ() - who.zo;
			c.walkAnimation.update(Math.min(1, (float) Math.sqrt(dx * dx + dz * dz) * 6), 0.5f);
			c.tickCount++;
			c.oFlap = c.flap;
			c.oFlapSpeed = c.flapSpeed;
			c.flapSpeed = Mth.clamp(c.flapSpeed + (who.onGround() ? -0.3f : 1.2f), 0, 1);
			c.flap += 1.6f;
		}
	}

	static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** A card with its middle at the origin, its face towards +z, {@code size} blocks high. */
	static void card(Card card, PoseStack pose, MultiBufferSource buffers, float size, int light) {
		pose.pushPose();
		pose.scale(size, size, size);
		pose.translate(-0.5, -0.5, -0.5);
		EffectModels.render(EffectModels.FATE_CARDS.get(card.name()), pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** Cards are a little brighter than the dark round them. */
	static int lit(int light) {
		return LightTexture.pack(Math.max(9, LightTexture.block(light)), LightTexture.sky(light));
	}

	/** Out of nothing, back first, turning over to its face. */
	private static void reveal(PoseStack pose, float age) {
		float t = ease(age / REVEAL);
		pose.mulPose(Axis.YP.rotationDegrees((1 - t) * 540));
		float s = Math.min(1, age / 4) * (1 + 0.25f * Mth.sin(Mth.clamp(age / REVEAL, 0, 1) * Mth.PI));
		pose.scale(s, s, s);
	}

	/** Your own card in first person: at the left, its face to you (mixin/ItemInHandRendererMixin). */
	public static void renderHand(PoseStack pose, MultiBufferSource buffers, LocalPlayer player, int light, float partial) {
		Held h = HELD.get(player.getId()), played = PLAYED.get(player.getId());
		float now = clock + partial;
		if (sleeve != null) {
			pose.pushPose();
			pose.translate(-1.02, -0.47, -1.1);
			pose.mulPose(Axis.ZP.rotationDegrees(24));
			card(sleeve, pose, buffers, 0.24f, lit(light));
			pose.popPose();
		}
		if (!CHOICE.isEmpty()) {
			// a fan of up to seven, the chosen one up front
			int n = CHOICE.size(), side = Math.min(3, (n - 1) / 2);
			for (int i = -side; i <= side; i++) {
				float in = ease((now - opened - (i + side) * 1.5f) / 6);
				pose.pushPose();
				pose.translate(i * 0.27, -0.08 - Math.abs(i) * 0.035 + (i == 0 ? 0.13 : 0) - (1 - in) * 0.6, -1.12 + (i == 0 ? 0.08 : -Math.abs(i) * 0.03));
				pose.mulPose(Axis.ZP.rotationDegrees(-i * 7));
				pose.mulPose(Axis.YP.rotationDegrees((1 - in) * 180));
				card(CHOICE.get(Math.floorMod(at + i, n)), pose, buffers, i == 0 ? 0.42f : 0.3f, i == 0 ? LightTexture.FULL_BRIGHT : lit(light));
				pose.popPose();
			}
			return;
		}
		if (h == null && played == null || player.isInvisible()) return;
		pose.pushPose();
		if (h != null) {
			float age = now - h.born;
			pose.translate(-0.68, 0.02 + Mth.sin(now * 0.09f) * 0.012 - (1 - ease(age / 5)) * 0.4, -1.05);
			pose.mulPose(Axis.ZP.rotationDegrees(7));
			pose.mulPose(Axis.YP.rotationDegrees(16 + Mth.sin(now * 0.06f) * 4));
			reveal(pose, age);
			pose.mulPose(Axis.ZP.rotationDegrees(turned(player.getId(), now)));
			raised(pose, player.getId(), now);
			card(h.card, pose, buffers, 0.44f, lit(light));
		} else {
			float t = ease((now - played.born) / PLAY);
			pose.translate(-0.68 * (1 - t), 0.02 - t * 0.4, -1.05 + t * 0.25);
			pose.mulPose(Axis.YP.rotationDegrees(t * 360));
			card(played.card, pose, buffers, 0.44f * (1 - t), lit(light));
		}
		pose.popPose();
	}

	/** Turned into a chicken: a chicken is drawn in their place, walking as they do. */
	@SubscribeEvent
	public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
		if (CHICKENS.isEmpty()) return;
		LivingEntity e = event.getEntity();
		if (!CHICKENS.containsKey(e.getId())) return;
		Chicken c = COOP.computeIfAbsent(e.getId(), id -> EntityType.CHICKEN.create(e.level()));
		if (c == null || c == e) return;
		event.setCanceled(true);
		c.setPos(e.position());
		c.yBodyRot = e.yBodyRot;
		c.yBodyRotO = e.yBodyRotO;
		c.yHeadRot = e.yHeadRot;
		c.yHeadRotO = e.yHeadRotO;
		c.setXRot(e.getXRot());
		c.xRotO = e.xRotO;
		c.hurtTime = e.hurtTime;
		c.hurtDuration = e.hurtDuration;
		Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(c).render(c, e.getViewYRot(event.getPartialTick()), event.getPartialTick(), event.getPoseStack(),
				event.getMultiBufferSource(), event.getPackedLight());
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		if (HELD.isEmpty() && FLYING.isEmpty() && PLAYED.isEmpty() && FALLING.isEmpty() && TABLES.isEmpty() && TIMED.stream().allMatch(Map::isEmpty)) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		boolean eyes = mc.options.getCameraType().isFirstPerson();

		HELD.forEach((id, h) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e) || e.isInvisible() || eyes && e == mc.player || CHICKENS.containsKey(id)) return;
			beside(pose, camera, e, partial, -0.55, 1.25 + Mth.sin(now * 0.09f) * 0.03, -0.55);
			pose.mulPose(Axis.YP.rotationDegrees(22));
			reveal(pose, now - h.born);
			pose.mulPose(Axis.ZP.rotationDegrees(turned(id, now)));
			raised(pose, id, now);
			card(h.card, pose, buffers, 0.55f, lit(light(e.getEyePosition(partial))));
			pose.popPose();
		});
		PLAYED.forEach((id, h) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e) || eyes && e == mc.player) return;
			float t = ease((now - h.born) / PLAY);
			beside(pose, camera, e, partial, -0.55 * (1 - t), 1.25, -0.55 + 0.25 * t);
			pose.mulPose(Axis.YP.rotationDegrees(t * 540));
			card(h.card, pose, buffers, 0.55f * (1 - t * 0.9f), lit(light(e.getEyePosition(partial))));
			pose.popPose();
		});
		for (Flying f : FLYING.values()) {
			float age = now - f.born;
			Vec3 at = f.from.add(f.dir.scale(f.speed * age));
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - (float) (Mth.atan2(-f.dir.x, f.dir.z) * Mth.RAD_TO_DEG)));
			// a flat spin, tilted so that you see its face go round
			pose.mulPose(Axis.ZP.rotationDegrees(-20));
			pose.mulPose(Axis.XP.rotationDegrees(-62));
			pose.mulPose(Axis.ZP.rotationDegrees(age * 58));
			card(f.card, pose, buffers, 0.62f, lit(light(at)));
			pose.popPose();
		}
		for (Table t : TABLES) {
			float age = now - t.born, down = Mth.clamp(age / 3.5f, 0, 1), away = ease((age - TABLE + 7) / 7);
			pose.pushPose();
			pose.translate(t.at.x - camera.x, t.at.y - camera.y + 0.08 + (1 - down * down) * 3.2, t.at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - t.yaw));
			pose.mulPose(Axis.XP.rotationDegrees(-90 - (1 - down) * 50));
			card(t.card, pose, buffers, 7 * (1 - away), lit(light(t.at.add(0, 0.5, 0))));
			pose.popPose();
		}
		for (Falling f : FALLING) falling(f, now, partial, pose, buffers, camera);
		HATS.forEach((id, h) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e) || e.isInvisible() || eyes && e == mc.player || CHICKENS.containsKey(id)) return;
			BlockState block = block(h.what);
			if (block == null) return;
			Vec3 at = e.getPosition(partial);
			float s = 0.62f * (1 - ease((now - h.until + 5) / 5));
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y + e.getEyeHeight() - 0.12, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(-e.getViewYRot(partial)));
			pose.mulPose(Axis.XP.rotationDegrees(e.getViewXRot(partial) * 0.7f));
			pose.translate(0, 0.12, 0);
			pose.scale(s, s, s);
			pose.translate(-0.5, 0, -0.5);
			mc.getBlockRenderer().renderSingleBlock(block, pose, buffers, light(e.getEyePosition(partial)), OverlayTexture.NO_OVERLAY);
			pose.popPose();
		});
		BOATS.forEach((id, b) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e)) return;
			if (boat == null || boat.level() != mc.level) boat = EntityType.BOAT.create(mc.level);
			if (boat == null) return;
			Vec3 at = e.getPosition(partial);
			boolean moves = e.getDeltaMovement().horizontalDistanceSqr() > 0.004;
			float s = ease((now - b.born) / 4) * (1 - ease((now - b.until + 4) / 4)), size = Math.max(1, e.getBbWidth() / 0.9f), yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y + (moves ? Math.abs(Mth.sin(now * 0.7f)) * 0.06 : 0), at.z - camera.z);
			pose.scale(s * size, s * size, s * size);
			if (moves) {
				// it rattles over the ground
				pose.mulPose(Axis.YP.rotationDegrees(-yaw));
				pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(now * 0.55f) * 3.5f));
				pose.mulPose(Axis.YP.rotationDegrees(yaw));
			}
			mc.getEntityRenderDispatcher().getRenderer(boat).render(boat, yaw, partial, pose, buffers, light(at.add(0, 0.5, 0)));
			pose.popPose();
		});
		COINS.forEach((id, c) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e)) return;
			float age = now - c.born, flip = c.until - c.born - 16, t = Mth.clamp(age / flip, 0, 1);
			// up, over and over, and down again with the right side to you
			Vec3 at = overHead(e, partial, eyes).add(0, 0.35 + 3.6 * t * (1 - t), 0);
			float turn = (1 - t) * 360 * 5 + (c.what.equals("1") ? 0 : 180);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - mc.gameRenderer.getMainCamera().getYRot()));
			pose.mulPose(Axis.XP.rotationDegrees(turn));
			float s = (0.6f + (t >= 1 ? 0.25f * Mth.sin(Mth.clamp((age - flip) / 6, 0, 1) * Mth.PI) : 0)) * (1 - ease((now - c.until + 4) / 4));
			pose.scale(s, s, s);
			pose.translate(-0.5, -0.5, -0.5);
			EffectModels.render(EffectModels.FATE_COIN, pose, buffers, lit(light(at)), OverlayTexture.NO_OVERLAY);
			pose.popPose();
		});
		DOOMS.forEach((id, d) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e)) return;
			if (eyes && e == mc.player) return;
			float left = d.until - now, close = Mth.clamp(1 - left / 60, 0, 1);
			Vec3 at = overHead(e, partial, false).add(0, 0.55 + Mth.sin(now * 0.1f) * 0.04, 0);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - mc.gameRenderer.getMainCamera().getYRot()));
			pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(now * 1.9f) * 9 * close));
			card(Card.DEATH, pose, buffers, 0.7f * ease((now - d.born) / 5) * (1 + close * 0.35f), lit(light(at)));
			// the seconds under it
			String s = String.valueOf(Math.max(0, Mth.ceil(left / 20)));
			Font font = mc.font;
			pose.translate(0, 0.62 + close * 0.12, 0.05);
			pose.scale(0.032f, -0.032f, 0.032f);
			font.drawInBatch(s, -font.width(s) / 2f, 0, left <= 60 ? 0xFFFF5560 : 0xFFE6D8FF, true, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
			pose.popPose();
		});
		WARDS.forEach((id, w) -> {
			if (!(mc.level.getEntity(id) instanceof LivingEntity e) || e.isInvisible() || eyes && e == mc.player) return;
			Vec3 at = e.getPosition(partial);
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y + 1.1, at.z - camera.z);
			pose.mulPose(Axis.YP.rotationDegrees(now * 4));
			pose.translate(0, Mth.sin(now * 0.08f) * 0.15, 0.85);
			card(Card.DEATH, pose, buffers, 0.38f * ease((now - w.born) / 6), lit(light(e.getEyePosition(partial))));
			pose.popPose();
		});
		buffers.endBatch();
	}

	static int light(Vec3 at) {
		var level = Minecraft.getInstance().level;
		return level == null ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level, BlockPos.containing(at));
	}

	/** Pushes the pose to a spot beside {@code e}: right, up, back; turned so that +z looks back at them. */
	private static void beside(PoseStack pose, Vec3 camera, LivingEntity e, float partial, double right, double up, double back) {
		Vec3 at = e.getPosition(partial);
		pose.pushPose();
		pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
		pose.translate(right, up * e.getBbHeight() / 1.8, back);
	}

	/** Over someone's head; your own in first person: in front of your eyes. */
	private static Vec3 overHead(LivingEntity e, float partial, boolean eyes) {
		if (eyes && e == Minecraft.getInstance().player) return e.getEyePosition(partial).add(e.getViewVector(partial).scale(2)).add(0, -0.5, 0);
		return e.getPosition(partial).add(0, e.getBbHeight() + 0.2, 0);
	}

	private static void falling(Falling f, float now, float partial, PoseStack pose, MultiBufferSource buffers, Vec3 camera) {
		float age = now - f.born, t = Math.min(1, age / f.fall), after = age - f.fall;
		if (after >= 0 && f.stays <= 0) return;
		Vec3 at = f.atO.lerp(f.at, partial);
		float up = f.height * (1 - t * t), gone = 1 - ease((after - f.stays + 6) / 6);
		// it lands with a squash and settles
		float squash = after < 0 ? 0 : 0.28f * (float) Math.exp(-after * 0.45f) * Mth.cos(after * 1.3f);
		int light = light(at.add(0, up + 0.7, 0));
		pose.pushPose();
		pose.translate(at.x - camera.x, at.y - camera.y + up, at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - f.yaw));
		if (after < 0) pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 0.5f) * 8 * (1 - t)));
		pose.scale((1 + squash) * gone, (1 - squash) * gone, (1 + squash) * gone);
		if (f.block != null) {
			pose.translate(-0.5, 0, -0.5);
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(f.block, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		} else {
			// played: it hops along with its own tune
			if (f.stays > 60 && after > 6) {
				pose.translate(0, Math.abs(Mth.sin(after * Mth.PI / 8)) * 0.1, 0);
				pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(after * Mth.PI / 8) * 3));
			}
			pose.scale(2.1f, 2.1f, 2.1f);
			pose.translate(-0.5, 0, -0.5);
			EffectModels.render(EffectModels.FATE_PIANO, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		}
		pose.popPose();
	}
}
