package com.toast.aurapoints.classes.kits;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.config.AuraConfig;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Dev servers only (system property aurapoints.devtest): players without a client (/classdev bot), and /classdev test addon: the switch itself. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class AddonDev {
	private AddonDev() {
	}

	private record Bot(ServerPlayer player, EmbeddedChannel wire) {
	}

	private static final List<Bot> BOTS = new ArrayList<>();

	private record Step(int after, Runnable run) {
	}

	private static final ArrayDeque<Step> STEPS = new ArrayDeque<>();
	private static int left, good, bad;
	private static ServerPlayer a, b;
	private static Mob pig;

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2))
				.then(Commands.literal("bot").then(Commands.argument("name", StringArgumentType.word()).executes(c -> {
					join(c.getSource().getServer(), StringArgumentType.getString(c, "name"));
					return 1;
				})))
				.then(Commands.literal("test").then(Commands.literal("addon").executes(c -> {
					if (STEPS.isEmpty()) begin(c.getSource().getServer());
					return 1;
				}))));
	}

	private static ServerPlayer join(MinecraftServer server, String name) {
		ServerPlayer there = server.getPlayerList().getPlayerByName(name);
		if (there != null) return there;
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("classbot:" + name).getBytes(StandardCharsets.UTF_8)), name);
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		ServerPlayer p = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
		Connection c = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel wire = new EmbeddedChannel(c);
		NetworkRegistry.configureMockConnection(c);
		server.getPlayerList().placeNewPlayer(c, p, cookie);
		BOTS.add(new Bot(p, wire));
		return p;
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		for (Bot x : new ArrayList<>(BOTS)) {
			x.wire.releaseOutbound();
			ServerPlayer p = x.player;
			if (p.server.getPlayerList().getPlayer(p.getUUID()) == null) {
				BOTS.remove(x);
				continue;
			}
			p.hasChangedDimension(); // what a client says once it has loaded the new world
			if (p.isRemoved()) continue;
			p.doTick();
			// a client would fall by itself
			if (p.isPassenger() || p.isSpectator()) continue;
			p.setOnGround(!p.level().noCollision(p, p.getBoundingBox().move(0, -0.05, 0)));
			if (!p.onGround()) p.move(MoverType.SELF, new Vec3(0, -0.4, 0));
		}
		if (STEPS.isEmpty() || --left > 0) return;
		try {
			STEPS.poll().run.run();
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
		ClassesAddon.LOG.info("[classtest] {} addon: {}", ok ? "PASS" : "FAIL", what);
	}

	/** The grab key, with the pig right in front. */
	private static void grab() {
		pig.moveTo(a.getX(), a.getY(), a.getZ() + 1.2, 0, 0);
		a.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
		CompoundTag t = new CompoundTag();
		t.putString("a", "grab");
		com.toast.aurapoints.classes.core.Net.asIf(a, "mv", t);
	}

	private static boolean command(String name) {
		var node = a.server.getCommands().getDispatcher().getRoot().getChild(name);
		return node != null && node.canUse(a.createCommandSourceStack());
	}

	private static void begin(MinecraftServer server) {
		good = bad = 0;
		boolean on = AuraConfig.CLASSES_ENABLED, hands = AuraConfig.CLASSES_BARE_HANDS;
		AuraConfig.CLASSES_ENABLED = AuraConfig.CLASSES_BARE_HANDS = true;
		a = join(server, "Ada");
		b = join(server, "Ben");
		Vec3 at = a.position();
		then(20, () -> {
			for (ServerPlayer p : List.of(a, b)) {
				p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
				p.getInventory().clearContent();
				p.setHealth(20);
			}
			a.teleportTo(at.x, at.y, at.z);
			b.teleportTo(at.x + 2, at.y, at.z);
			Classes.setLevel(a, PlayerClass.GOBLIN, 2);
			Classes.pick(a, PlayerClass.GOBLIN);
			pig = EntityType.PIG.create(server.overworld());
			pig.moveTo(at.x, at.y, at.z + 1.2, 0, 0);
			server.overworld().addFreshEntity(pig);
			a.setYRot(0);
			a.setXRot(30);
		});
		then(20, () -> {
			check("on: the class runs", Classes.kit(a, Goblin.class) != null);
			check("on: /class and /hands are there", command("class") && command("hands"));
			check("on: the bare hands work", MovesApi.impl.able(a));
			CompoundTag r = GoblinPockets.record(server, b.getUUID());
			check("on: everybody has a trinket", r != null);
			if (r != null) {
				r.putString("at", GoblinPockets.WITH);
				r.putString("who", a.getUUID().toString());
			}
			grab();
		});
		then(15, () -> {
			check("on: carries the pig", MovesApi.impl.carried(a) == pig);
			AuraConfig.CLASSES_ENABLED = false;
		});
		then(5, () -> {
			check("off: no class", Classes.kit(a) == null);
			check("off: the pig is down", MovesApi.impl.carried(a) == null && !pig.isPassenger() && pig.isAlive());
			check("off: /class and /hands are gone", !command("class") && !command("hands"));
			CompoundTag r = GoblinPockets.record(server, b.getUUID());
			check("off: the stolen trinket went home", r != null && r.getString("at").equals(GoblinPockets.OWN));
			var speed = a.getAttribute(Attributes.MOVEMENT_SPEED);
			check("off: walks at the normal speed", speed != null && Math.abs(speed.getValue() - speed.getBaseValue()) < 1.0E-6);
			grab();
		});
		then(15, () -> {
			check("off: grabbing does nothing", MovesApi.impl.carried(a) == null);
			AuraConfig.CLASSES_ENABLED = true;
			AuraConfig.CLASSES_BARE_HANDS = false;
		});
		then(15, () -> {
			check("on again: the class and its level are back", Classes.kit(a, Goblin.class) != null && Classes.level(a) == 2);
			check("only the classes: /class is there, /hands is not", command("class") && !command("hands"));
			grab();
		});
		then(15, () -> {
			check("only the classes: no grabbing", MovesApi.impl.carried(a) == null);
			pig.discard();
			Classes.pick(a, null);
			server.getPlayerList().remove(a);
			server.getPlayerList().remove(b);
			AuraConfig.CLASSES_ENABLED = on;
			AuraConfig.CLASSES_BARE_HANDS = hands;
			ClassesAddon.LOG.info("[classtest] DONE addon: {} passed, {} failed", good, bad);
		});
		left = STEPS.peek().after;
	}
}
