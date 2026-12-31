package com.toast.aurapoints.classes.moves;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;

/** /heistdev moves ...: only on dev servers (system property aurapoints.devtest). */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class MovesDev {
	private MovesDev() {
	}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		var who = Commands.argument("player", EntityArgument.player());
		event.getDispatcher().register(Commands.literal("heistdev").requires(s -> s.hasPermission(2)).then(Commands.literal("moves")
				.then(Commands.literal("do").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("input", StringArgumentType.greedyString()).executes(c -> {
					ServerPlayer p = EntityArgument.getPlayer(c, "player");
					MovesApi.impl.perform(p, StringArgumentType.getString(c, "input"));
					return state(c.getSource(), p);
				}))))
				.then(Commands.literal("state").then(who.executes(c -> state(c.getSource(), EntityArgument.getPlayer(c, "player")))))
				.then(Commands.literal("down").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("n", IntegerArgumentType.integer(0, 1)).executes(c -> {
					MovesApi.impl.setDowned(EntityArgument.getPlayer(c, "player"), IntegerArgumentType.getInteger(c, "n") == 1);
					return 1;
				}))))
				.then(Commands.literal("give").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
					ServerPlayer p = EntityArgument.getPlayer(c, "player");
					for (var t : MovesApi.Technique.values()) MovesApi.give(p, t, true);
					Moves.me(p);
					return 1;
				})))
				.then(Commands.literal("stagger").then(Commands.argument("target", EntityArgument.entities()).then(Commands.argument("ticks", IntegerArgumentType.integer(1)).executes(c -> {
					for (Entity e : EntityArgument.getEntities(c, "target")) if (e instanceof LivingEntity l) MovesApi.impl.stagger(l, IntegerArgumentType.getInteger(c, "ticks"));
					return 1;
				}))))
				// a load of any weight in front of somebody, and hands that count as empty: what the heist brings, without a heist
				.then(Commands.literal("load").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("percent", IntegerArgumentType.integer(0, 300)).executes(c -> {
					ServerPlayer p = EntityArgument.getPlayer(c, "player");
					Crate.make(p, p.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(1.6)), IntegerArgumentType.getInteger(c, "percent") / 100f);
					return 1;
				}))))
				.then(Commands.literal("bare").then(Commands.argument("on", IntegerArgumentType.integer(0, 1)).executes(c -> {
					Crate.hook();
					Crate.bare = IntegerArgumentType.getInteger(c, "on") == 1;
					return 1;
				})))
				.then(Commands.literal("client").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("what", StringArgumentType.word()).then(Commands.argument("n", IntegerArgumentType.integer())
						.executes(c -> client(EntityArgument.getPlayer(c, "player"), StringArgumentType.getString(c, "what"), "", IntegerArgumentType.getInteger(c, "n")))
						.then(Commands.argument("arg", StringArgumentType.greedyString()).executes(c -> client(EntityArgument.getPlayer(c, "player"), StringArgumentType.getString(c, "what"),
								StringArgumentType.getString(c, "arg"), IntegerArgumentType.getInteger(c, "n")))))))))
		);
	}

	private static int client(ServerPlayer p, String what, String arg, int n) {
		CompoundTag t = new CompoundTag();
		t.putString("k", what);
		t.putString("a", arg);
		t.putInt("n", n);
		Net.send(p, "dev", t);
		return 1;
	}

	private static int state(CommandSourceStack src, ServerPlayer p) {
		Fighter f = Fighter.of(p);
		Entity c = MovesApi.impl.carried(p);
		src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "%s at %.2f %.2f %.2f: last %s, guard %s, down %s, carries %s, held %s, vehicle %s, pose %s, hp %.1f, betaidea %s",
				p.getScoreboardName(), p.getX(), p.getY(), p.getZ(), f.last, f.guard, f.downed, c == null ? "nothing" : c.getName().getString(), Carry.held(p),
				p.getVehicle() == null ? "none" : p.getVehicle().getName().getString(), p.getPose(), p.getHealth(), Net.has(p))), false);
		return 1;
	}

	/** A test load: a display of a barrel. */
	private record Crate(Entity body, float weight) implements com.toast.aurapoints.classes.core.Load {
		static final java.util.List<com.toast.aurapoints.classes.core.Load> ALL = new java.util.ArrayList<>();
		static boolean hooked, bare;

		static void hook() {
			if (hooked) return;
			hooked = true;
			MovesApi.HOOKS.add(new MovesApi.Hooks() {
				@Override
				public java.util.List<com.toast.aurapoints.classes.core.Load> loads(ServerPlayer p) {
					return ALL;
				}

				@Override
				public boolean emptyHands(ServerPlayer p) {
					return bare;
				}
			});
		}

		static void make(ServerPlayer p, net.minecraft.world.phys.Vec3 at, float weight) {
			hook();
			for (var l : ALL) l.body().discard();
			ALL.clear();
			CompoundTag t = new CompoundTag();
			t.putString("id", "minecraft:block_display");
			t.put("block_state", net.minecraft.nbt.NbtUtils.writeBlockState(net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()));
			Entity e = net.minecraft.world.entity.EntityType.loadEntityRecursive(t, p.level(), it -> {
				it.moveTo(at.x, at.y, at.z, 0, 0);
				return it;
			});
			e.addTag("aurapoints.hands.dev");
			p.level().addFreshEntity(e);
			ALL.add(new Crate(e, weight));
		}

		private void say(String what, net.minecraft.world.phys.Vec3 at) {
			ClassesAddon.LOG.info("[heisttest] load {} {} at {} {} {}", weight, what, String.format(Locale.ROOT, "%.2f", at.x), String.format(Locale.ROOT, "%.2f", at.y), String.format(Locale.ROOT, "%.2f", at.z));
		}

		@Override
		public void onGrab(ServerPlayer p) {
			say("grabbed", p.position());
		}

		@Override
		public void onPut(ServerPlayer p, net.minecraft.world.phys.Vec3 at, boolean gentle) {
			say(gentle ? "put" : "dropped", at);
		}

		@Override
		public void onLand(ServerPlayer thrower, net.minecraft.world.phys.Vec3 at, LivingEntity hit, ServerPlayer catcher, double speed) {
			say(catcher != null ? "caught" : hit != null ? "hit " + hit.getName().getString() : "landed", at);
		}
	}
}
