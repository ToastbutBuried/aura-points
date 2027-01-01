package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** CLIENT ONLY. The pots over the fires and the dishes in the air, for everybody. Nothing of it is in the world. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientCookDraw {
	private ClientCookDraw() {
	}

	static final class Pot {
		int by, max, silent, age;
		/** Full, but this one kind would still fit in; -1 = no. */
		int one = -1;
		BlockPos pos = BlockPos.ZERO;
		boolean feast, prank;
		List<ItemStack> items = List.of();
	}

	private static final class Flight {
		int by, to, ticks, age;
		@Nullable
		Vec3 from;
		ItemStack item = ItemStack.EMPTY;
	}

	/** By the cook's entity id: a cook has one pot. */
	private static final Map<Integer, Pot> POTS = new HashMap<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();

	/** Loads the class, so that the packets have somebody to go to. */
	static void init() {
	}

	static {
		Net.onClient("cookpot", t -> {
			int by = t.getInt("by");
			if (!t.getBoolean("on")) {
				POTS.remove(by);
				return;
			}
			Pot p = POTS.computeIfAbsent(by, k -> new Pot());
			p.by = by;
			p.pos = BlockPos.of(t.getLong("pos"));
			p.max = t.getInt("max");
			p.one = t.getInt("one");
			p.feast = t.getBoolean("feast");
			p.prank = t.getBoolean("prank");
			p.silent = 0;
			List<ItemStack> l = new ArrayList<>();
			for (Tag x : t.getList("i", Tag.TAG_STRING)) l.add(item(x.getAsString()));
			p.items = l;
		});
		Net.onClient("cookfly", t -> {
			Flight f = new Flight();
			f.by = t.getInt("by");
			f.to = t.getInt("id");
			f.ticks = Math.max(3, t.getInt("t"));
			f.item = item(t.getString("i"));
			if (t.contains("x")) f.from = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
			FLIGHTS.add(f);
		});
	}

	private static ItemStack item(String id) {
		ResourceLocation r = ResourceLocation.tryParse(id);
		return r == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(r));
	}

	/** Somebody else cooks for all on this fire and still takes food. */
	static boolean feast(BlockPos pos, int me) {
		for (Pot p : POTS.values()) if (p.feast && p.by != me && p.pos.equals(pos)) return true;
		return false;
	}

	@Nullable
	static Pot own(BlockPos pos, int me) {
		Pot p = POTS.get(me);
		return p != null && p.pos.equals(pos) ? p : null;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (POTS.isEmpty() && FLIGHTS.isEmpty() || Minecraft.getInstance().isPaused()) return;
		POTS.values().removeIf(p -> ++p.silent > 60);
		for (Pot p : POTS.values()) p.age++;
		FLIGHTS.removeIf(f -> ++f.age >= f.ticks);
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		POTS.clear();
		FLIGHTS.clear();
	}

	@SubscribeEvent
	public static void onStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || POTS.isEmpty() && FLIGHTS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		Vec3 eye = event.getCamera().getPosition();
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		Map<BlockPos, Integer> side = new HashMap<>();
		for (Pot p : POTS.values()) {
			if (p.pos.distToCenterSqr(eye) > 64 * 64) continue;
			// two cooks at one fire: their pots stand beside each other
			int n = side.merge(p.pos, 1, Integer::sum) - 1;
			pose.pushPose();
			pose.translate(p.pos.getX() + 0.5 - eye.x + (n == 0 ? 0 : n % 2 == 1 ? 0.55 : -0.55), p.pos.getY() - eye.y, p.pos.getZ() + 0.5 - eye.z);
			pot(mc, p, pose, buffers, partial);
			pose.popPose();
		}
		for (Flight f : FLIGHTS) fly(mc, f, pose, buffers, partial, eye);
		buffers.endBatch();
	}

	private static void block(Minecraft mc, BlockState s, PoseStack pose, MultiBufferSource buffers, int light, double y, float w, float h) {
		pose.pushPose();
		pose.translate(-w / 2, y, -w / 2);
		pose.scale(w, h, w);
		mc.getBlockRenderer().renderSingleBlock(s, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	private static void pot(Minecraft mc, Pot p, PoseStack pose, MultiBufferSource buffers, float partial) {
		int light = LevelRenderer.getLightColor(mc.level, p.pos.above());
		float t = p.age + partial, grow = Math.min(1, t / 5), size = 0.56f * (0.6f + 0.4f * grow), y = 0.62f;
		block(mc, Blocks.CAULDRON.defaultBlockState(), pose, buffers, light, y, size, size);
		// so high that the campfire's flames (a little over a block) stay under the broth
		float fill = Mth.clamp(p.items.size() / (float) Math.max(1, p.max), 0.2f, 1), top = y + size * (0.7f + 0.2f * fill);
		block(mc, (p.prank ? Blocks.LIME_CONCRETE : Blocks.BROWN_CONCRETE_POWDER).defaultBlockState(), pose, buffers, light, top - 0.02, size * 0.74f, 0.02f);
		int n = p.items.size();
		for (int i = 0; i < n; i++) {
			// they swim around, each at its own pace up and down
			float a = t * 0.05f + i * Mth.TWO_PI / n, r = n == 1 ? 0.03f : 0.12f;
			pose.pushPose();
			pose.translate(Mth.cos(a) * r, top + 0.07 + 0.025 * Mth.sin(t * 0.18f + i * 2), Mth.sin(a) * r);
			pose.mulPose(Axis.YP.rotation(-a));
			pose.mulPose(Axis.XP.rotationDegrees(-35));
			pose.scale(0.26f, 0.26f, 0.26f);
			mc.getItemRenderer().renderStatic(p.items.get(i), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, i);
			pose.popPose();
		}
	}

	private static void fly(Minecraft mc, Flight f, PoseStack pose, MultiBufferSource buffers, float partial, Vec3 eye) {
		if (!(mc.level.getEntity(f.to) instanceof LivingEntity to)) return;
		float t = f.age + partial;
		int wait = f.from == null ? 2 : 0;
		if (t < wait) return;
		if (f.from == null) {
			if (!(mc.level.getEntity(f.by) instanceof LivingEntity by)) return;
			// it leaves the hand on the right, not the middle of the face
			Vec3 look = by.getViewVector(partial);
			f.from = by.getEyePosition(partial).add(look.scale(0.6)).add(new Vec3(-look.z, 0, look.x).scale(0.3)).add(0, -0.25, 0);
		}
		float u = Mth.clamp((t - wait) / Math.max(1, f.ticks - wait), 0, 1);
		Vec3 end = ClientHunterMarks.feet(to, partial).add(0, to.getBbHeight() * 0.8, 0), at = f.from.lerp(end, u).add(0, Math.min(1.6, f.from.distanceTo(end) * 0.16) * 4 * u * (1 - u), 0);
		pose.pushPose();
		pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
		pose.mulPose(Axis.YP.rotationDegrees(-mc.gameRenderer.getMainCamera().getYRot()));
		pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(t * 0.7f) * 18));
		pose.scale(0.55f, 0.55f, 0.55f);
		mc.getItemRenderer().renderStatic(f.item, ItemDisplayContext.FIXED, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at)), OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
		pose.popPose();
	}
}
