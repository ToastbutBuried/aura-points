package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraTags;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * What Fate's cards do ({@link Fate} deals them): {@link #thrown} at someone, or {@link #play}ed on yourself. No card breaks a block,
 * takes an item or leaves anything behind: blocks, piano, boat, coin and chicken are only drawn (client/FateFx), delivered mobs
 * drop nothing and go again. A Table Slam throws the card at the dealer too, so every thrown card has to work on its own dealer.
 */
public final class FateCards {

	private FateCards() {
	}

	/** When Loaded Dice deals it more often. */
	enum Mood { PLAIN, RESCUE, CHAOS }

	public enum Card {
		HEADS_UP("Heads Up", "anvil", 0xB9B2CC, Mood.PLAIN, "a block falls on them", "it becomes your helmet"),
		SPECIAL_DELIVERY("Special Delivery", "egg", 0x7FCB6A, Mood.CHAOS, "an angry mob falls on them", "a tame one for you"),
		WRONG_FLOOR("Wrong Floor", "faller", 0x7EC4F0, Mood.CHAOS, "they fall from the sky", "so do you, as a slam"),
		PIANO("Piano", "piano", 0xD98AD0, Mood.CHAOS, "guess what falls", "it plays, friends speed up"),
		CHICKEN("Chicken", "chicken", 0xF4F0E0, Mood.RESCUE, "they are a chicken", "you are one, mobs ignore you"),
		BOAT("Boat", "boat", 0xD0955A, Mood.RESCUE, "stuck in a boat, on land", "yours drives, fast"),
		DEATH("Death", "skull", 0x9A6BD0, Mood.RESCUE, "13 seconds, unless they hit you", "your next death won't count"),
		COIN_FLIP("Coin Flip", "coin", 0xFFD45A, Mood.PLAIN, "a third of their health, or yours", "full health, or half"),
		COW_WEATHER("Cow Weather", "cow", 0x8FC0E8, Mood.CHAOS, "it rains cows on them", "a wall of cows round you"),
		LOOT_DROP("Loot Drop", "chest", 0xD0955A, Mood.PLAIN, "a chest falls: TNT inside", "a chest with something good"),
		FISH_FORECAST("Fish Forecast", "fish", 0xF0A848, Mood.RESCUE, "pufferfish rain", "cooked salmon rain"),
		FAN_CLUB("Fan Club", "fans", 0xF4E0A0, Mood.RESCUE, "ten chickens in their way", "ten chickens take hits for you"),
		CREEPER_HUG("Creeper Hug", "creeper", 0x6FC860, Mood.CHAOS, "a creeper: real, or confetti?", "one that hugs only enemies"),
		GOAT("Goat", "goat", 0xDCE6E4, Mood.PLAIN, "a goat has decided on them", "your next hits ram"),
		BEES("Bees", "bee", 0xFFC83C, Mood.CHAOS, "bees", "bees, on your side"),
		LAWYER("Lawyer", "lawyer", 0xB89A70, Mood.PLAIN, "each hit they land costs them", "he objects to hits on you"),
		TWIN("Twin", "twin", 0xA878D8, Mood.CHAOS, "an evil copy attacks them", "a copy of you fights along"),
		POCKET_SIZE("Pocket Size", "pocket", 0xC0A0E8, Mood.PLAIN, "tiny, with tiny hits", "tiny and fast"),
		BIG_BONED("Big Boned", "big", 0xE8A078, Mood.PLAIN, "huge and slow", "huge, with huge reach"),
		RUBBER("Rubber", "rubber", 0xE85868, Mood.PLAIN, "they bounce off everything", "you bounce, so do hits on you"),
		BUTTERFINGERS("Butterfingers", "butter", 0xFFE070, Mood.PLAIN, "their weapon slips away", "yours fights by itself"),
		STATUE("Statue", "statue", 0xA8ACB8, Mood.RESCUE, "they turn to stone", "you do, and nothing hurts"),
		MIRROR_WORLD("Mirror World", "mirror", 0xB8D8F8, Mood.PLAIN, "left is right for them", "the next hit goes back"),
		HICCUPS("Hiccups", "hiccup", 0xF0A8A0, Mood.PLAIN, "they hop at bad moments", "every hop dodges"),
		TREADMILL("Treadmill", "treadmill", 0x98A4B8, Mood.PLAIN, "they run and stay in place", "the ground carries you"),
		ELEVATOR_MUSIC("Elevator Music", "elevator", 0xC8A8D8, Mood.PLAIN, "they float up, with music", "so do you, sneak to get out"),
		YESTERDAY("Yesterday", "hourglass", 0xD8B860, Mood.RESCUE, "back to 10 seconds ago", "the same, with that health"),
		DOOR("Door", "door", 0xA06A3A, Mood.PLAIN, "a door drops them elsewhere", "a door to where you look"),
		TRADING_PLACES("Trading Places", "swap", 0x70A8F0, Mood.PLAIN, "swap with you", "swap with anyone near"),
		SHORT_TRIP("Short Trip", "suitcase", 0xC88850, Mood.RESCUE, "gone for a few seconds", "you go, and bring something"),
		LAG("Lag", "lag", 0x80B8D8, Mood.PLAIN, "they keep jumping back", "you skip forward"),
		HANDCUFFS("Handcuffs", "cuffs", 0xC0C4D0, Mood.CHAOS, "tied to whoever is nearest", "someone shares your damage"),
		REFUND("Refund", "receipt", 0x90D098, Mood.RESCUE, "the damage they did goes back", "the damage you took heals"),
		GLASS_CANNON("Glass Cannon", "glass", 0xBFE8FF, Mood.CHAOS, "they take double", "you deal and take double"),
		BORROWED_TALENT("Borrowed Talent", "talent", 0xFFD860, Mood.PLAIN, "a random ability hits them", "a random ability for you"),
		PRIVATE_MATTER("Private Matter", "curtain", 0xC84050, Mood.RESCUE, "only you two can fight", "nobody can touch you"),
		MIDAS("Midas", "midas", 0xFFC830, Mood.PLAIN, "their armor turns to gold", "your hits drop gold"),
		SPOTLIGHT("Spotlight", "spotlight", 0xFFF0A0, Mood.PLAIN, "everyone sees them", "friends near you hit harder"),
		FAKE_NEWS("Fake News", "news", 0xE8DCC0, Mood.RESCUE, "they believe they are dead", "you are dead, says the chat"),
		WEATHER_GIRL("Weather Girl", "cloud", 0xA8C8E8, Mood.PLAIN, "their own thundercloud", "your own small sun"),
		REVERSE("Reverse", "reverse", 0xE07078, Mood.PLAIN, "their last ability hits them", "the next ability goes back"),
		JOKER("Joker", "joker", 0xB0D860, Mood.CHAOS, "two random cards at once", "two random cards at once"),
		ENCORE("Encore", "encore", 0xE06070, Mood.PLAIN, "your last card, stronger", "your last card, stronger"),
		BLANK("Blank", "blank", 0xFFF8E8, Mood.PLAIN, "nothing. Really nothing", "you choose your next card");

		public final String title;
		/** The picture on its face (models/item/fate_card_PICTURE). */
		public final String picture;
		public final int rgb;
		final Mood mood;
		/** A few words each, for the line that shows when it is drawn. */
		public final String thrown, played;

		Card(String title, String picture, int rgb, Mood mood, String thrown, String played) {
			this.title = title;
			this.picture = picture;
			this.rgb = rgb;
			this.mood = mood;
			this.thrown = thrown;
			this.played = played;
		}
	}

	// ---------------------------------------------------------------
	// Shared
	// ---------------------------------------------------------------

	/** A card's damage: the dealer's own card hurts them less, and never to death. */
	static void hurt(ServerPlayer p, LivingEntity v, double damage) {
		if (v != p) {
			Handhelds.hurt(p, v, (float) damage);
			return;
		}
		float most = Math.min((float) (damage * AuraConfig.FATE_DRAW_SELF_DAMAGE), p.getHealth() - 1);
		if (most > 0) p.hurt(p.damageSources().magic(), most);
	}

	/** One of many small hits: it hurts, but nobody is knocked about by it. */
	static void sting(ServerPlayer p, LivingEntity v, double damage) {
		var m = FateStates.moving(v);
		v.invulnerableTime = 0;
		hurt(p, v, damage);
		v.setDeltaMovement(m);
	}

	static boolean boss(LivingEntity e) {
		return e.getType().is(AuraTags.BOSSES);
	}

	private static void tell(ServerPlayer p, Entity about, String text) {
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, about.getId(), text);
	}

	static void push(LivingEntity e, Vec3 away, double strength, double lift) {
		double kept = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		if (kept <= 0) return;
		Vec3 flat = new Vec3(away.x, 0, away.z);
		flat = flat.lengthSqr() < 1.0e-4 ? Vec3.ZERO : flat.normalize();
		e.setDeltaMovement(flat.scale(strength * kept).add(0, lift * kept, 0));
		e.hurtMarked = true;
	}

	/** How much air there is over {@code feet}, up to {@code most}. */
	static double room(ServerLevel level, Entity who, Vec3 feet, double most) {
		Vec3 from = feet.add(0, 0.5, 0), to = feet.add(0, most, 0);
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
		return hit.getType() == HitResult.Type.MISS ? most : hit.getLocation().y - feet.y;
	}

	static Vec3 ground(ServerLevel level, Entity who, Vec3 at) {
		HitResult hit = level.clip(new ClipContext(at.add(0, 1, 0), at.add(0, -12, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
		return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
	}

	// ---------------------------------------------------------------
	// Thrown and played
	// ---------------------------------------------------------------

	/** The card hit {@code v} (with a Table Slam also the dealer themselves). */
	static void thrown(ServerPlayer p, LivingEntity v, Card card, double power) {
		switch (card) {
			case HEADS_UP -> {
				int n = v.getRandom().nextInt(BLOCKS.length);
				drop(p, v, BuiltInRegistries.BLOCK.getKey(BLOCKS[n]).toString(), 12, 16, at -> blockLands(p, at, BLOCKS[n], heavy(n), power, v == p));
			}
			case SPECIAL_DELIVERY -> deliver(p, v, power);
			case WRONG_FLOOR -> lift(p, v, power, false);
			case PIANO -> drop(p, v, "piano", 15, 34, at -> pianoLands(p, at, power, v == p));
			case CHICKEN -> chicken(p, v, (int) ((v instanceof Player ? AuraConfig.FATE_CARD_CHICKEN_PLAYER_TICKS : AuraConfig.FATE_CARD_CHICKEN_TICKS) * power), false);
			case BOAT -> boat(p, v, (int) ((v instanceof Player ? AuraConfig.FATE_CARD_BOAT_PLAYER_TICKS : AuraConfig.FATE_CARD_BOAT_TICKS) * power), false);
			case DEATH -> doom(p, v, power);
			case COIN_FLIP -> COINS.add(new Coin(p, v, power, false));
			default -> FateMore.thrown(p, v, card, power);
		}
	}

	/** The card on yourself. */
	static void play(ServerPlayer p, Card card, double power) {
		switch (card) {
			case HEADS_UP -> {
				int n = p.getRandom().nextInt(BLOCKS.length);
				String id = BuiltInRegistries.BLOCK.getKey(BLOCKS[n]).toString();
				drop(p, p, id, 10, 0, at -> helmet(p, id, heavy(n), power));
			}
			case SPECIAL_DELIVERY -> deliver(p, null, power);
			case WRONG_FLOOR -> lift(p, p, power, true);
			case PIANO -> piano(p, power);
			case CHICKEN -> chicken(p, p, (int) (AuraConfig.FATE_CARD_CHICKEN_SELF_TICKS * power), true);
			case BOAT -> boat(p, p, (int) (AuraConfig.FATE_CARD_BOAT_SELF_TICKS * power), true);
			case DEATH -> {
				int ticks = (int) (AuraConfig.FATE_CARD_DEATH_WARD_TICKS * power);
				WARDS.put(p.getUUID(), (long) p.getServer().getTickCount() + ticks);
				tell(p, p, "ward," + ticks);
				Fate.sound(p.serverLevel(), p.position(), AuraSounds.BELL_RESONATE.value(), 0.8f, 0.8f);
			}
			case COIN_FLIP -> COINS.add(new Coin(p, p, power, true));
			default -> FateMore.play(p, card, power);
		}
	}

	// ---------------------------------------------------------------
	// Things that fall: Heads Up, Piano
	// ---------------------------------------------------------------

	private static final Block[] BLOCKS = {Blocks.WHITE_WOOL, Blocks.HAY_BLOCK, Blocks.MELON, Blocks.OAK_LOG, Blocks.STONE, Blocks.IRON_BLOCK, Blocks.ANVIL};

	/** 0 = wool .. 1 = anvil */
	private static double heavy(int n) {
		return n / (BLOCKS.length - 1.0);
	}

	/** Something on its way down over someone: it follows them until {@link #LOCK} ticks before it lands. client/FateFx does the same. */
	private static final class Drop {
		final ServerPlayer p;
		final LivingEntity over;
		final Consumer<Vec3> lands;
		final ServerLevel level;
		int left;
		Vec3 at;

		Drop(ServerPlayer p, LivingEntity over, Vec3 at, int ticks, Consumer<Vec3> lands) {
			this.p = p;
			this.over = over;
			this.at = at;
			this.lands = lands;
			level = p.serverLevel();
			left = ticks;
		}
	}

	public static final int LOCK = 3;
	private static final List<Drop> DROPS = new ArrayList<>();

	static void drop(ServerPlayer p, LivingEntity over, String kind, int ticks, int stays, Consumer<Vec3> lands) {
		Vec3 at = ground(p.serverLevel(), over, over.position());
		double height = Math.max(over.getBbHeight() + 0.5, room(p.serverLevel(), over, at, 9) - 1);
		DROPS.add(new Drop(p, over, at, ticks, lands));
		tell(p, over, String.format(Locale.ROOT, "drop,%s,%.3f,%.3f,%.3f,%.2f,%d,%d", kind, at.x, at.y, at.z, height, ticks, stays));
		Fate.sound(p.serverLevel(), at.add(0, height, 0), AuraSounds.FATE_WHISTLE.value(), 2.0f, 1.0f);
	}

	/** The same onto a spot, not onto somebody. */
	static void dropAt(ServerPlayer p, Vec3 at, String kind, int ticks, int stays, Consumer<Vec3> lands) {
		double height = Math.max(2, room(p.serverLevel(), p, at, 9) - 1);
		DROPS.add(new Drop(p, null, at, ticks, lands));
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, -1, String.format(Locale.ROOT, "drop,%s,%.3f,%.3f,%.3f,%.2f,%d,%d", kind, at.x, at.y, at.z, height, ticks, stays));
		Fate.sound(p.serverLevel(), at.add(0, height, 0), AuraSounds.FATE_WHISTLE.value(), 2.0f, 1.0f);
	}

	/** An explosion that breaks nothing; {@code dealer}: they get their share too. */
	static void boom(ServerPlayer p, Vec3 at, double damage, double r, boolean dealer) {
		ServerLevel level = p.serverLevel();
		AuraFx.particles(level, ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		Fate.sound(level, at, AuraSounds.GENERIC_EXPLODE.value(), 1.2f, 1.1f);
		for (LivingEntity e : under(p, at, r, dealer)) {
			double far = Math.max(0, e.position().subtract(at).horizontalDistance() - e.getBbWidth() / 2) / r;
			e.invulnerableTime = 0;
			hurt(p, e, damage * (1 - 0.5 * Math.min(1, far)));
			push(e, e.position().subtract(at), 0.9, 0.45);
		}
	}

	/** {@code at}, or where they stand when there is no room. */
	static Vec3 clear(ServerLevel level, LivingEntity who, Vec3 at) {
		Vec3 up = AuraFx.chest(who);
		return level.clip(new ClipContext(up, new Vec3(at.x, up.y, at.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS ? at : who.position();
	}

	/** They are up in the air already: the landing hurts as Wrong Floor's does, never more. */
	static void fallFrom(ServerPlayer p, LivingEntity v, double power) {
		FALLS.removeIf(f -> f.v == v);
		FALLS.add(new Fall(p, v, power * 0.7, false));
	}

	private static final String[] ODD = {"minecraft:flower_pot", "minecraft:cactus", "minecraft:dried_kelp_block", "minecraft:jack_o_lantern"};

	/** Back from a Short Trip: something on the head, and what else they bring. */
	static void souvenir(ServerPlayer p, LivingEntity v, boolean good, double power) {
		String hat = good ? "minecraft:cake" : ODD[v.getRandom().nextInt(ODD.length)];
		tell(p, v, "hat," + hat + ",160");
		if (!good) {
			hurt(p, v, AuraConfig.FATE_CARD_MOVE_DAMAGE * power);
			v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, true, true));
			return;
		}
		int ticks = (int) (240 * power);
		var gift = List.of(MobEffects.DAMAGE_BOOST, MobEffects.REGENERATION, MobEffects.DAMAGE_RESISTANCE, MobEffects.MOVEMENT_SPEED).get(v.getRandom().nextInt(4));
		v.addEffect(new MobEffectInstance(gift, gift == MobEffects.REGENERATION ? ticks / 2 : ticks, 0));
		if (v instanceof ServerPlayer q) Fate.say(q, "Back, with a cake and " + gift.value().getDisplayName().getString() + ".", 0xC88850);
	}

	private static boolean tickDrop(Drop d) {
		if (d.p.isRemoved() || d.p.level() != d.level) return true;
		if (d.left > LOCK && d.over != null && d.over.isAlive() && d.over.level() == d.level) d.at = new Vec3(d.over.getX(), d.at.y, d.over.getZ());
		if (--d.left > 0) return false;
		d.lands.accept(ground(d.level, d.p, d.at));
		return true;
	}

	/** Everyone a landing thing hits; with a Table Slam's own one the dealer too. */
	static List<LivingEntity> under(ServerPlayer p, Vec3 at, double r, boolean dealer) {
		List<LivingEntity> out = new ArrayList<>(p.serverLevel().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(r + 1, 2.5, r + 1), e -> {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z, reach = r + e.getBbWidth() / 2;
			return dx * dx + dz * dz <= reach * reach && (dealer && e == p || Handhelds.enemy(p, e));
		}));
		for (LivingEntity e : out) HitOrigin.mark(e, at.add(0, 4, 0));
		return out;
	}

	private static void blockLands(ServerPlayer p, Vec3 at, Block block, double heavy, double power, boolean dealer) {
		ServerLevel level = p.serverLevel();
		for (LivingEntity e : under(p, at, 0.7, dealer)) {
			hurt(p, e, Mth.lerp(heavy, AuraConfig.FATE_CARD_BLOCK_DAMAGE_MIN, AuraConfig.FATE_CARD_BLOCK_DAMAGE) * power);
			if (heavy > 0.6) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, true, true));
		}
		var state = block.defaultBlockState();
		Fate.sound(level, at, block == Blocks.ANVIL ? AuraSounds.ANVIL_LAND.value() : state.getSoundType().getPlaceSound(), 1.0f, block == Blocks.ANVIL ? 1.0f : 0.8f);
		if (heavy > 0.6) Fate.sound(level, at, AuraSounds.MACE_SMASH_GROUND.value(), 0.6f, 1.2f);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y + 0.3, at.z, 40, 0.4, 0.2, 0.4, 0.15);
	}

	private static void helmet(ServerPlayer p, String block, double heavy, double power) {
		if (!p.isAlive()) return;
		int ticks = (int) (AuraConfig.FATE_CARD_HELMET_TICKS * power), level = (int) Math.round(heavy * 3);
		p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, level, false, false, true));
		tell(p, p, "hat," + block + "," + ticks);
		var state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block)).defaultBlockState();
		Fate.sound(p.serverLevel(), p.getEyePosition(), state.getSoundType().getPlaceSound(), 1.0f, 1.1f);
		AuraFx.particles(p.serverLevel(), new BlockParticleOption(ParticleTypes.BLOCK, state), p.getX(), p.getEyeY() + 0.4, p.getZ(), 14, 0.25, 0.1, 0.25, 0.05);
	}

	private static void pianoLands(ServerPlayer p, Vec3 at, double power, boolean dealer) {
		ServerLevel level = p.serverLevel();
		for (LivingEntity e : under(p, at, AuraConfig.FATE_CARD_PIANO_RADIUS, dealer)) {
			hurt(p, e, AuraConfig.FATE_CARD_PIANO_DAMAGE * power);
			push(e, e.position().subtract(at), 0.35, 0.25);
		}
		// a fistful of wrong notes
		if (AuraFx.ready(p, "fate_piano", 2)) Fate.sound(level, at, AuraSounds.FATE_PIANO_CRASH.value(), 1.6f, 1.0f);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACK_CONCRETE.defaultBlockState()), at.x, at.y + 0.4, at.z, 60, 0.9, 0.3, 0.7, 0.2);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y + 0.6, at.z, 26, 0.7, 0.2, 0.4, 0.25);
		for (int i = 0; i < 9; i++) note(level, at.add((level.random.nextDouble() - 0.5) * 3, 0.8 + level.random.nextDouble() * 1.6, (level.random.nextDouble() - 0.5) * 3), i / 9.0);
	}

	private static void note(ServerLevel level, Vec3 at, double color) {
		// count 0: the first offset is the note's colour
		AuraFx.particles(level, ParticleTypes.NOTE, at.x, at.y, at.z, 0, color, 0, 0, 1);
	}

	/** The played piano. */
	private static final class Player88 {
		final ServerPlayer p;
		final ServerLevel level;
		final Vec3 at;
		final int all;
		int t;

		Player88(ServerPlayer p, Vec3 at, int all) {
			this.p = p;
			this.at = at;
			this.all = all;
			level = p.serverLevel();
		}
	}

	private static final List<Player88> PIANOS = new ArrayList<>();
	/** Half tones over F#3, -1 = rest: a small bouncing tune of its own, four ticks a step. */
	private static final int[] TUNE = {6, 10, 13, 10, 18, -1, 13, 10, 8, 11, 15, 11, 18, -1, 15, 11, 6, 10, 13, 18, 22, -1, 18, 13, 11, 8, 11, 15, 13, -1, 6, -1};
	private static final int[] BASS = {6, 6, 11, 11, 6, 6, 1, 6};

	private static void piano(ServerPlayer p, double power) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		ServerLevel level = p.serverLevel();
		Vec3 side = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw)).scale(2.1), want = p.position().add(side);
		// a wall in the way: the other side
		if (level.clip(new ClipContext(AuraFx.chest(p), want.add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) want = p.position().subtract(side);
		Vec3 at = ground(level, p, want);
		int ticks = (int) (AuraConfig.FATE_CARD_PIANO_TICKS * power);
		PIANOS.removeIf(o -> o.p == p);
		PIANOS.add(new Player88(p, at, ticks));
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, -1, String.format(Locale.ROOT, "drop,piano,%.3f,%.3f,%.3f,%.2f,%d,%d", at.x, at.y, at.z, Math.max(2, room(level, p, at, 9) - 1), 10, ticks));
	}

	private static boolean tickPiano(Player88 m) {
		if (m.p.isRemoved() || m.p.level() != m.level || m.t++ > m.all) return true;
		int t = m.t - 11;
		if (t == 0) {
			Fate.sound(m.level, m.at, AuraSounds.NOTE_BLOCK_BASS.value(), 1.5f, 0.6f);
			AuraFx.particles(m.level, ParticleTypes.CLOUD, m.at.x, m.at.y + 0.1, m.at.z, 14, 0.8, 0.05, 0.6, 0.03);
		}
		if (t < 6) return false;
		if (t % 4 == 0) {
			int step = t / 4 - 2, n = TUNE[Math.floorMod(step, TUNE.length)];
			if (n >= 0) {
				Fate.sound(m.level, m.at, AuraSounds.FATE_PIANO_NOTE.value(), 1.3f, (float) Math.pow(2, (n - 12) / 12.0));
				note(m.level, m.at.add((m.level.random.nextDouble() - 0.5) * 1.4, 1.5, (m.level.random.nextDouble() - 0.5) * 0.8), n / 24.0);
			}
			if (Math.floorMod(step, 4) == 0) Fate.sound(m.level, m.at, AuraSounds.NOTE_BLOCK_BASS.value(), 1.0f, (float) Math.pow(2, (BASS[Math.floorMod(step / 4, BASS.length)] - 12) / 12.0));
		}
		if (t % 10 == 0) {
			double r = AuraConfig.FATE_CARD_PIANO_HEAR;
			for (Player e : m.level.players()) {
				if (e.position().distanceToSqr(m.at) > r * r || e != m.p && !Light.friend(m.p, e)) continue;
				e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 30, 1, true, false, true));
				e.addEffect(new MobEffectInstance(MobEffects.JUMP, 30, 0, true, false, true));
			}
		}
		return false;
	}

	// ---------------------------------------------------------------
	// Special Delivery
	// ---------------------------------------------------------------

	static final String MOB_TAG = "aurapoints_fate_mob";
	private static final List<EntityType<? extends Mob>> MOBS = List.of(EntityType.HUSK, EntityType.SPIDER, EntityType.VINDICATOR, EntityType.POLAR_BEAR);

	private static final class Delivery {
		final ServerPlayer p;
		/** Who it is angry at; null = tame: at whoever is near its owner. */
		LivingEntity victim;
		final boolean tame;
		final double power;
		final int all;
		int t;
		boolean down;

		Delivery(ServerPlayer p, LivingEntity victim, double power, int all) {
			this.power = power;
			this.p = p;
			this.victim = victim;
			tame = victim == null;
			this.all = all;
		}
	}

	private static final Map<Mob, Delivery> DELIVERED = new HashMap<>();

	public static boolean isDelivered(Entity e) {
		return e instanceof Mob m && (DELIVERED.containsKey(m) || FateGuests.is(m));
	}

	/** Whose card brought this mob along (never one of their own targets), null = nobody's. */
	public static ServerPlayer ownerOf(Entity e) {
		if (DELIVERED.isEmpty() && FateGuests.none() || !(e instanceof Mob m)) return null;
		Delivery d = DELIVERED.get(m);
		return d != null ? d.p : FateGuests.ownerOf(m);
	}

	/** One from before a crash. */
	public static boolean isLeftover(Entity e) {
		return e instanceof Mob && e.getTags().contains(MOB_TAG) && !isDelivered(e);
	}

	private static void deliver(ServerPlayer p, LivingEntity victim, double power) {
		ServerLevel level = p.serverLevel();
		EntityType<? extends Mob> type = MOBS.get(p.getRandom().nextInt(MOBS.size()));
		Mob mob = type.create(level);
		if (mob == null) return;
		Vec3 at = victim != null ? victim.position() : p.position().add(new Vec3(p.getLookAngle().x, 0, p.getLookAngle().z).normalize().scale(1.8));
		double up = Mth.clamp(room(level, p, at, 9) - mob.getBbHeight() - 0.2, 0, 7);
		mob.moveTo(at.x, at.y + up, at.z, p.getYRot(), 0);
		if (type == EntityType.VINDICATOR) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		for (EquipmentSlot s : EquipmentSlot.values()) mob.setDropChance(s, 0);
		mob.addTag(MOB_TAG);
		mob.setPersistenceRequired();
		mob.setCanPickUpLoot(false);
		DELIVERED.put(mob, new Delivery(p, victim, power, (int) (AuraConfig.FATE_CARD_MOB_TICKS * power)));
		level.addFreshEntity(mob);
		AuraFx.particles(level, ParticleTypes.POOF, at.x, at.y + up + 0.5, at.z, 16, 0.4, 0.3, 0.4, 0.03);
		Fate.sound(level, at.add(0, up, 0), AuraSounds.CHICKEN_EGG.value(), 1.4f, 0.6f);
	}

	private static boolean tickDelivery(Mob mob, Delivery d) {
		if (!mob.isAlive() || mob.isRemoved()) return true;
		boolean over = d.t++ > d.all || d.p.isRemoved() || d.p.level() != mob.level() || !d.tame && !d.victim.isAlive();
		if (over) {
			poof(mob);
			return true;
		}
		mob.fallDistance = 0;
		if (!d.down) {
			if (!mob.onGround() && d.t < 60) {
				mob.setDeltaMovement(0, Math.min(-0.5, mob.getDeltaMovement().y), 0);
				return false;
			}
			d.down = true;
			ServerLevel level = (ServerLevel) mob.level();
			Fate.sound(level, mob.position(), AuraSounds.MACE_SMASH_AIR.value(), 0.8f, 0.9f);
			AuraFx.particles(level, ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1, mob.getZ(), 12, 0.5, 0.05, 0.5, 0.04);
			if (!d.tame && d.victim.distanceToSqr(mob) < 4) hurt(d.p, d.victim, 3);
		}
		if (d.tame && (d.victim == null || !d.victim.isAlive() || d.t % 20 == 0)) {
			d.victim = null;
			double best = Double.MAX_VALUE;
			for (LivingEntity e : Handhelds.enemies(d.p, (ServerLevel) mob.level(), AuraFx.chest(d.p), 14)) {
				if (isDelivered(e) || !(e instanceof Player || e instanceof net.minecraft.world.entity.monster.Enemy) || e.distanceToSqr(mob) >= best) continue;
				best = e.distanceToSqr(mob);
				d.victim = e;
			}
		}
		if (mob.getTarget() != d.victim) mob.setTarget(d.victim);
		if (d.victim == null && d.t % 10 == 0 && mob.distanceToSqr(d.p) > 12) mob.getNavigation().moveTo(d.p, 1.2);
		return false;
	}

	static void poof(Mob mob) {
		if (mob.level() instanceof ServerLevel level) {
			AuraFx.particles(level, ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(), 18, 0.4, 0.4, 0.4, 0.03);
			Fate.sound(level, mob.position(), AuraSounds.FATE_FLUTTER.value(), 1.0f, 1.0f);
		}
		mob.discard();
	}

	// ---------------------------------------------------------------
	// Wrong Floor
	// ---------------------------------------------------------------

	private static final class Fall {
		final ServerPlayer p;
		final LivingEntity v;
		final double power;
		final boolean own;
		int t;

		Fall(ServerPlayer p, LivingEntity v, double power, boolean own) {
			this.p = p;
			this.v = v;
			this.power = power;
			this.own = own;
		}
	}

	private static final List<Fall> FALLS = new ArrayList<>();

	private static void lift(ServerPlayer p, LivingEntity v, double power, boolean own) {
		ServerLevel level = p.serverLevel();
		double up = room(level, v, v.position(), AuraConfig.FATE_CARD_FALL_HEIGHT + v.getBbHeight()) - v.getBbHeight() - 0.3;
		// no sky, or nobody to lift: only the hit
		if (up < 3 || boss(v) || Rooted.isRooted(v) || v instanceof ServerPlayer o && com.toast.aurapoints.arena.Duel.holdsStill(o)) {
			if (own) landed(new Fall(p, v, power, true));
			else hurt(p, v, AuraConfig.FATE_CARD_FALL_DAMAGE * 0.6 * power);
			return;
		}
		FALLS.removeIf(f -> f.v == v);
		FALLS.add(new Fall(p, v, power, own));
		AuraFx.particles(level, ParticleTypes.REVERSE_PORTAL, v.getX(), v.getY() + 1, v.getZ(), 40, 0.3, 0.7, 0.3, 0.05);
		Fate.sound(level, v.position(), AuraSounds.CHORUS_FRUIT_TELEPORT.value(), 1.0f, 1.2f);
		if (v.isPassenger()) v.stopRiding();
		if (v instanceof ServerPlayer o) o.connection.teleport(v.getX(), v.getY() + up, v.getZ(), v.getYRot(), v.getXRot());
		else v.teleportTo(v.getX(), v.getY() + up, v.getZ());
		v.setDeltaMovement(0, -0.4, 0);
		v.hurtMarked = true;
		v.fallDistance = 0;
		AuraFx.particles(level, ParticleTypes.CLOUD, v.getX(), v.getY() + 0.2, v.getZ(), 20, 0.5, 0.2, 0.5, 0.05);
		Fate.sound(level, v.position(), AuraSounds.FATE_LIFT_DING.value(), 1.2f, 1.0f);
	}

	private static boolean tickFall(Fall f) {
		if (!f.v.isAlive() || f.v.isRemoved() || f.p.isRemoved() || f.v.level() != f.p.level() || f.t++ > 100) return true;
		f.v.fallDistance = 0;
		if (f.t < 4) return false;
		if (!f.v.onGround() && !f.v.isInWater() && !f.v.isInLava()) {
			AuraFx.particles((ServerLevel) f.v.level(), ParticleTypes.CLOUD, f.v.getX(), f.v.getY() + f.v.getBbHeight(), f.v.getZ(), 1, 0.15, 0.1, 0.15, 0);
			return false;
		}
		landed(f);
		return true;
	}

	private static void landed(Fall f) {
		ServerLevel level = f.p.serverLevel();
		Vec3 at = f.v.position();
		if (f.own) {
			double r = AuraConfig.FATE_CARD_FALL_RADIUS;
			for (LivingEntity e : Handhelds.enemies(f.p, level, at.add(0, 0.5, 0), r)) {
				HitOrigin.mark(e, at);
				hurt(f.p, e, AuraConfig.FATE_CARD_FALL_SLAM * f.power);
				push(e, e.position().subtract(at), 0.5, 0.4);
			}
			AuraFx.ring(level, at.x, at.y + 0.15, at.z, r, ParticleTypes.CLOUD, 34);
			Fate.sound(level, at, AuraSounds.MACE_SMASH_GROUND_HEAVY.value(), 0.9f, 1.0f);
		} else {
			hurt(f.p, f.v, AuraConfig.FATE_CARD_FALL_DAMAGE * f.power);
			Fate.sound(level, at, AuraSounds.MACE_SMASH_GROUND.value(), 0.9f, 0.9f);
		}
		var below = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
		if (!below.isAir()) AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, below), at.x, at.y + 0.1, at.z, 40, 0.6, 0.1, 0.6, 0.15);
	}

	// ---------------------------------------------------------------
	// Chicken
	// ---------------------------------------------------------------

	private static final class Chick {
		final ServerPlayer p;
		final boolean own;
		int left;

		Chick(ServerPlayer p, int left, boolean own) {
			this.p = p;
			this.left = left;
			this.own = own;
		}
	}

	private static final Map<LivingEntity, Chick> CHICKENS = new HashMap<>();

	/** Turned into one by an enemy: no abilities. */
	public static boolean isCursedChicken(Player p) {
		Chick c = CHICKENS.get(p);
		return c != null && !c.own || FateStates.holds(p);
	}

	/** One by choice: just a chicken, mobs don't look twice. */
	public static boolean isPlainChicken(Player p) {
		if (FateStates.unseen(p)) return true;
		return isOwnChicken(p);
	}

	private static boolean isOwnChicken(Player p) {
		Chick c = CHICKENS.get(p);
		return c != null && c.own;
	}

	private static void chicken(ServerPlayer p, LivingEntity v, int ticks, boolean own) {
		if (boss(v)) {
			hurt(p, v, 6);
			return;
		}
		CHICKENS.put(v, new Chick(p, ticks, own));
		tell(p, v, "chicken," + ticks);
		v.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, ticks, 0, true, false, false));
		if (own) for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) m.setTarget(null);
		if (v instanceof ServerPlayer o && !own) Fate.say(o, "You are a chicken.", Card.CHICKEN.rgb);
		feathers(v);
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.CHICKEN_HURT.value(), 1.2f, 0.8f);
	}

	private static void feathers(LivingEntity v) {
		if (!(v.level() instanceof ServerLevel level)) return;
		AuraFx.particles(level, ParticleTypes.POOF, v.getX(), v.getY() + 0.5, v.getZ(), 14, 0.35, 0.4, 0.35, 0.03);
		AuraFx.particles(level, new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.FEATHER)), v.getX(), v.getY() + 0.6, v.getZ(), 16, 0.3, 0.3, 0.3, 0.08);
	}

	private static boolean tickChick(LivingEntity v, Chick c) {
		if (!v.isAlive() || v.isRemoved()) return true;
		if (c.left-- <= 0) {
			v.removeEffect(MobEffects.SLOW_FALLING);
			feathers(v);
			return true;
		}
		ServerLevel level = (ServerLevel) v.level();
		if (c.left % 30 == 0) Fate.sound(level, v.position(), AuraSounds.CHICKEN_AMBIENT.value(), 1.0f, 1.0f);
		if (v instanceof Mob m) {
			m.setTarget(null);
			// it runs about like one
			if (c.left % 12 == 0) m.getNavigation().moveTo(m.getX() + (level.random.nextDouble() - 0.5) * 10, m.getY(), m.getZ() + (level.random.nextDouble() - 0.5) * 10, 1.3);
		}
		return false;
	}

	/** Attacking or using a card: no chicken does that. */
	static void showYourself(ServerPlayer p) {
		if (!isOwnChicken(p)) return;
		CHICKENS.remove(p);
		p.removeEffect(MobEffects.SLOW_FALLING);
		tell(p, p, "chicken,0");
		feathers(p);
	}

	// ---------------------------------------------------------------
	// Boat
	// ---------------------------------------------------------------

	private static final ResourceLocation SAIL = ResourceLocation.fromNamespaceAndPath("aurapoints", "fate_boat");

	private static final class Sail {
		final ServerPlayer p;
		final boolean own;
		final Map<LivingEntity, Integer> rammed = new HashMap<>();
		int left;
		Vec3 last;

		Sail(ServerPlayer p, int left, boolean own, Vec3 last) {
			this.p = p;
			this.left = left;
			this.own = own;
			this.last = last;
		}
	}

	private static final Map<LivingEntity, Sail> BOATS = new HashMap<>();

	private static void boat(ServerPlayer p, LivingEntity v, int ticks, boolean own) {
		// held by something else already, or too big for a boat
		if (!own && (boss(v) || Rooted.isRooted(v))) {
			hurt(p, v, 6);
			return;
		}
		dock(v);
		ServerLevel level = p.serverLevel();
		BOATS.put(v, new Sail(p, ticks, own, v.position()));
		tell(p, v, "boat," + ticks);
		Fate.sound(level, v.position(), AuraSounds.BOAT_PADDLE_LAND.value(), 1.2f, 0.8f);
		Fate.sound(level, v.position(), AuraSounds.WOOD_HIT.value(), 1.0f, 0.7f);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), v.getX(), v.getY() + 0.3, v.getZ(), 24, 0.6, 0.2, 0.6, 0.1);
		if (!own) {
			hurt(p, v, 3);
			if (v.isAlive()) Rooted.lock(v, ground(level, v, v.position()), false);
			return;
		}
		var speed = v.getAttribute(Attributes.MOVEMENT_SPEED);
		var step = v.getAttribute(Attributes.STEP_HEIGHT);
		if (speed != null) speed.addTransientModifier(new AttributeModifier(SAIL, AuraConfig.FATE_CARD_BOAT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		if (step != null) step.addTransientModifier(new AttributeModifier(SAIL, 0.5, AttributeModifier.Operation.ADD_VALUE));
	}

	private static boolean tickSail(LivingEntity v, Sail s) {
		if (!v.isAlive() || v.isRemoved() || s.left-- <= 0) {
			ashore(v, s);
			return true;
		}
		if (!s.own) return false;
		ServerLevel level = (ServerLevel) v.level();
		Vec3 way = v.position().subtract(s.last);
		s.last = v.position();
		double fast = way.horizontalDistance();
		if (fast < 0.12 || fast > 4) return false;
		if (s.left % 6 == 0 && v.onGround()) Fate.sound(level, v.position(), AuraSounds.BOAT_PADDLE_LAND.value(), 0.8f, 1.2f);
		var below = level.getBlockState(BlockPos.containing(v.getX(), v.getY() - 0.2, v.getZ()));
		if (!below.isAir()) AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, below), v.getX(), v.getY() + 0.1, v.getZ(), 4, 0.5, 0.05, 0.5, 0.05);
		s.rammed.replaceAll((e, n) -> n - 1);
		s.rammed.values().removeIf(n -> n <= 0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(0.8, 0.2, 0.8), e -> !s.rammed.containsKey(e) && Handhelds.enemy(s.p, e))) {
			s.rammed.put(e, 20);
			hurt(s.p, e, AuraConfig.FATE_CARD_BOAT_RAM);
			push(e, way, 0.8, 0.35);
			Fate.sound(level, e.position(), AuraSounds.WOOD_HIT.value(), 1.2f, 0.6f);
		}
		return false;
	}

	private static void ashore(LivingEntity v, Sail s) {
		if (!s.own) {
			Rooted.unlock(v);
		} else {
			var speed = v.getAttribute(Attributes.MOVEMENT_SPEED);
			var step = v.getAttribute(Attributes.STEP_HEIGHT);
			if (speed != null) speed.removeModifier(SAIL);
			if (step != null) step.removeModifier(SAIL);
		}
		if (v.level() instanceof ServerLevel level) AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), v.getX(), v.getY() + 0.3, v.getZ(), 30, 0.6, 0.2, 0.6, 0.15);
	}

	private static void dock(LivingEntity v) {
		Sail s = BOATS.remove(v);
		if (s == null) return;
		ashore(v, s);
		tell(s.p, v, "boat,0");
	}

	// ---------------------------------------------------------------
	// Death
	// ---------------------------------------------------------------

	private static final class Doom {
		final ServerPlayer p;
		final LivingEntity v;
		final double power;
		int left = Math.max(20, AuraConfig.FATE_CARD_DEATH_TICKS);

		Doom(ServerPlayer p, LivingEntity v, double power) {
			this.p = p;
			this.v = v;
			this.power = power;
		}
	}

	private static final List<Doom> DOOMS = new ArrayList<>();
	/** Death on yourself: until when the next death does not count. */
	private static final Map<UUID, Long> WARDS = new HashMap<>();

	private static void doom(ServerPlayer p, LivingEntity v, double power) {
		DOOMS.removeIf(d -> d.v == v);
		Doom d = new Doom(p, v, power);
		DOOMS.add(d);
		tell(p, v, "doom," + d.left);
		Fate.sound(p.serverLevel(), v.position(), AuraSounds.BELL_BLOCK.value(), 1.2f, 0.5f);
		if (v instanceof ServerPlayer o && o != p) Fate.say(o, "Death has your name. Hit " + p.getGameProfile().getName() + " to take it back.", 0x9A6BD0);
		else if (v == p) Fate.say(p, "Death has your name too, until someone hits you.", 0x9A6BD0);
	}

	private static boolean tickDoom(Doom d) {
		if (!d.v.isAlive() || d.v.isRemoved() || d.p.isRemoved() || d.v.level() != d.p.level()) {
			tell(d.p, d.v, "doom,0");
			return true;
		}
		ServerLevel level = d.p.serverLevel();
		if (d.left % 20 == 0 && d.left > 0) Fate.sound(level, d.v.position(), AuraSounds.NOTE_BLOCK_HAT.value(), d.left <= 60 ? 1.6f : 0.7f, d.left <= 60 ? 0.6f : 0.9f);
		if (d.left-- > 0) return false;
		Vec3 c = AuraFx.chest(d.v);
		hurt(d.p, d.v, AuraConfig.FATE_CARD_DEATH_DAMAGE * d.power);
		AuraFx.particles(level, ParticleTypes.SOUL, c.x, c.y, c.z, 26, 0.35, 0.6, 0.35, 0.05);
		AuraFx.particles(level, ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 20, 0.3, 0.6, 0.3, 0.02);
		Fate.sound(level, c, AuraSounds.BELL_BLOCK.value(), 1.6f, 0.5f);
		Fate.sound(level, c, AuraSounds.SOUL_ESCAPE.value(), 1.6f, 0.6f);
		return true;
	}

	/** Played on yourself: a killing blow leaves you standing (AuraPoints.onDamagePre). Returns what is left of the hit. */
	public static float spared(ServerPlayer p, float damage, DamageSource source) {
		FateMore.hurtBy(p, damage, source);
		Long until = WARDS.get(p.getUUID());
		if (until == null || p.getServer() == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || damage < p.getHealth() + p.getAbsorptionAmount()) return damage;
		WARDS.remove(p.getUUID());
		if (p.getServer().getTickCount() > until) return damage;
		p.setHealth(Math.min(p.getMaxHealth(), AuraConfig.FATE_CARD_DEATH_WARD_HEALTH));
		p.invulnerableTime = 20;
		tell(p, p, "ward,0");
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), ParticleTypes.SOUL, c.x, c.y, c.z, 30, 0.4, 0.7, 0.4, 0.06);
		AuraFx.burst(p.serverLevel(), c.x, c.y, c.z, AuraFx.dust(Card.DEATH.rgb, 1.5f), 40, 0.6, 0.1);
		Fate.sound(p.serverLevel(), c, AuraSounds.TOTEM_USE.value(), 0.8f, 0.7f);
		Fate.say(p, "That death did not count.", Card.DEATH.rgb);
		return 0;
	}

	// ---------------------------------------------------------------
	// Coin Flip
	// ---------------------------------------------------------------

	private static final class Coin {
		final ServerPlayer p;
		final LivingEntity v;
		final double power;
		final boolean own, heads;
		int left = 26;

		Coin(ServerPlayer p, LivingEntity v, double power, boolean own) {
			this.p = p;
			this.v = v;
			this.power = power;
			this.own = own;
			heads = devHeads != null ? devHeads : p.getRandom().nextBoolean();
			tell(p, v, "coin," + (heads ? 1 : 0) + "," + left);
			Fate.sound(p.serverLevel(), AuraFx.chest(v), AuraSounds.FATE_COIN_FLIP.value(), 1.2f, 1.0f);
		}
	}

	private static final List<Coin> COINS = new ArrayList<>();
	/** DEV ONLY: how the next coins land. */
	public static Boolean devHeads;

	private static boolean tickCoin(Coin c) {
		if (!c.v.isAlive() || c.v.isRemoved() || !c.p.isAlive() || c.p.isRemoved() || c.v.level() != c.p.level()) return true;
		ServerLevel level = c.p.serverLevel();
		if (--c.left > 0) return false;
		Vec3 at = AuraFx.chest(c.v);
		Fate.sound(level, at, (c.heads ? AuraSounds.FATE_COIN_HEADS : AuraSounds.FATE_COIN_TAILS).value(), 1.2f, 1.0f);
		AuraFx.burst(level, at.x, at.y + 0.8, at.z, AuraFx.dust(c.heads ? 0x6FE08A : 0xE0525A, 1.2f), 26, 0.3, 0.1);
		// a third of what is left, so no coin ever kills
		float share = (float) AuraConfig.FATE_CARD_COIN_SHARE, most = (float) (AuraConfig.FATE_CARD_COIN_MOST * c.power);
		if (c.own) {
			Fate.say(c.p, c.heads ? "Heads! Full health." : "Tails. Half your health.", c.heads ? 0x6FE08A : 0xE0525A);
			if (c.heads) c.p.setHealth(c.p.getMaxHealth());
			else {
				c.p.setHealth(Math.max(1, c.p.getHealth() / 2));
				Fate.badHand(c.p);
			}
		} else if (c.v == c.p) {
			Fate.say(c.p, "A third of your own health.", 0xE0525A);
			c.p.setHealth(Math.max(1, c.p.getHealth() - Math.min(most, c.p.getHealth() * share)));
		} else if (c.heads) {
			Fate.say(c.p, "Heads! A third of their health.", 0x6FE08A);
			// the bonus against mobs lifts the cap, never the third
			c.v.hurt(level.damageSources().playerAttack(c.p), Math.min(AuraAbilities.vsMob(c.v, most), c.v.getHealth() * share));
		} else {
			Fate.say(c.p, "Tails. A third of yours.", 0xE0525A);
			c.p.setHealth(Math.max(1, c.p.getHealth() - Math.min(most, c.p.getHealth() * share)));
			Fate.badHand(c.p);
		}
		return true;
	}

	// ---------------------------------------------------------------
	// Damage, ticks, cleaning up
	// ---------------------------------------------------------------

	/** AuraPoints.onIncomingDamage: what is left of the hit, negative = no hit at all. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof LivingEntity by)) return amount;
		if (by instanceof Mob mob) {
			Delivery d = DELIVERED.get(mob);
			if (d != null) {
				// whatever it is, it bites the same. Its bites are the dealer's: friends are safe, kills count, and a duel knows whose they are
				float bite = (float) (AuraConfig.FATE_CARD_MOB_DAMAGE * d.power);
				if (victim == d.p && !d.tame && d.victim == victim) return bite;
				if (Handhelds.enemy(d.p, victim)) Handhelds.hurt(d.p, victim, bite);
				return -1;
			}
		}
		if (ownerOf(victim) == by) return -1;
		Chick c = CHICKENS.get(by);
		if (c != null && !c.own) amount *= (float) AuraConfig.FATE_CARD_CHICKEN_DAMAGE;
		else if (c != null && by instanceof ServerPlayer p) showYourself(p);
		if (!DOOMS.isEmpty() && amount > 0 && victim instanceof ServerPlayer p) {
			for (Iterator<Doom> it = DOOMS.iterator(); it.hasNext(); ) {
				Doom d = it.next();
				if (d.p != p || d.v != by && d.v != p) continue;
				it.remove();
				tell(p, d.v, "doom,0");
				Fate.sound(p.serverLevel(), AuraFx.chest(d.v), AuraSounds.FIRE_EXTINGUISH.value(), 0.6f, 1.4f);
				if (d.v instanceof ServerPlayer o) Fate.say(o, "Death looks away.", 0xC9B8E8);
			}
		}
		return amount;
	}

	private static <K, V> void tickMap(Map<K, V> map, java.util.function.BiPredicate<K, V> over) {
		if (map.isEmpty()) return;
		for (var e : new ArrayList<>(map.entrySet())) if (over.test(e.getKey(), e.getValue())) map.remove(e.getKey(), e.getValue());
	}

	private static <T> void tickList(List<T> list, java.util.function.Predicate<T> over) {
		if (list.isEmpty()) return;
		for (T t : new ArrayList<>(list)) if (over.test(t)) list.remove(t);
	}

	static void tickAll(MinecraftServer server) {
		tickList(DROPS, FateCards::tickDrop);
		tickList(PIANOS, FateCards::tickPiano);
		tickList(FALLS, FateCards::tickFall);
		tickList(DOOMS, FateCards::tickDoom);
		tickList(COINS, FateCards::tickCoin);
		tickMap(DELIVERED, FateCards::tickDelivery);
		tickMap(CHICKENS, FateCards::tickChick);
		tickMap(BOATS, FateCards::tickSail);
		FateStates.tickAll();
		FateGuests.tickAll();
		FateHouse.tickAll();
		FateMore.tickAll(server);
		if (!WARDS.isEmpty()) WARDS.values().removeIf(until -> server.getTickCount() > until);
	}

	/** Logged out: whatever was theirs goes, whatever held them lets go. */
	static void forget(ServerPlayer p) {
		DROPS.removeIf(d -> d.p == p);
		PIANOS.removeIf(m -> m.p == p);
		FALLS.removeIf(f -> f.p == p || f.v == p);
		DOOMS.removeIf(d -> d.p == p || d.v == p);
		COINS.removeIf(c -> c.p == p || c.v == p);
		CHICKENS.remove(p);
		dock(p);
		FateStates.forget(p);
		FateGuests.forget(p);
		FateHouse.forget(p);
		FateMore.forget(p);
		WARDS.remove(p.getUUID());
		for (Mob m : new ArrayList<>(DELIVERED.keySet())) {
			Delivery d = DELIVERED.get(m);
			if (d.p != p && d.victim != p) continue;
			DELIVERED.remove(m);
			poof(m);
		}
	}

	static void clearAll() {
		DROPS.clear();
		PIANOS.clear();
		FALLS.clear();
		DOOMS.clear();
		COINS.clear();
		CHICKENS.clear();
		FateStates.clearAll();
		FateGuests.clearAll();
		FateHouse.clearAll();
		FateMore.clearAll();
		for (LivingEntity v : new ArrayList<>(BOATS.keySet())) dock(v);
		WARDS.clear();
		for (Mob m : new ArrayList<>(DELIVERED.keySet())) m.discard();
		DELIVERED.clear();
	}

	/** DEV ONLY: one line on what is going on around {@code v}. */
	public static String devState(LivingEntity v) {
		return "chicken " + CHICKENS.containsKey(v) + " boat " + BOATS.containsKey(v) + " rooted " + Rooted.isRooted(v) + " doomed " + DOOMS.stream().anyMatch(d -> d.v == v)
				+ " ward " + WARDS.containsKey(v.getUUID()) + " delivered " + DELIVERED.size() + " falling " + FALLS.size() + " pianos " + PIANOS.size() + " states " + FateStates.devList(v) + " guests " + FateGuests.count();
	}

	public static void devThrown(ServerPlayer p, LivingEntity v, Card card) {
		thrown(p, v, card, 1);
	}

	public static void devPlay(ServerPlayer p, Card card) {
		play(p, card, 1);
	}

	public static List<Mob> devDelivered() {
		return new ArrayList<>(DELIVERED.keySet());
	}
}
