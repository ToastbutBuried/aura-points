package com.toast.aurapoints;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraStats;
import com.toast.aurapoints.ability.AuraStunts;
import com.toast.aurapoints.ability.ShadowCloak;
import com.toast.aurapoints.ability.DashDive;
import com.toast.aurapoints.shim.fml.event.lifecycle.FMLCommonSetupEvent;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.loot.AuraConditions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import com.toast.aurapoints.shim.bus.api.IEventBus;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.event.BuildCreativeModeTabContentsEvent;
import com.toast.aurapoints.shim.neoforge.event.RegisterCommandsEvent;
import com.toast.aurapoints.shim.neoforge.event.entity.living.LivingDeathEvent;
import com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerEvent;
import com.toast.aurapoints.shim.neoforge.event.entity.living.LivingFallEvent;
import com.toast.aurapoints.shim.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.toast.aurapoints.shim.neoforge.event.entity.living.LivingDamageEvent;
import com.toast.aurapoints.shim.neoforge.event.server.ServerStartedEvent;
import com.toast.aurapoints.shim.neoforge.event.tick.ServerTickEvent;
import com.toast.aurapoints.shim.neoforge.registries.DeferredRegister;
import com.toast.aurapoints.shim.neoforge.registries.DeferredItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class AuraPoints {

	public static final String MOD_ID = "aurapoints";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
	public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
	public static final DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITY_TYPES =
			DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, MOD_ID);

	/** Frost's own particles (client/FrostParticle): shard = flying ice splinter, burst = flash ring, gust = drifting snow. */
	public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLE_TYPES =
			DeferredRegister.create(net.minecraft.core.registries.Registries.PARTICLE_TYPE, MOD_ID);
	public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> FROST_SHARD =
			PARTICLE_TYPES.register("frost_shard", () -> new net.minecraft.core.particles.SimpleParticleType(false) {});
	public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> FROST_BURST =
			PARTICLE_TYPES.register("frost_burst", () -> new net.minecraft.core.particles.SimpleParticleType(false) {});
	public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> SNOW_GUST =
			PARTICLE_TYPES.register("snow_gust", () -> new net.minecraft.core.particles.SimpleParticleType(false) {});

	/** The Frost Bear boss (geo/FrostBear): saved, summonable, scales with generic.scale. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.FrostBear>> FROST_BEAR =
			ENTITY_TYPES.register("frost_bear", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.FrostBear>of(com.toast.aurapoints.geo.FrostBear::new, net.minecraft.world.entity.MobCategory.MONSTER)
					.sized(1.4f, 1.5f).fireImmune().clientTrackingRange(16).updateInterval(2).build("frost_bear"));

	/** The Mage Summoner's minions (5.84.0, entity/ + ability/Summoner): never saved, vanilla looks for now. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SummonZombie>> SUMMON_ZOMBIE =
			ENTITY_TYPES.register("summon_zombie", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SummonZombie>of(com.toast.aurapoints.entity.SummonZombie::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.95f).eyeHeight(1.74f).noSave().noSummon().clientTrackingRange(10).updateInterval(2).build("summon_zombie"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SummonSkeleton>> SUMMON_SKELETON =
			ENTITY_TYPES.register("summon_skeleton", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SummonSkeleton>of(com.toast.aurapoints.entity.SummonSkeleton::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.99f).eyeHeight(1.74f).noSave().noSummon().clientTrackingRange(10).updateInterval(2).build("summon_skeleton"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SummonSpider>> SUMMON_SPIDER =
			ENTITY_TYPES.register("summon_spider", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SummonSpider>of(com.toast.aurapoints.entity.SummonSpider::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.4f, 0.9f).eyeHeight(0.65f).noSave().noSummon().clientTrackingRange(10).updateInterval(2).build("summon_spider"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SummonBrute>> SUMMON_BRUTE =
			ENTITY_TYPES.register("summon_brute", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SummonBrute>of(com.toast.aurapoints.entity.SummonBrute::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.95f).eyeHeight(1.74f).noSave().noSummon().clientTrackingRange(10).updateInterval(2).build("summon_brute"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SummonBrute>> SUMMON_GIANT =
			ENTITY_TYPES.register("summon_giant", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SummonBrute>of(com.toast.aurapoints.entity.SummonBrute::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.95f).eyeHeight(1.74f).noSave().noSummon().clientTrackingRange(12).updateInterval(2).build("summon_giant"));

	/** The Relic Trials' guardian (rift/RelicWarden): never saved, one skin per relic aura. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.rift.RelicWarden>> RELIC_WARDEN =
			ENTITY_TYPES.register("relic_warden", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.rift.RelicWarden>of(com.toast.aurapoints.rift.RelicWarden::new, net.minecraft.world.entity.MobCategory.MONSTER)
					.sized(2.25f, 4.5f).fireImmune().clientTrackingRange(16).updateInterval(2).noSave().build("relic_warden"));

	/** The Aura Arena's training dummy (arena/TrainingDummy). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.TrainingDummy>> TRAINING_DUMMY =
			ENTITY_TYPES.register("training_dummy", () -> net.minecraft.world.entity.EntityType.Builder
					.of(com.toast.aurapoints.arena.TrainingDummy::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.95f).clientTrackingRange(8).updateInterval(1).build("training_dummy"));

	/** The Aura Arena's clickable NPCs (arena/ArenaNpc). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.ArenaNpc>> ARENA_NPC =
			ENTITY_TYPES.register("arena_npc", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.arena.ArenaNpc>of(com.toast.aurapoints.arena.ArenaNpc::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.8f).clientTrackingRange(10).updateInterval(2).build("arena_npc"));

	/** The Aura Arena's duel-intro camera (arena/ArenaCamera): drawn as nothing. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.ArenaCamera>> ARENA_CAMERA =
			ENTITY_TYPES.register("arena_camera", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.arena.ArenaCamera>of(com.toast.aurapoints.arena.ArenaCamera::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.1f, 0.1f).noSave().clientTrackingRange(16).updateInterval(1).build("arena_camera"));

	/** A solid flat box players stand on, a collision box for mounts and datapack models (entity/CollisionPlatform). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.CollisionPlatform>> PLATFORM =
			ENTITY_TYPES.register("platform", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.CollisionPlatform>of(com.toast.aurapoints.entity.CollisionPlatform::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(2.0f, 0.5f).fireImmune().clientTrackingRange(10).updateInterval(1).build("platform"));

	/** Verdant Viper's head, drawn by GeckoLib (geo/ViperHead). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.ViperHead>> VIPER_HEAD =
			ENTITY_TYPES.register("viper_head", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.ViperHead>of(com.toast.aurapoints.geo.ViperHead::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.5f, 0.75f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("viper_head"));
	/** Trigger's Seeker, drawn by GeckoLib (geo/SeekerTank). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.SeekerTank>> SEEKER_TANK =
			ENTITY_TYPES.register("seeker", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.SeekerTank>of(com.toast.aurapoints.geo.SeekerTank::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 0.6f).noSave().noSummon().fireImmune().clientTrackingRange(8).updateInterval(1).build("seeker"));
	/** Every metal shape of the Ironbound branch: shards, cables, plates, blades (entity/IronForm, ability/Ironbound). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.IronForm>> IRON_FORM =
			ENTITY_TYPES.register("iron_form", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.IronForm>of(com.toast.aurapoints.entity.IronForm::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.5f, 0.5f).noSave().noSummon().fireImmune().clientTrackingRange(8).updateInterval(1).build("iron_form"));
	/** The shadow eastern dragon's head (geo/DragonHead): a saved, summonable LivingEntity (generic.scale works) a datapack drives by Motion/Rotation; no player interaction. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.DragonHead>> DRAGON_HEAD =
			ENTITY_TYPES.register("dragon_head", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.DragonHead>of(com.toast.aurapoints.geo.DragonHead::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.0f, 1.0f).fireImmune().clientTrackingRange(10).updateInterval(1).build("dragon_head"));
	/** The Shadow reaper (geo/Reaper): saved, summonable, generic.scale works; a datapack starts its slash and slam by NBT. */
	/** The walking mushroom of Spore's Ultimate (ability/Spore): its rider's client moves it like a horse. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.ShroomTitan>> SHROOM_TITAN =
			ENTITY_TYPES.register("shroom_titan", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.ShroomTitan>of(com.toast.aurapoints.geo.ShroomTitan::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(2.3f, 3.9f).noSave().noSummon().clientTrackingRange(10).updateInterval(1).build("shroom_titan"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.Reaper>> REAPER =
			ENTITY_TYPES.register("reaper", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.Reaper>of(com.toast.aurapoints.geo.Reaper::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.0f, 2.6f).fireImmune().clientTrackingRange(10).updateInterval(1).build("reaper"));
	/** Wave Survival's bosses (5.88.0, arena/WaveBosses): never saved; outside a run they only stand there. */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.RavagerBoss>> WAVE_RAVAGER =
			ENTITY_TYPES.register("wave_ravager", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.arena.RavagerBoss>of(com.toast.aurapoints.arena.RavagerBoss::new, net.minecraft.world.entity.MobCategory.MONSTER)
					.sized(1.95f, 2.2f).passengerAttachments(2.35f).noSave().fireImmune().clientTrackingRange(10).updateInterval(1).build("wave_ravager"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.EvokerBoss>> WAVE_EVOKER =
			ENTITY_TYPES.register("wave_evoker", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.arena.EvokerBoss>of(com.toast.aurapoints.arena.EvokerBoss::new, net.minecraft.world.entity.MobCategory.MONSTER)
					.sized(0.7f, 2.1f).noSave().fireImmune().clientTrackingRange(10).updateInterval(1).build("wave_evoker"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.arena.ReaperBoss>> WAVE_REAPER =
			ENTITY_TYPES.register("wave_reaper", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.arena.ReaperBoss>of(com.toast.aurapoints.arena.ReaperBoss::new, net.minecraft.world.entity.MobCategory.MONSTER)
					.sized(1.0f, 2.6f).noSave().fireImmune().clientTrackingRange(10).updateInterval(1).build("wave_reaper"));
	/** Spirit: the body somebody's soul has left, hittable and drawn as nothing (entity/SpiritBody); a ghost horse with its rider, which only clients make (geo/GhostRider). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.entity.SpiritBody>> SPIRIT_BODY =
			ENTITY_TYPES.register("spirit_body", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.entity.SpiritBody>of(com.toast.aurapoints.entity.SpiritBody::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.8f).eyeHeight(1.62f).noSave().noSummon().clientTrackingRange(10).updateInterval(2).build("spirit_body"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.GhostRider>> GHOST_RIDER =
			ENTITY_TYPES.register("ghost_rider", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.GhostRider>of(com.toast.aurapoints.geo.GhostRider::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.1f, 2.6f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("ghost_rider"));
	/** Umbral Ambush's shadow clone, the Thorn Sentinel's tree and Maelstrom's tentacles, drawn by GeckoLib (geo/). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.ShadowClone>> SHADOW_CLONE =
			ENTITY_TYPES.register("shadow_clone", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.ShadowClone>of(com.toast.aurapoints.geo.ShadowClone::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 1.9f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("shadow_clone"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.SentinelTree>> SENTINEL_TREE =
			ENTITY_TYPES.register("sentinel_tree", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.SentinelTree>of(com.toast.aurapoints.geo.SentinelTree::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.0f, 3.4f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("sentinel_tree"));
	/** Resonance's Sonic Blossom and Listening Tree, drawn by GeckoLib (geo/). */
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.SonicBlossom>> SONIC_BLOSSOM =
			ENTITY_TYPES.register("sonic_blossom", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.SonicBlossom>of(com.toast.aurapoints.geo.SonicBlossom::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.6f, 0.8f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("sonic_blossom"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.ListeningTree>> LISTENING_TREE =
			ENTITY_TYPES.register("listening_tree", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.ListeningTree>of(com.toast.aurapoints.geo.ListeningTree::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(1.0f, 3.8f).noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(1).build("listening_tree"));
	public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.toast.aurapoints.geo.KrakenTentacle>> KRAKEN_TENTACLE =
			ENTITY_TYPES.register("kraken_tentacle", () -> net.minecraft.world.entity.EntityType.Builder
					.<com.toast.aurapoints.geo.KrakenTentacle>of(com.toast.aurapoints.geo.KrakenTentacle::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(0.7f, 4.8f).noSave().noSummon().fireImmune().clientTrackingRange(12).updateInterval(1).build("kraken_tentacle"));

	// Looks for Resonance's plants and tentacles (block displays / client drawing only): never placed, no item, no drops.
	public static final com.toast.aurapoints.shim.neoforge.registries.DeferredBlock<net.minecraft.world.level.block.Block> RESONANCE_BARK = BLOCKS.registerBlock(
			"resonance_bark", net.minecraft.world.level.block.RotatedPillarBlock::new, look());
	public static final com.toast.aurapoints.shim.neoforge.registries.DeferredBlock<net.minecraft.world.level.block.Block> RESONANCE_FLESH = BLOCKS.registerBlock(
			"resonance_flesh", net.minecraft.world.level.block.Block::new, look());
	public static final com.toast.aurapoints.shim.neoforge.registries.DeferredBlock<net.minecraft.world.level.block.Block> RESONANCE_GLOW = BLOCKS.registerBlock(
			"resonance_glow", net.minecraft.world.level.block.Block::new, look().lightLevel(s -> 10));
	/** The Sonic Blossom's petals and heart (item displays). */
	public static final DeferredItem<Item> RESONANCE_PETAL = ITEMS.registerSimpleItem("resonance_petal");
	public static final DeferredItem<Item> RESONANCE_BUD = ITEMS.registerSimpleItem("resonance_bud");

	private static net.minecraft.world.level.block.state.BlockBehaviour.Properties look() {
		return net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().noLootTable().strength(-1.0f, 3600000.0f);
	}

	public static final DeferredItem<Item> ROKAKA_FRUIT_ITEM = ITEMS.registerItem(
			"rokaka_fruit",
			com.toast.aurapoints.item.RokakaFruitItem::new,
			new Item.Properties()
	);

	public static final DeferredItem<Item> BOSS_SIGIL_ITEM = ITEMS.registerItem(
			"boss_sigil",
			com.toast.aurapoints.item.BossSigilItem::new,
			new Item.Properties()
	);
	/** Opens the in-game balance editor; owner + whitelist only (/aura balance). */
	public static final DeferredItem<Item> BALANCE_TOME = ITEMS.registerItem(
			"balance_tome",
			com.toast.aurapoints.item.BalanceTomeItem::new,
			new Item.Properties()
	);

	/** The player menu + tutorial (menu/AuraBook); every player gets one, /aura book gives another. */
	public static final DeferredItem<Item> AURA_BOOK = ITEMS.registerItem(
			"aura_book",
			com.toast.aurapoints.item.AuraBookItem::new,
			new Item.Properties()
	);

	/** Dropped by the Frost Bear when it flees; flies and strikes, then a blizzard (item/BlueBellItem). */
	public static final DeferredItem<Item> BLUE_BELL = ITEMS.registerItem("blue_bell", com.toast.aurapoints.item.BlueBellItem::new, new Item.Properties());

	/** Elemental relics (5.40.0, ability/Relics): one per aura but Resonance, "relic_<aura>". */
	public static final java.util.Map<com.toast.aurapoints.ability.AuraType, DeferredItem<Item>> RELICS = registerRelics();

	private static java.util.Map<com.toast.aurapoints.ability.AuraType, DeferredItem<Item>> registerRelics() {
		java.util.Map<com.toast.aurapoints.ability.AuraType, DeferredItem<Item>> out = new java.util.EnumMap<>(com.toast.aurapoints.ability.AuraType.class);
		for (com.toast.aurapoints.ability.AuraType a : com.toast.aurapoints.ability.Relics.AURAS) {
			out.put(a, ITEMS.registerItem("relic_" + a.id(), props -> new com.toast.aurapoints.item.RelicItem(a, props),
					new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));
		}
		return out;
	}

	/** Relic Trials (5.46.0, rift/): a rift's shard (aura + run in custom data, model by custom_model_data = Relics.AURAS index + 1) and the Resonance Hunt's fork. Only exist inside a rift. */
	public static final DeferredItem<Item> RELIC_SHARD = ITEMS.registerItem("relic_shard", com.toast.aurapoints.item.RelicShardItem::new,
			new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON));
	public static final DeferredItem<Item> TUNING_FORK = ITEMS.registerItem("tuning_fork", com.toast.aurapoints.item.TuningForkItem::new, new Item.Properties().stacksTo(1));

	/** Ironbound (5.96.0): a shard taken into the hand; only real while its owner holds it (ability/Ironbound). */
	public static final DeferredItem<Item> IRON_SHARD = ITEMS.registerItem("iron_shard", com.toast.aurapoints.item.IronShardItem::new, new Item.Properties());

	/** Not obtainable: only the frost shard model the Frost aura's Ice Spike shows in the hand and in flight (ability/IceSpike). */
	public static final DeferredItem<Item> ICE_SPIKE_SHARD = ITEMS.registerSimpleItem("ice_spike_shard");
	// the Awakening Altar's ritual props (AltarRitual flies them as item displays); altar_cap picks its aura by custom_model_data 1..10
	public static final DeferredItem<Item> ALTAR_CORE = ITEMS.registerSimpleItem("altar_core");
	public static final DeferredItem<Item> ALTAR_CAP = ITEMS.registerSimpleItem("altar_cap");
	public static final DeferredItem<Item> ALTAR_SIGIL = ITEMS.registerSimpleItem("altar_sigil");
	// the Altar Hall's pillars, their vein sections (altar_vein: custom_model_data (aura - 1) * 6 + section + 1) and the portal swirl, 5.30
	public static final DeferredItem<Item> ALTAR_PILLAR = ITEMS.registerSimpleItem("altar_pillar");
	public static final DeferredItem<Item> ALTAR_VEIN = ITEMS.registerSimpleItem("altar_vein");
	/** The trial gates' veils (5.55): one model per aura and layer (custom_model_data). Displays only. */
	public static final DeferredItem<Item> TRIAL_VEIL = ITEMS.registerSimpleItem("trial_veil");
	public static final DeferredItem<Item> ALTAR_PORTAL = ITEMS.registerSimpleItem("altar_portal");
	/** Not obtainable: the shadow dragon's body segments, shown by datapacks as item displays (16 px long on Z, 8x8 cross-section). */
	public static final DeferredItem<Item> DRAGON_SEGMENT_A = ITEMS.registerSimpleItem("dragon_segment_a");
	public static final DeferredItem<Item> DRAGON_SEGMENT_B = ITEMS.registerSimpleItem("dragon_segment_b");
	/** Not obtainable: the Thorn Sentinel seed in flight . */
	public static final DeferredItem<Item> THORN_SEED = ITEMS.registerSimpleItem("thorn_seed");
	/** Not obtainable: the HUD's ability icons, one per custom_model_data (network/ClientAuraHud.icon). */
	public static final DeferredItem<Item> ABILITY_ICON = ITEMS.registerSimpleItem("ability_icon");
	/** Mage (5.62.0): the wand Arcane Bolt, Barrier and Orb are cast with, and the spell looks (orb, wisp, prism) by custom_model_data. */
	public static final DeferredItem<Item> APPRENTICE_WAND = ITEMS.registerItem("apprentice_wand", com.toast.aurapoints.item.ApprenticeStaffItem::new,
			new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON));
	public static final DeferredItem<Item> MAGE_FX = ITEMS.registerSimpleItem("mage_fx");

	/** Test phase, owner only (/aura mjolnir). */
	public static final DeferredItem<Item> MJOLNIR_ITEM = ITEMS.registerItem(
			"mjolnir",
			com.toast.aurapoints.item.MjolnirItem::new,
			new Item.Properties()
	);

	// The handheld weapons, one per aura (ability/Handhelds). Damage = total attack damage, speed = attacks per second.
	public static final DeferredItem<Item> LEVIATHANS_ANCHOR = handheld("leviathans_anchor", AuraAbilities.Ability.MAELSTROM, 9.0, 0.9,
			"A giant anchor on a glowing chain of kraken tentacles.");
	public static final DeferredItem<Item> PHOENIX_FANGS = handheld("phoenix_fangs", AuraAbilities.Ability.SUNFALL, 5.0, 2.6,
			"Daggers like phoenix talons, their blades glowing like lava.");
	public static final DeferredItem<Item> STORMCALLER_GLAIVE = handheld("stormcaller_glaive", AuraAbilities.Ability.EYE_OF_THE_STORM, 7.0, 1.4,
			"A throwing blade with a ring of wind around it.");
	public static final DeferredItem<Item> SOUL_REAPER = handheld("soul_reaper", AuraAbilities.Ability.UMBRAL_AMBUSH, 8.0, 1.2,
			"A scythe with a blade of pure shadow; little souls drift all around it.");
	public static final DeferredItem<Item> ABSOLUTE_ZERO = handheld("absolute_zero", AuraAbilities.Ability.WINTERS_GATE, 8.0, 1.4,
			"A great sword of ice that never melts; cold mist runs down it.");
	public static final DeferredItem<Item> ZEUS_GAUNTLETS = handheld("zeus_gauntlets", AuraAbilities.Ability.CHAIN_STRIKE, 6.0, 2.2,
			"Golden gauntlets, lightning crackling over the fists.");
	public static final DeferredItem<Item> WORLD_TREE_BOW = ITEMS.registerItem(
			"world_tree_bow",
			com.toast.aurapoints.item.WorldTreeBowItem::new,
			new Item.Properties()
	);

	private static DeferredItem<Item> handheld(String name, AuraAbilities.Ability ability, double damage, double speed, String look) {
		return ITEMS.registerItem(name, props -> new com.toast.aurapoints.item.HandheldItem(props, ability, damage, speed, look), new Item.Properties());
	}

	/** Every handheld weapon, in aura order. */
	public static java.util.List<DeferredItem<Item>> handhelds() {
		return java.util.List.of(SOUL_REAPER, LEVIATHANS_ANCHOR, PHOENIX_FANGS, STORMCALLER_GLAIVE, ABSOLUTE_ZERO, WORLD_TREE_BOW, ZEUS_GAUNTLETS);
	}

	/** Called once by the loader layer, before registration (NeoForge: the mod constructor; Fabric: onInitialize). */
	public static void init(IEventBus modEventBus) {
		// per-player client settings (config/aurapoints-client.toml); only loaded on clients
		// 5.68.0 moved options into new sections: an old file is read first, its values are put back on the first client tick
		if (com.toast.aurapoints.shim.Platform.get().isClient())
			com.toast.aurapoints.config.ClientConfigMigration.stash(com.toast.aurapoints.shim.Platform.get().configDir().resolve("aurapoints-client.toml"));
		com.toast.aurapoints.shim.Platform.get().registerClientConfig(com.toast.aurapoints.config.AuraClientConfig.SPEC, "aurapoints-client.toml");
		ITEMS.register(modEventBus);
		BLOCKS.register(modEventBus);
		ENTITY_TYPES.register(modEventBus);
		PARTICLE_TYPES.register(modEventBus);
		modEventBus.addListener(com.toast.aurapoints.shim.neoforge.event.entity.EntityAttributeCreationEvent.class, event -> {
			event.put(TRAINING_DUMMY.get(), com.toast.aurapoints.arena.TrainingDummy.createAttributes().build());
			event.put(ARENA_NPC.get(), com.toast.aurapoints.arena.ArenaNpc.createAttributes().build());
			event.put(DRAGON_HEAD.get(), com.toast.aurapoints.geo.DragonHead.createAttributes().build());
			event.put(PLATFORM.get(), com.toast.aurapoints.entity.CollisionPlatform.createAttributes().build());
			event.put(REAPER.get(), com.toast.aurapoints.geo.Reaper.createAttributes().build());
			event.put(WAVE_RAVAGER.get(), com.toast.aurapoints.arena.WaveBoss.createAttributes().build());
			event.put(WAVE_EVOKER.get(), com.toast.aurapoints.arena.WaveBoss.createAttributes().build());
			event.put(WAVE_REAPER.get(), com.toast.aurapoints.arena.WaveBoss.createAttributes().build());
			event.put(SHROOM_TITAN.get(), com.toast.aurapoints.geo.ShroomTitan.createAttributes().build());
			event.put(SPIRIT_BODY.get(), com.toast.aurapoints.entity.SpiritBody.createAttributes().build());
			event.put(FROST_BEAR.get(), com.toast.aurapoints.geo.FrostBear.createAttributes().build());
			event.put(RELIC_WARDEN.get(), com.toast.aurapoints.rift.RelicWarden.createAttributes().build());
			event.put(SUMMON_ZOMBIE.get(), com.toast.aurapoints.entity.SummonZombie.createAttributes().build());
			event.put(SUMMON_SKELETON.get(), com.toast.aurapoints.entity.SummonSkeleton.createAttributes().build());
			event.put(SUMMON_SPIDER.get(), com.toast.aurapoints.entity.SummonSpider.createAttributes().build());
			event.put(SUMMON_BRUTE.get(), com.toast.aurapoints.entity.SummonBrute.createAttributes().build());
			event.put(SUMMON_GIANT.get(), com.toast.aurapoints.entity.SummonBrute.createGiantAttributes().build());
		});
		com.toast.aurapoints.ability.AuraSounds.SOUNDS.register(modEventBus);
		AuraConditions.CONDITIONS.register(modEventBus);
		AuraStats.STATS.register(modEventBus);
		modEventBus.addListener(BuildCreativeModeTabContentsEvent.class, AuraPoints::addCreative);
		modEventBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(AuraStats::createStats));

		// Game-bus event handlers (combat, ticks, commands) live in the nested GameEvents class and the other
		// @EventBusSubscriber classes; the loader layer registers them all (shim/AuraBus).

		LOGGER.info("Aura Points initialized (skill tree categories '{}', '{}' and '{}' ship in data/puffish_skills).",
				AuraConfig.PUFFISH_CATEGORY_MAIN, AuraConfig.PUFFISH_CATEGORY_ABILITIES, AuraConfig.PUFFISH_CATEGORY_PVP);
	}

	/** A vanilla creative tab's key (CreativeModeTabs keeps them private outside NeoForge). */
	private static net.minecraft.resources.ResourceKey<net.minecraft.world.item.CreativeModeTab> tab(String name) {
		return net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB,
				net.minecraft.resources.ResourceLocation.withDefaultNamespace(name));
	}

	private static void addCreative(BuildCreativeModeTabContentsEvent event) {
		if (event.getTabKey().equals(tab("ingredients"))) {
			event.accept(ROKAKA_FRUIT_ITEM);
			event.accept(BOSS_SIGIL_ITEM);
			event.accept(BLUE_BELL);
		}
		if (event.getTabKey().equals(tab("tools_and_utilities"))) {
			event.accept(AURA_BOOK);
			for (DeferredItem<Item> relic : RELICS.values()) event.accept(relic);
		}

	}

	// ---------------------------------------------------------------
	// Game-bus events: ticks, combat, commands
	// ---------------------------------------------------------------

	@EventBusSubscriber(modid = MOD_ID)
	public static class GameEvents {

		/** Balance values: (re)read config/aurapoints-*.json at startup and on every /reload. */
		@SubscribeEvent
		public static void onAddReloadListeners(com.toast.aurapoints.shim.neoforge.event.AddReloadListenerEvent event) {
			event.addListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> {
				com.toast.aurapoints.config.AuraBalance.load();
				com.toast.aurapoints.config.CommandRules.load();
			});
		}

		/** Creates the Aura currency objective up front so datapacks can add to it right away. */
		@SubscribeEvent
		public static void onServerStarted(ServerStartedEvent event) {
			AuraAbilities.allLocked = AuraState.get(event.getServer()).allLocked;
			AuraCurrency.objective(event.getServer());
			AuraHooks.createObjectives(event.getServer());
			com.toast.aurapoints.arena.ArenaBuilder.buildIfNeeded(event.getServer());
			try {
				Tickets.load();
			} catch (Exception e) {
				LOGGER.error("Tickets failed to load - the server keeps going without them", e);
			}
			// writes config/aurapoints-chains.json when it is missing
			com.toast.aurapoints.ability.Chains.all();
		}

		/** Ticket mode: the next chat message becomes the ticket. */
		@SubscribeEvent
		public static void onServerChat(com.toast.aurapoints.shim.neoforge.event.ServerChatEvent event) {
			Tickets.onChat(event);
		}

		// -------------------------------------------------------
		// Every tick: landing gives the double jump back.
		// Every 10 ticks: Berserker refresh. Berserker's Aura is a live
		// attack-damage modifier tracking current health %, refreshed every
		// 0.5s - responsive without recomputing every tick.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onServerTick(ServerTickEvent.Post event) {
			MinecraftServer server = event.getServer();
			boolean berserkerTick = server.getTickCount() % 10 == 0;

			AuraFx.tick(server);
			AuraStunts.tick(server);
			ScreenFxHooks.tick(server);
			com.toast.aurapoints.menu.Tutorial.tick(server);
			Changelog.tick(server);
			com.toast.aurapoints.ability.FireBending.tickShots(server);
			com.toast.aurapoints.ability.AuraFire.tick(server);
			com.toast.aurapoints.ability.MagmaPools.tickAll(server);
			com.toast.aurapoints.ability.PhantomDecoy.tickAll(server);
			com.toast.aurapoints.ability.Stun.tick(server);
			com.toast.aurapoints.ability.WindLaunch.tick(server);
			com.toast.aurapoints.ability.IceSpike.tickAll(server);
			com.toast.aurapoints.ability.VineRoots.tickAll(server);
			com.toast.aurapoints.ability.Entanglement.tickAll(server);
			com.toast.aurapoints.ability.VerdantViper.tickAll(server);
			com.toast.aurapoints.ability.Thunderbolt.tickAll(server);
			com.toast.aurapoints.ability.Chidori.tickAll(server);
			com.toast.aurapoints.ability.Mjolnir.tickAll(server);
			com.toast.aurapoints.ability.MjolnirSummon.tickAll(server);
			com.toast.aurapoints.ability.Handhelds.tickAll(server);
			com.toast.aurapoints.ability.Resonance.tickAll(server);
			com.toast.aurapoints.ability.Rooted.tick(server);
			com.toast.aurapoints.arena.Arena.tick(server);
			com.toast.aurapoints.ability.Ultimates.tickAll(server);
			com.toast.aurapoints.ability.Earth.tickAll(server);
			com.toast.aurapoints.ability.Ironbound.tickAll(server);
			com.toast.aurapoints.ability.SkateMoves.tickAll(server);
			com.toast.aurapoints.ability.Avalanche.tickAll(server);
			com.toast.aurapoints.ability.Fate.tickAll(server);
			com.toast.aurapoints.ability.Sand.tickAll(server);
			com.toast.aurapoints.ability.Gardening.tickAll(server);
			com.toast.aurapoints.ability.Light.tickAll(server);
			com.toast.aurapoints.ability.Incandescent.tickAll(server);
			com.toast.aurapoints.ability.Flash.tickAll(server);
			com.toast.aurapoints.ability.Spore.tickAll(server);
			com.toast.aurapoints.ability.Trigger.tickAll(server);
			com.toast.aurapoints.ability.Spirit.tickAll(server);
			com.toast.aurapoints.ability.Redstone.tickAll(server);
			com.toast.aurapoints.ability.Gravity.tickAll(server);
			com.toast.aurapoints.ability.Blood.tickAll(server);
			com.toast.aurapoints.ability.Mage.tickAll(server);
			com.toast.aurapoints.ability.VoidAura.tickAll(server);
			com.toast.aurapoints.ability.Reactions.tickAll(server);
			com.toast.aurapoints.weather.Storms.tickAll(server);
			com.toast.aurapoints.rift.Rifts.tickAll(server);
			com.toast.aurapoints.shrine.Shrines.tickAll(server);
			com.toast.aurapoints.ability.Combos.tickAll(server);
			com.toast.aurapoints.arena.AltarRitual.tickAll(server);
			com.toast.aurapoints.arena.AuraTrial.tickAll(server);
			com.toast.aurapoints.ability.Casts.tickAll(server);
			com.toast.aurapoints.ability.TouchedMobs.tickAll(server);
			com.toast.aurapoints.cosmetic.Weekly.tick(server);
			com.toast.aurapoints.ability.PartyHud.tick(server);

			AuraState state = AuraState.get(server);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				AuraAbilities.tickDoubleJump(player);
				AuraPlayerData data = state.getOrCreate(player.getUUID());
				AuraAbilities.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Earth.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Ironbound.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Skater.tickPassives(player, data);
				com.toast.aurapoints.ability.Trigger.tickPassives(player, data);
				com.toast.aurapoints.ability.Spirit.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Redstone.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Gravity.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Incandescent.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Sand.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Relics.tick(player, server.getTickCount());
				com.toast.aurapoints.ability.Light.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Blood.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.Mage.tickPassives(player, data, server.getTickCount());
				com.toast.aurapoints.ability.VoidAura.tickPassives(player, data, server.getTickCount());
				AuraHooks.syncCooldowns(player, server.getTickCount());
				com.toast.aurapoints.ability.IdleAnimations.tick(player, data, server.getTickCount());
				com.toast.aurapoints.cosmetic.Cosmetics.tick(player, data, server.getTickCount());
				if (berserkerTick) {
					boolean hasBerserker = AuraAbilities.hasAbility(data, AuraAbilities.Ability.BERSERKER);
					AuraAbilities.refreshBerserkerModifier(player, hasBerserker);
				}
			}
			// last: every particle the abilities sent this tick, one bundle per player
			AuraFx.flushParticles();
		}

		// -------------------------------------------------------
		// Incoming-damage modifiers: Iron Skin (victim), Executioner and
		// Gale Rider (attacker). LivingIncomingDamageEvent fires BEFORE
		// damage is finalized and for every damage type, magic included,
		// so this is the right place to adjust the amount.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onIncomingDamage(LivingIncomingDamageEvent event) {
			// Spirit: a soul can't be hit (its body can), nor a ghost; ghosts, steered mobs and the raised hit only whom they may
			float spirited = com.toast.aurapoints.ability.Spirit.onIncoming(event.getEntity(), event.getSource(), event.getAmount());
			if (spirited < 0) {
				event.setCanceled(true);
				return;
			}
			if (spirited != event.getAmount()) event.setAmount(spirited);
			// Redstone: Spare Parts takes half of a hard hit, Shock Absorbers half of a fall
			float worn = com.toast.aurapoints.ability.Redstone.onIncoming(event.getEntity(), event.getSource(), event.getAmount());
			if (worn != event.getAmount()) event.setAmount(worn);
			// Gravity: nothing reaches a player who is up in the sky (Re-entry); no fall damage, and walls don't hurt
			float fallen = com.toast.aurapoints.ability.Gravity.onIncoming(event.getEntity(), event.getSource(), event.getAmount());
			if (fallen <= 0 && event.getAmount() > 0) {
				event.setCanceled(true);
				return;
			}
			if (fallen != event.getAmount()) event.setAmount(fallen);
			// steering a Verdant Viper: nothing can hurt you (the void and /kill excepted)
			if (com.toast.aurapoints.ability.VerdantViper.isSteering(event.getEntity())
					&& !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				event.setCanceled(true);
				return;
			}
			// Summoner (5.84.0): minions never hurt who their owner may not, nor get hurt by their owner or friends; x PvP factor on players
			float minionDamage = com.toast.aurapoints.ability.Summoner.onIncoming(event.getEntity(), event.getSource(), event.getAmount());
			if (minionDamage < 0) {
				event.setCanceled(true);
				return;
			}
			if (minionDamage != event.getAmount()) event.setAmount(minionDamage);
			// Fate: a chicken pecks, a delivered mob leaves its owner alone, a hit on the dealer lifts a Death card
			float carded = com.toast.aurapoints.ability.FateCards.onIncoming(event.getEntity(), event.getSource(), event.getAmount());
			if (carded < 0) {
				event.setCanceled(true);
				return;
			}
			if (carded != event.getAmount()) event.setAmount(carded);
			// Verdant Thornless: berry bushes and cacti hurt less, or not at all
			if (com.toast.aurapoints.ability.Gardening.onIncomingDamage(event)) return;
			// ability damage goes through protection enchantments (armor points still count)
			boolean abilityHit = AuraAbilities.takeAbilityHit(event.getEntity());
			// the Aura Arena: players only get hurt by their opponent in a running duel round
			com.toast.aurapoints.arena.Arena.noteHit(event.getEntity(), abilityHit);
			if (com.toast.aurapoints.arena.Arena.blocksDamage(event.getEntity(), event.getSource())) {
				event.setCanceled(true);
				return;
			}
			// party protection (switch): abilities never hurt someone in your FTB Teams party
			if (abilityHit && AuraConfig.COMBO_PARTY_PROTECTION && event.getEntity() instanceof ServerPlayer partyVictim
					&& event.getSource().getEntity() instanceof ServerPlayer partyAttacker
					&& com.toast.aurapoints.ability.Allies.party(partyAttacker, partyVictim)) {
				event.setCanceled(true);
				return;
			}
			// Fate: everything its cards do to somebody (mirrors, statues, glass, handcuffs ...) and the House of Cards
			float fated = com.toast.aurapoints.ability.FateStates.onIncoming(event.getEntity(), event.getSource(), event.getAmount(), abilityHit);
			if (fated < 0) {
				event.setCanceled(true);
				return;
			}
			if (fated != event.getAmount()) event.setAmount(fated);
			// Sand: nothing hits loose sand, and a Tomb holds back part of every hit
			float sanded = com.toast.aurapoints.ability.Sand.onIncoming(event.getEntity(), event.getSource(), event.getAmount(), abilityHit);
			if (sanded < 0) {
				event.setCanceled(true);
				return;
			}
			if (sanded != event.getAmount()) event.setAmount(sanded);
			// Hijack (Spore): a hijacked mob never hurts its own side, not even with a stray arrow
			if (com.toast.aurapoints.ability.Spore.ownSide(event.getEntity(), event.getSource())) {
				event.setCanceled(true);
				return;
			}
			// Slateskin (Warden): nothing gets through the slate
			if (com.toast.aurapoints.ability.Warden.slateImmune(event.getEntity(), event.getSource(), event.getAmount())) {
				event.setCanceled(true);
				return;
			}
			// Stopped Clock: a stopped mob keeps the hit for later (Chronomancer); a Time Skipper's crits come once per few seconds
			if (com.toast.aurapoints.ability.TimeScale.keepHit(event.getEntity(), event.getSource(), event.getAmount())) {
				event.setCanceled(true);
				return;
			}
			if (event.getSource().getEntity() instanceof ServerPlayer chronoAttacker) {
				event.setAmount(com.toast.aurapoints.ability.Chronomancer.onMeleeHit(chronoAttacker, event.getSource(), event.getAmount()));
			}
			if (abilityHit) ScreenFxHooks.abilityHit(event.getEntity());
			if (abilityHit && AuraConfig.ABILITY_IGNORES_PROTECTION) {
				event.addReductionModifier(com.toast.aurapoints.shim.neoforge.common.damagesource.DamageContainer.Reduction.ENCHANTMENTS, (container, reduction) -> 0f);
			}
			// Nothing But Light (Incandescent): shots burn up
			if (com.toast.aurapoints.ability.Incandescent.burnsShot(event.getEntity(), event.getSource())) {
				event.setCanceled(true);
				return;
			}
			// a frozen mob's (or player's) own hits do nothing
			if (event.getSource().getDirectEntity() != null && com.toast.aurapoints.ability.IceSpike.isFrozen(event.getSource().getDirectEntity())) {
				event.setCanceled(true);
				return;
			}
			// Time Skip: a confused mob's swing can miss (mobs only, never players)
			if (com.toast.aurapoints.ability.Chronomancer.confusedMiss(event.getEntity(), event.getSource())) {
				event.setCanceled(true);
				return;
			}
			if (event.getEntity() instanceof ServerPlayer victim && victim.getServer() != null) {
				AuraPlayerData data = AuraState.get(victim.getServer()).getOrCreate(victim.getUUID());
				// Stormborn: lightning does nothing
				if (com.toast.aurapoints.ability.Thunderbolt.stormbornBlocks(data, event.getSource())) {
					event.setCanceled(true);
					return;
				}
				// Fireborn: fire of any kind does nothing (lava excepted)
				if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.FIREBORN) && AuraAbilities.fireborn(event.getSource())) {
					event.setCanceled(true);
					if (!victim.isInLava()) victim.clearFire();
					return;
				}
				// Divert (Flash): the hit comes out at one of their knives
				if (com.toast.aurapoints.ability.Flash.diverts(victim, event.getSource(), event.getAmount())) {
					event.setCanceled(true);
					return;
				}
				// Catch (Trigger): the hit stays in their hand and flies back
				if (com.toast.aurapoints.ability.Trigger.catches(victim, event.getSource(), event.getAmount())) {
					event.setCanceled(true);
					return;
				}
				// Overgrown (Spore): the crust takes it first
				float crusted = com.toast.aurapoints.ability.Spore.soak(victim, event.getSource(), event.getAmount());
				if (crusted < 0) {
					event.setCanceled(true);
					return;
				}
				if (crusted != event.getAmount()) event.setAmount(crusted);
				// Grounded (Earth): softer landings
				if (event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
					event.setAmount(com.toast.aurapoints.ability.Earth.fallDamage(data, event.getAmount()));
				}
				if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.IRON_SKIN) && event.getAmount() > 0) {
					float before = event.getAmount();
					event.setAmount(AuraAbilities.applyIronSkinReduction(victim, before));
					AuraStats.add(victim, AuraStats.IRON_SKIN_BLOCKED, Math.round((before - event.getAmount()) * 10));
					AuraAbilities.ironSkinFx(victim);
				}
				// Crumble (Sand): a heavy hit takes sand with it
				event.setAmount(com.toast.aurapoints.ability.Sand.crumble(victim, data, event.getSource(), event.getAmount()));
				// elemental relics worn (5.40): Tide, Zephyr, Storm
				event.setAmount(com.toast.aurapoints.ability.Relics.defend(victim, event.getSource(), event.getAmount()));
				if (event.getAmount() <= 0) {
					event.setCanceled(true);
					return;
				}
			}

			// Attacker bonuses work on mobs too, so they count in PvE.
			applyAttackerBonuses(event, abilityHit);
		}

		private static void applyAttackerBonuses(LivingIncomingDamageEvent event, boolean abilityHit) {
			Entity attackerEntity = event.getSource().getEntity();
			if (!(attackerEntity instanceof ServerPlayer attacker)) return;

			MinecraftServer server = attacker.getServer();
			if (server == null) return;
			AuraPlayerData attackerData = AuraState.get(server).getOrCreate(attacker.getUUID());
			// a Spirit Tether friend's hit gives their Healer mana
			com.toast.aurapoints.ability.Healer.onHitBy(attacker);

			var victim = event.getEntity();
			boolean melee = event.getSource().getDirectEntity() == attacker;
			// the hit before any bonus: the chain stack cap (CHAINS_STACK_CAP) measures against it
			float baseAmount = event.getAmount();
			boolean chainedHit = false;

			// Aura Trials counter: melee hits landed while Berserker is at half strength or more.
			if (melee && AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.BERSERKER)
					&& AuraAbilities.berserkerMultiplier(attacker) >= 1.0 + (AuraConfig.BERSERKER_MAX_DAMAGE_MULTIPLIER - 1.0) * 0.5) {
				AuraStats.add(attacker, AuraStats.BERSERKER_HITS, 1);
			}

			if (AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.EXECUTIONER)
					&& AuraAbilities.executionerApplies(victim.getHealth(), victim.getMaxHealth())) {
				// Berserker only lives in melee damage (it is an attack-damage modifier).
				double berserker = melee && AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.BERSERKER)
						? AuraAbilities.berserkerMultiplier(attacker) : 1.0;
				event.setAmount(AuraAbilities.applyExecutionerBonus(event.getAmount(), berserker));
				AuraAbilities.executionerFx(attacker, victim, berserker > 1.0001);
			}

			// Virulence: poisoned targets take more
			double virulence = com.toast.aurapoints.ability.Branch.current(attackerData) == com.toast.aurapoints.ability.Branch.VENOMWEAVER
					? AuraConfig.VERDANT_VENOM_VIRULENCE_BONUS : AuraConfig.VIRULENCE_BONUS;
			if (virulence > 0 && victim.hasEffect(net.minecraft.world.effect.MobEffects.POISON)
					&& AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.VIRULENCE)) {
				event.setAmount((float) (event.getAmount() * (1.0 + virulence)));
				AuraStats.add(attacker, AuraStats.VIRULENCE_HITS, 1);
				AuraFx.particles((net.minecraft.server.level.ServerLevel) victim.level(), net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
						victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 3, 0.25, 0.3, 0.25, 0.0);
			}

			// Elementalist: a full-power cast of an ability without a charged cast hits harder for a while
			float empower = melee ? 1f : com.toast.aurapoints.ability.Elementalist.empower(attacker);
			if (empower > 1f) event.setAmount(event.getAmount() * empower);

			// Ability chains: the chained ability's hits do more and carry the link's effect
			if (abilityHit) {
				float before = event.getAmount();
				event.setAmount(com.toast.aurapoints.ability.Chains.onHit(attacker, victim, before));
				chainedHit = event.getAmount() != before;
			}

			// Sprout (Spore): a hit on the mushrooms growing out of somebody shakes healing caps loose
			com.toast.aurapoints.ability.Spore.onHit(attacker, victim, event.getAmount());

			// Conductor: a Charged target passes part of the hit on
			com.toast.aurapoints.ability.Thunderbolt.spread(attacker, victim, event.getAmount());

			// Brittle (Frostbite branch): Chilled targets take more
			if (AuraConfig.BRITTLE_BONUS > 0 && AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.BRITTLE)
					&& com.toast.aurapoints.ability.Reactions.marked(victim, com.toast.aurapoints.ability.Reactions.Mark.CHILLED)) {
				event.setAmount((float) (event.getAmount() * (1.0 + AuraConfig.BRITTLE_BONUS)));
				AuraFx.particles((net.minecraft.server.level.ServerLevel) victim.level(), net.minecraft.core.particles.ParticleTypes.SNOWFLAKE,
						victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 4, 0.25, 0.3, 0.25, 0.01);
			}

			// Magnetism (Ironbound branch): metal armor pulls the hit in
			if (abilityHit) event.setAmount(com.toast.aurapoints.ability.Ironbound.magnetism(attackerData, victim, event.getAmount()));

			// Momentum (Skater branch): the faster they skate, the harder the hit
			event.setAmount(com.toast.aurapoints.ability.Skater.hit(attacker, attackerData, event.getAmount()));

			// Incandescent (Light branch): white fire on the weapon, White Heat, the fists of the Ultimate
			event.setAmount(com.toast.aurapoints.ability.Incandescent.onHit(attacker, attackerData, victim, event.getAmount(), melee, abilityHit));

			// Flash (Thunder branch): the first hit after a teleport
			event.setAmount(com.toast.aurapoints.ability.Flash.onHit(attacker, victim, event.getAmount()));

			// Inertia (Gravity): what they fell or flew goes into the blow
			event.setAmount(com.toast.aurapoints.ability.Gravity.onHit(attacker, event.getAmount(), melee && !abilityHit));

			// Trigger (Fire branch): the first hit out of a New Face
			event.setAmount(com.toast.aurapoints.ability.Trigger.onHit(attacker, victim, event.getAmount()));

			// Scorch (Blue Flame branch): burning targets take more
			if (AuraConfig.SCORCH_BONUS > 0 && victim.isOnFire() && AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.SCORCH)) {
				event.setAmount((float) (event.getAmount() * (1.0 + AuraConfig.SCORCH_BONUS)));
				AuraFx.particles((net.minecraft.server.level.ServerLevel) victim.level(), net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME,
						victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 3, 0.25, 0.3, 0.25, 0.01);
			}

			// Umbral Ambush: the hit right after it
			if (melee) {
				float bonus = com.toast.aurapoints.ability.UmbralAmbush.takeBonus(attacker, victim);
				if (bonus > 0) event.setAmount(event.getAmount() + bonus);
			}

			// Shatter: the combo's finishing hit
			if (AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.SHATTER)) {
				float bonus = com.toast.aurapoints.ability.Shatter.bonus(attacker, victim, melee);
				if (bonus > 0) event.setAmount(event.getAmount() + bonus);
			}

			// Blood: a sacrificed fist hits double; under the Blood Moon your hits heal you
			event.setAmount(com.toast.aurapoints.ability.Blood.onHit(attacker, victim, event.getAmount(), melee));
			// Void's Entropy: whatever you hit loses armor for a while
			com.toast.aurapoints.ability.VoidAura.onHit(attacker, attackerData, victim);

			// Flow: harder hits in the rain, harder still in water
			if (AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.FLOW) && event.getAmount() > 0) {
				event.setAmount(AuraAbilities.flowDamage(attacker, event.getAmount()));
			}

			// Desert Born (Sand): harder in the desert, softer in the wet
			event.setAmount(com.toast.aurapoints.ability.Sand.desertBorn(attacker, attackerData, event.getAmount()));

			// a local storm of the attacker's aura (5.39)
			if (event.getAmount() > 0) event.setAmount(com.toast.aurapoints.weather.Storms.damage(attacker, event.getAmount()));
			// a shrine of the attacker's team nearby (5.42)
			event.setAmount(com.toast.aurapoints.shrine.Shrines.damage(attacker, event.getAmount()));
			// elemental relics worn (5.40): Ember, Rime, Thorn, Vein
			event.setAmount(com.toast.aurapoints.ability.Relics.attack(attacker, victim, event.getAmount(), melee));

			// Elemental reactions: an ability hit leaves its element as a mark, or sets off a reaction with one already there
			if (abilityHit) com.toast.aurapoints.ability.Reactions.onAbilityHit(event, attacker, attackerData);

			// Elemental matchups between players: Fire beats Frost, Water beats Fire
			if (victim instanceof ServerPlayer victimPlayer && victimPlayer != attacker && attackerData.aura != null && event.getAmount() > 0) {
				AuraPlayerData victimData = AuraState.get(server).getOrCreate(victimPlayer.getUUID());
				if (victimData.aura != null) {
					var attackerBranch = com.toast.aurapoints.ability.Branch.current(attackerData);
					var victimBranch = com.toast.aurapoints.ability.Branch.current(victimData);
					if (com.toast.aurapoints.ability.AuraType.beats(attackerData.aura, attackerBranch, victimData.aura, victimBranch)) {
						event.setAmount((float) (event.getAmount() * AuraConfig.AURA_EFFECTIVE_MULTIPLIER));
						AuraAbilities.effectiveFx(attacker, victimPlayer, attackerData.aura);
					} else if (com.toast.aurapoints.ability.AuraType.beats(victimData.aura, victimBranch, attackerData.aura, attackerBranch)) {
						event.setAmount((float) (event.getAmount() * AuraConfig.AURA_RESISTED_MULTIPLIER));
					}
				}
			}

			// Gale Rider: also counts for arrows and charges that land while the shooter still glides.
			if (AuraAbilities.galeActive(attacker) && AuraAbilities.hasAbility(attackerData, AuraAbilities.Ability.GALE_RIDER)) {
				event.setAmount(event.getAmount() * AuraConfig.GALE_RIDER_DAMAGE_MULTIPLIER);
				AuraAbilities.galeRiderHitFx(attacker, victim);
			}

			// optional stack cap for chained hits (off by default)
			if (chainedHit && AuraConfig.CHAINS_STACK_CAP_ENABLED && baseAmount > 0) {
				event.setAmount((float) Math.min(event.getAmount(), baseAmount * Math.max(1.0, AuraConfig.CHAINS_STACK_CAP)));
			}

			// hit by a Null Orb (5.72.0): the aura still works, its hits are weaker for a moment
			if (abilityHit && com.toast.aurapoints.ability.VoidAura.isNulled(attacker)) {
				event.setAmount(event.getAmount() * (float) Math.max(0.0, Math.min(1.0, AuraConfig.VOID_ORB_WEAKEN_FACTOR)));
			}
		}

		// -------------------------------------------------------
		// Shadow cloak: armor doesn't make a cloaked player easier for mobs to
		// spot (vanilla invisibility gets weaker with every armor piece), and
		// new watchers learn the player is cloaked; the cloak itself ticks in
		// AuraAbilities.tickPassives.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onVisibility(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingEvent.LivingVisibilityEvent event) {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			// Quiet Life (Trigger): mobs notice them later
			double seen = com.toast.aurapoints.ability.Trigger.visibility(player);
			if (seen < 1) event.modifyVisibility(seen);
			if (!ShadowCloak.isCloaked(player)) return;
			float coverage = player.getArmorCoverPercentage();
			if (coverage > 0.1f) event.modifyVisibility(0.1 / coverage); // as if wearing no armor
		}

		/** Stunned players can't attack (Inferno Slam recovery). Every other attack feeds the Shatter combo. */
		@SubscribeEvent
		public static void onAttack(com.toast.aurapoints.shim.neoforge.event.entity.player.AttackEntityEvent event) {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			// Spirit: a soul has no hands; steering a mob, the click is the mob's
			if (com.toast.aurapoints.ability.Spirit.noHands(player)) {
				com.toast.aurapoints.ability.Spirit.strike(player);
				event.setCanceled(true);
				return;
			}
			// Gravity: up in the sky the click is the way down (Re-entry)
			if (com.toast.aurapoints.ability.Gravity.drop(player)) {
				event.setCanceled(true);
				return;
			}
			// a Black Mage's Ghost (No-clip) can't strike from inside a wall
			if (com.toast.aurapoints.ability.BlackMage.ghosted(player)) {
				event.setCanceled(true);
				return;
			}
			// an arena NPC: a left click works like a right click
			if (event.getTarget() instanceof com.toast.aurapoints.arena.ArenaNpc npc) {
				npc.kind().use(player, npc);
				event.setCanceled(true);
				return;
			}
			AuraHooks.m1(player);
			if (com.toast.aurapoints.ability.Stun.isStunned(player) || com.toast.aurapoints.ability.IceSpike.isFrozen(player)) {
				event.setCanceled(true);
				return;
			}
			// spinning Mjölnir: the click takes off instead of hitting
			if (com.toast.aurapoints.ability.Mjolnir.onLeftClick(player)) {
				event.setCanceled(true);
				return;
			}
			// Verdant's hitboxes: a green root of a cocoon, or a viper
			if (event.getTarget() instanceof net.minecraft.world.entity.Interaction box) {
				if (com.toast.aurapoints.ability.Entanglement.onHitbox(player, box) || com.toast.aurapoints.ability.VerdantViper.onHitbox(player, box)
						|| com.toast.aurapoints.ability.Resonance.onHitbox(player, box) || com.toast.aurapoints.ability.Sand.onHitbox(player, box)) {
					event.setCanceled(true);
					return;
				}
			}
			if (player.getServer() != null) com.toast.aurapoints.ability.Shatter.onAttack(player, event.getTarget(), player.getServer().getTickCount());
			com.toast.aurapoints.ability.Thunderbolt.onAttack(player, event.getTarget());
			com.toast.aurapoints.ability.Flash.onAttack(player);
			com.toast.aurapoints.ability.Trigger.onAttack(player);
			if (player.getServer() != null) com.toast.aurapoints.ability.Mjolnir.onAttack(player, event.getTarget(), player.getServer().getTickCount());
		}

		/** Hitting a block breaks the Shatter combo (a swing at nothing is reported by the client). Frozen players can't break blocks. */
		@SubscribeEvent
		public static void onLeftClickBlock(com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
			if (com.toast.aurapoints.ability.Spirit.hollow(event.getEntity())) {
				if (event.getEntity() instanceof ServerPlayer soul) com.toast.aurapoints.ability.Spirit.strike(soul);
				event.setCanceled(true);
				return;
			}
			if (com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) {
				if (event.getEntity() instanceof ServerPlayer up) com.toast.aurapoints.ability.Gravity.drop(up);
				event.setCanceled(true);
				return;
			}
			if (com.toast.aurapoints.ability.IceSpike.isFrozen(event.getEntity()) || com.toast.aurapoints.ability.BlackMage.ghosted(event.getEntity())
					|| (event.getEntity() instanceof ServerPlayer flyer && com.toast.aurapoints.ability.Mjolnir.isFlying(flyer))) {
				// (also while flying with Mjölnir: the held left mouse must not dig up what you are looking at)
				event.setCanceled(true);
				return;
			}
			if (event.getEntity() instanceof ServerPlayer player
					&& event.getAction() == com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START) {
				AuraHooks.m1(player);
				if (com.toast.aurapoints.ability.Mjolnir.onLeftClick(player)) {
					event.setCanceled(true);
					return;
				}
				com.toast.aurapoints.ability.Shatter.reset(player);
				com.toast.aurapoints.ability.Trigger.onBlockTouched(player, event.getPos());
			}
		}

		// -------------------------------------------------------
		// Frozen by an Ice Spike: nothing can be used, and a frozen mob can't hurt anyone
		// (not even with an arrow it lets go of) - the client blocks the keys too.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onRightClickItem(com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
			if (com.toast.aurapoints.ability.IceSpike.isFrozen(event.getEntity()) || com.toast.aurapoints.ability.Spirit.noHands(event.getEntity()) || com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) event.setCanceled(true);
			// the wave twist vote items (hotbar mode)
			else if (event.getEntity() instanceof ServerPlayer sp && com.toast.aurapoints.arena.WaveTwists.onUse(sp, sp.getItemInHand(event.getHand()))) event.setCanceled(true);
			// an arch stone aimed at its slot in a rift (5.52)
			else if (event.getEntity() instanceof ServerPlayer sp && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && com.toast.aurapoints.rift.Rifts.onUseAir(sp)) event.setCanceled(true);
		}

		@SubscribeEvent
		public static void onRightClickBlock(com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
			if (com.toast.aurapoints.ability.IceSpike.isFrozen(event.getEntity()) || com.toast.aurapoints.ability.BlackMage.ghosted(event.getEntity()) || com.toast.aurapoints.ability.Spirit.hollow(event.getEntity()) || com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) {
				event.setCanceled(true);
				return;
			}
			if (event.getEntity() instanceof ServerPlayer player) com.toast.aurapoints.ability.Trigger.onBlockTouched(player, event.getPos());
			// the Aura Arena's Training Hall buttons (main hand only, or each would go off twice)
			if (event.getEntity() instanceof ServerPlayer player && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
					&& com.toast.aurapoints.arena.Arena.in(player)) {
				com.toast.aurapoints.arena.TrainingHall.press(player, event.getPos());
			}
			// a rift realm's trials and altar (5.46)
			if (event.getEntity() instanceof ServerPlayer player && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
					&& com.toast.aurapoints.rift.Rifts.onUse(player, event.getPos())) {
				event.setCanceled(true);
				return;
			}
			// arch stones are never placed as plain blocks, not from the other hand either
			if (event.getEntity() instanceof ServerPlayer player && com.toast.aurapoints.rift.Rifts.in(player)
					&& com.toast.aurapoints.rift.PortalRepair.isStone(player.getItemInHand(event.getHand()))) {
				event.setCanceled(true);
				return;
			}
			// a shrine's core (5.42)
			if (event.getEntity() instanceof ServerPlayer player && com.toast.aurapoints.shrine.Shrines.at(event.getPos()) != null) {
				if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) com.toast.aurapoints.shrine.Shrines.onUse(player, event.getPos());
				event.setCanceled(true);
				return;
			}
			// doors, trapdoors, gates and chests creak (Resonance)
			if (!event.getLevel().isClientSide()) {
				var block = event.getLevel().getBlockState(event.getPos()).getBlock();
				if (block instanceof net.minecraft.world.level.block.DoorBlock || block instanceof net.minecraft.world.level.block.TrapDoorBlock
						|| block instanceof net.minecraft.world.level.block.FenceGateBlock || block instanceof net.minecraft.world.level.block.ChestBlock
						|| block instanceof net.minecraft.world.level.block.BarrelBlock || block instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
					com.toast.aurapoints.ability.Noise.add(event.getEntity(), AuraConfig.NOISE_DOOR);
				}
			}
		}

		/** Building and digging are loud (Resonance). */
		@SubscribeEvent
		public static void onBlockPlaced(com.toast.aurapoints.shim.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
			if (event.getEntity() instanceof net.minecraft.world.entity.LivingEntity e) com.toast.aurapoints.ability.Noise.add(e, AuraConfig.NOISE_BLOCK);
		}

		@SubscribeEvent
		public static void onBlockBroken(com.toast.aurapoints.shim.neoforge.event.level.BlockEvent.BreakEvent event) {
			com.toast.aurapoints.ability.Noise.add(event.getPlayer(), AuraConfig.NOISE_BLOCK);
			com.toast.aurapoints.ability.Gardening.onBreak(event); // Verdant Green Thumb
		}

		@SubscribeEvent
		public static void onEntityInteract(com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
			if (com.toast.aurapoints.ability.IceSpike.isFrozen(event.getEntity()) || com.toast.aurapoints.ability.BlackMage.ghosted(event.getEntity()) || com.toast.aurapoints.ability.Spirit.hollow(event.getEntity()) || com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) event.setCanceled(true);
			// Summoner: sneak + empty hand on your own minion sends it away (5.84.2)
			else if (event.getEntity() instanceof ServerPlayer player && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
					&& com.toast.aurapoints.ability.Summoner.dismiss(player, event.getTarget())) event.setCanceled(true);
			else if (event.getTarget() instanceof com.toast.aurapoints.arena.ArenaNpc npc && event.getEntity() instanceof ServerPlayer player) {
				if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) npc.kind().use(player, npc);
				event.setCanceled(true);
			}
		}

		/** Vine Hook roots left over from a crash mid-animation are removed as soon as they load. */
		@SubscribeEvent
		public static void onVineRootLoads(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (!event.getLevel().isClientSide() && (com.toast.aurapoints.ability.VineRoots.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Entanglement.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Mjolnir.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.IceSpike.isLeftover(event.getEntity())
					|| com.toast.aurapoints.arena.AltarRitual.isLeftover(event.getEntity())
					|| com.toast.aurapoints.arena.ComboTrainer.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Ultimates.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Earth.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Mage.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Summoner.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.FateCards.isLeftover(event.getEntity())
					|| com.toast.aurapoints.ability.Spirit.isLeftover(event.getEntity()))) event.setCanceled(true);
			// a shard in the hand can't be dropped: it goes back to its owner (Ironbound.tickHand)
			if (!event.getLevel().isClientSide() && event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item && item.getItem().is(IRON_SHARD.get())) event.setCanceled(true);
		}

		/** The shadow dragon's body (item displays holding its segments) is drawn from further away. */
		@SubscribeEvent
		public static void onDisplayJoins(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (!event.getLevel().isClientSide()) {
				com.toast.aurapoints.ability.DragonSegments.onJoin(event.getEntity());
				// Mjölnir (5.71): a resting hammer loads, or a dropped one starts to fall
				com.toast.aurapoints.ability.MjolnirSummon.onJoin(event.getEntity());
			}
		}

		/** Steering a Verdant Viper: no knockback, no healing, no eating or drinking. */
		@SubscribeEvent
		public static void onKnockback(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingKnockBackEvent event) {
			if (com.toast.aurapoints.ability.VerdantViper.isSteering(event.getEntity()) || com.toast.aurapoints.ability.Spirit.hollow(event.getEntity())
					|| com.toast.aurapoints.ability.Gravity.anchored(event.getEntity()) || com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) event.setCanceled(true);
		}

		@SubscribeEvent
		public static void onHeal(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingHealEvent event) {
			if (com.toast.aurapoints.ability.VerdantViper.isSteering(event.getEntity()) || com.toast.aurapoints.ability.SpiritState.isGhost(event.getEntity())) {
				event.setCanceled(true);
				return;
			}
			// Hex (Black Mage): a hexed creature can't heal at all
			if (com.toast.aurapoints.ability.BlackMage.hexed(event.getEntity())) {
				event.setCanceled(true);
				return;
			}
			// Spirit Tether (Healer): a heal on one side heals the other a little
			com.toast.aurapoints.ability.Healer.onHeal(event.getEntity(), event.getAmount());
		}

		@SubscribeEvent
		public static void onUseItemStart(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingEntityUseItemEvent.Start event) {
			if (com.toast.aurapoints.ability.VerdantViper.isSteering(event.getEntity()) || com.toast.aurapoints.ability.Spirit.noHands(event.getEntity()) || com.toast.aurapoints.ability.Gravity.gone(event.getEntity())) event.setCanceled(true);
		}

		@SubscribeEvent
		public static void onServerStopping(com.toast.aurapoints.shim.neoforge.event.server.ServerStoppingEvent event) {
			// souls back into their bodies, ghosts to their real death, before anybody is saved
			com.toast.aurapoints.ability.Spirit.clearAll(event.getServer());
			com.toast.aurapoints.ability.Redstone.clearAll(event.getServer());
			com.toast.aurapoints.ability.Gravity.clearAll(event.getServer());
			com.toast.aurapoints.ability.VineRoots.clearAll();
			com.toast.aurapoints.ability.Entanglement.clearAll();
			com.toast.aurapoints.ability.VerdantViper.clearAll();
			com.toast.aurapoints.ability.Thunderbolt.clearAll(event.getServer());
			com.toast.aurapoints.ability.Chidori.clearAll();
			com.toast.aurapoints.ability.Mjolnir.clearAll(event.getServer());
			com.toast.aurapoints.ability.MjolnirSummon.clearAll();
			com.toast.aurapoints.ability.IceSpike.clearAll();
			com.toast.aurapoints.ability.Handhelds.clearAll();
			com.toast.aurapoints.ability.Resonance.clearAll();
			com.toast.aurapoints.ability.Rooted.clearAll();
			com.toast.aurapoints.arena.Arena.clearAll();
			com.toast.aurapoints.ability.IdleAnimations.clearAll();
			com.toast.aurapoints.ability.Ultimates.clearAll(event.getServer());
			com.toast.aurapoints.ability.Light.clearAll();
			com.toast.aurapoints.ability.Mage.clearAll();
			Changelog.clear();
			com.toast.aurapoints.ability.Blood.clearAll();
			com.toast.aurapoints.ability.VoidAura.clearAll();
			com.toast.aurapoints.ability.Earth.clearAll();
			com.toast.aurapoints.ability.Ironbound.clearAll();
			com.toast.aurapoints.ability.Skater.clearAll();
			com.toast.aurapoints.ability.Incandescent.clearAll();
			com.toast.aurapoints.ability.Flash.clearAll();
			com.toast.aurapoints.ability.Spore.clearAll();
			com.toast.aurapoints.ability.Trigger.clearAll();
			com.toast.aurapoints.ability.SkateMoves.clearAll();
			com.toast.aurapoints.ability.Avalanche.clearAll();
			com.toast.aurapoints.ability.Fate.clearAll();
			com.toast.aurapoints.ability.Sand.clearAll();
			com.toast.aurapoints.ability.Gardening.clearAll();
			com.toast.aurapoints.ability.Reactions.clearAll();
			com.toast.aurapoints.ability.Combos.clearAll();
			com.toast.aurapoints.ability.TouchedMobs.clearAll();
			com.toast.aurapoints.ability.MagmaPools.clear();
			com.toast.aurapoints.ability.PhantomDecoy.clear();
			com.toast.aurapoints.ability.Casts.clear();
			com.toast.aurapoints.ability.Chains.clear();
			com.toast.aurapoints.arena.AltarRitual.clear();
			com.toast.aurapoints.arena.AuraTrial.clear();
			// last, so nothing the clean-ups above scheduled carries over into the next world
			AuraFx.clearAll();
		}

		@SubscribeEvent
		public static void onServerStopped(com.toast.aurapoints.shim.neoforge.event.server.ServerStoppedEvent event) {
			// after the last save: storms and shrines are saved state, so they can't go at ServerStopping
			com.toast.aurapoints.weather.Storms.clearAll();
			com.toast.aurapoints.shrine.Shrines.clearAll();
			com.toast.aurapoints.rift.Rifts.clearAll();
			com.toast.aurapoints.ability.CombatTag.clearAll();
			com.toast.aurapoints.ability.Loadouts.clearAll();
			com.toast.aurapoints.ability.Relics.clearAll();
			AuraState.forget();
		}

		/** Saved while time held it (chunk unloaded mid-Stopped Clock): it gets its own gravity, speed and push back. */
		@SubscribeEvent
		public static void onTimeHeldLoads(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (!event.getLevel().isClientSide()) com.toast.aurapoints.ability.TimeScale.onLoad(event.getEntity());
		}

		@SubscribeEvent
		public static void onFrozenShoots(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (event.getLevel().isClientSide() || !(event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile)) return;
			if (com.toast.aurapoints.ability.IceSpike.isFrozen(projectile.getOwner())) {
				event.setCanceled(true);
				return;
			}
			// Black Mage: a marked mob's shot gives its attack to the thief
			com.toast.aurapoints.ability.BlackMage.mobActed(projectile.getOwner());
			// New Face (Trigger): whoever shoots gives themselves away
			if (!event.loadedFromDisk()) com.toast.aurapoints.ability.Trigger.onShoots(projectile.getOwner());
			// Time Skip: a confused mob's shot flies off target
			if (!event.loadedFromDisk()) com.toast.aurapoints.ability.Chronomancer.confusedShot(projectile);
		}

		@SubscribeEvent
		public static void onStartTracking(PlayerEvent.StartTracking event) {
			if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer target) {
				ShadowCloak.onStartTracking(watcher, target);
				com.toast.aurapoints.ability.Trigger.onStartTracking(watcher, target);
				if (target.getServer() != null) {
					com.toast.aurapoints.network.NetworkHandler.sendPlayerAuraTo(watcher, target,
							AuraState.get(target.getServer()).getOrCreate(target.getUUID()));
				}
				com.toast.aurapoints.ability.Poses.onStartTracking(watcher, target);
			}
		}

		/** Accessories drop with the rest of the inventory. */
		@SubscribeEvent
		public static void onDrops(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingDropsEvent event) {
			// a Summoner's raised mob drops nothing a second time
			if (com.toast.aurapoints.ability.Summoner.isMinion(event.getEntity()) || com.toast.aurapoints.ability.FateCards.isDelivered(event.getEntity()) || com.toast.aurapoints.ability.Spirit.isRaised(event.getEntity())) event.getDrops().clear();
			if (event.getEntity() instanceof ServerPlayer player) {
				AccessorySlots.onDrops(player, event.getDrops());
				// the owner's Mjölnir stays out of the drops (and a grave): it stands up next to the death point
				com.toast.aurapoints.ability.MjolnirSummon.onDrops(player, event.getDrops());
			}
		}

		/** Respawned: nothing from the old life holds on (a stun, wind-up, freeze or root the client still believes in). */
		@SubscribeEvent
		public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
			if (!(event.getEntity() instanceof ServerPlayer player) || event.isEndConquered()) return;
			com.toast.aurapoints.ability.Stun.onLogout(player);
			Changelog.onLogout(player);
			if (!com.toast.aurapoints.ability.Rooted.isRooted(player)) {
				com.toast.aurapoints.shim.neoforge.network.PacketDistributor.sendToPlayer(player, new com.toast.aurapoints.network.RootedPacket(false, false));
			}
			com.toast.aurapoints.network.NetworkHandler.sendFrozen(player, 0);
			// dying empties the blood bar (respawn, not the death event: the arena cancels its deaths)
			com.toast.aurapoints.ability.Blood.onDeath(player);
			// dying also breaks the Ice Shell: the new life gets a whole one
			com.toast.aurapoints.ability.IceShell.onDeath(player);
			com.toast.aurapoints.ability.Mage.onRespawn(player);
			com.toast.aurapoints.ability.MjolnirSummon.onRespawn(player);
		}

		@SubscribeEvent
		public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
			// first: a soul goes home before anything else looks at where the player is, and a ghost dies its death
			if (event.getEntity() instanceof ServerPlayer soul) com.toast.aurapoints.ability.Spirit.logout(soul);
			DeathRecap.forget(event.getEntity().getUUID());
			if (event.getEntity() instanceof ServerPlayer player) {
				Changelog.onLogout(player);
				com.toast.aurapoints.arena.Arena.onLogout(player);
				com.toast.aurapoints.ability.IdleAnimations.forget(player);
				com.toast.aurapoints.ability.PartyHud.onLogout(player);
				com.toast.aurapoints.ability.Nightstalker.forget(player);
				com.toast.aurapoints.ability.Chains.forget(player.getUUID());
				com.toast.aurapoints.ability.CombatTag.forget(player.getUUID());
				com.toast.aurapoints.ability.Loadouts.forget(player.getUUID());
				com.toast.aurapoints.weather.Storms.forget(player.getUUID());
				com.toast.aurapoints.ability.Relics.forget(player.getUUID());
				com.toast.aurapoints.rift.Rifts.onLogout(player);
				com.toast.aurapoints.menu.AuraRoll.onLogout(player);
				com.toast.aurapoints.shrine.Shrines.forget(player.getUUID());
				com.toast.aurapoints.ability.Ultimates.onLogout(player);
				com.toast.aurapoints.ability.Earth.onLogout(player);
				com.toast.aurapoints.ability.Ironbound.forget(player);
				com.toast.aurapoints.ability.Skater.forget(player);
				com.toast.aurapoints.ability.Incandescent.forget(player);
				com.toast.aurapoints.ability.Flash.forget(player);
				com.toast.aurapoints.ability.Spore.logout(player);
				com.toast.aurapoints.ability.Trigger.forget(player);
				com.toast.aurapoints.ability.Redstone.forget(player);
				com.toast.aurapoints.ability.Gravity.logout(player);
				com.toast.aurapoints.ability.SkateMoves.forget(player);
				com.toast.aurapoints.ability.Avalanche.forget(player);
				com.toast.aurapoints.ability.Fate.forget(player);
				com.toast.aurapoints.ability.Sand.forget(player);
				com.toast.aurapoints.ability.Gardening.onLogout(player);
				com.toast.aurapoints.ability.Light.onLogout(player);
				com.toast.aurapoints.ability.Blood.onLogout(player);
				com.toast.aurapoints.ability.Mage.onLogout(player);
				com.toast.aurapoints.menu.Tutorial.onLogout(player);
				com.toast.aurapoints.ability.VoidAura.onLogout(player);
				ShadowCloak.onLogout(player);
				AuraAbilities.forgetVanish(player);
				AuraAbilities.forgetAir(player);
				com.toast.aurapoints.item.RokakaFruitItem.forget(player);
				DashDive.onLogout(player);
				com.toast.aurapoints.ability.FireBending.onLogout(player);
				com.toast.aurapoints.ability.Casts.onLogout(player);
				com.toast.aurapoints.arena.AltarRitual.onLogout(player);
				com.toast.aurapoints.arena.AuraTrial.onLogout(player);
				com.toast.aurapoints.ability.AirBending.onLogout(player);
				com.toast.aurapoints.ability.AbyssalBubble.onLogout(player);
				com.toast.aurapoints.ability.IceSpike.onLogout(player);
				com.toast.aurapoints.ability.IceShell.onLogout(player);
				com.toast.aurapoints.ability.Shatter.onLogout(player);
				com.toast.aurapoints.ability.Stun.onLogout(player);
				com.toast.aurapoints.ability.WindLaunch.forget(player);
				com.toast.aurapoints.ability.Poses.onLogout(player);
				com.toast.aurapoints.ability.Entanglement.onLogout(player);
				com.toast.aurapoints.ability.VerdantViper.onLogout(player);
				com.toast.aurapoints.ability.Thunderbolt.onLogout(player);
				com.toast.aurapoints.ability.Chidori.onLogout(player);
				com.toast.aurapoints.ability.Mjolnir.onLogout(player);
				com.toast.aurapoints.ability.MjolnirSummon.onLogout(player);
				com.toast.aurapoints.ability.Handhelds.onLogout(player);
				com.toast.aurapoints.ability.Resonance.onLogout(player);
				com.toast.aurapoints.ability.Rooted.unlock(player);
				AuraHooks.forgetCooldowns(player);
				com.toast.aurapoints.network.NetworkHandler.forgetSwings(player);
				Tickets.onLogout(player);
				// last: the aura save goes to disk together with the player's own file (see AuraState.saveNow)
				if (player.getServer() != null) AuraState.get(player.getServer()).saveNow(player.getServer());
			}
		}

		// -------------------------------------------------------
		// Post-damage: Lifesteal (needs the FINAL damage amount).
		// -------------------------------------------------------

		/** Ice Shell: after armor and Protection, before absorption hearts. */
		@SubscribeEvent
		public static void onDamagePre(LivingDamageEvent.Pre event) {
			// Black Mage: a marked mob that hurts something gives its attack to the thief
			com.toast.aurapoints.ability.BlackMage.mobActed(event.getSource().getEntity());
			// Wave Survival: blessings, shields and the like change what a run's players deal and take
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.arena.WaveModules.damage(event.getEntity(), event.getSource(), event.getNewDamage()));
			if (!(event.getEntity() instanceof ServerPlayer victim) || victim.getServer() == null || event.getNewDamage() <= 0) return;
			AuraPlayerData data = AuraState.get(victim.getServer()).getOrCreate(victim.getUUID());
			if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.ICE_SHELL)) {
				event.setNewDamage(com.toast.aurapoints.ability.IceShell.absorb(victim, event.getSource(), event.getNewDamage(),
						victim.getServer().getTickCount()));
			}
			// Blood Mage: an enemy's hit on a Blood Ward heals instead
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.BloodMage.onWard(victim, event.getNewDamage(), event.getSource()));
			// Warden: a friendly Aegis near the victim takes the hit
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.Warden.onDamage(victim, event.getNewDamage(), event.getSource()));
			// Chronomancer: inside a Delay window the hit is held back and lands later
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.Chronomancer.onDamage(victim, event.getNewDamage(), event.getSource()));
			// Healer: a friendly Sanctum takes its share off, a Spirit Tether spreads the rest
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.Healer.onDamage(victim, event.getNewDamage(), event.getSource()));
			// Summoner: a Bone Ward puts a share of the hit on the nearest minion
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.Summoner.onOwnerDamage(victim, event.getNewDamage(), event.getSource()));
			// Fate: with the Death card played on yourself the next death does not count
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.FateCards.spared(victim, event.getNewDamage(), event.getSource()));
			// Black Mage: an armed Cheat Death turns a killing blow into a corpse and a step behind the killer
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.BlackMage.cheatDeath(victim, event.getNewDamage(), event.getSource()));
			// Blood Mage: during Borrowed Time the hit is owed, not taken
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.BloodMage.onDebt(victim, event.getNewDamage(), event.getSource()));
			// Trigger: a killing blow within One More Time goes back to the kept moment instead
			if (event.getNewDamage() > 0) event.setNewDamage(com.toast.aurapoints.ability.Trigger.spared(victim, event.getNewDamage(), event.getSource()));
		}

		/** The Aura Arena: a hit that would kill a dueller is a knockout instead (last, after every other change to the damage). */
		@SubscribeEvent(priority = com.toast.aurapoints.shim.bus.api.EventPriority.LOWEST)
		public static void onDamageLethal(LivingDamageEvent.Pre event) {
			// Spirit: a soul about to fall does so in its body; a raised ghost only fades
			if (event.getNewDamage() > 0 && com.toast.aurapoints.ability.Spirit.lethal(event.getEntity(), event.getNewDamage())) {
				event.setNewDamage(0);
				return;
			}
			if (event.getNewDamage() > 0 && (com.toast.aurapoints.arena.Arena.catchLethal(event.getEntity(), event.getSource(), event.getNewDamage())
					|| com.toast.aurapoints.rift.Rifts.catchLethal(event.getEntity(), event.getNewDamage()))) {
				event.setNewDamage(0);
			}
		}

		/** Nobody dies in the Aura Arena (before anything else hears of the death: no drops, no gravestone). */
		@SubscribeEvent(priority = com.toast.aurapoints.shim.bus.api.EventPriority.HIGHEST)
		public static void onArenaDeath(LivingDeathEvent event) {
			com.toast.aurapoints.ability.Spirit.beforeDeath(event.getEntity());
			if (com.toast.aurapoints.arena.Arena.catchDeath(event.getEntity(), event.getSource()) || com.toast.aurapoints.rift.Rifts.catchDeath(event.getEntity())) event.setCanceled(true);
			// Spirit: a Soul Lantern, then Unfinished Business (a totem and everything that lowers the damage had its chance before)
			else if (com.toast.aurapoints.ability.Spirit.holdsBack(event.getEntity(), event.getSource())) event.setCanceled(true);
		}

		/** Arena entities from an older build of the map (or stray damage numbers) don't come back when their chunk loads; the animated ones start moving. */
		@SubscribeEvent
		public static void onArenaEntityLoads(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (event.getLevel().isClientSide()) return;
			if (event.loadedFromDisk() && (com.toast.aurapoints.arena.ArenaBuilder.isStale(event.getEntity()) || com.toast.aurapoints.arena.Crystal.isLeftover(event.getEntity()))) event.setCanceled(true);
			else if (com.toast.aurapoints.arena.Arena.in(event.getEntity()) && com.toast.aurapoints.arena.Waves.onJoin(event.getEntity(), event.loadedFromDisk())) event.setCanceled(true);
			else {
				com.toast.aurapoints.arena.ArenaFx.track(event.getEntity());
				com.toast.aurapoints.arena.Holograms.track(event.getEntity());
			}
		}

		/** Rift tears from before a restart, and rift mobs loaded from disk (their run is gone), don't come back. */
		@SubscribeEvent
		public static void onRiftEntityLoads(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (!event.getLevel().isClientSide() && (com.toast.aurapoints.rift.Rifts.isLeftover(event.getEntity(), event.loadedFromDisk())
					|| com.toast.aurapoints.shrine.Shrines.isLeftover(event.getEntity()))) event.setCanceled(true);
		}

		/** Wave Survival mobs drop nothing (else the ring is a farm). */
		@SubscribeEvent(priority = com.toast.aurapoints.shim.bus.api.EventPriority.HIGH)
		public static void onWaveDrops(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingDropsEvent event) {
			if (com.toast.aurapoints.arena.Waves.isWaveMob(event.getEntity()) || com.toast.aurapoints.rift.Rifts.isRiftMob(event.getEntity())) event.setCanceled(true);
		}

		@SubscribeEvent
		public static void onWaveXp(com.toast.aurapoints.shim.neoforge.event.entity.living.LivingExperienceDropEvent event) {
			if (com.toast.aurapoints.arena.Waves.isWaveMob(event.getEntity()) || com.toast.aurapoints.rift.Rifts.isRiftMob(event.getEntity()) || com.toast.aurapoints.ability.FateCards.isDelivered(event.getEntity()) || com.toast.aurapoints.ability.Spirit.isRaised(event.getEntity())) event.setCanceled(true);
		}

		/** Nothing in the Aura Arena breaks or sets fire to the map: creepers, blazes, ravagers, evokers. */
		@SubscribeEvent
		public static void onArenaGrief(com.toast.aurapoints.shim.neoforge.event.entity.EntityMobGriefingEvent event) {
			if (event.getEntity() != null && (com.toast.aurapoints.arena.Arena.in(event.getEntity()) || com.toast.aurapoints.ability.Spirit.tame(event.getEntity()))) event.setCanGrief(false);
		}

		/** Titles (cosmetic): in front of the name in chat and in the tab list. */
		@SubscribeEvent
		public static void onNameFormat(PlayerEvent.NameFormat event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				net.minecraft.network.chat.Component titled = com.toast.aurapoints.cosmetic.Cosmetics.titled(player, event.getDisplayname());
				if (titled != null) event.setDisplayname(titled);
			}
		}

		@SubscribeEvent
		public static void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				net.minecraft.network.chat.Component base = event.getDisplayName() != null ? event.getDisplayName()
						: net.minecraft.network.chat.Component.literal(player.getGameProfile().getName());
				net.minecraft.network.chat.Component titled = com.toast.aurapoints.cosmetic.Cosmetics.titled(player, base);
				if (titled != null) event.setDisplayName(titled);
			}
		}

		/** Aura-touched mobs: a natural hostile spawn may roll an aura; touched ones are tracked while loaded. */
		@SubscribeEvent
		public static void onFinalizeSpawn(com.toast.aurapoints.shim.neoforge.event.entity.living.FinalizeSpawnEvent event) {
			com.toast.aurapoints.ability.TouchedMobs.onFinalizeSpawn(event.getEntity(), event.getSpawnType());
		}

		@SubscribeEvent
		public static void onTouchedJoin(com.toast.aurapoints.shim.neoforge.event.entity.EntityJoinLevelEvent event) {
			if (!event.getLevel().isClientSide() && !event.isCanceled()) com.toast.aurapoints.ability.TouchedMobs.onJoin(event.getEntity());
		}

		@SubscribeEvent
		public static void onTouchedLeave(com.toast.aurapoints.shim.neoforge.event.entity.EntityLeaveLevelEvent event) {
			if (!event.getLevel().isClientSide()) com.toast.aurapoints.ability.TouchedMobs.onLeave(event.getEntity());
		}

		@SubscribeEvent
		public static void onTravelToDimension(com.toast.aurapoints.shim.neoforge.event.entity.EntityTravelToDimensionEvent event) {
			if (event.getEntity() instanceof ServerPlayer soul) {
				// the dead go nowhere; a soul is back in its body before the arena remembers where they were
				if (!com.toast.aurapoints.ability.Spirit.mayTravel(soul, event.getDimension() == com.toast.aurapoints.arena.Arena.KEY)) {
					event.setCanceled(true);
					return;
				}
			}
			// into the arena by any route: remember where they came from, for /aura leave
			if (event.getEntity() instanceof ServerPlayer player && event.getDimension() == com.toast.aurapoints.arena.Arena.KEY) {
				com.toast.aurapoints.arena.Arena.rememberReturn(player);
			}
		}

		@SubscribeEvent
		public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				com.toast.aurapoints.arena.Arena.onChangedDimension(player, event.getFrom(), event.getTo());
				com.toast.aurapoints.rift.Rifts.onChangedDimension(player, event.getFrom(), event.getTo());
				com.toast.aurapoints.ability.Summoner.onChangedDimension(player);
				com.toast.aurapoints.ability.Trigger.forget(player);
				com.toast.aurapoints.ability.Redstone.forget(player);
				com.toast.aurapoints.ability.Gravity.forget(player);
			}
		}

		@SubscribeEvent
		public static void onPostDamage(LivingDamageEvent.Post event) {
			// the death recap keeps a player's last hits (before the hit confirm uses up the ability mark)
			if (event.getEntity() instanceof ServerPlayer recapVictim) DeathRecap.onHurt(recapVictim, event.getSource(), event.getNewDamage());
			com.toast.aurapoints.ability.Spirit.fought(event.getEntity(), event.getSource().getEntity());
			com.toast.aurapoints.arena.TrainingDummy.onDamaged(event.getEntity(), event.getSource(), event.getNewDamage());
			if (event.getSource().getEntity() instanceof ServerPlayer duelHitter) com.toast.aurapoints.arena.Duel.onDamage(duelHitter, event.getEntity(), event.getNewDamage());
			// a hit breaks an Ice Spike freeze, whoever dealt it (even one an Ice Shell soaked up)
			com.toast.aurapoints.ability.IceSpike.onDamaged(event.getEntity(), event.getSource());
			// fighting is loud (Resonance): for whoever got hit and whoever hit them
			com.toast.aurapoints.ability.Noise.add(event.getEntity(), AuraConfig.NOISE_HURT);
			if (event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker) {
				com.toast.aurapoints.ability.Noise.add(attacker, AuraConfig.NOISE_ATTACK);
			}
			// a hit dealt or taken: in combat for a while (loadout switches wait)
			com.toast.aurapoints.ability.CombatTag.onHit(event.getEntity(), event.getSource().getEntity());
			// Trigger: a hit ends a New Face, and One More Time remembers who it was
			com.toast.aurapoints.ability.Trigger.onDamaged(event.getEntity(), event.getSource(), event.getNewDamage());
			// a hit on someone wrapped in Entanglement's roots loosens them
			com.toast.aurapoints.ability.Entanglement.onDamaged(event.getEntity(), event.getSource());
			// and doesn't pop an Abyssal Bubble just by knocking its holder's aim around
			if (event.getEntity() instanceof ServerPlayer hurt && event.getSource().getEntity() != null) {
				com.toast.aurapoints.ability.AbyssalBubble.onHurt(hurt);
			}

			Entity attackerEntity = event.getSource().getEntity();
			if (!(attackerEntity instanceof ServerPlayer attacker)) return;

			MinecraftServer server = attacker.getServer();
			if (server == null) return;

			AuraPlayerData data = AuraState.get(server).getOrCreate(attacker.getUUID());

			// hit confirm on the attacker's screen
			ScreenFxHooks.onDamageDealt(attacker, event.getEntity(), event.getSource(), event.getNewDamage());

			// Aura Trials stunts: only does something if this hit killed a monster.
			AuraStunts.onDamageDealt(attacker, event.getEntity(), event.getNewDamage(), event.getSource());

			if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.LIFESTEAL) && !com.toast.aurapoints.ability.FateRules.dealing()) {
				AuraAbilities.applyLifesteal(attacker, event.getEntity(), event.getNewDamage());
			}

			// Ice Shell rebuilds faster for every hit on another player
			if (event.getEntity() instanceof ServerPlayer && event.getEntity() != attacker
					&& AuraAbilities.hasAbility(data, AuraAbilities.Ability.ICE_SHELL)) {
				com.toast.aurapoints.ability.IceShell.hitPlayer(attacker);
			}
		}

		// -------------------------------------------------------
		// Fall damage: Phantom Step negates it under the right conditions,
		// Featherfall cuts it.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onLivingFall(LivingFallEvent event) {
			// a Bounce Cap (Spore) catches everybody
			if (event.getEntity() instanceof net.minecraft.world.entity.LivingEntity caught && com.toast.aurapoints.ability.Spore.catches(caught)) {
				event.setDamageMultiplier(0.0f);
				return;
			}
			if (!(event.getEntity() instanceof ServerPlayer player)) return;

			MinecraftServer server = player.getServer();
			if (server == null) return;

			// Landing from a Shadow Dive never hurts (the dive makes its shockwave instead).
			if (DashDive.isDiving(player)) {
				event.setDamageMultiplier(0.0f);
				return;
			}

			if (com.toast.aurapoints.ability.WindLaunch.consumeLanding(player)) {
				event.setDamageMultiplier(0.0f);
				return;
			}

			AuraPlayerData data = AuraState.get(server).getOrCreate(player.getUUID());
			// Clean Edges (Skater branch): the ice catches them
			if (com.toast.aurapoints.ability.Skater.softLanding(player, data)) {
				event.setDamageMultiplier(0.0f);
				return;
			}
			if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.PHANTOM_STEP)
					&& AuraAbilities.tryPhantomStep(player, event.getDistance())) {
				event.setDamageMultiplier(0.0f);
				if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.VANISH_STEP)) AuraAbilities.tryVanishStep(player);
				return;
			}
			if (AuraAbilities.hasAbility(data, AuraAbilities.Ability.FEATHERFALL)) {
				event.setDamageMultiplier(AuraAbilities.applyFeatherfall(event.getDamageMultiplier()));
				// Aura Trials counter: landings from a fall that would have hurt (more than 3 blocks).
				if (event.getDistance() > 3.0f) AuraStats.add(player, AuraStats.FEATHERFALL_LANDINGS, 1);
			}
		}

		// -------------------------------------------------------
		// Deaths: bosses (#aurapoints:bosses) unlock the PvP tree (and pay Aura if
		// BOSS_AURA_PER_KILL is set); player kills feed Bloodrush.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onLivingDeath(LivingDeathEvent event) {
			Entity dead = event.getEntity();
			if (dead instanceof ServerPlayer recapDead) DeathRecap.onDeath(recapDead);

			if (dead.getType().is(AuraTags.BOSSES) && dead.getServer() != null) {
				rewardBossKill(dead);
			}
			// the killer's kill effect (cosmetic)
			if (event.getSource().getEntity() instanceof ServerPlayer fxKiller && fxKiller != dead && dead instanceof net.minecraft.world.entity.LivingEntity fxDead) {
				com.toast.aurapoints.cosmetic.Cosmetics.onKill(fxKiller, fxDead);
			}
			// the weekly recap's kills (5.76)
			if (event.getSource().getEntity() instanceof ServerPlayer recapKiller && recapKiller != dead && dead instanceof net.minecraft.world.entity.LivingEntity) {
				com.toast.aurapoints.cosmetic.WeeklyRecap.add(recapKiller, com.toast.aurapoints.cosmetic.WeeklyRecap.KILLS, 1);
			}
			com.toast.aurapoints.arena.WaveModules.death(dead, event.getSource());
			// a mob killed near a Mage may leave mana wisps
			if (dead instanceof net.minecraft.world.entity.LivingEntity wispDead) com.toast.aurapoints.ability.Mage.onDeath(wispDead);
			// Summoner: a minion lost (mana), a minion's kill (Soul Harvest), the owner's death (the army crumbles)
			if (dead instanceof net.minecraft.world.entity.LivingEntity minionDead) com.toast.aurapoints.ability.Summoner.onDeath(minionDead, event.getSource());
			// Spore: the infection spreads from the dead (Contagion), a kill leaves a mushroom (Decomposer)
			if (dead instanceof net.minecraft.world.entity.LivingEntity sporeDead) com.toast.aurapoints.ability.Spore.onDeath(sporeDead, event.getSource());
			// an aura-touched mob pays its killer
			if (dead instanceof net.minecraft.world.entity.LivingEntity deadMob) com.toast.aurapoints.ability.TouchedMobs.onDeath(deadMob, event.getSource());
			// Bloodlust: any kill
			if (event.getSource().getEntity() instanceof ServerPlayer bloodKiller && bloodKiller != dead && dead instanceof net.minecraft.world.entity.LivingEntity deadLiving
					&& bloodKiller.getServer() != null) {
				com.toast.aurapoints.ability.Blood.onKill(bloodKiller, AuraState.get(bloodKiller.getServer()).getOrCreate(bloodKiller.getUUID()), deadLiving);
			}

			if (!(dead instanceof ServerPlayer victim)) return;

			MinecraftServer server = victim.getServer();
			if (server == null) return;

			Entity attackerEntity = event.getSource().getEntity();
			if (attackerEntity instanceof ServerPlayer killer && killer != victim) {
				AuraPlayerData killerData = AuraState.get(server).getOrCreate(killer.getUUID());
				if (AuraAbilities.hasAbility(killerData, AuraAbilities.Ability.BLOODRUSH)) {
					AuraAbilities.applyBloodrush(killer);
				}
			}

			// Clear Berserker's modifier so it doesn't linger through respawn.
			AuraAbilities.refreshBerserkerModifier(victim, false);
		}

		private static void rewardBossKill(Entity boss) {
			MinecraftServer server = boss.getServer();
			if (server == null) return;
			AuraState state = AuraState.get(server);
			double r = AuraConfig.BOSS_REWARD_RADIUS;

			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.level() != boss.level() || player.distanceToSqr(boss) > r * r) continue;

				if (AuraConfig.BOSS_AURA_PER_KILL > 0) {
					AuraCurrency.add(player, AuraConfig.BOSS_AURA_PER_KILL);
					player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
							"The boss falls. You received " + AuraConfig.BOSS_AURA_PER_KILL + " Aura!")
							.withStyle(net.minecraft.ChatFormatting.GOLD));
				}

				AuraPlayerData data = state.getOrCreate(player.getUUID());
				if (!data.pvpUnlocked) {
					data.pvpUnlocked = true;
					state.markDirty();
					PuffishBridge.unlockCategory(player, AuraConfig.PUFFISH_CATEGORY_PVP);
					player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
							"The PvP skill tree is now unlocked. Buy points for it with /aura redeem pvp.")
							.withStyle(net.minecraft.ChatFormatting.RED));
					AuraFx.title(player,
							net.minecraft.network.chat.Component.literal("PvP Tree Unlocked").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD),
							net.minecraft.network.chat.Component.literal("/aura redeem pvp").withStyle(net.minecraft.ChatFormatting.GRAY));
					AuraFx.helix(player, AuraFx.dust(0xB0121B, 1.3f), 30, 0.9, 2.4);
					AuraFx.sound(player.serverLevel(), player, AuraSounds.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.8f, 1.0f);
				}
			}
		}

		// -------------------------------------------------------
		// Login: one-time wipe per WIPE_VERSION (also first-login setup for new
		// players, which locks the PvP tree), and clear stale key flags.
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			MinecraftServer server = player.getServer();
			if (server == null) return;

			AuraState state = AuraState.get(server);
			AuraPlayerData data = state.getOrCreate(player.getUUID());
			com.toast.aurapoints.ability.Thunderbolt.onLogin(player);
			com.toast.aurapoints.ability.Mjolnir.onLogin(player);
			com.toast.aurapoints.ability.Handhelds.onLogin(player);
			com.toast.aurapoints.arena.Arena.onLogin(player);
			com.toast.aurapoints.rift.Rifts.onLogin(player);
			com.toast.aurapoints.ability.Ultimates.onLogin(player);
			com.toast.aurapoints.ability.Spirit.login(player);
			try {
				Tickets.onLogin(player);
			} catch (Exception e) {
				// never let the tickets stop the rest of the login (arena aura restore, wipe, syncs)
				LOGGER.error("Tickets.onLogin failed for {}", player.getGameProfile().getName(), e);
			}
			com.toast.aurapoints.cosmetic.WeeklyRecap.onLogin(player);

			if (data.wipeVersion < AuraConfig.WIPE_VERSION) {
				AuraReset.wipe(player, data);
				// Trials/Feats counters and aurapoints:* advancements go too (wipe 5, 2026-11-01)
				com.toast.aurapoints.ability.AuraStats.resetProgress(player, data);
				state.markDirty();
				LOGGER.info("Wiped Aura data for {} (wipe version {})", player.getGameProfile().getName(), AuraConfig.WIPE_VERSION);
			}

			// Wave Survival: the best wave and checkpoint, filled once from the old stat and boards (5.88.0)
			com.toast.aurapoints.arena.WaveProgress.fill(player, data, state);
			// a twist vote that was cut short (crash, restart): the real hotbar comes back
			com.toast.aurapoints.arena.WaveTwists.restore(player);
			com.toast.aurapoints.arena.WaveBlessings.restore(player);
			// a Wave Survival run that ended while they were away (crash, restart): the borrowed aura goes
			if (data.arenaRealAura != null) {
				data.aura = data.arenaRealAura;
				data.arenaRealAura = null;
				state.markDirty();
			}
			if (data.aura != null && data.rolled.add(data.aura)) state.markDirty();
			com.toast.aurapoints.network.NetworkHandler.clearKeyFlags(server, player);
			// Players who rolled before the Aura Trials existed get their section unlocked here.
			AuraStats.grantAuraAdvancement(player, data);
			com.toast.aurapoints.network.NetworkHandler.syncAura(player, data);
			com.toast.aurapoints.network.NetworkHandler.syncSettings(player, data);
			com.toast.aurapoints.network.NetworkHandler.syncDisabled(player);
			com.toast.aurapoints.network.NetworkHandler.syncAccessorySlots(player);
			// One-time: anyone who held an aura before the shop existed keeps its actives for free.
			if (!data.shopMigrated) {
				if (data.aura != null) {
					for (var a : data.aura.abilities) if (a.active) data.owned.add(a);
				}
				data.shopMigrated = true;
				state.markDirty();
			}
			com.toast.aurapoints.network.NetworkHandler.syncOwned(player, data);
			Changelog.onLogin(player, data);
			com.toast.aurapoints.ability.MjolnirSummon.onRespawn(player); // a hammer kept while they were away
			if (!data.bookGiven) {
				data.bookGiven = true;
				state.markDirty();
				com.toast.aurapoints.item.AuraBookItem.give(player);
				player.sendSystemMessage(net.minecraft.network.chat.Component.literal("You got an Aura Book: right-click it for your aura, the shop, skill points, settings and a tutorial.")
						.withStyle(net.minecraft.ChatFormatting.GOLD));
			}

			if (data.aura == null) {
				player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
						"You have no aura yet - your first roll is free: /aura roll")
						.withStyle(net.minecraft.ChatFormatting.GOLD));
			}
		}

		// -------------------------------------------------------
		// Commands
		// -------------------------------------------------------

		@SubscribeEvent
		public static void onRegisterCommands(RegisterCommandsEvent event) {
			AuraCommand.register(event.getDispatcher());
			com.toast.aurapoints.arena.ArenaCommand.register(event.getDispatcher());
			com.toast.aurapoints.entity.PlatformCommand.register(event.getDispatcher());
			MasteryCommand.register(event.getDispatcher());
			Changelog.register(event.getDispatcher());
			Tickets.register(event.getDispatcher());
			DevTest.register(event.getDispatcher());
			// last: config/aurapoints-commands.json decides who may use each of them
			com.toast.aurapoints.config.CommandRules.apply(event.getDispatcher());
		}
	}
}
