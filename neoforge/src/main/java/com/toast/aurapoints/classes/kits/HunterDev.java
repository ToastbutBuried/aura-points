package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Store;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.stream.Collectors;

/** Dev only: {@code /classdev test hunter}, and {@code /classdev bodies} for a list of who has which spots. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class HunterDev {
	private HunterDev() {
	}

	private static final HunterDevSteps T = new HunterDevSteps("hunter", 600, 1400);
	private static ServerPlayer a, b;
	private static Mob z, z2;
	private static float hp;

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2))
				.then(Commands.literal("test").then(Commands.literal("hunter").executes(c -> {
					if (T.busy()) return 0;
					T.begin(c.getSource().getServer());
					plan();
					return 1;
				})))
				.then(Commands.literal("bodies").executes(c -> {
					T.begin(c.getSource().getServer());
					bodies();
					return 1;
				})));
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (T.busy()) T.tick();
	}

	private static Hunter kit() {
		return Classes.kit(a, Hunter.class);
	}

	private static void hold(ServerPlayer p, net.minecraft.world.item.Item main, net.minecraft.world.item.Item off) {
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
		p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
	}

	/** Eyes on one of its spots (or its middle, zone -1). */
	private static void aim(ServerPlayer p, LivingEntity e, int zone) {
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.62, 0);
		for (HunterSpots.Point s : HunterSpots.of(e)) if (s.zone() == zone) at = HunterSpots.at(s, e.position(), e.yBodyRot, e.getBbWidth(), e.getBbHeight());
		HunterDevSteps.look(p, at);
	}

	private static CompoundTag n(String k, int v) {
		CompoundTag t = new CompoundTag();
		t.putInt(k, v);
		return t;
	}

	private static void zombie(double x, double y, float yaw) {
		T.run(() -> {
			if (z != null) z.discard();
			z = T.mob(EntityType.ZOMBIE, T.at(x, y), yaw, 200);
			z.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		});
	}

	/** Reads {@link #z} from in front and stands up again. */
	private static void study() {
		T.run(() -> {
			T.put(a, T.at(0, 0));
			aim(a, z, 0);
			a.setShiftKeyDown(true);
		});
		T.until("study shows the spots", 45, () -> {
			aim(a, z, 0);
			return kit().study() != null && kit().study().target == z;
		});
		T.run(() -> a.setShiftKeyDown(false));
	}

	/** One full hit on a spot. */
	private static void strike(int zone) {
		T.pause(20);
		T.run(() -> {
			T.put(a, z.position().add(Vec3.directionFromRotation(0, z.yBodyRot).scale(2)));
			aim(a, z, zone);
			float was = z.getHealth(), strength = a.getAttackStrengthScale(0.5f);
			a.attack(z);
			if (z.getHealth() >= was) T.info("the hit did nothing: strength " + strength + ", " + a.position() + " to " + z.position() + ", staggered " + MovesApi.impl.staggered(a) + ", hurt time " + z.invulnerableTime);
		});
	}

	private static boolean gone(int zone) {
		return kit().study() != null && (kit().study().gone >> zone & 1) != 0;
	}

	private static void plan() {
		T.why = () -> (kit() == null ? "no kit" : kit().state()) + ", a " + a.position() + " look " + a.getLookAngle() + " sneak " + a.isShiftKeyDown() + " able " + MovesApi.impl.able(a) + " hp " + a.getHealth() + " hand " + a.getMainHandItem()
				+ ", z " + z.position() + " alive " + z.isAlive() + " " + z.getHealth() + " sight " + a.hasLineOfSight(z) + " others " + T.level().getEntities(a, a.getBoundingBox().inflate(8)).stream().map(x -> x.getName().getString() + x.blockPosition().toShortString()).toList();
		T.run(() -> {
			T.build(34);
			T.level().setDayTime(18000);
			a = T.join("HunA");
			b = T.join("HunB");
			T.put(a, T.at(0, 0));
			T.put(b, T.at(-8, -8));
			for (ServerPlayer p : List.of(a, b)) {
				p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
				p.setHealth(400);
			}
			Store.of(a).remove("hunter");
			Classes.setLevel(a, PlayerClass.HUNTER, 1);
			Classes.pick(a, PlayerClass.HUNTER);
			hold(a, Items.IRON_SWORD, Items.AIR);
		});
		T.pause(4);
		T.run(HunterDev::bodies);

		// ---- study: when it must not
		zombie(0, 5, 180);
		T.run(() -> aim(a, z, 0));
		T.pause(36);
		T.run(() -> {
			T.check("no study without sneaking", kit().study() == null);
			a.setShiftKeyDown(true);
			hold(a, Items.STICK, Items.AIR);
		});
		T.pause(36);
		T.run(() -> {
			T.check("no study without a weapon", kit().study() == null);
			hold(a, Items.IRON_SWORD, Items.AIR);
			for (int x = -2; x <= 2; x++) for (int y = 1; y <= 4; y++) T.level().setBlock(T.middle.offset(x, y, 3), Blocks.STONE.defaultBlockState(), 2);
		});
		T.pause(36);
		T.run(() -> {
			T.check("no study through a wall", kit().study() == null);
			for (int x = -2; x <= 2; x++) for (int y = 1; y <= 4; y++) T.level().setBlock(T.middle.offset(x, y, 3), Blocks.AIR.defaultBlockState(), 2);
			T.put(a, T.at(0, -26));
			aim(a, z, 0);
		});
		T.pause(36);
		T.run(() -> {
			T.check("no study from 31 blocks", kit().study() == null);
			T.put(a, T.at(0, 0));
			z.discard();
			T.put(b, T.at(0, 5));
			HunterDevSteps.look(a, b.getEyePosition());
		});
		T.pause(36);
		T.run(() -> {
			T.check("no study of a friend", kit().study() == null);
			T.put(b, T.at(-8, -8));
		});

		// ---- breaking
		zombie(0, 5, 180);
		study();
		strike(-1);
		T.run(() -> T.check("a hit on the chest breaks nothing", kit().study() != null && kit().study().gone == 0));
		strike(HunterSpots.ARMS);
		T.run(() -> {
			T.check("arms break", gone(HunterSpots.ARMS));
			T.check("arms: hits are weaker", HunterWounds.weak(z));
			b.invulnerableTime = 0;
			hp = b.getHealth();
			b.hurt(T.level().damageSources().mobAttack(z), 10);
			T.check("arms: 10 damage become 6.5 (" + (hp - b.getHealth()) + ")", Math.abs(hp - b.getHealth() - 6.5) < 0.6);
			T.check("feat counts", Classes.have(a, PlayerClass.HUNTER) == 1);
		});
		strike(HunterSpots.LEGS);
		T.run(() -> {
			T.check("legs break", gone(HunterSpots.LEGS));
			T.check("legs: slowed and tripped", HunterWounds.slowed(z) && MovesApi.impl.staggered(z));
		});
		T.pause(80);
		strike(HunterSpots.HEAD);
		T.pause(1);
		T.run(() -> {
			T.check("head breaks: dazed", MovesApi.impl.staggered(z));
			T.check("nothing left: the study is over", kit().study() == null);
			T.check("three breaks counted", Classes.have(a, PlayerClass.HUNTER) == 3);
			T.put(a, T.at(0, 0));
			aim(a, z, 0);
			a.setShiftKeyDown(true);
		});
		T.pause(36);
		T.run(() -> {
			T.check("not again right away", kit().study() == null);
			a.setShiftKeyDown(false);
		});
		T.until("weak and slow end by themselves", 170, () -> !HunterWounds.weak(z) && !HunterWounds.slowed(z));

		// ---- from behind, with a friend, blunt, arrows
		zombie(0, 5, 180);
		study();
		T.pause(20);
		T.run(() -> {
			// a head on four legs is not there from behind; on two legs it is
			hold(b, Items.IRON_SWORD, Items.AIR);
			T.put(b, z.position().add(0, 0, -2));
			aim(b, z, HunterSpots.HEAD);
			b.attack(z);
			T.check("a friend's hit does nothing to a spot", z.getHealth() < z.getMaxHealth() && kit().study().bitten[0] == 0 && !gone(0));
			T.put(b, T.at(-8, -8));
			kit().setSharp(0.1f);
		});
		strike(HunterSpots.ARMS);
		T.run(() -> T.check("blunt: one hit is not enough", !gone(HunterSpots.ARMS) && kit().study().bitten[1] > 0.3f));
		strike(HunterSpots.ARMS);
		strike(HunterSpots.ARMS);
		T.run(() -> {
			T.check("blunt: three are", gone(HunterSpots.ARMS));
			hold(a, Items.BOW, Items.AIR);
			T.put(a, T.at(0, -3));
			shoot(HunterSpots.LEGS);
		});
		T.pause(14);
		T.run(() -> {
			T.check("one drawn arrow does not", !gone(HunterSpots.LEGS) && kit().study().bitten[2] > 0.4f);
			shoot(HunterSpots.LEGS);
		});
		T.pause(10);
		T.run(() -> T.check("two drawn arrows break the legs", gone(HunterSpots.LEGS)));

		// ---- whet
		T.run(() -> {
			hold(a, Items.IRON_SWORD, Items.SHIELD);
			kit().setSharp(0.1f);
			a.setShiftKeyDown(true);
			HunterDevSteps.look(a, T.at(20, 0));
			kit().input("whet", new CompoundTag());
			T.check("no whetting with a shield in the way", kit().state().contains("whet false"));
			hold(a, Items.IRON_SWORD, Items.AIR);
			kit().input("whet", new CompoundTag());
		});
		T.pause(10);
		T.run(() -> kit().input("unwhet", new CompoundTag()));
		T.pause(20);
		T.run(() -> {
			T.check("let go too early: still blunt", kit().resource() < 0.2f);
			kit().input("whet", new CompoundTag());
		});
		T.until("whetted: sharp", 30, () -> kit().resource() > 0.95f);
		T.run(() -> {
			a.setShiftKeyDown(false);
			T.check("the sword itself is untouched", a.getMainHandItem().getDamageValue() == 0 && a.getMainHandItem().getComponentsPatch().isEmpty());
		});

		// ---- Big Swing
		zombie(0, 2.2, 180);
		T.run(() -> {
			if (z2 != null) z2.discard();
			z2 = T.mob(EntityType.ZOMBIE, T.at(1.8, 1.4), 180, 200);
			T.put(a, T.at(0, 0));
			T.put(b, T.at(-1.8, 1.2));
			aim(a, z, -1);
			hold(a, Items.IRON_AXE, Items.AIR);
			kit().input("charge", new CompoundTag());
			T.check("no Big Swing on level 1", kit().state().contains("charge false"));
			Classes.setLevel(a, PlayerClass.HUNTER, 2);
			hold(a, Items.IRON_SWORD, Items.AIR);
			kit().input("charge", new CompoundTag());
			T.check("no Big Swing with a sword", kit().state().contains("charge false"));
			hold(a, Items.IRON_AXE, Items.AIR);
			long wrong = BuiltInRegistries.ITEM.stream().filter(i -> BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("aurapoints") && HunterGear.any(new ItemStack(i))).count();
			T.check("Aura Points' own weapons are left alone", wrong == 0);
			hp = b.getHealth();
			kit().input("charge", new CompoundTag());
			kit().input("swing", n("t", 20));
		});
		T.pause(6);
		T.run(() -> {
			T.check("a lie about the charge does nothing", z.getHealth() >= 200);
			kit().input("charge", new CompoundTag());
		});
		T.pause(19);
		T.run(() -> kit().input("swing", n("t", 19)));
		T.pause(4);
		T.run(() -> {
			T.check("swing hits both (" + (200 - z.getHealth()) + ", " + (200 - z2.getHealth()) + ")", z.getHealth() < 199 && z2.getHealth() < 199);
			T.check("but not the friend beside them", b.getLastHurtByMob() != a);
			T.check("no slowness left from the charge", a.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getModifiers().stream().noneMatch(m -> m.id().getPath().equals("hunter_charge")));
			z2.discard();
			T.put(b, T.at(-8, -8));
		});
		T.pause(50);
		zombie(0, 5, 180);
		study();
		T.run(() -> {
			kit().setSharp(0.05f);
			T.put(a, T.at(0, 2.8));
			aim(a, z, HunterSpots.HEAD);
			kit().input("charge", new CompoundTag());
		});
		T.pause(11);
		T.run(() -> kit().input("swing", n("t", 11)));
		T.pause(16);
		T.run(() -> {
			T.check("let go early: a hit, no spot", z.getHealth() < 200 && kit().study() != null && kit().study().gone == 0);
			kit().input("charge", new CompoundTag());
		});
		T.pause(20);
		T.run(() -> {
			aim(a, z, HunterSpots.HEAD);
			kit().input("swing", n("t", 20));
		});
		T.pause(4);
		T.run(() -> T.check("at the flash: the spot breaks, blunt or not", gone(HunterSpots.HEAD)));

		// ---- bosses, dummies
		T.run(() -> {
			z.discard();
			z = T.mob(EntityType.WARDEN, T.at(0, 5), 180, 500);
			z.setNoAi(true);
			hold(a, Items.IRON_SWORD, Items.AIR);
			kit().setSharp(1);
			hp = Classes.have(a, PlayerClass.HUNTER);
		});
		study();
		T.run(() -> T.put(a, T.at(0, 2.5)));
		T.pause(18);
		T.run(() -> {
			aim(a, z, HunterSpots.LEGS);
			a.attack(z);
			T.check("boss: legs break, it keeps its feet, only a little slower", gone(HunterSpots.LEGS) && !MovesApi.impl.staggered(z) && HunterWounds.slowed(z));
			T.check("no feat for one without a will", Classes.next(a, PlayerClass.HUNTER) != null && z.isNoAi() && hp == Classes.have(a, PlayerClass.HUNTER));
		});

		// ---- trophies
		T.run(() -> Classes.setLevel(a, PlayerClass.HUNTER, 3));
		zombie(0, 5, 180);
		study();
		strike(HunterSpots.ARMS);
		T.run(() -> {
			z.setHealth(1);
			z.invulnerableTime = 0;
			z.hurt(T.level().damageSources().playerAttack(a), 50);
			T.check("trophy: " + Store.of(a).getCompound("hunter").getString("trophy"), Store.of(a).getCompound("hunter").getString("trophy").equals("minecraft:zombie_head"));
		});

		hits();
		powerShot();
		finisher();

		// ---- every end
		for (String how : new String[]{"class change", "death", "another dimension", "logout"}) {
			zombie(0, 5, 180);
			T.run(() -> hold(a, Items.IRON_SWORD, Items.AIR));
			study();
			strike(HunterSpots.LEGS);
			T.run(() -> {
				if (!HunterWounds.slowed(z)) T.check("slowed before " + how, false);
				switch (how) {
					case "class change" -> Classes.pick(a, null);
					case "death" -> a.kill();
					case "another dimension" -> a.teleportTo(a.server.getLevel(Level.NETHER), 0, 100, 0, 0, 0);
					default -> T.quit(a);
				}
			});
			T.pause(2);
			T.run(() -> {
				T.check("after " + how + ": nothing stays on the mob", !HunterWounds.slowed(z) && !HunterWounds.weak(z));
				if (!how.equals("logout")) {
					a = how.equals("death") ? T.join("HunA") : a;
					T.put(a, T.at(0, 0));
					Classes.pick(a, PlayerClass.HUNTER);
				}
			});
			T.pause(4);
		}
		T.run(() -> {
			T.quit(b);
			T.clean();
		});
		T.end();
	}

	private static boolean protect;

	/** The two bots in one party, with party protection on. Without it the mod counts a party member as an enemy like anybody. */
	private static void party(boolean on) {
		if (on) {
			protect = AuraConfig.COMBO_PARTY_PROTECTION;
			AuraConfig.COMBO_PARTY_PROTECTION = true;
			Allies.TEST_PARTY.add(a.getUUID());
			Allies.TEST_PARTY.add(b.getUUID());
		} else {
			AuraConfig.COMBO_PARTY_PROTECTION = protect;
			Allies.TEST_PARTY.clear();
		}
	}

	/** Hits fill the study. */
	private static void hits() {
		T.run(() -> Classes.setLevel(a, PlayerClass.HUNTER, 1));
		zombie(0, 5, 180);
		T.run(() -> {
			hold(a, Items.IRON_SWORD, Items.AIR);
			kit().setSharp(1);
		});
		strike(-1);
		T.run(() -> {
			T.check("one hit reads a third (" + kit().known(z) + ")", kit().study() == null && Math.abs(kit().known(z) - AuraConfig.HUNTER_STUDY_HIT) < 0.01);
			z.invulnerableTime = 0;
			hp = z.getHealth();
			a.attack(z);
			T.check("half a swing hurts, but reads nothing", z.getHealth() < hp && kit().known(z) < 0.4f);
			z.invulnerableTime = 0;
			z.hurt(T.level().damageSources().playerAttack(a), 3);
			T.check("nor does damage without a click (abilities)", kit().known(z) < 0.4f);
		});
		strike(-1);
		T.run(() -> T.check("two are not enough", kit().study() == null && kit().known(z) > 0.6f));
		strike(-1);
		T.run(() -> T.check("three hits: studied, nothing broken by it, nothing left over", kit().study() != null && kit().study().target == z && kit().study().gone == 0 && kit().known(z) == 0));
		for (int zone : new int[]{HunterSpots.ARMS, HunterSpots.LEGS}) strike(zone);
		T.pause(70);
		// so many hits: it would be blunt by now
		T.run(() -> kit().setSharp(1));
		strike(HunterSpots.HEAD);
		T.run(() -> T.check("all three broken: it rests", gone(HunterSpots.HEAD) || HunterWounds.resting(z)));
		T.pause(60);
		strike(-1);
		T.run(() -> T.check("while it rests hits read nothing", kit().study() == null && HunterWounds.resting(z) && kit().known(z) == 0));

		// a look after two hits
		zombie(0, 5, 180);
		strike(-1);
		strike(-1);
		T.run(() -> {
			T.put(a, T.at(0, 0));
			aim(a, z, 0);
			a.setShiftKeyDown(true);
		});
		T.until("two hits and a short look are enough", 16, () -> {
			aim(a, z, 0);
			return kit().study() != null && kit().study().target == z;
		});
		T.run(() -> a.setShiftKeyDown(false));

		// forgotten
		int[] was = {0};
		zombie(0, 5, 180);
		T.run(() -> {
			was[0] = AuraConfig.HUNTER_STUDY_HIT_SECONDS;
			AuraConfig.HUNTER_STUDY_HIT_SECONDS = 1;
		});
		strike(-1);
		T.run(() -> T.check("read a little", kit().known(z) > 0.3f));
		T.pause(22);
		T.run(() -> {
			T.check("forgotten after a while", kit().known(z) == 0);
			AuraConfig.HUNTER_STUDY_HIT_SECONDS = was[0];
			// arrows
			hold(a, Items.BOW, Items.AIR);
			T.put(a, T.at(0, -3));
			shoot(-1);
		});
		T.pause(12);
		T.run(() -> {
			T.check("an arrow reads a third as well", Math.abs(kit().known(z) - AuraConfig.HUNTER_STUDY_HIT) < 0.01);
			party(true);
			kit().noted(b);
			T.check("a protected party member is never read", kit().known(b) == 0);
			party(false);
		});
	}

	/** Draws, holds for so many ticks and lets go. */
	private static void bow(int ticks, int zone) {
		T.run(() -> {
			T.put(a, T.at(0, -3));
			a.gameMode.useItem(a, a.level(), a.getMainHandItem(), InteractionHand.MAIN_HAND);
		});
		T.until("the bow is held for " + ticks, ticks + 5, () -> a.getTicksUsingItem() >= ticks);
		T.run(() -> {
			z.invulnerableTime = 0;
			hp = z.getHealth();
			aim(a, z, zone);
			a.releaseUsingItem();
		});
	}

	private static void powerShot() {
		zombie(0, 5, 180);
		study();
		T.run(() -> {
			hold(a, Items.BOW, Items.AIR);
			a.getInventory().setItem(20, new ItemStack(Items.ARROW, 20));
		});
		bow(45, HunterSpots.LEGS);
		T.run(() -> T.check("no Power Shot on level 1", HunterBow.flying() == 0));
		T.pause(8);
		T.run(() -> {
			T.check("a normal arrow breaks half", !gone(HunterSpots.LEGS) && kit().study().bitten[HunterSpots.LEGS] > 0.4f);
			Classes.setLevel(a, PlayerClass.HUNTER, 2);
		});
		bow(28, HunterSpots.ARMS);
		T.run(() -> T.check("fully drawn, but not held long enough: a normal arrow", HunterBow.flying() == 0));
		T.pause(8);
		T.run(() -> {
			MovesApi.impl.endStagger(z);
			hold(a, Items.CROSSBOW, Items.AIR);
			T.check("a crossbow has no Power Shot", !HunterGear.longbow(a.getMainHandItem()) && HunterGear.bow(a.getMainHandItem()));
			hold(a, Items.BOW, Items.AIR);
			z.setHealth(z.getMaxHealth());
		});
		bow(42, HunterSpots.HEAD);
		T.run(() -> {
			T.check("held long enough: a Power Shot flies", HunterBow.flying() == 1);
			var arrow = T.level().getEntitiesOfClass(Arrow.class, a.getBoundingBox().inflate(4)).stream().findFirst().orElse(null);
			T.check("faster than a normal one (" + (arrow == null ? "-" : arrow.getDeltaMovement().length()) + ")", arrow != null && arrow.getDeltaMovement().length() > 3.5);
			T.check("it is a plain arrow to pick up", arrow != null && arrow.getPickupItemStackOrigin().getComponentsPatch().isEmpty());
		});
		T.pause(6);
		T.run(() -> {
			float hurt = hp - z.getHealth();
			T.check("it breaks a spot at once", gone(HunterSpots.HEAD));
			T.check("its damage is a full shot's and a little (" + hurt + ")", hurt > 3 && hurt <= 11.5f);
			T.check("nothing marked is left", HunterBow.flying() == 0);
			T.check("one arrow each, the bow is as it was but for its wear", a.getInventory().getItem(20).getCount() == 17 && a.getMainHandItem().getEnchantments().isEmpty());
		});
		bow(42, HunterSpots.ARMS);
		T.run(() -> T.check("not again before the rest is over", HunterBow.flying() == 0));
		T.pause(30);
		T.run(() -> {
			var many = T.level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.MULTISHOT);
			a.getMainHandItem().enchant(many, 1);
		});
		bow(42, -1);
		T.run(() -> {
			int all = T.level().getEntitiesOfClass(Arrow.class, a.getBoundingBox().inflate(4)).size();
			T.check("three arrows on the string, one is strong (" + all + ")", all == 3 && HunterBow.flying() == 1);
		});
		T.pause(70);
		T.run(() -> {
			z.discard();
			hold(a, Items.BOW, Items.AIR);
		});
		zombie(0, 30, 180);
		bow(42, HunterSpots.HEAD);
		T.run(() -> {
			T.check("one more is in the air", HunterBow.flying() == 1);
			HunterBow.endBy(a.getUUID());
			var arrow = T.level().getEntitiesOfClass(Arrow.class, a.getBoundingBox().inflate(4)).stream().findFirst().orElse(null);
			T.check("the end of the class makes it a normal one", HunterBow.flying() == 0 && arrow != null && arrow.getDeltaMovement().length() < 3.3);
			a.getInventory().setItem(20, ItemStack.EMPTY);
		});
		T.pause(10);
	}

	/** Staggers {@link #z} and clicks it, eyes on a spot. */
	private static void click(int zone) {
		T.pause(20);
		T.run(() -> {
			T.put(a, z.position().add(Vec3.directionFromRotation(0, z.yBodyRot).scale(2)));
			aim(a, z, zone);
			z.invulnerableTime = 0;
			hp = z.getHealth();
			MovesApi.impl.stagger(z, 40);
			a.attack(z);
			T.check("the click becomes the finisher", kit().cleaving() && z.getHealth() == hp);
			a.attack(z);
			T.check("no hit in between", z.getHealth() == hp);
		});
		T.pause(Move.FINISH_CLEAVE.contact);
	}

	private static void finisher() {
		T.run(() -> {
			Classes.setLevel(a, PlayerClass.HUNTER, 1);
			hold(a, Items.IRON_SWORD, Items.AIR);
			kit().setSharp(0.1f);
		});
		zombie(0, 5, 180);
		click(-1);
		T.run(() -> {
			float hurt = hp - z.getHealth();
			T.check("finisher: one heavy hit (" + hurt + ")", hurt > 4 && hurt <= AuraConfig.CLASSES_FINISHER_DAMAGE + 0.1f);
			T.check("the stagger is used up", !MovesApi.impl.staggered(z));
			T.check("who was not studied is studied now", kit().study() != null && kit().study().target == z && kit().study().gone == 0);
		});
		T.pause(AuraConfig.CLASSES_FINISHER_AGAIN_TICKS);
		click(HunterSpots.ARMS);
		T.run(() -> T.check("studied: the spot in the aim breaks, blunt or not, and only that one", kit().study() != null && kit().study().gone == 1 << HunterSpots.ARMS));
		T.pause(AuraConfig.CLASSES_FINISHER_AGAIN_TICKS);
		click(HunterSpots.HEAD);
		T.run(() -> {
			T.check("the head breaks and dazes", gone(HunterSpots.HEAD) && MovesApi.impl.staggered(z));
			T.check("but no finisher after a finisher", !kit().canFinish(z));
		});
		T.pause(AuraConfig.CLASSES_FINISHER_AGAIN_TICKS);
		T.run(() -> {
			hold(a, Items.BOW, Items.AIR);
			MovesApi.impl.stagger(z, 40);
			T.check("not with a bow", !kit().canFinish(z) && !kit().tryFinish(z));
			hold(a, Items.STICK, Items.AIR);
			T.check("not with a stick", !kit().tryFinish(z));
			hold(a, Items.IRON_AXE, Items.AIR);
			T.put(a, z.position().add(0, 0, -9));
			aim(a, z, -1);
			kit().input("finish", new CompoundTag());
			T.check("not from far away", !kit().cleaving());
			T.put(a, z.position().add(0, 0, -2));
			aim(a, z, -1);
			party(true);
			MovesApi.impl.stagger(b, 10);
			T.put(b, a.position().add(1, 0, 0));
			T.check("not on a protected party member", !kit().tryFinish(b) && !kit().cleaving());
			party(false);
			T.put(b, T.at(-8, -8));
			hp = z.getHealth();
			kit().input("finish", new CompoundTag());
			T.check("with an axe, from the client's own click", kit().cleaving());
			// the class ends in the middle of it
			Classes.pick(a, null);
		});
		T.pause(8);
		T.run(() -> {
			T.check("the end of the class ends the blow", z.getHealth() == hp);
			Classes.pick(a, PlayerClass.HUNTER);
			Classes.setLevel(a, PlayerClass.HUNTER, 3);
		});
		T.pause(4);
	}

	private static void shoot(int zone) {
		z.invulnerableTime = 0;
		aim(a, z, zone);
		Arrow arrow = new Arrow(a.level(), a, new ItemStack(Items.ARROW), a.getMainHandItem()) {
			@Override
			public double getDefaultGravity() {
				return 0;
			}
		};
		arrow.shootFromRotation(a, a.getXRot(), a.getYRot(), 0, 3, 0);
		arrow.setCritArrow(true);
		a.level().addFreshEntity(arrow);
	}

	/** Every living thing the game knows: what we would show on it. */
	private static void bodies() {
		String[] names = {"head", "arms", "legs"};
		int bad = 0;
		StringBuilder all = new StringBuilder();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			var made = type.create(T.level());
			if (!(made instanceof LivingEntity e)) continue;
			List<HunterSpots.Point> points = HunterSpots.of(e);
			for (HunterSpots.Point s : points) {
				// at the edge of the hitbox at most
				if (Math.abs(s.x()) > 0.5f || Math.abs(s.z()) > 0.5f || s.y() < 0.1f || s.y() > 0.96f) bad++;
			}
			all.append(EntityType.getKey(type)).append(String.format(java.util.Locale.ROOT, " %.1fx%.1f ", e.getBbWidth(), e.getBbHeight()))
					.append(points.stream().map(s -> names[s.zone()]).distinct().collect(Collectors.joining("+"))).append("; ");
			made.discard();
		}
		T.info("bodies: " + all);
		T.check("every spot of every body lies on its hitbox", bad == 0);
		Zombie giant = EntityType.ZOMBIE.create(T.level());
		T.check("a zombie has all three", HunterSpots.of(giant).stream().map(HunterSpots.Point::zone).distinct().count() == 3);
	}
}
