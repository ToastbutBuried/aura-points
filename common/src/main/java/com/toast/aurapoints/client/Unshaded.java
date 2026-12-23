package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;

/** CLIENT ONLY. Draws something without the darker sides the game gives every model: all of it is lit as if it faced up (light itself has no shadow side). */
public final class Unshaded implements VertexConsumer {

	private final VertexConsumer to;

	private Unshaded(VertexConsumer to) {
		this.to = to;
	}

	public static MultiBufferSource of(MultiBufferSource buffers) {
		return type -> new Unshaded(buffers.getBuffer(type));
	}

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
		to.setUv(u, v);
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
		to.setNormal(0, 1, 0);
		return this;
	}
}
