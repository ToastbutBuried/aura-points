package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityAttachments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a carried body sits on its carrier, on both sides. A body rides the carrier (that is what makes it smooth), at the
 * top of the head by default; under a low ceiling it is held in front of the chest instead.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class Seat {
	private Seat() {
	}

	/** How much lower than the top of the carrier's head the feet of the carried body are, under a low ceiling. */
	public static final float LOW = 0.95f;

	/** Entity id -> how much lower. One map per side: in singleplayer both live in one game. */
	private static final Map<Integer, Float> SERVER = new ConcurrentHashMap<>(), CLIENT = new ConcurrentHashMap<>();

	public static void set(Entity e, boolean low) {
		set(e, low ? LOW : 0);
	}

	/** {@code down}: blocks below the usual seat, negative = above it. */
	public static void set(Entity e, float down) {
		Map<Integer, Float> map = e.level().isClientSide ? CLIENT : SERVER;
		Float was = down == 0 ? map.remove(e.getId()) : map.put(e.getId(), down);
		if ((was == null ? 0 : was) != down) e.refreshDimensions();
	}

	public static void clearClient() {
		CLIENT.clear();
	}

	@SubscribeEvent
	public static void onSize(EntityEvent.Size event) {
		if (SERVER.isEmpty() && CLIENT.isEmpty()) return;
		Entity e = event.getEntity();
		if (e.level() == null) return;
		Float low = (e.level().isClientSide ? CLIENT : SERVER).get(e.getId());
		if (low != null) event.setNewSize(event.getNewSize().withAttachments(EntityAttachments.builder().attach(EntityAttachment.VEHICLE, 0, low, 0)));
	}
}
