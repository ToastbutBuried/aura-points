package com.toast.aurapoints.client;

import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import net.minecraft.resources.ResourceLocation;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.fml.event.lifecycle.FMLClientSetupEvent;

/** CLIENT ONLY. Gives every player the ability animation layers (Player Animator). */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ClientAnimations {

	private ClientAnimations() {
	}

	public static final ResourceLocation BENDING = ResourceLocation.fromNamespaceAndPath("aurapoints", "fire_bending");
	public static final ResourceLocation BREATHING = ResourceLocation.fromNamespaceAndPath("aurapoints", "breathing");
	public static final ResourceLocation TOME_READ = ResourceLocation.fromNamespaceAndPath("aurapoints", "tome_read");
	public static final ResourceLocation SKATING = ResourceLocation.fromNamespaceAndPath("aurapoints", "skating");

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		// high priority: drawn over most other animations while bending
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(BENDING, 1000, BendingAnimation::new);
		// low priority: idle aura breathing (5.75) under everything else
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(BREATHING, 100, BreathingAnimation::new);
		// between them: the arm reading the Elementalist's tome (5.82.0, held style); casts and gestures take over
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(TOME_READ, 500, TomeReadAnimation::new);
		// the Skater on the ice (5.97.0): over breathing, under casts and gestures
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(SKATING, 400, SkatingAnimation::new);
		// the client settings get the NeoForge config screen (Mods > Aura Points > Config)
		event.enqueueWork(() -> com.toast.aurapoints.shim.ClientPlatform.get().registerConfigScreen());
		// menu icons (5.71.2): vanilla items, or the mod's drawn ones with the client option reworkedIcons
		event.enqueueWork(() -> com.toast.aurapoints.mixin.ItemPropertiesInvoker.aurapoints$register(com.toast.aurapoints.AuraPoints.ABILITY_ICON.get(),
				com.toast.aurapoints.item.Icons.REWORKED, (stack, level, entity, seed) -> com.toast.aurapoints.config.AuraClientConfig.REWORKED_ICONS.get() ? 1f : 0f));
	}

	/** The effect materials (client/EffectModels), loaded next to the block and item models. */
	@SubscribeEvent
	public static void onRegisterModels(com.toast.aurapoints.shim.neoforge.client.event.ModelEvent.RegisterAdditional event) {
		EffectModels.registerModels(event);
	}

	/** The training dummy's scarecrow model. */
	@SubscribeEvent
	public static void onRegisterLayers(com.toast.aurapoints.shim.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions event) {
		event.registerLayerDefinition(ScarecrowModel.LAYER, ScarecrowModel::createBodyLayer);
	}

	/** Frost's own particles (AuraPoints.FROST_SHARD / FROST_BURST / SNOW_GUST). */
	@SubscribeEvent
	public static void onRegisterParticles(com.toast.aurapoints.shim.neoforge.client.event.RegisterParticleProvidersEvent event) {
		event.registerSpriteSet(com.toast.aurapoints.AuraPoints.FROST_SHARD.get(), s -> new FrostParticle.Provider(s, FrostParticle.Kind.SHARD));
		event.registerSpriteSet(com.toast.aurapoints.AuraPoints.FROST_BURST.get(), s -> new FrostParticle.Provider(s, FrostParticle.Kind.BURST));
		event.registerSpriteSet(com.toast.aurapoints.AuraPoints.SNOW_GUST.get(), s -> new FrostParticle.Provider(s, FrostParticle.Kind.GUST));
	}

	/** Wind charges drawn by ShaderSafeWindChargeRenderer (vanilla unless shaderSafeWindCharges is on). */
	@SubscribeEvent
	public static void onRegisterRenderers(com.toast.aurapoints.shim.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
		event.registerEntityRenderer(net.minecraft.world.entity.EntityType.WIND_CHARGE, ShaderSafeWindChargeRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.TRAINING_DUMMY.get(), TrainingDummyRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.ARENA_CAMERA.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.ARENA_NPC.get(), ArenaNpcRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.VIPER_HEAD.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "verdant_viper", false));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SHADOW_CLONE.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "shadow_clone", true));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SEEKER_TANK.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "seeker", true));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.DRAGON_HEAD.get(), DragonHeadRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.IRON_FORM.get(), IronFormRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.PLATFORM.get(), CollisionPlatformRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.REAPER.get(), ReaperRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.WAVE_RAVAGER.get(), c -> new WaveBossRenderer<>(c, "wave_ravager", 1.2f));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.WAVE_EVOKER.get(), c -> new WaveBossRenderer<>(c, "wave_evoker", 0.5f));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.WAVE_REAPER.get(), c -> new WaveBossRenderer<>(c, "wave_reaper", 0f));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SPIRIT_BODY.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
		// (the Wild Hunt draws its riders without entities, client/SpiritHunt)
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.GHOST_RIDER.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "ghost_rider", true));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SHROOM_TITAN.get(), ShroomTitanRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.FROST_BEAR.get(), FrostBearRenderer::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.RELIC_WARDEN.get(), RelicWardenRenderer::new);
		// the Summoner's minions (5.84.0): vanilla looks for now
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SUMMON_ZOMBIE.get(), c -> new MinionRenderers.Undead(c, "summon_zombie"));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SUMMON_BRUTE.get(), c -> new MinionRenderers.Undead(c, "summon_brute"));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SUMMON_GIANT.get(), c -> new MinionRenderers.Undead(c, "summon_giant"));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SUMMON_SKELETON.get(), MinionRenderers.Bones::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SUMMON_SPIDER.get(), MinionRenderers.Crawler::new);
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SENTINEL_TREE.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "thorn_sentinel", false));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.KRAKEN_TENTACLE.get(), ctx -> new com.toast.aurapoints.geo.TurningGeoRenderer<>(ctx, "maelstrom_tentacle", false));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.SONIC_BLOSSOM.get(), ctx -> new com.toast.aurapoints.geo.AuraGeoRenderer<>(ctx, "sonic_blossom", true));
		event.registerEntityRenderer(com.toast.aurapoints.AuraPoints.LISTENING_TREE.get(), ctx -> new com.toast.aurapoints.geo.AuraGeoRenderer<>(ctx, "listening_tree", true));
	}
}
