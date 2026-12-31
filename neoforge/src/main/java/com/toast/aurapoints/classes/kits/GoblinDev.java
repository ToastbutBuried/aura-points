package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev only: /classdev test goblin. Gob steals, Vic is stolen from, Tim is the second goblin. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class GoblinDev {
	private GoblinDev() {
	}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2)).then(Commands.literal("test").then(Commands.literal("goblin").executes(c -> {
			test(c.getSource().getServer());
			return 1;
		}))));
	}

	private static RunnerBench b;
	private static Mob mob;
	private static java.util.UUID vicId;
	private static double seen;
	private static String kind;

	private static ServerPlayer gob() {
		return b.player("Gob");
	}

	private static ServerPlayer vic() {
		return b.player("Vic");
	}

	private static Goblin kit(String n) {
		return Classes.kit(b.player(n), Goblin.class);
	}

	private static CompoundTag rec() {
		return GoblinPockets.record(b.server, vicId);
	}

	private static boolean own() {
		return rec().getString("at").equals(GoblinPockets.OWN);
	}

	private static boolean with(String n) {
		return rec().getString("at").equals(GoblinPockets.WITH) && rec().getString("who").equals(b.player(n).getUUID().toString());
	}

	private static boolean stashed() {
		return rec().getString("at").equals(GoblinPockets.STASH);
	}

	private static boolean busy(String n) {
		return !kit(n).state().startsWith("hand at -");
	}

	private static void pick(String n, LivingEntity e) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		RunnerBench.send(b.player(n), "pick", t);
	}

	/** Everything home, nobody on guard, Gob (this level) sneaking behind Vic, who looks away. */
	private static void ready(int level) {
		b.then(() -> {
			Goblin.forgetAll();
			b.join("Gob");
			b.join("Vic");
			vicId = vic().getUUID();
			b.put(gob(), 0, 0, -1.6, 0);
			b.put(vic(), 0, 0, 0, 0);
			RunnerBench.set(gob(), PlayerClass.GOBLIN, level);
			gob().setShiftKeyDown(true);
			vic().setShiftKeyDown(false);
		});
		b.wait(12);
		b.then(() -> GoblinPockets.home(b.server, vicId, ""));
	}

	private static void steal() {
		b.then(() -> pick("Gob", vic()));
		b.wait(AuraConfig.GOBLIN_PICK_TICKS + 8);
	}

	private static void test(MinecraftServer server) {
		b = new RunnerBench(server, "goblin", 900, 600);
		b.then(() -> {
			b.fill(-8, -1, -8, 40, -1, 8, Blocks.STONE);
			b.fill(-8, 0, -8, 40, 4, 8, Blocks.AIR);
		});
		b.wait(5);
		theft();
		refused();
		caught();
		slap();
		others();
		stash();
		mobs();
		ends();
		pockets();
		b.go();
	}

	private static void theft() {
		ready(1);
		b.then(() -> {
			vic().getInventory().add(new ItemStack(Items.DIAMOND, 3));
			pick("Gob", vic());
		});
		b.wait(AuraConfig.GOBLIN_RUSTLE_TICKS - 3);
		b.check("no rustle in the first moment", () -> busy("Gob") && kit("Gob").state().contains("rustled false"));
		b.wait(4);
		b.check("then the pocket rustles, and nothing is stolen yet", () -> kit("Gob").state().contains("rustled true") && own());
		b.wait(9);
		b.check("half a second later there is still time to turn round", GoblinDev::own);
		b.soon("then the trinket is stolen", 14, () -> with("Gob"));
		b.check("no real item moved", () -> gob().getInventory().isEmpty() && vic().getInventory().countItem(Items.DIAMOND) == 3);
		b.check("a theft counts for the feat", () -> Classes.have(gob(), PlayerClass.GOBLIN) == 1);
		b.then(() -> GoblinPockets.home(b.server, vicId, ""));
		steal();
		b.check("the same victim is on guard for a while", GoblinDev::own);
	}

	private static void no(String what, Runnable before) {
		ready(1);
		b.then(before);
		b.then(() -> pick("Gob", vic()));
		b.check("no picking " + what, () -> !busy("Gob") && own());
	}

	private static void refused() {
		no("from the front", () -> RunnerBench.turn(vic(), 180));
		no("standing up", () -> gob().setShiftKeyDown(false));
		no("with something in the hand", () -> gob().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK)));
		no("from too far", () -> b.put(gob(), 0, 0, -4.5, 0));
		no("through a wall", () -> {
			b.put(gob(), 0, 0, -2.2, 0);
			b.fill(-1, 0, -1, 1, 2, -1, Blocks.STONE);
		});
		b.then(() -> b.fill(-1, 0, -1, 1, 2, -1, Blocks.AIR));
		no("from a spectator", () -> vic().setGameMode(net.minecraft.world.level.GameType.SPECTATOR));
		no("while the own pockets are closed", () -> com.toast.aurapoints.classes.core.Store.of(gob()).putBoolean("pocketsOff", true));
		b.then(() -> com.toast.aurapoints.classes.core.Store.of(gob()).remove("pocketsOff"));
		ready(1);
		b.then(() -> pick("Gob", vic()));
		b.wait(8);
		b.then(() -> b.put(gob(), 0, 0, -5, 0));
		b.wait(2);
		b.check("walking away takes the hand out", () -> !busy("Gob") && own());
	}

	private static void caught() {
		ready(1);
		b.then(() -> pick("Gob", vic()));
		b.wait(6);
		b.then(() -> RunnerBench.turn(vic(), 180));
		b.wait(2);
		b.check("a look before the rustle only stops it", () -> !busy("Gob") && own() && !MovesApi.impl.staggered(gob()));
		ready(1);
		b.then(() -> pick("Gob", vic()));
		b.soon("rustle", 30, () -> kit("Gob").state().contains("rustled true"));
		b.then(() -> RunnerBench.turn(vic(), 180));
		b.wait(2);
		b.check("turning round after it: caught, the thief stumbles", () -> !busy("Gob") && own() && MovesApi.impl.staggered(gob()));
		ready(3);
		b.then(() -> pick("Gob", vic()));
		b.soon("rustle at level 3", 34, () -> kit("Gob").state().contains("rustled true"));
		b.then(() -> {
			seen = gob().getAttributeValue(Attributes.MOVEMENT_SPEED);
			RunnerBench.turn(vic(), 180);
		});
		b.wait(2);
		b.check("caught at level 3: smoke and speed, no stumble", () -> !busy("Gob") && own() && !MovesApi.impl.staggered(gob()) && gob().getAttributeValue(Attributes.MOVEMENT_SPEED) > seen * 1.2);
		b.wait(AuraConfig.GOBLIN_SMOKE_TICKS + 2);
		b.check("the speed goes away again", () -> Math.abs(gob().getAttributeValue(Attributes.MOVEMENT_SPEED) - seen) < 1.0E-6);
		ready(1);
		b.then(() -> {
			mob = b.mob(EntityType.ZOMBIE, 5, 5, 0);
			seen = gob().getVisibilityPercent(mob);
			Classes.setLevel(gob(), PlayerClass.GOBLIN, 2);
		});
		b.check("Quieter Steps: mobs see less of a sneaking goblin", () -> gob().getVisibilityPercent(mob) < seen * 0.6);
		b.then(() -> mob.discard());
	}

	private static void slap() {
		ready(1);
		steal();
		b.then(() -> {
			ServerPlayer t = b.join("Tim");
			b.put(t, 1, 0, -1.6, 90);
			t.attack(gob());
		});
		b.check("somebody else's slap frees nothing", () -> with("Gob"));
		b.then(() -> {
			gob().setHealth(20);
			gob().invulnerableTime = 0;
			vic().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			vic().attack(gob());
		});
		b.check("the owner's slap does, and hurts nobody", () -> own() && gob().getHealth() == 20);
	}

	private static void others() {
		ready(1);
		b.then(() -> {
			ServerPlayer t = b.join("Tim");
			b.put(t, 0.8, 0, -1.4, 0);
			RunnerBench.set(t, PlayerClass.GOBLIN, 1);
			t.setShiftKeyDown(true);
		});
		b.wait(3);
		b.then(() -> {
			pick("Gob", vic());
			pick("Tim", vic());
		});
		b.wait(AuraConfig.GOBLIN_PICK_TICKS + 6);
		b.check("two thieves, one trinket: exactly one has it", () -> with("Gob") != with("Tim") && (GoblinPockets.carried(gob()) == null) != (GoblinPockets.carried(b.player("Tim")) == null));
		b.then(() -> {
			Goblin.forgetAll();
			GoblinPockets.home(b.server, vicId, "");
			GoblinPockets.take(gob(), vicId);
			b.put(gob(), 0, 0, 0, 0);
			b.put(vic(), 6, 0, 0, 0);
			b.put(b.player("Tim"), 0, 0, -1.6, 0);
			b.player("Tim").setShiftKeyDown(true);
			pick("Tim", gob());
		});
		b.wait(AuraConfig.GOBLIN_PICK_TICKS + 6);
		b.check("a thief can be stolen from", () -> with("Tim") && GoblinPockets.carried(gob()) == null);
		b.then(() -> b.quit("Vic"));
		b.wait(15);
		b.check("the owner goes offline: the thief keeps it, one record", () -> with("Tim"));
		b.then(() -> b.quit("Tim"));
		b.wait(2);
		b.check("the thief goes offline too: it is home", GoblinDev::own);
	}

	private static void stash() {
		ready(1);
		b.then(() -> {
			GoblinPockets.addPoints(b.server, gob().getUUID(), -100000);
			CompoundTag old = GoblinPockets.stash(b.server, gob().getUUID());
			if (old != null) old.putLong("moved", -1000000);
			b.put(gob(), 5, 0, -1.6, 0);
		});
		b.then(() -> {
			// as somebody who never had one
			GoblinPockets.forgetStash(b.server, gob().getUUID());
			b.put(gob(), 0, 0, -1.6, 0);
			gob().setShiftKeyDown(true);
		});
		steal();
		b.check("no first stash right where it was stolen", () -> with("Gob") && GoblinPockets.setStash(gob()) != null);
		b.then(() -> b.put(gob(), 32, 0, -1.6, 0));
		b.check("but further off, with the loot in the hand", () -> GoblinPockets.setStash(gob()) == null);
		b.wait(8);
		b.check("and it goes in", GoblinDev::stashed);
		b.then(() -> {
			Goblin.forgetAll();
			GoblinPockets.home(b.server, vicId, "");
			GoblinPockets.addPoints(b.server, gob().getUUID(), -100000);
			GoblinPockets.stash(b.server, gob().getUUID()).putLong("moved", -1000000);
			b.put(gob(), 5, 0, -1.6, 0);
		});
		b.check("a stash can be put down", () -> GoblinPockets.setStash(gob()) == null);
		b.check("and not moved again at once", () -> GoblinPockets.setStash(gob()) != null);
		b.then(() -> {
			b.put(gob(), 0, 0, -1.6, 0);
			gob().setShiftKeyDown(true);
		});
		steal();
		b.then(() -> b.put(gob(), 5, 0, -1.6, 0));
		b.wait(8);
		b.check("a stash too close to the theft takes nothing", () -> with("Gob"));
		b.then(() -> {
			CompoundTag st = GoblinPockets.stash(b.server, gob().getUUID());
			st.putDouble("x", b.at.x + 32);
			b.put(gob(), 32, 0, -1.6, 0);
		});
		b.wait(8);
		b.check("one far enough does, for points", () -> stashed() && GoblinPockets.points(b.server, gob().getUUID()) == AuraConfig.GOBLIN_POINTS_PLAYER);
		b.then(() -> {
			b.put(vic(), 32, 0, -1, 0);
			vic().setShiftKeyDown(false);
		});
		b.wait(AuraConfig.GOBLIN_TAKE_BACK_TICKS + 5);
		b.check("standing at the stash is not enough for the owner", GoblinDev::stashed);
		b.then(() -> vic().setShiftKeyDown(true));
		b.wait(AuraConfig.GOBLIN_TAKE_BACK_TICKS + 5);
		b.check("sneaking there takes it back, points too", () -> own() && GoblinPockets.points(b.server, gob().getUUID()) == 0);
		b.then(() -> {
			vic().setShiftKeyDown(false);
			kind = rec().getString("kind");
			GoblinPockets.take(gob(), vicId);
			GoblinPockets.store(gob(), vicId);
			b.quit("Gob");
			b.quit("Vic");
		});
		b.wait(5);
		b.check("both offline: it stays in the stash", GoblinDev::stashed);
		b.then(() -> rec().putLong("until", 0));
		b.wait(3);
		b.check("after a while the owner has a new one, even offline", () -> own() && !rec().getString("kind").equals(kind));
	}

	private static void mobs() {
		ready(1);
		b.then(() -> {
			b.put(vic(), 8, 0, 6, 0);
			mob = b.mob(EntityType.ZOMBIE, 0, 0, 0);
			pick("Gob", mob);
		});
		b.wait(AuraConfig.GOBLIN_PICK_TICKS + 8);
		b.check("a zombie has something in its pocket", () -> kit("Gob").silly() >= 0 && Classes.have(gob(), PlayerClass.GOBLIN) == 1);
		b.then(() -> {
			kit("Gob").empty();
			pick("Gob", mob);
		});
		b.check("only once", () -> !busy("Gob"));
		b.then(() -> {
			mob.discard();
			mob = b.mob(EntityType.COW, 0, 0, 0);
			pick("Gob", mob);
		});
		b.check("a cow has no pockets", () -> !busy("Gob"));
		b.then(() -> {
			mob.discard();
			mob = b.mob(EntityType.ZOMBIE, 0, 0, 0);
			mob.addTag(MovesApi.TAG_UNBEATABLE);
			pick("Gob", mob);
		});
		b.check("a boss neither", () -> !busy("Gob"));
		b.then(() -> mob.discard());
	}

	private static void ends() {
		String[] what = {"death", "logout", "class change", "other dimension"};
		for (int i = 0; i < what.length; i++) {
			int n = i;
			ready(1);
			b.then(() -> GoblinPockets.take(gob(), vicId));
			b.wait(2);
			b.check("carried before: " + what[n], () -> with("Gob"));
			b.then(() -> {
				switch (n) {
					case 0 -> gob().hurt(b.level.damageSources().genericKill(), 1000);
					case 1 -> b.quit("Gob");
					case 2 -> Classes.pick(gob(), null);
					default -> gob().teleportTo(b.server.getLevel(Level.NETHER), 0, 120, 0, 0, 0);
				}
			});
			b.wait(2);
			b.check("home after: " + what[n], GoblinDev::own);
			b.then(() -> b.quit("Gob"));
			b.wait(1);
		}
		for (String dim : new String[]{"aurapoints:arena", "aurapoints:rift", "betaidea:heist"}) {
			ready(1);
			b.then(() -> {
				ServerLevel l = b.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim)));
				vic().teleportTo(l, 0, 200, 0, 0, 0);
				gob().teleportTo(l, 0, 200, -1.6, 0, 0);
			});
			b.wait(2);
			b.check("nothing to steal in " + dim, () -> vic().level().dimension().location().toString().equals(dim) && GoblinPockets.inPocket(vic()) == null && kit("Gob") == null);
			b.then(() -> {
				b.quit("Gob");
				b.quit("Vic");
			});
			b.wait(1);
		}
	}

	private static void pockets() {
		ready(1);
		b.then(() -> {
			GoblinPockets.take(gob(), vicId);
			GoblinPockets.pockets(vic(), false);
		});
		b.check("pockets off: what was stolen comes home", GoblinDev::own);
		b.then(() -> {
			Goblin.forgetAll();
			pick("Gob", vic());
		});
		b.check("and nothing can be stolen", () -> !busy("Gob") && GoblinPockets.inPocket(vic()) == null);
		b.then(() -> GoblinPockets.pockets(vic(), true));
		b.check("on again: open, but no stealing for a while", () -> !GoblinPockets.closed(vic()) && GoblinPockets.opening(vic()) > 50);
		b.then(() -> {
			GoblinPockets.take(gob(), vicId);
			GoblinPockets.pockets(gob(), false);
		});
		b.check("a goblin closing the pockets gives back what they carry", GoblinDev::own);
		b.then(() -> com.toast.aurapoints.classes.core.Store.of(gob()).remove("pocketsOff"));
	}
}
