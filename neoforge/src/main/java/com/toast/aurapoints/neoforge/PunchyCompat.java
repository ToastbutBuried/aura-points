package com.toast.aurapoints.neoforge;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.client.kits.OwnHand;
import com.toast.aurapoints.client.GravityMove;
import com.toast.aurapoints.client.GravityReentry;
import com.toast.aurapoints.client.SkateView;
import com.toast.aurapoints.client.SpiritView;
import com.toast.aurapoints.client.WhiteFire;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.impl.IAnimatedPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/**
 * CLIENT ONLY. Punchy draws its own arms and item in first person, before the game's hands. Whenever one of our moves draws them itself
 * (a class move, or a cast with Player Animator's arms), Punchy steps aside, as if it were switched off for that moment; else you see everything
 * twice. Since 3.1 Punchy has a door for that (PunchyApi.disable; the player can close it in its Compatibility tab); before, the same answer is
 * given to its own question "am I on?" (mixin PunchyConfigMixin). No compile dependency: found by name.
 * Punchy stands still while it is off and would come back with the item you held before: {@link #tick} tells it to look again.
 */
@EventBusSubscriber(modid = AuraPoints.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PunchyCompat {
	private PunchyCompat() {
	}

	/** An old Punchy without the door. */
	private static boolean byMixin;
	/** HandEquipStateMachine.requestRenderedSync(): "take the item in the hand as it is now" (2.8e and 3.3 have it). */
	private static Method lookAgain;
	/** We drew the hands when this tick began: Punchy stays off until its next tick, which looks at the item before it draws again. */
	private static boolean held;

	@SubscribeEvent
	public static void setup(FMLClientSetupEvent event) {
		if (!ModList.get().isLoaded("punchy")) return;
		event.enqueueWork(() -> {
			try {
				lookAgain = Class.forName("punchy.client.state.HandEquipStateMachine").getMethod("requestRenderedSync");
			} catch (ReflectiveOperationException | LinkageError e) {
				AuraPoints.LOGGER.warn("Punchy may show the old item for a moment after our moves", e);
			}
			NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> tick());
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

	private static void tick() {
		held = drawing();
		if (!held || lookAgain == null) return;
		try {
			lookAgain.invoke(null);
		} catch (ReflectiveOperationException e) {
			AuraPoints.LOGGER.warn("Punchy may show the old item for a moment after our moves", e);
			lookAgain = null;
		}
	}

	/** For the mixin: answer "off" now? */
	public static boolean off() {
		return byMixin && ours();
	}

	private static boolean ours() {
		return held || drawing();
	}

	/** Are the hands in first person drawn, hidden or shown empty by us right now? (hidden and empty: mixin/ItemInHandRendererMixin) */
	private static boolean drawing() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !mc.options.getCameraType().isFirstPerson()) return false;
		if (SpiritView.noHands() || GravityReentry.noHands() || GravityMove.noHands()) return true;
		if (mc.getCameraEntity() != p) return false;
		if (SpiritView.bareHands() || WhiteFire.isLight(p) || SkateView.ownArms()) return true;
		return OwnHand.draws(p) || p instanceof IAnimatedPlayer a && a.playerAnimator_getAnimation().getFirstPersonMode() == FirstPersonMode.THIRD_PERSON_MODEL;
	}
}
