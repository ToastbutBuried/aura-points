package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

/** Dev only: steps one after the other, a high platform of its own, bots. One per class, so two tests can run side by side. */
final class HunterDevSteps {
	private record Step(String what, int max, boolean must, BooleanSupplier done) {
	}

	private final String name;
	final BlockPos middle;
	MinecraftServer server;
	/** Printed when a wait ran out. */
	java.util.function.Supplier<String> why;
	private final Deque<Step> steps = new ArrayDeque<>();
	private int waited, passed, failed;
	private long began;

	HunterDevSteps(String name, int x, int z) {
		this.name = name;
		this.middle = new BlockPos(x, 200, z);
	}

	boolean busy() {
		return !steps.isEmpty();
	}

	void begin(MinecraftServer s) {
		server = s;
		passed = failed = waited = 0;
		began = s.getTickCount();
		// nobody else comes along
		s.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, s);
		s.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
	}

	void check(String what, boolean ok) {
		if (ok) passed++;
		else failed++;
		ClassesAddon.LOG.info("[classtest] {} {}: {}", ok ? "PASS" : "FAIL", name, what);
	}

	void info(String what) {
		ClassesAddon.LOG.info("[classtest] info {}: {}", name, what);
	}

	void run(Runnable r) {
		steps.add(new Step("step", 1, true, () -> {
			r.run();
			return true;
		}));
	}

	void pause(int ticks) {
		int[] n = {0};
		steps.add(new Step("wait", ticks + 5, false, () -> n[0]++ >= ticks));
	}

	/** Must come true within so many ticks. */
	void until(String what, int max, BooleanSupplier done) {
		steps.add(new Step(what, max, true, () -> {
			if (!done.getAsBoolean()) return false;
			check(what, true);
			return true;
		}));
	}

	void end() {
		run(() -> ClassesAddon.LOG.info("[classtest] === {} done: {} passed, {} failed, {} s ===", name, passed, failed, (server.getTickCount() - began) / 20));
	}

	void tick() {
		Step s = steps.peek();
		if (s == null) return;
		boolean done;
		try {
			done = s.done.getAsBoolean();
		} catch (RuntimeException e) {
			ClassesAddon.LOG.error("[classtest] FAIL {}: a step threw", name, e);
			failed++;
			done = true;
		}
		if (done || ++waited > s.max) {
			if (!done && s.must) {
				check(s.what, false);
				if (why != null) info("why: " + why.get());
			}
			waited = 0;
			steps.remove(s);
		}
	}

	// ---- the place

	ServerLevel level() {
		return server.overworld();
	}

	Vec3 at(double x, double z) {
		return new Vec3(middle.getX() + 0.5 + x, middle.getY() + 1, middle.getZ() + 0.5 + z);
	}

	void build(int r) {
		// bots only keep the place awake where they logged in: hold this one loaded, or nothing moves here
		for (int cx = (middle.getX() - r) >> 4; cx <= (middle.getX() + r) >> 4; cx++)
			for (int cz = (middle.getZ() - r) >> 4; cz <= (middle.getZ() + r) >> 4; cz++) level().setChunkForced(cx, cz, true);
		for (BlockPos p : BlockPos.betweenClosed(middle.offset(-r, 0, -r), middle.offset(r, 6, r)))
			level().setBlock(p, (p.getY() == middle.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), 2);
		clean();
	}

	void clean() {
		for (var e : level().getEntities((net.minecraft.world.entity.Entity) null, new AABB(middle).inflate(45), e -> !(e instanceof Player))) e.discard();
	}

	ServerPlayer join(String who) {
		ServerPlayer p = join0(who);
		p.getInventory().clearContent();
		p.removeAllEffects();
		p.setHealth(p.getMaxHealth());
		return p;
	}

	/** With whatever they had when they left. */
	ServerPlayer join0(String who) {
		ServerPlayer old = server.getPlayerList().getPlayerByName(who);
		if (old != null) quit(old);
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "heistdev bot " + who);
		ServerPlayer p = server.getPlayerList().getPlayerByName(who);
		p.setGameMode(GameType.SURVIVAL);
		return p;
	}

	void quit(ServerPlayer p) {
		if (server.getPlayerList().getPlayer(p.getUUID()) == p) server.getPlayerList().remove(p);
	}

	void put(ServerPlayer p, Vec3 at) {
		if (p.level() != level()) p.teleportTo(level(), at.x, at.y, at.z, 0, 0);
		else p.moveTo(at.x, at.y, at.z, p.getYRot(), p.getXRot());
		p.setDeltaMovement(Vec3.ZERO);
	}

	static void look(ServerPlayer p, Vec3 at) {
		p.lookAt(EntityAnchorArgument.Anchor.EYES, at);
		p.yBodyRot = p.yHeadRot = p.getYRot();
	}

	/** A mob that is awake but stays where it is. */
	<T extends Mob> T mob(EntityType<T> type, Vec3 at, float yaw, double health) {
		T m = type.create(level());
		m.moveTo(at.x, at.y, at.z, yaw, 0);
		m.yBodyRot = m.yHeadRot = yaw;
		m.setPersistenceRequired();
		m.setSilent(true);
		if (m.getAttribute(Attributes.MOVEMENT_SPEED) != null) m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		if (m.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		if (health > 0) {
			m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
			m.setHealth(m.getMaxHealth());
		}
		level().addFreshEntity(m);
		return m;
	}

	static void face(LivingEntity e, float yaw) {
		e.setYRot(yaw);
		e.yBodyRot = e.yHeadRot = yaw;
	}
}
