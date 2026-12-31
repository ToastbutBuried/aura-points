package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Aura Abilities. PASSIVE ones are always on, ACTIVE ones the player
 * triggers. Nobody buys them one by one any more: a player has exactly the
 * abilities of their rolled {@link AuraType}. Each is a small, self-contained
 * effect, deliberately separate from the Puffish skill trees.
 */
public final class AuraAbilities {

	private AuraAbilities() {
	}

	public enum Ability {
		// ---- passive ----
		LIFESTEAL("Vein of Aura", false, () ->
				"Heal " + Math.round(AuraConfig.LIFESTEAL_FRACTION * 100) + "% of damage you deal to mobs (not players)."),
		BERSERKER("Berserker's Aura", false, () ->
				"Deal up to " + Math.round((AuraConfig.BERSERKER_MAX_DAMAGE_MULTIPLIER - 1.0) * 100)
						+ "% bonus damage the lower your health."),
		BLOODRUSH("Bloodrush", false, () ->
				"Gain Speed " + roman(AuraConfig.BLOODRUSH_AMPLIFIER + 1) + " and Haste " + roman(AuraConfig.BLOODRUSH_AMPLIFIER + 1)
						+ " for " + (AuraConfig.BLOODRUSH_DURATION_TICKS / 20)
						+ "s after every player kill."),
		IRON_SKIN("Iron Skin", false, () ->
				"Take " + Math.round(AuraConfig.IRON_SKIN_DAMAGE_REDUCTION * 100) + "% less damage from all sources, magic included."),
		EXECUTIONER("Executioner", false, () ->
				"Deal " + Math.round((AuraConfig.EXECUTIONER_DAMAGE_MULTIPLIER - 1.0) * 100)
						+ "% bonus damage to targets below "
						+ Math.round(AuraConfig.EXECUTIONER_HP_THRESHOLD_FRACTION * 100) + "% health."),
		GALE_RIDER("Gale Rider", false, () ->
				"Deal " + Math.round((AuraConfig.GALE_RIDER_DAMAGE_MULTIPLIER - 1.0f) * 100)
						+ "% more damage while gliding with an elytra."),
		// Phantom Step has no key or cooldown - it triggers on landing - so it counts as a passive.
		PHANTOM_STEP("Phantom Step", false, () ->
				"Sneak while falling to take no fall damage and vanish completely for a moment on landing."),
		// Vanish Step rides on Phantom Step: no key or cooldown either.
		VANISH_STEP("Vanish Step", false, () ->
				"Land a Phantom Step while vanished to stay vanished " + (AuraConfig.VANISH_STEP_EXTEND_TICKS / 20)
						+ "s longer. No cooldown, so every landing adds more."),
		FEATHERFALL("Featherfall", false, () ->
				"Take " + Math.round((1.0f - AuraConfig.FEATHERFALL_DAMAGE_MULTIPLIER) * 100)
						+ "% less fall damage. Sneak in mid-air to drift down slowly."),
		FIREBORN("Fireborn", false, () ->
				"Fire can't hurt you: no burning, no fire, campfire, magma block or fireball damage. Only lava still burns"
						+ (AuraConfig.FIREBORN_LAVA_SIGHT > 0 ? ", but you see " + Math.round(AuraConfig.FIREBORN_LAVA_SIGHT) + " blocks through it." : ".")),
		FLOW("Flow", false, () ->
				"In water or rain: Regeneration, water breathing and faster swimming. You also deal "
						+ Math.round(AuraConfig.FLOW_RAIN_DAMAGE_BONUS * 100) + "% more damage and your cooldowns are "
						+ Math.round(AuraConfig.FLOW_RAIN_COOLDOWN_REDUCTION * 100) + "% shorter in the rain - "
						+ Math.round(AuraConfig.FLOW_WATER_DAMAGE_BONUS * 100) + "% and " + Math.round(AuraConfig.FLOW_WATER_COOLDOWN_REDUCTION * 100)
						+ "% in water."),
		SURE_FOOTED("Sure-Footed", false, () ->
				"Ice is never slippery for you: you walk and run on it like on stone."),
		ICE_SHELL("Ice Shell", false, () ->
				"A shell of " + AuraConfig.ICE_SHELL_LAYERS + " ice layers (" + fmt(AuraConfig.ICE_SHELL_LAYER_HP / 2f) + " hearts each, after armor) "
						+ "takes " + Math.round(AuraConfig.ICE_SHELL_ABSORB_FRACTION * 100) + "% of every hit for you, layer by layer. Once you stop getting hit, cracks mend in seconds and a broken layer grows back in "
						+ (AuraConfig.ICE_SHELL_REBUILD_TICKS / 20) + "s (" + fmt(AuraConfig.ICE_SHELL_COLD_REBUILD_TICKS / 20f)
						+ "s somewhere cold). Every hit you land on a player speeds it up."),
		SHATTER("Shatter", false, () ->
				"Land " + AuraConfig.SHATTER_HITS + " charged hits in a row quickly (how quick depends on your weapon) - "
						+ "no misses, no switching items - and the last one shatters for " + fmt(AuraConfig.SHATTER_BONUS_DAMAGE) + " extra damage."),
		BLOOM("Bloom", false, () ->
				"While you sneak, crops, saplings and other plants within " + AuraConfig.BLOOM_RADIUS
						+ " blocks grow as if bone-mealed. Switch it off and on with /aura bloom."),
		VIRULENCE("Virulence", false, () ->
				"Anything poisoned takes " + Math.round(AuraConfig.VIRULENCE_BONUS * 100) + "% more damage from you. Your Entanglement, bites and "
						+ "Toxic Clouds all poison, and so does anything else that does."),
		GREEN_THUMB("Green Thumb", false, () ->
				"Breaking a fully grown crop has a " + Math.round(AuraConfig.GREEN_THUMB_CHANCE * 100) + "% chance to give a second harvest."),
		WELL_FED("Well Fed", false, () ->
				"Plant foods (not meat or fish) fill you up " + Math.round(AuraConfig.WELL_FED_SATURATION_BONUS * 100) + "% more."),
		THORNLESS("Thornless", false, () ->
				"Sweet berry bushes and cacti hurt " + Math.round(AuraConfig.THORNLESS_DAMAGE_REDUCTION * 100) + "% less"
						+ (AuraConfig.THORNLESS_IMMUNE_MASTERY <= Mastery.MAX ? ", and not at all from Verdant Mastery " + Mastery.roman(AuraConfig.THORNLESS_IMMUNE_MASTERY) : "") + "."),
		// Blue Flame branch only (ability/Branch.grants): not in the Fire aura's own list
		SCORCH("Scorch", false, () ->
				"Anything burning takes " + Math.round(AuraConfig.SCORCH_BONUS * 100) + "% more damage from you. Blue Flame branch."),
		// Frostbite branch only (ability/Branch.adds): not in the Frost aura's own list
		BRITTLE("Brittle", false, () ->
				"Anything Chilled takes " + Math.round(AuraConfig.BRITTLE_BONUS * 100) + "% more damage from you. Frostbite branch."),
		STATIC_CHARGE("Static Charge", false, () ->
				"Your charged melee hits build static: every " + AuraConfig.STATIC_CHARGE_HITS + "th one discharges - "
						+ fmt(AuraConfig.STATIC_CHARGE_DAMAGE) + " damage that arcs on to up to " + AuraConfig.STATIC_CHARGE_ARC_TARGETS
						+ " enemies nearby, and leaves them Charged for your Wrath of Zeus."),
		STORMBORN("Stormborn", false, () ->
				"Lightning can't hurt you. In a thunderstorm your lightning hits " + Math.round(AuraConfig.STORMBORN_DAMAGE_BONUS * 100)
						+ "% harder, Thunderbolt recharges " + Math.round(AuraConfig.STORMBORN_COOLDOWN_REDUCTION * 100)
						+ "% faster and Wrath of Zeus calls down " + AuraConfig.STORMBORN_EXTRA_BOLTS + " more bolts."),
		ECHOLOCATION("Echolocation", false, () ->
				"Your eyes are dim: a black-violet haze swallows everything past " + Math.round(AuraConfig.ECHO_FOG_END) + " blocks. But you hear: every player and mob within "
						+ Math.round(AuraConfig.ECHO_RANGE) + " blocks that makes a sound - walking, sprinting, jumping, building, fighting, drawing a bow, charging an ability - glows for you, "
						+ "even through walls. Only sneaking or standing completely still keeps them hidden."),
		STONE_SKIN("Stone Skin", false, () ->
				"While you stand on stone, dirt, sand or gravel, your skin turns to rock: +" + fmt((float) AuraConfig.EARTH_STONE_SKIN_ARMOR) + " armor and +"
						+ fmt((float) AuraConfig.EARTH_STONE_SKIN_TOUGHNESS) + " armor toughness."),
		GROUNDED("Grounded", false, () ->
				"Hard to move: " + Math.round(AuraConfig.EARTH_GROUNDED_KNOCKBACK_RESISTANCE * 100) + "% knockback resistance, and you take "
						+ Math.round(AuraConfig.EARTH_GROUNDED_FALL_REDUCTION * 100) + "% less fall damage."),
		HALO("Halo", false, () ->
				"Out in the sunlight you heal " + fmt(AuraConfig.LIGHT_HALO_HEAL / 2f) + " heart" + (AuraConfig.LIGHT_HALO_HEAL == 2f ? "" : "s") + " every "
						+ fmt(AuraConfig.LIGHT_HALO_HEAL_TICKS / 20f) + "s."),
		LUMINOUS("Luminous", false, () ->
				"You see in the dark, and every " + fmt(AuraConfig.LIGHT_LUMINOUS_PULSE_TICKS / 20f) + "s the players and monsters within "
						+ Math.round(AuraConfig.LIGHT_LUMINOUS_RADIUS) + " blocks light up for a moment, even behind walls."),
		BLOODLUST("Bloodlust", false, () ->
				"Every kill heals you " + fmt(AuraConfig.BLOOD_LUST_HEAL / 2f) + " hearts."),
		THIN_BLOOD("Thin Blood", false, () ->
				"Below " + Math.round(AuraConfig.BLOOD_THIN_THRESHOLD * 100) + "% health you run faster (Speed " + roman(AuraConfig.BLOOD_THIN_SPEED_AMPLIFIER + 1) + ")."),
		EVENT_HORIZON("Event Horizon", false, () ->
				"Arrows, tridents and other projectiles that come within " + Math.round(AuraConfig.VOID_HORIZON_RADIUS) + " blocks of you slow to a crawl."),
		ENTROPY("Entropy", false, () ->
				"Everything you hit loses " + fmt((float) AuraConfig.VOID_ENTROPY_ARMOR) + " armor for " + fmt(AuraConfig.VOID_ENTROPY_TICKS / 20f) + "s."),
		NIGHTSTALKER("Nightstalker", false, () ->
				(AuraConfig.SHADOW_NIGHTSTALKER_NIGHT_VISION ? "You always see in the dark (/aura nightvision switches it). " : "")
						+ "The darker it is, the harder you hit: up to +" + Math.round(AuraConfig.SHADOW_NIGHTSTALKER_DAMAGE_PERCENT * 100)
						+ "% melee damage in full darkness, less with every light level, none above " + AuraConfig.SHADOW_NIGHTSTALKER_MAX_LIGHT + "."),
		// ---- active ----
		SONIC_BLOSSOM("Sonic Blossom", true, () ->
				"Grab the ground: a moment later a hollow blossom grows right below you (up to " + AuraConfig.BLOSSOM_MAX + " at once, " + (AuraConfig.BLOSSOM_TICKS / 20) + "s each). It listens: "
						+ "anyone sprinting or louder within " + Math.round(AuraConfig.BLOSSOM_RANGE) + " blocks gets a dart every " + fmt(AuraConfig.BLOSSOM_SHOT_TICKS / 20f) + "s ("
						+ fmt(AuraConfig.BLOSSOM_DART_DAMAGE) + " damage), and whoever it hits glows for you for " + fmt(AuraConfig.ECHO_MARK_TICKS / 20f)
						+ "s, even sneaking. " + (AuraConfig.BLOSSOM_COOLDOWN_TICKS / 20) + "s cooldown."),
		LISTENING_TREE("Listening Tree", true, () ->
				"Plant a tree with a curled tip where you look (up to " + AuraConfig.LISTENING_TREE_MAX + " at once, " + (AuraConfig.LISTENING_TREE_TICKS / 20) + "s each). "
						+ "It grabs the loudest one near it (within " + Math.round(AuraConfig.LISTENING_TREE_RANGE) + " blocks) and drags them in: for "
						+ fmt(AuraConfig.LISTENING_TREE_HOLD_TICKS / 20f) + "s they can't get more than " + fmt((float) AuraConfig.LISTENING_TREE_LEASH)
						+ " blocks away from it - and every step away is harder. They can still fight. " + AuraConfig.LISTENING_TREE_HITS + " hits from someone else break it. " + (AuraConfig.LISTENING_TREE_COOLDOWN_TICKS / 20) + "s cooldown."),
		ABYSSAL_GRASP("Abyssal Grasp", true, () ->
				"Hold your key to wind your four tentacles back (you slow down and your view narrows): the longer you hold, the further they reach - "
						+ Math.round(AuraConfig.GRASP_MIN_RANGE) + " blocks at once, up to " + Math.round(AuraConfig.GRASP_RANGE) + " after " + fmt(AuraConfig.GRASP_CHARGE_TICKS / 20f)
						+ "s. Let go and they lash out where you point, seize the first mob or player ("
						+ fmt(AuraConfig.GRASP_DAMAGE) + " damage) and whip them back to you. You hold them in front of you - they can't move, but they can still fight - "
						+ "until you press again (after " + fmt(AuraConfig.GRASP_THROW_DELAY_TICKS / 20f) + "s) and throw them where you look (" + fmt(AuraConfig.GRASP_HOLD_TICKS / 20f) + "s at most, then they're thrown anyway). "
						+ "Thrown into a wall: " + fmt(AuraConfig.GRASP_WALL_DAMAGE) + " more. " + (AuraConfig.GRASP_COOLDOWN_TICKS / 20) + "s cooldown ("
						+ (AuraConfig.GRASP_MISS_COOLDOWN_TICKS / 20) + "s after a miss)."),
		PILLAR_LIFT("Pillar Lift", true, () ->
				"A stone pillar bursts out of the ground under whoever you aim at (up to " + Math.round(AuraConfig.EARTH_PILLAR_RANGE) + " blocks) and throws them high into the air ("
						+ fmt(AuraConfig.EARTH_PILLAR_DAMAGE) + " damage). Aim at nobody and it shoots up under you instead and launches you - no fall damage. "
						+ (AuraConfig.EARTH_PILLAR_COOLDOWN_TICKS / 20) + "s cooldown."),
		BOULDER_TOSS("Boulder Toss", true, () ->
				"Tear a boulder out of the ground: it hangs over your head (you walk slower) until you press again - or after "
						+ fmt(AuraConfig.EARTH_BOULDER_HOLD_TICKS / 20f) + "s - and hurl it where you look: " + fmt(AuraConfig.EARTH_BOULDER_DAMAGE)
						+ " damage and a heavy knockback to the first mob or player it hits, " + fmt(AuraConfig.EARTH_BOULDER_SPLASH_DAMAGE)
						+ " to anyone close by. " + (AuraConfig.EARTH_BOULDER_COOLDOWN_TICKS / 20) + "s cooldown."),
		QUAKE("Quake", true, () ->
				"Slam the ground: a ripple of heaving earth rolls out " + Math.round(AuraConfig.EARTH_QUAKE_RADIUS) + " blocks - "
						+ fmt(AuraConfig.EARTH_QUAKE_DAMAGE) + " damage, enemies thrown up and slowed (Slowness " + roman(AuraConfig.EARTH_QUAKE_SLOW_AMPLIFIER + 1)
						+ ", " + fmt(AuraConfig.EARTH_QUAKE_SLOW_TICKS / 20f) + "s). " + (AuraConfig.EARTH_QUAKE_COOLDOWN_TICKS / 20) + "s cooldown."),
		RADIANT_PULSE("Radiant Pulse", true, () ->
				"A wave of warm light rolls out " + Math.round(AuraConfig.LIGHT_PULSE_RADIUS) + " blocks: you and the players in it heal (in the Aura Arena only you) "
						+ fmt(AuraConfig.LIGHT_PULSE_HEAL / 2f) + " hearts and regenerate for " + fmt(AuraConfig.LIGHT_PULSE_REGEN_TICKS / 20f)
						+ "s, and the undead in it burn (" + fmt(AuraConfig.LIGHT_PULSE_UNDEAD_DAMAGE) + " damage). "
						+ (AuraConfig.LIGHT_PULSE_COOLDOWN_TICKS / 20) + "s cooldown."),
		SOLAR_FLASH("Solar Flash", true, () ->
				"A blinding flash from your palm: everyone in front of you (up to " + Math.round(AuraConfig.LIGHT_FLASH_RANGE) + " blocks) who can see it is blinded for "
						+ fmt(AuraConfig.LIGHT_FLASH_BLIND_TICKS / 20f) + "s and glows for " + fmt(AuraConfig.LIGHT_FLASH_GLOW_TICKS / 20f) + "s ("
						+ fmt(AuraConfig.LIGHT_FLASH_DAMAGE) + " damage), and monsters lose sight of you. " + (AuraConfig.LIGHT_FLASH_COOLDOWN_TICKS / 20) + "s cooldown."),
		PRISM_BEAM("Prism Beam", true, () ->
				"Hold your key: a beam of pure light streams from your hand to your crosshair (up to " + Math.round(AuraConfig.LIGHT_BEAM_RANGE) + " blocks), burning the first "
						+ "mob or player in it - " + fmt(AuraConfig.LIGHT_BEAM_DAMAGE) + " damage every " + fmt(AuraConfig.LIGHT_BEAM_HIT_TICKS / 20f)
						+ "s, more on the undead. You walk slower while you hold it, " + fmt(AuraConfig.LIGHT_BEAM_MAX_TICKS / 20f) + "s at most. "
						+ (AuraConfig.LIGHT_BEAM_COOLDOWN_TICKS / 20) + "s cooldown after."),
		HEMORRHAGE("Hemorrhage", true, () ->
				"Lunge where you look and cut the first mob or player you reach: " + fmt(AuraConfig.BLOOD_HEMO_DAMAGE) + " damage, and they bleed for "
						+ fmt(AuraConfig.BLOOD_BLEED_TICKS / 20f) + "s (" + fmt(AuraConfig.BLOOD_BLEED_DAMAGE) + " every " + fmt(AuraConfig.BLOOD_BLEED_EVERY_TICKS / 20f) + "s). "
						+ (AuraConfig.BLOOD_HEMO_COOLDOWN_TICKS / 20) + "s cooldown."),
		BLOOD_TETHER("Blood Tether", true, () ->
				"Bind the mob or player in your sights (up to " + Math.round(AuraConfig.BLOOD_TETHER_RANGE) + " blocks) with a thread of blood for "
						+ fmt(AuraConfig.BLOOD_TETHER_TICKS / 20f) + "s: every " + fmt(AuraConfig.BLOOD_TETHER_EVERY_TICKS / 20f) + "s it drains "
						+ fmt(AuraConfig.BLOOD_TETHER_DRAIN) + " health from them into you. It snaps if they get too far or out of sight. "
						+ (AuraConfig.BLOOD_TETHER_COOLDOWN_TICKS / 20) + "s cooldown."),
		CRIMSON_SACRIFICE("Crimson Sacrifice", true, () ->
				"Give " + fmt(AuraConfig.BLOOD_SACRIFICE_COST / 2f) + " hearts of your own blood: your next " + AuraConfig.BLOOD_SACRIFICE_HITS + " melee hits (within "
						+ fmt(AuraConfig.BLOOD_SACRIFICE_TICKS / 20f) + "s) deal " + fmt((float) AuraConfig.BLOOD_SACRIFICE_MULTIPLIER) + "x damage. Up to "
						+ AuraConfig.BLOOD_BAR_SACRIFICE_SPEND + " blood from your blood bar pays for it: with that much it costs only "
						+ fmt((float) (AuraConfig.BLOOD_SACRIFICE_COST * (1 - AuraConfig.BLOOD_SACRIFICE_MAX_REDUCTION)) / 2f) + " hearts. "
						+ (AuraConfig.BLOOD_SACRIFICE_COOLDOWN_TICKS / 20) + "s cooldown."),
		VOID_PULL("Void Pull", true, () ->
				"The void opens in your palm: every mob and player in front of you (up to " + Math.round(AuraConfig.VOID_PULL_RANGE) + " blocks) is dragged right up to you ("
						+ fmt(AuraConfig.VOID_PULL_DAMAGE) + " damage). " + (AuraConfig.VOID_PULL_COOLDOWN_TICKS / 20) + "s cooldown."),
		RIFT_STEP("Rift Step", true, () ->
				"Step through a tear in space up to " + Math.round(AuraConfig.VOID_RIFT_RANGE) + " blocks where you look. The rift stays open behind you for "
						+ fmt(AuraConfig.VOID_RIFT_TICKS / 20f) + "s and hurts whoever touches it (" + fmt(AuraConfig.VOID_RIFT_DAMAGE) + ", slowed). "
						+ (AuraConfig.VOID_RIFT_COOLDOWN_TICKS / 20) + "s cooldown."),
		NULL_ORB("Null Orb", true, () ->
				"A slow orb of nothing drifts where you look: " + fmt(AuraConfig.VOID_ORB_DAMAGE) + " damage to what it hits, and a player it hits deals "
						+ Math.round((1 - AuraConfig.VOID_ORB_WEAKEN_FACTOR) * 100) + "% less ability damage for "
						+ fmt(AuraConfig.VOID_ORB_NULL_TICKS / 20f) + "s (mobs are weakened). " + (AuraConfig.VOID_ORB_COOLDOWN_TICKS / 20) + "s cooldown."),
		CHIDORI("Chidori", true, () ->
				"Hold your key: lightning gathers in your hand, chirping like a thousand birds (you walk slower; full in "
						+ fmt(AuraConfig.CHIDORI_CHARGE_TICKS / 20f) + "s). Let go and you lunge where you look - no turning once you go - up to "
						+ fmt((float) AuraConfig.CHIDORI_MAX_DISTANCE) + " blocks, and run the first mob or player through: up to "
						+ fmt(AuraConfig.CHIDORI_MAX_DAMAGE) + " damage, paralyzed, and Charged twice for your Wrath of Zeus. Let go too early and it fizzles. "
						+ (AuraConfig.CHIDORI_COOLDOWN_TICKS / 20) + "s cooldown."),
		THUNDERBOLT("Thunderbolt of Zeus", true, () ->
				"Three throws per use. Press: you leap into the air and hang there, hurling a bolt of lightning at your crosshair (up to "
						+ Math.round(AuraConfig.THUNDERBOLT_RANGE) + " blocks): " + fmt(AuraConfig.THUNDERBOLT_DAMAGE) + " damage, arcing on to "
						+ AuraConfig.THUNDERBOLT_CHAIN_TARGETS + " more enemies nearby. Press again: a quick bolt (" + fmt(AuraConfig.THUNDERBOLT_QUICK_DAMAGE)
						+ "). Press a third time: Wrath of Zeus - a storm gathers where you aim and you call it down: real lightning, up to "
						+ fmt(AuraConfig.THUNDERBOLT_WRATH_DAMAGE) + " damage within " + fmt((float) AuraConfig.THUNDERBOLT_WRATH_RADIUS)
						+ " blocks, enemies thrown and paralyzed, and more bolts raining around it. Every bolt hit leaves its target Charged: Wrath deals "
						+ fmt(AuraConfig.THUNDERBOLT_OVERLOAD_DAMAGE) + " more per charge and paralyzes longer. You can't move while you hang in the air. Wait over "
						+ fmt(AuraConfig.THUNDERBOLT_COMBO_TICKS / 20f) + "s between throws and it ends. " + (AuraConfig.THUNDERBOLT_COOLDOWN_TICKS / 20) + "s cooldown."),
		VINE_HOOK("Vine Hook", true, () ->
				"Press your key and two roots burst from the ground and reach for your crosshair, up to " + Math.round(AuraConfig.VINE_HOOK_RANGE) + " blocks: they catch the first mob or player, "
						+ (AuraConfig.VINE_HOOK_DAMAGE > 0 ? "deal " + fmt(AuraConfig.VINE_HOOK_DAMAGE) + " damage and " : "")
						+ "drag them right to you - straight through any wall. "
						+ (AuraConfig.VINE_HOOK_ENTANGLE_LOCK_TICKS > 0 ? "After a catch, Entanglement needs " + fmt(AuraConfig.VINE_HOOK_ENTANGLE_LOCK_TICKS / 20f) + "s before it can be used. " : "")
						+ (AuraConfig.VINE_HOOK_COOLDOWN_TICKS / 20) + "s cooldown."),
		ENTANGLEMENT("Entanglement", true, () ->
				"A root trap. Press to tear root arms out of the ground where you look, up to " + Math.round(AuraConfig.ENTANGLE_RANGE)
						+ " blocks away (aimed at someone, under their feet). While they rise (" + fmt(AuraConfig.ENTANGLE_TRAP_ARM_TICKS / 20f)
						+ "s) it's only a warning; then they thrash about, waiting. Whoever stays in reach for " + fmt(AuraConfig.ENTANGLE_TRAP_STAY_TICKS / 20f)
						+ "s is seized by every arm, yanked into the middle and wound up in them - they can't move until they break free, by mashing "
						+ "W A S D or cutting the 3 green arms, whichever the roots pick. Every hit they take loosens the roots, and from hit number "
						+ AuraConfig.ENTANGLE_HIT_CHANCE_FROM + " on, each one has a " + Math.round(AuraConfig.ENTANGLE_HIT_FREE_CHANCE * 100) + "% chance to tear them free. If nobody is caught within " + (AuraConfig.ENTANGLE_TRAP_TICKS / 20)
						+ "s, the arms pump out a cloud of Poison " + roman(AuraConfig.ENTANGLE_POISON_AMPLIFIER + 1) + " before they sink. One trap at a time. "
						+ (AuraConfig.ENTANGLE_COOLDOWN_TICKS / 20) + "s cooldown."),
		VERDANT_VIPER("Verdant Viper", true, () ->
				"Press to send out a viper of roots that slithers toward your crosshair (up to " + Math.round(AuraConfig.VIPER_RANGE) + " blocks) and bites the first "
						+ "mob or player it reaches: " + fmt(AuraConfig.VIPER_DAMAGE) + " damage and Poison " + roman(AuraConfig.VIPER_POISON_AMPLIFIER + 1)
						+ " for " + (AuraConfig.VIPER_POISON_TICKS / 20) + "s. While it's out you can't move, eat or heal - but nothing can hurt you. "
						+ "Other players can kill it: then you're stunned (longer the sooner it died) and take " + fmt(AuraConfig.VIPER_KILL_DAMAGE / 2f)
						+ " hearts. Press again after " + (AuraConfig.VIPER_CANCEL_AFTER_TICKS / 20) + "s to call it back. "
						+ (AuraConfig.VIPER_COOLDOWN_TICKS / 20) + "s cooldown."),
		ICE_SPIKE("Ice Spike", true, () ->
				"Hold your Ice Spike key to form a spike of ice, let go to throw it: up to " + fmt(AuraConfig.ICE_SPIKE_DAMAGE_MAX)
						+ " damage, and it slows what it hits. Fully charged (" + fmt(AuraConfig.ICE_SPIKE_FULL_CHARGE_TICKS / 20f) + "s), it freezes them solid for "
						+ fmt(AuraConfig.ICE_SPIKE_FREEZE_TICKS / 20f) + "s"
						+ (AuraConfig.ICE_SPIKE_FREEZE_BREAK_ON_HIT ? ", or until they get hit - which breaks them free with a short burst of speed" : "")
						+ ". A hit gives you Speed " + roman(AuraConfig.ICE_SPIKE_HOLDER_SPEED_AMPLIFIER + 1)
						+ " to catch up. " + (AuraConfig.ICE_SPIKE_COOLDOWN_TICKS / 20) + "s cooldown."),
		SHOCKWAVE("Shockwave", true, () ->
				"Press your Shockwave key to blast enemies within " + (int) AuraConfig.SHOCKWAVE_RADIUS
						+ " blocks away. The closer they are, the harder it hits. " + (AuraConfig.SHOCKWAVE_COOLDOWN_TICKS / 20) + "s cooldown."),
		VANISH("Vanish", true, () ->
				"Press your Vanish key to turn completely invisible (armor too) with Speed " + roman(AuraConfig.VANISH_SPEED_AMPLIFIER + 1)
						+ " for " + (AuraConfig.VANISH_DURATION_TICKS / 20)
						+ "s. You leave a black trail on the floor. " + (AuraConfig.VANISH_COOLDOWN_TICKS / 20) + "s cooldown."),
		DASH("Dash", true, () ->
				"Press your Dash key to burst forward. " + (AuraConfig.DASH_COOLDOWN_TICKS / 20) + "s cooldown. "
						+ "Wind aura only: dash up and press it again while " + (int) AuraConfig.DASH_DIVE_MIN_HEIGHT + "+ blocks high to dive down: "
						+ "no fall damage, and a shockwave in front of you on landing: " + fmt(AuraConfig.DASH_DIVE_SHOCKWAVE_DAMAGE)
						+ " damage, more the higher you dove from (up to " + fmt(AuraConfig.DASH_DIVE_DAMAGE_MAX) + "). Dash then needs "
						+ (AuraConfig.DASH_DIVE_COOLDOWN_TICKS / 20) + "s to recharge. "
						+ (AuraConfig.WIND_LAUNCH_ENABLED ? "Wind aura only: hold the key to blast yourself high into the air and shove everything within "
								+ (int) AuraConfig.WIND_LAUNCH_RADIUS + " blocks away, on its own " + (AuraConfig.WIND_LAUNCH_COOLDOWN_TICKS / 20) + "s cooldown"
								+ (AuraConfig.WIND_LAUNCH_ALLOWS_DIVE ? " (tap Dash up there to dive back down)" : "") + ". " : "")
						+ "While gliding with an elytra it is a weak boost forward instead"
						+ (AuraConfig.WIND_LAUNCH_ENABLED ? " (Wind: hold it for a big one, " + (AuraConfig.WIND_LAUNCH_ELYTRA_COOLDOWN_TICKS / 20) + "s)" : "")
						+ ", on its own " + (AuraConfig.DASH_ELYTRA_COOLDOWN_TICKS / 20) + "s cooldown (separate from the ground Dash)."),
		DOUBLE_JUMP("Double Jump", true, () ->
				"Press jump again in mid-air to jump a second time. Once per landing, "
						+ (AuraConfig.DOUBLE_JUMP_COOLDOWN_TICKS / 20) + "s cooldown. "
						+ "While gliding with an elytra, pressing jump lifts you up a little instead, on its own "
						+ (AuraConfig.DOUBLE_JUMP_ELYTRA_COOLDOWN_TICKS / 20) + "s cooldown (separate from the ground jump)."),
		SUPER_WIND_CHARGE("Super Wind Charge", true, () ->
				"Press your Super Wind Charge key to fire a wind charge with "
						+ Math.round(AuraConfig.SUPER_WIND_CHARGE_POWER) + "x the power. No wind charges needed. "
						+ (AuraConfig.SUPER_WIND_CHARGE_COOLDOWN_TICKS / 20) + "s cooldown."
						+ (AuraConfig.AIR_BENDING_ENABLED ? " Air Bending: hold the key instead to gather a ball of wind in front of you. "
								+ "Swing it around to charge it (" + Math.round(AuraConfig.AIR_BENDING_READY_DEGREES) + "° to be ready, "
								+ Math.round(AuraConfig.AIR_BENDING_FULL_DEGREES) + "° for full power), then press again to fire it: where it hits, "
								+ "everything within " + (int) AuraConfig.AIR_BENDING_BLAST_RADIUS + " blocks is hurled far away and high up. "
								+ (AuraConfig.AIR_BENDING_COOLDOWN_TICKS / 20) + "s cooldown." : "")),
		HEALING_TIDE("Healing Tide", true, () ->
				"Press your Healing Tide key to give you and every friendly player (in the arena: your teammates) within " + (int) AuraConfig.HEALING_TIDE_RADIUS
						+ " blocks Regeneration " + roman(AuraConfig.HEALING_TIDE_AMPLIFIER + 1) + " for " + (AuraConfig.HEALING_TIDE_DURATION_TICKS / 20) + "s"
						+ (AuraConfig.HEALING_TIDE_CLEANSE ? " and wash away every negative effect" : "") + ". "
						+ (AuraConfig.HEALING_TIDE_RESISTANCE_DURATION_TICKS > 0 && AuraConfig.HEALING_TIDE_RESISTANCE_AMPLIFIER >= 0
								? "You also get Resistance " + roman(AuraConfig.HEALING_TIDE_RESISTANCE_AMPLIFIER + 1) + " for "
								+ (AuraConfig.HEALING_TIDE_RESISTANCE_DURATION_TICKS / 20) + "s. " : "")
						+ (AuraConfig.HEALING_TIDE_COOLDOWN_TICKS / 20) + "s cooldown."),
		ABYSSAL_BUBBLE("Abyssal Bubble", true, () ->
				"Hold your Abyssal Bubble key: a " + (int) AuraConfig.BUBBLE_RADIUS + "-block bubble follows you (you walk slower) and "
						+ "players and mobs inside run out of air and drown, and get slowly dragged toward you"
						+ (AuraConfig.BUBBLE_RESISTANCE_AMPLIFIER >= 0 ? ", while you have Resistance " + roman(AuraConfig.BUBBLE_RESISTANCE_AMPLIFIER + 1) : "")
						+ ". Your camera shakes harder the longer you hold it - "
						+ "keep your crosshair within " + Math.round(AuraConfig.BUBBLE_BREAK_DEGREES) + "° of where you started, or the bubble breaks. "
						+ "Up to " + (AuraConfig.BUBBLE_MAX_HOLD_TICKS / 20) + "s, " + (AuraConfig.BUBBLE_COOLDOWN_TICKS / 20) + "s cooldown after."),
		FIREBALL("Fireball", true, () ->
				"Press your Fireball key to shoot a fireball that deals " + fmt(AuraConfig.FIREBALL_DAMAGE)
						+ " damage, sets its target ablaze and starts a few fires where it hits. "
						+ (AuraConfig.FIREBALL_COOLDOWN_TICKS / 20) + "s cooldown."),
		HEAT_WAVE("Heat Wave", true, () ->
				"Press your Heat Wave key to set everything within " + (int) AuraConfig.HEAT_WAVE_RADIUS
						+ " blocks on fire and blast it back. Fires break out where the wave ends, and under everyone it hit. "
							+ "Use it while holding a fully charged Fire Bending flame for the Inferno Slam: a far bigger blast, "
							+ Math.round(AuraConfig.INFERNO_SLAM_BURN_SECONDS) + "s of burning. " + (AuraConfig.HEAT_WAVE_COOLDOWN_TICKS / 20) + "s cooldown."),
		FIRE_BENDING("Fire Bending", true, () ->
				"Press your Fire Bending key to hold a ball of fire " + AuraAbilities.fmt((float) AuraConfig.FIRE_BENDING_HOLD_DISTANCE) + " blocks in front of you"
						+ (AuraConfig.FIRE_BENDING_CONTACT_CONSUMES ? " - it bursts on the first thing it touches. " : " - it burns whatever it touches. ")
						+ "Swing it around to charge it (" + Math.round(AuraConfig.FIRE_BENDING_READY_DEGREES) + "° to be ready, "
						+ Math.round(AuraConfig.FIRE_BENDING_FULL_DEGREES) + "° for full power)"
						+ (AuraConfig.FIRE_BENDING_FULL_SIDE ? " - fully charged, you hold it at your side so you can aim" : "")
						+ ", then press again to fire it at your crosshair, up to "
						+ Math.round(AuraConfig.FIRE_BENDING_RANGE) + " blocks: up to " + fmt(AuraConfig.FIRE_BENDING_DAMAGE_CLOSE)
						+ " damage up close, less the farther it flies. Fully charged, it shows you every mob and player in front of you, "
						+ "even through up to " + AuraConfig.FIRE_BENDING_HIGHLIGHT_MAX_WALL_BLOCKS + " blocks of wall. "
						+ (AuraConfig.FIRE_BENDING_COOLDOWN_TICKS / 20) + "s cooldown."),
		// ---- handheld weapons' abilities (ability/Handhelds): right-click with the weapon ----
		MAELSTROM("Maelstrom", true, () ->
				"Slam the Leviathan's Anchor down: kraken tentacles burst out of the ground within " + Math.round(AuraConfig.MAELSTROM_RADIUS)
						+ " blocks and drag every enemy into a whirlpool around you, slowed, for " + fmt(AuraConfig.MAELSTROM_PULL_TICKS / 20f)
						+ "s. Then a giant tentacle slams down on the middle: " + fmt(AuraConfig.MAELSTROM_DAMAGE) + " damage. "
						+ (AuraConfig.MAELSTROM_COOLDOWN_TICKS / 20) + "s cooldown."),
		SUNFALL("Sunfall", true, () ->
				"Point the Phoenix Fangs at a spot up to " + Math.round(AuraConfig.SUNFALL_RANGE) + " blocks away: the sky above it burns red, and "
						+ fmt(AuraConfig.SUNFALL_DELAY_TICKS / 20f) + "s later a meteor crashes down - up to " + fmt(AuraConfig.SUNFALL_DAMAGE)
						+ " damage within " + Math.round(AuraConfig.SUNFALL_RADIUS) + " blocks, everyone thrown and set ablaze, and a crater of lava and fire that burns for "
						+ fmt(AuraConfig.SUNFALL_CRATER_TICKS / 20f) + "s. " + (AuraConfig.SUNFALL_COOLDOWN_TICKS / 20) + "s cooldown."),
		EYE_OF_THE_STORM("Eye of the Storm", true, () ->
				"Hurl the Stormcaller Glaive: it becomes a tornado that sweeps ahead of you for " + fmt(AuraConfig.STORM_EYE_TICKS / 20f)
						+ "s, sucking in every enemy within " + Math.round(AuraConfig.STORM_EYE_PULL_RADIUS) + " blocks. Then it bursts - "
						+ fmt(AuraConfig.STORM_EYE_BLAST_DAMAGE) + " damage, everyone hurled far away - and the glaive flies back to you. "
						+ (AuraConfig.STORM_EYE_COOLDOWN_TICKS / 20) + "s cooldown."),
		UMBRAL_AMBUSH("Umbral Ambush", true, () ->
				"Become a shadow: you appear behind the nearest enemy within " + Math.round(AuraConfig.UMBRAL_RANGE) + " blocks, invisible for "
						+ fmt(AuraConfig.UMBRAL_INVIS_TICKS / 20f) + "s. A shadow clone stays where you stood and attacks enemies near it ("
						+ fmt(AuraConfig.UMBRAL_CLONE_DAMAGE) + " a hit, " + fmt(AuraConfig.UMBRAL_CLONE_TICKS / 20f) + "s), and your next hit deals "
						+ fmt(AuraConfig.UMBRAL_BONUS_DAMAGE) + " bonus damage. " + (AuraConfig.UMBRAL_COOLDOWN_TICKS / 20) + "s cooldown."),
		THORN_SENTINEL("Thorn Sentinel", true, () ->
				"Sneak and right-click with the World Tree Bow to shoot a seed: where it lands a thorn tree grows and for "
						+ fmt(AuraConfig.THORN_SENTINEL_TICKS / 20f) + "s shoots thorns at enemies within " + Math.round(AuraConfig.THORN_SENTINEL_REACH)
						+ " blocks (" + fmt(AuraConfig.THORN_SENTINEL_SHOT_DAMAGE) + " damage"
						+ (AuraConfig.THORN_SENTINEL_POISON_AMPLIFIER >= 0 ? " and a little poison" : "") + " each). "
						+ (AuraConfig.THORN_SENTINEL_COOLDOWN_TICKS / 20) + "s cooldown."),
		WINTERS_GATE("Winter's Gate", true, () ->
				"Raise a wall of spiked ice in front of you (" + AuraConfig.WINTERS_GATE_WIDTH + " wide, " + AuraConfig.WINTERS_GATE_HEIGHT
						+ " high): it stops projectiles, and whoever touches it freezes solid. After " + fmt(AuraConfig.WINTERS_GATE_TICKS / 20f)
						+ "s it shatters and the shards fly everywhere: " + fmt(AuraConfig.WINTERS_GATE_SHARD_DAMAGE) + " damage within "
						+ Math.round(AuraConfig.WINTERS_GATE_SHARD_RADIUS) + " blocks. " + (AuraConfig.WINTERS_GATE_COOLDOWN_TICKS / 20) + "s cooldown."),
		CHAIN_STRIKE("Chain Strike", true, () ->
				"Become pure lightning: you flash from enemy to enemy, up to " + AuraConfig.CHAIN_STRIKE_TARGETS + " of them ("
						+ fmt(AuraConfig.CHAIN_STRIKE_DAMAGE) + " damage each), starting with the one you aim at. On the last one a giant bolt strikes: "
						+ fmt(AuraConfig.CHAIN_STRIKE_FINAL_DAMAGE) + " more, and everyone near it paralyzed. "
						+ (AuraConfig.CHAIN_STRIKE_COOLDOWN_TICKS / 20) + "s cooldown."),
		// ---- Ultimates (ability/Ultimates): one per aura, unlocked by its Awakening, on the Ultimate key ----
		ECLIPSE("Eclipse", true, () ->
				"Darkness falls on every enemy player within " + Math.round(AuraConfig.ULT_ECLIPSE_RANGE) + " blocks. You vanish and blink behind up to "
						+ AuraConfig.ULT_ECLIPSE_TARGETS + " enemies in a row, striking each for " + fmt(AuraConfig.ULT_ECLIPSE_DAMAGE) + ". "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		TIDAL_ASCENSION("Tidal Ascension", true, () ->
				"A column of water carries you high up - then you crash down and a ring wave rolls out " + Math.round(AuraConfig.ULT_TIDAL_RADIUS)
						+ " blocks: " + fmt(AuraConfig.ULT_TIDAL_DAMAGE) + " damage, everyone swept away, and you heal " + fmt(AuraConfig.ULT_TIDAL_HEAL / 2f)
						+ " hearts. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		PHOENIX("Phoenix", true, () ->
				"Wreathed in flame you fly where you look for " + fmt(AuraConfig.ULT_PHOENIX_TICKS / 20f) + "s, burning whoever you pass ("
						+ fmt(AuraConfig.ULT_PHOENIX_TOUCH_DAMAGE) + "), then dive down in a blast: up to " + fmt(AuraConfig.ULT_PHOENIX_BLAST_DAMAGE)
						+ " damage within " + Math.round(AuraConfig.ULT_PHOENIX_BLAST_RADIUS) + " blocks. Sneak to dive early. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		TEMPEST("Tempest", true, () ->
				"You rise into the eye of a tornado for " + fmt(AuraConfig.ULT_TEMPEST_TICKS / 20f) + "s: it follows you, sucks in every enemy within "
						+ Math.round(AuraConfig.ULT_TEMPEST_RADIUS) + " blocks and whirls them round, then flings them all away ("
						+ fmt(AuraConfig.ULT_TEMPEST_FLING_DAMAGE) + "). " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		PERMAFROST("Permafrost", true, () ->
				"A freezing field spreads " + Math.round(AuraConfig.ULT_PERMAFROST_RADIUS) + " blocks around you: ice spikes erupt and every enemy freezes solid for "
						+ fmt(AuraConfig.ULT_PERMAFROST_FREEZE_TICKS / 20f) + "s - then it all shatters: " + fmt(AuraConfig.ULT_PERMAFROST_SHATTER_DAMAGE)
						+ " damage. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		OVERGROWTH("Overgrowth", true, () ->
				"A great tree bursts up behind you for " + fmt(AuraConfig.ULT_OVERGROWTH_TICKS / 20f) + "s: its roots hold every enemy within "
						+ Math.round(AuraConfig.ULT_OVERGROWTH_RADIUS) + " blocks for " + fmt(AuraConfig.ULT_OVERGROWTH_ROOT_TICKS / 20f)
						+ "s (thorns hurt them), and its petals heal you near it. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		JUDGEMENT("Judgement", true, () ->
				"You rise into the air and call down " + AuraConfig.ULT_JUDGEMENT_BOLTS + " lightning bolts on enemies within "
						+ Math.round(AuraConfig.ULT_JUDGEMENT_RANGE) + " blocks (" + fmt(AuraConfig.ULT_JUDGEMENT_BOLT_DAMAGE) + " each), then one giant bolt where you aim: "
						+ fmt(AuraConfig.ULT_JUDGEMENT_FINAL_DAMAGE) + " damage within " + Math.round(AuraConfig.ULT_JUDGEMENT_FINAL_RADIUS) + " blocks. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		TECTONIC_RIFT("Tectonic Rift", true, () ->
				"You stamp and the ground splits open ahead of you, " + Math.round(AuraConfig.EARTH_RIFT_LENGTH) + " blocks along where you look: jagged pillars erupt "
						+ "all along the crack and launch everyone on it (" + fmt(AuraConfig.EARTH_RIFT_DAMAGE) + " damage), then crumble away. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		SUNBURST("Sunburst", true, () ->
				"A small sun rises over you and burns for " + fmt(AuraConfig.LIGHT_SUN_TICKS / 20f) + "s: it spears lances of light at the enemies within "
						+ Math.round(AuraConfig.LIGHT_SUN_RANGE) + " blocks (" + fmt(AuraConfig.LIGHT_SUN_LANCE_DAMAGE) + " each) and warms every player near it back to health - "
						+ "then it bursts: " + fmt(AuraConfig.LIGHT_SUN_BURST_DAMAGE) + " damage and blindness all around. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		BLOOD_MOON("Blood Moon", true, () ->
				"Needs " + AuraConfig.BLOOD_BAR_MOON_COST + " blood in your blood bar (of " + AuraConfig.BLOOD_BAR_MAX + "): every second your bleeding cuts fill it - "
						+ AuraConfig.BLOOD_BAR_PLAYER + " on players, " + AuraConfig.BLOOD_BAR_MONSTER + " on monsters, " + AuraConfig.BLOOD_BAR_MOB
						+ " on animals; dying empties it. The sky turns red for everyone near you for " + fmt(AuraConfig.BLOOD_MOON_TICKS / 20f) + "s: every hit you land heals you "
						+ Math.round(AuraConfig.BLOOD_MOON_LIFESTEAL * 100) + "% of its damage, and every enemy within " + Math.round(AuraConfig.BLOOD_MOON_RADIUS)
						+ " blocks bleeds. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		SINGULARITY("Singularity", true, () ->
				"A black hole opens where you aim: for " + fmt(AuraConfig.VOID_HOLE_TICKS / 20f) + "s it drags in every enemy within " + Math.round(AuraConfig.VOID_HOLE_RADIUS)
						+ " blocks and grinds them near its heart - then it collapses: " + fmt(AuraConfig.VOID_HOLE_BLAST_DAMAGE) + " damage and everyone flung away. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Mage (5.62.0, ability/Mage): no cooldowns, every cast spends mana; Focus is the aura's passive ----
		FOCUS("Focus", false, () ->
				"Arcane casts cost mana instead of cooldowns. Your pool starts at " + AuraConfig.MAGE_MANA_BASE + " and grows by "
						+ AuraConfig.MAGE_MANA_PER_LEVEL + " with every mana level (up to level " + AuraConfig.MAGE_LEVEL_MAX + "): hits and kills with your spells, "
						+ "spending mana and focusing train it. Mana flows back " + fmt((float) AuraConfig.MAGE_REGEN_PER_SECOND) + " a second, "
						+ fmt(AuraConfig.MAGE_REGEN_DELAY_TICKS / 20f) + "s after your last spell. Sneak to focus: mana flows back "
						+ fmt((float) AuraConfig.MAGE_FOCUS_REGEN_FACTOR) + "x as fast, only " + fmt(AuraConfig.MAGE_FOCUS_DELAY_TICKS / 20f) + "s after your last spell. Mobs killed near you may leave a mana wisp: "
						+ "walk close and it flies into you (" + fmt((float) AuraConfig.MAGE_WISP_MANA) + " mana)."),
		ARCANE_BOLT("Arcane Bolt", false, () ->
				"Right-click with your Apprentice Staff: a quick shock that locks onto what you look at, up to "
						+ Math.round(AuraConfig.MAGE_BOLT_RANGE) + " blocks (" + fmt(AuraConfig.MAGE_BOLT_DAMAGE) + " damage, "
						+ fmt((float) AuraConfig.MAGE_BOLT_COST) + " mana). Hold it to charge the bolt (mana drains while you hold): on a lone target it hits for "
						+ fmt((float) (AuraConfig.MAGE_BOLT_CHARGED_DAMAGE * AuraConfig.MAGE_BOLT_LONE_FACTOR)) + "; with others within "
						+ fmt((float) AuraConfig.MAGE_BOLT_CHAIN_RADIUS) + " blocks it chains to up to " + AuraConfig.MAGE_BOLT_CHAIN_TARGETS
						+ " of them and " + fmt(AuraConfig.MAGE_BOLT_CHARGED_DAMAGE) + " damage is split evenly."),
		ARCANE_BARRIER("Arcane Barrier", true, () ->
				"Runes close around you: a shield of " + fmt(AuraConfig.MAGE_BARRIER_ABSORB / 2f) + " hearts for "
						+ fmt(AuraConfig.MAGE_BARRIER_TICKS / 20f) + "s, or until it breaks. " + fmt((float) AuraConfig.MAGE_BARRIER_COST)
						+ " mana. Needs your Apprentice Staff in either hand."),
		ARCANE_ORB("Arcane Orb", true, () ->
				"Hold your Arcane Orb key: you raise your wand and an orb forms over its crystal, drawing motes of light into itself and growing "
						+ "for up to " + fmt(AuraConfig.MAGE_ORB_MAX_HOLD_TICKS / 20f) + "s (mana drains while it grows). Let go to fire it where you point: "
						+ fmt(AuraConfig.MAGE_ORB_MIN_DAMAGE) + " to " + fmt(AuraConfig.MAGE_ORB_MAX_DAMAGE) + " damage in a burst of "
						+ fmt((float) AuraConfig.MAGE_ORB_MIN_RADIUS) + " to " + fmt((float) AuraConfig.MAGE_ORB_MAX_RADIUS) + " blocks. "
						+ fmt((float) AuraConfig.MAGE_ORB_COST) + " mana to start. Needs your Apprentice Staff in either hand."),
		ARCANE_RAY("Arcane Ray", true, () ->
				"Press your Arcane Ray key: a beam of light falls from the sky onto what you aim at, up to " + Math.round(AuraConfig.MAGE_RAY_RANGE)
						+ " blocks (" + fmt(AuraConfig.MAGE_RAY_DAMAGE) + " damage, " + fmt((float) AuraConfig.MAGE_RAY_COST) + " mana). Hold it: a ritual circle "
						+ "marks the spot on the ground and grows (mana drains while you hold), then let go: a far bigger beam hits everything inside it, up to "
						+ fmt(AuraConfig.MAGE_RAY_CHARGED_DAMAGE) + " damage in " + fmt((float) AuraConfig.MAGE_RAY_RADIUS_MAX) + " blocks. Needs your Apprentice Staff in either hand."),
		LAST_PRISM("Last Prism", true, () ->
				"Hold your Ultimate key: you put the wand away and raise the Last Prism. Six rainbow beams fan out and spiral inward, "
						+ "merging over " + fmt(AuraConfig.MAGE_PRISM_CONVERGE_TICKS / 20f) + "s into one thick beam that hits "
						+ fmt((float) AuraConfig.MAGE_PRISM_FULL_FACTOR) + "x as hard. Every beam hits " + fmt(AuraConfig.MAGE_PRISM_DAMAGE)
						+ " " + fmt(20f / Math.max(1, AuraConfig.MAGE_PRISM_HIT_TICKS)) + " times a second. Your aim turns slowly while you channel, and the mana it eats "
						+ "rises as the beams close in; it ends when you let go or run dry. No cooldown."),
		// ---- Mage · Healer branch (5.72.0, ability/Healer): heals, cleanses and links, all for mana ----
		MENDING_BOLT("Mending Bolt", false, () ->
				"Right-click with your Apprentice Staff: a green-gold wisp locks onto what you look at. A friend heals "
						+ fmt(AuraConfig.MAGE_HEALER_BOLT_HEAL) + ", an enemy takes " + fmt(AuraConfig.MAGE_HEALER_BOLT_DAMAGE) + " (undead "
						+ fmt((float) AuraConfig.MAGE_HEALER_UNDEAD_FACTOR) + "x). Hold to charge one big heal: " + fmt(AuraConfig.MAGE_HEALER_BOLT_CHARGED_HEAL)
						+ " on the target and " + fmt(AuraConfig.MAGE_HEALER_BOLT_SPLASH_HEAL) + " to friends around it. Look at your feet to heal yourself (half as much). "
						+ fmt((float) AuraConfig.MAGE_HEALER_BOLT_COST) + " mana."),
		PURIFY("Purify", true, () ->
				"A green-gold wind bursts out " + fmt((float) AuraConfig.MAGE_HEALER_PURIFY_RADIUS) + " blocks around you: friends inside (you too) lose poison, wither, "
						+ "slowness, weakness, blindness, darkness, hunger, nausea and fire, and regenerate a little. Frozen, stunned or nulled friends are freed "
						+ "(a moment of Slowness or Weakness after); someone in roots gets help breaking out. Hold to widen it up to "
						+ fmt((float) AuraConfig.MAGE_HEALER_PURIFY_RADIUS_MAX) + " blocks and add Resistance. " + fmt((float) AuraConfig.MAGE_HEALER_PURIFY_COST) + " mana."),
		SPIRIT_TETHER("Spirit Tether", true, () ->
				"A chain of light runes links you to the friend you look at for " + fmt(AuraConfig.MAGE_HEALER_TETHER_TICKS / 20f) + "s: you share the damage "
						+ Math.round(AuraConfig.MAGE_HEALER_TETHER_SHARE * 100) + "/" + Math.round((1 - AuraConfig.MAGE_HEALER_TETHER_SHARE) * 100) + ", every heal either of you gets heals the other "
						+ Math.round(AuraConfig.MAGE_HEALER_TETHER_MIRROR * 100) + "% too, their hits give you mana, and once, when they drop low, they are pulled to you. "
						+ "Hold and sweep to link up to " + AuraConfig.MAGE_HEALER_TETHER_MAX_LINKS + " friends (each extra link is a little weaker, no rescue pull). Press again to cut it. "
						+ fmt((float) AuraConfig.MAGE_HEALER_TETHER_COST) + " mana."),
		BLOOM_ORB("Bloom Orb", true, () ->
				"Hold your Bloom Orb key: a soft golden sphere grows over your staff (mana drains while it grows). Let go to throw it: it bursts into a heal of "
						+ fmt(AuraConfig.MAGE_HEALER_BLOOM_MIN_HEAL) + " to " + fmt(AuraConfig.MAGE_HEALER_BLOOM_MAX_HEAL) + " for friends within "
						+ fmt((float) AuraConfig.MAGE_HEALER_BLOOM_MIN_RADIUS) + " to " + fmt((float) AuraConfig.MAGE_HEALER_BLOOM_MAX_RADIUS) + " blocks and stings enemies. "
						+ "Fully grown, it leaves " + AuraConfig.MAGE_HEALER_BLOOM_SEEDS + " seeds of life that heal the most hurt friends nearby. Look at your feet to drop it right there. "
						+ fmt((float) AuraConfig.MAGE_HEALER_BLOOM_COST) + " mana to start."),
		SANCTUM("Sanctum", true, () ->
				"Press your Ultimate key: a rune ring and pillars of light raise a dome " + fmt((float) AuraConfig.MAGE_HEALER_SANCTUM_RADIUS) + " blocks wide around where you stand, for "
						+ fmt(AuraConfig.MAGE_HEALER_SANCTUM_TICKS / 20f) + "s. Friends inside heal " + fmt(AuraConfig.MAGE_HEALER_SANCTUM_HEAL_PER_SECOND / 2f) + " hearts a second and take "
						+ Math.round(AuraConfig.MAGE_HEALER_SANCTUM_DAMAGE_REDUCTION * 100) + "% less damage; arrows and fireballs from outside fizzle on it; undead inside burn. "
						+ fmt((float) AuraConfig.MAGE_HEALER_SANCTUM_COST) + " mana, then the Ultimate cooldown (" + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		OVERFLOW("Overflow", false, () ->
				"Healing past full health is not lost: it becomes absorption hearts (up to " + fmt(AuraConfig.MAGE_HEALER_OVERFLOW_MAX_ABSORB / 2f)
						+ "), which fade after " + fmt(AuraConfig.MAGE_HEALER_OVERFLOW_FADE_TICKS / 20f) + "s. Healing others trains your mana."),
		// ---- Mage · Chronomancer branch (5.78.0, ability/Chronomancer + TimeScale): time control, all mana ----
		CHRONO_BOLT("Chrono Bolt", false, () ->
				"Right-click with your Apprentice Staff: a brass-gold bolt locks onto what you look at, deals " + fmt(AuraConfig.MAGE_CHRONO_BOLT_DAMAGE)
						+ " damage and slows it to " + Math.round(AuraConfig.MAGE_CHRONO_BOLT_SCALE * 100) + "% speed for " + fmt(AuraConfig.MAGE_CHRONO_BOLT_SLOW_TICKS / 20f)
						+ "s. Hold to charge Stasis: " + fmt(AuraConfig.MAGE_CHRONO_STASIS_DAMAGE) + " damage and the target stops in time for "
						+ fmt(AuraConfig.MAGE_CHRONO_STASIS_TICKS / 20f) + "s (players and bosses only slow down a lot). " + fmt((float) AuraConfig.MAGE_CHRONO_BOLT_COST) + " mana."),
		TIME_SKIP("Time Skip", true, () ->
				"Press your Time Skip key: for " + fmt(AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS / 20f) + "s "
						+ (AuraConfig.MAGE_CHRONO_SKIP_SPEED == 0 && AuraConfig.MAGE_CHRONO_SKIP_ATTACK_SPEED == 0 ? "you move at your normal speed"
								: "you run " + Math.round(AuraConfig.MAGE_CHRONO_SKIP_SPEED * 100) + "% faster and swing " + Math.round(AuraConfig.MAGE_CHRONO_SKIP_ATTACK_SPEED * 100) + "% faster")
						+ ", while enemies and their arrows within "
						+ Math.round(AuraConfig.MAGE_CHRONO_SKIP_RADIUS) + " blocks crawl: mobs at " + Math.round(AuraConfig.MAGE_CHRONO_SKIP_MOB_SCALE * 100)
						+ "% speed, players at " + Math.round(Math.max(AuraConfig.MAGE_CHRONO_SKIP_PLAYER_SCALE, AuraConfig.MAGE_CHRONO_PLAYER_MIN_SCALE) * 100) + "%. Mobs in it are confused: "
						+ Math.round(AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE * 100) + "% of their hits miss and their arrows fly off target (players are never confused). Hold it to stay in it, up to " + fmt(AuraConfig.MAGE_CHRONO_SKIP_MAX_TICKS / 20f) + "s (mana drains). The price: spells cost "
						+ fmt((float) AuraConfig.MAGE_CHRONO_SKIP_SPELL_COST_FACTOR) + "x mana meanwhile (weapon swings are free), only one crit every "
						+ fmt(AuraConfig.MAGE_CHRONO_SKIP_CRIT_TICKS / 20f) + "s, you are slowed after it, and strain builds up: from " + Math.round(AuraConfig.MAGE_CHRONO_STRAIN_HURT_AT * 100) + "% on, every second in a Time Skip costs "
						+ fmt(AuraConfig.MAGE_CHRONO_STRAIN_DAMAGE_PER_SECOND / 2f) + " hearts, and it can kill you. " + fmt((float) AuraConfig.MAGE_CHRONO_SKIP_COST) + " mana to start."),
		DELAY("Delay", true, () ->
				"Tap your Delay key: for " + fmt(AuraConfig.MAGE_CHRONO_DELAY_WINDOW_TICKS / 20f) + "s every hit you take is held back and lands "
						+ fmt(AuraConfig.MAGE_CHRONO_DELAY_TICKS / 20f) + "s later (" + fmt((float) AuraConfig.MAGE_CHRONO_DELAY_COST) + " mana). Hold it to Rewind: you walk back "
						+ "along your own path, up to " + fmt(AuraConfig.MAGE_CHRONO_REWIND_TICKS / 20f) + "s of it, until you let go, and your health goes back up toward what it was there "
						+ "(up to " + fmt(AuraConfig.MAGE_CHRONO_REWIND_HEAL_MAX / 2f) + " hearts, never down; held-back hits still land). " + fmt((float) AuraConfig.MAGE_CHRONO_REWIND_COST) + " mana, then it drains. Needs your Apprentice Staff in either hand."),
		TEMPO_FIELD("Tempo Field", true, () ->
				"Tap your Tempo Field key: a bubble of slow time " + fmt((float) AuraConfig.MAGE_CHRONO_BUBBLE_RADIUS) + " blocks wide opens where you aim for "
						+ fmt(AuraConfig.MAGE_CHRONO_BUBBLE_TICKS / 20f) + "s; enemies and projectiles inside crawl at " + Math.round(AuraConfig.MAGE_CHRONO_BUBBLE_SCALE * 100)
						+ "% speed (" + fmt((float) AuraConfig.MAGE_CHRONO_BUBBLE_COST) + " mana). Hold and let go for a Haste field at your feet for "
						+ fmt(AuraConfig.MAGE_CHRONO_HASTE_TICKS / 20f) + "s: friends inside run " + Math.round(AuraConfig.MAGE_CHRONO_HASTE_SPEED * 100) + "% faster, their cooldowns tick "
						+ Math.round(AuraConfig.MAGE_CHRONO_HASTE_COOLDOWN_FACTOR * 100) + "% faster (not Ultimates) and Arcane auras refill mana faster ("
						+ fmt((float) AuraConfig.MAGE_CHRONO_HASTE_COST) + " mana). Needs your Apprentice Staff in either hand."),
		STOPPED_CLOCK("Stopped Clock", true, () ->
				"Press your Ultimate key: you wind the clock for " + fmt(AuraConfig.MAGE_CHRONO_CLOCK_WINDUP_TICKS / 20f) + "s, then time stops for every enemy within "
						+ Math.round(AuraConfig.MAGE_CHRONO_CLOCK_RADIUS) + " blocks for "
						+ fmt(AuraConfig.MAGE_CHRONO_CLOCK_TICKS / 20f) + "s. Your hits on them are kept (up to " + fmt(AuraConfig.MAGE_CHRONO_CLOCK_STORE_CAP)
						+ " each) and all land at once when time runs again. Bosses and players only slow down. " + fmt((float) AuraConfig.MAGE_CHRONO_CLOCK_COST)
						+ " mana, then the Ultimate cooldown (" + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		DILATION("Dilation", false, () ->
				"Time bends around what you already slowed: a Chrono Bolt or Stasis on a slowed target gives " + Math.round(AuraConfig.MAGE_CHRONO_DILATION_REFUND * 100)
						+ "% of its mana back."),
		// ---- Mage · Warden branch (5.79.0, ability/Warden): the tank, a rune-chain whip, all mana ----
		RUNE_WHIP("Rune Whip", false, () ->
				"Right-click with your rune whip: a chain lashes out up to " + fmt((float) AuraConfig.MAGE_WARDEN_WHIP_RANGE) + " blocks, deals "
						+ fmt(AuraConfig.MAGE_WARDEN_WHIP_DAMAGE) + " damage and shackles the target for " + fmt(AuraConfig.MAGE_WARDEN_SHACKLE_TICKS / 20f)
						+ "s: it can't get further than " + fmt((float) AuraConfig.MAGE_WARDEN_SHACKLE_LEASH) + " blocks from you, and mobs go for you. Hold to Drag: "
						+ fmt(AuraConfig.MAGE_WARDEN_DRAG_DAMAGE) + " damage and the target is yanked to your feet (bosses are only taunted). "
						+ fmt((float) AuraConfig.MAGE_WARDEN_WHIP_COST) + " mana."),
		WAR_CRY("War Cry", true, () ->
				"Tap your War Cry key: a roar that makes every mob within " + Math.round(AuraConfig.MAGE_WARDEN_CRY_RADIUS) + " blocks go for you for "
						+ fmt(AuraConfig.MAGE_WARDEN_CRY_TAUNT_TICKS / 20f) + "s (" + fmt((float) AuraConfig.MAGE_WARDEN_CRY_COST) + " mana). Hold it to keep roaring, up to "
						+ fmt(AuraConfig.MAGE_WARDEN_CRY_MAX_TICKS / 20f) + "s (mana drains): friends within " + Math.round(AuraConfig.MAGE_WARDEN_CRY_ALLY_RADIUS)
						+ " blocks get Resistance " + roman(Math.max(1, AuraConfig.MAGE_WARDEN_CRY_RESIST_LEVEL)) + " while you do."),
		RUNE_WALL("Rune Wall", true, () ->
				"Tap your Rune Wall key: a wall of rune plates " + AuraConfig.MAGE_WARDEN_WALL_WIDTH + " wide rises where you aim for "
						+ fmt(AuraConfig.MAGE_WARDEN_WALL_TICKS / 20f) + "s; shots die in it and enemies can't pass (" + fmt((float) AuraConfig.MAGE_WARDEN_WALL_COST)
						+ " mana, needs your whip). Hold it for Slateskin: your skin turns to slate, up to " + fmt(AuraConfig.MAGE_WARDEN_SLATE_MAX_TICKS / 20f)
						+ "s. Nothing can hurt you, mobs near go for you, but you are " + Math.round(AuraConfig.MAGE_WARDEN_SLATE_SLOW * 100)
						+ "% slower, can't sprint and can't cast. When it ends the slate cracks off and hits everyone near, harder the more it soaked. "
						+ fmt((float) AuraConfig.MAGE_WARDEN_SLATE_COST) + " mana, then a drain that grows."),
		RUNE_BOULDER("Rune Boulder", true, () ->
				"Tap your Rune Boulder key: a rune-carved boulder flies where you aim, deals " + fmt(AuraConfig.MAGE_WARDEN_BOULDER_DAMAGE)
						+ " damage and staggers: " + fmt(AuraConfig.MAGE_WARDEN_STAGGER_TICKS / 20f) + "s of no attacks, no bow and no held spell, then a short slow; a hit player's head swims ("
						+ fmt((float) AuraConfig.MAGE_WARDEN_BOULDER_COST) + " mana). Hold and let go to slam the ground: enemies within "
						+ fmt((float) AuraConfig.MAGE_WARDEN_SLAM_RADIUS) + " blocks take " + fmt(AuraConfig.MAGE_WARDEN_SLAM_DAMAGE) + " damage, are pushed back and slowed ("
						+ fmt((float) AuraConfig.MAGE_WARDEN_SLAM_COST) + " mana). Needs your whip."),
		AEGIS("Aegis", true, () ->
				"Press your Ultimate key: for " + fmt(AuraConfig.MAGE_WARDEN_AEGIS_TICKS / 20f) + "s every hit on a friend within "
						+ Math.round(AuraConfig.MAGE_WARDEN_AEGIS_RADIUS) + " blocks comes to you instead, at " + Math.round(AuraConfig.MAGE_WARDEN_AEGIS_SHARE * 100)
						+ "% of its size (it can kill you). When it ends, a shockwave deals " + Math.round(AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_FACTOR * 100)
						+ "% of all you took for them (up to " + fmt(AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_CAP) + "). " + fmt((float) AuraConfig.MAGE_WARDEN_AEGIS_COST)
						+ " mana, then the Ultimate cooldown (" + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		STONE_TITHE("Stone Tithe", false, () ->
				"Damage you block pays you: Slateskin, Aegis and shots stopped by your Rune Wall give " + fmt((float) AuraConfig.MAGE_WARDEN_TITHE_MANA_PER_DAMAGE)
						+ " mana per point, up to " + fmt((float) AuraConfig.MAGE_WARDEN_TITHE_CAP_PER_SECOND) + " a second."),
		// ---- Mage · Black Mage branch (5.81.0, ability/BlackMage): forbidden magic, every spell feeds Corruption ----
		HEX_BOLT("Hex Bolt", false, () ->
				"Right-click with your staff: a hex bolt up to " + fmt((float) AuraConfig.MAGE_BLACK_HEX_RANGE) + " blocks deals " + fmt(AuraConfig.MAGE_BLACK_HEX_DAMAGE)
						+ " damage, and the target can't heal for " + fmt(AuraConfig.MAGE_BLACK_HEX_PLAYER_TICKS / 20f) + "s (mobs " + fmt(AuraConfig.MAGE_BLACK_HEX_MOB_TICKS / 20f)
						+ "s). Hold for Drain Life: a beam that takes " + fmt(AuraConfig.MAGE_BLACK_DRAIN_DAMAGE) + " health every " + fmt(AuraConfig.MAGE_BLACK_DRAIN_PULSE_TICKS / 20f)
						+ "s and gives it to you, mana draining while you hold. " + fmt((float) AuraConfig.MAGE_BLACK_HEX_COST) + " mana."),
		NO_CLIP("No-clip", true, () ->
				"Tap your No-clip key: you phase through the wall in front of you (up to " + AuraConfig.MAGE_BLACK_PHASE_DEPTH + " blocks thick) to the free spot behind it ("
						+ fmt((float) AuraConfig.MAGE_BLACK_PHASE_COST) + " mana). Hold it to Ghost: no collision and slow flight for up to "
						+ fmt(AuraConfig.MAGE_BLACK_GHOST_MAX_TICKS / 20f) + "s, no attacks or spells, mana draining faster and faster. If it ends inside a wall you are pushed out. Bedrock and barriers stop you."),
		CHEAT_DEATH("Cheat Death", true, () ->
				"Tap your Cheat Death key: for " + fmt(AuraConfig.MAGE_BLACK_CHEAT_WINDOW_TICKS / 20f) + "s a killing blow doesn't kill you. You leave a corpse behind and reappear behind your killer with "
						+ fmt(AuraConfig.MAGE_BLACK_CHEAT_HEALTH) + " health (" + fmt((float) AuraConfig.MAGE_BLACK_CHEAT_COST) + " mana, paid even if nothing comes; then "
						+ fmt(AuraConfig.MAGE_BLACK_CHEAT_REARM_TICKS / 20f) + "s before you can arm it again). Hold and let go to Swap: you trade places with the target you aim at within "
						+ fmt((float) AuraConfig.MAGE_BLACK_SWAP_RANGE) + " blocks (" + fmt((float) AuraConfig.MAGE_BLACK_SWAP_COST) + " mana; not bosses)."),
		THEFT("Theft", true, () ->
				"Press your Theft key at a target within " + fmt((float) AuraConfig.MAGE_BLACK_STEAL_RANGE) + " blocks: you steal the last ability it used (a mob: its attack) and keep it ("
						+ fmt((float) AuraConfig.MAGE_BLACK_STEAL_COST) + " mana). Press again to cast it once, as its owner would. Ultimates and other Arcane branches' spells can't be stolen."),
		FORBIDDEN_RITE("Forbidden Rite", true, () ->
				"Press your Ultimate key: pay " + Math.round(AuraConfig.MAGE_BLACK_RITE_HEALTH_SHARE * 100) + "% of your health (it never kills), then for "
						+ fmt(AuraConfig.MAGE_BLACK_RITE_TICKS / 20f) + "s your spells cost no mana, but Corruption fills " + fmt((float) AuraConfig.MAGE_BLACK_RITE_CORRUPTION_FACTOR)
						+ "x as fast. Then the Ultimate cooldown (" + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		CORRUPTION("Corruption", false, () ->
				"Every forbidden spell fills your Corruption. It drains when you stop; when it is full, a random curse strikes you: your next spell turns on you, your mana is gone, "
						+ "you bleed " + fmt(AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_DAMAGE / 2f) + " hearts, or you go dark and can't cast for " + fmt(AuraConfig.MAGE_BLACK_CURSE_BLACKOUT_TICKS / 20f) + "s."),
		// ---- Mage · Elementalist branch (5.82.0, ability/Elementalist): rolls the elements' abilities from a floating tome ----
		ELEMENT_BOLT("Tome Bolt", false, () ->
				"Right-click with your staff (the tome): roll a random ability of the elements, " + fmt((float) AuraConfig.MAGE_ELEM_ROLL_COST) + " mana (each reroll in a row +"
						+ fmt((float) AuraConfig.MAGE_ELEM_ROLL_STEP) + ", up to " + fmt((float) AuraConfig.MAGE_ELEM_ROLL_MAX) + "). The roll never runs out. Hold to cast the roll at full power ("
						+ fmt((float) AuraConfig.MAGE_ELEM_FULL_FACTOR) + "x its mana)."),
		PAGE_TURN("Page", true, () ->
				"Tap your Page key: turn to the next banked roll (" + fmt((float) AuraConfig.MAGE_ELEM_PAGE_COST) + " mana). Your current roll takes its place."),
		KEEP("Keep", true, () ->
				"Tap your Keep key: bank the rolled ability in one of " + AuraConfig.MAGE_ELEM_KEEP_SLOTS + " slots (" + fmt((float) AuraConfig.MAGE_ELEM_KEEP_COST) + " mana) so the next roll can't lose it."),
		CONJURE("Conjure", true, () ->
				"Tap your Conjure key: cast the rolled ability normally (" + fmt((float) AuraConfig.MAGE_ELEM_CONJURE_COST) + " mana). The roll is used up."),
		WILD_ROLL("Wild Roll", true, () ->
				"Press your Ultimate key: " + AuraConfig.MAGE_ELEM_WILD_CASTS + " abilities are rolled and cast one after the other, " + fmt((float) AuraConfig.MAGE_ELEM_WILD_COST)
						+ " mana, then the Ultimate cooldown (" + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		PITY("Pity", false, () ->
				"Every weak roll makes a strong one likelier (+" + Math.round(AuraConfig.MAGE_ELEM_PITY_STEP * 100) + "% a time) until one comes."),
		// ---- Mage · Summoner branch (5.84.0, ability/Summoner): an army of the dead ----
		SOUL_BOLT("Soul Bolt", false, () ->
				"Right-click with your staff: a bolt of soul fire (" + fmt(AuraConfig.MAGE_SUMMON_BOLT_DAMAGE) + " damage, " + fmt((float) AuraConfig.MAGE_SUMMON_BOLT_COST)
						+ " mana; hold for " + fmt(AuraConfig.MAGE_SUMMON_BOLT_CHARGED_DAMAGE) + " that jumps on). A mob it kills rises and fights for you for "
						+ AuraConfig.MAGE_SUMMON_RAISED_TICKS / 1200 + " min. Aimed at your own minion it heals it (" + fmt(AuraConfig.MAGE_SUMMON_HEAL_AMOUNT / 2f) + " hearts, "
						+ fmt((float) AuraConfig.MAGE_SUMMON_HEAL_COST) + " mana; quick repeats heal less)."),
		POUNCE("Pounce", true, () ->
				"Tap your Pounce key: your minions leap at what you look at and stay on it (" + fmt((float) AuraConfig.MAGE_SUMMON_POUNCE_COST) + " mana)."),
		BONE_WARD("Bone Ward", true, () ->
				"Tap your Bone Ward key: your minions gather in a ring around you for " + fmt(AuraConfig.MAGE_SUMMON_WARD_TICKS / 20f) + "s and take "
						+ Math.round(AuraConfig.MAGE_SUMMON_WARD_SHARE * 100) + "% of every hit meant for you (" + fmt((float) AuraConfig.MAGE_SUMMON_WARD_COST) + " mana)."),
		RAISE("Raise", true, () ->
				"Tap your Raise key: summon the minion you picked with sneak + Summon (" + fmt((float) AuraConfig.MAGE_SUMMON_SMALL_COST) + " mana, "
						+ AuraConfig.MAGE_SUMMON_SMALL_MAX + " at most). Hold it: a Brute (" + fmt((float) AuraConfig.MAGE_SUMMON_BIG_COST) + " mana, " + AuraConfig.MAGE_SUMMON_BIG_MAX
						+ " at most). Each one drains a little mana while it is out; at 0 mana your whole army crumbles."),
		SOUL_HARVEST("Soul Harvest", false, () ->
				"Every kill your minions make gives you " + fmt((float) AuraConfig.MAGE_SUMMON_HARVEST_MANA) + " mana."),
		SOUL_RITUAL("Soul Ritual", true, () ->
				"Press your Ultimate key with at least " + AuraConfig.MAGE_SUMMON_RITUAL_MIN_MINIONS + " minions: they all give up their souls and a Giant climbs out of a ritual circle ("
						+ fmt((float) AuraConfig.MAGE_SUMMON_RITUAL_COST) + " mana). More souls make it stronger and stay longer; raised minions count half. Then the Ultimate cooldown ("
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		// ---- Mage · Blood Mage branch (5.89.0, ability/BloodMage): health is the currency ----
		BLOOD_LANCE("Blood Lance", false, () ->
				"Right-click with your staff: a lance of your own blood (" + fmt(AuraConfig.MAGE_BLOOD_LANCE_DAMAGE) + " damage) for " + fmt((float) AuraConfig.MAGE_BLOOD_LANCE_HEALTH / 2)
						+ " hearts, no mana. Hold to put more blood in: up to " + fmt(AuraConfig.MAGE_BLOOD_LANCE_CHARGED_DAMAGE) + " damage. It never takes your last "
						+ fmt((float) AuraConfig.MAGE_BLOOD_MIN_HEALTH / 2) + " hearts."),
		BLOOD_BOIL("Blood Boil", true, () ->
				"Tap your Blood Boil key at a target within " + fmt((float) AuraConfig.MAGE_BLOOD_BOIL_RANGE) + " blocks (" + fmt((float) AuraConfig.MAGE_BLOOD_BOIL_COST) + " mana): their blood boils for "
						+ fmt(AuraConfig.MAGE_BLOOD_BOIL_TICKS / 20f) + "s. If they move more than " + fmt((float) AuraConfig.MAGE_BLOOD_BOIL_MOVE_BLOCKS) + " blocks (mobs: " + fmt((float) AuraConfig.MAGE_BLOOD_BOIL_MOB_MOVE_BLOCKS) + "; falling counts) it bursts at once: "
						+ fmt(AuraConfig.MAGE_BLOOD_BOIL_DAMAGE) + " damage, and " + fmt(AuraConfig.MAGE_BLOOD_BOIL_SPLASH) + " to enemies within " + fmt((float) AuraConfig.MAGE_BLOOD_BOIL_RADIUS)
						+ " blocks of them. If they hold still they only take " + fmt(AuraConfig.MAGE_BLOOD_BOIL_STILL_DAMAGE) + "."),
		BLOOD_WARD("Blood Ward", true, () ->
				"Tap your Blood Ward key (" + fmt((float) AuraConfig.MAGE_BLOOD_WARD_COST) + " mana): for " + fmt(AuraConfig.MAGE_BLOOD_WARD_TICKS / 20f)
						+ "s enemy hits do no damage and heal you for " + Math.round(AuraConfig.MAGE_BLOOD_WARD_HEAL_SHARE * 100) + "% of the hit (" + fmt((float) AuraConfig.MAGE_BLOOD_WARD_HIT_CAP / 2)
						+ " hearts a hit, " + fmt((float) AuraConfig.MAGE_BLOOD_WARD_MAX_HEAL / 2) + " in all, then it breaks) and a bit of saturation. Nobody hits you, nobody heals you. Again "
						+ fmt(AuraConfig.MAGE_BLOOD_WARD_LOCKOUT_TICKS / 20f) + "s after it ends."),
		BLOOD_PACT("Blood Pact", true, () ->
				"Press your Blood Pact key at a friend or an enemy within " + fmt((float) AuraConfig.MAGE_BLOOD_PACT_RANGE) + " blocks (" + fmt((float) AuraConfig.MAGE_BLOOD_PACT_COST) + " mana): for up to "
						+ fmt(AuraConfig.MAGE_BLOOD_PACT_TICKS / 20f) + "s health flows from whoever has the bigger share of theirs to the other, both ways. Walk away or press again to cut it."),
		LAST_DROP("Last Drop", false, () ->
				"The lower your health, the harder your spells hit: up to +" + Math.round(AuraConfig.MAGE_BLOOD_LAST_DROP_BONUS * 100) + "%. Out of mana, your spells take "
						+ fmt((float) AuraConfig.MAGE_BLOOD_HEALTH_PER_MANA / 2) + " hearts for each mana you lack."),
		BORROWED_TIME("Borrowed Time", true, () ->
				"Press your Ultimate key (" + fmt((float) AuraConfig.MAGE_BLOOD_TIME_COST) + " mana): for " + fmt(AuraConfig.MAGE_BLOOD_TIME_TICKS / 20f)
						+ "s no damage lands, you owe it instead. Spell damage you deal pays back " + Math.round(AuraConfig.MAGE_BLOOD_TIME_PAYBACK * 100)
						+ "% of itself. What is left hits you at the end" + (AuraConfig.MAGE_BLOOD_TIME_LETHAL ? ", and it can kill you" : "") + ". Then the Ultimate cooldown ("
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s)."),
		// ---- Ironbound (Earth's kit branch, 5.94.0, ability/Ironbound): every ability spends or borrows the shards round you ----
		METAL_CABLE("Metal Cable", true, () ->
				"Your shards shoot out in a line and turn into a cable: it bites into the block you look at and pulls you there, up over the edge if one is close above. Reaches "
						+ fmt((float) AuraConfig.EARTH_IRON_CABLE_RANGE_BASE) + " blocks and " + fmt((float) AuraConfig.EARTH_IRON_CABLE_RANGE_PER_SHARD)
						+ " more for every shard; the shards come back, and you take no fall damage. Jump during the pull to leap off the chain, higher up. Press again with no block in reach under your crosshair to let go. " + (AuraConfig.EARTH_IRON_CABLE_COOLDOWN_TICKS / 20) + "s cooldown."),
		SHARD_VOLLEY("Shard Volley", true, () ->
				"Throws one shard at your crosshair for " + fmt(AuraConfig.EARTH_IRON_VOLLEY_DAMAGE) + " damage. Tap again for the next one. They stick where they land for "
						+ (AuraConfig.EARTH_IRON_STUCK_TICKS / 20) + "s, so you can call them back. "
						+ (AuraConfig.EARTH_IRON_SHARD_THROWS > 0 ? "Throwing wears them: after " + AuraConfig.EARTH_IRON_SHARD_THROWS + " throws a shard shatters. " : "")
						+ fmt(AuraConfig.EARTH_IRON_SHOT_COOLDOWN_TICKS / 20f) + "s cooldown."),
		IRON_GRIP("Iron Grip", true, () ->
				"Metal plates burst out of the ground round the enemy in your sights (up to " + fmt((float) AuraConfig.EARTH_IRON_GRIP_RANGE) + " blocks): "
						+ fmt(AuraConfig.EARTH_IRON_GRIP_DAMAGE) + " damage, and they can't move for " + fmt(AuraConfig.EARTH_IRON_GRIP_TICKS / 20f) + "s (players "
						+ fmt(AuraConfig.EARTH_IRON_GRIP_PLAYER_TICKS / 20f) + "s). Takes " + AuraConfig.EARTH_IRON_GRIP_SHARDS + " shards. "
						+ (AuraConfig.EARTH_IRON_GRIP_COOLDOWN_TICKS / 20) + "s cooldown."),
		LIVING_METAL("Living Metal", false, () ->
				"You pull metal out of the ground you stand on: up to " + AuraConfig.EARTH_IRON_SHARDS_MAX + " shards circle you, each worth "
						+ fmt((float) AuraConfig.EARTH_IRON_SHARD_ARMOR) + " armor. A new one every " + fmt(AuraConfig.EARTH_IRON_REFILL_TICKS / 20f) + "s on natural ground ("
						+ fmt(AuraConfig.EARTH_IRON_REFILL_OTHER_TICKS / 20f) + "s on any other floor), faster near ores. Your abilities use them up."
						+ (AuraConfig.EARTH_IRON_SHARD_MELEE_HITS > 0 ? " Sneak and scroll to choose a shard, let go of sneak to take it into your hand: a weak blade ("
						+ fmt((float) AuraConfig.EARTH_IRON_SHARD_MELEE_DAMAGE) + " damage) that soon breaks. Right-click throws it. Needs a free inventory slot." : "")),
		MAGNETISM("Magnetism", false, () ->
				"Your abilities hit " + Math.round(AuraConfig.EARTH_IRON_MAGNETISM_PER_PIECE * 100) + "% harder for every piece of iron, gold, chain or netherite armor your target wears. Leather and diamond don't pull."),
		THOUSAND_BLADES("Thousand Blades", true, () ->
				"Press your Ultimate key: " + AuraConfig.EARTH_IRON_BLADES_COUNT + " blades rise out of the ground behind you for " + fmt(AuraConfig.EARTH_IRON_BLADES_TICKS / 20f)
						+ "s. Every swing throws " + AuraConfig.EARTH_IRON_BLADES_PER_SWING + " of them where you look (" + fmt(AuraConfig.EARTH_IRON_BLADES_DAMAGE)
						+ " damage each); the rest rain down on the enemies you aim at. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Skater (Frost's kit branch, 5.97.0, ability/Skater): speed is the weapon ----
		GLIDE("Glide", true, () ->
				"Ice skates grow on your feet and ice forms under them wherever you go, on water too. You get faster the longer you skate, up to "
						+ fmt((float) AuraConfig.FROST_SKATER_TOP_SPEED) + " blocks a second (" + fmt((float) AuraConfig.FROST_SKATER_DOWNHILL_SPEED)
						+ " downhill). Look to steer, hold back to brake, jump at high speed to spin. Jump again right as you land, looking where you fly, to gain speed: the marks below the speed bar meet at the moment. Press again to stop. "
						+ fmt(AuraConfig.FROST_SKATER_GLIDE_COOLDOWN_TICKS / 20f) + "s cooldown after that."),
		SKATE_SLASH("Skate Slash", true, () ->
				"You cut everyone you pass with your blades: " + fmt(AuraConfig.FROST_SKATER_SLASH_DAMAGE_MIN) + " damage standing still, " + fmt(AuraConfig.FROST_SKATER_SLASH_DAMAGE)
						+ " at full speed, and they are chilled. Gives you a short push forward. " + (AuraConfig.FROST_SKATER_SLASH_COOLDOWN_TICKS / 20) + "s cooldown."),
		SLICK("Slick", true, () ->
				"The ground at your crosshair (up to " + fmt((float) AuraConfig.FROST_SKATER_SLICK_RANGE) + " blocks) freezes over for " + fmt(AuraConfig.FROST_SKATER_SLICK_TICKS / 20f)
						+ "s. Enemies on it are slow and keep slipping. " + (AuraConfig.FROST_SKATER_SLICK_COOLDOWN_TICKS / 20) + "s cooldown."),
		AVALANCHE("Avalanche", true, () ->
				"Press your Ultimate key: a wall of snow breaks loose behind you and you ride its front for " + fmt((AuraConfig.FROST_SKATER_ULT_TICKS - 10) / 20f)
						+ "s, steering by looking. It rolls up hills and over small walls. Enemies take " + fmt(AuraConfig.FROST_SKATER_ULT_HIT_DAMAGE) + " damage, are carried along and end up buried ("
						+ fmt(AuraConfig.FROST_SKATER_ULT_BURY_DAMAGE) + " more) until they dig themselves out or someone hits them. Jump to get off early: it rolls on without you. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		MOMENTUM("Momentum", false, () ->
				"The faster you skate, the harder you hit: up to +" + Math.round(AuraConfig.FROST_SKATER_MOMENTUM_DAMAGE * 100) + "% damage at full speed. The bar under your crosshair shows it."),
		CLEAN_EDGES("Clean Edges", false, () ->
				"Turning costs you no speed on your skates, and landing on them never hurts."),
		// ---- Light · Incandescent branch (ability/Incandescent): a white flame, stronger and more dangerous the hotter it runs ----
		KINDLE("Kindle", true, () ->
				"White fire runs up the weapon in your hand: your next " + AuraConfig.LIGHT_INCANDESCENT_KINDLE_HITS + " hits within " + fmt(AuraConfig.LIGHT_INCANDESCENT_KINDLE_TICKS / 20f)
						+ "s do " + fmt(AuraConfig.LIGHT_INCANDESCENT_KINDLE_DAMAGE) + " more damage and set the target alight. " + (AuraConfig.LIGHT_INCANDESCENT_KINDLE_COOLDOWN_TICKS / 20) + "s cooldown."),
		CALL_FIRE("Call Fire", true, () ->
				"Pull in all the fire within " + fmt((float) AuraConfig.LIGHT_INCANDESCENT_CALL_RADIUS) + " blocks: burning enemies take " + fmt(AuraConfig.LIGHT_INCANDESCENT_CALL_DAMAGE)
						+ " damage as it tears out of them, burning friends are put out, fireballs are caught. You hold up to " + AuraConfig.LIGHT_INCANDESCENT_CALL_MAX + " for "
						+ fmt(AuraConfig.LIGHT_INCANDESCENT_CALL_KEEP_TICKS / 20f) + "s. No fire near: you light your own, which costs " + fmt(AuraConfig.LIGHT_INCANDESCENT_CALL_OWN_COST)
						+ " health. " + (AuraConfig.LIGHT_INCANDESCENT_CALL_COOLDOWN_TICKS / 20) + "s cooldown once the fire is used."),
		STREAK("Streak", true, () ->
				"You shoot " + fmt((float) AuraConfig.LIGHT_INCANDESCENT_STREAK_DISTANCE) + " blocks forward as a line of light: " + fmt(AuraConfig.LIGHT_INCANDESCENT_STREAK_DAMAGE)
						+ " damage to everyone you cross, and they burn. " + (AuraConfig.LIGHT_INCANDESCENT_STREAK_COOLDOWN_TICKS / 20) + "s cooldown."),
		NOTHING_BUT_LIGHT("Nothing But Light", true, () ->
				"Press your Ultimate key: for " + fmt(AuraConfig.LIGHT_INCANDESCENT_ULT_TICKS / 20f) + "s you are a figure of white light. You float, your bare hands hit for "
						+ fmt(AuraConfig.LIGHT_INCANDESCENT_ULT_FIST_DAMAGE) + " and arrows burn to ash before they reach you. It eats your health the whole time (never below "
						+ fmt(AuraConfig.LIGHT_INCANDESCENT_ULT_FLOOR / 2) + " hearts); sneak to end it early. Then you are burnt out: no abilities for "
						+ fmt(AuraConfig.LIGHT_INCANDESCENT_ULT_BURNT_TICKS / 20f) + "s. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		WHITE_HEAT("White Heat", false, () ->
				"Every cast makes you hotter, and you cool down when you stop. The hotter, the harder you hit: up to +" + Math.round(AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE * 100)
						+ "% damage. When the bar at the side of your screen is full, every further cast costs you " + fmt(AuraConfig.LIGHT_INCANDESCENT_HEAT_COST) + " health."),
		UNBOWED("Unbowed", false, () ->
				"Blindness, Darkness, Wither and a Black Mage's hex last only " + Math.round(AuraConfig.LIGHT_INCANDESCENT_UNBOWED_FACTOR * 100) + "% as long on you."),
		// ---- Trigger (Fire's kit branch, ability/Trigger) ----
		PRIME("Prime", true, () ->
				"Touch an enemy, a block or a dropped item and it is a bomb, for up to " + fmt(AuraConfig.FIRE_TRIGGER_BOMB_TICKS / 20f) + "s. Only you see the mark. One at a time: a new one takes its place. "
						+ "Click sets it off. Nothing you prime is destroyed. " + fmt(AuraConfig.FIRE_TRIGGER_PRIME_COOLDOWN_TICKS / 20f) + "s cooldown."),
		CLICK("Click", true, () ->
				"Thumb down, and your bomb goes off, wherever it is: " + fmt(AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE) + " damage within " + fmt((float) AuraConfig.FIRE_TRIGGER_CLICK_RADIUS) + " blocks (a coin: "
						+ fmt(AuraConfig.FIRE_TRIGGER_COIN_DAMAGE) + " within " + fmt((float) AuraConfig.FIRE_TRIGGER_COIN_RADIUS) + "), less towards the edge. Friends take none, blocks never break. "
						+ fmt(AuraConfig.FIRE_TRIGGER_CLICK_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SEEKER("Seeker", true, () ->
				"A small tank hunts the hottest enemy within " + fmt((float) AuraConfig.FIRE_TRIGGER_SEEKER_RANGE) + " blocks, burning ones first, and explodes when it gets there: " + fmt(AuraConfig.FIRE_TRIGGER_SEEKER_DAMAGE)
						+ " damage, up to " + AuraConfig.FIRE_TRIGGER_SEEKER_BLASTS + " times in " + fmt(AuraConfig.FIRE_TRIGGER_SEEKER_TICKS / 20f) + "s. " + fmt(AuraConfig.FIRE_TRIGGER_SEEKER_COOLDOWN_TICKS / 20f) + "s cooldown."),
		ONE_MORE_TIME("One More Time", true, () ->
				"Press your Ultimate key to keep this moment for " + fmt(AuraConfig.FIRE_TRIGGER_ULT_TICKS / 20f) + "s. Press it again, or take a hit that would kill you, and you and the enemies who were within "
						+ fmt((float) AuraConfig.FIRE_TRIGGER_ULT_RADIUS) + " blocks are back where you were, with the health you had. Everyone who hit you in between explodes (" + fmt(AuraConfig.FIRE_TRIGGER_ULT_DAMAGE)
						+ " damage). Bosses stay where they are, and nothing else is undone. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		QUIET_LIFE("Quiet Life", false, () ->
				"After " + fmt(AuraConfig.FIRE_TRIGGER_QUIET_AFTER_TICKS / 20f) + "s without a fight, mobs notice you only from " + Math.round(AuraConfig.FIRE_TRIGGER_QUIET_VISIBILITY * 100)
						+ "% of the distance, and your next Click does " + Math.round(AuraConfig.FIRE_TRIGGER_QUIET_BONUS * 100) + "% more damage."),
		STEADY_HANDS("Steady Hands", false, () ->
				"Your own bombs never hurt you. Without it you take " + Math.round(AuraConfig.FIRE_TRIGGER_SELF * 100) + "% of a blast you stand in."),
		// ---- Flash (Thunder's kit branch, ability/Flash) ----
		MARKED_KNIFE("Marked Knife", true, () ->
				"Throw a knife. It hits for " + fmt(AuraConfig.THUNDER_FLASH_KNIFE_DAMAGE) + " and sticks in whatever it meets, a wall or an enemy. Up to " + AuraConfig.THUNDER_FLASH_KNIFE_MAX
						+ " out at once, a new one takes the place of the oldest. One you don't use for " + fmt(AuraConfig.THUNDER_FLASH_KNIFE_IDLE_TICKS / 1200f)
						+ " minutes fades, and your Summon key makes them all fade in " + fmt(AuraConfig.THUNDER_FLASH_CLEAR_TICKS / 20f) + "s. " + fmt(AuraConfig.THUNDER_FLASH_KNIFE_COOLDOWN_TICKS / 20f) + "s cooldown."),
		FLASH("Flash", true, () ->
				"Be at the knife nearest your crosshair, up to " + fmt((float) AuraConfig.THUNDER_FLASH_RANGE) + " blocks away and through walls. Is it in an enemy, you come out behind them. You take the knife back. "
						+ fmt(AuraConfig.THUNDER_FLASH_COOLDOWN_TICKS / 20f) + "s cooldown."),
		DIVERT("Divert", true, () ->
				"For " + fmt(AuraConfig.THUNDER_FLASH_DIVERT_TICKS / 20f) + "s the next hit on you comes out at one of your knives instead: whoever stands there takes it (up to "
						+ fmt(AuraConfig.THUNDER_FLASH_DIVERT_MAX) + " damage). " + fmt(AuraConfig.THUNDER_FLASH_DIVERT_COOLDOWN_TICKS / 20f) + "s cooldown."),
		EVERYWHERE_AT_ONCE("Everywhere at Once", true, () ->
				"Press your Ultimate key: for " + fmt(AuraConfig.THUNDER_FLASH_ULT_TICKS / 20f) + "s an afterimage of you stands at every knife. When you swing, they all strike whoever is next to them ("
						+ fmt(AuraConfig.THUNDER_FLASH_ULT_DAMAGE) + " damage). When you throw, they all throw. Your knives stay where they are when you flash to them. Needs a knife out. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		ARRIVAL("Arrival", false, () ->
				"The first hit within " + fmt(AuraConfig.THUNDER_FLASH_ARRIVAL_TICKS / 20f) + "s after you teleport does " + Math.round(AuraConfig.THUNDER_FLASH_ARRIVAL_DAMAGE * 100) + "% more damage."),
		KNIFE_CATCH("Knife Catch", false, () ->
				"Walk up to a knife of yours that sticks in a block and you pick it up: " + fmt(AuraConfig.THUNDER_FLASH_CATCH_TICKS / 20f) + "s off all three cooldowns"
						+ (AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS > 0 ? " (once every " + fmt(AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS / 20f) + "s)" : "") + ". Sneak to leave it there."),
		// ---- Spore (Verdant's kit branch, ability/Spore) ----
		PUFFBALL("Puffball", true, () ->
				"Throw a puffball: it hits for " + fmt(AuraConfig.VERDANT_SPORE_PUFF_DAMAGE) + " and leaves a cloud for " + fmt(AuraConfig.VERDANT_SPORE_CLOUD_TICKS / 20f)
						+ "s that infects your enemies. An infection lasts " + fmt(AuraConfig.VERDANT_SPORE_INFECT_TICKS / 20f) + "s, hurts a little, and gets worse in three stages, by itself and with every new dose. "
						+ fmt(AuraConfig.VERDANT_SPORE_PUFF_COOLDOWN_TICKS / 20f) + "s cooldown."),
		HIJACK("Hijack", true, () ->
				"Look at an infected mob within " + fmt((float) AuraConfig.VERDANT_SPORE_HIJACK_RANGE) + " blocks: it fights for you, " + fmt(AuraConfig.VERDANT_SPORE_HIJACK_TICKS / 20f)
						+ "s at the first stage and " + fmt((AuraConfig.VERDANT_SPORE_HIJACK_TICKS + 2 * AuraConfig.VERDANT_SPORE_HIJACK_STAGE_TICKS) / 20f)
						+ "s at the third. An infected player only stumbles for " + fmt(AuraConfig.VERDANT_SPORE_HIJACK_PLAYER_TICKS / 20f) + "s. Not bosses. "
						+ fmt(AuraConfig.VERDANT_SPORE_HIJACK_COOLDOWN_TICKS / 20f) + "s cooldown."),
		TRAP_CAP("Trap Cap", true, () ->
				"Plant a mushroom that looks like any other. An enemy who comes close sets it off: " + fmt(AuraConfig.VERDANT_SPORE_TRAP_DAMAGE) + " damage and an infection at stage "
						+ AuraConfig.VERDANT_SPORE_TRAP_STAGES + " for everyone around it. Up to " + AuraConfig.VERDANT_SPORE_TRAP_MAX + " at once. "
						+ fmt(AuraConfig.VERDANT_SPORE_TRAP_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SHROOM_TITAN("Shroom Titan", true, () ->
				"Press your Ultimate key: a giant mushroom grows under you and carries you on its cap for " + fmt(AuraConfig.VERDANT_SPORE_ULT_TICKS / 20f)
						+ "s. Walk forward and it goes where you look. It stomps on enemies near its feet (" + fmt(AuraConfig.VERDANT_SPORE_ULT_DAMAGE)
						+ " damage and an infection), and whoever wants you has to bring it down first (" + fmt(AuraConfig.VERDANT_SPORE_ULT_HEALTH) + " health). Sneak to get off. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		CONTAGION("Contagion", false, () ->
				"When an infected enemy dies, up to " + AuraConfig.VERDANT_SPORE_CONTAGION_MAX + " others within " + fmt((float) AuraConfig.VERDANT_SPORE_CONTAGION_RADIUS) + " blocks catch it."),
		DECOMPOSER("Decomposer", false, () ->
				"Your kills leave a mushroom behind. Walk over it, you or a friend: " + fmt(AuraConfig.VERDANT_SPORE_DECOMPOSER_HEAL) + " health and " + AuraConfig.VERDANT_SPORE_DECOMPOSER_FOOD + " food."),
		// ---- Fate (the card aura, ability/Fate + FateCards) ----
		DRAW("Draw", true, () ->
				"Draw a card out of thin air. Press again to throw it: it hits the first enemy in its way (up to " + fmt((float) AuraConfig.FATE_DRAW_RANGE)
						+ " blocks). Cards can do anything: drop a piano, turn someone into a chicken, flip a coin for a third of their health. "
						+ fmt(AuraConfig.FATE_DRAW_COOLDOWN_TICKS / 20f) + "s cooldown after you use one."),
		SLEEVE("Up the Sleeve", true, () ->
				"Put the card in your hand away for later. Press again to take it back, or to swap it with the one you hold then."),
		PICK_A_CARD("Pick a Card", true, () ->
				"Two face-down cards in front of whoever you look at (up to " + fmt((float) AuraConfig.FATE_PICK_RANGE) + " blocks). They have to choose, a player by looking at one. "
						+ "What they pick hits them, the other one is yours. " + fmt(AuraConfig.FATE_PICK_COOLDOWN_TICKS / 20f) + "s cooldown."),
		LOADED_DICE("Loaded Dice", false, () ->
				"The deck knows how you are doing. Below " + Math.round(AuraConfig.FATE_DICE_HURT * 100) + "% health you draw more cards that save you, against "
						+ AuraConfig.FATE_DICE_CROWD + " or more enemies more cards that cause chaos."),
		BAD_HAND("Bad Hand", false, () ->
				"Every time a card turns against you, your next one is " + Math.round(AuraConfig.FATE_HAND_BONUS * 100) + "% stronger, up to " + AuraConfig.FATE_HAND_MAX + " times."),
		HOUSE_RULES("House Rules", true, () ->
				"Press your Ultimate key: a giant Dealer rises and lays down one of " + FateRules.Rule.values().length + " rules for everyone within " + fmt((float) AuraConfig.FATE_ULT_RADIUS)
						+ " blocks, for " + fmt(AuraConfig.FATE_ULT_TICKS / 20f) + "s: The Floor Is Lava, Musical Chairs, Everyone Swaps, Red Light Green Light, Opposite Day, One Punch, Low Gravity or Hot Seat. "
						+ "Breaking it hurts, you too, but only " + Math.round(AuraConfig.FATE_DRAW_SELF_DAMAGE * 100) + "%. At the end the Dealer's hand comes down on the enemy who broke it most: "
						+ fmt((float) AuraConfig.FATE_ULT_COLLECT_DAMAGE) + " damage. Friends only watch. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Sand (ability/Sand) ----
		SAND_SLIP("Sand Slip", true, () ->
				"You fall apart into sand and slide " + Math.round(AuraConfig.SAND_SLIP_TICKS * AuraConfig.SAND_SLIP_SPEED) + " blocks forward. Nothing can hurt you meanwhile. "
						+ fmt(AuraConfig.SAND_SLIP_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SAND_BLAST("Sand Blast", true, () ->
				"A cone of sand, " + fmt((float) AuraConfig.SAND_BLAST_RANGE) + " blocks long: " + fmt(AuraConfig.SAND_BLAST_DAMAGE) + " damage, it pushes enemies back and blinds them for "
						+ fmt(AuraConfig.SAND_BLAST_BLIND_TICKS / 20f) + "s. Blinded mobs lose you. " + fmt(AuraConfig.SAND_BLAST_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SAND_WALL("Sand Wall", true, () ->
				"A wall of sand rises in front of you for " + fmt(AuraConfig.SAND_WALL_TICKS / 20f) + "s. It stops enemies and their arrows; every hit makes part of it crumble, and after "
						+ AuraConfig.SAND_WALL_HITS + " it is gone. " + fmt(AuraConfig.SAND_WALL_COOLDOWN_TICKS / 20f) + "s cooldown."),
		DESERT_BORN("Desert Born", false, () ->
				Math.round(AuraConfig.SAND_DESERT_SPEED * 100) + "% faster on sand. In deserts and badlands you hit " + Math.round(AuraConfig.SAND_DESERT_DAMAGE * 100)
						+ "% harder, in rain and water " + Math.round(AuraConfig.SAND_DESERT_WET_DAMAGE * 100) + "% softer."),
		CRUMBLE("Crumble", false, () ->
				"A hit of " + fmt(AuraConfig.SAND_CRUMBLE_MIN_DAMAGE) + " damage or more makes part of you fall to sand: it does " + Math.round(AuraConfig.SAND_CRUMBLE_REDUCTION * 100)
						+ "% less. Then it takes " + fmt(AuraConfig.SAND_CRUMBLE_RECOVER_TICKS / 20f) + "s until you are whole again."),
		SANDSTORM("Sandstorm", true, () ->
				"Press your Ultimate key: a storm " + fmt((float) AuraConfig.SAND_STORM_RADIUS) + " blocks wide goes round you for " + fmt(AuraConfig.SAND_STORM_TICKS / 20f)
						+ "s and moves with you. Nobody can see you in it. Enemies inside see next to nothing and take " + fmt(AuraConfig.SAND_STORM_DAMAGE) + " damage a second. "
						+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Spirit (ability/Spirit, SpiritDeaths) ----
		LEAVE_BODY("Leave Body", true, () ->
				"You walk out of your body as a soul for up to " + fmt(AuraConfig.SPIRIT_BODY_TICKS / 20f) + "s, " + Math.round(AuraConfig.SPIRIT_BODY_SPEED * 100) + "% faster and at most "
						+ fmt((float) AuraConfig.SPIRIT_BODY_RANGE) + " blocks away. Nothing can hit the soul, but whoever hits the body left behind hits you. A soul can't fight, use or touch anything, "
						+ "only cast Soul Punch and Last Kill. Press again to snap back; a hit of " + fmt(AuraConfig.SPIRIT_BODY_SNAP_DAMAGE) + " or more pulls you back too. "
						+ fmt(AuraConfig.SPIRIT_BODY_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SOUL_PUNCH("Soul Punch", true, () ->
				"Punch the soul out of an enemy within " + fmt((float) AuraConfig.SPIRIT_PUNCH_RANGE) + " blocks: " + fmt(AuraConfig.SPIRIT_PUNCH_DAMAGE) + " damage, and their body stands limp until it is back, mobs for "
						+ fmt(AuraConfig.SPIRIT_PUNCH_MOB_TICKS / 20f) + "s, players for " + fmt(AuraConfig.SPIRIT_PUNCH_PLAYER_TICKS / 20f) + "s. Bosses keep their soul. "
						+ fmt(AuraConfig.SPIRIT_PUNCH_COOLDOWN_TICKS / 20f) + "s cooldown."),
		LAST_KILL("Last Kill", true, () ->
				"What you killed last comes back as a ghost and fights for you: up to " + fmt(AuraConfig.SPIRIT_LAST_SMALL_HEALTH) + " health for " + fmt(AuraConfig.SPIRIT_LAST_SMALL_TICKS / 20f) + "s at "
						+ Math.round(AuraConfig.SPIRIT_LAST_SMALL_DAMAGE * 100) + "% of its damage, up to " + fmt(AuraConfig.SPIRIT_LAST_MEDIUM_HEALTH) + " for " + fmt(AuraConfig.SPIRIT_LAST_MEDIUM_TICKS / 20f) + "s at "
						+ Math.round(AuraConfig.SPIRIT_LAST_MEDIUM_DAMAGE * 100) + "%. Anything bigger, bosses and players only scare mobs for " + fmt(AuraConfig.SPIRIT_LAST_BIG_TICKS / 20f) + "s. "
						+ fmt(AuraConfig.SPIRIT_LAST_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SECOND_SIGHT("Second Sight", false, () ->
				"Within " + fmt((float) AuraConfig.SPIRIT_SIGHT_RANGE) + " blocks you see invisible enemies, and enemies below " + Math.round(AuraConfig.SPIRIT_SIGHT_HEALTH * 100) + "% health even through walls."),
		UNFINISHED_BUSINESS("Unfinished Business", false, () ->
				"When someone kills you, you stay as a ghost for " + fmt(AuraConfig.SPIRIT_BUSINESS_TICKS / 20f) + "s. You can only hurt your killer, for " + Math.round(AuraConfig.SPIRIT_BUSINESS_DAMAGE * 100)
						+ "% damage. Kill them and you live on with " + Math.round(AuraConfig.SPIRIT_BUSINESS_HEALTH * 100) + "% health, else you die for good. Once every "
						+ fmt(AuraConfig.SPIRIT_BUSINESS_COOLDOWN_TICKS / 1200f) + " minutes, not in arenas."),
		WILD_HUNT("Wild Hunt", true, () ->
				"Press your Ultimate key: for " + fmt(AuraConfig.SPIRIT_HUNT_TICKS / 20f) + "s you ride a ghost horse at the head of six ghost riders. You steer. Everyone in the way takes "
						+ fmt(AuraConfig.SPIRIT_HUNT_DAMAGE) + " damage and is thrown aside. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Redstone (ability/Redstone) ----
		KICK_OFF("Kick-Off", true, () ->
				"Pistons under your boots throw you about " + fmt((float) AuraConfig.REDSTONE_KICK_RANGE) + " blocks to where you look. You land softly. "
						+ fmt(AuraConfig.REDSTONE_BOOTS_COOLDOWN_TICKS / 20f) + "s cooldown."),
		PISTON_FIST("Piston Fist", true, () ->
				"The fist shoots out up to " + fmt((float) AuraConfig.REDSTONE_FIST_RANGE) + " blocks: " + fmt(AuraConfig.REDSTONE_FIST_DAMAGE) + " damage and a long shove. If a wall stops them, "
						+ fmt(AuraConfig.REDSTONE_FIST_WALL_DAMAGE) + " more. " + fmt(AuraConfig.REDSTONE_FIST_COOLDOWN_TICKS / 20f) + "s cooldown."),
		VOLLEY("Volley", true, () ->
				"The pack on your back shoots " + AuraConfig.REDSTONE_VOLLEY_BOLTS + " bolts over your shoulder, " + fmt(AuraConfig.REDSTONE_VOLLEY_DAMAGE) + " damage each. "
						+ fmt(AuraConfig.REDSTONE_PACK_COOLDOWN_TICKS / 20f) + "s cooldown."),
		SPARE_PARTS("Spare Parts", false, () ->
				"A hit of " + fmt(AuraConfig.REDSTONE_SPARE_HIT) + " or more knocks a part off you instead: you take only " + Math.round(AuraConfig.REDSTONE_SPARE_DAMAGE_TAKEN * 100)
						+ "% of it, but that part's key is gone for " + fmt(AuraConfig.REDSTONE_SPARE_TICKS / 20f) + "s. It lies near you: step on it and it is back at once."),
		SHOCK_ABSORBERS("Shock Absorbers", false, () ->
				"You take " + Math.round(AuraConfig.REDSTONE_SHOCK_FALL_REDUCTION * 100) + "% less fall damage. A fall of " + fmt(AuraConfig.REDSTONE_SHOCK_BLOCKS) + " blocks or more winds the springs: your next Piston Fist within "
						+ fmt(AuraConfig.REDSTONE_SHOCK_BONUS_TICKS / 20f) + "s deals " + fmt(AuraConfig.REDSTONE_SHOCK_BONUS) + " more damage."),
		LAST_STOP("Last Stop", true, () ->
				"Press your Ultimate key looking at an enemy up to " + fmt((float) AuraConfig.REDSTONE_LAST_RANGE) + " blocks away: you throw a bundle of rails, and it lays a track to them, piece by piece. "
						+ "Then a cart full of TNT comes down it. " + fmt(AuraConfig.REDSTONE_LAST_DAMAGE) + " damage where it ends, less further out, " + fmt(AuraConfig.REDSTONE_LAST_TRACK_DAMAGE)
						+ " to everyone it runs over. The track stops following once it is laid, so they can still run. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown."),
		// ---- Gravity (ability/Gravity) ----
		SHIFT("Shift", true, () ->
				"You fall to where you look, up or sideways too: for up to " + fmt(AuraConfig.GRAVITY_SHIFT_TICKS / 20f) + "s or " + fmt((float) AuraConfig.GRAVITY_SHIFT_RANGE) + " blocks, faster and faster. "
						+ "Press again to stop dead in the air. Fall into an enemy: " + fmt(AuraConfig.GRAVITY_SHIFT_SLAM_DAMAGE) + " damage and they fly off. " + fmt(AuraConfig.GRAVITY_SHIFT_COOLDOWN_TICKS / 20f) + "s cooldown."),
		WRONG_WAY("Wrong Way", true, () ->
				"The enemy you look at (up to " + fmt((float) AuraConfig.GRAVITY_WRONG_RANGE) + " blocks away) is grabbed: flick your view, and they fall that way. If a block stops them, " + fmt(AuraConfig.GRAVITY_WRONG_DAMAGE) + " damage and "
						+ fmt(AuraConfig.GRAVITY_WRONG_BLOCK_DAMAGE) + " more a block they fell, up to " + fmt(AuraConfig.GRAVITY_WRONG_MAX_DAMAGE) + ". If they hit somebody, both take it. Bosses don't move and take "
						+ fmt(AuraConfig.GRAVITY_WRONG_BOSS_DAMAGE) + ". " + fmt(AuraConfig.GRAVITY_WRONG_COOLDOWN_TICKS / 20f) + "s cooldown."),
		MOON("Moon", true, () ->
				"A small moon hangs where you look for " + fmt(AuraConfig.GRAVITY_MOON_TICKS / 20f) + "s. Enemies within " + fmt((float) AuraConfig.GRAVITY_MOON_RADIUS) + " blocks are pulled round it, take " + fmt(AuraConfig.GRAVITY_MOON_DAMAGE)
						+ " damage again and again and are flung away. Enemy arrows circle it and fall down. " + fmt(AuraConfig.GRAVITY_MOON_COOLDOWN_TICKS / 20f) + "s cooldown once it is gone."),
		SOFT_LANDING("Soft Landing", false, () ->
				(AuraConfig.GRAVITY_SOFT_FALL_REDUCTION >= 1 ? "You take no fall damage" : "You take " + Math.round(AuraConfig.GRAVITY_SOFT_FALL_REDUCTION * 100) + "% less fall damage") + ", and flying into a wall doesn't hurt you."),
		INERTIA("Inertia", false, () ->
				"The blocks you fell or flew in the last " + fmt(AuraConfig.GRAVITY_INERTIA_TICKS / 20f) + "s go into your next melee hit: +" + fmt(AuraConfig.GRAVITY_INERTIA_DAMAGE) + " damage a block, up to +" + fmt(AuraConfig.GRAVITY_INERTIA_MAX)
						+ ". A number near your crosshair shows it."),
		RE_ENTRY("Re-entry", true, () ->
				"Press your Ultimate key: you shoot up into the sky, where nothing can touch you. Move your shadow over the ground for up to " + fmt(AuraConfig.GRAVITY_REENTRY_STEER_TICKS / 20f) + "s, " + fmt((float) AuraConfig.GRAVITY_REENTRY_RANGE)
						+ " blocks far, then attack or press again to come down as a meteor: " + fmt(AuraConfig.GRAVITY_REENTRY_DAMAGE) + " damage in the middle, " + fmt(AuraConfig.GRAVITY_REENTRY_EDGE_DAMAGE) + " at the edge ("
						+ fmt((float) AuraConfig.GRAVITY_REENTRY_RADIUS) + " blocks). Everybody sees where it will hit. " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS + "s cooldown.");

		public final String displayName;
		public final boolean active;
		/** Built on every call, so it always shows the current (hot-reloaded) numbers. */
		private final java.util.function.Supplier<String> description;

		Ability(String displayName, boolean active, java.util.function.Supplier<String> description) {
			this.displayName = displayName;
			this.active = active;
			this.description = description;
		}

		public String description() {
			return description.get();
		}

		/** Cooldown in ticks (0 for passives and abilities without one). */
		public int cooldownTicks() {
			return switch (this) {
				case SHOCKWAVE -> AuraConfig.SHOCKWAVE_COOLDOWN_TICKS;
				case VANISH -> AuraConfig.VANISH_COOLDOWN_TICKS;
				case DASH -> AuraConfig.DASH_COOLDOWN_TICKS;
				case DOUBLE_JUMP -> AuraConfig.DOUBLE_JUMP_COOLDOWN_TICKS;
				case SUPER_WIND_CHARGE -> AuraConfig.SUPER_WIND_CHARGE_COOLDOWN_TICKS;
				case HEALING_TIDE -> AuraConfig.HEALING_TIDE_COOLDOWN_TICKS;
				case FIREBALL -> AuraConfig.FIREBALL_COOLDOWN_TICKS;
				case HEAT_WAVE -> AuraConfig.HEAT_WAVE_COOLDOWN_TICKS;
				case FIRE_BENDING -> AuraConfig.FIRE_BENDING_COOLDOWN_TICKS;
				case ABYSSAL_BUBBLE -> AuraConfig.BUBBLE_COOLDOWN_TICKS;
				case ICE_SPIKE -> AuraConfig.ICE_SPIKE_COOLDOWN_TICKS;
				case VINE_HOOK -> AuraConfig.VINE_HOOK_COOLDOWN_TICKS;
				case ENTANGLEMENT -> AuraConfig.ENTANGLE_COOLDOWN_TICKS;
				case VERDANT_VIPER -> AuraConfig.VIPER_COOLDOWN_TICKS;
				case THUNDERBOLT -> AuraConfig.THUNDERBOLT_COOLDOWN_TICKS;
				case CHIDORI -> AuraConfig.CHIDORI_COOLDOWN_TICKS;
				case SONIC_BLOSSOM -> AuraConfig.BLOSSOM_COOLDOWN_TICKS;
				case LISTENING_TREE -> AuraConfig.LISTENING_TREE_COOLDOWN_TICKS;
				case ABYSSAL_GRASP -> AuraConfig.GRASP_COOLDOWN_TICKS;
				case MAELSTROM -> AuraConfig.MAELSTROM_COOLDOWN_TICKS;
				case SUNFALL -> AuraConfig.SUNFALL_COOLDOWN_TICKS;
				case EYE_OF_THE_STORM -> AuraConfig.STORM_EYE_COOLDOWN_TICKS;
				case UMBRAL_AMBUSH -> AuraConfig.UMBRAL_COOLDOWN_TICKS;
				case THORN_SENTINEL -> AuraConfig.THORN_SENTINEL_COOLDOWN_TICKS;
				case WINTERS_GATE -> AuraConfig.WINTERS_GATE_COOLDOWN_TICKS;
				case CHAIN_STRIKE -> AuraConfig.CHAIN_STRIKE_COOLDOWN_TICKS;
				case PILLAR_LIFT -> AuraConfig.EARTH_PILLAR_COOLDOWN_TICKS;
				case BOULDER_TOSS -> AuraConfig.EARTH_BOULDER_COOLDOWN_TICKS;
				case QUAKE -> AuraConfig.EARTH_QUAKE_COOLDOWN_TICKS;
				case RADIANT_PULSE -> AuraConfig.LIGHT_PULSE_COOLDOWN_TICKS;
				case SOLAR_FLASH -> AuraConfig.LIGHT_FLASH_COOLDOWN_TICKS;
				case PRISM_BEAM -> AuraConfig.LIGHT_BEAM_COOLDOWN_TICKS;
				case HEMORRHAGE -> AuraConfig.BLOOD_HEMO_COOLDOWN_TICKS;
				case BLOOD_TETHER -> AuraConfig.BLOOD_TETHER_COOLDOWN_TICKS;
				case CRIMSON_SACRIFICE -> AuraConfig.BLOOD_SACRIFICE_COOLDOWN_TICKS;
				case VOID_PULL -> AuraConfig.VOID_PULL_COOLDOWN_TICKS;
				case RIFT_STEP -> AuraConfig.VOID_RIFT_COOLDOWN_TICKS;
				case NULL_ORB -> AuraConfig.VOID_ORB_COOLDOWN_TICKS;
				case METAL_CABLE -> AuraConfig.EARTH_IRON_CABLE_COOLDOWN_TICKS;
				case SHARD_VOLLEY -> AuraConfig.EARTH_IRON_VOLLEY_COOLDOWN_TICKS;
				case IRON_GRIP -> AuraConfig.EARTH_IRON_GRIP_COOLDOWN_TICKS;
				case GLIDE -> AuraConfig.FROST_SKATER_GLIDE_COOLDOWN_TICKS;
				case SKATE_SLASH -> AuraConfig.FROST_SKATER_SLASH_COOLDOWN_TICKS;
				case SLICK -> AuraConfig.FROST_SKATER_SLICK_COOLDOWN_TICKS;
				case KINDLE -> AuraConfig.LIGHT_INCANDESCENT_KINDLE_COOLDOWN_TICKS;
				case CALL_FIRE -> AuraConfig.LIGHT_INCANDESCENT_CALL_COOLDOWN_TICKS;
				case STREAK -> AuraConfig.LIGHT_INCANDESCENT_STREAK_COOLDOWN_TICKS;
				case PRIME -> AuraConfig.FIRE_TRIGGER_PRIME_COOLDOWN_TICKS;
				case CLICK -> AuraConfig.FIRE_TRIGGER_CLICK_COOLDOWN_TICKS;
				case SEEKER -> AuraConfig.FIRE_TRIGGER_SEEKER_COOLDOWN_TICKS;
				case MARKED_KNIFE -> AuraConfig.THUNDER_FLASH_KNIFE_COOLDOWN_TICKS;
				case FLASH -> AuraConfig.THUNDER_FLASH_COOLDOWN_TICKS;
				case DIVERT -> AuraConfig.THUNDER_FLASH_DIVERT_COOLDOWN_TICKS;
				case PUFFBALL -> AuraConfig.VERDANT_SPORE_PUFF_COOLDOWN_TICKS;
				case HIJACK -> AuraConfig.VERDANT_SPORE_HIJACK_COOLDOWN_TICKS;
				case TRAP_CAP -> AuraConfig.VERDANT_SPORE_TRAP_COOLDOWN_TICKS;
				case DRAW -> AuraConfig.FATE_DRAW_COOLDOWN_TICKS;
				case SLEEVE -> AuraConfig.FATE_SLEEVE_COOLDOWN_TICKS;
				case PICK_A_CARD -> AuraConfig.FATE_PICK_COOLDOWN_TICKS;
				case SAND_SLIP -> AuraConfig.SAND_SLIP_COOLDOWN_TICKS;
				case SAND_BLAST -> AuraConfig.SAND_BLAST_COOLDOWN_TICKS;
				case SAND_WALL -> AuraConfig.SAND_WALL_COOLDOWN_TICKS;
				case LEAVE_BODY -> AuraConfig.SPIRIT_BODY_COOLDOWN_TICKS;
				case SOUL_PUNCH -> AuraConfig.SPIRIT_PUNCH_COOLDOWN_TICKS;
				case LAST_KILL -> AuraConfig.SPIRIT_LAST_COOLDOWN_TICKS;
				case KICK_OFF -> AuraConfig.REDSTONE_BOOTS_COOLDOWN_TICKS;
				case PISTON_FIST -> AuraConfig.REDSTONE_FIST_COOLDOWN_TICKS;
				case VOLLEY -> AuraConfig.REDSTONE_PACK_COOLDOWN_TICKS;
				case SHIFT -> AuraConfig.GRAVITY_SHIFT_COOLDOWN_TICKS;
				case WRONG_WAY -> AuraConfig.GRAVITY_WRONG_COOLDOWN_TICKS;
				case MOON -> AuraConfig.GRAVITY_MOON_COOLDOWN_TICKS;
				// Mage spells have no cooldown: Mage gates them with mana and MAGE_CAST_DELAY_TICKS
				case ARCANE_BOLT, ARCANE_RAY, ARCANE_BARRIER, ARCANE_ORB, LAST_PRISM, MENDING_BOLT, PURIFY, SPIRIT_TETHER, BLOOM_ORB,
						CHRONO_BOLT, TIME_SKIP, DELAY, TEMPO_FIELD, RUNE_WHIP, WAR_CRY, RUNE_WALL, RUNE_BOULDER, HEX_BOLT, NO_CLIP, CHEAT_DEATH, THEFT, ELEMENT_BOLT, PAGE_TURN, KEEP, CONJURE,
						SOUL_BOLT, POUNCE, BONE_WARD, RAISE,
						BLOOD_LANCE, BLOOD_BOIL, BLOOD_WARD, BLOOD_PACT -> 0;
				case NOTHING_BUT_LIGHT, ECLIPSE, TIDAL_ASCENSION, PHOENIX, TEMPEST, PERMAFROST, OVERGROWTH, JUDGEMENT, TECTONIC_RIFT, SUNBURST, BLOOD_MOON, SINGULARITY, SANCTUM, STOPPED_CLOCK, AEGIS, FORBIDDEN_RITE, WILD_ROLL, SOUL_RITUAL, BORROWED_TIME, THOUSAND_BLADES, AVALANCHE, HOUSE_RULES, SANDSTORM, EVERYWHERE_AT_ONCE, SHROOM_TITAN, ONE_MORE_TIME, WILD_HUNT, LAST_STOP, RE_ENTRY ->
						AuraConfig.ULTIMATE_COOLDOWN_SECONDS * 20;
				default -> 0;
			};
		}

		/** True if this ability has its own rebindable key (Phantom Step uses sneak, Double Jump uses jump). */
		public boolean hasKey() {
			return KEY_ORDER.contains(this);
		}
	}

	/** 1 -> "I", 2 -> "II" ... for effect levels in descriptions. */
	static String roman(int n) {
		String[] r = {"0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	/** 5.0 -> "5", 2.5 -> "2.5" for damage numbers in descriptions. */
	public static String fmt(float f) {
		return f == Math.round(f) ? String.valueOf(Math.round(f)) : String.valueOf(f);
	}

	/** The actives that are triggered by an "Ability N" key (the rest use jump or sneak). */
	public static final List<Ability> KEY_ORDER =
			List.of(Ability.SHOCKWAVE, Ability.VANISH, Ability.DASH, Ability.SUPER_WIND_CHARGE,
					Ability.HEALING_TIDE, Ability.FIREBALL, Ability.HEAT_WAVE, Ability.FIRE_BENDING, Ability.ABYSSAL_BUBBLE,
					Ability.ICE_SPIKE, Ability.VINE_HOOK, Ability.ENTANGLEMENT, Ability.VERDANT_VIPER,
					Ability.THUNDERBOLT, Ability.CHIDORI, Ability.SONIC_BLOSSOM, Ability.LISTENING_TREE, Ability.ABYSSAL_GRASP,
					Ability.PILLAR_LIFT, Ability.BOULDER_TOSS, Ability.QUAKE, Ability.RADIANT_PULSE, Ability.SOLAR_FLASH, Ability.PRISM_BEAM,
					Ability.HEMORRHAGE, Ability.BLOOD_TETHER, Ability.CRIMSON_SACRIFICE, Ability.VOID_PULL, Ability.RIFT_STEP, Ability.NULL_ORB,
					Ability.ARCANE_RAY, Ability.ARCANE_BARRIER, Ability.ARCANE_ORB, Ability.PURIFY, Ability.SPIRIT_TETHER, Ability.BLOOM_ORB,
					Ability.TIME_SKIP, Ability.DELAY, Ability.TEMPO_FIELD, Ability.WAR_CRY, Ability.RUNE_WALL, Ability.RUNE_BOULDER,
					Ability.NO_CLIP, Ability.CHEAT_DEATH, Ability.THEFT, Ability.PAGE_TURN, Ability.KEEP, Ability.CONJURE,
					Ability.POUNCE, Ability.BONE_WARD, Ability.RAISE, Ability.BLOOD_BOIL, Ability.BLOOD_WARD, Ability.BLOOD_PACT,
					Ability.METAL_CABLE, Ability.SHARD_VOLLEY, Ability.IRON_GRIP, Ability.GLIDE, Ability.SKATE_SLASH, Ability.SLICK, Ability.KINDLE, Ability.CALL_FIRE, Ability.STREAK, Ability.DRAW, Ability.SLEEVE, Ability.PICK_A_CARD,
					Ability.SAND_SLIP, Ability.SAND_BLAST, Ability.SAND_WALL, Ability.MARKED_KNIFE, Ability.FLASH, Ability.DIVERT, Ability.PUFFBALL, Ability.HIJACK, Ability.TRAP_CAP, Ability.PRIME, Ability.CLICK, Ability.SEEKER,
					Ability.LEAVE_BODY, Ability.SOUL_PUNCH, Ability.LAST_KILL, Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY, Ability.SHIFT, Ability.WRONG_WAY, Ability.MOON);

	/** /aura lock all is on (mirror of AuraState.allLocked, set on server start and by the command). */
	public static boolean allLocked = false;

	/** Abilities switched off in the server config (ABILITIES_ENABLED in the aurapoints-*.json files). */
	public static final java.util.Set<Ability> DISABLED = java.util.EnumSet.noneOf(Ability.class);

	/**
	 * The aura has it, it isn't switched off, and - for ACTIVE abilities - the player bought
	 * it in /aura shop. Passives come free with the aura. Every ability check goes through here.
	 */
	public static boolean hasAbility(AuraPlayerData data, Ability ability) {
		// a Black Mage casting what Theft took: that one ability works for now (BlackMage ends the borrow)
		if (data.borrowed != null && data.borrowed == ability) return data.aura != null && !data.locked && !allLocked && !DISABLED.contains(ability);
		// an Ultimate: the aura's own, and awakened
		if (Ultimates.auraOf(ability) != null) {
			return data.aura != null && !data.locked && !allLocked && Ultimates.of(data.aura, Branch.current(data)) == ability && data.awakened.contains(data.aura)
					&& !DISABLED.contains(ability);
		}
		return data.aura != null && !data.locked && !allLocked && data.aura.has(ability, Branch.current(data)) && !DISABLED.contains(ability)
				&& (!ability.active || data.owned.contains(ability) || data.trialKit);
	}

	// ---------------------------------------------------------------
	// Cooldowns. Kept in memory on purpose: server tick counters restart
	// from zero on every boot, so persisted timestamps would leave an
	// ability stuck on cooldown after a restart.
	// ---------------------------------------------------------------

	private static final Map<UUID, EnumMap<Ability, Long>> LAST_USE = new HashMap<>();
	/** A longer (or shorter) cooldown for the current use only, e.g. Dash after a Shadow Dive. */
	private static final Map<UUID, EnumMap<Ability, Integer>> LENGTH_OVERRIDE = new HashMap<>();

	/** Ticks left of the ability's running cooldown (0 = ready), also while cooldowns are switched off. */
	public static int cooldownLeft(ServerPlayer player, Ability ability, long now) {
		return (int) cooldownLeft(player, ability, ability.cooldownTicks(), now);
	}

	private static long cooldownLeft(ServerPlayer player, Ability ability, int cooldownTicks, long now) {
		EnumMap<Ability, Long> map = LAST_USE.get(player.getUUID());
		if (map == null || !map.containsKey(ability)) return 0;
		long since = now - map.get(ability);
		if (since < 0) return 0; // tick counter went backwards (server restart) - treat as ready
		EnumMap<Ability, Integer> overrides = LENGTH_OVERRIDE.get(player.getUUID());
		if (overrides != null && overrides.containsKey(ability)) cooldownTicks = overrides.get(ability);
		return Math.max(0, cooldownTicks - since);
	}

	public static void markUsed(ServerPlayer player, Ability ability, long now) {
		// a stolen cast (Theft): no cooldown, no stats or datapack hooks for the thief
		if (WaveEcho.on() || BlackMage.borrowUsed(player, ability, now)) return;
		com.toast.aurapoints.AuraHooks.abilityUsed(player, ability);
		LAST_USE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, now);
		EnumMap<Ability, Integer> overrides = LENGTH_OVERRIDE.get(player.getUUID());
		if (overrides != null) overrides.remove(ability);
		int ticks = ability.cooldownTicks();
		int flowed = com.toast.aurapoints.arena.Waves.cooldown(player, ability, com.toast.aurapoints.weather.Storms.cooldown(player, flowCooldown(player, Mastery.cooldown(player, Branch.cooldown(player, ability, ticks)))));
		if (flowed != ticks) LENGTH_OVERRIDE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, flowed);
		if (!cooldownsDisabled(player)) NetworkHandler.sendCooldown(player, ability, flowed);
	}

	/** 0 out of the wet, else Flow's share for rain or water (0..1 for reductions). */
	private static double flowShare(ServerPlayer player, double rain, double water) {
		if (!player.isInWaterOrRain()) return 0;
		if (player.getServer() == null || !hasAbility(com.toast.aurapoints.data.AuraState.get(player.getServer()).getOrCreate(player.getUUID()), Ability.FLOW)) return 0;
		return Math.max(0.0, player.isInWater() ? water : rain);
	}

	/** A cooldown of {@code ticks}, shortened by Flow while in rain or water. */
	public static int flowCooldown(ServerPlayer player, int ticks) {
		double share = Math.min(1.0, flowShare(player, AuraConfig.FLOW_RAIN_COOLDOWN_REDUCTION, AuraConfig.FLOW_WATER_COOLDOWN_REDUCTION));
		return share <= 0 ? ticks : (int) Math.round(ticks * (1.0 - share));
	}

	/** Damage this Flow player deals, raised while they stand in rain or water. */
	public static float flowDamage(ServerPlayer attacker, float damage) {
		double bonus = flowShare(attacker, AuraConfig.FLOW_RAIN_DAMAGE_BONUS, AuraConfig.FLOW_WATER_DAMAGE_BONUS);
		return bonus <= 0 ? damage : (float) (damage * (1.0 + bonus));
	}

	/** Restarts an ability's cooldown now with a custom length (and tells the HUD). */
	public static void startCooldown(ServerPlayer player, Ability ability, int ticks, long now) {
		if (WaveEcho.on() || BlackMage.borrowUsed(player, ability, now)) return;
		com.toast.aurapoints.AuraHooks.abilityUsed(player, ability);
		if (cooldownsDisabled(player)) return;
		ticks = com.toast.aurapoints.arena.Waves.cooldown(player, ability, com.toast.aurapoints.weather.Storms.cooldown(player, flowCooldown(player, Mastery.cooldown(player, ticks))));
		LAST_USE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, now);
		LENGTH_OVERRIDE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, ticks);
		NetworkHandler.sendCooldown(player, ability, ticks);
	}

	/**
	 * Makes sure {@code ability} is on cooldown for at least {@code ticks} more (a longer running one is kept).
	 * Not a use: no datapack hook, no Flow shortening.
	 */
	public static void atLeastCooldown(ServerPlayer player, Ability ability, int ticks, long now) {
		if (WaveEcho.on() || cooldownsDisabled(player) || ticks <= 0) return;
		if (cooldownLeft(player, ability, ability.cooldownTicks(), now) >= ticks) return;
		LAST_USE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, now);
		LENGTH_OVERRIDE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, ticks);
		NetworkHandler.sendCooldown(player, ability, ticks);
	}

	/** Ticks left on the ability's main cooldown (0 when ready or while cooldowns are off). */
	public static int cooldownTicksLeft(ServerPlayer player, Ability ability, long now) {
		if (cooldownsDisabled(player)) return 0;
		return (int) Math.min(Integer.MAX_VALUE, cooldownLeft(player, ability, ability.cooldownTicks(), now));
	}

	/**
	 * Puts the ability's main cooldown at exactly {@code ticks} from now (0 or less = ready) and tells the HUD.
	 * Not a use: no datapack hook, no Flow shortening. Used by the aura_cd_* scoreboards.
	 */
	public static void setCooldown(ServerPlayer player, Ability ability, int ticks, long now) {
		if (cooldownsDisabled(player)) return;
		if (ticks <= 0) {
			EnumMap<Ability, Long> uses = LAST_USE.get(player.getUUID());
			if (uses != null) uses.remove(ability);
			EnumMap<Ability, Integer> overrides = LENGTH_OVERRIDE.get(player.getUUID());
			if (overrides != null) overrides.remove(ability);
			NetworkHandler.sendCooldown(player, ability, 0);
			return;
		}
		LAST_USE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, now);
		LENGTH_OVERRIDE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class)).put(ability, ticks);
		NetworkHandler.sendCooldown(player, ability, ticks);
	}

	/** True while /aura cooldowns off is in effect, or for this player in the arena's training grounds with their cooldowns off. */
	/**
	 * A hold or charge time limit ({@code ticks}) that does not apply while cooldowns are off (the command or the arena),
	 * so Time Skip can run and a charge can be held for as long as you like (ticket #25).
	 */
	public static int holdLimit(ServerPlayer player, int ticks) {
		return cooldownsDisabled(player) ? Integer.MAX_VALUE : ticks;
	}

	public static boolean cooldownsDisabled(ServerPlayer player) {
		MinecraftServer server = player.getServer();
		if (server == null) return false;
		return com.toast.aurapoints.data.AuraState.get(server).cooldownsDisabled || com.toast.aurapoints.arena.Arena.freeCooldowns(player);
	}

	/** Nothing counts toward the Aura Trials, stunts or ability hooks: cooldowns off for everyone, or anywhere in the arena. */
	public static boolean progressPaused(ServerPlayer player) {
		MinecraftServer server = player.getServer();
		if (server == null) return true;
		return com.toast.aurapoints.data.AuraState.get(server).cooldownsDisabled || com.toast.aurapoints.arena.Arena.in(player);
	}

	/** Like {@link #clearCooldowns}, but a cooling Ultimate keeps cooling (Wave Survival, between waves). */
	public static void clearNormalCooldowns(ServerPlayer player) {
		EnumMap<Ability, Long> uses = LAST_USE.get(player.getUUID());
		if (uses != null) uses.keySet().removeIf(a -> Ultimates.auraOf(a) == null);
		EnumMap<Ability, Integer> lengths = LENGTH_OVERRIDE.get(player.getUUID());
		if (lengths != null) lengths.keySet().removeIf(a -> Ultimates.auraOf(a) == null);
		EXTRA.remove(player.getUUID());
	}

	/** Forgets this player's running cooldowns (the caller re-syncs their HUD). */
	public static void clearCooldowns(ServerPlayer player) {
		LAST_USE.remove(player.getUUID());
		LENGTH_OVERRIDE.remove(player.getUUID());
		EXTRA.remove(player.getUUID());
	}

	/** Forgets every running cooldown (used when cooldowns are switched off or back on). */
	public static void clearAllCooldowns() {
		LAST_USE.clear();
		LENGTH_OVERRIDE.clear();
		EXTRA.clear();
	}

	/**
	 * Extra cooldowns an ability can have next to its main one, fully apart from it:
	 * FLIGHT - the flight set: Dash (tap and hold) and Double Jump while gliding with an elytra. Using them never touches the ground cooldowns, so a ground launch
	 *          can be followed by an elytra boost right away, and swapping the elytra resets nothing.
	 * LAUNCH - Wind's launch (hold Dash), so it doesn't lock the normal Dash.
	 */
	public enum Slot { FLIGHT, LAUNCH }

	/** player -> slot -> ability -> {start tick, length} */
	private static final Map<UUID, EnumMap<Slot, EnumMap<Ability, long[]>>> EXTRA = new HashMap<>();

	static boolean checkCooldown(ServerPlayer player, Ability ability, Slot slot, long now) {
		if (WaveEcho.on() || BlackMage.borrowing(player, ability)) return true;
		if (cooldownsDisabled(player)) return true;
		var slots = EXTRA.get(player.getUUID());
		long[] cd = slots == null || !slots.containsKey(slot) ? null : slots.get(slot).get(ability);
		if (cd == null || now < cd[0]) return true; // tick counter went backwards - treat as ready
		long left = cd[1] - (now - cd[0]);
		if (left > 0) {
			String what = slot == Slot.FLIGHT ? ability.displayName + " (flight)" : "Launch";
			player.displayClientMessage(
					Component.literal(String.format(java.util.Locale.ROOT, "%s on cooldown: %.1fs left", what, left / 20.0))
							.withStyle(ChatFormatting.GRAY), true);
			return false;
		}
		return true;
	}

	static void startCooldown(ServerPlayer player, Ability ability, Slot slot, int ticks, long now) {
		if (WaveEcho.on() || BlackMage.borrowUsed(player, ability, now)) return;
		com.toast.aurapoints.AuraHooks.abilityUsed(player, ability);
		if (cooldownsDisabled(player)) return;
		ticks = com.toast.aurapoints.arena.Waves.cooldown(player, ability, ticks);
		EXTRA.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Slot.class))
				.computeIfAbsent(slot, k -> new EnumMap<>(Ability.class)).put(ability, new long[]{now, ticks});
		NetworkHandler.sendCooldown(player, ability, slot, ticks);
	}

	public static boolean checkCooldown(ServerPlayer player, Ability ability, int cooldownTicks, long now) {
		if (WaveEcho.on() || cooldownsDisabled(player) || BlackMage.borrowing(player, ability)) return true;
		long left = cooldownLeft(player, ability, cooldownTicks, now);
		if (left > 0) {
			player.displayClientMessage(
					Component.literal(String.format(java.util.Locale.ROOT, "%s on cooldown: %.1fs left", ability.displayName, left / 20.0))
							.withStyle(ChatFormatting.GRAY), true);
			return false;
		}
		return true;
	}

	/** Quiet check (no message): is the ability's normal cooldown still running? */
	public static boolean onCooldown(ServerPlayer player, Ability ability, long now) {
		return !cooldownsDisabled(player) && !BlackMage.borrowing(player, ability) && cooldownLeft(player, ability, ability.cooldownTicks(), now) > 0;
	}

	/** Dispatches a key press to the matching active ability (its normal cast). Returns true if it fired. */
	public static boolean tryActivate(ServerPlayer player, Ability ability, long now) {
		return tryActivate(player, ability, now, CastMode.TAP);
	}

	/** The ability's cast for {@code mode}: SNEAK and CHARGED go to {@link Casts} when the ability has that cast, else the normal one fires. */
	public static boolean tryActivate(ServerPlayer player, Ability ability, long now, CastMode mode) {
		// on the duel pads before "FIGHT!", or knocked out
		if (com.toast.aurapoints.arena.Duel.holdsStill(player)) return false;
		// a stolen cast (Black Mage) is one cast: once used, its key can't start it again
		if (BlackMage.borrowSpent(player, ability)) return false;
		// steering a viper: the only key that works is the viper's own (to call it back); entangled: none
		if (VerdantViper.isSteering(player) && ability != Ability.VERDANT_VIPER) return false;
		if (Entanglement.isEntangled(player)) return false;
		// Incandescent: burnt out, or too hot to pay for another cast
		if (Incandescent.refuses(player, ability)) return false;
		// Spirit: out of the body, a ghost, or at the head of the hunt
		if (Spirit.refuses(player, ability)) return false;
		// Redstone: the part it comes from was knocked off
		if (Redstone.refuses(player, ability)) return false;
		// Gravity: nobody casts from up in the sky
		if (Gravity.refuses(player)) return false;
		// a mastered aura's abilities go off with more particles
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(player);
		// a chain link can name the cast (ice_spike:sneak)
		CastMode chainMode = Chains.castMode;
		Chains.castMode = mode != CastMode.TAP && CastMode.has(ability, mode) ? mode : CastMode.TAP;
		try {
			markOnly = false;
			boolean fired = activate(player, ability, now, mode);
			boolean cast = fired && !markOnly;
			markOnly = false;
			if (cast && !BlackMage.borrowing(player, ability)) {
				Chains.onPressed(player, ability, Chains.castMode);
				Incandescent.casted(player, ability);
				Trigger.casted(player);
				com.toast.aurapoints.arena.AuraTrial.onPressed(player, ability, Chains.castMode);
				com.toast.aurapoints.arena.ComboTrainer.onCast(player, ability, Chains.castMode);
				if (Chains.castMode == CastMode.TAP) WaveEcho.pressed(player, ability);
			}
			return fired;
		} finally {
			AuraFx.boost = boost;
			Chains.castMode = chainMode;
		}
	}

	/**
	 * A key let go: the hold, channel or charge {@code ability} started ends (moved out of NetworkHandler in 5.81.0 so the
	 * Black Mage's Theft can let go of a stolen ability the same way).
	 */
	public static void release(ServerPlayer player, Ability ability, long now) {
		if (ability == Ability.ABYSSAL_BUBBLE) {
			AbyssalBubble.release(player, now);
		} else if (ability == Ability.ICE_SPIKE) {
			IceSpike.release(player, now);
		} else if (ability == Ability.CHIDORI) {
			Chidori.release(player, now);
		} else if (ability == Ability.ABYSSAL_GRASP) {
			Resonance.graspRelease(player, now);
		} else if (ability == Ability.PRISM_BEAM) {
			Light.beamRelease(player, now);
		} else if (ability == Ability.ARCANE_RAY) {
			Mage.rayRelease(player, now);
		} else if (ability == Ability.ARCANE_ORB || ability == Ability.BLOOM_ORB) {
			Mage.orbRelease(player, now);
		} else if (ability == Ability.PURIFY) {
			Healer.purifyRelease(player, now);
		} else if (ability == Ability.SPIRIT_TETHER) {
			Healer.tetherRelease(player, now);
		} else if (ability == Ability.TIME_SKIP) {
			Chronomancer.skipRelease(player, now);
		} else if (ability == Ability.DELAY) {
			Chronomancer.delayRelease(player, now);
		} else if (ability == Ability.TEMPO_FIELD) {
			Chronomancer.fieldRelease(player, now);
		} else if (ability == Ability.WAR_CRY) {
			Warden.cryRelease(player, now);
		} else if (ability == Ability.RUNE_WALL) {
			Warden.barrierRelease(player, now);
		} else if (ability == Ability.RUNE_BOULDER) {
			Warden.orbRelease(player, now);
		} else if (ability == Ability.NO_CLIP) {
			BlackMage.noClipRelease(player, now);
		} else if (ability == Ability.CHEAT_DEATH) {
			BlackMage.barrierRelease(player, now);
		} else if (ability == Ability.THEFT) {
			BlackMage.theftRelease(player, now);
		} else if (ability == Ability.CONJURE) {
			Elementalist.conjureRelease(player, now);
		} else if (ability == Ability.RAISE) {
			Summoner.raiseRelease(player, now);
		} else if (ability == Ability.PRIME) {
			Trigger.release(player, now);
		}
	}

	/** Set by a press that worked but is no cast (Rift Anchor's mark): no chain, Aura Trial or Combo Trainer step. */
	static boolean markOnly;

	/** The Echo blessing (WaveEcho): the normal cast once more; only called while an echo is on. */
	static void echo(ServerPlayer player, Ability ability) {
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(player);
		try {
			// not the Heat Wave key: with a charged flame in hand that would be the Inferno Slam
			if (ability == Ability.HEAT_WAVE) heatWave(player, false);
			else activate(player, ability, player.getServer().getTickCount(), CastMode.TAP);
		} finally {
			AuraFx.boost = boost;
			markOnly = false;
		}
	}

	private static boolean activate(ServerPlayer player, Ability ability, long now, CastMode mode) {
		if (mode != CastMode.TAP && CastMode.has(ability, mode)) return Casts.activate(player, ability, now, mode);
		return switch (ability) {
			case SHOCKWAVE -> tryShockwave(player, now);
			case VANISH -> tryVanish(player, now);
			// a Dash press right after a Dash, high in the air, becomes the Shadow Dive instead
			case DASH -> DashDive.tryDive(player, now) || tryDash(player, now);
			case SUPER_WIND_CHARGE -> trySuperWindCharge(player, now);
			case HEALING_TIDE -> tryHealingTide(player, now);
			case FIREBALL -> tryFireball(player, now);
			case HEAT_WAVE -> tryHeatWave(player, now);
			case FIRE_BENDING -> FireBending.press(player, now);
			case ABYSSAL_BUBBLE -> AbyssalBubble.press(player, now);
			case ICE_SPIKE -> IceSpike.press(player, now);
			case VINE_HOOK -> VineHook.press(player, now);
			case ENTANGLEMENT -> Entanglement.press(player, now);
			case VERDANT_VIPER -> VerdantViper.press(player, now);
			case THUNDERBOLT -> Thunderbolt.press(player, now);
			case CHIDORI -> Chidori.press(player, now);
			case SONIC_BLOSSOM -> Resonance.plantBlossom(player, now);
			case LISTENING_TREE -> Resonance.plantTree(player, now);
			case ABYSSAL_GRASP -> Resonance.grasp(player, now);
			case PILLAR_LIFT -> Earth.pillar(player, now);
			case BOULDER_TOSS -> Earth.boulder(player, now);
			case QUAKE -> Earth.quake(player, now);
			case RADIANT_PULSE -> Light.pulse(player, now);
			case SOLAR_FLASH -> Light.flash(player, now);
			case PRISM_BEAM -> Light.beam(player, now);
			case HEMORRHAGE -> Blood.hemorrhage(player, now);
			case BLOOD_TETHER -> Blood.tether(player, now);
			case CRIMSON_SACRIFICE -> Blood.sacrifice(player, now);
			case ARCANE_BOLT -> Mage.boltPress(player, now);
			case ARCANE_RAY -> Mage.rayPress(player, now);
			case ARCANE_BARRIER -> Mage.barrier(player, now);
			case ARCANE_ORB -> Mage.orbPress(player, now, false);
			case PURIFY -> Healer.purifyPress(player, now);
			case SPIRIT_TETHER -> Healer.tetherPress(player, now);
			case BLOOM_ORB -> Mage.orbPress(player, now, true);
			case TIME_SKIP -> Chronomancer.skipPress(player, now);
			case DELAY -> Chronomancer.delayPress(player, now);
			case TEMPO_FIELD -> Chronomancer.fieldPress(player, now);
			case WAR_CRY -> Warden.cryPress(player, now);
			case RUNE_WALL -> Warden.barrierPress(player, now);
			case RUNE_BOULDER -> Warden.orbPress(player, now);
			case NO_CLIP -> BlackMage.noClipPress(player, now);
			case CHEAT_DEATH -> BlackMage.barrierPress(player, now);
			case THEFT -> BlackMage.theftPress(player, now);
			case PAGE_TURN -> Elementalist.pagePress(player, now);
			case KEEP -> Elementalist.keepPress(player, now);
			case CONJURE -> Elementalist.conjurePress(player, now);
			case POUNCE -> Summoner.pouncePress(player, now);
			case BONE_WARD -> Summoner.wardPress(player, now);
			case RAISE -> Summoner.raisePress(player, now);
			case BLOOD_BOIL -> BloodMage.boilPress(player, now);
			case BLOOD_WARD -> BloodMage.wardPress(player, now);
			case BLOOD_PACT -> BloodMage.pactPress(player, now);
			case VOID_PULL -> VoidAura.pull(player, now);
			case RIFT_STEP -> VoidAura.riftStep(player, now);
			case NULL_ORB -> VoidAura.nullOrb(player, now);
			case METAL_CABLE -> Ironbound.cable(player, now, CastMode.TAP);
			case SHARD_VOLLEY -> Ironbound.volley(player, now, CastMode.TAP);
			case IRON_GRIP -> Ironbound.grip(player, now, CastMode.TAP);
			case GLIDE -> Skater.glide(player, now);
			case SKATE_SLASH -> SkateMoves.slash(player, now);
			case SLICK -> SkateMoves.slick(player, now);
			case KINDLE -> Incandescent.kindle(player, now);
			case CALL_FIRE -> Incandescent.callFire(player, now);
			case STREAK -> Incandescent.streak(player, now);
			case PRIME -> Trigger.prime(player, now);
			case CLICK -> Trigger.click(player, now);
			case SEEKER -> Trigger.seeker(player, now);
			case MARKED_KNIFE -> Flash.knife(player, now);
			case FLASH -> Flash.flash(player, now);
			case DIVERT -> Flash.divert(player, now);
			case PUFFBALL -> Spore.puffball(player, now);
			case HIJACK -> Spore.hijack(player, now);
			case TRAP_CAP -> Spore.trapCap(player, now);
			case DRAW -> Fate.press(player, now, CastMode.TAP);
			case SLEEVE -> Fate.sleeve(player, now, CastMode.TAP);
			case PICK_A_CARD -> Fate.third(player, now, CastMode.TAP);
			case SAND_SLIP -> Sand.slip(player, now, CastMode.TAP);
			case SAND_BLAST -> Sand.blast(player, now, CastMode.TAP);
			case SAND_WALL -> Sand.wall(player, now, CastMode.TAP);
			case LEAVE_BODY -> Spirit.leaveBody(player, now, CastMode.TAP);
			case SOUL_PUNCH -> Spirit.soulPunch(player, now, CastMode.TAP);
			case LAST_KILL -> Spirit.lastKill(player, now, CastMode.TAP);
			case KICK_OFF -> Redstone.boots(player, now, CastMode.TAP);
			case PISTON_FIST -> Redstone.fist(player, now, CastMode.TAP);
			case VOLLEY -> Redstone.pack(player, now, CastMode.TAP);
			case SHIFT -> Gravity.shift(player, now, CastMode.TAP);
			case WRONG_WAY -> Gravity.wrongWay(player, now, CastMode.TAP);
			case MOON -> Gravity.moon(player, now, CastMode.TAP);
			default -> false;
		};
	}

	// ---------------------------------------------------------------
	// Passives
	// ---------------------------------------------------------------

	private static final int BLOOD_RED = 0xB0121B;
	/** Hot yellow embers for Heat Wave. */
	private static final int EMBER_YELLOW = 0xFFC23A;
	/** Shockwave's spray: hard and white-blue. */
	private static final int SPRAY_WHITE = 0xDDF4FF;
	/** Healing Tide: soft teal-green. */
	private static final int TIDE_TEAL = 0x3EE6B0;
	private static final int IRON_GREY = 0xC8CDD2;

	/** Mobs only: hitting another player never heals. */
	public static void applyLifesteal(ServerPlayer attacker, LivingEntity victim, float damageDealt) {
		if (victim instanceof net.minecraft.world.entity.player.Player) return;
		float healAmount = damageDealt * AuraConfig.LIFESTEAL_FRACTION;
		if (healAmount <= 0) return;
		attacker.heal(healAmount);
		if (healAmount >= 0.5f && AuraFx.ready(attacker, "lifesteal_fx", 10)) {
			NetworkHandler.sendFx(attacker, com.toast.aurapoints.network.FxPacket.LIFESTEAL, Math.round(healAmount * 10), "");
		}

		// A thin red stream from the victim into the attacker.
		if (healAmount >= 0.5f && AuraFx.ready(attacker, "lifesteal", 5)) {
			AuraFx.line(attacker.serverLevel(), AuraFx.chest(victim), AuraFx.chest(attacker),
					AuraFx.dust(BLOOD_RED, 0.8f), 8);
		}
	}

	public static final ResourceLocation BERSERKER_MODIFIER_ID =
			ResourceLocation.fromNamespaceAndPath("aurapoints", "berserker");

	/** Berserker's current damage multiplier from the player's health (1.0 at full health). */
	public static double berserkerMultiplier(ServerPlayer player) {
		float healthFraction = player.getMaxHealth() > 0 ? player.getHealth() / player.getMaxHealth() : 1.0f;
		double missingFraction = Math.max(0.0, Math.min(1.0, 1.0 - healthFraction));
		return 1.0 + missingFraction * (AuraConfig.BERSERKER_MAX_DAMAGE_MULTIPLIER - 1.0);
	}

	/** Re-applies the Berserker attack-damage modifier from current health. Pass false to clear it. */
	public static void refreshBerserkerModifier(ServerPlayer player, boolean hasAbility) {
		var attributeInstance = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attributeInstance == null) return;

		attributeInstance.removeModifier(BERSERKER_MODIFIER_ID);
		if (!hasAbility) return;

		double bonusFraction = berserkerMultiplier(player) - 1.0;
		if (bonusFraction <= 0.0001) return;

		attributeInstance.addTransientModifier(new AttributeModifier(
				BERSERKER_MODIFIER_ID, bonusFraction, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));

		// Below half health the rage shows: embers and red sparks around the player.
		if (bonusFraction >= (AuraConfig.BERSERKER_MAX_DAMAGE_MULTIPLIER - 1.0) * 0.5) {
			ServerLevel level = player.serverLevel();
			AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(),
					AuraFx.dust(BLOOD_RED, 1.0f), 4, 0.35, 0.0);
			AuraFx.burst(level, player.getX(), player.getY() + 0.8, player.getZ(), ParticleTypes.SMALL_FLAME, 2, 0.3, 0.01);
		}
	}

	public static void applyBloodrush(ServerPlayer killer) {
		killer.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
				AuraConfig.BLOODRUSH_DURATION_TICKS, AuraConfig.BLOODRUSH_AMPLIFIER, false, true, true));
		killer.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED,
				AuraConfig.BLOODRUSH_DURATION_TICKS, AuraConfig.BLOODRUSH_AMPLIFIER, false, true, true));

		ServerLevel level = killer.serverLevel();
		AuraFx.helix(killer, AuraFx.dust(BLOOD_RED, 1.2f), 20, 0.8, 2.2);
		AuraFx.burst(level, killer.getX(), killer.getY() + 1.0, killer.getZ(), ParticleTypes.DAMAGE_INDICATOR, 10, 0.4, 0.1);
		AuraFx.sound(level, killer, AuraSounds.RAVAGER_ROAR.value(), 0.5f, 1.6f);
		AuraFx.sound(level, killer, AuraSounds.WARDEN_HEARTBEAT.value(), 1.0f, 1.3f);
		AuraFx.trail(killer, AuraFx.dust(BLOOD_RED, 0.9f), 2, AuraConfig.BLOODRUSH_DURATION_TICKS);
		AuraStats.add(killer, AuraStats.BLOODRUSH_TRIGGERS, 1);
	}

	/** Fireborn: every fire damage type except lava (fire, campfire, burning, magma blocks, fireballs). */
	public static boolean fireborn(net.minecraft.world.damagesource.DamageSource source) {
		return source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) && !source.is(net.minecraft.world.damagesource.DamageTypes.LAVA);
	}

	/** Leviathan: recent hits taken per player ({stacks, tick of the last hit}). */
	private static final Map<UUID, long[]> IRON_STACKS = new HashMap<>();

	/** The Iron Skin share of the next hit: the base 20%, Tidecaller's thinner one, or Leviathan's with a stack per recent hit. */
	public static float ironSkinReduction(ServerPlayer victim) {
		Branch b = Branch.current(victim);
		if (b == Branch.TIDECALLER) return AuraConfig.WATER_TIDECALLER_IRON_SKIN_REDUCTION;
		float r = AuraConfig.IRON_SKIN_DAMAGE_REDUCTION;
		if (b == Branch.LEVIATHAN) r += AuraConfig.WATER_LEVIATHAN_STACK_BONUS * ironStacks(victim);
		return Math.min(0.9f, r);
	}

	/** How many Leviathan stacks the player holds right now. */
	public static int ironStacks(ServerPlayer p) {
		long[] s = IRON_STACKS.get(p.getUUID());
		if (s == null || p.getServer() == null) return 0;
		return p.getServer().getTickCount() - s[1] > Math.max(1, AuraConfig.WATER_LEVIATHAN_STACK_TICKS) ? 0 : (int) s[0];
	}

	public static float applyIronSkinReduction(ServerPlayer victim, float incomingDamage) {
		float out = incomingDamage * (1.0f - ironSkinReduction(victim));
		if (Branch.is(victim, Branch.LEVIATHAN) && victim.getServer() != null) {
			int stacks = Math.min(Math.max(1, AuraConfig.WATER_LEVIATHAN_MAX_STACKS), ironStacks(victim) + 1);
			IRON_STACKS.put(victim.getUUID(), new long[]{stacks, victim.getServer().getTickCount()});
		}
		return out;
	}

	/** Iron flakes and a clank when Iron Skin soaks up a hit. */
	public static void ironSkinFx(ServerPlayer victim) {
		if (!AuraFx.ready(victim, "iron_skin", 10)) return;
		ServerLevel level = victim.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		AuraFx.burst(level, c.x, c.y, c.z, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.IRON_INGOT)), 8, 0.3, 0.08);
		AuraFx.burst(level, c.x, c.y, c.z, AuraFx.dust(IRON_GREY, 1.0f), 6, 0.4, 0.0);
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
				AuraSounds.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.7f, 1.5f);
	}

	/** Soul burst on the victim when Executioner lands; flames on top when it stacks with Berserker. */
	public static void executionerFx(ServerPlayer attacker, LivingEntity victim, boolean combo) {
		AuraStats.add(attacker, AuraStats.EXECUTIONER_HITS, 1);
		AuraStunts.executionerHit(attacker, victim);
		if (!AuraFx.ready(attacker, "executioner", 4)) return;
		ServerLevel level = attacker.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.SCULK_SOUL, 4, 0.3, 0.04);
		AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.DAMAGE_INDICATOR, 5, 0.3, 0.1);
		AuraFx.sound(level, victim, AuraSounds.PLAYER_ATTACK_CRIT.value(), 0.9f, 0.6f);
		if (combo) {
			AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.FLAME, 14, 0.35, 0.06);
			AuraFx.sound(level, victim, AuraSounds.BLAZE_SHOOT.value(), 0.5f, 1.2f);
		}
	}

	/** An effective (elemental advantage) hit: the attacker's aura bursts on the victim, and the attacker is told. */
	public static void effectiveFx(ServerPlayer attacker, ServerPlayer victim, AuraType aura) {
		if (!AuraFx.ready(attacker, "effective", 10)) return;
		Vec3 c = AuraFx.chest(victim);
		AuraFx.burst(attacker.serverLevel(), c.x, c.y, c.z, AuraFx.dust(AuraLabel.accent(aura), 1.3f), 10, 0.35, 0.0);
		AuraFx.burst(attacker.serverLevel(), c.x, c.y, c.z, ParticleTypes.CRIT, 6, 0.3, 0.2);
		attacker.displayClientMessage(Component.literal("✦ Effective! ✦").withStyle(style -> style.withColor(AuraLabel.accent(aura)).withBold(true)), true);
	}

	/** A gust bursting off the target when a gliding Gale Rider hits it. */
	public static void galeRiderHitFx(ServerPlayer attacker, LivingEntity victim) {
		AuraStats.add(attacker, AuraStats.GALE_RIDER_HITS, 1);
		if (!AuraFx.ready(attacker, "gale_rider", 4)) return;
		ServerLevel level = attacker.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.GUST, 1, 0.0, 0.0);
		AuraFx.burst(level, c.x, c.y, c.z, ParticleTypes.CLOUD, 10, 0.4, 0.05);
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
				AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.5f, 1.3f);
	}

	/** Called every server tick: a Gale Rider gliding with an elytra leaves a wind trail. */
	public static void galeRiderGlideFx(ServerPlayer player, long now) {
		if (!player.isFallFlying() || now % 2 != 0) return;
		ServerLevel level = player.serverLevel();
		AuraFx.burst(level, player.getX(), player.getY() + 0.4, player.getZ(), AuraFx.dust(AuraType.WIND.rgb, 1.3f), 2, 0.2, 0.0);
		AuraFx.burst(level, player.getX(), player.getY() + 0.4, player.getZ(), ParticleTypes.CLOUD, 1, 0.1, 0.0);
	}

	public static boolean executionerApplies(float targetHealth, float targetMaxHealth) {
		return targetMaxHealth > 0 && targetHealth / targetMaxHealth <= AuraConfig.EXECUTIONER_HP_THRESHOLD_FRACTION;
	}

	/**
	 * Executioner on a hit whose damage already contains Berserker's multiplier
	 * {@code berserker} (1.0 if it doesn't). When both boost the hit, their
	 * combined bonus is scaled by {@link AuraConfig#FIRE_COMBO_BONUS_FACTOR}.
	 */
	public static float applyExecutionerBonus(float incomingDamage, double berserker) {
		if (berserker <= 1.0001) {
			return incomingDamage * AuraConfig.EXECUTIONER_DAMAGE_MULTIPLIER;
		}
		double base = incomingDamage / berserker;
		double fullBonus = berserker * AuraConfig.EXECUTIONER_DAMAGE_MULTIPLIER - 1.0;
		return (float) (base * (1.0 + fullBonus * AuraConfig.FIRE_COMBO_BONUS_FACTOR));
	}

	// ---------------------------------------------------------------
	// Actives
	// ---------------------------------------------------------------

	/** Phantom Step: checked from LivingFallEvent; sneaking while landing negates the fall. */
	public static boolean tryPhantomStep(ServerPlayer player, float fallDistance) {
		if (fallDistance < AuraConfig.PHANTOM_STEP_MIN_FALL_DISTANCE) return false;
		if (!player.isCrouching()) return false;

		// no swirl particles: the Shadow cloak's floor trail is the only tell
		int invis = Branch.is(player, Branch.PHANTOM) ? (int) Math.round(AuraConfig.PHANTOM_STEP_INVIS_TICKS * AuraConfig.PHANTOM_STEP_INVIS_FACTOR) : AuraConfig.PHANTOM_STEP_INVIS_TICKS;
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,
				invis, 0, false, false, true));

		ServerLevel level = player.serverLevel();
		AuraFx.particles(level, ParticleTypes.POOF, player.getX(), player.getY(), player.getZ(),
				20, 0.3, 0.1, 0.3, 0.02);
		AuraFx.ring(level, player.getX(), player.getY() + 0.1, player.getZ(), 1.2, ParticleTypes.LARGE_SMOKE, 16);
		AuraFx.burst(level, player.getX(), player.getY() + 0.5, player.getZ(), ParticleTypes.SOUL, 8, 0.4, 0.03);
		AuraFx.burst(level, player.getX(), player.getY() + 0.5, player.getZ(), AuraFx.dust(AuraType.SHADOW.rgb, 1.2f), 12, 0.5, 0.0);
		AuraFx.sound(level, player, AuraSounds.PHANTOM_FLAP.value(), 0.8f, 0.7f);
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_PHANTOM_STEP, 0);
		AuraFx.sound(player.serverLevel(), player, AuraSounds.SWEET_WHOOSH.value(), 0.7f, 0.9f);
		AuraStats.add(player, AuraStats.PHANTOM_STEP_LANDINGS, 1);
		AuraStunts.phantomLanded(player);
		return true; // caller negates fall damage
	}

	/**
	 * An ability's damage against {@code target}: EASY_MOB_DAMAGE_MULTIPLIER times as much on the easy
	 * monsters, ABILITY_PVE_DAMAGE_MULTIPLIER times as much on anything but a #aurapoints:boss, ABILITY_PLAYER_DAMAGE_MULTIPLIER times as much on players. Every ability's damage goes through here.
	 */
	public static float vsMob(net.minecraft.world.entity.Entity target, float damage) {
		// the hurt() this damage is about to go into is an ability's: see isAbilityHit
		abilityHitTarget = target;
		abilityHitTick = target.level().getGameTime();
		abilityStruck = target;
		return scaled(target, damage);
	}

	/** vsMob's multipliers without marking the hit (for a bonus added onto a melee hit already under way). */
	public static float scaled(net.minecraft.world.entity.Entity target, float damage) {
		if (target instanceof net.minecraft.world.entity.player.Player || target instanceof com.toast.aurapoints.entity.SpiritBody) return damage * Math.max(0f, AuraConfig.ABILITY_PLAYER_DAMAGE_MULTIPLIER);
		if (target.getType().is(com.toast.aurapoints.AuraTags.EASY_MOBS)) damage *= AuraConfig.EASY_MOB_DAMAGE_MULTIPLIER;
		if (!target.getType().is(com.toast.aurapoints.AuraTags.BOSS)) damage *= Math.max(0f, AuraConfig.ABILITY_PVE_DAMAGE_MULTIPLIER);
		return damage;
	}

	/** The entity an ability's hurt() is aimed at right now (set by vsMob, just before the hurt call), and when. */
	private static net.minecraft.world.entity.Entity abilityHitTarget = null;
	private static long abilityHitTick = -1;
	/** The last entity an ability was aimed at; unlike the mark above it stays for the death that may follow. */
	private static net.minecraft.world.entity.Entity abilityStruck = null;

	/** In the death event: did an ability's hit kill it (this very tick)? */
	public static boolean killedByAbility(net.minecraft.world.entity.Entity dead) {
		return abilityStruck == dead && dead.level().getGameTime() == abilityHitTick;
	}

	/**
	 * In the incoming-damage event: true if this damage is the ability hit vsMob just marked (same
	 * entity, same tick). Clears the mark, so it counts for that one hurt() only.
	 */
	public static boolean takeAbilityHit(net.minecraft.world.entity.Entity victim) {
		if (abilityHitTarget != victim || victim.level().getGameTime() != abilityHitTick) return false;
		abilityHitTarget = null;
		return true;
	}

	/** The hit on {@code from} goes on to {@code to} (a Spirit's body to its player), and so does its mark. */
	static void passAbilityHit(net.minecraft.world.entity.Entity from, net.minecraft.world.entity.Entity to) {
		if (abilityHitTarget == from) abilityHitTarget = to;
		if (abilityStruck == from) abilityStruck = to;
	}

	/** Living things within {@code r} blocks that an area ability should hit. */
	static List<LivingEntity> areaTargets(ServerPlayer player, double r) {
		return player.serverLevel().getEntitiesOfClass(LivingEntity.class,
				player.getBoundingBox().inflate(r),
				// not creative players (can't be hurt, so not knocked or set alight either), the mount you ride (and
				// anyone on it), your own animals, armor stands or someone steering a viper - the shared rule
				e -> Handhelds.enemy(player, e) && e.distanceToSqr(player) <= r * r);
	}

	/** 0 = on the ground, 1 = in the air, 2 = in water: picks the animation variant. */
	private static int where(ServerPlayer player) {
		if (player.isInWater() || player.isSwimming()) return 2;
		return !player.onGround() && !player.isPassenger() ? 1 : 0;
	}

	/** Full SHOCKWAVE_DAMAGE up close, falling to EDGE_DAMAGE_FRACTION of it at the edge of the radius. */
	private static float shockwaveDamage(ServerPlayer player, LivingEntity target, double r) {
		double t = Math.min(1.0, Math.sqrt(target.distanceToSqr(player)) / Math.max(0.1, r));
		t = Math.pow(t, Math.max(0.01, AuraConfig.SHOCKWAVE_FALLOFF_CURVE));
		double edge = Math.max(0.0, Math.min(1.0, AuraConfig.SHOCKWAVE_EDGE_DAMAGE_FRACTION));
		return (float) (AuraConfig.SHOCKWAVE_DAMAGE * (1.0 - (1.0 - edge) * t) * (Branch.is(player, Branch.LEVIATHAN) ? AuraConfig.WATER_LEVIATHAN_SHOCKWAVE_FACTOR : 1.0));
	}

	public static boolean tryShockwave(ServerPlayer player, long now) {
		return shockwave(player, now, CastMode.TAP);
	}

	/** The Shockwave; SNEAK = Undertow (pulls in, soaks, less damage), CHARGED = Tidal Slam (wider, harder, pushes further). */
	static boolean shockwave(ServerPlayer player, long now, CastMode mode) {
		if (!checkCooldown(player, Ability.SHOCKWAVE, AuraConfig.SHOCKWAVE_COOLDOWN_TICKS, now)) return false;
		boolean pull = mode == CastMode.SNEAK, slam = mode == CastMode.CHARGED;
		int at = where(player);
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_SHOCKWAVE, at == 2 ? 3 : at == 1 ? 2 : pull ? 1 : player.getRandom().nextInt(2));
		AuraFx.sound(player.serverLevel(), player, AuraSounds.SWEET_IMPACT.value(), 1.0f, pull ? 0.8f : slam ? 0.9f : 1.0f);

		ServerLevel world = player.serverLevel();
		double r = AuraConfig.SHOCKWAVE_RADIUS * (slam ? AuraConfig.SHOCKWAVE_CHARGED_RADIUS_FACTOR : 1.0);
		float damageFactor = pull ? AuraConfig.SHOCKWAVE_PULL_DAMAGE_FACTOR : slam ? AuraConfig.SHOCKWAVE_CHARGED_DAMAGE_FACTOR : 1f;
		double knockback = (Branch.is(player, Branch.TIDECALLER) ? AuraConfig.WATER_TIDECALLER_SHOCKWAVE_KNOCKBACK : AuraConfig.SHOCKWAVE_KNOCKBACK)
				* (slam ? AuraConfig.SHOCKWAVE_CHARGED_KNOCKBACK_FACTOR : 1.0);
		List<LivingEntity> targets = areaTargets(player, r);

		AuraStunts.ACTIVE_ABILITY = Ability.SHOCKWAVE;
		try {
			for (LivingEntity target : targets) {
				target.hurt(world.damageSources().playerAttack(player), vsMob(target, shockwaveDamage(player, target, r) * damageFactor));
				double dx = player.getX() - target.getX();
				double dz = player.getZ() - target.getZ();
				// knockback(x, z) pushes AWAY from the player: the Undertow hands it the opposite direction and pulls
				if (pull) {
					target.knockback(AuraConfig.SHOCKWAVE_PULL_STRENGTH, -dx, -dz);
					Reactions.applyMark(target, Reactions.Mark.WET);
				} else {
					target.knockback(knockback, dx, dz);
				}
				AuraStunts.shockwaveHit(player, target);
				Vec3 c = AuraFx.chest(target);
				AuraFx.burst(world, c.x, c.y, c.z, AuraFx.dust(SPRAY_WHITE, 1.2f), 10, 0.3, 0.0);
				AuraFx.burst(world, c.x, c.y, c.z, ParticleTypes.CRIT, 12, 0.3, 0.3);
				AuraFx.burst(world, c.x, c.y, c.z, ParticleTypes.SPLASH, 12, 0.3, 0.2);
			}
		} finally {
			AuraStunts.ACTIVE_ABILITY = null;
		}
		AuraStats.add(player, AuraStats.SHOCKWAVE_HITS, targets.size());

		// A hard slam: an impact flash at the feet, white spray blasting up, and a ring that
		// cracks the ground outward in just 3 ticks. Deep boom, no chimes.
		double cx = player.getX(), cy = player.getY() + 0.1, cz = player.getZ();
		AuraFx.particles(world, ParticleTypes.EXPLOSION, cx, cy + 0.3, cz, 1, 0.0, 0.0, 0.0, 0.0);
		AuraFx.particles(world, AuraFx.dust(SPRAY_WHITE, 1.8f), cx, cy + 0.5, cz, 40, 0.6, 0.8, 0.6, 0.0);
		AuraFx.particles(world, ParticleTypes.SPLASH, cx, cy + 0.3, cz, 80, 0.8, 0.3, 0.8, 0.6);
		AuraFx.particles(world, ParticleTypes.CLOUD, cx, cy + 0.2, cz, 20, 0.5, 0.1, 0.5, 0.25);
		world.playSound(null, cx, cy, cz, AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), SoundSource.PLAYERS, 1.0f, 0.7f);
		world.playSound(null, cx, cy, cz, AuraSounds.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.6f, 0.6f);
		world.playSound(null, cx, cy, cz, AuraSounds.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.0f, 1.1f);

		net.minecraft.core.BlockPos below = player.blockPosition().below();
		var ground = world.getBlockState(below);
		var crack = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.DUST_PILLAR,
				ground.isAir() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : ground);
		MinecraftServer server = player.getServer();
		for (int step = 1; step <= 3; step++) {
			// the Undertow's rings run inward
			final double radius = pull ? r * (4 - step) / 3.0 : r * step / 3.0;
			AuraFx.later(server, step, () -> {
				AuraFx.ring(world, cx, cy, cz, radius, crack, (int) (radius * 8));
				AuraFx.ring(world, cx, cy + 0.2, cz, radius, AuraFx.dust(SPRAY_WHITE, 1.5f), (int) (radius * 6));
				AuraFx.ring(world, cx, cy + 0.1, cz, radius, ParticleTypes.SPLASH, (int) (radius * 8));
			});
		}

		Casts.used(player, Ability.SHOCKWAVE, now, mode);
		return true;
	}

	public static boolean tryVanish(ServerPlayer player, long now) {
		return vanish(player, now, CastMode.TAP);
	}

	/** Vanish; SNEAK = Decoy (a shadow clone stays behind), CHARGED = Deep Vanish (longer, no Speed). */
	static boolean vanish(ServerPlayer player, long now, CastMode mode) {
		if (!checkCooldown(player, Ability.VANISH, AuraConfig.VANISH_COOLDOWN_TICKS, now)) return false;
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_VANISH, mode == CastMode.SNEAK ? 1 : player.getRandom().nextInt(2));

		int duration = (int) Math.round(AuraConfig.VANISH_DURATION_TICKS * (mode == CastMode.CHARGED ? AuraConfig.VANISH_CHARGED_DURATION_FACTOR : 1.0));
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, duration, 0, false, false, true));
		if (mode != CastMode.CHARGED) {
			player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, duration, AuraConfig.VANISH_SPEED_AMPLIFIER, false, false, true));
		}
		if (mode == CastMode.SNEAK) PhantomDecoy.decoy(player, player.position(), AuraConfig.VANISH_DECOY_TICKS);

		ServerLevel world = player.serverLevel();
		AuraFx.particles(world, ParticleTypes.POOF, player.getX(), player.getY() + 1.0, player.getZ(),
				30, 0.3, 0.5, 0.3, 0.02);
		AuraFx.burst(world, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.LARGE_SMOKE, 25, 0.4, 0.03);
		AuraFx.burst(world, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.SQUID_INK, 15, 0.4, 0.05);
		AuraFx.burst(world, player.getX(), player.getY() + 1.0, player.getZ(), AuraFx.dust(AuraType.SHADOW.rgb, 1.5f), 20, 0.5, 0.0);
		world.playSound(null, player.blockPosition(), AuraSounds.ENDERMAN_TELEPORT.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
		AuraFx.sound(world, player, AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.0f, 0.8f);

		long until = now + duration;
		VANISH_UNTIL.put(player.getUUID(), until);
		if (mode == CastMode.CHARGED) DEEP_VANISH.add(player.getUUID());
		else DEEP_VANISH.remove(player.getUUID());
		scheduleReappear(player, until, now);

		AuraStats.add(player, AuraStats.VANISH_USES, 1);
		Casts.used(player, Ability.VANISH, now, mode);
		return true;
	}

	/** Server tick each player's current Vanish ends on; Vanish Step pushes it back. */
	private static final Map<UUID, Long> VANISH_UNTIL = new HashMap<>();
	/** Players whose running vanish is a Deep Vanish (no Speed; Vanish Step keeps it that way). */
	private static final java.util.Set<UUID> DEEP_VANISH = new java.util.HashSet<>();

	/** A softer puff where the player reappears - skipped if Vanish Step extended the vanish since. */
	private static void scheduleReappear(ServerPlayer player, long until, long now) {
		AuraFx.later(player.getServer(), (int) (until - now), () -> {
			if (!VANISH_UNTIL.remove(player.getUUID(), until)) return;
			if (!AuraFx.alive(player)) return;
			ServerLevel level = player.serverLevel();
			AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), AuraFx.dust(AuraType.SHADOW.rgb, 1.2f), 15, 0.4, 0.0);
			AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.SMOKE, 15, 0.3, 0.02);
			AuraFx.sound(level, player, AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 0.6f, 1.3f);
		});
	}

	/** Vanish Step: a Phantom Step landing while vanished adds VANISH_STEP_EXTEND_TICKS to the vanish. */
	public static boolean tryVanishStep(ServerPlayer player) {
		long now = player.getServer().getTickCount();
		Long until = VANISH_UNTIL.get(player.getUUID());
		// the invisibility check catches a vanish cut short (death, milk) before its end tick; Deep Vanish has no Speed
		if (until == null || now >= until || !player.hasEffect(MobEffects.INVISIBILITY)) return false;
		boolean fast = !DEEP_VANISH.contains(player.getUUID());

		long newUntil = until + AuraConfig.VANISH_STEP_EXTEND_TICKS + (Branch.is(player, Branch.PHANTOM) ? AuraConfig.PHANTOM_VANISH_STEP_BONUS_TICKS : 0);
		int ticks = (int) (newUntil - now);
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks, 0, false, false, true));
		if (fast) player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, AuraConfig.VANISH_SPEED_AMPLIFIER, false, false, true));
		VANISH_UNTIL.put(player.getUUID(), newUntil);
		scheduleReappear(player, newUntil, now);

		ServerLevel level = player.serverLevel();
		AuraFx.burst(level, player.getX(), player.getY() + 0.5, player.getZ(), AuraFx.dust(AuraType.SHADOW.rgb, 1.4f), 18, 0.6, 0.0);
		AuraFx.burst(level, player.getX(), player.getY() + 0.5, player.getZ(), ParticleTypes.SQUID_INK, 8, 0.4, 0.04);
		AuraFx.sound(level, player, AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 0.8f, 1.6f);
		com.toast.aurapoints.network.NetworkHandler.sendGesture(player, com.toast.aurapoints.network.BendingAnimPacket.GESTURE_VANISH, 1);
		AuraStats.add(player, AuraStats.VANISH_STEPS, 1);
		return true;
	}

	public static void forgetVanish(ServerPlayer player) {
		VANISH_UNTIL.remove(player.getUUID());
		DEEP_VANISH.remove(player.getUUID());
	}

	public static boolean tryDash(ServerPlayer player, long now) {
		return dash(player, now, CastMode.TAP);
	}

	/** The Dash; SNEAK = Backstep (short, backwards, a moment invisible), CHARGED = Phase Dash (longer; hurts and blinds what you pass through). */
	static boolean dash(ServerPlayer player, long now, CastMode mode) {
		AuraPlayerData data = com.toast.aurapoints.data.AuraState.get(player.getServer()).getOrCreate(player.getUUID());
		if (player.isFallFlying()) return tryElytraDash(player, now);
		if (!checkCooldown(player, Ability.DASH, AuraConfig.DASH_COOLDOWN_TICKS, now)) return false;
		boolean back = mode == CastMode.SNEAK, phase = mode == CastMode.CHARGED;
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_DASH, where(player) == 1 ? 1 : 0);
		AuraFx.sound(player.serverLevel(), player, AuraSounds.SWEET_WHOOSH.value(), 0.9f, back ? 1.3f : 1.0f);

		PhantomDecoy.spawn(player, player.position());
		Vec3 look = player.getLookAngle();
		double s = AuraConfig.DASH_STRENGTH;
		if (back) {
			// straight back along the ground, whatever the pitch
			Vec3 flat = new Vec3(-look.x, 0, -look.z);
			look = flat.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, -1) : flat.normalize();
			s *= AuraConfig.DASH_BACKSTEP_FACTOR;
			player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, AuraConfig.DASH_BACKSTEP_INVIS_TICKS, 0, false, false, false));
		} else if (phase) {
			s *= AuraConfig.DASH_PHASE_STRENGTH_FACTOR;
			Casts.startPhase(player, now);
		}
		player.setDeltaMovement(look.x * s, look.y * s * 0.6 + 0.15, look.z * s);
		player.hurtMarked = true; // makes the server send the new velocity to the client
		player.fallDistance = 0.0f;

		ServerLevel world = player.serverLevel();
		AuraFx.particles(world, ParticleTypes.CLOUD, player.getX(), player.getY() + 0.5, player.getZ(),
				20, 0.3, 0.2, 0.3, 0.05);
		AuraFx.ring(world, player.getX(), player.getY() + 0.1, player.getZ(), 0.9, ParticleTypes.SMOKE, 14);
		if (back) AuraFx.burst(world, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.SQUID_INK, 15, 0.4, 0.05);
		world.playSound(null, player.blockPosition(), AuraSounds.ENDER_DRAGON_FLAP.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
		AuraFx.sound(world, player, AuraSounds.PHANTOM_FLAP.value(), 0.6f, 1.6f);
		// a shadowy streak behind the dash
		AuraFx.trail(player, AuraFx.dust(data.aura != null ? data.aura.rgb : AuraType.SHADOW.rgb, 1.6f), 4, 8);

		AuraStats.add(player, AuraStats.DASH_USES, 1);
		AuraStunts.dashed(player);
		if (!back) DashDive.dashed(player, data, now);
		if (back) Casts.used(player, Ability.DASH, now, AuraConfig.DASH_BACKSTEP_COOLDOWN_FACTOR);
		else if (phase) Casts.used(player, Ability.DASH, now, mode);
		else markUsedCharged(player, Ability.DASH, now, AuraConfig.DASH_COOLDOWN_TICKS);
		return true;
	}

	/** Dash while gliding: a small push along the look direction on top of the current speed, on its own cooldown. */
	private static boolean tryElytraDash(ServerPlayer player, long now) {
		if (!checkCooldown(player, Ability.DASH, Slot.FLIGHT, now)) return false;
		Vec3 look = player.getLookAngle();
		player.setDeltaMovement(player.getDeltaMovement().add(look.scale(AuraConfig.DASH_ELYTRA_BOOST)));
		player.hurtMarked = true;

		ServerLevel world = player.serverLevel();
		AuraFx.particles(world, ParticleTypes.CLOUD, player.getX(), player.getY() + 0.5, player.getZ(), 10, 0.3, 0.2, 0.3, 0.03);
		world.playSound(null, player.blockPosition(), AuraSounds.ENDER_DRAGON_FLAP.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
		AuraFx.trail(player, AuraFx.dust(AuraType.WIND.rgb, 1.2f), 3, 6);

		AuraStats.add(player, AuraStats.DASH_USES, 1);
		com.toast.aurapoints.network.NetworkHandler.sendGesture(player, com.toast.aurapoints.network.BendingAnimPacket.GESTURE_DASH, 1);
		startCooldown(player, Ability.DASH, Slot.FLIGHT, AuraConfig.DASH_ELYTRA_COOLDOWN_TICKS, now);
		return true;
	}

	/** Players who used their double jump and haven't touched the ground since. In memory only. */
	private static final Set<UUID> AIR_JUMP_USED = new HashSet<>();

	/** Skyrunner: when each player used the first of their two charges of an ability (Dash, Double Jump). */
	private static final Map<UUID, EnumMap<Ability, Long>> FIRST_CHARGE = new HashMap<>();

	/**
	 * Skyrunner's two-use charge. Returns true when this use is the free first one: no cooldown starts, the charge
	 * comes back after the ability's normal cooldown (or on landing for Double Jump). The second use starts the
	 * cooldown as usual. Everyone else: always false.
	 */
	public static boolean useCharge(ServerPlayer player, Ability ability, long now, int cooldownTicks) {
		if (!Branch.is(player, Branch.SKYRUNNER)) return false;
		EnumMap<Ability, Long> map = FIRST_CHARGE.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Ability.class));
		Long first = map.get(ability);
		if (first != null && (now < first || now - first >= cooldownTicks)) first = null;
		if (first == null) {
			map.put(ability, now);
			return true;
		}
		map.remove(ability);
		return false;
	}

	/** True while the player holds the spent first charge of this ability (the next use is the second). */
	public static boolean firstChargeSpent(ServerPlayer player, Ability ability) {
		EnumMap<Ability, Long> map = FIRST_CHARGE.get(player.getUUID());
		return map != null && map.containsKey(ability);
	}

	private static void refillCharge(ServerPlayer player, Ability ability) {
		if (FIRST_CHARGE.isEmpty()) return;
		EnumMap<Ability, Long> map = FIRST_CHARGE.get(player.getUUID());
		if (map != null) map.remove(ability);
	}

	/** The cooldown start for a use that may ride on a Skyrunner charge. */
	private static void markUsedCharged(ServerPlayer player, Ability ability, long now, int cooldownTicks) {
		if (useCharge(player, ability, now, cooldownTicks)) com.toast.aurapoints.AuraHooks.abilityUsed(player, ability);
		else markUsed(player, ability, now);
	}

	/** Ticks each player has been airborne. In memory only. */
	private static final Map<UUID, Integer> AIR_TICKS = new HashMap<>();

	/** Logout: the airborne count and the used double jump go with the player. */
	public static void forgetAir(ServerPlayer player) {
		AIR_JUMP_USED.remove(player.getUUID());
		AIR_TICKS.remove(player.getUUID());
	}

	/** True between a double jump and the next landing. */
	public static boolean isMidDoubleJump(ServerPlayer player) {
		return AIR_JUMP_USED.contains(player.getUUID()) && !player.onGround();
	}

	/** Called every server tick per player: landing gives the double jump back. */
	public static void tickDoubleJump(ServerPlayer player) {
		if (player.onGround() || player.isInWater() || player.onClimbable()) {
			AIR_JUMP_USED.remove(player.getUUID());
			AIR_TICKS.remove(player.getUUID());
			refillCharge(player, Ability.DOUBLE_JUMP);
		} else {
			AIR_TICKS.merge(player.getUUID(), 1, Integer::sum);
		}
	}

	/** Double Jump: the client asks when jump is pressed in mid-air; the server checks everything again. */
	public static boolean tryDoubleJump(ServerPlayer player, long now) {
		if (player.isFallFlying()) return tryElytraLift(player, now);
		if (player.onGround() || player.isPassenger() || player.getAbilities().flying
				|| player.isInWater() || player.onClimbable()) return false;
		// The normal jump's own press can never count: the player must already be in the air.
		if (AIR_TICKS.getOrDefault(player.getUUID(), 0) < AuraConfig.DOUBLE_JUMP_MIN_AIR_TICKS) return false;
		if (AIR_JUMP_USED.contains(player.getUUID())) return false;
		if (!checkCooldown(player, Ability.DOUBLE_JUMP, AuraConfig.DOUBLE_JUMP_COOLDOWN_TICKS, now)) return false;

		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, AuraConfig.DOUBLE_JUMP_VELOCITY, motion.z);
		player.hurtMarked = true;
		player.fallDistance = 0.0f; // the fall only counts from the second jump on

		ServerLevel world = player.serverLevel();
		AuraFx.particles(world, ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(),
				16, 0.35, 0.05, 0.35, 0.03);
		AuraFx.particles(world, ParticleTypes.SMALL_GUST, player.getX(), player.getY() + 0.1, player.getZ(),
				6, 0.3, 0.05, 0.3, 0.0);
		// a cloud ring kicked off under the feet, like stepping off the air
		AuraFx.ring(world, player.getX(), player.getY(), player.getZ(), 0.9, ParticleTypes.CLOUD, 18);
		AuraFx.ring(world, player.getX(), player.getY(), player.getZ(), 0.6, AuraFx.dust(AuraType.WIND.rgb, 1.2f), 12);
		world.playSound(null, player.blockPosition(), AuraSounds.BREEZE_JUMP.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
		AuraFx.trail(player, AuraFx.dust(AuraType.WIND.rgb, 1.0f), 2, 6);

		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_DOUBLE_JUMP, player.getRandom().nextInt(2));
		AuraStats.add(player, AuraStats.DOUBLE_JUMPS, 1);
		// Skyrunner: the first of two jumps is free and leaves the air jump open; the second uses it up
		boolean free = useCharge(player, Ability.DOUBLE_JUMP, now, AuraConfig.DOUBLE_JUMP_COOLDOWN_TICKS);
		if (!free) AIR_JUMP_USED.add(player.getUUID());
		if (free) com.toast.aurapoints.AuraHooks.abilityUsed(player, Ability.DOUBLE_JUMP);
		else markUsed(player, Ability.DOUBLE_JUMP, now);
		return true;
	}

	/** Jump while gliding: a small lift straight up, keeping the forward speed. Flight set, own cooldown, not once per landing. */
	private static boolean tryElytraLift(ServerPlayer player, long now) {
		if (player.isPassenger() || player.isInWater()) return false;
		if (!checkCooldown(player, Ability.DOUBLE_JUMP, Slot.FLIGHT, now)) return false;
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, Math.max(motion.y, 0.0) + AuraConfig.DOUBLE_JUMP_ELYTRA_LIFT, motion.z);
		player.hurtMarked = true;

		ServerLevel world = player.serverLevel();
		AuraFx.particles(world, ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(), 10, 0.4, 0.05, 0.4, 0.02);
		AuraFx.particles(world, ParticleTypes.SMALL_GUST, player.getX(), player.getY() - 0.2, player.getZ(), 4, 0.3, 0.05, 0.3, 0.0);
		AuraFx.ring(world, player.getX(), player.getY() - 0.1, player.getZ(), 0.8, AuraFx.dust(AuraType.WIND.rgb, 1.2f), 12);
		world.playSound(null, player.blockPosition(), AuraSounds.BREEZE_JUMP.value(), SoundSource.PLAYERS, 0.7f, 1.4f);

		AuraStats.add(player, AuraStats.DOUBLE_JUMPS, 1);
		com.toast.aurapoints.network.NetworkHandler.sendGesture(player, com.toast.aurapoints.network.BendingAnimPacket.GESTURE_DOUBLE_JUMP, 0);
		startCooldown(player, Ability.DOUBLE_JUMP, Slot.FLIGHT, AuraConfig.DOUBLE_JUMP_ELYTRA_COOLDOWN_TICKS, now);
		return true;
	}

	public static boolean trySuperWindCharge(ServerPlayer player, long now) {
		if (!checkCooldown(player, Ability.SUPER_WIND_CHARGE, AuraConfig.SUPER_WIND_CHARGE_COOLDOWN_TICKS, now)) return false;
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_WIND_CHARGE, where(player) == 1 ? 2 : player.getRandom().nextInt(2));
		// the charge leaves the hand at the release, aimed where the player looks by then
		int delay = Math.max(0, AuraConfig.SUPER_WIND_CHARGE_THROW_DELAY_TICKS);
		if (delay == 0) launchWindCharge(player);
		else AuraFx.later(player.getServer(), delay, () -> {
			if (AuraFx.alive(player) && player.isAlive()) launchWindCharge(player);
		});
		AuraStats.add(player, AuraStats.SUPER_WIND_CHARGE_USES, 1);
		AuraStunts.superWindCharge(player);
		markUsed(player, Ability.SUPER_WIND_CHARGE, now);
		return true;
	}

	private static void launchWindCharge(ServerPlayer player) {
		ServerLevel world = player.serverLevel();
		SuperWindCharge charge = new SuperWindCharge(player, world,
				player.position().x(), player.getEyePosition().y(), player.position().z());
		// same launch as throwing a wind charge item
		charge.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.5F, 1.0F);
		world.addFreshEntity(charge);

		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				AuraSounds.WIND_CHARGE_THROW.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
		AuraFx.sound(world, player, AuraSounds.BREEZE_SHOOT.value(), 0.8f, 0.8f);
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.8));
		AuraFx.burst(world, hand.x, hand.y, hand.z, ParticleTypes.SMALL_GUST, 6, 0.2, 0.0);
		AuraFx.burst(world, hand.x, hand.y, hand.z, AuraFx.dust(AuraType.WIND.rgb, 1.4f), 10, 0.25, 0.0);
	}

	/** Healing Tide's Regeneration level for the caster's branch. */
	public static int healingAmplifier(ServerPlayer player) {
		Branch b = Branch.current(player);
		return b == Branch.TIDECALLER ? AuraConfig.WATER_TIDECALLER_HEALING_AMPLIFIER : b == Branch.LEVIATHAN ? AuraConfig.WATER_LEVIATHAN_HEALING_AMPLIFIER : AuraConfig.HEALING_TIDE_AMPLIFIER;
	}

	public static boolean tryHealingTide(ServerPlayer player, long now) {
		return healingTide(player, now, CastMode.TAP);
	}

	/** Healing Tide; SNEAK = Mending Tide (allies only, stronger, wider), CHARGED = the tide plus a Spring (Casts) at your feet. */
	static boolean healingTide(ServerPlayer player, long now, CastMode mode) {
		if (!checkCooldown(player, Ability.HEALING_TIDE, AuraConfig.HEALING_TIDE_COOLDOWN_TICKS, now)) return false;
		boolean mending = mode == CastMode.SNEAK;
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_HEALING_TIDE, where(player) == 2 ? 2 : player.getRandom().nextInt(2));

		ServerLevel world = player.serverLevel();
		double r = (Branch.is(player, Branch.TIDECALLER) ? AuraConfig.WATER_TIDECALLER_HEALING_RADIUS : AuraConfig.HEALING_TIDE_RADIUS)
				* (mending ? AuraConfig.HEALING_TIDE_MENDING_RADIUS_FACTOR : 1.0);
		int amplifier = healingAmplifier(player) + (mending ? 1 : 0);
		List<ServerPlayer> healed = world.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(r),
				// friends only (Light.friend, like Radiant Pulse): everyone outside the arena, only teammates inside it; a Mending Tide skips the caster
				p -> p.isAlive() && !p.isSpectator() && (!mending || p != player) && p.distanceToSqr(player) <= r * r && Light.friend(player, p));
		for (ServerPlayer p : healed) {
			if (AuraConfig.HEALING_TIDE_CLEANSE) {
				List<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>> bad = p.getActiveEffects().stream()
						.map(MobEffectInstance::getEffect)
						.filter(e -> e.value().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL)
						.toList();
				bad.forEach(p::removeEffect);
			}
			p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,
					AuraConfig.HEALING_TIDE_DURATION_TICKS, amplifier, false, true, true));
			Vec3 c = AuraFx.chest(p);
			AuraFx.burst(world, c.x, c.y + 0.5, c.z, ParticleTypes.HEART, 3, 0.4, 0.0);
			AuraFx.burst(world, c.x, c.y, c.z, ParticleTypes.HAPPY_VILLAGER, 8, 0.4, 0.0);
			if (p != player) AuraFx.helix(p, AuraFx.dust(TIDE_TEAL, 1.0f), 20, 0.6, 2.0);
		}
		// Tidecaller: the tide soaks every enemy in range, a mark Frost and Thunder react with
		if (Branch.is(player, Branch.TIDECALLER)) {
			for (LivingEntity e : Handhelds.enemies(player, world, player.position().add(0, player.getBbHeight() * 0.5, 0), r)) {
				Reactions.applyMark(e, Reactions.Mark.WET);
				AuraFx.particles(world, ParticleTypes.SPLASH, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.3, 0.4, 0.3, 0.0);
			}
		}

		// the caster alone: a little Resistance (not from a Mending Tide, which is for the others)
		if (!mending && AuraConfig.HEALING_TIDE_RESISTANCE_DURATION_TICKS > 0 && AuraConfig.HEALING_TIDE_RESISTANCE_AMPLIFIER >= 0) {
			player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,
					AuraConfig.HEALING_TIDE_RESISTANCE_DURATION_TICKS, AuraConfig.HEALING_TIDE_RESISTANCE_AMPLIFIER, false, true, true));
		}

		AuraStats.add(player, AuraStats.HEALING_TIDE_HEALS, healed.size());
		AuraStunts.healingTide(player);
		if (mode == CastMode.CHARGED) Casts.startSpring(player, now);
		// Slow and gentle: a soft teal wave flows IN from the edge over a second, while light
		// motes rise around the caster. Quiet resonance and a chime, nothing that booms.
		AuraFx.helix(player, AuraFx.dust(TIDE_TEAL, 1.3f), 30, 0.9, 2.6);
		AuraFx.burst(world, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.HAPPY_VILLAGER, 12, 0.6, 0.0);
		double cx = player.getX(), cy = player.getY() + 0.15, cz = player.getZ();
		MinecraftServer server = player.getServer();
		for (int step = 0; step < 6; step++) {
			final double radius = r * (6 - step) / 6.0;
			AuraFx.later(server, step * 4, () -> {
				AuraFx.ring(world, cx, cy, cz, radius, AuraFx.dust(TIDE_TEAL, 1.3f), (int) (radius * 7));
				AuraFx.ring(world, cx, cy + 0.15, cz, radius * 0.97, AuraFx.dust(0xB8FFF0, 0.8f), (int) (radius * 4));
				AuraFx.ring(world, cx, cy + 0.05, cz, radius, ParticleTypes.BUBBLE_POP, (int) (radius * 2));
			});
		}
		for (int k = 0; k < 4; k++) {
			AuraFx.later(server, k * 5, () -> {
				if (!AuraFx.alive(player)) return;
				AuraFx.particles(world, ParticleTypes.END_ROD, player.getX(), player.getY() + 0.3, player.getZ(), 4, 0.8, 0.1, 0.8, 0.02);
			});
		}
		AuraFx.sound(world, player, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.0f, 1.3f);
		AuraFx.sound(world, player, AuraSounds.BUBBLE_COLUMN_UPWARDS_AMBIENT.value(), 0.8f, 1.2f);
		AuraFx.sound(world, player, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 1.0f, 1.4f);

		Casts.used(player, Ability.HEALING_TIDE, now, mode);
		return true;
	}

	public static boolean tryFireball(ServerPlayer player, long now) {
		return fireball(player, now, CastMode.TAP);
	}

	/** Fireball; SNEAK = Spread Shot (a fan of small ones), CHARGED = Meteor (slow, heavy, blasts around the impact). */
	static boolean fireball(ServerPlayer player, long now, CastMode mode) {
		if (!checkCooldown(player, Ability.FIREBALL, AuraConfig.FIREBALL_COOLDOWN_TICKS, now)) return false;

		// The throw: in water a push, in the air a hurl, on the ground one of three throws at random.
		int variant = player.isInWater() || player.isSwimming() ? BendingAnimPacket.FIREBALL_WATER
				: !player.onGround() && !player.isPassenger() ? BendingAnimPacket.FIREBALL_AIR
				: player.getRandom().nextInt(3); // overhand, sidearm or push
		NetworkHandler.sendBendAnim(player, BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_FIREBALL, variant);
		// a flicker of flame in the hand while winding up (a Meteor's is bigger and deeper)
		boolean meteor = mode == CastMode.CHARGED;
		ServerLevel level = player.serverLevel();
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.4)).add(0, -0.3, 0);
		AuraFx.burst(level, hand.x, hand.y, hand.z, ParticleTypes.FLAME, meteor ? 16 : 6, meteor ? 0.2 : 0.1, 0.02);
		AuraFx.sound(level, player, AuraSounds.FIRECHARGE_USE.value(), meteor ? 0.8f : 0.5f, meteor ? 0.9f : 1.4f);
		// the fireball leaves the hand at the release, aimed where the player looks by then
		int delay = Math.max(0, AuraConfig.FIREBALL_THROW_DELAY_TICKS);
		Runnable launch = switch (mode) {
			case SNEAK -> () -> Casts.launchSpread(player);
			case CHARGED -> () -> Casts.launchMeteor(player);
			default -> () -> launchFireball(player, player.getLookAngle(), 1f, 1.0, 0);
		};
		if (delay == 0) launch.run();
		else AuraFx.later(player.getServer(), delay, () -> {
			if (AuraFx.alive(player) && player.isAlive()) launch.run();
		});

		Casts.used(player, Ability.FIREBALL, now, mode);
		return true;
	}

	/** One fireball along {@code dir}, with a cast's damage share, speed factor and blast radius (1, 1, 0 for the normal one). */
	static AuraFireball launchFireball(ServerPlayer player, Vec3 dir, float damageFactor, double speedFactor, double blastRadius) {
		ServerLevel world = player.serverLevel();
		Vec3 look = dir.normalize();
		Vec3 start = player.getEyePosition().add(look.scale(0.8));
		AuraFireball fireball = new AuraFireball(world, player, look);
		fireball.setPos(start.x, start.y - 0.1, start.z);
		fireball.boost(player);
		fireball.tune(damageFactor * WaveEcho.share(), speedFactor, blastRadius);
		world.addFreshEntity(fireball);

		AuraFx.burst(world, start.x, start.y, start.z, ParticleTypes.FLAME, 12, 0.15, 0.05);
		AuraFx.burst(world, start.x, start.y, start.z, AuraFx.dust(AuraType.FIRE.rgb, 1.4f), 8, 0.2, 0.0);
		AuraFx.sound(world, player, AuraSounds.BLAZE_SHOOT.value(), 1.0f, blastRadius > 0 ? 0.7f : 1.0f);
		return fireball;
	}

	public static boolean tryHeatWave(ServerPlayer player, long now) {
		if (!checkCooldown(player, Ability.HEAT_WAVE, AuraConfig.HEAT_WAVE_COOLDOWN_TICKS, now)) return false;
		// Holding a fully charged Fire Bending flame turns it into the Inferno Slam (the flame is used up).
		if (AuraConfig.INFERNO_SLAM_ENABLED && FireBending.startInfernoSlam(player, now)) {
			markUsed(player, Ability.HEAT_WAVE, now);
			return true;
		}
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_HEAT_WAVE, player.getRandom().nextInt(2));
		AuraFx.sound(player.serverLevel(), player, AuraSounds.SWEET_IMPACT.value(), 0.8f, 1.15f);
		heatWave(player, false);
		markUsed(player, Ability.HEAT_WAVE, now);
		return true;
	}

	/**
	 * The Heat Wave blast around the player. {@code inferno}: the Inferno Slam version - wider,
	 * harder, much longer burning, lifts targets off their feet, and far more fire.
	 */
	static void heatWave(ServerPlayer player, boolean inferno) {
		heatWave(player, inferno, 1.0, 1f, 1f);
	}

	/** The wave scaled: an Inferno Wave (a charged Heat Wave, Casts) is wider, harder and burns longer by these factors. */
	static void heatWave(ServerPlayer player, boolean inferno, double radiusFactor, float damageFactor, float burnFactor) {
		ServerLevel world = player.serverLevel();
		double r = (inferno ? AuraConfig.INFERNO_SLAM_RADIUS : AuraConfig.HEAT_WAVE_RADIUS) * radiusFactor;
		float damage = (inferno ? AuraConfig.INFERNO_SLAM_DAMAGE : AuraConfig.HEAT_WAVE_DAMAGE) * damageFactor;
		float burn = (inferno ? AuraConfig.INFERNO_SLAM_BURN_SECONDS : AuraConfig.HEAT_WAVE_BURN_SECONDS) * burnFactor;
		double knockback = inferno ? AuraConfig.INFERNO_SLAM_KNOCKBACK : AuraConfig.HEAT_WAVE_KNOCKBACK;
		List<LivingEntity> burned = areaTargets(player, r);
		AuraStats.add(player, AuraStats.HEAT_WAVE_HITS, burned.size());
		// where everyone stood when the wave caught them: fire is guaranteed there at the end
		List<net.minecraft.core.BlockPos> spots = new java.util.ArrayList<>();
		for (LivingEntity target : burned) spots.add(target.blockPosition());
		AuraStunts.ACTIVE_ABILITY = Ability.HEAT_WAVE;
		try {
			for (LivingEntity target : burned) {
				target.igniteForSeconds(burn);
				AuraStunts.fireHit(player, target);
				target.hurt(world.damageSources().playerAttack(player), vsMob(target, damage));
				target.knockback(knockback, player.getX() - target.getX(), player.getZ() - target.getZ());
				if (inferno) {
					Vec3 v = target.getDeltaMovement();
					target.setDeltaMovement(v.x, Math.max(v.y, 0) + AuraConfig.INFERNO_SLAM_LIFT, v.z);
					target.hurtMarked = true;
				}
				Vec3 c = AuraFx.chest(target);
				AuraFx.burst(world, c.x, c.y, c.z, ParticleTypes.FLAME, inferno ? 50 : 25, 0.35, 0.08);
				AuraFx.burst(world, c.x, c.y, c.z, ParticleTypes.LAVA, inferno ? 8 : 3, 0.3, 0.0);
			}
		} finally {
			AuraStunts.ACTIVE_ABILITY = null;
		}

		// team combos: the wave sets off an ally's zone it reaches, and leaves embers of its own
		Combos.at(player, player.position().add(0, player.getBbHeight() * 0.5, 0), r);
		Combos.zone(player, Combos.Kind.FIRE, player.position(), r, AuraConfig.COMBO_FIRE_ZONE_TICKS, null, true);

		// The eruption: a fiery blast at the caster - flash, a fountain of flames, lava and heavy smoke.
		double cx = player.getX(), cy = player.getY() + 0.1, cz = player.getZ();
		int k = inferno ? 3 : 1;
		AuraFx.particles(world, ParticleTypes.EXPLOSION, cx, cy + 0.8, cz, 3 * k, 0.4 * k, 0.3, 0.4 * k, 0.0);
		AuraFx.particles(world, ParticleTypes.FLAME, cx, cy + 0.5, cz, 90 * k, 0.4 * k, 0.2, 0.4 * k, 0.25 * (inferno ? 1.6 : 1.0));
		AuraFx.particles(world, ParticleTypes.LAVA, cx, cy + 0.6, cz, 25 * k, 0.6 * k, 0.3, 0.6 * k, 0.0);
		AuraFx.particles(world, ParticleTypes.LARGE_SMOKE, cx, cy + 1.0, cz, 30 * k, 0.6 * k, 0.5 * k, 0.6 * k, 0.06);
		AuraFx.particles(world, AuraFx.dust(EMBER_YELLOW, 2.5f), cx, cy + 1.0, cz, 30 * k, 0.8 * k, 0.8, 0.8 * k, 0.0);
		AuraFx.sound(world, player, AuraSounds.GENERIC_EXPLODE.value(), inferno ? 1.6f : 0.9f, inferno ? 0.5f : 0.7f);
		AuraFx.sound(world, player, AuraSounds.BLAZE_SHOOT.value(), 1.0f, 0.5f);
		AuraFx.sound(world, player, AuraSounds.FIRECHARGE_USE.value(), 1.0f, 0.6f);
		AuraFx.sound(world, player, AuraSounds.LAVA_POP.value(), 1.0f, 0.6f);
		if (inferno) {
			// the slam itself: a huge blast, the ground cracking into magma, and a pillar of fire
			AuraFx.particles(world, ParticleTypes.EXPLOSION_EMITTER, cx, cy + 0.5, cz, 1, 0.0, 0.0, 0.0, 0.0);
			AuraFx.particles(world, ParticleTypes.FLAME, cx, cy + 2.0, cz, 120, 0.3, 1.8, 0.3, 0.05);
			AuraFx.particles(world, ParticleTypes.SOUL_FIRE_FLAME, cx, cy + 0.3, cz, 40, 1.0, 0.1, 1.0, 0.15);
			var magma = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.DUST_PILLAR,
					net.minecraft.world.level.block.Blocks.MAGMA_BLOCK.defaultBlockState());
			for (double ring = 1.5; ring <= r; ring += 1.5) AuraFx.ring(world, cx, cy, cz, ring, magma, (int) (ring * 7));
			AuraFx.sound(world, player, AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), 1.5f, 0.6f);
			AuraFx.sound(world, player, AuraSounds.DRAGON_FIREBALL_EXPLODE.value(), 1.2f, 0.7f);
			AuraFx.sound(world, player, AuraSounds.RAVAGER_ROAR.value(), 0.7f, 0.6f);
		}

		// The wave: a wall of fire rolling outward - flame columns on the front, glowing embers,
		// and a trail of smoke and scorched ground behind it.
		MinecraftServer server = player.getServer();
		final int steps = inferno ? 9 : 6;
		final double wall = inferno ? 2.8 : 1.6;
		for (int step = 1; step <= steps; step++) {
			final double radius = r * step / steps;
			final int s = step;
			AuraFx.later(server, step, () -> {
				int points = Math.max(8, (int) (radius * (inferno ? 12 : 9)));
				double height = wall * (1.0 - 0.5 * s / steps); // the wall sinks as it spreads
				for (int i = 0; i < points; i++) {
					double a = Math.PI * 2 * i / points + s * 0.2;
					double x = cx + Math.cos(a) * radius, z = cz + Math.sin(a) * radius;
					for (double y = 0; y < height; y += 0.4) {
						AuraFx.particles(world, ParticleTypes.FLAME, x, cy + y, z, 1, 0.05, 0.05, 0.05, 0.01);
					}
					if (i % 2 == 0) AuraFx.particles(world, AuraFx.dust(i % 4 == 0 ? EMBER_YELLOW : AuraType.FIRE.rgb, 1.8f), x, cy + 0.4, z, 1, 0.1, 0.2, 0.1, 0.0);
					if (inferno && i % 3 == 0) AuraFx.particles(world, ParticleTypes.LAVA, x, cy + 0.2, z, 1, 0.1, 0.1, 0.1, 0.0);
				}
				AuraFx.ring(world, cx, cy + 0.6, cz, radius * 0.85, ParticleTypes.LARGE_SMOKE, (int) (radius * 3));
				AuraFx.ring(world, cx, cy + 0.05, cz, radius * 0.7, ParticleTypes.LAVA, Math.max(2, (int) radius));
				if (s % 2 == 0) world.playSound(null, cx, cy, cz, AuraSounds.FIRE_AMBIENT.value(), SoundSource.PLAYERS, 1.5f, 0.6f);
			});
		}
		if (inferno) {
			// the scorched ground keeps smouldering for a while
			for (int t = steps + 2; t < steps + 60; t += 3) {
				AuraFx.later(server, t, () -> {
					var random = world.getRandom();
					for (int i = 0; i < 10; i++) {
						double a = random.nextDouble() * Math.PI * 2, d = Math.sqrt(random.nextDouble()) * r;
						double x = cx + Math.cos(a) * d, z = cz + Math.sin(a) * d;
						AuraFx.particles(world, i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, x, cy + 0.1, z, 1, 0.1, 0.05, 0.1, 0.02);
					}
				});
			}
		}
		// At the edge: fires at random spots, and always where someone was caught.
		AuraFx.later(server, steps + 1, () -> {
			if (!AuraFx.alive(player) || player.serverLevel() != world) return;
			magmaPools(player, cx, cy - 0.1, cz, r, inferno);
			AuraFire.scatter(world, player, new Vec3(cx, cy + 0.5, cz), r,
					inferno ? AuraConfig.INFERNO_SLAM_RANDOM_FIRES : AuraConfig.HEAT_WAVE_RANDOM_FIRES);
			if (AuraConfig.HEAT_WAVE_FIRE_UNDER_TARGETS) {
				for (net.minecraft.core.BlockPos pos : spots) AuraFire.light(world, player, pos);
			}
			world.playSound(null, cx, cy, cz, AuraSounds.FIRECHARGE_USE.value(), SoundSource.PLAYERS, 0.8f, 0.5f);
		});
	}

	/** Magma branch: the Heat Wave leaves pools at random spots inside it, the Inferno Slam one big pool at the centre. */
	private static void magmaPools(ServerPlayer player, double cx, double cy, double cz, double r, boolean inferno) {
		if (!Branch.is(player, Branch.MAGMA)) return;
		if (inferno) {
			MagmaPools.add(player, new Vec3(cx, cy, cz), AuraConfig.FIRE_MAGMA_INFERNO_POOL_RADIUS);
			return;
		}
		var random = player.getRandom();
		for (int i = 0; i < AuraConfig.FIRE_MAGMA_HEAT_WAVE_POOLS; i++) {
			double a = random.nextDouble() * Math.PI * 2, d = Math.sqrt(random.nextDouble()) * Math.max(0, r - AuraConfig.FIRE_MAGMA_HEAT_WAVE_POOL_RADIUS * 0.5);
			MagmaPools.add(player, new Vec3(cx + Math.cos(a) * d, cy, cz + Math.sin(a) * d), AuraConfig.FIRE_MAGMA_HEAT_WAVE_POOL_RADIUS);
		}
	}

	// ---------------------------------------------------------------
	// Passives driven by the server tick
	// ---------------------------------------------------------------

	/** Called every server tick per player for the passives that work over time. */
	/** Skyrunner: the last tick each player was gliding (Gale Rider lingers after it). */
	private static final Map<UUID, Long> LAST_GLIDE = new HashMap<>();

	/** True while Gale Rider's bonus counts: gliding now, or (Skyrunner) within the linger time of the last glide. */
	public static boolean galeActive(ServerPlayer player) {
		if (player.isFallFlying()) return true;
		if (!Branch.is(player, Branch.SKYRUNNER) || player.getServer() == null) return false;
		Long last = LAST_GLIDE.get(player.getUUID());
		return last != null && player.getServer().getTickCount() - last <= AuraConfig.WIND_SKYRUNNER_GALE_LINGER_TICKS;
	}

	/** Test hook: pretend the player was gliding at this tick. */
	public static void markGlide(ServerPlayer player, long tick) {
		LAST_GLIDE.put(player.getUUID(), tick);
	}

	public static void tickPassives(ServerPlayer player, AuraPlayerData data, long now) {
		if (player.isFallFlying()) LAST_GLIDE.put(player.getUUID(), now);
		ShadowCloak.tick(player, data, now);
		FireBending.tick(player, data, now);
		AirBending.tick(player, data, now);
		AbyssalBubble.tick(player, data, now);
		IceSpike.tick(player, data, now);
		IceShell.tick(player, data, now);
		AuraHalo.tick(player, data, now);
		Bloom.tick(player, data, now);
		Gardening.tick(player, data, now);
		Nightstalker.tick(player, data, now);
		Shatter.tick(player, data, now);
		DashDive.tick(player, now); // not only with Dash: a dive cut short by losing Dash must still end
		Poses.tickGlide(player, data); // every player, so the glide pose always ends
		if (hasAbility(data, Ability.GALE_RIDER)) galeRiderGlideFx(player, now);
		if (hasAbility(data, Ability.FEATHERFALL)) tickFeatherfall(player, now);
		if (hasAbility(data, Ability.FLOW) && now % 10 == 0) tickFlow(player, now);
		// Fireborn: never stays on fire (in lava it burns as normal)
		if (hasAbility(data, Ability.FIREBORN) && player.isOnFire() && !player.isInLava()) player.clearFire();
	}

	/** Featherfall: sneaking while falling (not gliding) keeps slow falling on. */
	private static void tickFeatherfall(ServerPlayer player, long now) {
		if (!player.isShiftKeyDown() || player.onGround() || player.isFallFlying() || player.isInWater()
				|| player.getKnownMovement().y >= 0) return;
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 10, 0, true, false, false));
		if (now % 3 == 0) {
			AuraFx.burst(player.serverLevel(), player.getX(), player.getY(), player.getZ(),
					AuraFx.dust(AuraType.WIND.rgb, 1.0f), 2, 0.25, 0.0);
		}
	}

	public static float applyFeatherfall(float damageMultiplier) {
		return damageMultiplier * AuraConfig.FEATHERFALL_DAMAGE_MULTIPLIER;
	}

	/**
	 * Flow, every 10 ticks while in water or rain. The healing is done by hand
	 * (1 HP every 50 ticks, same pace as Regeneration I): re-applying the real
	 * effect this often would keep resetting its heal timer.
	 */
	private static void tickFlow(ServerPlayer player, long now) {
		if (!player.isInWaterOrRain()) return;
		if (player.isInWater()) {
			player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 40, 0, true, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 40, 0, true, false, true));
		}
		int healEvery = Math.max(1, 50 >> Math.max(0, Math.min(5, AuraConfig.FLOW_REGEN_AMPLIFIER)));
		if (now % healEvery < 10 && player.getHealth() < player.getMaxHealth()) {
			player.heal(1.0f);
			AuraStats.add(player, AuraStats.FLOW_HEALED, 1);
			Vec3 c = AuraFx.chest(player);
			AuraFx.burst(player.serverLevel(), c.x, c.y, c.z, AuraFx.dust(AuraType.WATER.rgb, 1.0f), 5, 0.3, 0.0);
		}
	}
}
