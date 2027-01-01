package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Store;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;

/** Dev only: {@code /classdev test cook}. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class CookDev {
	private CookDev() {
	}

	private static final HunterDevSteps T = new HunterDevSteps("cook", 600, 1000);
	private static ServerPlayer a, b;
	private static Mob z;
	private static BlockState lit;

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2)).then(Commands.literal("test").then(Commands.literal("cook").executes(c -> {
			if (T.busy()) return 0;
			T.begin(c.getSource().getServer());
			plan();
			return 1;
		}))));
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (T.busy()) T.tick();
	}

	private static Cook kit(ServerPlayer p) {
		return Classes.kit(p, Cook.class);
	}

	private static BlockPos fire() {
		return T.middle.offset(0, 1, 2);
	}

	private static void hold(ServerPlayer p, Item i, int n) {
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(i, n));
	}

	private static int count(ServerPlayer p, Item i) {
		return p.getInventory().countItem(i);
	}

	/** One piece into the pot, by the way a client's click takes. */
	private static void add(ServerPlayer p, Item i) {
		hold(p, i, 1);
		CookPots.put(p, fire());
	}

	private static int ground(Item i) {
		return T.level().getEntitiesOfClass(ItemEntity.class, new AABB(T.middle).inflate(12)).stream().filter(e -> e.getItem().is(i)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	private static CompoundTag id(LivingEntity e) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		return t;
	}

	private static CompoundTag pos() {
		CompoundTag t = new CompoundTag();
		t.putLong("pos", fire().asLong());
		return t;
	}

	private static List<String> dishes(ServerPlayer p) {
		return kit(p).dishes().stream().map(CookFood.Dish::label).toList();
	}

	private static void noDishes() {
		Store.of(a).getCompound("cook").remove("dishes");
	}

	private static void fresh(ServerPlayer p) {
		p.getInventory().clearContent();
		p.removeAllEffects();
		p.setHealth(p.getMaxHealth());
		p.getFoodData().setFoodLevel(20);
	}

	private static int left(LivingEntity e, net.minecraft.core.Holder<MobEffect> what) {
		MobEffectInstance x = e.getEffect(what);
		return x == null ? 0 : x.getDuration();
	}

	/** Cooks one dish of the given food and waits for it. */
	private static void cook(Item... food) {
		T.run(() -> {
			T.put(a, T.at(0, 0));
			fresh(a);
			for (Item i : food) add(a, i);
			if (kit(a).pot() == null) T.check("a pot with " + List.of(food), false);
			else kit(a).input("done", pos());
			hold(a, Items.AIR, 0);
		});
		T.until("cooked " + food.length, 40, () -> kit(a).pot() == null);
	}

	private static void toss(LivingEntity e) {
		HunterDevSteps.look(a, e.getBoundingBox().getCenter());
		kit(a).input("toss", id(e));
	}

	private static void plan() {
		T.why = () -> kit(a) == null ? "no kit" : kit(a).state() + " at " + a.position() + ", hand " + a.getMainHandItem();
		T.run(() -> {
			T.build(24);
			lit = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true);
			T.level().setBlock(fire(), lit, 3);
			a = T.join("CookA");
			b = T.join("CookB");
			T.put(a, T.at(0, 0));
			T.put(b, T.at(2, 1));
			Store.of(a).remove("cook");
			Store.of(b).remove("cook");
			Classes.setLevel(a, PlayerClass.COOK, 1);
			Classes.pick(a, PlayerClass.COOK);
		});
		T.pause(4);
		T.run(CookDev::larder);

		// ---- into the pot
		T.run(() -> {
			fresh(a);
			hold(a, Items.COOKED_BEEF, 5);
			CookPots.put(a, fire());
			T.check("one piece goes in, one is gone", kit(a).pot() != null && kit(a).pot().pieces.size() == 1 && count(a, Items.COOKED_BEEF) == 4);
			hold(a, Items.GOLDEN_APPLE, 1);
			CookPots.put(a, fire());
			ItemStack named = new ItemStack(Items.BREAD);
			named.set(DataComponents.CUSTOM_NAME, Component.literal("Last bread"));
			a.setItemInHand(InteractionHand.MAIN_HAND, named);
			CookPots.put(a, fire());
			T.check("golden apple and a named bread stay out", kit(a).pot().pieces.size() == 1 && count(a, Items.BREAD) == 1);
			add(a, Items.ROTTEN_FLESH);
			T.check("rotten flesh: not with good food, not on level 1", kit(a).pot().pieces.size() == 1 && count(a, Items.ROTTEN_FLESH) == 1);
			add(a, Items.COOKED_SALMON);
			add(a, Items.CARROT);
			T.check("three kinds: full, but it waits for the fourth", kit(a).pot().doneAt < 0 && kit(a).waits(kit(a).pot()));
			hold(a, Items.CARROT, 3);
			CookPots.put(a, fire());
			T.check("a fourth of a kind that is in stays in the hand", count(a, Items.CARROT) == 3 && kit(a).pot().pieces.size() == 3);
			add(a, Items.ROTTEN_FLESH);
			T.check("rotten flesh is no fourth", count(a, Items.ROTTEN_FLESH) == 1 && kit(a).pot().pieces.size() == 3);
			T.check("the book has a hint for one unknown dish", Cook.book(a).stream().filter(x -> x.startsWith("???|") && x.length() > 4).count() == 1);
		});
		T.until("nothing more comes: it becomes a dish", AuraConfig.COOK_SPECIAL_PAUSE_TICKS + 40, () -> kit(a).pot() == null);
		T.run(() -> {
			T.check("Full Camp Stew: " + dishes(a), dishes(a).equals(List.of("Full Camp Stew")));
			T.check("the fire is as it was", T.level().getBlockState(fire()) == lit && ((CampfireBlockEntity) T.level().getBlockEntity(fire())).getItems().stream().allMatch(ItemStack::isEmpty));
			fresh(a);
			add(a, Items.MUSHROOM_STEW);
			add(a, Items.HONEY_BOTTLE);
			hold(a, Items.AIR, 0);
		});
		T.until("a pause is enough", AuraConfig.COOK_PAUSE_TICKS + 40, () -> kit(a).pot() == null);
		T.run(() -> {
			T.check("bowl and bottle come back", count(a, Items.BOWL) == 1 && count(a, Items.GLASS_BOTTLE) == 1);
			T.check("two dishes ready: " + dishes(a), dishes(a).equals(List.of("Full Camp Stew", "Harvest Bowl")));
		});
		T.run(() -> {
			fresh(a);
			add(a, Items.CARROT);
			add(a, Items.CARROT);
			add(a, Items.COOKED_BEEF);
			T.check("three pieces of two kinds: full, it stirs", kit(a).pot().doneAt >= 0);
			hold(a, Items.APPLE, 1);
			CookPots.put(a, fire());
			T.check("no fourth then", count(a, Items.APPLE) == 1 && kit(a).pot().pieces.size() == 3);
		});
		T.until("full pot becomes a dish", 40, () -> kit(a).pot() == null);
		T.run(() -> {
			hold(a, Items.APPLE, 2);
			CookPots.put(a, fire());
			T.check("three dishes: no fourth pot", kit(a).pot() == null && count(a, Items.APPLE) == 2);
			noDishes();
		});

		// ---- the signature dish
		cook(Items.COOKED_BEEF, Items.COOKED_SALMON, Items.CARROT, Items.APPLE);
		T.run(() -> {
			T.check("all four kinds: " + dishes(a), dishes(a).equals(List.of("Chef's Special")));
			T.check("it is in the book", Cook.book(a).stream().anyMatch(x -> x.startsWith("Chef's Special|all four kinds")));
			fresh(a);
			kit(a).input("eat", new CompoundTag());
			int s = left(a, MobEffects.DAMAGE_BOOST), plain = AuraConfig.COOK_MEAT_SECONDS * 20;
			T.check("a bit of everything, longer (Strength " + s + ")", s > plain && s <= plain * AuraConfig.COOK_SPECIAL_FACTOR && left(a, MobEffects.MOVEMENT_SPEED) > 0 && left(a, MobEffects.REGENERATION) > 0 && left(a, MobEffects.JUMP) > 0);
			T.check("and two extra hearts (" + a.getAbsorptionAmount() + ", " + left(a, MobEffects.ABSORPTION) + ")", a.getAbsorptionAmount() == 4 && left(a, MobEffects.ABSORPTION) >= s && left(a, MobEffects.ABSORPTION) <= AuraConfig.COOK_MAX_SECONDS * 20);
		});
		cook(Items.COOKED_BEEF, Items.COOKED_SALMON, Items.CARROT, Items.APPLE);
		// after a meal the hands are busy for a second
		T.pause(15);
		T.run(() -> {
			fresh(a);
			a.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 5000, 0));
			kit(a).input("eat", new CompoundTag());
			T.check("a longer absorption stays, nothing is added (" + a.getAbsorptionAmount() + ")", dishes(a).isEmpty() && a.getAbsorptionAmount() == 4 && left(a, MobEffects.ABSORPTION) > 4900);
			fresh(a);
			noDishes();
		});

		// ---- not like that
		T.run(() -> {
			T.level().setBlock(fire(), lit.setValue(CampfireBlock.LIT, false), 3);
			hold(a, Items.BREAD, 2);
			CookPots.put(a, fire());
			T.check("no fire, no pot", kit(a).pot() == null && count(a, Items.BREAD) == 2);
			T.level().setBlock(fire(), lit, 3);
			T.put(a, T.at(0, -8));
			CookPots.put(a, fire());
			T.check("not from ten blocks", kit(a).pot() == null && count(a, Items.BREAD) == 2);
			T.put(a, T.at(0, 0));
			for (int y = 1; y <= 3; y++) for (int x = -1; x <= 1; x++) T.level().setBlock(T.middle.offset(x, y, 1), Blocks.STONE.defaultBlockState(), 2);
			CookPots.put(a, fire());
			T.check("not through a wall", kit(a).pot() == null && count(a, Items.BREAD) == 2);
			for (int y = 1; y <= 3; y++) for (int x = -1; x <= 1; x++) T.level().setBlock(T.middle.offset(x, y, 1), Blocks.AIR.defaultBlockState(), 2);
			fresh(b);
			add(b, Items.BREAD);
			T.check("somebody without the class starts no pot", CookPots.ALL.isEmpty() && count(b, Items.BREAD) == 1);
		});

		// ---- every end gives the food back
		for (String how : new String[]{"fire out", "fire broken", "walked away", "class change", "another dimension", "logout", "death"}) {
			T.run(() -> {
				T.level().setBlock(fire(), lit, 3);
				T.put(a, T.at(0, 0));
				// somebody right beside the fire picks up what falls there: that is not lost
				b.getInventory().clearContent();
				T.put(b, how.equals("death") ? T.at(1.1, 2) : T.at(2, 1));
				fresh(a);
				add(a, Items.COOKED_BEEF);
				add(a, Items.BREAD);
				T.check(how + ": two in the pot", kit(a).pot() != null && kit(a).pot().pieces.size() == 2 && count(a, Items.COOKED_BEEF) + count(a, Items.BREAD) == 0 && Store.of(a).contains("cookback"));
				switch (how) {
					case "fire out" -> T.level().setBlock(fire(), lit.setValue(CampfireBlock.LIT, false), 3);
					case "fire broken" -> T.level().destroyBlock(fire(), false);
					case "walked away" -> T.put(a, T.at(0, -14));
					case "class change" -> Classes.pick(a, null);
					case "another dimension" -> a.teleportTo(a.server.getLevel(Level.NETHER), 0, 100, 0, 0, 0);
					case "logout" -> T.quit(a);
					default -> a.kill();
				}
			});
			T.pause(3);
			T.run(() -> {
				// after a logout: what was saved with the player. After a death: on the ground, like everything else they had
				int beef = count(a, Items.COOKED_BEEF) + ground(Items.COOKED_BEEF) + count(b, Items.COOKED_BEEF), bread = count(a, Items.BREAD) + ground(Items.BREAD) + count(b, Items.BREAD);
				if (count(b, Items.COOKED_BEEF) + count(b, Items.BREAD) > 0) T.info(how + ": picked up by the other one: " + count(b, Items.COOKED_BEEF) + " beef, " + count(b, Items.BREAD) + " bread");
				T.put(b, T.at(2, 1));
				T.check(how + ": everything is back, once (" + beef + ", " + bread + ")", beef == 1 && bread == 1 && CookPots.ALL.isEmpty() && !Store.of(a).contains("cookback"));
				T.clean();
				if (how.equals("logout") || how.equals("death")) a = T.join("CookA");
				T.put(a, T.at(0, 0));
				Classes.pick(a, PlayerClass.COOK);
			});
			T.pause(4);
		}
		T.run(() -> {
			fresh(a);
			CompoundTag piece = (CompoundTag) new ItemStack(Items.BREAD).save(a.registryAccess());
			var l = new net.minecraft.nbt.ListTag();
			l.add(piece);
			Store.of(a).put("cookback", l);
			T.quit(a);
			a = T.join0("CookA");
			T.check("after a crash the food is there on login", count(a, Items.BREAD) == 1 && !Store.of(a).contains("cookback"));
			fresh(a);
			T.put(a, T.at(0, 0));
			Classes.setLevel(b, PlayerClass.COOK, 1);
			Classes.pick(b, PlayerClass.COOK);
		});
		T.pause(4);

		// ---- two cooks at one fire
		T.run(() -> {
			T.level().setBlock(fire(), lit, 3);
			fresh(b);
			T.put(b, T.at(2, 1));
			add(a, Items.BREAD);
			add(b, Items.COOKED_COD);
			T.check("two cooks: a pot each", CookPots.ALL.size() == 2 && kit(a).pot() != kit(b).pot() && kit(a).pot().pieces.size() == 1);
			Classes.pick(b, null);
			T.check("one goes, only that food comes back", count(b, Items.COOKED_COD) == 1 && count(b, Items.BREAD) == 0 && kit(a).pot() != null);
			kit(a).input("done", pos());
			hold(a, Items.AIR, 0);
		});
		T.until("the other one still finishes", 40, () -> kit(a).pot() == null);
		T.run(CookDev::noDishes);

		// ---- tossing
		cook(Items.COOKED_BEEF, Items.COOKED_COD);
		T.run(() -> {
			fresh(b);
			T.put(b, T.at(-6, 0));
			for (int y = 1; y <= 3; y++) for (int i = -1; i <= 1; i++) T.level().setBlock(T.middle.offset(-3, y, i), Blocks.STONE.defaultBlockState(), 2);
			toss(b);
			T.check("no toss through a wall", dishes(a).size() == 1);
			for (int y = 1; y <= 3; y++) for (int i = -1; i <= 1; i++) T.level().setBlock(T.middle.offset(-3, y, i), Blocks.AIR.defaultBlockState(), 2);
			T.put(b, T.at(-20, 0));
			toss(b);
			T.check("no toss over 20 blocks", dishes(a).size() == 1);
			T.put(b, T.at(-6, 0));
			hold(a, Items.STONE, 1);
			toss(b);
			T.check("not with a block in the hand", dishes(a).size() == 1);
			hold(a, Items.AIR, 0);
			HunterDevSteps.look(a, T.at(6, 0));
			kit(a).input("toss", id(b));
			T.check("not behind the back", dishes(a).size() == 1);
			b.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 60, 2));
			b.getFoodData().setFoodLevel(10);
			toss(b);
			T.check("tossed", dishes(a).isEmpty());
		});
		T.pause(30);
		T.run(() -> {
			T.check("it arrives: Speed " + left(b, MobEffects.MOVEMENT_SPEED), left(b, MobEffects.MOVEMENT_SPEED) > 300);
			T.check("the stronger Strength stays as it was", b.getEffect(MobEffects.DAMAGE_BOOST) != null && b.getEffect(MobEffects.DAMAGE_BOOST).getAmplifier() == 2 && left(b, MobEffects.DAMAGE_BOOST) < 60);
			T.check("and it feeds: " + b.getFoodData().getFoodLevel(), b.getFoodData().getFoodLevel() > 10);
			T.check("feat: fed one friend", Classes.have(a, PlayerClass.COOK) == 1);
		});
		cook(Items.COOKED_BEEF);
		T.run(() -> {
			fresh(b);
			b.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 5000, 0));
			toss(b);
			T.check("who has a longer one gets none", dishes(a).size() == 1 && left(b, MobEffects.DAMAGE_BOOST) > 4900);
			fresh(b);
			toss(b);
			T.quit(b);
		});
		T.pause(30);
		T.run(() -> {
			T.check("the catcher logged out: the dish is back", dishes(a).size() == 1);
			b = T.join("CookB");
			T.put(b, T.at(-6, 0));
			kit(a).input("eat", new CompoundTag());
			T.check("eaten by the cook: Strength " + left(a, MobEffects.DAMAGE_BOOST), dishes(a).isEmpty() && left(a, MobEffects.DAMAGE_BOOST) > 300);
		});
		cook(Items.BREAD);
		T.run(() -> {
			T.quit(a);
			a = T.join("CookA");
			T.put(a, T.at(0, 0));
		});
		T.pause(4);
		T.run(() -> {
			T.check("dishes survive a logout: " + dishes(a), dishes(a).equals(List.of("Garden Soup")));
			noDishes();
			Classes.setLevel(a, PlayerClass.COOK, 2);
		});

		// ---- pranks
		cook(Items.ROTTEN_FLESH, Items.SPIDER_EYE);
		T.run(() -> {
			T.check("Regret Stew: " + dishes(a), dishes(a).equals(List.of("Regret Stew")));
			fresh(b);
			toss(b);
			T.check("a prank is not for friends", dishes(a).size() == 1 && b.getActiveEffects().isEmpty());
			Mob v = T.mob(EntityType.VILLAGER, T.at(0, -6), 0, 0);
			toss(v);
			T.check("nor for villagers", dishes(a).size() == 1);
			v.discard();
			z = T.mob(EntityType.HUSK, T.at(0, -8), 0, 100);
			toss(z);
		});
		T.pause(30);
		T.run(() -> {
			T.check("husk: slow and weak for 8 s (" + left(z, MobEffects.MOVEMENT_SLOWDOWN) + ")", dishes(a).isEmpty() && left(z, MobEffects.MOVEMENT_SLOWDOWN) > 100 && left(z, MobEffects.MOVEMENT_SLOWDOWN) <= 160 && left(z, MobEffects.WEAKNESS) > 100 && z.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 1);
			z.discard();
		});
		cook(Items.ROTTEN_FLESH, Items.ROTTEN_FLESH);
		T.run(() -> {
			z = T.mob(EntityType.WARDEN, T.at(0, -8), 0, 500);
			z.setNoAi(true);
			toss(z);
		});
		T.pause(30);
		T.run(() -> {
			T.check("boss: half as long, one level less (" + left(z, MobEffects.MOVEMENT_SLOWDOWN) + ")", left(z, MobEffects.MOVEMENT_SLOWDOWN) > 0 && left(z, MobEffects.MOVEMENT_SLOWDOWN) <= 80 && z.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 0);
			z.discard();
		});

		// ---- bonk
		T.run(() -> {
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			HunterDevSteps.look(a, z.getEyePosition());
			hold(a, Items.STICK, 1);
			kit(a).input("bonk", id(z));
			T.check("a stick is no bowl", z.getHealth() >= 100);
			hold(a, Items.BOWL, 3);
			kit(a).input("bonk", id(z));
			T.check("bonk: dazed, hardly hurt (" + (100 - z.getHealth()) + ")", MovesApi.impl.staggered(z) && z.getHealth() > 97 && z.getHealth() < 100);
			T.check("the bowls are all there", count(a, Items.BOWL) == 3);
		});
		T.pause(35);
		T.run(() -> {
			T.check("the daze ended", !MovesApi.impl.staggered(z));
			kit(a).input("bonk", id(z));
			T.check("not again so soon: only the hit", !MovesApi.impl.staggered(z));
			z.discard();
			z = T.mob(EntityType.HUSK, T.at(0, -7), 0, 100);
		});
		T.pause(12);
		T.run(() -> {
			kit(a).input("bonk", id(z));
			T.check("no bonk from 7 blocks", z.getHealth() >= 100);
			z.discard();
		});
		pan();
		T.run(() -> {
			// first feat of level 3 starts at zero
			Classes.setLevel(a, PlayerClass.COOK, 3);
			noDishes();
		});

		// ---- feast
		T.pause(4);
		T.run(() -> {
			fresh(a);
			fresh(b);
			T.put(a, T.at(0, 0));
			T.put(b, T.at(2, 1));
			add(a, Items.COOKED_BEEF);
			hold(b, Items.CARROT, 4);
			CookPots.put(b, fire());
			T.check("a friend puts food in", kit(a).pot().pieces.size() == 2 && count(b, Items.CARROT) == 3);
			T.quit(b);
			T.check("and takes it along when leaving", kit(a).pot().pieces.size() == 1 && count(b, Items.CARROT) == 4);
			b = T.join0("CookB");
			T.check("it is in the saved pockets: " + count(b, Items.CARROT), count(b, Items.CARROT) == 4);
			T.put(b, T.at(2, 1));
		});
		T.pause(3);
		T.run(() -> {
			hold(b, Items.CARROT, 4);
			CookPots.put(b, fire());
			add(a, Items.COOKED_COD);
			add(a, Items.COOKED_COD);
			T.check("room for five", kit(a).pot().pieces.size() == 4 && kit(a).pot().doneAt < 0);
			add(a, Items.APPLE);
		});
		T.until("the feast is ready", 40, () -> kit(a).pot() == null);
		T.run(() -> {
			T.check("both ate: Strength " + left(a, MobEffects.DAMAGE_BOOST) + ", " + left(b, MobEffects.DAMAGE_BOOST), left(a, MobEffects.DAMAGE_BOOST) > 500 && left(b, MobEffects.DAMAGE_BOOST) > 500 && left(b, MobEffects.JUMP) > 0);
			T.check("nothing kept for later", dishes(a).isEmpty());
			T.check("all four kinds were in: the feast is special for both", a.getAbsorptionAmount() == 4 && b.getAbsorptionAmount() == 4);
			T.check("nobody has more than " + AuraConfig.COOK_MAX_SECONDS + " s", b.getActiveEffects().stream().allMatch(e -> e.getDuration() <= AuraConfig.COOK_MAX_SECONDS * 20));
			fresh(a);
			fresh(b);
			add(a, Items.COOKED_BEEF);
			add(b, Items.CARROT);
			add(a, Items.COOKED_COD);
			add(a, Items.COOKED_COD);
			add(b, Items.CARROT);
			T.check("a full feast waits for the missing kind", kit(a).pot().pieces.size() == 5 && kit(a).pot().doneAt < 0);
			add(b, Items.APPLE);
			T.check("and takes it as a sixth", kit(a).pot().pieces.size() == 6 && kit(a).pot().doneAt >= 0 && count(b, Items.APPLE) == 0);
		});
		T.until("the special feast is ready", 40, () -> kit(a).pot() == null);
		T.run(() -> {
			T.check("both have the extra hearts", a.getAbsorptionAmount() == 4 && b.getAbsorptionAmount() == 4);
			T.quit(a);
			T.quit(b);
			T.clean();
		});
		T.end();
	}

	// ---- the pan

	private static net.minecraft.world.entity.projectile.Projectile shot;
	private static float before;

	/** Flies at the cook's chest from five blocks away, {@code z} = -1 from the front, 1 from behind. */
	private static void shoot(net.minecraft.world.entity.projectile.Projectile p, int z) {
		p.setPos(T.at(0, 5 * z).add(0, 1.25, 0));
		p.shoot(0, 0.03, -z, 1.6f, 0);
		T.level().addFreshEntity(p);
		shot = p;
	}

	private static net.minecraft.world.entity.projectile.Arrow arrow(LivingEntity from) {
		var r = new net.minecraft.world.entity.projectile.Arrow(T.level(), from, new ItemStack(Items.ARROW), null);
		r.pickup = from instanceof ServerPlayer ? net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED : net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED;
		return r;
	}

	/** The cook in the middle, looking away from the fire, unhurt, the pan rested. */
	private static void ready(Item hand) {
		T.pause(AuraConfig.COOK_PAN_UP_TICKS + AuraConfig.COOK_PAN_REST_TICKS + 2);
		T.run(() -> {
			T.put(a, T.at(0, 0));
			fresh(a);
			a.invulnerableTime = 0;
			hold(a, hand, 3);
			HunterDevSteps.look(a, T.at(0, -8).add(0, 1.6, 0));
			before = a.getHealth();
			if (shot != null) shot.discard();
		});
	}

	private static boolean hurt() {
		return a.getHealth() < before;
	}

	private static void bonk(LivingEntity e) {
		HunterDevSteps.look(a, e.getBoundingBox().getCenter());
		kit(a).input("bonk", id(e));
	}

	private static void pan() {
		T.run(() -> {
			Classes.pick(a, null);
			T.put(b, T.at(-6, 6));
			fresh(b);
		});
		T.pause(4);
		T.run(() -> Classes.pick(a, PlayerClass.COOK));
		T.pause(4);
		ready(Items.BOWL);
		T.run(() -> {
			T.check("a new cook's pan is cold", !kit(a).pan().hot());
			z = T.mob(EntityType.HUSK, T.at(0, -9), 0, 100);
			kit(a).input("pan", new CompoundTag());
			shoot(arrow(z), -1);
		});
		T.pause(25);
		T.run(() -> {
			T.check("pan up: the arrow does nothing", !hurt());
			T.check("it lies in front, not back at the shooter (" + String.format(java.util.Locale.ROOT, "%.1f", T.at(0, 0).z - shot.getZ()) + ")", shot.isAlive() && shot.position().distanceToSqr(shot.xo, shot.yo, shot.zo) < 1.0E-4 && shot.getY() < a.getY() + 0.4 && shot.getZ() < T.at(0, 0).z && shot.distanceTo(a) < 3);
			T.check("nobody can pick up a mob's arrow", ((net.minecraft.world.entity.projectile.AbstractArrow) shot).pickup == net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED && shot.getOwner() == z);
			T.check("the bowls are all there", count(a, Items.BOWL) == 3);
			shot.discard();
			// 25 ticks later it still rests
			kit(a).input("pan", new CompoundTag());
			shoot(arrow(z), -1);
		});
		T.pause(12);
		T.run(() -> T.check("no second time so soon", hurt()));
		ready(Items.BOWL);
		T.run(() -> kit(a).input("pan", new CompoundTag()));
		T.pause(AuraConfig.COOK_PAN_UP_TICKS + 5);
		T.run(() -> shoot(arrow(z), -1));
		T.pause(12);
		T.run(() -> T.check("too early is too early", hurt()));
		ready(Items.BOWL);
		T.run(() -> {
			kit(a).input("pan", new CompoundTag());
			shoot(arrow(z), 1);
		});
		T.pause(12);
		T.run(() -> T.check("not from behind", hurt()));
		ready(Items.STICK);
		T.run(() -> {
			kit(a).input("pan", new CompoundTag());
			shoot(arrow(z), -1);
		});
		T.pause(12);
		T.run(() -> T.check("a stick is no pan", hurt()));
		ready(Items.BOWL);
		T.run(() -> {
			kit(a).input("pan", new CompoundTag());
			a.hurt(a.damageSources().mobAttack(z), 3);
			T.check("a fist goes past it", hurt());
		});
		ready(Items.BOWL);
		T.run(() -> {
			kit(a).input("pan", new CompoundTag());
			shoot(arrow(b), -1);
		});
		T.pause(12);
		T.run(() -> T.check("a player's arrow stays one to pick up", !hurt() && shot.isAlive() && ((net.minecraft.world.entity.projectile.AbstractArrow) shot).pickup == net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED));
		ready(Items.BOWL);
		T.run(() -> {
			kit(a).input("pan", new CompoundTag());
			var ball = new net.minecraft.world.entity.projectile.SmallFireball(T.level(), z, new net.minecraft.world.phys.Vec3(0, 0, 1));
			ball.setPos(T.at(0, -3).add(0, 1.2, 0));
			ball.setDeltaMovement(0, 0, 1);
			T.level().addFreshEntity(ball);
			shot = ball;
		});
		T.pause(12);
		T.run(() -> {
			T.check("a fireball goes out on it", !hurt() && !a.isOnFire() && shot.isRemoved());
			z.discard();
		});

		// ---- hot
		ready(Items.BOWL);
		T.run(() -> {
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			bonk(z);
			T.check("a cold pan does not burn", z.getHealth() < 100 && z.getRemainingFireTicks() <= 0);
			z.discard();
		});
		cook(Items.BREAD);
		T.run(() -> {
			T.check("cooking heats the pan", kit(a).pan().hot());
			noDishes();
			hold(a, Items.BOWL, 3);
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			bonk(z);
			T.check("hot bonk: burns for 2 s (" + z.getRemainingFireTicks() + ")", z.getRemainingFireTicks() > 0 && z.getRemainingFireTicks() <= AuraConfig.COOK_PAN_FIRE_TICKS);
			z.discard();
		});

		// ---- the finisher
		ready(Items.STICK);
		T.run(() -> {
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			MovesApi.impl.stagger(z, 60);
			bonk(z);
			T.check("no finisher with a stick", !kit(a).pan().finishing());
			hold(a, Items.BOWL, 3);
			bonk(z);
			T.check("finisher: it comes down later than the click", kit(a).pan().finishing() && z.getHealth() >= 100);
		});
		T.pause(6);
		T.run(() -> {
			float lost = 100 - z.getHealth();
			T.check("finisher: a real hit (" + lost + "), the stagger is over", lost > 4 && lost <= AuraConfig.CLASSES_FINISHER_DAMAGE + 1.5f && !MovesApi.impl.staggered(z));
			T.check("it is dizzy (" + left(z, MobEffects.MOVEMENT_SLOWDOWN) + ")", left(z, MobEffects.MOVEMENT_SLOWDOWN) > 0 && left(z, MobEffects.MOVEMENT_SLOWDOWN) <= AuraConfig.COOK_FINISH_DIZZY_TICKS);
			T.check("the pan was hot: it burns", z.getRemainingFireTicks() > 0);
			T.check("the bowls are still there", count(a, Items.BOWL) == 3);
			z.discard();
		});
		ready(Items.BOWL);
		T.run(() -> {
			z = T.mob(EntityType.WARDEN, T.at(0, -2.5), 0, 500);
			z.setNoAi(true);
			MovesApi.impl.stagger(z, 60);
			bonk(z);
		});
		T.pause(6);
		T.run(() -> {
			T.check("a boss is hardly dizzy (" + left(z, MobEffects.MOVEMENT_SLOWDOWN) + ")", z.getHealth() < 500 && left(z, MobEffects.MOVEMENT_SLOWDOWN) <= AuraConfig.COOK_FINISH_DIZZY_TICKS / 3 && (z.getEffect(MobEffects.MOVEMENT_SLOWDOWN) == null || z.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 0));
			z.discard();
		});
		ready(Items.BOWL);
		T.run(() -> {
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			MovesApi.impl.stagger(z, 60);
			bonk(z);
			z.moveTo(T.at(0, -12));
		});
		T.pause(6);
		T.run(() -> {
			T.check("gone before it lands: no hit", z.getHealth() >= 100 && !kit(a).pan().finishing());
			z.discard();
			T.put(b, T.at(0, -2));
			MovesApi.impl.stagger(b, 30);
			boolean enemy = com.toast.aurapoints.classes.core.Aura.enemy(a, b);
			HunterDevSteps.look(a, b.getEyePosition());
			T.check("no finisher on friends (enemy: " + enemy + ")", enemy || !kit(a).tryFinish(b));
			MovesApi.impl.endStagger(b);
			T.put(b, T.at(-6, 6));
		});

		// ---- the end of the class ends all of it
		ready(Items.BOWL);
		T.run(() -> {
			kit(a).pan().heat();
			z = T.mob(EntityType.HUSK, T.at(0, -2), 0, 100);
			MovesApi.impl.stagger(z, 60);
			bonk(z);
			Cook old = kit(a);
			T.check("before: " + old.pan(), old.pan().hot() && old.pan().finishing());
			Classes.pick(a, null);
			T.check("after: " + old.pan(), !old.pan().hot() && !old.pan().finishing());
		});
		T.pause(8);
		T.run(() -> {
			T.check("the finisher never lands", z.getHealth() >= 100);
			z.discard();
			Classes.pick(a, PlayerClass.COOK);
		});
		T.pause(4);
		ready(Items.BOWL);
		T.run(() -> {
			z = T.mob(EntityType.HUSK, T.at(0, -9), 0, 100);
			kit(a).input("pan", new CompoundTag());
			Classes.pick(a, null);
			shoot(arrow(z), -1);
		});
		T.pause(12);
		T.run(() -> {
			T.check("without the class a pan is a bowl", hurt());
			z.discard();
			shot.discard();
			Classes.pick(a, PlayerClass.COOK);
		});
		T.pause(4);
	}

	/** Every food the game knows: which pot it goes in. */
	private static void larder() {
		String[] kinds = {"meat", "fish", "vegetables", "sweet", "prank"};
		StringBuilder all = new StringBuilder();
		boolean ours = false;
		for (Item i : BuiltInRegistries.ITEM) {
			ItemStack s = new ItemStack(i);
			String no = CookFood.refuse(s, a);
			if (no != null && no.isEmpty()) continue;
			var id = BuiltInRegistries.ITEM.getKey(i);
			ours |= no == null && id.getNamespace().equals("aurapoints");
			all.append(id.getPath()).append(no != null ? " -" : " " + kinds[CookFood.kind(s)]).append(CookFood.raw(s, T.level()) ? " (raw)" : "").append("; ");
		}
		T.info("larder: " + all);
		T.check("no food of Aura Points goes in", !ours);
		for (Item i : List.of(Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW, Items.ENCHANTED_GOLDEN_APPLE, Items.OMINOUS_BOTTLE, Items.GOLDEN_APPLE)) T.check(i + " stays out", CookFood.refuse(new ItemStack(i), a) != null);
		T.check("raw beef belongs to the fire, a steak does not", CookFood.raw(new ItemStack(Items.BEEF), T.level()) && !CookFood.raw(new ItemStack(Items.COOKED_BEEF), T.level()));
	}
}
