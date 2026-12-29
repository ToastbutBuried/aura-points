package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CLIENT ONLY. Draws anybody see-through and pale (client/SpiritFx). No blending: shader packs switch it off for entities (Photon), so a ghost wears a copy
 * of its own texture in cold colours with a fine, even pattern of holes. It works for every entity the game draws, also other mods', because only the
 * buffers it draws into are swapped (mixin/EntityRenderDispatcherMixin).
 */
public final class SpiritGhosts {

	private SpiritGhosts() {
	}

	/** The colour of the aura, and the cold dark and the near-white it runs between. */
	public static final int PALE = 0x8FE3CF, DARK = 0x12333D, WHITE = 0xF0FFFA;

	/** How much of it is there, of 16: the pattern's cells that are kept. */
	static final int SOLID = 16, SOUL = 9, THIN = 6;
	/** Steps the levels are rounded to, so a ghost that fades needs a handful of textures only. */
	private static final int[] LEVELS = {2, 4, 6, 9, 11, 13, 16};
	/** The 4x4 Bayer matrix: the order in which cells vanish, so the holes spread evenly. */
	private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

	/** {@code bare}: only the body, without what it holds and wears. */
	record Look(int level, boolean bare, boolean colours) {
	}

	private record Key(ResourceLocation of, int level, int fine, boolean colours) {
	}

	private static final Map<Key, ResourceLocation> MADE = new HashMap<>();
	private static final Map<RenderType, ResourceLocation> TEXTURES = new IdentityHashMap<>();
	private static final Pattern TEXTURE = Pattern.compile("texture\\[Optional\\[([^\\]]+)]");
	private static final ResourceLocation NONE = ResourceLocation.fromNamespaceAndPath("aurapoints", "none");
	private static int count;

	/** Everything drawn while this is set is drawn this way (a second, see-through picture of somebody who is there). */
	private static Look forced;

	static boolean drawing() {
		return forced != null;
	}

	/** The world is gone: so are its skins. */
	static void clear() {
		var textures = Minecraft.getInstance().getTextureManager();
		for (ResourceLocation id : MADE.values()) if (id.getNamespace().equals("aurapoints")) textures.release(id);
		MADE.clear();
		TEXTURES.clear();
	}

	static int level(float solid) {
		int want = Math.round(solid * 16), best = LEVELS[0];
		for (int l : LEVELS) if (Math.abs(l - want) < Math.abs(best - want)) best = l;
		return best;
	}

	/** The copy of a texture. {@code far}: blocks to the camera; the holes get coarser out there, or they would flicker. */
	static ResourceLocation texture(ResourceLocation of, int level, double far, boolean colours) {
		int fine = far < 7 ? 4 : far < 15 ? 2 : 1;
		Key key = new Key(of, level, fine, colours);
		ResourceLocation have = MADE.get(key);
		if (have == null) MADE.put(key, have = make(key));
		return have;
	}

	private static ResourceLocation make(Key key) {
		var textures = Minecraft.getInstance().getTextureManager();
		try {
			GlStateManager._bindTexture(textures.getTexture(key.of).getId());
			int w = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), h = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			if (w < 1 || h < 1 || w > 2048 || h > 2048) return key.of;
			int fine = Math.max(1, Math.min(key.fine, 512 / Math.max(w, h)));
			try (NativeImage in = new NativeImage(w, h, false)) {
				in.downloadTexture(0, false);
				NativeImage out = new NativeImage(w * fine, h * fine, false);
				for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
					int c = in.getPixelRGBA(x, y), to = (c >>> 24) < 26 ? 0 : key.colours ? c | 0xFF000000 : pale(c);
					for (int j = 0; j < fine; j++) for (int i = 0; i < fine; i++) {
						int px = x * fine + i, py = y * fine + j;
						out.setPixelRGBA(px, py, BAYER[(py & 3) * 4 + (px & 3)] < key.level ? to : 0);
					}
				}
				ResourceLocation id = ResourceLocation.fromNamespaceAndPath("aurapoints", "spirit_ghost/" + count++);
				textures.register(id, new DynamicTexture(out));
				// it is on the graphics card now
				out.close();
				return id;
			}
		} catch (RuntimeException e) {
			AuraPoints.LOGGER.warn("Spirit: no ghost of {}", key.of, e);
			return key.of;
		}
	}

	/** A colour (ABGR, as the game's pictures keep it) as a ghost has it: only its brightness is left. */
	private static int pale(int abgr) {
		float l = ((abgr & 0xFF) * 0.3f + (abgr >> 8 & 0xFF) * 0.59f + (abgr >> 16 & 0xFF) * 0.11f) / 255;
		// dark clothes must still show against the night
		l = 0.16f + 0.84f * (float) Math.sqrt(l);
		int rgb = l < 0.62f ? HudColors.mix(DARK, PALE, l / 0.62f) : HudColors.mix(PALE, WHITE, (l - 0.62f) / 0.38f);
		return 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF;
	}

	/** The picture this kind of drawing uses (it says so itself), or {@link #NONE}. */
	private static ResourceLocation textureOf(RenderType type) {
		return TEXTURES.computeIfAbsent(type, t -> {
			Matcher m = TEXTURE.matcher(t.toString());
			ResourceLocation id = m.find() ? ResourceLocation.tryParse(m.group(1)) : null;
			return id == null ? NONE : id;
		});
	}

	/** The same buffers, but whoever is drawn into them comes out as a ghost. */
	static MultiBufferSource of(MultiBufferSource buffers, Look look, double far) {
		return type -> {
			ResourceLocation texture = textureOf(type);
			String path = texture.getPath();
			boolean glint = path.contains("glint");
			// names and lines stay as they are, but copies have none; a ghost has no shadow and no glint
			if (type.format() != DefaultVertexFormat.NEW_ENTITY) return glint || forced != null ? new Nothing() : buffers.getBuffer(type);
			if (texture == NONE || glint || path.equals("textures/misc/shadow.png")) return new Nothing();
			// things held are cut out of one huge picture: those are only tinted
			boolean thing = path.startsWith("textures/atlas/");
			if (look.bare && (thing || path.contains("models/armor") || path.contains("trims/"))) return new Nothing();
			if (thing) return new Pale(buffers.getBuffer(type), look.colours ? 0xFFFFFF : 0xB4F0E2);
			return new Pale(buffers.getBuffer(RenderType.entityCutout(texture(texture, look.level, far, look.colours))), 0xFFFFFF);
		};
	}

	/** Draws somebody who is in the world as a ghost, their feet at {@code x, y, z} seen from the camera. */
	static void draw(Entity e, double x, double y, double z, float partial, PoseStack pose, MultiBufferSource buffers, Look look) {
		Look before = forced;
		forced = look;
		try {
			Minecraft.getInstance().getEntityRenderDispatcher().render(e, x, y, z, Mth.rotLerp(partial, e.yRotO, e.getYRot()), partial, pose, buffers, LightTexture.FULL_BRIGHT);
		} finally {
			forced = before;
		}
	}

	/** EntityRenderDispatcherMixin: what they are drawn into. */
	public static MultiBufferSource dress(MultiBufferSource buffers, Entity e) {
		Look look = forced != null ? forced : SpiritFx.look(e);
		if (look == null) return buffers;
		return of(buffers, look, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(e.position()));
	}

	/** Always lit, in one tint, and never red: what is hurt or dying here is not this. */
	private record Pale(VertexConsumer to, int tint) implements VertexConsumer {

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			to.setColor(tint >> 16 & 0xFF, tint >> 8 & 0xFF, tint & 0xFF, 255);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			to.setUv1(0, 10);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			to.setUv2(LightTexture.FULL_BRIGHT & 0xFFFF, LightTexture.FULL_BRIGHT >> 16);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			// the sides a little darker than the top, no more: it gives its own light
			to.setNormal(x * 0.35f, 1, z * 0.35f);
			return this;
		}
	}

	/** Takes everything and draws none of it. */
	private static final class Nothing implements VertexConsumer {
		// (a new one each time: the game refuses to draw into the same one twice)

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	}
}
