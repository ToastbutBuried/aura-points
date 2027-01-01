package com.toast.aurapoints.neoforge;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.client.kits.OwnHand;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.impl.IAnimatedPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.function.BooleanSupplier;

/**
 * CLIENT ONLY. Punchy draws its own arms and item in first person, before the game's hands. Whenever one of our moves draws them itself
 * (a class move, or a cast with Player Animator's arms), Punchy steps aside, as if it were switched off for that moment; else you see everything
 * twice. Since 3.1 Punchy has a door for that (PunchyApi.disable; the player can close it in its Compatibility tab); before, the same answer is
 * given to its own question "am I on?" (mixin PunchyConfigMixin). No compile dependency: found by name.
 */
@EventBusSubscriber(modid = AuraPoints.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PunchyCompat {
	private PunchyCompat() {
	}

	/** An old Punchy without the door. */
	private static boolean byMixin;

	@SubscribeEvent
	public static void setup(FMLClientSetupEvent event) {
		if (!ModList.get().isLoaded("punchy")) return;
		event.enqueueWork(() -> {
			try {
				Class.forName("punchy.api.PunchyApi").getMethod("disable", String.class, BooleanSupplier.class).invoke(null, AuraPoints.MOD_ID, (BooleanSupplier) PunchyCompat::ours);
				AuraPoints.LOGGER.info("Punchy steps aside for our moves (its API)");
			} catch (ClassNotFoundException | NoSuchMethodException old) {
				byMixin = true;
				AuraPoints.LOGGER.info("Punchy steps aside for our moves (no API in this version)");
			} catch (ReflectiveOperationException | LinkageError e) {
				AuraPoints.LOGGER.warn("Punchy's API did not take us, hands may be drawn twice", e);
			}
		});
	}

	/** For the mixin: answer "off" now? */
	public static boolean off() {
		return byMixin && ours();
	}

	/** Are the hands in first person drawn by us right now? */
	private static boolean ours() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != p) return false;
		return OwnHand.draws(p) || p instanceof IAnimatedPlayer a && a.playerAnimator_getAnimation().getFirstPersonMode() == FirstPersonMode.THIRD_PERSON_MODEL;
	}
}
