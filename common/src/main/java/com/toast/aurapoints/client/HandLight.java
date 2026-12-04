package com.toast.aurapoints.client;

import com.toast.aurapoints.item.ApprenticeStaffItem;
import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;

/**
 * CLIENT ONLY. The staff's light under shaders (5.74.1, ticket #21). With a shader pack on, Iris asks the held staff for
 * its light ({@link ApprenticeStaffItem#getLightEmission}) and the pack lights the surroundings smoothly from the hand.
 * The server's moving light block would still flash on top of that with every step, so this tells the server (once per
 * change, while a staff is held) to leave the block out for this player. Iris is read by reflection: no dependency.
 * 5.74.4 (ticket #23): packs with coloured lights (Photon) only light items on their own emitter list (item.properties,
 * ids 10032+), so the staff is added to Iris' item map at runtime ({@link #inject}); if that fails the server's block stays.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class HandLight {

	private HandLight() {
	}

	/** What the server was last told, and for which player object (a new one = new connection, respawn or dimension). */
	private static Integer sent = null;
	private static Player sentFor = null;
	private static int tick = 0;

	private static boolean irisLooked = false;
	private static Object iris = null;
	private static Method inUse = null;

	/** Emitter id of the pack's "strong white light" (Photon / Complementary: item.10032 = sea_lantern nether_star). */
	/** The pack id for the staff in hand now: its colour setting snapped to the pack's list, its brightness picks the strength. */
	private static int emitterId() {
		Player p = Minecraft.getInstance().player;
		boolean healer = p != null && (isHealer(p.getMainHandItem()) || (!(p.getMainHandItem().getItem() instanceof ApprenticeStaffItem) && isHealer(p.getOffhandItem())));
		return StaffLightColors.idFor(com.toast.aurapoints.config.AuraClientConfig.staffRgb(healer),
				com.toast.aurapoints.config.AuraClientConfig.SHADER_STAFF_BRIGHTNESS.get());
	}

	private static boolean isHealer(net.minecraft.world.item.ItemStack st) {
		if (!(st.getItem() instanceof ApprenticeStaffItem)) return false;
		var cmd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return cmd != null && cmd.value() == com.toast.aurapoints.ability.Mage.staffLook(com.toast.aurapoints.ability.Branch.HEALER);
	}

	private static int injectedId = 0;
	private static Object injectedInto = null;
	private static boolean injectOk = false;
	private static boolean warned = false;
	/** The hook threw (an Iris version it doesn't fit): logged once, not tried again this session (it ran every 10 ticks). */
	private static boolean hookBroken = false;

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (++tick % 10 != 0) return;
		Minecraft mc = Minecraft.getInstance();
		Player p = mc.player;
		if (p == null || mc.getConnection() == null) {
			sent = null;
			sentFor = null;
			return;
		}
		if (com.toast.aurapoints.config.AuraClientConfig.SHADER_HAND_LIGHT.get() && shadersOn()) inject();
		// only while a staff is held: the item only exists on servers that run the mod, so the channel is there
		if (!(p.getMainHandItem().getItem() instanceof ApprenticeStaffItem) && !(p.getOffhandItem().getItem() instanceof ApprenticeStaffItem)) return;
		boolean shaders = com.toast.aurapoints.config.AuraClientConfig.SHADER_HAND_LIGHT.get() && shadersOn() && injectOk;
		if (shadersOn() && !warned) {
			warned = true;
			com.mojang.logging.LogUtils.getLogger().info("[aurapoints] shaders on; staff hand-light hook: {}", injectOk ? "ok" : "failed");
			p.displayClientMessage(net.minecraft.network.chat.Component.translatable("aurapoints.shaders.warning", injectOk ? "OK" : "failed, normal light used")
					.withStyle(net.minecraft.ChatFormatting.YELLOW)
					.append(net.minecraft.network.chat.Component.literal(" [staff light settings]").withStyle(st -> st
							.withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
							.withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/stafflight")))), false);
		}
		int level = com.toast.aurapoints.config.AuraClientConfig.STAFF_BLOCK_LIGHT.get();
		int key = (shaders ? 1 : 0) + (level + 1) * 2;
		if (sentFor == p && sent != null && sent == key) return;
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.HAND_LIGHT, level, shaders ? 1 : 0));
		sent = key;
		sentFor = p;
	}

	/** Iris is installed and a shader pack is running right now. */
	public static boolean shadersOn() {
		if (!irisLooked) {
			irisLooked = true;
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				iris = api.getMethod("getInstance").invoke(null);
				inUse = api.getMethod("isShaderPackInUse");
			} catch (Throwable t) {
				iris = null;
			}
		}
		if (iris == null) return false;
		try {
			return (Boolean) inUse.invoke(iris);
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * Puts the staff into the running shader pack's item map (Iris IdMap, a plain Object2IntMap) under the pack's white
	 * emitter id, once per loaded pack. Everything by reflection; any failure leaves {@code injectOk} false and the
	 * server keeps its light block for this player.
	 */
	@SuppressWarnings("unchecked")
	private static void inject() {
		if (hookBroken) return;
		try {
			Class<?> irisCls = Class.forName("net.irisshaders.iris.Iris");
			java.util.Optional<?> pack = (java.util.Optional<?>) irisCls.getMethod("getCurrentPack").invoke(null);
			if (pack.isEmpty()) {
				injectOk = false;
				return;
			}
			Object idMap = pack.get().getClass().getMethod("getIdMap").invoke(pack.get());
			if (idMap == injectedInto && injectedId == emitterId()) return;
			injectedInto = idMap;
			injectedId = emitterId(); // one try per loaded pack, a failure below is not retried every second
			Object items = idMap.getClass().getMethod("getItemIdMap").invoke(idMap);
			items = unwrap(items);
			if (!(items instanceof java.util.Map<?, ?>)) {
				injectOk = false;
				return;
			}
			Object key = Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId")
					.getConstructor(String.class, String.class).newInstance("aurapoints", "apprentice_wand");
			java.util.Map<Object, Object> map = (java.util.Map<Object, Object>) items;
			map.put(key, emitterId());
			injectOk = true;
			com.mojang.logging.LogUtils.getLogger().info("[aurapoints] staff added to the shader pack's item list (id {})", emitterId());
		} catch (Throwable t) {
			injectOk = false;
			hookBroken = true;
			com.mojang.logging.LogUtils.getLogger().warn("[aurapoints] staff hand-light hook failed (not retried this session)", t);
		}
	}

	/** Iris hands out its item map wrapped as unmodifiable (fastutil Unmodifiable*): reach the map underneath. */
	private static Object unwrap(Object o) throws ReflectiveOperationException {
		for (int i = 0; i < 4 && o != null && o.getClass().getSimpleName().startsWith("Unmodifiable"); i++) {
			java.lang.reflect.Field f = null;
			for (Class<?> c = o.getClass(); c != null && f == null; c = c.getSuperclass()) {
				for (String n : new String[]{"function", "map"}) {
					try {
						f = c.getDeclaredField(n);
						break;
					} catch (NoSuchFieldException ignored) {
					}
				}
			}
			if (f == null) break;
			f.setAccessible(true);
			o = f.get(o);
		}
		return o;
	}
}
