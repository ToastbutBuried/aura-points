package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. What makes a parry heavy: the clang, a ring where the blades meet, and for the duelist a white flash and a
 * picture that stands still for a tenth of a second (longer for a perfect one). Only the picture stands, the game and the
 * keys run on. Follows Aura Points' flash intensity, impact feel and reduced motion.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientDuelistClash {
	private ClientDuelistClash() {
	}

	/** Milliseconds: until the picture stands (the ring opens first), how long it does, the flash, and the least between two flashes. */
	private static final int OPENS = 25, HOLD = 100, HOLD_PERFECT = 180, FLASH = 130, REST = 400;
	/** Not a registered sound: friends without the classes can still join. */
	private static final SoundEvent CLANG = SoundEvent.createVariableRangeEvent(ClassesAddon.id("parry")), CLANG_PERFECT = SoundEvent.createVariableRangeEvent(ClassesAddon.id("parry_perfect"));

	private static final class Ring {
		final Vec3 at;
		final boolean perfect;
		int age;

		Ring(Vec3 at, boolean perfect) {
			this.at = at;
			this.perfect = perfect;
		}
	}

	private static final List<Ring> RINGS = new ArrayList<>();
	private static final int LIFE = 8;

	private static long struck, flashed;
	private static int hold;
	private static float flash;
	private static boolean kept;
	private static RenderTarget picture;

	static void init() {
		Net.onClient("duelclash", t -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) return;
			Vec3 at = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
			boolean perfect = t.getBoolean("perfect"), own = mc.player != null && mc.player.getId() == t.getInt("p");
			float pitch = Mth.clamp((0.97f + mc.level.random.nextFloat() * 0.06f) * (1 + (t.getFloat("up") - 1) * 0.35f), 0.5f, 2);
			mc.getSoundManager().play(new SimpleSoundInstance(perfect ? CLANG_PERFECT : CLANG, SoundSource.PLAYERS, perfect ? 1 : 0.85f, pitch, RandomSource.create(mc.level.random.nextLong()), at.x, at.y, at.z));
			RINGS.add(new Ring(at, perfect));
			if (own) strike(perfect, t.getBoolean("frame") && AuraClient.frames());
		});
	}

	/** {@code framed}: Aura Points shows an impact frame right now, that already holds the picture. */
	private static void strike(boolean perfect, boolean framed) {
		long now = System.currentTimeMillis();
		if (framed) {
			hold = 0;
			flash = 0;
			return;
		}
		struck = now;
		kept = false;
		hold = Math.round((perfect ? HOLD_PERFECT : HOLD) * Math.min(1, AuraClient.feel()));
		// several enemies at once: the picture may stand again, but it never flickers white
		flash = now - flashed < REST ? 0 : (perfect ? 0.7f : 0.5f) * AuraClient.flash();
		if (flash > 0) flashed = now;
	}

	static void tick() {
		RINGS.removeIf(r -> ++r.age > LIFE);
	}

	// ---- the picture

	@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	static final class Layer {
		private Layer() {
		}

		@SubscribeEvent
		public static void onRegister(RegisterGuiLayersEvent event) {
			event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ClassesAddon.id("parry_hold"), ClientDuelistClash::render);
		}
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		if (hold <= 0 && flash <= 0) return;
		Minecraft mc = Minecraft.getInstance();
		long since = System.currentTimeMillis() - struck;
		if (mc.level == null || since > 1000 || since < 0) {
			hold = 0;
			flash = 0;
			return;
		}
		if (hold > 0 && since >= OPENS) {
			g.flush();
			RenderTarget main = mc.getMainRenderTarget();
			if (since >= OPENS + hold) {
				hold = 0;
			} else if (!kept) {
				if (picture == null || picture.width != main.width || picture.height != main.height) {
					if (picture != null) picture.destroyBuffers();
					picture = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
				}
				copy(main, picture);
				kept = true;
				main.bindWrite(false);
			} else if (picture.width == main.width && picture.height == main.height) {
				copy(picture, main);
				main.bindWrite(false);
			}
		}
		if (flash > 0) {
			float u = since / (float) FLASH;
			if (u >= 1) flash = 0;
			else g.fill(0, 0, g.guiWidth(), g.guiHeight(), Mth.clamp((int) (255 * flash * (1 - u) * (1 - u)), 0, 255) << 24 | 0xFFFFFF);
		}
	}

	private static void copy(RenderTarget from, RenderTarget to) {
		GlStateManager._glBindFramebuffer(36008, from.frameBufferId);
		GlStateManager._glBindFramebuffer(36009, to.frameBufferId);
		GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, 16384, 9728);
	}

	// ---- the ring, facing the eye

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || RINGS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		float t = event.getPartialTick().getGameTimeDeltaPartialTick(true);
		Vec3 cam = event.getCamera().getPosition();
		var buffers = mc.renderBuffers().bufferSource();
		VertexConsumer to = buffers.getBuffer(RenderType.lightning());
		for (Ring r : RINGS) {
			float u = Mth.clamp((r.age + t) / LIFE, 0, 1), open = 1 - (1 - u) * (1 - u) * (1 - u), left = (1 - u) * (1 - u);
			PoseStack pose = new PoseStack();
			pose.translate(r.at.x - cam.x, r.at.y - cam.y, r.at.z - cam.z);
			pose.mulPose(event.getCamera().rotation());
			Matrix4f m = pose.last().pose();
			float big = r.perfect ? 1.15f : 0.75f;
			ring(to, m, 0.12f + big * open, 0.09f * left + 0.01f, (int) (210 * left), r.perfect);
			if (r.perfect) ring(to, m, 0.08f + big * 0.6f * open, 0.05f * left + 0.01f, (int) (170 * left), true);
			// long thin rays: gone while the ring still opens
			float ray = Math.max(0, 1 - u * 2.2f);
			if (ray > 0) for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4 + 0.3;
				float x = (float) Math.cos(a), y = (float) Math.sin(a), far = (i % 2 == 0 ? 1 : 0.55f) * big * (0.7f + 0.5f * open), w = 0.035f * ray;
				for (int s = -1; s <= 1; s += 2) {
					to.addVertex(m, -y * w * s, x * w * s, 0).setColor(255, 255, 255, (int) (230 * ray));
					to.addVertex(m, x * far, y * far, 0).setColor(255, 225, 160, 0);
					to.addVertex(m, x * far, y * far, 0).setColor(255, 225, 160, 0);
					to.addVertex(m, y * w * s, -x * w * s, 0).setColor(255, 255, 255, (int) (230 * ray));
				}
			}
		}
		buffers.endBatch(RenderType.lightning());
	}

	private static void ring(VertexConsumer to, Matrix4f m, float r, float w, int alpha, boolean perfect) {
		if (alpha <= 2) return;
		int n = 28, green = perfect ? 215 : 240, blue = perfect ? 120 : 210;
		for (int i = 0; i < n; i++) {
			double a = i * 2 * Math.PI / n, b = (i + 1) * 2 * Math.PI / n;
			float ax = (float) Math.cos(a), ay = (float) Math.sin(a), bx = (float) Math.cos(b), by = (float) Math.sin(b), in = Math.max(0, r - w);
			// bright outside, soft inside; both sides
			to.addVertex(m, ax * in, ay * in, 0).setColor(255, green, blue, 0);
			to.addVertex(m, bx * in, by * in, 0).setColor(255, green, blue, 0);
			to.addVertex(m, bx * r, by * r, 0).setColor(255, 255, 255, alpha);
			to.addVertex(m, ax * r, ay * r, 0).setColor(255, 255, 255, alpha);
			to.addVertex(m, ax * r, ay * r, 0).setColor(255, 255, 255, alpha);
			to.addVertex(m, bx * r, by * r, 0).setColor(255, 255, 255, alpha);
			to.addVertex(m, bx * in, by * in, 0).setColor(255, green, blue, 0);
			to.addVertex(m, ax * in, ay * in, 0).setColor(255, green, blue, 0);
		}
	}
}
