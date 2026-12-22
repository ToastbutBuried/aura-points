package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.toast.aurapoints.AuraPoints;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Consumer;

/**
 * CLIENT ONLY. A {@link PixelCanvas} on the screen: one small texture with hard pixels, painted again only when its picture
 * moves on (12 times a second, like the game's own animated textures). Textures nobody drew for two seconds are freed.
 */
final class PixelTexture {

	/** Pictures a second. */
	static final int FPS = 12;
	private static final Map<String, PixelTexture> ALL = new HashMap<>();

	final PixelCanvas canvas;
	private final DynamicTexture texture;
	private final ResourceLocation id;
	private long step = Long.MIN_VALUE, used;

	private PixelTexture(String key, float x, float y, float w, float h, float cell) {
		canvas = new PixelCanvas(x, y, w, h, cell);
		texture = new DynamicTexture(canvas.w, canvas.h, false);
		id = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "pixels/" + key);
		Minecraft.getInstance().getTextureManager().register(id, texture);
	}

	/** The texture of this name (a-z, 0-9, _), as large as asked for. */
	static PixelTexture of(String key, float x, float y, float w, float h, float cell) {
		PixelTexture t = ALL.get(key);
		if (t != null && (t.canvas.ox != x || t.canvas.oy != y || t.canvas.cell != cell || t.canvas.w != Math.max(1, Math.round(w / cell)) || t.canvas.h != Math.max(1, Math.round(h / cell)))) {
			t.free();
			t = null;
		}
		if (t == null) ALL.put(key, t = new PixelTexture(key, x, y, w, h, cell));
		t.used = Util.getMillis();
		return t;
	}

	/** Which picture of the animation this is; {@code seconds} as of AuraCard.time(). Each name changes at its own moment, so not all in one frame. */
	static long step(float seconds, String key) {
		return (long) Math.floor(seconds * FPS + (key.hashCode() & 7) / 8f);
	}

	/** Paints it if {@code now} is another picture than the last one. */
	void paint(long now, Consumer<PixelCanvas> painter) {
		if (now == step) return;
		step = now;
		canvas.clear();
		painter.accept(canvas);
		NativeImage image = texture.getPixels();
		if (image == null) return;
		int[] px = canvas.pixels;
		for (int y = 0, i = 0; y < canvas.h; y++) for (int x = 0; x < canvas.w; x++, i++) {
			int c = px[i];
			image.setPixelRGBA(x, y, c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF);
		}
		texture.upload();
	}

	/** At its own place, wherever the pose is. */
	void draw(GuiGraphics g, float alpha) {
		if (alpha <= 0.004f) return;
		g.flush();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		g.setColor(1, 1, 1, Math.min(1, alpha));
		g.pose().pushPose();
		g.pose().translate(canvas.ox, canvas.oy, 0);
		g.pose().scale(canvas.cell, canvas.cell, 1);
		g.blit(id, 0, 0, 0, 0, canvas.w, canvas.h, canvas.w, canvas.h);
		g.pose().popPose();
		g.setColor(1, 1, 1, 1);
	}

	private void free() {
		// closes the texture too
		Minecraft.getInstance().getTextureManager().release(id);
	}

	/** Every client tick. */
	static void sweep() {
		if (ALL.isEmpty()) return;
		long now = Util.getMillis();
		for (Iterator<PixelTexture> it = ALL.values().iterator(); it.hasNext(); ) {
			PixelTexture t = it.next();
			if (now - t.used < 2000) continue;
			t.free();
			it.remove();
		}
	}
}
