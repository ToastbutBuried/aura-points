package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * CLIENT ONLY. The Summoner on your screen (FxPacket.SUMMON, 5.84.0):
 * <ul>
 * <li>The army badge, top right below the effect icons (draggable in /aurahud, option armyBadge): your orders as an
 * icon (Defend a shield, Attack a sword, Follow a lead), how many minions are out, the order's name below.</li>
 * <li>The minion picker above the hotbar, only for a moment after sneak + Summon (5.84.3, Toast's design): a carousel of
 * the minions' own models. The one Raise makes now sits in the middle, big and slowly spinning, named above; the others
 * stand on its sides smaller, see-through and facing you, each on a tile of its own. Picking slides the carousel. Clean
 * or Legacy tiles by the HUD style.</li>
 * </ul>
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SummonFx {

	private SummonFx() {
	}

	public static final int SOUL = 0x4FE0D2;
	private static final long PICKER_MILLIS = 2200, PICKER_FADE = 350;
	private static final String[] MODES = {"DEFEND", "ATTACK", "FOLLOW"};
	private static final String[] MODE_NAMES = {"Defend", "Attack", "Follow"};
	private static final String[] KINDS = {"ZOMBIE", "SKELETON", "SPIDER"};
	private static final String[] KIND_NAMES = {"Zombie", "Skeleton", "Spider"};

	private static boolean on;
	private static int mode, kind, small, big, raised, giant;
	private static long pickedAt;
	/** The carousel's position (eases toward {@link #kind}, wrapping), when the middle one started spinning. */
	private static float shown = 0;
	private static long spinSince, lastFrame;
	/** Model-only stand-ins for the picker, one per kind, made for the level they were drawn in. */
	private static final net.minecraft.world.entity.Mob[] DUMMIES = new net.minecraft.world.entity.Mob[3];
	private static net.minecraft.world.level.Level dummyLevel;

	/** From ScreenFx: value = your entity id, text = see FxPacket.SUMMON. */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.getId() != id) return;
		String[] p = text.split(",", -1);
		switch (p[0]) {
			case "state" -> {
				if (p.length < 7) return;
				on = true;
				mode = index(MODES, p[1]);
				kind = index(KINDS, p[2]);
				small = num(p[3]);
				big = num(p[4]);
				raised = num(p[5]);
				giant = num(p[6]);
			}
			case "scroll" -> {
				long now = System.currentTimeMillis();
				// opening fresh: no slide in from wherever it stood last time
				boolean fresh = pickedAt == 0 || now - pickedAt >= PICKER_MILLIS;
				if (p.length > 1) kind = index(KINDS, p[1]);
				if (fresh) shown = kind;
				pickedAt = now;
				spinSince = now;
			}
			case "off" -> {
				on = false;
				pickedAt = 0;
			}
			default -> {
			}
		}
	}

	/** Shown in /aurahud only to a Summoner. */
	public static boolean active() {
		return on;
	}

	/** The live badge at {@code x, y} (the HUD editor's copy). */
	public static void badgeNow(GuiGraphics g, Font font, int x, int y) {
		badge(g, font, x, y, mode, small + big + raised + giant);
	}

	private static int index(String[] all, String name) {
		for (int i = 0; i < all.length; i++) if (all[i].equals(name)) return i;
		return 0;
	}

	private static int num(String s) {
		try {
			return Math.max(0, Integer.parseInt(s.trim()));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			on = false;
			pickedAt = 0;
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "summoner"), SummonFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on || mc.options.hideGui || mc.player == null) return;
		int w = g.guiWidth(), h = g.guiHeight();
		// the editor draws the badge itself (with its outline), so it doesn't show twice
		if (AuraClientConfig.ARMY_BADGE.get() && !(mc.screen instanceof HudEditorScreen)) {
			int[] at = HudLayout.army(w, h);
			badge(g, mc.font, at[0], at[1], mode, small + big + raised + giant);
		}
		long since = System.currentTimeMillis() - pickedAt;
		if (pickedAt > 0 && since < PICKER_MILLIS) picker(g, mc.font, w, h, since);
	}

	/** The badge: a slot with the order's icon and the number out, its name below (also the editor's sample). Clean or Legacy look by the HUD style. */
	public static void badge(GuiGraphics g, Font font, int x, int y, int mode, int out) {
		int s = HudLayout.ARMY_W;
		boolean clean = AuraClientConfig.clean();
		if (clean) {
			com.toast.aurapoints.network.TrialHud.backing(g, x, y, s, s);
			com.toast.aurapoints.network.TrialHud.outline(g, x, y, s, s, 0x90000000 | SOUL);
		} else {
			g.fillGradient(x, y, x + s, y + s, HudColors.panelTop(), HudColors.panelBottom());
			g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0xFF101016);
			g.renderOutline(x, y, s, s, 0xFF000000 | SOUL);
		}
		g.renderItem(modeIcon(mode), x + 3, y + 3);
		if (out > 0) {
			String n = Integer.toString(out);
			g.pose().pushPose();
			g.pose().translate(0, 0, 200); // above the item
			g.drawString(font, n, x + s - 2 - font.width(n), y + s - 9, 0xFFFFFFFF, true);
			g.pose().popPose();
		}
		String name = MODE_NAMES[Math.max(0, Math.min(MODE_NAMES.length - 1, mode))];
		if (clean) {
			com.toast.aurapoints.network.TrialHud.text(g, font, name, x + s / 2f, y + s + 2, 0.75f, 0xFF000000 | SOUL);
		} else {
			g.pose().pushPose();
			g.pose().translate(x + s / 2f, y + s + 2, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, name, -font.width(name) / 2, 0, 0xFF000000 | SOUL, true);
			g.pose().popPose();
		}
	}

	private static ItemStack modeIcon(int mode) {
		return new ItemStack(switch (mode) {
			case 1 -> Items.IRON_SWORD;
			case 2 -> Items.LEAD;
			default -> Items.SHIELD;
		});
	}

	// --------------------------------------------------------------- the picker carousel

	private static final float SPACING = 40f, SIDE_ALPHA = 0.5f;
	/**
	 * Each kind's size in blocks for fitting it into its tile: model height and how far it reaches from its middle
	 * while it spins (the zombie's raised arms, the spider's legs). Scale = the tile's inner size over the larger of
	 * height and twice that reach, so the whole mob stays inside however it turns; it stands centred in the tile.
	 */
	private static final float[] HEIGHT = {2.0f, 2.0f, 0.95f}, REACH = {0.85f, 0.6f, 1.1f};
	private static final float PAD = 0.12f;
	private static final float SPIN_DEG_PER_MS = 0.09f;
	/** Each minion's own tile: the middle one TILE_BIG square, the side ones TILE_SMALL (in between while it slides). */
	private static final float TILE_BIG = 40f, TILE_SMALL = 26f;

	/**
	 * The picker (Toast 2026-12-12): every minion on a tile of its own, centred above the hotbar. The tiles' bottom edge
	 * sits at h - 57 (above the armour row at h - 49), the middle tile reaches h - 97 and the picked one's name sits above
	 * it; it covers the action bar's line for its 2 s, as the crosshair needs the room above at GUI height 240.
	 */
	private static void picker(GuiGraphics g, Font font, int w, int h, long since) {
		Minecraft mc = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		float fade = since > PICKER_MILLIS - PICKER_FADE ? (PICKER_MILLIS - since) / (float) PICKER_FADE : Math.min(1f, since / 120f + 0.35f);
		fade = Math.max(0f, Math.min(1f, fade));
		// slide toward the pick along the short way round
		int n = KINDS.length;
		float dt = lastFrame == 0 ? 16 : Math.min(100, now - lastFrame);
		lastFrame = now;
		float diff = kind - shown;
		if (diff > n / 2f) diff -= n;
		if (diff < -n / 2f) diff += n;
		shown += diff * (1f - (float) Math.exp(-dt / 70f));
		if (Math.abs(kind - shown) < 0.002f) shown = kind;
		shown = ((shown % n) + n) % n;

		int cx = w / 2;
		float bottom = h - 57;
		float[] rel = new float[n];
		for (int i = 0; i < n; i++) {
			float r = i - shown;
			if (r > n / 2f) r -= n;
			if (r < -n / 2f) r += n;
			rel[i] = r;
		}
		// sides first, the middle one last (in front where tiles meet mid-slide)
		Integer[] order = {0, 1, 2};
		java.util.Arrays.sort(order, (a, b) -> Float.compare(Math.abs(rel[b]), Math.abs(rel[a])));
		for (int i : order) {
			float d = Math.min(1f, Math.abs(rel[i]));
			float near = 1f - d;
			float tile = TILE_SMALL + (TILE_BIG - TILE_SMALL) * near;
			float x = cx + rel[i] * SPACING;
			int tx = Math.round(x - tile / 2f), ty = Math.round(bottom - tile), ts = Math.round(tile);
			float tileAlpha = fade * (0.55f + 0.45f * near);
			// its tile
			RenderSystem.enableBlend();
			RenderSystem.setShaderColor(1f, 1f, 1f, tileAlpha);
			int rim = near > 0.5f ? SOUL : 0x5A6A70;
			// the rounded tile in both HUD styles (Toast 2026-12-12)
			com.toast.aurapoints.network.TrialHud.backing(g, tx, ty, ts, ts);
			com.toast.aurapoints.network.TrialHud.outline(g, tx, ty, ts, ts, (near > 0.5f ? 0x90000000 : 0x60000000) | rim);
			g.flush();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			// its model, kept inside the tile
			float inner = ts * (1f - 2 * PAD);
			float scale = inner / Math.max(HEIGHT[i], 2f * REACH[i]);
			float feet = ty + ts / 2f + HEIGHT[i] * scale / 2f;
			float alpha = fade * (SIDE_ALPHA + (1f - SIDE_ALPHA) * near);
			// the middle one spins (from facing you, so it never snaps); the farther from the middle, the less
			float yaw = i == kind ? ((now - spinSince) * SPIN_DEG_PER_MS) % 360f * (1f - Math.min(1f, d * 2f)) : 0f;
			g.enableScissor(tx + 1, ty + 1, tx + ts - 1, ty + ts - 1);
			model(g, mc, i, tx + ts / 2f, feet, scale, yaw, alpha);
			g.disableScissor();
		}

		String name = KIND_NAMES[Math.max(0, Math.min(KIND_NAMES.length - 1, kind))];
		int textA = Math.max(8, Math.round(255 * fade)) << 24;
		float nameY = bottom - TILE_BIG - 10;
		com.toast.aurapoints.network.TrialHud.text(g, font, name, cx, nameY, 1f, textA | 0xFFFFFF);
	}

	/** A model-only stand-in of a minion kind, standing on (x, y), facing you turned by yaw, see-through by alpha. */
	private static void model(GuiGraphics g, Minecraft mc, int kind, float x, float y, float scale, float yaw, float alpha) {
		net.minecraft.world.entity.Mob mob = dummy(mc, kind);
		if (mob == null || alpha <= 0.02f) return;
		mob.yBodyRot = mob.yBodyRotO = 180f + yaw;
		mob.setYRot(180f + yaw);
		mob.yRotO = 180f + yaw;
		mob.yHeadRot = mob.yHeadRotO = 180f + yaw;
		mob.setXRot(0);
		mob.xRotO = 0;
		String name = switch (kind) {
			case 1 -> "summon_skeleton";
			case 2 -> "summon_spider";
			default -> "summon_zombie";
		};
		net.minecraft.client.renderer.RenderType body = net.minecraft.client.renderer.RenderType.entityTranslucent(MinionRenderers.tex(name));
		net.minecraft.client.renderer.RenderType eyes = MinionRenderers.eyes(name);
		net.minecraft.client.renderer.MultiBufferSource.BufferSource real = g.bufferSource();
		boolean solid = alpha >= 0.97f;
		// see-through: every part goes through the translucent type (it honours the shader colour's alpha); the glow
		// layer is additive and would stay bright, so the faded ones skip it
		net.minecraft.client.renderer.MultiBufferSource buffers = type -> type == eyes
				? (solid ? real.getBuffer(eyes) : NOWHERE)
				: real.getBuffer(body);
		g.flush();
		var pose = g.pose();
		pose.pushPose();
		pose.translate(x, y, 120);
		pose.scale(scale, scale, -scale);
		pose.mulPose(new org.joml.Quaternionf().rotateZ((float) Math.PI));
		com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
		var dispatcher = mc.getEntityRenderDispatcher();
		dispatcher.setRenderShadow(false);
		RenderSystem.enableBlend();
		RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
		RenderSystem.runAsFancy(() -> dispatcher.render(mob, 0, 0, 0, 0f, 1f, pose, buffers, 0xF000F0));
		g.flush();
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		dispatcher.setRenderShadow(true);
		pose.popPose();
		com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
	}

	/** A vertex consumer that drops everything (the glow layer of a faded model). */
	private static final com.mojang.blaze3d.vertex.VertexConsumer NOWHERE = new com.mojang.blaze3d.vertex.VertexConsumer() {
		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) {
			return this;
		}

		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) {
			return this;
		}

		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	};

	private static net.minecraft.world.entity.Mob dummy(Minecraft mc, int kind) {
		if (mc.level == null) return null;
		if (dummyLevel != mc.level) {
			java.util.Arrays.fill(DUMMIES, null);
			dummyLevel = mc.level;
		}
		if (DUMMIES[kind] == null) {
			var type = switch (kind) {
				case 1 -> com.toast.aurapoints.AuraPoints.SUMMON_SKELETON.get();
				case 2 -> com.toast.aurapoints.AuraPoints.SUMMON_SPIDER.get();
				default -> com.toast.aurapoints.AuraPoints.SUMMON_ZOMBIE.get();
			};
			DUMMIES[kind] = type.create(mc.level);
		}
		return DUMMIES[kind];
	}
}
