package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.PlayerClass;
import com.toast.aurapoints.classes.client.ClientNet;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. What the server said about classes, and the way of every key to the own class. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
public final class ClientClasses {
	private ClientClasses() {
	}

	private static final Map<PlayerClass, ClientKit> KITS = new EnumMap<>(PlayerClass.class);
	/** Everybody around: entity id -> class (only while it counts). */
	private static final Map<Integer, PlayerClass> AROUND = new HashMap<>();

	/** The own class while it counts, else null. */
	@Nullable
	static PlayerClass mine;
	static int level, have, goal;
	static float bar = -1;
	static String feat = "";
	/** A staggered enemy is right in front: a click finishes it. */
	static boolean finish;
	/** Ticks since the feat line changed. */
	static int featAge = 1000;

	static {
		KITS.put(PlayerClass.BULWARK, new ClientBulwark());
		KITS.put(PlayerClass.FREERUNNER, new ClientFreerunner());
		KITS.put(PlayerClass.HUNTER, new ClientHunter());
		KITS.put(PlayerClass.COOK, new ClientCook());
		KITS.put(PlayerClass.GOBLIN, new ClientGoblin());
		KITS.put(PlayerClass.DUELIST, new ClientDuelist());
		Net.onClient("cls", t -> {
			PlayerClass c = PlayerClass.of(t.getInt("c"));
			if (c != mine) {
				if (mine != null) KITS.get(mine).clear();
				mine = c;
				featAge = 0;
			}
			level = t.getInt("lv");
			finish = t.getBoolean("fin");
			bar = t.contains("r") ? t.getFloat("r") : -1;
			if (!feat.equals(t.getString("feat")) || have != t.getInt("have")) featAge = 0;
			feat = t.getString("feat");
			have = t.getInt("have");
			goal = t.getInt("goal");
		});
		Net.onClient("clsof", t -> {
			PlayerClass c = PlayerClass.of(t.getInt("c"));
			if (c == null) AROUND.remove(t.getInt("id"));
			else AROUND.put(t.getInt("id"), c);
		});
	}

	@Nullable
	static PlayerClass of(int entity) {
		return AROUND.get(entity);
	}

	@Nullable
	static ClientKit kit() {
		LocalPlayer p = Minecraft.getInstance().player;
		return mine == null || p == null || !p.isAlive() || p.isSpectator() || !ClientNet.live() ? null : KITS.get(mine);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.isPaused()) return;
		featAge++;
		ClientKit k = kit();
		if (k != null) k.tick(mc.player);
	}

	/** Before the bare hands (LOWEST): what a class takes, they do not see. */
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
		ClientKit k = kit();
		if (k != null) k.click(Minecraft.getInstance().player, event);
	}

	@SubscribeEvent
	public static void onMove(MovementInputUpdateEvent event) {
		ClientKit k = kit();
		if (k != null && event.getEntity() == Minecraft.getInstance().player) k.movement(Minecraft.getInstance().player, event);
	}

	private static void clear() {
		KITS.values().forEach(ClientKit::clear);
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
		AROUND.clear();
		mine = null;
		finish = false;
		bar = -1;
		feat = "";
	}

	@SubscribeEvent
	public static void onJoin(ClientPlayerNetworkEvent.LoggingIn event) {
		ClientKit.send("hello");
	}

	@SubscribeEvent
	public static void onClone(ClientPlayerNetworkEvent.Clone event) {
		clear();
	}
}
