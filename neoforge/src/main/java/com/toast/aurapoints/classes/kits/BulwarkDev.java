package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** /classdev test bulwark: only on dev servers (system property aurapoints.devtest). On a platform of its own, with bots. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class BulwarkDev {
	private BulwarkDev() {
	}

	private record Step(int after, Runnable run) {
	}

	private static final ArrayDeque<Step> STEPS = new ArrayDeque<>();
	private static final List<Entity> MOBS = new ArrayList<>();
	private static final BlockPos MID = new BlockPos(3000, 150, 3000);
	private static final Vec3 O = Vec3.atBottomCenterOf(MID);
	private static int left, good, bad;
	private static ServerPlayer a, b;
	private static ServerLevel level;
	private static float mem;
	private static Husk h1, h2, h3;
	private static int throwRest, coverRest;

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2)).then(Commands.literal("test").then(Commands.literal("bulwark").executes(c -> {
			if (!STEPS.isEmpty()) return 0;
			begin(c.getSource().getServer());
			return 1;
		}))));
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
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
		ClassesAddon.LOG.info("[classtest] {} bulwark: {}", ok ? "PASS" : "FAIL", what);
	}

	private static ServerPlayer join(String name) {
		MinecraftServer s = level.getServer();
		if (s.getPlayerList().getPlayerByName(name) == null) s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "classdev bot " + name);
		ServerPlayer p = s.getPlayerList().getPlayerByName(name);
		// the last test left them dead
		if (p != null && p.isDeadOrDying() && kit(p) == null && p.tickCount < 2) p.setHealth(20);
		return p;
	}

	private static Bulwark kit(ServerPlayer p) {
		return Classes.kit(p, Bulwark.class);
	}

	private static void put(ServerPlayer p, double x, double z, double lookX, double lookZ) {
		p.moveTo(O.x + x, O.y, O.z + z, 0, 0);
		p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(O.x + lookX, p.getEyeY() - 0.3, O.z + lookZ));
		p.setYHeadRot(p.getYRot());
		p.setDeltaMovement(Vec3.ZERO);
		p.setOnGround(true);
		p.resetFallDistance();
		// what a move packet would do: without it the chunks here do not tick
		((ServerLevel) p.level()).getChunkSource().move(p);
	}

	/** A husk with a brain (so that it counts) but no legs and no strength. */
	private static Husk husk(double x, double z) {
		Husk h = new Husk(EntityType.HUSK, level);
		h.moveTo(O.x + x, O.y, O.z + z, 0, 0);
		h.setBaby(false);
		h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		h.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
		h.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
		h.setHealth(60);
		h.setPersistenceRequired();
		h.setSilent(true);
		level.addFreshEntity(h);
		MOBS.add(h);
		return h;
	}

	private static void clearMobs() {
		MOBS.forEach(Entity::discard);
		MOBS.clear();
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

	private static void raise(ServerPlayer p) {
		p.stopUsingItem();
		p.getCooldowns().removeCooldown(Items.SHIELD);
		p.startUsingItem(InteractionHand.OFF_HAND);
	}

	/** Down for long enough that the next raise counts, at an empty bar. */
	private static void rest(ServerPlayer p) {
		p.stopUsingItem();
		if (kit(p) != null) kit(p).perform("grudge 0");
	}

	private static void shield(ServerPlayer p) {
		p.getInventory().clearContent();
		p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		p.getCooldowns().removeCooldown(Items.SHIELD);
	}

	private static int shields(ServerPlayer p) {
		return p.getInventory().countItem(Items.SHIELD);
	}

	private static int lying() {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(MID).inflate(30), e -> e.getItem().is(Items.SHIELD)).stream().mapToInt(e -> e.getItem().getCount()).sum();
	}

	private static void sweep() {
		level.getEntitiesOfClass(ItemEntity.class, new AABB(MID).inflate(30)).forEach(Entity::discard);
	}

	private static int have(ServerPlayer p) {
		return Classes.have(p, PlayerClass.BULWARK);
	}

	private static void level(ServerPlayer p, int l) {
		Classes.setLevel(p, PlayerClass.BULWARK, l);
	}

	private static void wall(double x, boolean on) {
		for (int z = -4; z <= 4; z++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(MID.offset((int) x, y, z), on ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
	}

	private static boolean slowed(ServerPlayer p) {
		return p.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(ClassesAddon.id("grudge"));
	}

	private static void begin(MinecraftServer server) {
		good = bad = 0;
		// the rests are only waiting: short ones for the test, the real ones back at the end
		throwRest = AuraConfig.BULWARK_THROW_REST_TICKS;
		coverRest = AuraConfig.BULWARK_COVER_REST_TICKS;
		AuraConfig.BULWARK_THROW_REST_TICKS = AuraConfig.BULWARK_COVER_REST_TICKS = 8;
		level = server.overworld();
		left = 1;
		then(1, () -> {
			a = join("BulA");
			b = join("BulB");
			put(a, 0, 0, 5, 0);
			put(b, 0, 5, 5, 5);
		});
		then(10, () -> {
			for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
				level.setBlockAndUpdate(MID.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
				for (int y = 0; y < 6; y++) if (!level.getBlockState(MID.offset(x, y, z)).isAir()) level.setBlockAndUpdate(MID.offset(x, y, z), Blocks.AIR.defaultBlockState());
			}
			sweep();
			// no strangers on the platform
			level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
			level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(MID).inflate(40)).forEach(Entity::discard);
			for (ServerPlayer p : List.of(a, b)) {
				p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
				shield(p);
			}
			put(a, 0, 0, 5, 0);
			put(b, -8, 8, 5, 5);
			level(a, 1);
			Classes.pick(a, PlayerClass.BULWARK);
			Classes.pick(b, null);
		});
		// the first three seconds of a new player are free of harm
		then(65, () -> {
			level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(MID).inflate(40)).forEach(Entity::discard);
			check("the kit runs", kit(a) != null);
			h1 = husk(2, 0);
		});
		block();
		bash();
		wide();
		finisher();
		toss();
		cover();
		spring();
		ends();
		then(5, () -> {
			AuraConfig.BULWARK_THROW_REST_TICKS = throwRest;
			AuraConfig.BULWARK_COVER_REST_TICKS = coverRest;
			clearMobs();
			sweep();
			Classes.pick(a, null);
			Classes.pick(b, null);
			for (ServerPlayer p : List.of(a, b)) {
				p.getInventory().clearContent();
				level.getServer().getPlayerList().remove(p);
			}
			ClassesAddon.LOG.info("[classtest] DONE bulwark: {} passed, {} failed", good, bad);
		});
	}

	private static void block() {
		then(12, () -> raise(a));
		then(2, () -> {
			int was = have(a);
			check("just in time (2 ticks after raising): no damage", hit(a, by(h1), 6) == 0);
			check("  ... and the hit is stored", kit(a).resource() > 0.25f);
			check("  ... and counts for the feat", have(a) == was + 1);
			check("  ... and the shield stays up", a.isUsingItem());
			mem = kit(a).resource();
		});
		then(2, () -> check("grudge slows", slowed(a)));
		then(12, () -> {
			int was = have(a);
			check("a late block still blocks", hit(a, by(h1), 6) == 0);
			float more = kit(a).resource() - mem;
			check("  ... stores only a little (" + more + ")", more > 0.02f && more < 0.12f);
			check("  ... and is no feat", have(a) == was);
			rest(a);
		});
		then(12, () -> {
			raise(a);
			put(a, 0, 0, -5, 0);
		});
		then(2, () -> {
			check("open from behind", hit(a, by(h1), 6) > 2);
			put(a, 0, 0, 5, 0);
			rest(a);
		});
		then(3, () -> raise(a));
		then(2, () -> {
			check("flickering the shield up and down is no timing", hit(a, by(h1), 6) > 2 && kit(a).resource() == 0);
			rest(a);
		});
		then(12, () -> raise(a));
		then(2, () -> {
			check("magic goes through", hit(a, level.damageSources().magic(), 4) > 2);
			int was = have(a);
			check("a friend's punch can be blocked", hit(a, by(frontal()), 4) == 0 && kit(a).resource() > 0);
			check("  ... but is no feat", have(a) == was);
			put(b, -8, 8, 5, 5);
			rest(a);
		});
		then(12, () -> raise(a));
		then(2, () -> {
			Arrow arrow = new Arrow(level, h1, new ItemStack(Items.ARROW), null);
			arrow.setPos(a.getEyePosition().add(1, 0, 0));
			check("an arrow, too", hit(a, level.damageSources().arrow(arrow, h1), 6) == 0 && kit(a).resource() > 0.25f);
			rest(a);
		});
		then(12, () -> {
			h1.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
			raise(a);
		});
		then(2, () -> {
			check("an axe just in time: no damage", hit(a, by(h1), 6) == 0);
			check("  ... but it disables the shield as ever", !a.isUsingItem() && a.getCooldowns().isOnCooldown(Items.SHIELD));
			a.getCooldowns().removeCooldown(Items.SHIELD);
			h1.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
			a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			rest(a);
		});
		then(12, () -> a.startUsingItem(InteractionHand.MAIN_HAND));
		then(2, () -> {
			check("the shield in the main hand works as well", hit(a, by(h1), 6) == 0 && kit(a).resource() > 0.25f);
			shield(a);
			rest(a);
		});
		then(12, () -> {
			a.startUsingItem(InteractionHand.OFF_HAND);
			MovesApi.impl.perform(a, "guard");
			check("the bare hands' guard stays down with a shield in a hand", !a.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(ClassesAddon.id("guard")));
			rest(a);
		});
	}

	private static ServerPlayer frontal() {
		put(b, 2, 1, 0, 0);
		return b;
	}

	private static void bash() {
		then(20, () -> {
			clearMobs();
			h1 = husk(2, 0);
			level(a, 2);
			put(a, 0, 0, 5, 0);
			kit(a).perform("bash");
		});
		then(5, () -> {
			check("no bash without a raised shield", h1.getHealth() == 60);
			raise(a);
			kit(a).perform("bash");
		});
		then(5, () -> {
			mem = 60 - h1.getHealth();
			check("bash hurts a little (" + mem + ")", mem > 0.5f && mem < 4);
			check("  ... pushes", h1.getX() > O.x + 2.2);
			check("  ... and an empty bar staggers nobody", !MovesApi.impl.staggered(h1));
			clearMobs();
			h1 = husk(2, 0);
			h2 = husk(-2, 0);
			put(b, 1.6, 1, 5, 0);
			b.setHealth(20);
			kit(a).perform("grudge 1");
		});
		then(20, () -> kit(a).perform("bash"));
		then(5, () -> {
			check("a full bar hurts more (" + (60 - h1.getHealth()) + ")", 60 - h1.getHealth() > mem);
			check("  ... and staggers", MovesApi.impl.staggered(h1));
			check("  ... is spent", kit(a).resource() == 0);
			check("  ... is a feat", have(a) == 1);
			check("  ... leaves who is behind alone", h2.getHealth() == 60);
			check("  ... and the friend beside", b.getHealth() == 20);
			clearMobs();
			h1 = husk(6, 0);
			put(b, -8, 8, 5, 5);
			kit(a).perform("grudge 1");
		});
		then(20, () -> kit(a).perform("bash"));
		then(5, () -> {
			check("too far: nothing, and the bar is kept", h1.getHealth() == 60 && kit(a).resource() > 0.9f);
			clearMobs();
			h1 = husk(2.4, 0);
			wall(1, true);
		});
		then(20, () -> kit(a).perform("bash"));
		then(5, () -> {
			check("not through a wall", h1.getHealth() == 60);
			wall(1, false);
			clearMobs();
			rest(a);
		});
	}

	/** Six in front, one too far to the side, one too far away, and a friend in the middle of it. */
	private static void wide() {
		then(20, () -> {
			raise(a);
			put(a, 0, 0, 5, 0);
			h1 = husk(3.4, 0);
			for (double[] at : new double[][]{{2.4, 1.7}, {2.4, -1.7}, {3.4, 1.1}, {3.4, -1.1}, {3, 2.5}, {0.3, 2.4}, {5.6, 0}}) husk(at[0], at[1]);
			put(b, 1.8, 0.7, 5, 0);
			b.setHealth(20);
			kit(a).perform("grudge 1");
			kit(a).perform("bash");
		});
		then(6, () -> {
			float[] lost = new float[MOBS.size()];
			for (int i = 0; i < lost.length; i++) lost[i] = 60 - ((LivingEntity) MOBS.get(i)).getHealth();
			check("wide bash: five hit, the furthest one of six not " + java.util.Arrays.toString(lost), lost[0] > 0 && lost[1] > 0 && lost[2] > 0 && lost[3] > 0 && lost[4] > 0 && lost[5] == 0);
			check("  ... nobody beside or too far away", lost[6] == 0 && lost[7] == 0);
			check("  ... the middle one harder than the others", lost[0] > 2.5f && lost[1] < lost[0] * 0.8f && lost[1] > lost[0] * 0.5f && Math.abs(lost[1] - lost[4]) < 0.01f);
			check("  ... all five staggered", MOBS.subList(0, 5).stream().allMatch(e -> MovesApi.impl.staggered((LivingEntity) e)));
			check("  ... not the friend", b.getHealth() == 20);
			check("  ... the bar is empty", kit(a).resource() == 0);
		});
		then(29, () -> {
			check("  ... the others stagger shorter", MovesApi.impl.staggered(h1) && !MovesApi.impl.staggered((LivingEntity) MOBS.get(1)));
			clearMobs();
			put(b, -8, 8, 5, 5);
			h1 = husk(3.9, 0);
			raise(a);
			kit(a).perform("grudge 0.8");
			kit(a).perform("bash");
		});
		then(6, () -> {
			check("not full: the short bash, as ever", h1.getHealth() == 60 && kit(a).resource() > 0.7f);
			clearMobs();
			rest(a);
		});
	}

	private static float lost;

	private static void finisher() {
		then(20, () -> {
			a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			put(a, 0, 0, 5, 0);
			h1 = husk(2, 0);
			h2 = husk(2, 1);
			h3 = husk(2, -4);
			put(b, 2.4, -1, 5, 0);
			b.setHealth(20);
			check("no finisher without a stagger", !kit(a).tryFinish(h1));
			MovesApi.impl.stagger(h1, 40);
			a.attack(h1);
			check("a plain click with the sword: no sword hit", h1.getHealth() == 60);
		});
		then(6, () -> {
			lost = 60 - h1.getHealth();
			check("  ... but the shield slam (" + lost + ")", lost > AuraConfig.CLASSES_FINISHER_DAMAGE * 0.7f && lost <= AuraConfig.CLASSES_FINISHER_DAMAGE + 0.01f);
			check("  ... it uses the stagger up", !MovesApi.impl.staggered(h1));
			check("  ... who stands beside is pushed aside (" + (h2.getZ() - O.z) + ")", h2.getZ() > O.z + 1.1);
			check("  ... far ones and friends are not", Math.abs(h3.getZ() - O.z + 4) < 0.05 && b.getHealth() == 20 && b.getDeltaMovement().horizontalDistance() < 0.05);
			clearMobs();
			h1 = husk(2, 0);
			h2 = husk(2, 1);
			raise(a);
		});
		then(20, () -> {
			kit(a).perform("grudge 1");
			MovesApi.impl.stagger(h1, 40);
			kit(a).perform("bash");
		});
		then(6, () -> {
			check("blocking: the click is the finisher, not the bash (" + (60 - h1.getHealth()) + ")", Math.abs(60 - h1.getHealth() - lost) < 0.01f && kit(a).resource() > 0.9f && a.isUsingItem());
			check("  ... no damage to who is beside", h2.getHealth() == 60);
			clearMobs();
			h1 = husk(2, 0);
			a.stopUsingItem();
			rest(a);
			a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
			a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
		then(20, () -> {
			MovesApi.impl.stagger(h1, 40);
			a.attack(h1);
		});
		then(6, () -> {
			check("the shield in the main hand does it, too", Math.abs(60 - h1.getHealth() - lost) < 0.01f);
			a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			check("no shield, no finisher", !kit(a).canFinish(h1));
			shield(a);
			a.getCooldowns().addCooldown(Items.SHIELD, 100);
			check("not with a shield an axe just knocked out", !kit(a).canFinish(h1));
			a.getCooldowns().removeCooldown(Items.SHIELD);
			check("(ready again)", kit(a).canFinish(h1));
			clearMobs();
			h1 = husk(2, 0);
			MovesApi.impl.stagger(h1, 60);
			put(a, 0, 0, 5, 0);
		});
		then(14, () -> {
			// behind the wall, and too far
			wall(1, true);
			check("not through a wall", !kit(a).tryFinish(h1));
			wall(1, false);
			put(a, -6, 0, 5, 0);
			check("not from far away", !kit(a).tryFinish(h1));
			put(a, 0, 0, 5, 0);
			check("(from here it goes)", kit(a).tryFinish(h1));
			a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
		then(6, () -> {
			check("the shield put away in the middle of it: nothing lands", h1.getHealth() == 60 && MovesApi.impl.staggered(h1));
			shield(a);
			clearMobs();
			h1 = husk(9, 0);
			raise(a);
		});
		then(12, () -> kit(a).perform("throw"));
		then(5, () -> {
			check("not while the shield is out", kit(a).flight != null && !kit(a).canFinish(h1));
			clearMobs();
		});
		then(40, () -> {
			h1 = husk(2, 0);
			MovesApi.impl.stagger(h1, 60);
			kit(a).perform("finish");
			Classes.pick(a, null);
		});
		then(6, () -> {
			check("class put down in the middle of it: nothing lands", h1.getHealth() == 60 && MovesApi.impl.staggered(h1));
			clearMobs();
			Classes.pick(a, PlayerClass.BULWARK);
			rest(a);
		});
	}

	/** What the friend reads. */
	private static boolean reads(ServerPlayer o, String by) {
		var line = BulwarkFriends.line(o);
		return by == null ? line == null : line != null && line.getString().equals("Covered by " + by);
	}

	private static void toss() {
		then(12, () -> {
			level(a, 1);
			h1 = husk(5, 0);
			h2 = husk(8, 3);
			h3 = husk(8, -3);
			put(b, 2.5, 0.2, 5, 0);
			b.setHealth(20);
			raise(a);
		});
		then(6, () -> {
			kit(a).perform("throw");
			check("no throw at level 1", a.isUsingItem() && !a.getCooldowns().isOnCooldown(Items.SHIELD));
			level(a, 2);
			put(b, -8, 8, 5, 5);
			kit(a).perform("throw");
			check("throwing lowers the shield", !a.isUsingItem());
		});
		then(5, () -> {
			check("it flies", kit(a).flight != null);
			check("the item never left its slot", a.getOffhandItem().is(Items.SHIELD) && shields(a) == 1);
			a.gameMode.useItem(a, level, a.getOffhandItem(), InteractionHand.OFF_HAND);
			check("no blocking while it is out", !a.isUsingItem());
			check("  ... so hits hurt", hit(a, by(h1), 6) > 2);
		});
		then(40, () -> {
			check("three enemies hit (" + (60 - h1.getHealth()) + ", " + (60 - h2.getHealth()) + ", " + (60 - h3.getHealth()) + ")", h1.getHealth() < 60 && h2.getHealth() < 60 && h3.getHealth() < 60);
			check("it came back", kit(a).flight == null && !a.getCooldowns().isOnCooldown(Items.SHIELD) && shields(a) == 1);
			clearMobs();
			put(b, 3, 0.1, 5, 0);
			b.setHealth(20);
			a.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, O.add(8, 1.5, 0.9));
			h1 = husk(8, 0);
			raise(a);
		});
		then(12, () -> kit(a).perform("throw"));
		then(40, () -> {
			check("it flies past a friend on the way (" + (20 - b.getHealth()) + ")", b.getHealth() == 20 && h1.getHealth() < 60);
			put(b, -8, 8, 5, 5);
			clearMobs();
			h1 = husk(6, 0);
			wall(3, true);
			put(a, 0, 0, 5, 0);
			raise(a);
		});
		then(12, () -> kit(a).perform("throw"));
		then(40, () -> {
			check("not through a wall, and home again", h1.getHealth() == 60 && kit(a).flight == null);
			wall(3, false);
			raise(a);
		});
		then(12, () -> kit(a).perform("throw"));
		then(6, () -> {
			// F: swap the hands
			ItemStack s = a.getOffhandItem();
			a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			a.setItemInHand(InteractionHand.MAIN_HAND, s);
		});
		then(2, () -> {
			check("swapped hands: the flight is over, one shield", kit(a).flight == null && shields(a) == 1);
			shield(a);
		});
		then(14, () -> raise(a));
		then(6, () -> kit(a).perform("throw"));
		then(6, () -> {
			// the inventory screen: from the hand into the bag, through the menu a client clicks in
			check("(it flies, then the bag)", kit(a).flight != null);
			a.inventoryMenu.clicked(45, 0, ClickType.PICKUP, a);
			a.inventoryMenu.clicked(20, 0, ClickType.PICKUP, a);
		});
		then(2, () -> {
			check("moved in the inventory: the flight is over, one shield", kit(a).flight == null && shields(a) == 1 && a.getOffhandItem().isEmpty());
			shield(a);
		});
		then(14, () -> raise(a));
		then(6, () -> kit(a).perform("throw"));
		then(6, () -> {
			check("(it flies again)", kit(a).flight != null);
			a.drop(a.getOffhandItem().copyAndClear(), false);
		});
		then(2, () -> {
			check("dropped: the flight is over, one shield on the ground", kit(a).flight == null && shields(a) == 0 && lying() == 1);
			sweep();
			shield(a);
			clearMobs();
		});
	}

	private static void cover() {
		then(24, () -> {
			level(a, 2);
			put(a, 0, 0, 5, 0);
			put(b, 5, 0, 8, 0);
			h1 = husk(7.5, 0);
			h1.setTarget(b);
			raise(a);
		});
		then(6, () -> kit(a).perform("cover BulB"));
		then(1, () -> {
			check("the friend reads who covers them", reads(b, "BulA"));
			Vec3 to = kit(a).leapTo;
			check("the leap goes between friend and enemy", to != null && to.x > O.x + 5.5 && to.x < O.x + 7.2);
			if (to == null) return;
			a.moveTo(to.x, to.y, to.z, a.getYRot(), 0);
		});
		then(4, () -> {
			int was = have(a);
			mem = kit(a).resource();
			a.setHealth(a.getMaxHealth());
			float lost = hit(b, by(h1), 6);
			check("a hit meant for the friend goes to the shield (" + lost + ", " + (a.getMaxHealth() - a.getHealth()) + ", " + kit(a).state() + ")", lost == 0 && a.getHealth() == a.getMaxHealth());
			check("  ... is stored", kit(a).resource() > mem);
			check("  ... is a feat", have(a) == was + 1);
			was = have(a);
			check("a friend's hit on the friend is no feat", hit(b, by(join("BulC")), 1) >= 0 && have(a) == was);
			check("magic still hurts the friend", hit(b, level.damageSources().magic(), 4) > 2);
			h2 = husk(3, 0);
			check("not from the side they don't face", hit(b, by(h2), 6) > 2);
		});
		then(55, () -> {
			raise(a);
		});
		then(6, () -> {
			check("two seconds, no more", kit(a).ward == null && hit(b, by(h1), 6) > 2);
			check("  ... and the line is gone", reads(b, null));
			clearMobs();
			Classes.pick(b, PlayerClass.BULWARK);
			shield(b);
			put(a, 0, 0, 5, 0);
			put(b, 3, 0, 0, 0);
		});
		then(16, () -> {
			raise(a);
			raise(b);
		});
		then(6, () -> {
			kit(a).perform("cover BulB");
			kit(b).perform("cover BulA");
			// back to back they cover each other: both face the husk
			put(a, 0, 0, 5, 0);
			put(b, 0, 1, 5, 1);
			h1 = husk(3, 0.5);
			check("two Bulwarks cover each other", kit(a).ward == b && kit(b).ward == a);
			check("  ... without an endless loop, nobody is hurt", hit(a, by(h1), 6) == 0 && hit(b, by(h1), 6) == 0);
			check("  ... both read it", reads(a, "BulB") && reads(b, "BulA"));
			clearMobs();
			Classes.pick(b, null);
			check("one puts the class down: only their cover ends", reads(a, null) && reads(b, "BulA"));
			b.stopUsingItem();
			rest(a);
		});
		then(14, () -> {
			check("shield down: the cover ends early", kit(a).ward == null && reads(b, null));
		});
		then(60, () -> {
			put(a, 0, 0, 5, 0);
			put(b, 12, 0, 0, 0);
			raise(a);
		});
		then(6, () -> {
			kit(a).perform("cover BulB");
			check("too far to cover", kit(a).ward == null);
			put(b, 5, 0, 0, 0);
			wall(3, true);
			kit(a).perform("cover BulB");
			check("not through a wall", kit(a).ward == null);
			wall(3, false);
			put(a, 0, 0, -5, 0);
			kit(a).perform("cover BulB");
			check("not behind the back", kit(a).ward == null);
			put(a, 0, 0, 5, 0);
			a.stopUsingItem();
		});
		then(6, () -> {
			kit(a).perform("cover BulB");
			check("not without the shield up", kit(a).ward == null);
		});
	}

	private static double jump(ServerPlayer p) {
		p.setDeltaMovement(Vec3.ZERO);
		p.jumpFromGround();
		return p.getDeltaMovement().y;
	}

	private static void spring() {
		then(10, () -> {
			level(a, 2);
			put(a, 0, 0, 5, 0);
			put(b, 1, 0, 5, 0);
			raise(a);
		});
		then(8, () -> {
			check("no springboard at level 2", jump(b) < 0.6);
			level(a, 3);
			put(b, 4, 0, 5, 0);
			check("not from four blocks away", jump(b) < 0.6);
			put(b, 1, 0, 5, 0);
			b.setShiftKeyDown(true);
			check("not while sneaking", jump(b) < 0.6);
			b.setShiftKeyDown(false);
			check("a friend beside flies (" + jump(b) + ")", b.getDeltaMovement().y > 1);
			check("  ... with a free fall", BulwarkFriends.free(b));
			b.setHealth(20);
			b.causeFallDamage(25, 1, level.damageSources().fall());
			check("  ... once", b.getHealth() == 20 && !BulwarkFriends.free(b));
			b.invulnerableTime = 0;
			b.causeFallDamage(10, 1, level.damageSources().fall());
			check("  ... and only once", b.getHealth() < 20);
			b.setHealth(20);
		});
		then(30, () -> {
			put(b, 1, 0, 5, 0);
			check("again after a while (" + jump(b) + ")", b.getDeltaMovement().y > 1 && BulwarkFriends.free(b));
			put(b, 1, 0, 5, 0);
			b.setOnGround(true);
			b.fallDistance = 9;
		});
		// a bot does not fly by itself: it stands there, so it has "landed"
		then(30, () -> {
			check("the free fall ends on the ground, the height forgotten", !BulwarkFriends.free(b) && b.fallDistance == 0);
			b.setPos(a.getX(), a.getY() + 1.7, a.getZ());
			b.setOnGround(false);
			b.fallDistance = 2;
		});
		then(1, () -> {
			check("coming down on the shield does it, too", BulwarkFriends.free(b));
			b.setPos(O.x + 1, O.y, O.z);
			a.stopUsingItem();
		});
		then(30, () -> {
			put(b, 1, 0, 5, 0);
			check("not with the shield down", jump(b) < 0.6);
			put(b, -8, 8, 5, 5);
		});
	}

	private static void ends() {
		then(20, () -> {
			raise(a);
			kit(a).perform("grudge 1");
		});
		then(6, () -> kit(a).perform("throw"));
		then(5, () -> {
			check("(out, slowed)", kit(a).flight != null && slowed(a));
			Classes.pick(a, null);
			check("class put down in mid-flight: no cooldown, no weight, one shield", kit(a) == null && !a.getCooldowns().isOnCooldown(Items.SHIELD) && !slowed(a) && shields(a) == 1 && BulwarkFriends.ALL.isEmpty());
			Classes.pick(a, PlayerClass.BULWARK);
			ServerPlayer d = join("BulD");
			put(d, 0, 0, 5, 0);
			shield(d);
			level(d, 3);
			Classes.pick(d, PlayerClass.BULWARK);
		});
		then(70, () -> raise(join("BulD")));
		then(6, () -> kit(join("BulD")).perform("throw"));
		then(5, () -> {
			ServerPlayer d = join("BulD");
			check("(out)", kit(d).flight != null);
			level.getServer().getPlayerList().remove(d);
			check("logout in mid-flight: the kit is gone", BulwarkFriends.ALL.stream().noneMatch(k -> k.player == d) && lying() == 0);
		});
		then(5, () -> {
			ServerPlayer d = join("BulD");
			check("  ... back with one shield", shields(d) == 1 && d.getOffhandItem().is(Items.SHIELD));
			put(d, 0, 0, 5, 0);
		});
		then(70, () -> raise(join("BulD")));
		then(6, () -> kit(join("BulD")).perform("throw"));
		then(5, () -> {
			ServerPlayer d = join("BulD");
			check("(out)", kit(d) != null && kit(d).flight != null);
			put(d, 0, 0, 5, 0);
			d.invulnerableTime = 0;
			d.kill();
			check("death in mid-flight: the kit is gone", d.isDeadOrDying() && kit(d) == null);
			check("  ... and the shield dropped once", lying() + shields(d) == 1);
			level.getServer().getPlayerList().remove(d);
			sweep();
		});
		then(5, () -> {
			shield(a);
			put(a, 0, 0, 5, 0);
			level(a, 3);
			raise(a);
		});
		then(6, () -> kit(a).perform("throw"));
		then(5, () -> {
			check("(out)", kit(a).flight != null);
			ServerLevel nether = level.getServer().getLevel(Level.NETHER);
			a.changeDimension(new DimensionTransition(nether, new Vec3(0, 200, 0), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
			check("another dimension: over", (kit(a) == null || kit(a).flight == null) && shields(a) == 1 && !a.getCooldowns().isOnCooldown(Items.SHIELD));
			a.changeDimension(new DimensionTransition(level, O, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
			ServerPlayer c = level.getServer().getPlayerList().getPlayerByName("BulC");
			if (c != null) level.getServer().getPlayerList().remove(c);
		});
	}
}
