package com.toast.aurapoints.ability;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import com.toast.aurapoints.shim.neoforge.registries.DeferredHolder;
import com.toast.aurapoints.shim.neoforge.registries.DeferredRegister;

/**
 * The mod's own sound events (assets/aurapoints/sounds.json).
 *  - one mirror per vanilla sound the abilities play (aurapoints:fx.<vanilla path>): the same sound in
 *    three slightly different pitches (tuned ones exact), so repeats don't sound canned, and on the client they
 *    follow the Aura Points volume slider (client config);
 *  - the HUD sounds, charge hums and a few sweeteners (own oggs).
 * Ability code plays {@code AuraSounds.X.value()} where it used to play {@code SoundEvents.X}.
 */
public final class AuraSounds {

	private AuraSounds() {
	}

	public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "aurapoints");

	private static DeferredHolder<SoundEvent, SoundEvent> register(String path) {
		return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("aurapoints", path)));
	}

	// mirrors of vanilla sounds
	public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT_UNDERWATER_ENTER = register("fx.ambient.underwater.enter");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT_UNDERWATER_EXIT = register("fx.ambient.underwater.exit");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_BLOCK_CHIME = register("fx.block.amethyst_block.chime");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_BLOCK_HIT = register("fx.block.amethyst_block.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_BLOCK_RESONATE = register("fx.block.amethyst_block.resonate");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_CLUSTER_BREAK = register("fx.block.amethyst_cluster.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_CLUSTER_HIT = register("fx.block.amethyst_cluster.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> ANVIL_LAND = register("fx.block.anvil.land");
	public static final DeferredHolder<SoundEvent, SoundEvent> ARMOR_EQUIP_IRON = register("fx.item.armor.equip_iron");
	public static final DeferredHolder<SoundEvent, SoundEvent> ARMOR_EQUIP_NETHERITE = register("fx.item.armor.equip_netherite");
	public static final DeferredHolder<SoundEvent, SoundEvent> ARROW_SHOOT = register("fx.entity.arrow.shoot");
	public static final DeferredHolder<SoundEvent, SoundEvent> AZALEA_LEAVES_BREAK = register("fx.block.azalea_leaves.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> BEACON_ACTIVATE = register("fx.block.beacon.activate");
	public static final DeferredHolder<SoundEvent, SoundEvent> BEACON_POWER_SELECT = register("fx.block.beacon.power_select");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLAZE_AMBIENT = register("fx.entity.blaze.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLAZE_SHOOT = register("fx.entity.blaze.shoot");
	public static final DeferredHolder<SoundEvent, SoundEvent> BONE_MEAL_USE = register("fx.item.bone_meal.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_CHARGE = register("fx.entity.breeze.charge");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_IDLE_AIR = register("fx.entity.breeze.idle_air");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_INHALE = register("fx.entity.breeze.inhale");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_JUMP = register("fx.entity.breeze.jump");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_SHOOT = register("fx.entity.breeze.shoot");
	public static final DeferredHolder<SoundEvent, SoundEvent> BREEZE_WIND_CHARGE_BURST = register("fx.entity.breeze.wind_burst");
	public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_COLUMN_BUBBLE_POP = register("fx.block.bubble_column.bubble_pop");
	public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_COLUMN_UPWARDS_AMBIENT = register("fx.block.bubble_column.upwards_ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_COLUMN_WHIRLPOOL_INSIDE = register("fx.block.bubble_column.whirlpool_inside");
	public static final DeferredHolder<SoundEvent, SoundEvent> CAT_HISS = register("fx.entity.cat.hiss");
	public static final DeferredHolder<SoundEvent, SoundEvent> CAT_HURT = register("fx.entity.cat.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> CAVE_VINES_PICK_BERRIES = register("fx.block.cave_vines.pick_berries");
	public static final DeferredHolder<SoundEvent, SoundEvent> CONDUIT_AMBIENT_SHORT = register("fx.block.conduit.ambient.short");
	public static final DeferredHolder<SoundEvent, SoundEvent> DRAGON_FIREBALL_EXPLODE = register("fx.entity.dragon_fireball.explode");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELDER_GUARDIAN_AMBIENT = register("fx.entity.elder_guardian.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELDER_GUARDIAN_CURSE = register("fx.entity.elder_guardian.curse");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELYTRA_FLYING = register("fx.item.elytra.flying");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDERMAN_TELEPORT = register("fx.entity.enderman.teleport");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDER_DRAGON_FLAP = register("fx.entity.ender_dragon.flap");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDER_EYE_DEATH = register("fx.entity.ender_eye.death");
	public static final DeferredHolder<SoundEvent, SoundEvent> EVOKER_FANGS_ATTACK = register("fx.entity.evoker_fangs.attack");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIRECHARGE_USE = register("fx.item.firecharge.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIREWORK_ROCKET_TWINKLE = register("fx.entity.firework_rocket.twinkle");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_AMBIENT = register("fx.block.fire.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_EXTINGUISH = register("fx.block.fire.extinguish");
	public static final DeferredHolder<SoundEvent, SoundEvent> FISHING_BOBBER_RETRIEVE = register("fx.entity.fishing_bobber.retrieve");
	public static final DeferredHolder<SoundEvent, SoundEvent> GENERIC_EXPLODE = register("fx.entity.generic.explode");
	public static final DeferredHolder<SoundEvent, SoundEvent> GENERIC_SPLASH = register("fx.entity.generic.splash");
	public static final DeferredHolder<SoundEvent, SoundEvent> GHAST_SHOOT = register("fx.entity.ghast.shoot");
	public static final DeferredHolder<SoundEvent, SoundEvent> GLASS_BREAK = register("fx.block.glass.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> GLASS_HIT = register("fx.block.glass.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> GLASS_PLACE = register("fx.block.glass.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> ILLUSIONER_MIRROR_MOVE = register("fx.entity.illusioner.mirror_move");
	public static final DeferredHolder<SoundEvent, SoundEvent> LAVA_AMBIENT = register("fx.block.lava.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> LAVA_POP = register("fx.block.lava.pop");
	public static final DeferredHolder<SoundEvent, SoundEvent> LIGHTNING_BOLT_IMPACT = register("fx.entity.lightning_bolt.impact");
	public static final DeferredHolder<SoundEvent, SoundEvent> LIGHTNING_BOLT_THUNDER = register("fx.entity.lightning_bolt.thunder");
	public static final DeferredHolder<SoundEvent, SoundEvent> MACE_SMASH_AIR = register("fx.item.mace.smash_air");
	public static final DeferredHolder<SoundEvent, SoundEvent> MACE_SMASH_GROUND = register("fx.item.mace.smash_ground");
	public static final DeferredHolder<SoundEvent, SoundEvent> MACE_SMASH_GROUND_HEAVY = register("fx.item.mace.smash_ground_heavy");
	public static final DeferredHolder<SoundEvent, SoundEvent> MANGROVE_ROOTS_BREAK = register("fx.block.mangrove_roots.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> MANGROVE_ROOTS_HIT = register("fx.block.mangrove_roots.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> MANGROVE_ROOTS_PLACE = register("fx.block.mangrove_roots.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> MANGROVE_ROOTS_STEP = register("fx.block.mangrove_roots.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> MOSS_BREAK = register("fx.block.moss.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> PARROT_AMBIENT = register("fx.entity.parrot.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> PHANTOM_BITE = register("fx.entity.phantom.bite");
	public static final DeferredHolder<SoundEvent, SoundEvent> PHANTOM_FLAP = register("fx.entity.phantom.flap");
	public static final DeferredHolder<SoundEvent, SoundEvent> PHANTOM_SWOOP = register("fx.entity.phantom.swoop");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_ATTACK_CRIT = register("fx.entity.player.attack.crit");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_ATTACK_KNOCKBACK = register("fx.entity.player.attack.knockback");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_ATTACK_STRONG = register("fx.entity.player.attack.strong");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_ATTACK_SWEEP = register("fx.entity.player.attack.sweep");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_BURP = register("fx.entity.player.burp");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_HURT_FREEZE = register("fx.entity.player.hurt_freeze");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_SPLASH_HIGH_SPEED = register("fx.entity.player.splash.high_speed");
	public static final DeferredHolder<SoundEvent, SoundEvent> POWDER_SNOW_PLACE = register("fx.block.powder_snow.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> POWDER_SNOW_STEP = register("fx.block.powder_snow.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> PUFFER_FISH_BLOW_UP = register("fx.entity.puffer_fish.blow_up");
	public static final DeferredHolder<SoundEvent, SoundEvent> RAVAGER_ROAR = register("fx.entity.ravager.roar");
	public static final DeferredHolder<SoundEvent, SoundEvent> RESPAWN_ANCHOR_CHARGE = register("fx.block.respawn_anchor.charge");
	public static final DeferredHolder<SoundEvent, SoundEvent> RESPAWN_ANCHOR_DEPLETE = register("fx.block.respawn_anchor.deplete");
	public static final DeferredHolder<SoundEvent, SoundEvent> ROOTED_DIRT_BREAK = register("fx.block.rooted_dirt.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> ROOTED_DIRT_PLACE = register("fx.block.rooted_dirt.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_BLOCK_BREAK = register("fx.block.sculk.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_BLOCK_HIT = register("fx.block.sculk.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_BLOCK_PLACE = register("fx.block.sculk.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_BLOCK_SPREAD = register("fx.block.sculk.spread");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_CLICKING = register("fx.block.sculk_sensor.clicking");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_SHRIEKER_BREAK = register("fx.block.sculk_shrieker.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> SHEEP_SHEAR = register("fx.entity.sheep.shear");
	public static final DeferredHolder<SoundEvent, SoundEvent> SOUL_ESCAPE = register("fx.particle.soul_escape");
	public static final DeferredHolder<SoundEvent, SoundEvent> SPIDER_HURT = register("fx.entity.spider.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> SPORE_BLOSSOM_BREAK = register("fx.block.spore_blossom.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> SWEET_BERRY_BUSH_PICK_BERRIES = register("fx.block.sweet_berry_bush.pick_berries");
	public static final DeferredHolder<SoundEvent, SoundEvent> TRIDENT_RETURN = register("fx.item.trident.return");
	public static final DeferredHolder<SoundEvent, SoundEvent> TRIDENT_RIPTIDE_3 = register("fx.item.trident.riptide_3");
	public static final DeferredHolder<SoundEvent, SoundEvent> TRIDENT_THROW = register("fx.item.trident.throw");
	public static final DeferredHolder<SoundEvent, SoundEvent> TRIDENT_THUNDER = register("fx.item.trident.thunder");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_ATTACK_IMPACT = register("fx.entity.warden.attack_impact");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_EMERGE = register("fx.entity.warden.emerge");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_HEARTBEAT = register("fx.entity.warden.heartbeat");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_HURT = register("fx.entity.warden.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_TENDRIL_CLICKS = register("fx.entity.warden.tendril_clicks");
	public static final DeferredHolder<SoundEvent, SoundEvent> WIND_CHARGE_BURST = register("fx.entity.wind_charge.wind_burst");
	public static final DeferredHolder<SoundEvent, SoundEvent> WIND_CHARGE_THROW = register("fx.entity.wind_charge.throw");
	public static final DeferredHolder<SoundEvent, SoundEvent> WITHER_SKELETON_HURT = register("fx.entity.wither_skeleton.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> WOOD_HIT = register("fx.block.wood.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> ZOMBIE_BREAK_WOODEN_DOOR = register("fx.entity.zombie.break_wooden_door");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT_CAVE = register("fx.ambient.cave");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT_SOUL_SAND_VALLEY_ADDITIONS = register("fx.ambient.soul_sand_valley.additions");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_BLOCK_BREAK = register("fx.block.amethyst_block.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> ARMOR_EQUIP_CHAIN = register("fx.item.armor.equip_chain");
	public static final DeferredHolder<SoundEvent, SoundEvent> AZALEA_LEAVES_STEP = register("fx.block.azalea_leaves.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> BASALT_PLACE = register("fx.block.basalt.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> BEACON_AMBIENT = register("fx.block.beacon.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> BEACON_DEACTIVATE = register("fx.block.beacon.deactivate");
	public static final DeferredHolder<SoundEvent, SoundEvent> BELL_BLOCK = register("fx.block.bell.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> BELL_RESONATE = register("fx.block.bell.resonate");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLAZE_BURN = register("fx.entity.blaze.burn");
	public static final DeferredHolder<SoundEvent, SoundEvent> BONE_BLOCK_BREAK = register("fx.block.bone_block.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> BOOK_PAGE_TURN = register("fx.item.book.page_turn");
	public static final DeferredHolder<SoundEvent, SoundEvent> BOTTLE_FILL = register("fx.item.bottle.fill");
	public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_COLUMN_UPWARDS_INSIDE = register("fx.block.bubble_column.upwards_inside");
	public static final DeferredHolder<SoundEvent, SoundEvent> CAMPFIRE_CRACKLE = register("fx.block.campfire.crackle");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_BREAK = register("fx.block.chain.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_PLACE = register("fx.block.chain.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHERRY_LEAVES_BREAK = register("fx.block.cherry_leaves.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHORUS_FRUIT_TELEPORT = register("fx.item.chorus_fruit.teleport");
	public static final DeferredHolder<SoundEvent, SoundEvent> COPPER_BULB_TURN_ON = register("fx.block.copper_bulb.turn_on");
	public static final DeferredHolder<SoundEvent, SoundEvent> DEEPSLATE_BREAK = register("fx.block.deepslate.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> DEEPSLATE_STEP = register("fx.block.deepslate.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> DRIPSTONE_BLOCK_BREAK = register("fx.block.dripstone_block.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENCHANTMENT_TABLE_USE = register("fx.block.enchantment_table.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDERMAN_SCREAM = register("fx.entity.enderman.scream");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDERMAN_STARE = register("fx.entity.enderman.stare");
	public static final DeferredHolder<SoundEvent, SoundEvent> ENDER_DRAGON_GROWL = register("fx.entity.ender_dragon.growl");
	public static final DeferredHolder<SoundEvent, SoundEvent> END_PORTAL_FRAME_FILL = register("fx.block.end_portal_frame.fill");
	public static final DeferredHolder<SoundEvent, SoundEvent> END_PORTAL_SPAWN = register("fx.block.end_portal.spawn");
	public static final DeferredHolder<SoundEvent, SoundEvent> EVOKER_CAST_SPELL = register("fx.entity.evoker.cast_spell");
	public static final DeferredHolder<SoundEvent, SoundEvent> EVOKER_PREPARE_ATTACK = register("fx.entity.evoker.prepare_attack");
	public static final DeferredHolder<SoundEvent, SoundEvent> EVOKER_PREPARE_SUMMON = register("fx.entity.evoker.prepare_summon");
	public static final DeferredHolder<SoundEvent, SoundEvent> EXPERIENCE_ORB_PICKUP = register("fx.entity.experience_orb.pickup");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIREWORK_ROCKET_BLAST = register("fx.entity.firework_rocket.blast");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIREWORK_ROCKET_LARGE_BLAST = register("fx.entity.firework_rocket.large_blast");
	public static final DeferredHolder<SoundEvent, SoundEvent> FLOWERING_AZALEA_PLACE = register("fx.block.flowering_azalea.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> FURNACE_FIRE_CRACKLE = register("fx.block.furnace.fire_crackle");
	public static final DeferredHolder<SoundEvent, SoundEvent> GRASS_BREAK = register("fx.block.grass.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> GRAVEL_BREAK = register("fx.block.gravel.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> GRINDSTONE_USE = register("fx.block.grindstone.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> ILLUSIONER_CAST_SPELL = register("fx.entity.illusioner.cast_spell");
	public static final DeferredHolder<SoundEvent, SoundEvent> IRON_DOOR_OPEN = register("fx.block.iron_door.open");
	public static final DeferredHolder<SoundEvent, SoundEvent> IRON_GOLEM_DAMAGE = register("fx.entity.iron_golem.damage");
	public static final DeferredHolder<SoundEvent, SoundEvent> LEVER_CLICK = register("fx.block.lever.click");
	public static final DeferredHolder<SoundEvent, SoundEvent> MOSS_HIT = register("fx.block.moss.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_BASS = register("fx.block.note_block.bass");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_BELL = register("fx.block.note_block.bell");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_CHIME = register("fx.block.note_block.chime");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_DIDGERIDOO = register("fx.block.note_block.didgeridoo");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_HARP = register("fx.block.note_block.harp");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_HAT = register("fx.block.note_block.hat");
	public static final DeferredHolder<SoundEvent, SoundEvent> NOTE_BLOCK_PLING = register("fx.block.note_block.pling");
	public static final DeferredHolder<SoundEvent, SoundEvent> PISTON_CONTRACT = register("fx.block.piston.contract");
	public static final DeferredHolder<SoundEvent, SoundEvent> PISTON_EXTEND = register("fx.block.piston.extend");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_DEATH = register("fx.entity.player.death");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_HURT = register("fx.entity.player.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_HURT_ON_FIRE = register("fx.entity.player.hurt_on_fire");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_HURT_SWEET_BERRY_BUSH = register("fx.entity.player.hurt_sweet_berry_bush");
	public static final DeferredHolder<SoundEvent, SoundEvent> PLAYER_LEVELUP = register("fx.entity.player.levelup");
	public static final DeferredHolder<SoundEvent, SoundEvent> POINTED_DRIPSTONE_DRIP_WATER = register("fx.block.pointed_dripstone.drip_water");
	public static final DeferredHolder<SoundEvent, SoundEvent> POLAR_BEAR_AMBIENT = register("fx.entity.polar_bear.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> POLAR_BEAR_DEATH = register("fx.entity.polar_bear.death");
	public static final DeferredHolder<SoundEvent, SoundEvent> POLAR_BEAR_HURT = register("fx.entity.polar_bear.hurt");
	public static final DeferredHolder<SoundEvent, SoundEvent> POLAR_BEAR_WARNING = register("fx.entity.polar_bear.warning");
	public static final DeferredHolder<SoundEvent, SoundEvent> PORTAL_AMBIENT = register("fx.block.portal.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> PORTAL_TRIGGER = register("fx.block.portal.trigger");
	public static final DeferredHolder<SoundEvent, SoundEvent> POWDER_SNOW_BREAK = register("fx.block.powder_snow.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> RAID_HORN = register("fx.event.raid.horn");
	public static final DeferredHolder<SoundEvent, SoundEvent> RAVAGER_ATTACK = register("fx.entity.ravager.attack");
	public static final DeferredHolder<SoundEvent, SoundEvent> RESPAWN_ANCHOR_SET_SPAWN = register("fx.block.respawn_anchor.set_spawn");
	public static final DeferredHolder<SoundEvent, SoundEvent> ROOTED_DIRT_STEP = register("fx.block.rooted_dirt.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> SHIELD_BLOCK = register("fx.item.shield.block");
	public static final DeferredHolder<SoundEvent, SoundEvent> SNIFFER_SNIFFING = register("fx.entity.sniffer.sniffing");
	public static final DeferredHolder<SoundEvent, SoundEvent> STONE_BREAK = register("fx.block.stone.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> STONE_HIT = register("fx.block.stone.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> STONE_PLACE = register("fx.block.stone.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> SWEET_BERRY_BUSH_BREAK = register("fx.block.sweet_berry_bush.break");
	public static final DeferredHolder<SoundEvent, SoundEvent> TOTEM_USE = register("fx.item.totem.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_BUTTON_CLICK = register("fx.ui.button.click");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_TOAST_CHALLENGE_COMPLETE = register("fx.ui.toast.challenge_complete");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_DEATH = register("fx.entity.warden.death");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_DIG = register("fx.entity.warden.dig");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_ROAR = register("fx.entity.warden.roar");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_SONIC_BOOM = register("fx.entity.warden.sonic_boom");
	public static final DeferredHolder<SoundEvent, SoundEvent> WARDEN_SONIC_CHARGE = register("fx.entity.warden.sonic_charge");
	public static final DeferredHolder<SoundEvent, SoundEvent> WATER_AMBIENT = register("fx.block.water.ambient");
	public static final DeferredHolder<SoundEvent, SoundEvent> WEATHER_RAIN_ABOVE = register("fx.weather.rain.above");
	public static final DeferredHolder<SoundEvent, SoundEvent> WITHER_SHOOT = register("fx.entity.wither.shoot");
	public static final DeferredHolder<SoundEvent, SoundEvent> WITHER_SPAWN = register("fx.entity.wither.spawn");
	public static final DeferredHolder<SoundEvent, SoundEvent> WOLF_HOWL = register("fx.entity.wolf.howl");
	public static final DeferredHolder<SoundEvent, SoundEvent> WOLF_SHAKE = register("fx.entity.wolf.shake");
	public static final DeferredHolder<SoundEvent, SoundEvent> WOOL_HIT = register("fx.block.wool.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_BLOCK_STEP = register("fx.block.amethyst_block.step");
	public static final DeferredHolder<SoundEvent, SoundEvent> AMETHYST_CLUSTER_PLACE = register("fx.block.amethyst_cluster.place");
	public static final DeferredHolder<SoundEvent, SoundEvent> ARMOR_EQUIP_GOLD = register("fx.item.armor.equip_gold");
	public static final DeferredHolder<SoundEvent, SoundEvent> CANDLE_EXTINGUISH = register("fx.block.candle.extinguish");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_HIT = register("fx.block.chain.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> DECORATED_POT_SHATTER = register("fx.block.decorated_pot.shatter");
	public static final DeferredHolder<SoundEvent, SoundEvent> FIREWORK_ROCKET_LAUNCH = register("fx.entity.firework_rocket.launch");
	public static final DeferredHolder<SoundEvent, SoundEvent> FLINTANDSTEEL_USE = register("fx.item.flintandsteel.use");
	public static final DeferredHolder<SoundEvent, SoundEvent> GRAVEL_HIT = register("fx.block.gravel.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> ITEM_PICKUP = register("fx.entity.item.pickup");
	public static final DeferredHolder<SoundEvent, SoundEvent> LODESTONE_COMPASS_LOCK = register("fx.item.lodestone_compass.lock");
	public static final DeferredHolder<SoundEvent, SoundEvent> PORTAL_TRAVEL = register("fx.block.portal.travel");
	public static final DeferredHolder<SoundEvent, SoundEvent> SCULK_SHRIEKER_SHRIEK = register("fx.block.sculk_shrieker.shriek");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARTOGRAPHY_TABLE_TAKE_RESULT = register("fx.ui.cartography_table.take_result");
	public static final DeferredHolder<SoundEvent, SoundEvent> VEX_CHARGE = register("fx.entity.vex.charge");

	// HUD, charge hums, sweeteners
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY = register("ui.ready");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_SHADOW = register("ui.ready.shadow");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_WATER = register("ui.ready.water");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_FIRE = register("ui.ready.fire");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_WIND = register("ui.ready.wind");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_FROST = register("ui.ready.frost");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_VERDANT = register("ui.ready.verdant");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_THUNDER = register("ui.ready.thunder");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_RESONANCE = register("ui.ready.resonance");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_EARTH = register("ui.ready.earth");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_LIGHT = register("ui.ready.light");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_BLOOD = register("ui.ready.blood");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_READY_MAGE = register("ui.ready.mage");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_NOT_READY = register("ui.not_ready");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_ALMOST_READY = register("ui.almost_ready");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_HIT = register("ui.hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_KILL = register("ui.kill");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_KILL_BIG = register("ui.kill_big");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_ROLL_TICK = register("ui.roll_tick");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_ROLL_LAND = register("ui.roll_land");
	/** The card trick (client/RollDeck) and the aura cards. */
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_SLIDE = register("ui.card.slide");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_RIFFLE = register("ui.card.riffle");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_FAN = register("ui.card.fan");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_DRAW = register("ui.card.draw");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_FLIP = register("ui.card.flip");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_CARD_REVEAL = register("ui.card.reveal");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_STUNT = register("ui.stunt");
	public static final DeferredHolder<SoundEvent, SoundEvent> UI_POINTS = register("ui.points");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_FIRE = register("charge.fire");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_CORE = register("charge.core");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_WIND = register("charge.wind");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_THUNDER = register("charge.thunder");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_BUZZ = register("charge.buzz");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_RESONANCE = register("charge.resonance");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_FROST = register("charge.frost");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE_READY = register("charge.ready");
	public static final DeferredHolder<SoundEvent, SoundEvent> SWEET_IMPACT = register("sweet.impact");
	public static final DeferredHolder<SoundEvent, SoundEvent> SWEET_WHOOSH = register("sweet.whoosh");

	// Chronomancer (5.78.0, own oggs from the sound skill's assets/chrono_sounds.py)
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_TICK = register("chrono.tick");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_TOCK = register("chrono.tock");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_SKIP_IN = register("chrono.skip_in");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_SKIP_OUT = register("chrono.skip_out");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_BOLT = register("chrono.bolt");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_STASIS = register("chrono.stasis");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_DELAY = register("chrono.delay");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_DELAY_LAND = register("chrono.delay_land");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_REWIND = register("chrono.rewind");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_BUBBLE = register("chrono.bubble");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_HASTE = register("chrono.haste");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_CLOCK_STOP = register("chrono.clock_stop");
	public static final DeferredHolder<SoundEvent, SoundEvent> CHRONO_CLOCK_RESUME = register("chrono.clock_resume");

	// Black Mage (5.81.x, own oggs from the sound skill's assets/black_sounds.py)
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HEX_BOLT = register("black.hex_bolt");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HEX_HIT = register("black.hex_hit");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_DRAIN_START = register("black.drain_start");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_DRAIN_PULSE = register("black.drain_pulse");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_PHASE = register("black.phase");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_GHOST_ON = register("black.ghost_on");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_GHOST_LOOP = register("black.ghost_loop");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_GHOST_OFF = register("black.ghost_off");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_CHEAT_ARM = register("black.cheat_arm");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_CHEAT_RETURN = register("black.cheat_return");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_SWAP = register("black.swap");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_MARK = register("black.mark");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_MARK_WARN = register("black.mark_warn");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_SNATCH = register("black.snatch");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_CURSE = register("black.curse");
	public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_RITE = register("black.rite");

	// Elementalist (5.82.0, own oggs from the sound skill's assets/elem_sounds.py blend1: storm + paper)
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_ROLL = register("elem.roll");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_SLAM = register("elem.slam");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_RIFFLE = register("elem.riffle");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_PAGE = register("elem.page");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_KEEP = register("elem.keep");
	public static final DeferredHolder<SoundEvent, SoundEvent> ELEM_WILD = register("elem.wild");
	// Wave Survival run moments (5.88.0): the refill after a wave, a twist's card, the retry, a checkpoint
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_REFILL = register("wave.refill");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_CARD = register("wave.card");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_RETRY_ASK = register("wave.retry_ask");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_CHIP_IN = register("wave.chip_in");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_COINS = register("wave.coins");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_RISE = register("wave.rise");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_CHECKPOINT = register("wave.checkpoint");

	// Summoner (5.84.0), made by minecraft-sound-design/assets/summon_sounds.py
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_BOLT = register("summon.bolt");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_RAISE = register("summon.raise");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_HEAL = register("summon.heal");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_POUNCE = register("summon.pounce");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_WARD = register("summon.ward");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_CRUMBLE = register("summon.crumble");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_RITUAL = register("summon.ritual");
	public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_GIANT = register("summon.giant");

	// Wave Survival blessings (5.88.0): one sound for each at work (layered vanilla, sounds.json), the pick's pop
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_PICK = register("wave.blessing.pick");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_ECHO = register("wave.blessing.echo");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_CHAIN = register("wave.blessing.chain");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_WIND = register("wave.blessing.wind");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_GLASS = register("wave.blessing.glass");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_MARK = register("wave.blessing.mark");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_VAMPIRE = register("wave.blessing.vampire");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_MOMENTUM = register("wave.blessing.momentum");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_STAND = register("wave.blessing.stand");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_FLICK = register("wave.blessing.flick");
	public static final DeferredHolder<SoundEvent, SoundEvent> WAVE_BLESSING_GUARDIAN = register("wave.blessing.guardian");
	// Wild Magic's spinner (own oggs from the sound skill)
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_LIFT = register("wild.lift");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_TICK = register("wild.tick");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_SLAM = register("wild.slam");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_TIP = register("wild.tip");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_FINAL = register("wild.final");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_GOOD = register("wild.good");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_JACKPOT = register("wild.jackpot");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_CRACK = register("wild.crack");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_SHATTER = register("wild.shatter");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_BUILD = register("wild.build");
	public static final DeferredHolder<SoundEvent, SoundEvent> WILD_SET = register("wild.set");

	// music (own oggs, streamed)
	public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_HURRY1 = register("music.hurry1");
	public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_HURRY2 = register("music.hurry2");
	public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_HURRY_DONE = register("music.hurry_done");
}
