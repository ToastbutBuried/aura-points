package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /classdev test duelist: the rules, with bots. /classdev test dueltell: real mobs against a bot, how often a glint was right
 * and how early. Only on dev servers (system property aurapoints.devtest), on a platform of its own.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class DuelistDev {
	private DuelistDev() {
	}

	private record Step(int after, Runnable run) {
	}

	private static final ArrayDeque<Step> STEPS = new ArrayDeque<>();
	private static final List<Entity> THINGS = new ArrayList<>();
	private static final BlockPos MID = new BlockPos(9000, 150, 3000);
	private static final Vec3 O = Vec3.atBottomCenterOf(MID);
	private static int left, good, bad, was;
	private static ServerPlayer a, b;
	private static ServerLevel level;
	private static Mob h1, h2;
	private static AbstractArrow shot;
	private static float mem;
	private static boolean protection;
	private static double farthest;
	private static net.minecraft.world.Difficulty difficulty = net.minecraft.world.Difficulty.NORMAL;

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2)).then(Commands.literal("test")
				.then(Commands.literal("duelist").executes(c -> {
					if (!STEPS.isEmpty()) return 0;
					begin(c.getSource().getServer(), false);
					return 1;
				}))
				.then(Commands.literal("dueltell").executes(c -> {
					if (!STEPS.isEmpty()) return 0;
					begin(c.getSource().getServer(), true);
					return 1;
				}))));
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		watch();
		if (STEPS.isEmpty() || --left > 0) return;
		Step s = STEPS.poll();
		try {
			s.run.run();
		} catch (RuntimeException e) {
			ClassesAddon.LOG.error("[classtest] a step broke", e);
			check("no step breaks", false);
		}
		left = STEPS.isEmpty() ? 0 : STEPS.peek().after;
	}

	private static void then(int wait, Runnable r) {
		STEPS.add(new Step(wait, r));
	}

	private static void check(String what, boolean ok) {
		if (ok) good++;
		else bad++;
		ClassesAddon.LOG.info("[classtest] {} duelist: {}", ok ? "PASS" : "FAIL", what);
	}

	private static ServerPlayer join(String name) {
		MinecraftServer s = level.getServer();
		if (s.getPlayerList().getPlayerByName(name) == null) s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "classdev bot " + name);
		ServerPlayer p = s.getPlayerList().getPlayerByName(name);
		if (p != null && !p.isAlive()) {
			// saved dead by the last run
			p.deathTime = 0;
			p.setHealth(20);
		}
		return p;
	}

	private static void leave(String name) {
		ServerPlayer p = level.getServer().getPlayerList().getPlayerByName(name);
		if (p != null) level.getServer().getPlayerList().remove(p);
	}

	private static Duelist kit(ServerPlayer p) {
		return Classes.kit(p, Duelist.class);
	}

	private static void put(ServerPlayer p, double x, double z, double lookX, double lookZ) {
		p.moveTo(O.x + x, O.y, O.z + z, 0, 0);
		p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(O.x + lookX, p.getEyeY() - 0.3, O.z + lookZ));
		p.setYHeadRot(p.getYRot());
		p.setDeltaMovement(Vec3.ZERO);
		p.setOnGround(true);
		p.resetFallDistance();
		level.getChunkSource().move(p);
	}

	/** With a brain (so that it counts), without legs and strength. */
	private static Mob dummy(EntityType<? extends Mob> type, double x, double z) {
		Mob h = type.create(level);
		h.moveTo(O.x + x, O.y, O.z + z, 0, 0);
		h.setBaby(false);
		h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		if (h.getAttribute(Attributes.ATTACK_DAMAGE) != null) h.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
		h.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
		h.setHealth(100);
		h.setPersistenceRequired();
		h.setSilent(true);
		level.addFreshEntity(h);
		THINGS.add(h);
		return h;
	}

	private static void clear() {
		THINGS.forEach(Entity::discard);
		THINGS.clear();
		level.getEntitiesOfClass(Entity.class, new AABB(MID).inflate(40), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
	}

	private static DamageSource by(LivingEntity e) {
		return e instanceof ServerPlayer p ? level.damageSources().playerAttack(p) : level.damageSources().mobAttack(e);
	}

	/** What a hit takes off somebody at full health. */
	private static float hit(ServerPlayer p, DamageSource s, float amount) {
		p.invulnerableTime = 0;
		p.setHealth(p.getMaxHealth());
		p.hurt(s, amount);
		return p.getMaxHealth() - p.getHealth();
	}

	private static void sword(ServerPlayer p) {
		p.getInventory().clearContent();
		p.getInventory().selected = 0;
		p.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
	}

	private static int have(ServerPlayer p) {
		return Classes.have(p, PlayerClass.DUELIST);
	}

	private static void level(ServerPlayer p, int l) {
		Classes.setLevel(p, PlayerClass.DUELIST, l);
	}

	private static void wall(int x, boolean on) {
		for (int z = -4; z <= 4; z++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(MID.offset(x, y, z), on ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
	}

	private static boolean slowed(ServerPlayer p) {
		return p.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(ClassesAddon.id("duelopen"));
	}

	private static float lost(LivingEntity e) {
		return e.getMaxHealth() - e.getHealth();
	}

	private static void begin(MinecraftServer server, boolean tell) {
		good = bad = 0;
		level = server.overworld();
		left = 1;
		then(1, () -> {
			a = join("DuA");
			b = join("DuB");
			put(a, 0, 0, 5, 0);
			put(b, -9, 9, 5, 5);
		});
		then(10, () -> {
			for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
				level.setBlockAndUpdate(MID.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
				for (int y = 0; y < 6; y++) if (!level.getBlockState(MID.offset(x, y, z)).isAir()) level.setBlockAndUpdate(MID.offset(x, y, z), Blocks.AIR.defaultBlockState());
			}
			difficulty = level.getDifficulty();
			server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
			level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
			clear();
			for (ServerPlayer p : List.of(a, b)) {
				p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
				sword(p);
				p.setHealth(20);
			}
			// there was no floor until now
			put(a, 0, 0, 5, 0);
			put(b, -9, 9, 5, 5);
			level(a, 1);
			Classes.pick(a, PlayerClass.DUELIST);
			Classes.pick(b, null);
		});
		// the first three seconds of a new player are free of harm
		then(65, () -> {
			clear();
			check("the kit runs", kit(a) != null);
			h1 = dummy(EntityType.HUSK, 2, 0);
		});
		if (tell) tells();
		else {
			gear();
			parry();
			heavy();
			riposte();
			three();
			finisher();
			arrows();
			draw();
			vanilla();
			ends();
		}
		then(5, () -> {
			DuelistTell.spy = null;
			clear();
			server.setDifficulty(difficulty, true);
			leave("DuA");
			leave("DuB");
			leave("DuC");
			ClassesAddon.LOG.info("[classtest] DONE {}: {} passed, {} failed", tell ? "dueltell" : "duelist", good, bad);
		});
	}

	// ---- the rules

	private static void gear() {
		then(1, () -> {
			check("every vanilla sword is one, bare hand, axe, mace, trident and shield are none", List.of(Items.WOODEN_SWORD, Items.STONE_SWORD, Items.GOLDEN_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD).stream().allMatch(i -> DuelistGear.sword(new ItemStack(i)))
					&& List.of(Items.AIR, Items.IRON_AXE, Items.MACE, Items.TRIDENT, Items.SHIELD, Items.STICK).stream().noneMatch(i -> DuelistGear.sword(new ItemStack(i))));
			var aura = BuiltInRegistries.ITEM.entrySet().stream().filter(e -> e.getKey().location().getNamespace().equals("aurapoints")).toList();
			check("none of Aura Points' " + aura.size() + " items is one", !aura.isEmpty() && aura.stream().noneMatch(e -> DuelistGear.sword(new ItemStack(e.getValue()))));
			a.getFoodData().setFoodLevel(10);
			check("a shield, a bow, a pearl and food for the hungry keep their click", List.of(Items.SHIELD, Items.BOW, Items.ENDER_PEARL, Items.BREAD).stream().allMatch(i -> DuelistGear.acts(a, new ItemStack(i))));
			a.getFoodData().setFoodLevel(20);
			check("  ... not a torch in the air, not bread for the full", !DuelistGear.acts(a, new ItemStack(Items.TORCH)) && !DuelistGear.acts(a, new ItemStack(Items.BREAD)));
		});
	}

	private static void parry() {
		then(12, () -> {
			check("without a tap a hit hurts", hit(a, by(h1), 6) > 5.5);
			kit(a).perform("parry");
		});
		then(3, () -> {
			was = have(a);
			mem = MovesApi.impl.balance(h1);
			h2 = dummy(EntityType.HUSK, 2, 1.5);
			check("just in time (3 ticks after the tap): no damage", hit(a, by(h1), 6) == 0);
			check("  ... a feat, some Focus, their Balance goes", have(a) == was + 1 && kit(a).resource() > 0.3f && MovesApi.impl.balance(h1) > mem + 0.1f);
			check("  ... the same blow stays stopped", hit(a, by(h1), 6) == 0 && have(a) == was + 1);
			check("  ... but only ONE hit: a second enemy in the same moment gets through", hit(a, by(h2), 6) > 5.5);
			check("  ... and being hit empties Focus", kit(a).resource() == 0 && kit(a).streak() == 0);
			check("  ... no slowing, not open", !slowed(a) && !kit(a).open());
			h2.discard();
		});
		then(12, () -> {
			check("one tap, one hit: the next one hurts", hit(a, by(h1), 6) > 5.5);
			kit(a).perform("parry");
		});
		then(6, () -> check("late in the window still works (6 ticks)", hit(a, by(h1), 6) == 0));
		then(12, () -> kit(a).perform("parry"));
		then(12, () -> {
			check("nothing came: open and slow", kit(a).open() && slowed(a));
			kit(a).perform("parry");
			check("  ... no parry while open", !kit(a).parrying());
			float f = hit(a, by(h1), 6);
			check("  ... and a hit then hurts more (" + f + ")", f > 7.2f && f < 7.8f);
		});
		then(16, () -> {
			check("  ... over after a moment", !kit(a).open() && !slowed(a));
			kit(a).perform("parry");
		});
		then(9, () -> {
			check("a second miss in a row costs more (" + kit(a).openFor() + ")", kit(a).openFor() > AuraConfig.DUELIST_OPEN_TICKS);
			a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		});
		then(30, () -> {
			kit(a).perform("parry");
			check("no sword, no parry", !kit(a).parrying() && hit(a, by(h1), 6) > 5.5);
			sword(a);
		});
		then(12, () -> {
			put(a, 0, 0, -5, 0);
			kit(a).perform("parry");
		});
		then(2, () -> {
			check("not from behind", hit(a, by(h1), 6) > 5.5);
			put(a, 0, 0, 5, 0);
			check("  ... the same tap still works to the front", hit(a, by(h1), 6) == 0);
		});
		then(12, () -> kit(a).perform("parry"));
		then(2, () -> {
			check("magic goes through", hit(a, level.damageSources().magic(), 4) > 3);
			check("an explosion goes through", hit(a, level.damageSources().explosion(h1, h1), 4) > 1);
			check("thorns go through", hit(a, level.damageSources().thorns(h1), 4) > 1);
			float marked = com.toast.aurapoints.ability.AuraAbilities.vsMob(a, 6);
			check("an aura ability goes through (" + marked + ")", hit(a, by(h1), marked) > 0.5f);
		});
		then(40, () -> {
			put(b, 2, 1, 0, 0);
			kit(a).perform("parry");
		});
		then(2, () -> {
			was = have(a);
			check("a player's hit can be parried", hit(a, by(b), 6) == 0);
			check("  ... but is no feat", have(a) == was);
			put(b, -9, 9, 5, 5);
			MovesApi.impl.reset(b);
			h1.discard();
		});
		then(20, () -> kit(a).perform("parry"));
		then(12, () -> {
			// b is a player nearby: somebody to be afraid of. Alone it is only a flourish
			check("a tap with another player around is a miss (" + kit(a).state() + ", " + b.position().subtract(O) + ", " + b.isAlive() + ")", kit(a).open());
			put(b, 15, 60, 0, 0);
			b.setNoGravity(true);
		});
		then(30, () -> kit(a).perform("parry"));
		then(12, () -> check("  ... with nobody around it costs nothing", !kit(a).open() && !slowed(a)));
	}

	/** Mobs push people about: back to the mark. */
	private static void mark() {
		put(a, 0, 0, 5, 0);
	}

	private static void parried(LivingEntity e) {
		mark();
		// the last parry threw them back
		e.setPos(O.x + (e.getType() == EntityType.WITHER ? 3 : 2.4), O.y, O.z);
		e.setDeltaMovement(Vec3.ZERO);
		a.invulnerableTime = 0;
		kit(a).perform("parry");
		hit(a, by(e), 6);
	}

	/** Perfect or only good, how hard they fly, and which ones are worth an impact frame. */
	private static void heavy() {
		then(12, () -> {
			clear();
			put(b, -9, 9, 5, 5);
			h1 = dummy(EntityType.HUSK, 2.4, 0);
			mark();
			kit(a).unframe();
			kit(a).perform("parry");
		});
		then(4, () -> {
			a.setHealth(10);
			a.invulnerableTime = 0;
			a.hurt(by(h1), 6);
			mem = (float) h1.getDeltaMovement().horizontalDistance();
			check("4 ticks after the tap: a good parry, not a perfect one", !kit(a).perfect() && kit(a).mayRiposte());
			check("  ... they are thrown back (" + mem + "), away from the blade", Math.abs(mem - AuraConfig.DUELIST_THROW_BACK) < 0.02 && h1.getDeltaMovement().x > 0);
			check("  ... the duelist slides back a little (" + a.getDeltaMovement().x + ")", a.getDeltaMovement().x < -0.1 && a.getDeltaMovement().x > -0.3);
			kit(a).perform("riposte");
			check("  ... its riposte has its wind-up", kit(a).state().contains("cut RIPOSTE,"));
		});
		then(1, () -> check("  ... still on its way a tick later", lost(h1) == 0));
		then(20, () -> {
			mark();
			h1.setHealth(100);
			h1.setPos(O.x + 2.4, O.y, O.z);
			h1.setDeltaMovement(Vec3.ZERO);
			kit(a).perform("parry");
		});
		then(2, () -> {
			a.setHealth(10);
			a.invulnerableTime = 0;
			a.hurt(by(h1), 6);
			float back = (float) h1.getDeltaMovement().horizontalDistance();
			check("2 ticks after the tap: perfect, and it throws harder (" + back + ")", kit(a).perfect() && back > mem + 0.08f);
			check("  ... it heals nothing", a.getHealth() == 10);
			check("  ... no impact frame for a husk", kit(a).framedAt() < 0);
			h1.setHealth(100);
			kit(a).perform("riposte");
		});
		then(1, () -> check("  ... its riposte lands at once (" + lost(h1) + ")", lost(h1) > 5));
		then(12, () -> {
			// a fresh one: whoever is staggered stands still
			clear();
			h1 = dummy(EntityType.HUSK, 2.4, 0);
		});
		then(3, () -> parried(h1));
		then(12, () -> {
			double gap = Math.sqrt(h1.getBoundingBox().distanceToSqr(a.getEyePosition()));
			check("thrown back by a perfect parry, still near enough for a riposte (" + String.format(Locale.ROOT, "%.2f", gap) + ")", gap > 2.4 && gap < AuraConfig.DUELIST_RIPOSTE_RANGE - 0.5);
		});
		then(12, () -> {
			// a ledge right behind them
			for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(MID.offset(-1, -1, z), Blocks.AIR.defaultBlockState());
			put(a, -0.35, 0, 5, 0);
			kit(a).perform("parry");
			hit(a, by(h1), 6);
			check("nobody slides over an edge (" + a.getDeltaMovement().x + ")", Math.abs(a.getDeltaMovement().x) < 0.01);
			for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(MID.offset(-1, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
		});
		then(12, () -> {
			clear();
			h1 = dummy(EntityType.WITHER, 3, 0);
			h1.setNoGravity(true);
			kit(a).perform("focus 0");
			parried(h1);
			check("a parried boss is worth an impact frame", kit(a).framedAt() > 0);
			was = (int) kit(a).framedAt();
		});
		then(20, () -> {
			parried(h1);
			check("  ... the next one so soon is not", kit(a).framedAt() == was);
			clear();
			kit(a).unframe();
			h1 = dummy(EntityType.HUSK, 2.4, 0);
		});
		then(12, () -> {
			kit(a).perform("focus 1");
			parried(h1);
			check("  ... nor a husk's blow, whatever the Focus", kit(a).framedAt() < 0);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("the riposte with full Focus is", kit(a).framedAt() > 0);
			hit(a, by(h1), 6);
			clear();
		});
	}

	private static void riposte() {
		then(10, () -> {
			b.setNoGravity(false);
			put(b, -9, 9, 5, 5);
			h1 = dummy(EntityType.HUSK, 2.4, 0);
			h1.getAttribute(Attributes.ARMOR).setBaseValue(0);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("no riposte without a parry", lost(h1) == 0);
			parried(h1);
			check("a parry opens it", kit(a).mayRiposte());
			was = a.getMainHandItem().getDamageValue();
			kit(a).perform("riposte");
			kit(a).perform("riposte");
		});
		then(8, () -> {
			mem = lost(h1);
			check("a riposte does the sword's 6 x 1.3 once (" + mem + ")", Math.abs(mem - 7.8f) < 0.1f);
			check("  ... and leaves the sword as it was", a.getMainHandItem().getDamageValue() == was);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("  ... only once per parry", lost(h1) == mem && !kit(a).mayRiposte());
			h1.setHealth(100);
			parried(h1);
		});
		then(40, () -> {
			check("(over by now)", !kit(a).mayRiposte());
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("too late: nothing", lost(h1) == 0);
			parried(h1);
			h1.setPos(O.x + 8, O.y, O.z);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("too far: nothing", lost(h1) == 0);
			h1.setPos(O.x + 3, O.y, O.z);
			h1.setDeltaMovement(Vec3.ZERO);
			wall(1, true);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("behind a wall: nothing", lost(h1) == 0);
			wall(1, false);
			a.getMainHandItem().enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
			h1.setPos(O.x + 2.4, O.y, O.z);
			MovesApi.impl.addBalance(h1, null, 0);
			clear();
			h1 = dummy(EntityType.HUSK, 2.4, 0);
			h1.getAttribute(Attributes.ARMOR).setBaseValue(0);
			mark();
			check("(hit: nothing left of streak and Focus)", hit(a, by(h1), 6) > 5 && kit(a).streak() == 0 && kit(a).resource() == 0);
		});
		then(12, () -> parried(h1));
		then(12, () -> parried(h1));
		then(3, () -> {
			check("two parries: Focus is not full, they still stand", kit(a).resource() < 0.99f && !MovesApi.impl.staggered(h1));
			clear();
			h1 = dummy(EntityType.HUSK, 2.4, 0);
			h1.getAttribute(Attributes.ARMOR).setBaseValue(0);
			was = Classes.level(a);
		});
		then(12, () -> parried(h1));
		then(3, () -> {
			check("three in a row: Focus is full", kit(a).resource() > 0.99f && kit(a).streak() == 3 && !MovesApi.impl.staggered(h1));
			// a bot has no dash
			h1.setPos(O.x + 2.4, O.y, O.z);
			h1.setDeltaMovement(Vec3.ZERO);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("Sharpness counts (" + lost(h1) + ")", Math.abs(lost(h1) - 11.7f) < 0.2f);
			check("full Focus staggers at once and is spent", MovesApi.impl.staggered(h1) && kit(a).resource() == 0);
			clear();
			h1 = dummy(EntityType.WITHER, 3, 0);
			h1.setNoGravity(true);
			kit(a).perform("focus 1");
			parried(h1);
			kit(a).perform("riposte");
		});
		then(8, () -> {
			check("a boss is hit (" + lost(h1) + ") but keeps its feet, and the Focus stays", lost(h1) > 1 && !MovesApi.impl.staggered(h1) && kit(a).resource() > 0.9f);
			clear();
			level(a, 2);
			sword(a);
			// (somebody else than the boss: its blow is still being stopped)
			hit(a, by(b), 6);
		});
		for (int i = 0; i < 3; i++) then(12, () -> {
			if (h1.isRemoved()) h1 = dummy(EntityType.HUSK, 2.4, 0);
			if (kit(a).streak() % 3 == 0) was = have(a);
			parried(h1);
		});
		then(2, () -> check("three hits in a row are one step for level 3", have(a) == was + 1));
	}

	/** A parry right now, the riposte is open; {@code step} = so far to the left (they look along +x, so that is -z). */
	private static void open(double step) {
		h1.setHealth(100);
		parried(h1);
		h1.setDeltaMovement(Vec3.ZERO);
		a.setPos(O.x, O.y, O.z - step);
	}

	private static Mob soft() {
		clear();
		mark();
		Mob h = dummy(EntityType.HUSK, 2.4, 0);
		h.getAttribute(Attributes.ARMOR).setBaseValue(0);
		return h;
	}

	private static boolean cuts(Move m) {
		return kit(a).state().contains("cut " + m + ",");
	}

	private static void block(int x, int y, int z, net.minecraft.world.level.block.state.BlockState s) {
		level.setBlock(MID.offset(x, y, z), s, 18);
	}

	private static boolean room(int side) {
		return DuelistGear.pass(a, h1, side) != null;
	}

	private static void three() {
		then(12, () -> {
			level(a, 1);
			sword(a);
			kit(a).perform("focus 0");
			h1 = soft();
		});
		then(6, () -> {
			Vec3[] l = DuelistGear.pass(a, h1, 1), r = DuelistGear.pass(a, h1, -1);
			check("there is a way past them on both sides", l != null && r != null);
			if (l == null || r == null) return;
			Vec3 end = l[l.length - 1];
			check("  ... it ends behind them (" + end + ")", end.x > 1.2 && end.x < 1.6 && Math.abs(end.z) < 0.01);
			check("  ... left round is left, right round is right, and never through them", l[10].z < -0.6 && r[10].z > 0.6
					&& java.util.stream.Stream.concat(java.util.Arrays.stream(l), java.util.Arrays.stream(r)).allMatch(v -> Math.abs(v.x) > 0.59 || Math.abs(v.z) > 0.59));
			block(2, 0, -1, Blocks.STONE.defaultBlockState());
			check("a block on the left: only the right way is left", !room(1) && room(-1));
			block(2, 0, -1, Blocks.STONE_SLAB.defaultBlockState());
			check("a slab there is fine", room(1));
			block(2, 0, -1, Blocks.SWEET_BERRY_BUSH.defaultBlockState());
			check("not through thorns", !room(1));
			var door = Blocks.OAK_DOOR.defaultBlockState();
			block(2, 0, -1, door);
			block(2, 1, -1, door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
			check("not through a closed door", !room(1) && room(-1));
			block(2, 1, -1, Blocks.AIR.defaultBlockState());
			block(2, 0, -1, Blocks.AIR.defaultBlockState());
			wall(4, true);
			check("a wall behind them: no way", !room(1) && !room(-1));
			wall(4, false);
			for (int z = -2; z <= 2; z++) for (int x = 4; x < 6; x++) block(x, -1, z, Blocks.AIR.defaultBlockState());
			check("a drop behind them: no way", !room(1) && !room(-1));
			for (int z = -2; z <= 2; z++) for (int x = 4; x < 6; x++) block(x, -1, z, Blocks.WATER.defaultBlockState());
			check("water behind them: no way", !room(1) && !room(-1));
			for (int z = -2; z <= 2; z++) for (int x = 4; x < 6; x++) block(x, -1, z, Blocks.SMOOTH_STONE.defaultBlockState());
			check("(free again)", room(1) && room(-1));
			open(0);
			kit(a).perform("riposte " + h1.getId() + " 1");
			check("only says it moves sideways, but stands: the stab", cuts(Move.RIPOSTE));
		});
		then(12, () -> {
			mem = MovesApi.impl.balance(h1);
			h1 = soft();
		});
		then(6, () -> {
			open(0.1);
			kit(a).perform("riposte " + h1.getId() + " -1");
			check("moves left, says right: the stab", cuts(Move.RIPOSTE));
			h1 = soft();
		});
		then(12, () -> {
			open(0.1);
			kit(a).perform("riposte " + h1.getId() + " 1");
			check("a step to the left: cuts past them", cuts(Move.RIPOSTE_PASS));
		});
		then(8, () -> {
			check("  ... 6 x 1.0, less than the stab (" + lost(h1) + ")", Math.abs(lost(h1) - 6) < 0.1f);
			check("  ... once, used up", kit(a).idle());
			h1 = soft();
			wall(4, true);
		});
		then(12, () -> {
			open(0.1);
			kit(a).perform("riposte " + h1.getId() + " 1");
			check("no room behind them: it becomes the stab", cuts(Move.RIPOSTE));
			wall(4, false);
		});
		then(12, () -> {
			h1 = soft();
			kit(a).perform("focus 1");
		});
		then(6, () -> {
			open(0.1);
			kit(a).perform("riposte " + h1.getId() + " 1");
		});
		then(8, () -> {
			check("full Focus: past them staggers, too", MovesApi.impl.staggered(h1) && kit(a).resource() == 0);
			h1 = soft();
		});
		then(12, () -> {
			open(0);
			a.setPos(O.x, O.y + 1.2, O.z);
			a.setOnGround(false);
			check("(in the air)", DuelistGear.air(a));
			mem = MovesApi.impl.balance(h1);
			kit(a).perform("riposte " + h1.getId() + " 1");
			check("in the air: a cut from above, whatever the keys say", cuts(Move.RIPOSTE_FALL));
			a.setHealth(20);
			a.invulnerableTime = 0;
			a.causeFallDamage(8, 1, level.damageSources().fall());
			check("  ... the hop lands softly (8 blocks: " + lost(a) + ")", lost(a) == 0);
			a.invulnerableTime = 0;
			a.causeFallDamage(8, 1, level.damageSources().fall());
			check("  ... only the first landing (" + lost(a) + ")", lost(a) > 4);
			a.setHealth(20);
		});
		then(8, () -> {
			float took = MovesApi.impl.balance(h1) - mem;
			check("  ... 6 x 1.0 (" + lost(h1) + ")", Math.abs(lost(h1) - 6) < 0.1f);
			check("  ... and more Balance than a stab (" + took + ")", took > 0.2f || MovesApi.impl.staggered(h1));
			check("  ... nothing left over on the ground", kit(a).idle());
			h1 = soft();
		});
		then(12, () -> {
			open(0);
			a.setPos(O.x, O.y + 1.2, O.z);
			a.setOnGround(false);
			kit(a).perform("riposte " + h1.getId());
			a.setHealth(20);
			a.invulnerableTime = 0;
			a.causeFallDamage(16, 1, level.damageSources().fall());
			check("a fall from a tower still hurts (" + lost(a) + ")", lost(a) > 5 && lost(a) < 9);
			a.setHealth(20);
		});
		then(12, () -> {
			h1 = soft();
			a.setPos(O.x, O.y + 1.2, O.z);
			a.setOnGround(false);
			kit(a).perform("riposte " + h1.getId());
			check("no cut from above without a parry", kit(a).idle() && lost(h1) == 0);
		});
	}

	private static void finisher() {
		then(12, () -> {
			h1 = soft();
			MovesApi.impl.stagger(h1, 60);
			was = a.getMainHandItem().getDamageValue();
			a.attack(h1);
			check("a plain click on a staggered enemy becomes the finisher", kit(a).state().contains("finisher true") && lost(h1) == 0);
			a.attack(h1);
			check("  ... a second click meanwhile does nothing", lost(h1) == 0);
		});
		then(8, () -> {
			check("  ... it lands once (" + lost(h1) + ")", Math.abs(lost(h1) - AuraConfig.CLASSES_FINISHER_DAMAGE) < 0.1f);
			check("  ... the stagger is used up, the sword as it was", !MovesApi.impl.staggered(h1) && a.getMainHandItem().getDamageValue() == was && kit(a).idle());
			h1 = soft();
		});
		then(12, () -> {
			open(0);
			MovesApi.impl.stagger(h1, 60);
			kit(a).perform("riposte " + h1.getId());
			check("with a riposte open: the finisher goes first and uses it up", kit(a).state().contains("finisher true") && !kit(a).mayRiposte() && cuts(Move.NONE));
		});
		then(8, () -> {
			check("  ... only its damage (" + lost(h1) + ")", Math.abs(lost(h1) - AuraConfig.CLASSES_FINISHER_DAMAGE) < 0.1f);
			level(a, 3);
			h1 = soft();
		});
		then(45, () -> {
			MovesApi.impl.stagger(h1, 60);
			check("(Draw Cut ready)", kit(a).drawReady());
			kit(a).perform("draw " + h1.getId());
			check("with a Draw Cut ready: the finisher, too", kit(a).state().contains("finisher true") && cuts(Move.NONE));
		});
		then(8, () -> {
			check("  ... only its damage (" + lost(h1) + ")", Math.abs(lost(h1) - AuraConfig.CLASSES_FINISHER_DAMAGE) < 0.1f);
			level(a, 1);
			h1 = soft();
		});
		then(12, () -> {
			MovesApi.impl.stagger(h1, 100);
			kit(a).perform("parry");
			a.attack(h1);
			check("no finisher while a tap waits: no parry is taken back", kit(a).parrying() && kit(a).state().contains("finisher false") && MovesApi.impl.staggered(h1));
		});
		then(20, () -> {
			a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			a.attack(h1);
			check("no finisher with a stick", kit(a).state().contains("finisher false") && MovesApi.impl.staggered(h1));
			sword(a);
			h1 = soft();
		});
		then(40, () -> {
			open(0);
			h1.setPos(O.x + 5, O.y, O.z);
			MovesApi.impl.stagger(h1, 100);
			kit(a).perform("riposte " + h1.getId());
		});
		then(12, () -> {
			check("nobody got there: nothing is hit, they stay staggered", lost(h1) == 0 && MovesApi.impl.staggered(h1) && kit(a).idle());
			h1.setPos(O.x + 2.4, O.y, O.z);
			mark();
			a.attack(h1);
			check("(on its way)", kit(a).state().contains("finisher true"));
			Classes.pick(a, null);
		});
		then(8, () -> {
			check("class put down in the middle: it never lands", lost(h1) == 0 && MovesApi.impl.staggered(h1));
			Classes.pick(a, PlayerClass.DUELIST);
			// somebody of the own party, seeing stars. Without the protection (off by default) party members may hit each other
			protection = AuraConfig.COMBO_PARTY_PROTECTION;
			AuraConfig.COMBO_PARTY_PROTECTION = true;
			com.toast.aurapoints.ability.Allies.TEST_PARTY.addAll(List.of(a.getUUID(), b.getUUID()));
			clear();
			put(b, 2.4, 0, 0, 0);
			mark();
		});
		then(12, () -> {
			b.setHealth(20);
			MovesApi.impl.stagger(b, 60);
			a.attack(b);
			check("no finisher on a party member while they are protected", kit(a).state().contains("finisher false") && MovesApi.impl.staggered(b));
			MovesApi.impl.reset(b);
			com.toast.aurapoints.ability.Allies.TEST_PARTY.removeAll(List.of(a.getUUID(), b.getUUID()));
			AuraConfig.COMBO_PARTY_PROTECTION = protection;
			put(b, -9, 9, 5, 5);
			clear();
		});
	}

	private static AbstractArrow shoot(AbstractArrow r, double x, double z, double speed) {
		r.setPos(O.x + x, a.getEyeY() - 0.3, O.z + z);
		r.setDeltaMovement(new Vec3(-x, 0.02, -z).normalize().scale(speed));
		r.hasImpulse = true;
		level.addFreshEntity(r);
		farthest = x;
		return r;
	}

	private static Arrow arrow(LivingEntity from) {
		Arrow r = new Arrow(level, from, new ItemStack(Items.ARROW), null);
		r.pickup = from instanceof ServerPlayer ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.DISALLOWED;
		return r;
	}

	private static void arrows() {
		then(12, () -> {
			clear();
			level(a, 1);
			put(a, 0, 0, 5, 0);
			a.setHealth(20);
			a.invulnerableTime = 0;
			h1 = dummy(EntityType.SKELETON, 9, 0);
			h1.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			mark();
			kit(a).perform("parry");
			shot = shoot(arrow(h1), 5, 0, 1.6);
		});
		then(6, () -> {
			check("level 1: an arrow goes through a parry", a.getHealth() < 20 && shot.isRemoved());
			level(a, 2);
		});
		then(30, () -> {
			a.setHealth(20);
			a.invulnerableTime = 0;
			taps = 0;
			mem = 0;
			mark();
			kit(a).perform("parry");
			shot = shoot(arrow(h1), 5, 0, 1.6);
		});
		for (int i = 0; i < 14; i++) then(1, () -> {
			// how long it stands at the blade
			if (shot.isAlive() && DuelistArrows.stopped(shot)) taps++;
			if (shot.getOwner() == a) mem = (float) shot.getDeltaMovement().x;
			farthest = Math.max(farthest, shot.isAlive() ? shot.getX() - O.x : 0);
		});
		then(1, () -> {
			check("level 2: a parried arrow does nothing to them", a.getHealth() == 20);
			check("  ... it stands still for a blink (" + taps + "), then flies back fast (" + mem + ")", taps >= 1 && taps <= 4 && mem > 2);
			check("  ... and hits the shooter (" + lost(h1) + ")", lost(h1) > 3 && h1.getLastHurtByMob() == a);
			check("  ... it counts as a parry", kit(a).streak() > 0);
			h1.setHealth(100);
			h1.invulnerableTime = 0;
			h1.setPos(O.x + 14, O.y, O.z + 3);
			mark();
			kit(a).perform("parry");
			shot = shoot(arrow(h1), 5, 1, 1.6);
		});
		then(8, () -> {
			check("back at a skeleton 14 blocks away: still in the air, still nobody's to pick up", !shot.isAlive() || shot.pickup == AbstractArrow.Pickup.DISALLOWED && shot.getOwner() == a);
		});
		then(12, () -> {
			check("  ... it finds that one, too (" + lost(h1) + ")", lost(h1) > 3);
			h1.setHealth(100);
			// the shooter dies while the arrow comes
			mark();
			kit(a).perform("parry");
			h2 = dummy(EntityType.SKELETON, 9, -3);
			shot = shoot(arrow(h2), 5, 0, 1.6);
			h2.discard();
		});
		then(16, () -> {
			check("nobody there any more: it drops (" + shot.position().subtract(O) + ")", a.getHealth() == 20 && shot.isAlive() && shot.getX() - O.x < 1.3 && shot.getX() - O.x > 0.2 && shot.pickup == AbstractArrow.Pickup.DISALLOWED);
			shot.discard();
			mark();
			kit(a).perform("parry");
			shot = shoot(new Arrow(level, O.x, O.y, O.z, new ItemStack(Items.ARROW), null), 5, 0, 1.6);
		});
		then(16, () -> {
			check("an arrow without a shooter (a dispenser's) drops, too", a.getHealth() == 20 && shot.isAlive() && shot.getX() - O.x < 1.3 && shot.getX() - O.x > 0.2);
			shot.discard();
			a.getInventory().clearContent();
			sword(a);
			// twenty blocks a second and more, right at the face
			put(b, 9, 2, 0, 0);
			b.setHealth(20);
			b.invulnerableTime = 0;
			mark();
			kit(a).perform("parry");
			shot = shoot(arrow(b), 5, 0.5, 3);
			shot.setCritArrow(true);
		});
		then(16, () -> {
			check("a player's arrow goes back at them (" + lost(b) + ")", a.getHealth() == 20 && lost(b) > 3);
			b.setHealth(20);
			if (shot.isAlive()) shot.discard();
			a.getInventory().clearContent();
			sword(a);
			put(b, -9, 9, 5, 5);
			b.getInventory().clearContent();
			mark();
			kit(a).perform("parry");
			ThrownTrident t = new ThrownTrident(level, h1, new ItemStack(Items.TRIDENT));
			t.pickup = AbstractArrow.Pickup.DISALLOWED;
			shot = shoot(t, 5, 0, 1.6);
		});
		then(16, () -> {
			check("a trident only stops and drops, it stays its owner's", shot.getOwner() == h1 && a.getHealth() == 20 && shot.isAlive() && shot.getX() - O.x < 1.3 && shot.getX() - O.x > 0.2);
			shot.discard();
			put(a, 0, 0, -5, 0);
			kit(a).perform("parry");
			shot = shoot(arrow(h1), 5, 0, 1.6);
		});
		then(6, () -> {
			check("not from behind", a.getHealth() < 20);
			put(a, 0, 0, 5, 0);
		});
		then(35, () -> {
			a.setHealth(20);
			a.invulnerableTime = 0;
			mark();
			kit(a).perform("parry");
			shot = shoot(arrow(h1), 5, 0.1, 1.6);
			shoot(arrow(h1), 5.2, -0.1, 1.6);
		});
		then(8, () -> {
			check("two arrows at once: one tap stops one", a.getHealth() < 20);
			a.setHealth(20);
			clear();
		});
	}

	private static void draw() {
		then(40, () -> {
			clear();
			level(a, 2);
			h1 = dummy(EntityType.HUSK, 2.6, 0);
			h1.getAttribute(Attributes.ARMOR).setBaseValue(0);
			kit(a).perform("draw");
		});
		then(10, () -> {
			check("no Draw Cut at level 2", lost(h1) == 0);
			level(a, 3);
		});
		then(3, () -> {
			check("ready after a while without a fight", kit(a).drawReady());
			h2 = dummy(EntityType.HUSK, 2.6, 1.2);
			h2.getAttribute(Attributes.ARMOR).setBaseValue(0);
			kit(a).perform("draw " + h1.getId());
			kit(a).perform("draw " + h1.getId());
		});
		then(10, () -> {
			check("one cut of 6 x 1.2 (" + lost(h1) + ")", Math.abs(lost(h1) - 7.2f) < 0.1f);
			check("  ... for one enemy", lost(h2) == 0);
			check("  ... and not ready again at once", !kit(a).drawReady());
			h2.discard();
			kit(a).perform("draw " + h1.getId());
		});
		then(35, () -> {
			check("  ... a second one right away does nothing", Math.abs(lost(h1) - 7.2f) < 0.1f);
			check("  ... it is after a while", kit(a).drawReady());
			a.attack(h1);
			check("  ... an attack starts the wait again", !kit(a).drawReady());
			kit(a).perform("parry");
		});
		then(45, () -> {
			h1.setHealth(100);
			h1.setPos(O.x + 9, O.y, O.z);
			kit(a).perform("draw " + h1.getId());
		});
		then(10, () -> {
			check("too far: nothing", lost(h1) == 0);
			h1.setPos(O.x + 4, O.y, O.z);
			wall(2, true);
			kit(a).perform("draw " + h1.getId());
			check("not through a wall", kit(a).state().contains("cut NONE"));
			wall(2, false);
			for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(MID.offset(2, -1, z), Blocks.AIR.defaultBlockState());
			kit(a).perform("draw " + h1.getId());
			check("not over a gap in the floor", kit(a).state().contains("cut NONE"));
			for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(MID.offset(2, -1, z), Blocks.WATER.defaultBlockState());
			kit(a).perform("draw " + h1.getId());
			check("not over water", kit(a).state().contains("cut NONE"));
			for (int z = -2; z <= 2; z++) level.setBlockAndUpdate(MID.offset(2, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
			level.setBlockAndUpdate(MID.offset(2, 0, 0), Blocks.STONE_SLAB.defaultBlockState());
			h2 = dummy(EntityType.COW, 2.4, 1);
			kit(a).perform("draw " + h2.getId());
			check("not at a cow", kit(a).state().contains("cut NONE"));
			kit(a).perform("draw " + h1.getId());
			check("a slab in the way is fine", kit(a).state().contains("cut DRAW_CUT"));
			// what the client's dash does
			a.setPos(O.x + 2.2, O.y, O.z);
		});
		then(10, () -> {
			check("  ... it lands once they are in reach (" + lost(h1) + ")", Math.abs(lost(h1) - 7.2f) < 0.1f);
			level.setBlockAndUpdate(MID.offset(2, 0, 0), Blocks.AIR.defaultBlockState());
			put(a, 0, 0, 5, 0);
			clear();
		});
	}

	private static float[] swings(boolean on) {
		Classes.pick(a, on ? PlayerClass.DUELIST : null);
		clear();
		sword(a);
		a.setSprinting(false);
		a.fallDistance = 0;
		Mob x = dummy(EntityType.HUSK, 2.2, 0), y = dummy(EntityType.HUSK, 2.2, 1);
		x.getAttribute(Attributes.ARMOR).setBaseValue(0);
		y.getAttribute(Attributes.ARMOR).setBaseValue(0);
		// a full swing on the ground: sweeps
		double speed = a.getAttribute(Attributes.ATTACK_SPEED).getBaseValue();
		a.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1000);
		a.setOnGround(true);
		a.walkDist = a.walkDistO;
		a.attack(x);
		a.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(speed);
		return new float[]{lost(x), lost(y), a.getMainHandItem().getDamageValue(), (float) x.getDeltaMovement().horizontalDistance()};
	}

	private static void vanilla() {
		then(10, () -> {
			float[] off = swings(false), on = swings(true);
			check("a normal swing is vanilla's: damage, sweep, wear and push are the same with and without the class (" + java.util.Arrays.toString(on) + ")", java.util.Arrays.equals(off, on) && on[0] == 6 && on[1] > 0 && on[2] == 1);
			clear();
		});
	}

	private static void miss(ServerPlayer p) {
		kit(p).perform("parry");
	}

	private static void ends() {
		then(5, () -> {
			h1 = dummy(EntityType.HUSK, 4, 0);
			Classes.pick(a, PlayerClass.DUELIST);
		});
		then(3, () -> miss(a));
		then(12, () -> {
			check("(open, slow)", slowed(a));
			Classes.pick(a, null);
			check("class put down: not slow any more", kit(a) == null && !slowed(a));
			Classes.pick(a, PlayerClass.DUELIST);
		});
		then(3, () -> miss(a));
		then(12, () -> {
			check("(open, slow)", slowed(a));
			ServerLevel nether = level.getServer().getLevel(Level.NETHER);
			a.changeDimension(new DimensionTransition(nether, new Vec3(0, 200, 0), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
			check("another dimension: over", !slowed(a));
			a.changeDimension(new DimensionTransition(level, O, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
		});
		then(3, () -> {
			ServerPlayer c = join("DuC");
			put(c, 0, 3, 5, 0);
			sword(c);
			c.setHealth(20);
			level(c, 3);
			Classes.pick(c, PlayerClass.DUELIST);
		});
		then(65, () -> miss(join("DuC")));
		then(12, () -> {
			ServerPlayer c = join("DuC");
			check("(open, slow)", slowed(c));
			leave("DuC");
			c = join("DuC");
			check("logout: back without it", !slowed(c));
			put(c, 0, 3, 5, 0);
		});
		then(65, () -> miss(join("DuC")));
		then(12, () -> {
			ServerPlayer c = join("DuC");
			check("(open, slow)", slowed(c));
			c.invulnerableTime = 0;
			c.kill();
			check("death: over", kit(c) == null && !slowed(c));
			level.getEntitiesOfClass(ItemEntity.class, new AABB(MID).inflate(30)).forEach(Entity::discard);
		});
	}

	// ---- the glints: real mobs, a bot that stands and one that walks

	private record Glint(long at, int in, int who) {
	}

	private static final List<Glint> GLINTS = new ArrayList<>();
	/** Real tries to hit: when, by whom (mob or arrow). */
	private static final List<long[]> TRIES = new ArrayList<>();
	private static final Map<Integer, String> NAMES = new HashMap<>();
	private static boolean walks;
	/** Taps this many ticks after every glint, like somebody who sees it; -1 = just stands there. */
	private static int answers = -1;
	private static long tapAt = -1;
	private static int taps, caught;

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onTry(LivingIncomingDamageEvent event) {
		if (DuelistTell.spy == null || event.getEntity() != a || event.getSource().getDirectEntity() == null) return;
		Entity by = event.getSource().getDirectEntity();
		// a second blow in the half second after a hit does nothing: true for a glint, but nobody has to be warned of it
		TRIES.add(new long[]{level.getServer().getTickCount(), by.getId(), event.getSource().getEntity() == null ? -1 : event.getSource().getEntity().getId(), a.invulnerableTime > 10 ? 0 : 1});
		NAMES.put(by.getId(), BuiltInRegistries.ENTITY_TYPE.getKey(by.getType()).getPath());
	}

	private static void watch() {
		if (DuelistTell.spy == null || a == null || !a.isAlive()) return;
		a.setHealth(20);
		a.getFoodData().setFoodLevel(20);
		if (tapAt >= 0 && level.getServer().getTickCount() >= tapAt) {
			tapAt = -1;
			// they look at whoever it is
			put(a, 0, 0, h1.getX() - O.x, h1.getZ() - O.z);
			kit(a).perform("parry");
			taps++;
			mem = 1;
		}
		if (answers >= 0 && mem > 0 && kit(a) != null && kit(a).mayRiposte() && !kit(a).parrying()) {
			caught++;
			mem = 0;
		}
		if (!walks) return;
		// round and round, at a walk
		double w = level.getServer().getTickCount() * 0.014;
		a.moveTo(O.x + 5 * Math.cos(w), O.y, O.z + 5 * Math.sin(w), a.getYRot(), 0);
		level.getChunkSource().move(a);
	}

	private static void real(EntityType<? extends Mob> type, double x, double z) {
		Mob m = type.create(level);
		m.moveTo(O.x + x, O.y, O.z + z, 0, 0);
		m.finalizeSpawn(level, level.getCurrentDifficultyAt(MID), net.minecraft.world.entity.MobSpawnType.COMMAND, null);
		m.setBaby(false);
		if (m instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin p) p.setImmuneToZombification(true);
		if (m instanceof Skeleton) m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		else if (m instanceof net.minecraft.world.entity.monster.Zombie) m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		m.setPersistenceRequired();
		m.setTarget(a);
		level.addFreshEntity(m);
		THINGS.add(m);
	}

	private static void round(String name, boolean walking, int ticks, EntityType<? extends Mob> type, double[]... at) {
		then(2, () -> {
			clear();
			put(a, walking ? 5 : 0, 0, 9, 0);
			walks = walking;
			GLINTS.clear();
			TRIES.clear();
			DuelistTell.spy = (e, in) -> {
				GLINTS.add(new Glint(level.getServer().getTickCount(), in, e.getId()));
				NAMES.put(e.getId(), BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
			};
			for (double[] d : at) real(type, d[0], d[1]);
		});
		then(ticks, () -> {
			long now = level.getServer().getTickCount();
			int right = 0, all = 0, told = 0, lead = 0, off = 0, hurts = 0;
			for (Glint g : GLINTS) {
				if (now - g.at < 14) continue;
				all++;
				long best = 99;
				for (long[] t : TRIES) if ((t[1] == g.who || t[2] == g.who) && Math.abs(t[0] - g.at - g.in) < Math.abs(best)) best = t[0] - g.at - g.in;
				if (Math.abs(best) <= 3) {
					right++;
					lead += (int) (best + g.in);
					off += (int) Math.abs(best);
				}
			}
			for (long[] t : TRIES) if (t[3] == 1) hurts++;
			for (long[] t : TRIES) if (t[3] == 1 && GLINTS.stream().anyMatch(g -> (g.who == t[1] || g.who == t[2]) && t[0] - g.at > 0 && t[0] - g.at < 16)) told++;
			String s = String.format(Locale.ROOT, "%s: %d glints, %d right (%d%%), %.1f ticks before the hit on average, %.1f off; %d of %d hits had one", name, all, right, all == 0 ? 0 : 100 * right / all,
					right == 0 ? 0 : lead / (double) right, right == 0 ? 0 : off / (double) right, told, hurts);
			for (Glint g : GLINTS) if (TRIES.stream().noneMatch(t -> (t[1] == g.who || t[2] == g.who) && Math.abs(t[0] - g.at - g.in) <= 3))
				ClassesAddon.LOG.info("[classtest] wrong: {} said {}, tries {}", g.who, g.in, TRIES.stream().filter(t -> (t[1] == g.who || t[2] == g.who) && Math.abs(t[0] - g.at) < 45).map(t -> t[0] - g.at).toList());
			check(s, all >= 2 && right >= all * (type == EntityType.SPIDER || walking ? 0.65 : 0.8));
			walks = false;
			DuelistTell.spy = null;
		});
	}

	private static void tells() {
		then(1, () -> {
			level(a, 3);
			clear();
			answers = 5;
			taps = caught = 0;
			mem = 0;
			put(a, 0, 0, 9, 0);
			DuelistTell.spy = (e, in) -> tapAt = level.getServer().getTickCount() + answers;
			real(EntityType.HUSK, 8, 0);
			h1 = (Mob) THINGS.get(THINGS.size() - 1);
		});
		then(300, () -> {
			check("a tap a quarter second after every glint of a husk: " + caught + " of " + taps + " parried", taps > 3 && caught >= taps * 0.75);
			answers = -1;
			tapAt = -1;
			level(a, 2);
		});
		double[][] ring = {{9, 0}, {-8, 3}, {0, -9}};
		round("husks, standing", false, 180, EntityType.HUSK, ring);
		round("husks, walking", true, 400, EntityType.HUSK, ring);
		round("spiders, standing", false, 240, EntityType.SPIDER, ring);
		round("vindicators, standing", false, 140, EntityType.VINDICATOR, ring);
		round("piglin brutes, standing", false, 140, EntityType.PIGLIN_BRUTE, ring);
		round("skeletons, standing", false, 240, EntityType.SKELETON, new double[]{7, 0}, new double[]{-12, 3});
	}
}
