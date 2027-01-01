package com.toast.aurapoints.classes.client;

import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.network.PacketDistributor;

/** CLIENT ONLY. Sending to the server; does nothing on a server without the classes. */
public final class ClientNet {
	private ClientNet() {
	}

	/** Is the server we are on running the classes? */
	public static boolean live() {
		var c = Minecraft.getInstance().getConnection();
		return c != null && c.hasChannel(Net.ToServer.TYPE);
	}

	public static void send(String kind, CompoundTag data) {
		if (live()) PacketDistributor.sendToServer(new Net.ToServer(kind, data));
	}
}
