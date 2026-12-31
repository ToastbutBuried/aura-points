package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev only: /classdev test freerunner. The server's half; how it feels and looks needs a real client. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class FreerunnerDev {
	private FreerunnerDev() {
	}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2)).then(Commands.literal("test").then(Commands.literal("freerunner").executes(c -> {
			test(c.getSource().getServer());
			return 1;
		}))));
	}

	private static RunnerBench b;
	private static Mob mob, other;
	private static float health;

	private static ServerPlayer me() {
		return b.player("Rox");
	}

	private static Freerunner kit() {
		return Classes.kit(me(), Freerunner.class);
	}

	private static int doing() {
		return kit() == null ? -1 : kit().doing();
	}

	private static int have() {
		return Classes.have(me(), PlayerClass.FREERUNNER);
	}

	private static void send(String a) {
		CompoundTag t = new CompoundTag();
		t.putFloat("z", 1);
		RunnerBench.send(me(), a, t);
	}

	/** Fresh class at this level at this place, after a run-up when asked. */
	private static void ready(int level, double x, double y, double z, boolean ran) {
		b.then(() -> {
			b.pinned.clear();
			b.join("Rox");
			me().setSprinting(false);
			b.put(me(), x, y, z, 0);
			if (y > 0) b.pinned.put("Rox", b.at.add(x, y, z));
			RunnerBench.set(me(), PlayerClass.FREERUNNER, level);
		});
		b.wait(3);
		b.then(() -> {
			if (ran) kit().perform("run");
		});
	}

	private static void clear() {
		b.then(() -> {
			if (mob != null) mob.discard();
			if (other != null) other.discard();
			mob = other = null;
		});
	}

	private static void test(MinecraftServer server) {
		b = new RunnerBench(server, "freerunner", 600, 600);
		b.then(() -> {
			b.fill(-8, -1, -8, 24, -1, 24, Blocks.STONE);
			b.fill(-8, 0, -8, 24, 14, 24, Blocks.AIR);
			b.fill(10, 0, 0, 10, 12, 8, Blocks.BRICKS);
			b.fill(-6, 1, 0, -4, 1, 6, Blocks.STONE);
			Allies.TEST_PARTY.clear();
		});
		b.wait(5);
		slide();
		kick();
		ledges();
		vaultRoll();
		wall();
		flow();
		feats();
		ends();
		clear();
		b.then(Allies.TEST_PARTY::clear);
		b.go();
	}

	private static void slide() {
		ready(1, 0, 0, 0, false);
		b.then(() -> send("slide"));
		b.check("no slide without a run-up", () -> doing() == 0);
		ready(1, 0, 0, 0, true);
		b.then(() -> {
			mob = b.mob(EntityType.ZOMBIE, 0, 1.3, 180);
			other = b.mob(EntityType.ZOMBIE, 0, 4.5, 180);
			send("slide");
		});
		b.check("slide starts and is low at once", () -> doing() == 1 && me().getPose() == Pose.SWIMMING);
		b.wait(3);
		b.check("slide trips the zombie in the way", () -> MovesApi.impl.staggered(mob) && mob.getHealth() < mob.getMaxHealth());
		b.check("slide leaves the zombie further off alone", () -> other.getHealth() == other.getMaxHealth());
		b.then(() -> send("end"));
		b.wait(2);
		b.check("stands again after the slide", () -> doing() == 0 && me().getForcedPose() == null && me().getPose() == Pose.STANDING);
		b.then(() -> send("slide"));
		b.check("no second slide without a rest", () -> doing() == 0);
		clear();
		ready(1, 0, 0, 0, true);
		b.then(() -> {
			send("slide");
			b.put(me(), -5, 0, 3, 0);
			me().setForcedPose(Pose.SWIMMING);
		});
		b.wait(2);
		b.then(() -> send("end"));
		b.wait(3);
		b.check("ends under a slab: stays low, does not suffocate", () -> doing() == 0 && me().getPose() != Pose.STANDING && me().getHealth() == me().getMaxHealth());
		ready(1, 0, 0, 0, true);
		b.then(() -> {
			b.fill(0, 0, 1, 0, 2, 1, Blocks.STONE);
			b.put(me(), 0, 0, 0.1, 0);
			mob = b.mob(EntityType.ZOMBIE, 0, 2.05, 180);
			send("slide");
		});
		b.wait(4);
		b.check("slide does not trip through a wall", () -> doing() == 1 && mob.getHealth() == mob.getMaxHealth());
		b.then(() -> b.fill(0, 0, 1, 0, 2, 1, Blocks.AIR));
		clear();
		ready(1, 0, 0, 0, true);
		b.then(() -> {
			ServerPlayer f = b.join("Fay");
			b.put(f, 0, 0, 1.2, 180);
			Allies.TEST_PARTY.add(f.getUUID());
			Allies.TEST_PARTY.add(me().getUUID());
			send("slide");
		});
		b.wait(4);
		b.check("slide leaves a friend alone", () -> doing() == 1 && !MovesApi.impl.staggered(b.player("Fay")) && b.player("Fay").getHealth() == 20);
		b.then(() -> {
			Allies.TEST_PARTY.clear();
			b.quit("Fay");
		});
		ready(1, 0, 0, 0, true);
		b.then(() -> send("slide"));
		b.soon("a slide the client never ends does end", 130, () -> doing() == 0);
	}

	private static void kick() {
		ready(1, 0, 0, 0, true);
		b.then(() -> {
			mob = b.mob(EntityType.ZOMBIE, 0, 1.9, 180);
			send("kick");
		});
		b.wait(4);
		b.check("no kick without a slide", () -> mob.getHealth() == mob.getMaxHealth());
		b.then(() -> {
			kit().perform("run");
			me().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			send("slide");
		});
		b.wait(4);
		b.then(() -> {
			health = mob.getHealth();
			send("kick");
		});
		b.wait(4);
		b.check("no kick with something in the hand", () -> mob.getHealth() == health);
		b.then(() -> {
			me().getInventory().clearContent();
			send("kick");
		});
		b.wait(5);
		b.check("slide kick hurts", () -> mob.getHealth() < health - 2);
		clear();
	}

	/** What the client asks before a vault: the bot hangs in the middle of a jump towards +z. */
	private static void ledge(String what, double x, double y, double z, double floor, double want) {
		b.check(what, () -> {
			me().setPos(b.at.add(x, y, z));
			double got = FreerunnerGround.ledge(me(), new net.minecraft.world.phys.Vec3(0, 0, 1), 0.5, b.at.y + floor) - b.at.y;
			return Double.isNaN(want) ? Double.isNaN(got) : Math.abs(got - want) < 0.1;
		});
	}

	private static void ledges() {
		ready(1, 0, 0, 0, false);
		b.then(() -> {
			for (int i = 1; i <= 4; i++) b.fill(14, 0, i, 14, i - 1, i == 4 ? 7 : i, Blocks.STONE);
			for (int h = 1; h <= 3; h++) b.fill(14 + 2 * h, 0, 3, 14 + 2 * h, h - 1, 3, Blocks.STONE);
		});
		ledge("a wall of 1 can be vaulted", 16, 0.4, 2.1, 0, 1);
		ledge("a wall of 2 as well", 18, 0.9, 2.1, 0, 2);
		ledge("a wall of 3 not", 20, 1, 2.1, 0, Double.NaN);
		ledge("nothing ahead, nothing to vault", 22, 0.4, 2.1, 0, Double.NaN);
		ledge("no vault on the first stair", 14, 0.4, 0.1, 0, Double.NaN);
		ledge("no vault on the last stair", 14, 3.4, 3.1, 3, Double.NaN);
		ledge("no vault two stairs at a time", 14, 2.3, 2.1, 1, Double.NaN);
	}

	private static void vaultRoll() {
		ready(1, 0, 0, 0, true);
		b.then(() -> send("vault"));
		b.check("no vault in the open", () -> kit().resource() == 0);
		ready(1, 9.1, 0, 3, true);
		b.then(() -> send("vault"));
		b.check("vault at an edge", () -> kit().resource() > 0);
		ready(1, 0, 0, 0, false);
		b.then(() -> {
			me().causeFallDamage(12, 1, b.level.damageSources().fall());
			health = 20 - me().getHealth();
			me().setHealth(20);
			me().invulnerableTime = 0;
			me().setOnGround(false);
			send("roll");
			me().causeFallDamage(12, 1, b.level.damageSources().fall());
		});
		b.check("roll takes most of a fall", () -> health >= 8 && 20 - me().getHealth() <= Math.ceil(health * AuraConfig.RUNNER_ROLL_KEEPS) + 0.01);
		b.then(() -> {
			me().setHealth(20);
			me().invulnerableTime = 0;
			me().setOnGround(false);
		});
		ready(1, 0, 6, 0, false);
		b.then(() -> send("roll"));
		b.wait(16);
		b.then(() -> {
			me().setHealth(20);
			me().invulnerableTime = 0;
			me().causeFallDamage(12, 1, b.level.damageSources().fall());
		});
		b.check("a roll pressed too early does not count", () -> 20 - me().getHealth() >= 8);
	}

	private static void wall() {
		ready(1, 9.1, 4, 2, true);
		b.then(() -> send("wall"));
		b.check("no wall run at level 1", () -> doing() == 0);
		ready(2, 9.1, 4, 2, true);
		b.then(() -> send("wall"));
		b.check("wall run at level 2", () -> doing() == 2);
		b.wait(3);
		b.then(() -> send("off"));
		b.check("jump off the wall", () -> doing() == 0 && kit().state().contains("last off"));
		ready(2, 0, 4, 2, true);
		b.then(() -> send("wall"));
		b.check("no wall run without a wall", () -> doing() == 0);
		b.then(() -> send("off"));
		b.check("no jump off a wall that is not there", () -> !kit().state().contains("last off"));
		ready(2, 9.1, 0, 2, true);
		b.then(() -> send("wall"));
		b.check("no wall run on the ground", () -> doing() == 0);
		ready(2, 9.1, 4, 2, true);
		b.then(() -> send("wall"));
		b.soon("a wall run ends by itself", 60, () -> doing() == 0);
	}

	private static void flow() {
		ready(3, 0, 0, 0, false);
		b.then(() -> kit().perform("flow"));
		b.then(() -> mob = b.mob(EntityType.ZOMBIE, 0, 1.5, 180));
		b.then(() -> me().hurt(b.level.damageSources().mobAttack(mob), 5));
		b.check("full Flow: the hit misses", () -> me().getHealth() == 20 && kit().resource() < 0.1);
		b.then(() -> {
			me().invulnerableTime = 0;
			me().hurt(b.level.damageSources().mobAttack(mob), 5);
		});
		b.check("the next one does not", () -> me().getHealth() < 20);
		ready(2, 0, 0, 0, false);
		b.then(() -> {
			kit().perform("flow");
			me().hurt(b.level.damageSources().mobAttack(mob), 5);
		});
		b.check("no dodge at level 2", () -> me().getHealth() < 20);
		ready(3, 0, 0, 0, false);
		b.then(() -> kit().perform("flow"));
		b.soon("Flow runs out while standing", 90, () -> kit().resource() == 0);
		clear();
	}

	private static void feats() {
		ready(1, 9.1, 0, 3, true);
		b.then(() -> {
			send("vault");
			send("slide");
		});
		b.check("two different moves are no chain", () -> have() == 0);
		b.then(() -> {
			me().setOnGround(false);
			send("end");
			send("roll");
			me().causeFallDamage(5, 1, b.level.damageSources().fall());
		});
		b.check("three different moves are one chain", () -> have() == 1);
		ready(2, 0, 0, 0, true);
		b.then(() -> {
			mob = b.mob(EntityType.COW, 0, 1.3, 180);
			send("slide");
		});
		b.wait(3);
		b.check("a cow counts for nothing", () -> doing() == 1 && have() == 0);
		clear();
		ready(2, 0, 0, 0, true);
		b.then(() -> {
			mob = b.mob(EntityType.ZOMBIE, 0, 1.3, 180);
			send("slide");
		});
		b.wait(3);
		b.check("a zombie hit out of a slide counts once", () -> have() == 1);
		ready(2, 0, 0, 0, false);
		b.then(() -> {
			mob.invulnerableTime = 0;
			mob.hurt(b.level.damageSources().playerAttack(me()), 1);
		});
		b.check("a plain hit does not", () -> have() == 0);
		clear();
	}

	private static void ends() {
		String[] what = {"class change", "logout", "other dimension", "death"};
		for (int i = 0; i < what.length; i++) {
			int n = i;
			ServerPlayer[] was = {null};
			ready(1, 0, 0, 0, true);
			b.then(() -> {
				was[0] = me();
				send("slide");
			});
			b.wait(2);
			b.check("sliding before: " + what[n], () -> doing() == 1);
			b.then(() -> {
				switch (n) {
					case 0 -> Classes.pick(me(), null);
					case 1 -> b.quit("Rox");
					case 2 -> me().teleportTo(b.server.getLevel(Level.NETHER), 0, 120, 0, 0, 0);
					default -> me().hurt(b.level.damageSources().genericKill(), 1000);
				}
			});
			b.wait(1);
			b.check("clean after: " + what[n], () -> was[0].getForcedPose() == null && (n == 2 ? doing() == 0 : b.player("Rox") == null || Classes.kit(was[0]) == null));
			b.then(() -> b.quit("Rox"));
			b.wait(2);
		}
	}
}
