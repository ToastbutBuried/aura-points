package com.toast.aurapoints.classes;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * The classes addon (NeoForge only): six classes (/class) and the bare hands (/hands), next to the auras. Everything of it is
 * in this package, every number in {@code aurapoints-classes.json}; {@link AuraConfig#CLASSES_ENABLED} is the one switch.
 * Off = as if it was not there: no commands, no moves, nothing sent. It can be flipped while the server runs (/aura reload,
 * the Balance Tome): whatever is going on then ends cleanly, and what players have reached stays saved.
 *
 * <p>It registers nothing in a synced registry and its two packets are optional, so an older client can still join.
 * The test mod betaidea (The Heist) uses the bare hands through {@link MovesApi}, from its 0.4.0 on; older ones bring their
 * own copy of all this, so next to one of those the addon stays off.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class ClassesAddon {
	public static final String ID = AuraPoints.MOD_ID;
	/** The heist's mod id and the namespace of its dimension. */
	private static final String HEIST = "betaidea";
	public static final Logger LOG = AuraPoints.LOGGER;

	private ClassesAddon() {
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, "classes_" + path);
	}

	private static Boolean heistMod, oldHeist;

	private static boolean heistMod() {
		if (heistMod == null) {
			var mod = ModList.get().getModContainerById(HEIST);
			heistMod = mod.isPresent();
			oldHeist = mod.isPresent() && mod.get().getModInfo().getVersion().compareTo(new org.apache.maven.artifact.versioning.DefaultArtifactVersion("0.4.0")) < 0;
			if (oldHeist) LOG.warn("[classes] betaidea {} has its own copy of the classes: the addon stays off. Update betaidea to 0.4.0 or remove it.", mod.get().getModInfo().getVersion());
		}
		return heistMod;
	}

	/** The addon counts at all. */
	public static boolean on() {
		return AuraConfig.CLASSES_ENABLED && !(heistMod() && oldHeist);
	}

	/** The bare hands work everywhere (in the heist they always do). */
	public static boolean hands() {
		return on() && AuraConfig.CLASSES_BARE_HANDS;
	}

	/** Somebody could need the moves: the addon is on, or the heist is there. */
	public static boolean awake() {
		return on() || heistMod() && !oldHeist;
	}

	/** The bare hands work somewhere: everywhere, or at least in the heist. */
	public static boolean handsAnywhere() {
		return hands() || heistMod() && !oldHeist;
	}

	public static boolean heist(Entity e) {
		return e.level().dimension().location().getNamespace().equals(HEIST);
	}

	// ---- the switch, flipped while the server runs

	private static int was = -1;

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onTick(ServerTickEvent.Pre event) {
		int now = (on() ? 1 : 0) + (hands() ? 2 : 0);
		if (now == was) return;
		boolean first = was < 0;
		was = now;
		if (first) return;
		MinecraftServer server = event.getServer();
		for (ServerPlayer p : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
			// whoever is in the heist right now keeps their moves; the classes end by themselves (Classes.counts)
			if (!heist(p)) MovesApi.impl.reset(p);
			server.getCommands().sendCommands(p);
		}
		LOG.info("[classes] the addon is {} now, bare hands {}", on() ? "on" : "off", hands() ? "on" : "off");
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		was = -1;
	}

	@EventBusSubscriber(modid = ClassesAddon.ID, bus = EventBusSubscriber.Bus.MOD)
	static final class Setup {
		private Setup() {
		}

		@SubscribeEvent
		static void packets(RegisterPayloadHandlersEvent event) {
			Net.register(event);
		}
	}
}
