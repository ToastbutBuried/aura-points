package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.toast.aurapoints.shim.neoforge.client.event.ModelEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The ability effects' own materials. The server builds effects from block displays of vanilla blocks
 * (so they show for anyone); the client draws the blocks below with the mod's own models instead
 * (mixin/BlockDisplayRendererMixin). Shapes stay the same, and natural ground blocks (dirt, stone, sand...) are never
 * swapped, since abilities copy the terrain with them.
 */
public final class EffectModels {

	private EffectModels() {
	}

	/** A replacement material: its model, an optional full-bright overlay (glowing cracks...), how it's drawn. */
	private record Fx(ModelResourceLocation model, ModelResourceLocation glow, boolean translucent, boolean bright) {
	}

	private static final Map<Block, Fx> FX = new HashMap<>();

	private static ModelResourceLocation model(String name) {
		return com.toast.aurapoints.shim.ClientPlatform.get().standaloneModel(ResourceLocation.fromNamespaceAndPath("aurapoints", "block/fx/" + name));
	}

	private static void fx(Block block, String name, boolean overlay, boolean translucent, boolean bright) {
		FX.put(block, new Fx(model(name), overlay ? model(name + "_glow") : null, translucent, bright));
	}

	static {
		// Frost: Winter's Gate, Ice Shell, Permafrost
		fx(Blocks.ICE, "frost_ice", false, true, false);
		fx(Blocks.PACKED_ICE, "frost_ice_packed", false, false, false);
		fx(Blocks.BLUE_ICE, "frost_ice_deep", true, false, false);
		// Fire: the Sunfall meteor, Phoenix
		fx(Blocks.MAGMA_BLOCK, "meteor_rock", true, false, false);
		fx(Blocks.SHROOMLIGHT, "ember_core", false, false, true);
		// Water: Maelstrom's kraken tentacles, Tidal Ascension
		fx(Blocks.PRISMARINE, "kraken_skin", false, false, false);
		fx(Blocks.PRISMARINE_BRICKS, "kraken_suckers", false, false, false);
		fx(Blocks.DARK_PRISMARINE, "kraken_dark", false, false, false);
		// Shadow: the Umbral Ambush clone, Eclipse; Void
		fx(Blocks.BLACK_CONCRETE, "shadow_matter", true, false, false);
		fx(Blocks.BLACK_WOOL, "shadow_cloth", false, false, false);
		fx(Blocks.PURPLE_CONCRETE, "shadow_eye", false, false, true);
		fx(Blocks.CRYING_OBSIDIAN, "void_rift", true, false, false);
		fx(Blocks.PURPLE_STAINED_GLASS, "void_glass", false, true, true);
		// Light
		fx(Blocks.WHITE_CONCRETE, "light_core", false, false, true);
		fx(Blocks.YELLOW_STAINED_GLASS, "light_glass", false, true, true);
		// Verdant: roots, Thorn Sentinel, Overgrowth, the viper
		fx(Blocks.MANGROVE_ROOTS, "living_roots", false, false, false);
		fx(Blocks.ROOTED_DIRT, "living_soil", false, false, false);
		fx(Blocks.OAK_LOG, "living_bark", false, false, false);
		fx(Blocks.DARK_OAK_LOG, "elder_bark", false, false, false);
		fx(Blocks.MOSS_BLOCK, "verdant_moss", false, false, false);
		fx(Blocks.MOSS_CARPET, "verdant_moss_carpet", false, false, false);
		fx(Blocks.AZALEA_LEAVES, "verdant_leaves", false, false, false);
		fx(Blocks.FLOWERING_AZALEA_LEAVES, "verdant_bloom", true, false, false);
		fx(Blocks.BAMBOO_BLOCK, "viper_stem", false, false, false);
		fx(Blocks.BONE_BLOCK, "viper_tooth", false, false, false);
		fx(Blocks.RED_TERRACOTTA, "viper_maw", false, false, false);
		fx(Blocks.BLACKSTONE, "withered_vine", false, false, false);
		// Earth: boulders
		fx(Blocks.COBBLESTONE, "earth_boulder", false, false, false);
		fx(Blocks.MOSSY_COBBLESTONE, "earth_boulder_mossy", false, false, false);
		fx(Blocks.COBBLED_DEEPSLATE, "earth_boulder_deep", false, false, false);
		// Sand: the Tomb's hand, the Glass Spear (whole shapes, not materials: ability/Sand scales and turns them)
		fx(Blocks.CHISELED_SANDSTONE, "sand_hand", false, false, false);
		fx(Blocks.CHISELED_RED_SANDSTONE, "glass_spear", false, true, false);
	}

	/** The Skater's ice skates (client/SkateLayer): models/item, drawn on their own. */
	static final ModelResourceLocation SKATE_RIGHT = item("skater_skate_r"), SKATE_LEFT = item("skater_skate_l");
	/** Ice Lance and Ramp (client/SkateForms). */
	static final ModelResourceLocation ICE_LANCE = item("ice_lance"), ICE_RAMP = item("ice_ramp");

	/** Incandescent (client/WhiteFire). */
	static final ModelResourceLocation WHITE_FLAME = item("white_flame"), WHITE_BLADE = item("white_blade"), WHITE_COMET = item("white_comet"), LODESTAR = item("lodestar");

	/** Flash (client/FlashKnives): the knife (upright, the tip up), the mark over a tagged one, a piece of a bolt along z. */
	static final ModelResourceLocation MARKED_KNIFE = item("marked_knife"), KNIFE_MARK = item("knife_mark"), FLASH_ARC = item("flash_arc");

	/** Spore (client/SporeMotion, SporeLayer): the halves share one origin; the crust has a plate for each limb, in SporeLayer's order. */
	static final ModelResourceLocation PUFFBALL = item("puffball"), BOUNCE_CAP_STEM = item("bounce_cap_stem"), BOUNCE_CAP_CAP = item("bounce_cap_cap"), ROOT_CAP = item("root_cap"),
			SPROUT_CAP = item("sprout_cap"), HEALING_CAP = item("healing_cap"), TRAP_CAP_STEM = item("trap_cap_stem"), TRAP_CAP_CAP = item("trap_cap_cap"),
			TRIP_CAP_STEM = item("trip_cap_stem"), TRIP_CAP_CAP = item("trip_cap_cap");
	static final ModelResourceLocation[] CRUST_THIN = crust("thin"), CRUST_THICK = crust("thick");

	private static ModelResourceLocation[] crust(String kind) {
		return java.util.stream.Stream.of("leg_right", "leg_left", "arm_right", "arm_left", "body").map(limb -> item("overgrown_crust_" + limb + "_" + kind)).toArray(ModelResourceLocation[]::new);
	}

	/** Fate (client/FateFx): a model per card face, by the card's picture, and the piano. */
	static final Map<String, ModelResourceLocation> FATE_CARDS = new HashMap<>();
	static final ModelResourceLocation FATE_PIANO = item("fate_piano"), FATE_COIN = item("fate_coin"),
			FATE_HEAD = item("fate_dealer_head"), FATE_BODY = item("fate_dealer_body"), FATE_HAND_L = item("fate_dealer_hand_l"), FATE_HAND_R = item("fate_dealer_hand_r"), FATE_CHAIR = item("fate_chair");
	/** House Rules: the picture of each rule. */
	static final Map<String, ModelResourceLocation> FATE_RULES = new HashMap<>();
	/** The Trigger branch (client/TriggerFx), by name. */
	static final Map<String, ModelResourceLocation> TRIGGER = new HashMap<>();
	/** The Spirit aura (client/SpiritFx), by name. */
	static final Map<String, ModelResourceLocation> SPIRIT = new HashMap<>();
	/** The Redstone aura (client/RedstoneFx), by name. */
	static final Map<String, ModelResourceLocation> REDSTONE = new HashMap<>();

	static {
		for (var c : com.toast.aurapoints.ability.FateCards.Card.values()) FATE_CARDS.put(c.name(), item("fate_card_" + c.picture));
		for (var r : com.toast.aurapoints.ability.FateRules.Rule.values()) FATE_RULES.put(r.name(), item("fate_card_" + r.picture));
		for (var name : java.util.List.of("prime_mark_ring", "prime_mark_core", "coin", "catch_mark_ring", "catch_mark_hand", "warm_spot_scorch", "warm_spot_cold", "warm_spot_warm", "warm_spot_hot",
				"time_bomb_case", "time_bomb_lid", "time_bomb_hour", "time_bomb_minute", "time_bomb_charge_off", "time_bomb_charge_on")) TRIGGER.put(name, item(name));
		for (var name : java.util.List.of("soul_wisp", "soul_fist", "soul_lantern_frame", "soul_lantern_flame", "soul_lantern_ring", "haunt_mask", "possess_mark", "body_thread")) SPIRIT.put(name, item(name));
		for (var name : java.util.List.of("rig_boot", "rig_rod", "rig_plate", "rig_dozer", "rig_arm", "rig_fist", "rig_fist_sticky", "rig_pack", "rig_gun", "rig_bolt", "rig_part", "rig_rail", "rig_bundle", "rig_cart")) REDSTONE.put(name, item(name));
	}

	private static ModelResourceLocation item(String name) {
		return com.toast.aurapoints.shim.ClientPlatform.get().standaloneModel(ResourceLocation.fromNamespaceAndPath("aurapoints", "item/" + name));
	}

	/** Draws one of the models above, its 16 x 16 x 16 box from (0, 0, 0) to (1, 1, 1). */
	static void render(ModelResourceLocation id, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		var models = Minecraft.getInstance().getModelManager();
		BakedModel model = models.getModel(id);
		if (model == models.getMissingModel()) return;
		RenderType type = Sheets.cutoutBlockSheet();
		com.toast.aurapoints.shim.ClientPlatform.get().renderModel(Minecraft.getInstance().getBlockRenderer().getModelRenderer(), pose.last(), buffers.getBuffer(type),
				Blocks.PACKED_ICE.defaultBlockState(), model, 1f, 1f, 1f, light, overlay, type);
	}

	public static void registerModels(ModelEvent.RegisterAdditional event) {
		event.register(SKATE_RIGHT);
		event.register(SKATE_LEFT);
		event.register(ICE_LANCE);
		event.register(ICE_RAMP);
		for (var white : java.util.List.of(WHITE_FLAME, WHITE_BLADE, WHITE_COMET, LODESTAR)) event.register(white);
		for (var flash : java.util.List.of(MARKED_KNIFE, KNIFE_MARK, FLASH_ARC)) event.register(flash);
		for (var spore : java.util.List.of(PUFFBALL, BOUNCE_CAP_STEM, BOUNCE_CAP_CAP, ROOT_CAP, SPROUT_CAP, HEALING_CAP, TRAP_CAP_STEM, TRAP_CAP_CAP, TRIP_CAP_STEM, TRIP_CAP_CAP)) event.register(spore);
		for (var plates : java.util.List.of(CRUST_THIN, CRUST_THICK)) for (var plate : plates) event.register(plate);
		event.register(FATE_PIANO);
		event.register(FATE_COIN);
		FATE_CARDS.values().forEach(event::register);
		FATE_RULES.values().forEach(event::register);
		TRIGGER.values().forEach(event::register);
		SPIRIT.values().forEach(event::register);
		REDSTONE.values().forEach(event::register);
		for (var part : java.util.List.of(FATE_HEAD, FATE_BODY, FATE_HAND_L, FATE_HAND_R, FATE_CHAIR)) event.register(part);
		for (Fx fx : FX.values()) {
			event.register(fx.model);
			if (fx.glow != null) event.register(fx.glow);
		}
	}

	/** BlockDisplayRenderer hook: draws a block display's block with its effect model. False = not an effect material. */
	public static boolean renderBlock(BlockState state, PoseStack pose, MultiBufferSource buffers, int light) {
		Fx fx = FX.get(state.getBlock());
		if (fx == null) return false;
		var models = Minecraft.getInstance().getModelManager();
		BakedModel model = models.getModel(fx.model);
		if (model == models.getMissingModel()) return false;
		pose.pushPose();
		if (state.hasProperty(RotatedPillarBlock.AXIS)) { // logs, bamboo and bone blocks lie on their side
			Direction.Axis axis = state.getValue(RotatedPillarBlock.AXIS);
			if (axis != Direction.Axis.Y) {
				pose.translate(0.5, 0.5, 0.5);
				pose.mulPose(axis == Direction.Axis.X ? Axis.ZP.rotationDegrees(90) : Axis.XP.rotationDegrees(90));
				pose.translate(-0.5, -0.5, -0.5);
			}
		}
		var renderer = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
		RenderType type = fx.translucent ? Sheets.translucentCullBlockSheet() : Sheets.cutoutBlockSheet();
		com.toast.aurapoints.shim.ClientPlatform.get().renderModel(renderer, pose.last(), buffers.getBuffer(type), state, model, 1f, 1f, 1f,
				fx.bright ? LightTexture.FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, type);
		if (fx.glow != null) {
			BakedModel glow = models.getModel(fx.glow);
			if (glow != models.getMissingModel()) {
				RenderType cut = Sheets.cutoutBlockSheet();
				com.toast.aurapoints.shim.ClientPlatform.get().renderModel(renderer, pose.last(), buffers.getBuffer(cut), state, glow, 1f, 1f, 1f,
						LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, cut);
			}
		}
		pose.popPose();
		return true;
	}
}
