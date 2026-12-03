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
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class HandLight {

	private HandLight() {
	}

	/** What the server was last told, and for which player object (a new one = new connection, respawn or dimension). */
	private static Boolean sent = null;
	private static Player sentFor = null;
	private static int tick = 0;

	private static boolean irisLooked = false;
	private static Object iris = null;
	private static Method inUse = null;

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
		// only while a staff is held: the item only exists on servers that run the mod, so the channel is there
		if (!(p.getMainHandItem().getItem() instanceof ApprenticeStaffItem) && !(p.getOffhandItem().getItem() instanceof ApprenticeStaffItem)) return;
		boolean shaders = com.toast.aurapoints.config.AuraClientConfig.SHADER_HAND_LIGHT.get() && shadersOn();
		if (sentFor == p && sent != null && sent == shaders) return;
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.HAND_LIGHT, 0, shaders ? 1 : 0));
		sent = shaders;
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
}
