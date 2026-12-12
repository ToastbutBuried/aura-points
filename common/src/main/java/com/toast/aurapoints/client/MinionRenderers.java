package com.toast.aurapoints.client;

import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.ZombieModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SkeletonRenderer;
import net.minecraft.client.renderer.entity.SpiderRenderer;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.layers.SpiderEyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;

/**
 * CLIENT ONLY. The Summoner's minions (5.84.0): vanilla models with their own textures
 * (textures/entity/summoner/, made by ~/blockbench-models/aurapoints/summoner/gen.py) and a full-bright eyes layer
 * (the soul light in their eyes and runes glows in the dark, like a spider's eyes).
 */
public final class MinionRenderers {

	private MinionRenderers() {
	}

	static ResourceLocation tex(String name) {
		return ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/summoner/" + name + ".png");
	}

	/** The glow layer's render type of a minion texture (RenderType.eyes is memoized: the same instance the layer uses). */
	static RenderType eyes(String name) {
		return RenderType.eyes(tex(name + "_eyes"));
	}

	/** Summoned zombie, Brute or Soul Giant (same model, own texture). */
	public static final class Undead extends ZombieRenderer {
		private final ResourceLocation texture;

		public Undead(EntityRendererProvider.Context context, String name) {
			super(context);
			texture = tex(name);
			RenderType eyes = RenderType.eyes(tex(name + "_eyes"));
			addLayer(new EyesLayer<Zombie, ZombieModel<Zombie>>(this) {
				@Override
				public RenderType renderType() {
					return eyes;
				}
			});
		}

		@Override
		public ResourceLocation getTextureLocation(Zombie entity) {
			return texture;
		}
	}

	public static final class Bones extends SkeletonRenderer<AbstractSkeleton> {
		private static final ResourceLocation TEXTURE = tex("summon_skeleton");
		private static final RenderType EYES = RenderType.eyes(tex("summon_skeleton_eyes"));

		public Bones(EntityRendererProvider.Context context) {
			super(context);
			addLayer(new EyesLayer<AbstractSkeleton, SkeletonModel<AbstractSkeleton>>(this) {
				@Override
				public RenderType renderType() {
					return EYES;
				}
			});
		}

		@Override
		public ResourceLocation getTextureLocation(AbstractSkeleton entity) {
			return TEXTURE;
		}
	}

	public static final class Crawler extends SpiderRenderer<Spider> {
		private static final ResourceLocation TEXTURE = tex("summon_spider");
		private static final RenderType EYES = RenderType.eyes(tex("summon_spider_eyes"));

		public Crawler(EntityRendererProvider.Context context) {
			super(context);
			layers.removeIf(l -> l instanceof SpiderEyesLayer); // the red vanilla eyes would sit over the soul ones
			addLayer(new EyesLayer<Spider, SpiderModel<Spider>>(this) {
				@Override
				public RenderType renderType() {
					return EYES;
				}
			});
		}

		@Override
		public ResourceLocation getTextureLocation(Spider entity) {
			return TEXTURE;
		}
	}
}
