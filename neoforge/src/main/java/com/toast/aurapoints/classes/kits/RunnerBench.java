package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Dev only: steps, one after the other, with bots on a place of its own. For the tests of the Freerunner and the Loot Goblin. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class RunnerBench {
	private record Step(String what, int max, boolean must, BooleanSupplier done) {
	}

	private static final List<RunnerBench> RUNNING = new ArrayList<>();

	final MinecraftServer server;
	final ServerLevel level;
	/** The middle of the place, on the floor. */
	final Vec3 at;
	private final String name;
	private final Deque<Step> steps = new ArrayDeque<>();
	private final List<Mob> mobs = new ArrayList<>();
	private final List<String> bots = new ArrayList<>();
	/** Bots do not move by themselves: kept where they are, every tick, until released. */
	final Map<String, Vec3> pinned = new HashMap<>();
	private int waited, passed, failed;
	private final long began;

	RunnerBench(MinecraftServer server, String name, int x, int z) {
		this.server = server;
		this.name = name;
		level = server.overworld();
		began = server.getTickCount();
		at = new Vec3(x + 0.5, -60, z + 0.5);
		for (int cx = (x >> 4) - 3; cx <= (x >> 4) + 3; cx++) for (int cz = (z >> 4) - 3; cz <= (z >> 4) + 3; cz++) level.setChunkForced(cx, cz, true);
	}

	void go() {
		RUNNING.removeIf(b -> b.name.equals(name));
		RUNNING.add(this);
	}

	void then(Runnable r) {
		steps.add(new Step("step", 1, false, () -> {
			r.run();
			return true;
		}));
	}

	void wait(int ticks) {
		int[] n = {0};
		steps.add(new Step("wait", ticks + 5, false, () -> n[0]++ >= ticks));
	}

	/** Has to come true within so many ticks. */
	void soon(String what, int max, BooleanSupplier done) {
		steps.add(new Step(what, max, true, done));
	}

	void check(String what, BooleanSupplier ok) {
		steps.add(new Step(what, 0, true, ok));
	}

	private void say(String what, boolean ok) {
		if (ok) passed++;
		else failed++;
		ClassesAddon.LOG.info("[classtest] {} {}: {}", ok ? "PASS" : "FAIL", name, what);
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		for (RunnerBench b : List.copyOf(RUNNING)) b.tick();
	}

	private void tick() {
		pinned.forEach((n, to) -> {
			ServerPlayer p = server.getPlayerList().getPlayerByName(n);
			if (p != null) p.setPos(to);
		});
		// checks and plain steps go on in the same tick, waiting does not
		for (Step s; (s = steps.peek()) != null; ) {
			boolean ok;
			try {
				ok = s.done.getAsBoolean();
			} catch (RuntimeException e) {
				ClassesAddon.LOG.error("[classtest] {} threw in: {}", name, s.what, e);
				say(s.what + " (threw)", false);
				steps.remove();
				waited = 0;
				continue;
			}
			if (!ok && waited++ < s.max) return;
			if (s.must) say(s.what, ok);
			steps.remove();
			waited = 0;
			if (s.what.equals("wait")) return;
		}
		RUNNING.remove(this);
		mobs.forEach(m -> m.discard());
		for (String n : List.copyOf(bots)) quit(n);
		ClassesAddon.LOG.info("[classtest] === {}: {} passed, {} failed, {} s ===", name, passed, failed, (server.getTickCount() - began) / 20);
	}

	// ---- actors

	ServerPlayer player(String n) {
		return server.getPlayerList().getPlayerByName(n);
	}

	ServerPlayer join(String n) {
		if (player(n) == null) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "classdev bot " + n);
		ServerPlayer p = player(n);
		if (!bots.contains(n)) bots.add(n);
		p.setGameMode(GameType.SURVIVAL);
		p.getInventory().clearContent();
		p.removeAllEffects();
		p.setHealth(p.getMaxHealth());
		return p;
	}

	void quit(String n) {
		ServerPlayer p = player(n);
		if (p == null) return;
		if (p.getHealth() <= 0) p.setHealth(20);
		server.getPlayerList().remove(p);
	}

	/** Puts somebody at a place relative to the middle. */
	void put(ServerPlayer p, double x, double y, double z, float yaw) {
		Vec3 to = at.add(x, y, z);
		MovesApi.impl.reset(p);
		p.teleportTo(level, to.x, to.y, to.z, yaw, 0);
		turn(p, yaw);
		p.setOnGround(y <= 0);
		p.setDeltaMovement(Vec3.ZERO);
		p.invulnerableTime = 0;
		p.setHealth(p.getMaxHealth());
		p.getFoodData().setFoodLevel(20);
		level.getChunkSource().move(p);
	}

	static void turn(ServerPlayer p, float yaw) {
		p.setYRot(yaw);
		p.setYHeadRot(yaw);
		p.setYBodyRot(yaw);
	}

	<T extends Mob> T mob(EntityType<T> type, double x, double z, float yaw) {
		T m = type.create(level);
		m.setNoAi(true);
		m.setPersistenceRequired();
		m.setSilent(true);
		// or the sun hurts them and the test thinks it was us
		m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
		m.moveTo(at.x + x, at.y, at.z + z, yaw, 0);
		m.setYHeadRot(yaw);
		m.setYBodyRot(yaw);
		level.addFreshEntity(m);
		mobs.add(m);
		return m;
	}

	void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
		BlockPos o = BlockPos.containing(at);
		for (BlockPos p : BlockPos.betweenClosed(o.offset(x0, y0, z0), o.offset(x1, y1, z1))) level.setBlock(p, b.defaultBlockState(), 2);
	}

	/** This class at this level, no feat begun. The kit starts with the next tick. */
	static void set(ServerPlayer p, PlayerClass c, int lv) {
		Classes.setLevel(p, c, lv);
		Classes.pick(p, c);
	}

	static void send(ServerPlayer p, String action, CompoundTag t) {
		ClassKit k = Classes.kit(p);
		if (k != null) k.input(action, t);
	}

	static void send(ServerPlayer p, String action) {
		send(p, action, new CompoundTag());
	}
}
