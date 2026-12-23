package com.toast.aurapoints.network;

import com.mojang.blaze3d.systems.RenderSystem;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.client.ClientCooldowns;
import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.client.HudLayout;
import com.toast.aurapoints.client.HudParticles;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientPlayerNetworkEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderPlayerEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The cooldown panel (left of the hotbar by default; anchor, offset, size, opacity and
 * color in the client config, or dragged around with /aurahud): one slot per active ability you own,
 * framed in the aura's color, with the aura's own little effects running along the frame.
 *  - cooling down: a dark shade that sweeps away clockwise, a bright edge leading it, the time left;
 *  - ready: a softly pulsing border; the moment it comes off cooldown the slot pops, flashes white and
 *    a ring bursts out of it (the chime comes from ClientCooldowns, which also times all of this);
 *  - pressed: the slot punches in; pressed too early: it shakes and flashes red.
 * The panel slides in when you join or your aura changes. The keybind is shown small in each corner.
 *
 * Also the charge bar (Fire Bending and friends) and the cooldown pips around the crosshair.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ClientAuraHud {

	private ClientAuraHud() {
	}

	private static final int SLOT = 22;
	private static final int GAP = 3;
	private static final int PAD = 4;
	private static final long FLASH_MILLIS = 450;
	private static final long POP_MILLIS = 320;
	private static final long PUNCH_MILLIS = 180;
	private static final long DENY_MILLIS = 320;
	private static final long SLIDE_MILLIS = 450;

	/** The Ultimate's slot: framed in gold. */
	private static final int ULTIMATE_RGB = 0xFFC83D;

	/** Flight-set slots get a sky-blue frame while gliding. */
	private static final int FLIGHT_RGB = 0x9FE3FF;

	/** The frame effects (panel coordinates) and the charge bar's sparks (screen coordinates). */
	private static final HudParticles FRAME_FX = new HudParticles();
	private static final HudParticles BAR_FX = new HudParticles();
	/** The ready moment each slot's ring burst was already spawned for. */
	private static final Map<Ability, Long> RING_DONE = new EnumMap<>(Ability.class);
	/** The panel slides in when the aura changes. */
	private static AuraType slidAura = null;
	private static long slideSince = 0;

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.HOTBAR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "ability_cooldowns"), ClientAuraHud::render);
		event.registerAbove(VanillaGuiLayers.HOTBAR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "fire_bending_charge"), ClientAuraHud::renderFireCharge);
		event.registerAbove(VanillaGuiLayers.HOTBAR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "mana_bar"), ClientAuraHud::renderManaBar);
		event.registerAbove(VanillaGuiLayers.HOTBAR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "iron_shards"), com.toast.aurapoints.client.IronHud::render);
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "skater_wind"), com.toast.aurapoints.client.SkateView::renderWind);
		event.registerAbove(VanillaGuiLayers.CROSSHAIR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "skater_speed"), com.toast.aurapoints.client.SpeedHud::render);
		event.registerAbove(VanillaGuiLayers.HOTBAR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "white_heat"), com.toast.aurapoints.client.HeatHud::render);
		event.registerAbove(VanillaGuiLayers.CROSSHAIR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "bubble_stability"), ClientAuraHud::renderBubbleStability);
		event.registerAbove(VanillaGuiLayers.CROSSHAIR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "crosshair_pips"), ClientAuraHud::renderPips);
		event.registerAbove(VanillaGuiLayers.CROSSHAIR,
				ResourceLocation.fromNamespaceAndPath("aurapoints", "charge_ring"), CleanExtras::renderCross);
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		ClientAuraState.resetAll();
		com.toast.aurapoints.client.AirChargeSmoothing.clear();
		ClientCooldowns.clear();
		FRAME_FX.clear();
		BAR_FX.clear();
		RING_DONE.clear();
		CleanHud.clear();
		com.toast.aurapoints.client.MasteryFeel.clear();
		com.toast.aurapoints.client.DeathRecapCard.clear();
		ClientStorms.clear();
		slidAura = null;
	}

	/**
	 * Shadow cloak: a cloaked player who is invisible isn't drawn at all - no armor,
	 * held items, arrows or name tag. You still see yourself unless /aura selfhide is on.
	 */
	@SubscribeEvent
	public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
		var target = event.getEntity();
		if (target == Minecraft.getInstance().player) {
			// Yourself (F5): only with /aura selfhide on.
			if (ClientAuraState.selfHide && ClientAuraState.aura == AuraType.SHADOW && target.isInvisible()) event.setCanceled(true);
			return;
		}
		if (!ClientAuraState.isCloaked(target.getId())) return;
		// Only while really invisible, so the cloak can't outlast the effect. The server alone turns it off:
		// its packet can arrive a tick before the invisible flag, so this side must not clear it.
		if (target.isInvisible()) event.setCanceled(true);
	}

	public static List<Ability> shownAbilities(AuraType aura) {
		List<Ability> out = new ArrayList<>();
		for (Ability a : aura.abilities(aura == ClientAuraState.aura ? ClientAuraState.branch : null)) {
			// Ice Shell is a passive, but it has a rebuild timer worth showing
			// only what a key casts (Ice Shell: its rebuild timer). Arcane Bolt went from a key to the staff's right-click in 5.63.0,
			// so a player who bought it before still "owns" it: it must not take a slot
			if (!a.active && a != Ability.ICE_SHELL) continue;
			if (ICON_ORDER.contains(a) && !ClientAuraState.isDisabled(a) && (ClientAuraState.isOwned(a) || a == Ability.ICE_SHELL)) out.add(a);
		}
		// an awakened aura's Ultimate (the server lists it with the owned abilities)
		Ability ult = com.toast.aurapoints.ability.Ultimates.of(aura, aura == ClientAuraState.aura ? ClientAuraState.branch : null);
		if (ult != null && ClientAuraState.isOwned(ult) && !ClientAuraState.isDisabled(ult)) out.add(ult);
		return out;
	}

	/** The ability of the handheld weapon in your hand, if it is your aura's (it gets its own panel right of the hotbar). */
	private static Ability heldAbility(Minecraft mc, AuraType aura) {
		if (!com.toast.aurapoints.AuraCommand.isWorthy(mc.player)) return null;
		Ability held = com.toast.aurapoints.ability.Handhelds.held(mc.player);
		return held != null && com.toast.aurapoints.ability.Handhelds.auraOf(held) == aura && !ClientAuraState.isDisabled(held) ? held : null;
	}

	private static boolean calm() {
		return AuraClientConfig.calm();
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		AuraType aura = ClientAuraState.aura;
		if (aura == null || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			if (aura == null) slidAura = null;
			return;
		}
		long now = System.currentTimeMillis();
		int rgb = HudColors.of(aura);
		if (aura != slidAura) {
			slidAura = aura;
			slideSince = now;
			FRAME_FX.clear();
		}
		float slide = calm() ? 1f : Mth.clamp((now - slideSince) / (float) SLIDE_MILLIS, 0f, 1f);
		float alpha = (float) (double) AuraClientConfig.HUD_OPACITY.get() * Math.min(1f, slide * 1.6f) * idleFade(mc, aura, now);
		if (alpha <= 0.01f) return;
		boolean fromTop = AuraClientConfig.HUD_ANCHOR.get().name().startsWith("TOP");
		// ease out with a little overshoot, from just off the nearest edge
		float back = 1f - easeOutBack(slide);
		float slideY = back * 36f * (fromTop ? -1 : 1);

		RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
		try {
			int mainRight = -1, mainTop = 0;
			boolean splitShown = false;
			List<Ability> abilities = shownAbilities(aura);
			if (!abilities.isEmpty()) {
				// Gliding with an elytra: Dash and Double Jump show their flight set and its cooldowns.
				boolean flying = mc.player.isFallFlying() && abilities.stream().anyMatch(ClientAuraState::hasFlightVersion);
				String label = "✦ " + aura.displayName + (flying ? " · Flight" : "")
						+ (ClientAuraState.mana >= 0 ? " · Lv " + ClientAuraState.manaLevel : "") + " ✦";
				boolean split = AuraClientConfig.HUD_SPLIT.get() && AuraClientConfig.HUD_ANCHOR.get() == AuraClientConfig.Anchor.HOTBAR && abilities.size() > 1;
				List<Ability> leftSlots = split ? abilities.subList(0, (abilities.size() + 1) / 2) : abilities;
				int w = width(mc, label, leftSlots.size()), h = height();
				int[] at = HudLayout.panel(mc, g.guiWidth(), g.guiHeight(), w, h);
				panel(g, mc, aura, label, leftSlots, flying, rgb, at[0], at[1] + slideY, w, now, alpha, true);
				mainRight = at[0] + Math.round(w * HudLayout.scale());
				mainTop = at[1];
				if (split) {
					// the other half right of the hotbar (past the offhand slot or the attack indicator), at the same height
					List<Ability> rightSlots = abilities.subList(leftSlots.size(), abilities.size());
					int rw = width(mc, "", rightSlots.size());
					boolean offhandLeft = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
					int rx = g.guiWidth() / 2 + 91 + 6;
					if (!offhandLeft) rx += 29;
					else if (mc.options.attackIndicator().get() == net.minecraft.client.AttackIndicatorStatus.HOTBAR) rx += 24;
					int[] rat = HudLayout.clampPanel(g.guiWidth(), g.guiHeight(), rw, h, rx - AuraClientConfig.HUD_OFFSET_X.get(), at[1]);
					splitShown = true;
					panel(g, mc, aura, "", rightSlots, flying, rgb, rat[0], rat[1] + slideY, rw, now, alpha, false);
					mainRight = rat[0] + Math.round(rw * HudLayout.scale());
					mainTop = rat[1];
				}
			}

			// the handheld weapon: its own panel right of the hotbar (past the offhand slot or the attack indicator),
			// or right beside the main panel when that one was moved
			Ability held = heldAbility(mc, aura);
			if (held != null) {
				String label = "⚔ " + mc.player.getMainHandItem().getHoverName().getString();
				int w = width(mc, label, 1), h = height();
				int x, y;
				if (!splitShown && AuraClientConfig.HUD_ANCHOR.get() == AuraClientConfig.Anchor.HOTBAR && AuraClientConfig.HUD_OFFSET_X.get() == 0
						&& AuraClientConfig.HUD_OFFSET_Y.get() == 0) {
					boolean offhandLeft = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
					x = g.guiWidth() / 2 + 91 + 6;
					if (!offhandLeft) x += 29;
					else if (mc.options.attackIndicator().get() == net.minecraft.client.AttackIndicatorStatus.HOTBAR) x += 24;
					y = g.guiHeight() - 1 - Math.round(h * HudLayout.scale());
				} else if (mainRight >= 0) {
					x = mainRight + 6;
					y = mainTop;
				} else {
					int[] at = HudLayout.panel(mc, g.guiWidth(), g.guiHeight(), w, h);
					x = at[0];
					y = at[1];
				}
				int[] at = HudLayout.clampPanel(g.guiWidth(), g.guiHeight(), w, h, x, y);
				panel(g, mc, aura, label, List.of(held), false, rgb, at[0], at[1] + slideY, w, now, alpha, false);
			}
			if (AuraClientConfig.clean()) {
				CleanHud.flare(g, now);
				CleanExtras.link(g, now);
			}
		} finally {
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		}
	}

	/** When something last went on on the panel (a cooldown, a charge, mana short, a key held), for fadeWhenIdle. */
	private static long lastBusy = 0;

	/**
	 * 1 while anything happens, then after fadeWhenIdle seconds of nothing the panel fades out over 0.6 s; it is back
	 * at once when a key goes down or anything starts. Always 1 with the option at 0 and while /aurahud is open.
	 */
	private static float idleFade(Minecraft mc, AuraType aura, long now) {
		int secs = AuraClientConfig.HUD_FADE_IDLE.get();
		if (secs <= 0 || mc.screen instanceof com.toast.aurapoints.client.HudEditorScreen || busy(aura, now)) {
			lastBusy = now;
			return 1f;
		}
		return Mth.clamp(1f - (now - lastBusy - secs * 1000L) / 600f, 0f, 1f);
	}

	private static boolean busy(AuraType aura, long now) {
		if (ClientAuraState.fireBending) return true;
		if (ClientAuraState.mana >= 0 && !ClientAuraState.manaInfinite && ClientAuraState.mana < ClientAuraState.manaMax) return true;
		for (int i = 0; i < AuraType.KEY_SLOTS; i++) if (ClientKeyHandler.KEYS[i].isDown()) return true;
		for (Ability a : shownAbilities(aura)) {
			long[] cd = ClientAuraState.cooldown(a, null);
			if (cd != null && now < cd[1]) return true;
			long[] fl = ClientAuraState.cooldown(a, com.toast.aurapoints.ability.AuraAbilities.Slot.FLIGHT);
			if (fl != null && now < fl[1]) return true;
		}
		return false;
	}

	private static float easeOutBack(float t) {
		float c1 = 1.70158f, c3 = c1 + 1;
		float u = t - 1;
		return 1 + c3 * u * u * u + c1 * u * u;
	}

	public static int width(Minecraft mc, String label, int slots) {
		if (AuraClientConfig.clean()) return CleanHud.width(slots);
		int slotsWidth = slots * SLOT + (slots - 1) * GAP;
		int labelWidth = AuraClientConfig.HUD_LABEL.get() ? (int) Math.ceil(mc.font.width(label) * 0.75f) + 12 : 0;
		return Math.max(PAD * 2 + slotsWidth, labelWidth);
	}

	public static int height() {
		return PAD * 2 + SLOT;
	}

	/**
	 * One panel of ability slots, its body's top-left at ({@code x}, {@code y}) on screen, {@code w} wide
	 * before scaling. Drawn in its own coordinates, scaled about that corner.
	 */
	private static void panel(GuiGraphics g, Minecraft mc, AuraType aura, String label, List<Ability> abilities, boolean flying, int rgb,
							  float x, float y, int width, long now, float alpha, boolean frameFx) {
		if (AuraClientConfig.clean()) {
			CleanHud.panel(g, mc, aura, abilities, flying, rgb, x, y, width, now, frameFx, slideSince, HudLayout.scale());
			return;
		}
		Font font = mc.font;
		float s = HudLayout.scale();
		int slotsWidth = abilities.size() * SLOT + (abilities.size() - 1) * GAP;
		int slotsLeftOffset = (width - slotsWidth) / 2;
		int height = height();

		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(s, s, 1);
		drawFrame(g, 0, 0, width, height, rgb);

		// the aura's effects along the frame (main panel only, so a handheld's panel stays plain)
		if (frameFx && AuraClientConfig.HUD_EFFECTS.get() && !calm()) {
			float rate = aura == AuraType.FIRE ? 9f : aura == AuraType.THUNDER ? 4f : aura == AuraType.WIND ? 3f : 5f;
			FRAME_FX.frame(aura, 0, 0, width, height, rgb, rate, now);
		}
		if (frameFx) FRAME_FX.draw(g, now, alpha);

		// Label above, in the aura color with a shine running through it now and then, slightly smaller than normal text.
		if (AuraClientConfig.HUD_LABEL.get()) {
			g.pose().pushPose();
			g.pose().translate(width / 2.0f, -8, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			shimmerText(g, font, label, -font.width(label) / 2, 0, rgb, now);
			g.pose().popPose();
		}

		for (int i = 0; i < abilities.size(); i++) {
			Ability ability = abilities.get(i);
			int sx = slotsLeftOffset + i * (SLOT + GAP);
			int sy = PAD;
			boolean flight = flying && ClientAuraState.hasFlightVersion(ability);
			int slotRgb = flight ? FLIGHT_RGB : com.toast.aurapoints.ability.Ultimates.auraOf(ability) != null ? ULTIMATE_RGB : rgb;
			drawSlot(g, mc, font, aura, ability, flight, sx, sy, slotRgb, now, frameFx);
			if (frameFx) com.toast.aurapoints.client.MasteryFeel.slotFlash(g, sx, sy, SLOT, i, now);
		}
		if (frameFx && ClientAuraState.mana >= 0) drawManaXp(g, PAD, PAD + SLOT + 1, width - PAD * 2);
		// Mastery progress (5.74): under the mana line when there is one
		if (frameFx) com.toast.aurapoints.client.MasteryFeel.drawLine(g, slotsLeftOffset, PAD + SLOT + (ClientAuraState.mana >= 0 ? 3 : 1), slotsWidth, rgb, now);
		g.pose().popPose();
	}

	/** The progress to the next mana level: a thin pale line in the panel's padding under the slots. */
	private static void drawManaXp(GuiGraphics g, int x, int y, int w) {
		g.fill(x, y, x + w, y + 1, 0x60101030);
		int xp = Math.round(w * ClientAuraState.manaXp);
		if (xp > 0) g.fill(x, y, x + xp, y + 1, 0xC0D9D2FF);
	}

	/** The mana shown, easing toward the real value so spends and refills slide. */
	private static float shownMana = -1;

	/**
	 * The Mage's mana bar (client config manaBar: LEFT/RIGHT edge standing up, HOTBAR lying above the hearts, OFF):
	 * a blue fill with a bright edge, and how much mana exactly ("42" over "/60" on the sides, "42 / 60" on the hotbar).
	 * Flashes red when a spell was too dear.
	 */
	private static void renderManaBar(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		AuraClientConfig.ManaBarPlace place = AuraClientConfig.MANA_BAR.get();
		if (ClientAuraState.mana < 0 || place == AuraClientConfig.ManaBarPlace.OFF || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			shownMana = -1;
			return;
		}
		if (AuraClientConfig.clean()) {
			shownMana = -1;
			CleanMana.render(g, mc, place);
			return;
		}
		float target = ClientAuraState.mana;
		shownMana = shownMana < 0 || calm() ? target : shownMana + (target - shownMana) * 0.3f;
		int max = Math.max(1, ClientAuraState.manaMax);
		float frac = Mth.clamp(shownMana / max, 0f, 1f);
		long now = System.currentTimeMillis();
		Long denied = ClientCooldowns.lastDenied();
		float deny = denied == null || now - denied > DENY_MILLIS ? 0f : 1f - (now - denied) / (float) DENY_MILLIS;
		Font font = mc.font;
		float s = (float) (double) AuraClientConfig.MANA_SCALE.get();
		String have = ClientAuraState.manaInfinite ? "∞" : String.valueOf((int) Math.floor(target)), of = ClientAuraState.manaInfinite ? "free" : "/" + max;
		boolean upright = place != AuraClientConfig.ManaBarPlace.HOTBAR;
		int[] size = HudLayout.manaSize();
		int bw = size[0], bh = size[1];
		float[] at = HudLayout.mana(g.guiWidth(), g.guiHeight());
		float x = at[0], y = at[1];
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(s, s, 1);
		// frame and well
		int edge = deny > 0 ? HudColors.argb(0.6f + 0.4f * deny, HudColors.denied()) : 0xFF3A3A60;
		g.fill(-1, -1, bw + 1, bh + 1, edge);
		g.fill(0, 0, bw, bh, 0xE0101028);
		CleanMana.strainEdge(g, upright, bw, bh, now, calm());
		if (upright) {
			int fill = Math.round(bh * frac);
			if (fill > 0) g.fillGradient(0, bh - fill, bw, bh, 0xFF6FE7FF, 0xFF4A5CFF);
			if (fill > 0 && fill < bh && !calm()) {
				double pulse = 0.6 + 0.4 * Math.sin(now / 140.0);
				g.fill(0, bh - fill, bw, bh - fill + 1, ((int) (pulse * 255) << 24) | 0xFFFFFF);
			}
			// tick marks every quarter
			for (int k = 1; k < 4; k++) g.fill(0, bh * k / 4, 1, bh * k / 4 + 1, 0x80FFFFFF);
			// the numbers: the mana above, the pool below, centred on the bar
			g.pose().pushPose();
			g.pose().translate(bw / 2f, -10, 0);
			g.drawString(font, have, -font.width(have) / 2, 0, 0xFFB8F2FF, true);
			g.pose().popPose();
			g.pose().pushPose();
			g.pose().translate(bw / 2f, bh + 3, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, of, -font.width(of) / 2, 0, 0xFF9AA0C8, true);
			g.pose().popPose();
		} else {
			int fill = Math.round(bw * frac);
			if (fill > 0) g.fillGradient(0, 0, fill, bh, 0xFF6FE7FF, 0xFF4A5CFF);
			if (fill > 0 && fill < bw && !calm()) {
				double pulse = 0.6 + 0.4 * Math.sin(now / 140.0);
				g.fill(fill - 1, 0, fill, bh, ((int) (pulse * 255) << 24) | 0xFFFFFF);
			}
			String text = ClientAuraState.manaInfinite ? "∞ mana" : have + " / " + max;
			g.pose().pushPose();
			g.pose().translate(bw / 2f, -8, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, text, -font.width(text) / 2, 0, 0xFFB8F2FF, true);
			g.pose().popPose();
		}
		g.pose().popPose();
	}

	/** The panel body: dark gradient, aura-colored frame, a bright accent line and little corner gems. */
	public static void drawFrame(GuiGraphics g, int left, int top, int width, int height, int rgb) {
		int right = left + width, bottom = top + height;
		g.fillGradient(left, top, right, bottom, HudColors.panelTop(), HudColors.panelBottom());
		g.renderOutline(left, top, width, height, 0xB0000000 | rgb);
		g.fill(left + 2, top + 1, right - 2, top + 2, 0xFF000000 | rgb);
		g.fillGradient(left + 1, top + 2, right - 1, top + 6, 0x40000000 | rgb, 0x00000000 | rgb);
		for (int[] c : new int[][]{{left - 1, top - 1}, {right - 2, top - 1}, {left - 1, bottom - 2}, {right - 2, bottom - 2}}) {
			g.fill(c[0], c[1], c[0] + 3, c[1] + 3, 0xFF000000 | rgb);
			g.fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, 0xFFFFFFFF);
		}
	}

	/** Text in one color with a white shine sweeping across it every few seconds (reduced motion: plain). */
	private static void shimmerText(GuiGraphics g, Font font, String text, int x, int y, int rgb, long now) {
		if (calm()) {
			g.drawString(font, text, x, y, 0xFF000000 | rgb, true);
			return;
		}
		int total = font.width(text);
		float band = ((now % 3800) / 3800f) * (total + 60) - 30;
		int cx = x;
		for (int i = 0; i < text.length(); ) {
			int cp = text.codePointAt(i);
			String ch = new String(Character.toChars(cp));
			int cw = font.width(ch);
			float d = Math.abs(cx - x + cw / 2f - band);
			float t = Math.max(0f, 1f - d / 14f);
			g.drawString(font, ch, cx, y, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, t * 0.85f), true);
			cx += cw;
			i += Character.charCount(cp);
		}
	}

	private static void drawSlot(GuiGraphics g, Minecraft mc, Font font, AuraType aura, Ability ability, boolean flight, int sx, int sy, int rgb,
								 long now, boolean rings) {
		AuraAbilities.Slot slot = flight ? AuraAbilities.Slot.FLIGHT : null;
		long[] cd = ability == Ability.ICE_SHELL ? null : ClientAuraState.cooldown(ability, slot);
		boolean cooling = cd != null && now < cd[1];
		// Blood Moon also waits on the blood bar: until it is full the slot isn't ready (no pop, ring or glint)
		float blood = ability == Ability.BLOOD_MOON ? ClientAuraState.bloodMoonFill() : 1f;
		// a Mage spell waits on mana the same way: the slot fills blue up to its cost
		int cost = ClientAuraState.mana >= 0 ? ClientAuraState.manaCost(ability) : 0;
		if (cost > 0) blood = Math.min(1f, ClientAuraState.mana / cost);
		boolean manaSlot = cost > 0;
		boolean thirsty = blood < 1f;

		// how the slot moves: the ready pop, the press punch, the too-early shake
		float scale = 1f, shakeX = 0f;
		float deniedFlash = 0f;
		Long readyAt = ability == Ability.ICE_SHELL ? (Long) ClientCooldowns.shellWholeAt() : ClientCooldowns.readyAt(ability, flight);
		if (thirsty) readyAt = null;
		if (!calm()) {
			if (readyAt != null && now - readyAt < POP_MILLIS && !cooling) {
				float t = (now - readyAt) / (float) POP_MILLIS;
				scale += 0.2f * Mth.sin(t * Mth.PI) * (1 - t * 0.3f);
			}
			Long pressed = ClientCooldowns.pressedAt(ability);
			if (pressed != null && now - pressed < PUNCH_MILLIS) {
				float t = (now - pressed) / (float) PUNCH_MILLIS;
				scale -= 0.14f * Mth.sin(t * Mth.PI);
			}
		}
		Long denied = ClientCooldowns.deniedAt(ability);
		if (denied != null && now - denied < DENY_MILLIS) {
			float t = (now - denied) / (float) DENY_MILLIS;
			if (!calm()) shakeX = Mth.sin(t * 38f) * 2.2f * (1 - t);
			deniedFlash = 1 - t;
		}
		// the ring bursting out of a slot that just came off cooldown (once per cooldown)
		if (rings && readyAt != null && !readyAt.equals(RING_DONE.get(ability)) && now - readyAt < 200 && !calm()) {
			RING_DONE.put(ability, readyAt);
			FRAME_FX.ring(sx + SLOT / 2f, sy + SLOT / 2f, SLOT * 0.9f, rgb);
		}

		g.pose().pushPose();
		g.pose().translate(sx + SLOT / 2f + shakeX, sy + SLOT / 2f, 0);
		g.pose().scale(scale, scale, 1);
		g.pose().translate(-SLOT / 2f, -SLOT / 2f, 0);
		int x0 = 0, y0 = 0;

		// Slot frame
		g.fill(x0, y0, x0 + SLOT, y0 + SLOT, 0xFF2C2C38);
		g.fill(x0 + 1, y0 + 1, x0 + SLOT - 1, y0 + SLOT - 1, 0xFF101016);
		g.renderItem(com.toast.aurapoints.ability.Handhelds.auraOf(ability) != null ? mc.player.getMainHandItem() : icon(ability), x0 + 3, y0 + 3);
		com.toast.aurapoints.client.ElementFx.decorate(g, ability, x0, y0, SLOT);
		com.toast.aurapoints.client.WildMagicSpinner.slot(g, ability, x0, y0, SLOT);
		com.toast.aurapoints.client.BlessingPicker.slot(g, ability, x0, y0, SLOT);
		com.toast.aurapoints.client.IronHud.slot(g, ability, x0, y0, SLOT);
		if (ability == Ability.ICE_SHELL) {
			drawIceShell(g, font, x0, y0, rgb, now);
			g.pose().popPose();
			return;
		}

		g.pose().pushPose();
		g.pose().translate(0, 0, 200); // above the item icon
		if (thirsty) {
			// the blood bar: crimson rising from the bottom of the slot
			int inner = SLOT - 2, h = Math.round(inner * blood);
			if (h > 0) g.fill(x0 + 1, y0 + 1 + inner - h, x0 + SLOT - 1, y0 + SLOT - 1, manaSlot ? 0x90202A8B : 0x908B0A14);
			if (h > 0 && h < inner) g.fill(x0 + 1, y0 + 1 + inner - h, x0 + SLOT - 1, y0 + 2 + inner - h, manaSlot ? 0xD06FE7FF : 0xD0E0202E);
		}
		if (cooling) {
			float frac = (cd[1] - now) / (float) Math.max(1, cd[1] - cd[0]);
			// the shade sweeps away clockwise from the top as the cooldown runs out, a bright edge leading it
			sweep(g, x0 + 1, y0 + 1, SLOT - 2, frac, 0xB4000000, 0xE0000000 | HudColors.mix(rgb, 0xFFFFFF, 0.35f));
			float secs = (cd[1] - now) / 1000f;
			String text = switch (AuraClientConfig.COOLDOWN_TEXT.get()) {
				case DECIMAL -> secs >= 10 ? String.valueOf((int) Math.ceil(secs)) : String.format(java.util.Locale.ROOT, "%.1f", secs);
				case SECONDS -> String.valueOf((int) Math.ceil(secs));
				case OFF -> "";
			};
			if (!text.isEmpty()) {
				// the last seconds count down in warm yellow, and the last one breathes
				int color = secs < 3 ? 0xFFFFE066 : 0xFFFFFFFF;
				float tscale = secs < 1 && !calm() ? 1f + 0.12f * Mth.sin(now / 60f) : 1f;
				g.pose().pushPose();
				g.pose().translate(x0 + SLOT / 2f, y0 + SLOT / 2f - 0.5f, 0);
				g.pose().scale(tscale, tscale, 1);
				g.drawString(font, text, -font.width(text) / 2, -4, color, true);
				g.pose().popPose();
			}
			g.renderOutline(x0, y0, SLOT, SLOT, 0xFF3A3A48);
		} else if (thirsty) {
			// off cooldown but not enough blood: a dim frame and how full the bar is
			g.renderOutline(x0, y0, SLOT, SLOT, manaSlot ? 0xFF2A304A : 0xFF4A2A30);
			// mana: how much the spell costs; blood: how full the bar is
			String text = manaSlot ? String.valueOf(cost) : Math.round(blood * 100) + "%";
			g.pose().pushPose();
			g.pose().translate(x0 + SLOT / 2f, y0 + SLOT / 2f, 0);
			g.pose().scale(0.6f, 0.6f, 1);
			g.drawString(font, text, -font.width(text) / 2, -4, manaSlot ? 0xFF9FB4FF : 0xFFFF9090, true);
			g.pose().popPose();
		} else {
			// Ready: a pulsing border in the aura color, plus a fading white flash right after the cooldown ends.
			double pulse = calm() ? 0.85 : 0.6 + 0.4 * Math.sin(now / 260.0);
			int alpha = (int) (pulse * 255) << 24;
			g.renderOutline(x0, y0, SLOT, SLOT, alpha | rgb);
			g.renderOutline(x0 - 1, y0 - 1, SLOT + 2, SLOT + 2, ((int) (pulse * 90) << 24) | rgb);
			// a ready Ultimate: a steady gold edge, and a glint running round the frame
			if (com.toast.aurapoints.ability.Ultimates.auraOf(ability) != null) {
				g.renderOutline(x0 + 1, y0 + 1, SLOT - 2, SLOT - 2, 0x70000000 | rgb);
				if (!calm()) {
					int edge = SLOT - 1, run = (int) ((now / 30) % (edge * 4));
					for (int k = 0; k < 4; k++) {
						int p = Math.floorMod(run - k, edge * 4), side = p / edge, o = p % edge;
						int gx = switch (side) { case 0 -> o; case 1 -> edge; case 2 -> edge - o; default -> 0; };
						int gy = switch (side) { case 0 -> 0; case 1 -> o; case 2 -> edge; default -> edge - o; };
						g.fill(x0 + gx, y0 + gy, x0 + gx + 1, y0 + gy + 1, ((255 - k * 55) << 24) | HudColors.mix(rgb, 0xFFFFFF, 0.6f));
					}
				}
			}
			if (readyAt != null && now - readyAt < FLASH_MILLIS) {
				int a = (int) (170 * (1 - (now - readyAt) / (float) FLASH_MILLIS));
				g.fill(x0 + 1, y0 + 1, x0 + SLOT - 1, y0 + SLOT - 1, (a << 24) | 0xFFFFFF);
			}
			Long pressed = ClientCooldowns.pressedAt(ability);
			if (pressed != null && now - pressed < PUNCH_MILLIS) {
				int a = (int) (110 * (1 - (now - pressed) / (float) PUNCH_MILLIS));
				g.fill(x0 + 1, y0 + 1, x0 + SLOT - 1, y0 + SLOT - 1, (a << 24) | rgb);
			}
		}
		// W2: an ally's combo zone in reach that this ability can set off
		ComboPrompt.mark(g, ability, SLOT / 2, SLOT / 2, SLOT / 2, cooling, now);
		// W4: a press the cast buffer held just went off: a quick white flash
		float bufferedFlash = ClientCooldowns.bufferedFlash(ability, now);
		if (bufferedFlash > 0) {
			g.fill(x0 + 1, y0 + 1, x0 + SLOT - 1, y0 + SLOT - 1, HudColors.argb(0.5f * bufferedFlash, 0xFFFFFF));
			g.renderOutline(x0, y0, SLOT, SLOT, HudColors.argb(bufferedFlash, 0xFFFFFF));
		}
		if (deniedFlash > 0) {
			int red = HudColors.denied();
			g.fill(x0 + 1, y0 + 1, x0 + SLOT - 1, y0 + SLOT - 1, HudColors.argb(0.45f * deniedFlash, red));
			g.renderOutline(x0, y0, SLOT, SLOT, HudColors.argb(deniedFlash, red));
		}

		// Wind launch (hold Dash) recharging on its own: a thin sky-blue bar along the bottom that shrinks to the left.
		if (!flight) {
			long[] launch = ClientAuraState.cooldown(ability, AuraAbilities.Slot.LAUNCH);
			if (launch != null && now < launch[1]) {
				float frac = (launch[1] - now) / (float) Math.max(1, launch[1] - launch[0]);
				int w = Math.max(1, Math.round((SLOT - 2) * frac));
				g.fill(x0 + 1, y0 + SLOT - 3, x0 + SLOT - 1, y0 + SLOT - 1, 0xC0000000);
				g.fill(x0 + 1, y0 + SLOT - 3, x0 + 1 + w, y0 + SLOT - 1, 0xFF000000 | FLIGHT_RGB);
			}
		}

		// Keybind, tiny, bottom-right corner.
		if (AuraClientConfig.HUD_KEYBINDS.get()) {
			String key = keyLabel(ability);
			boolean unbound = key == null;
			if (unbound) key = "?";
			g.pose().translate(x0 + SLOT - 1, y0 + SLOT - 1, 0);
			g.pose().scale(0.5f, 0.5f, 1);
			g.drawString(font, key, -font.width(key) - 1, -8, unbound ? 0xFFFF5555 : 0xFFDDDDDD, true);
		}
		g.pose().popPose();
		g.pose().popPose();
	}

	/**
	 * A square ({@code x}, {@code y}, {@code size}) shaded over {@code frac} of a turn: the shaded part
	 * runs clockwise from wherever the cleared part ends to 12 o'clock, so it sweeps away clockwise.
	 * Drawn as runs of whole pixels per row; the leading edge is a bright line from the middle out.
	 */
	public static void sweep(GuiGraphics g, int x, int y, int size, float frac, int shade, int edge) {
		if (frac <= 0) return;
		if (frac >= 0.999f) {
			g.fill(x, y, x + size, y + size, shade);
			return;
		}
		float cx = x + size / 2f, cy = y + size / 2f;
		double from = (1 - frac) * Math.PI * 2;
		for (int j = 0; j < size; j++) {
			float py = y + j + 0.5f;
			int run = -1;
			for (int i = 0; i <= size; i++) {
				boolean in = false;
				if (i < size) {
					float px = x + i + 0.5f;
					double a = Math.atan2(px - cx, -(py - cy));
					if (a < 0) a += Math.PI * 2;
					in = a >= from;
				}
				if (in && run < 0) run = i;
				else if (!in && run >= 0) {
					g.fill(x + run, y + j, x + i, y + j + 1, shade);
					run = -1;
				}
			}
		}
		// the leading edge
		float dx = (float) Math.sin(from), dy = (float) -Math.cos(from);
		float reach = size * 0.75f;
		for (float r = 0; r < reach; r += 0.5f) {
			int px = (int) Math.floor(cx + dx * r), py = (int) Math.floor(cy + dy * r);
			if (px < x || py < y || px >= x + size || py >= y + size) break;
			g.fill(px, py, px + 1, py + 1, edge);
		}
	}

	/** The Frost ring round the Ice Shell icon (GUI pixels from the slot's middle): clear of the icon's corners and the next slot. */
	private static final float SHELL_INNER = 11.2f, SHELL_RIM = 12.3f, SHELL_OUTER = 13.4f;

	/** True while every Ice Shell layer stands whole (also before the server has said anything). */
	static boolean iceShellWhole() {
		IceShellPacket shell = ClientAuraState.iceShell;
		return shell == null || shell.layers() >= Math.max(1, shell.maxLayers()) && shell.top() >= 0.999f;
	}

	/**
	 * Ice Shell: a ring round the icon with one arc per layer, clockwise from 12 o'clock - bright while standing, the
	 * outermost one shorter the more it is cracked, the next one growing back dimly along its dark track. With no layers
	 * left the icon is shaded and the time until the next one shows. Whole: the ring breathes.
	 */
	static void drawIceShell(GuiGraphics g, Font font, int sx, int sy, int rgb, long now) {
		IceShellPacket shell = ClientAuraState.iceShell;
		int max = shell == null ? 3 : Math.max(1, shell.maxLayers());
		int layers = shell == null ? max : shell.layers();
		float top = shell == null ? 1f : shell.top();
		float rebuild = shell == null ? 0f : shell.rebuild();
		boolean whole = iceShellWhole();
		int cx = sx + SLOT / 2, cy = sy + SLOT / 2;

		g.pose().pushPose();
		g.pose().translate(0, 0, 200); // above the item icon
		if (layers == 0) CleanHud.round(g, sx, sy, SLOT, SLOT, 0x9E04040A);

		// the rim is a bright edge over a deeper blue (both from the HUD color, so palettes and custom colors hold)
		int rim = HudColors.mix(rgb, 0xFFFFFF, 0.55f);
		int deep = (int) (((rgb >> 16) & 0xFF) * 0.47f) << 16 | (int) (((rgb >> 8) & 0xFF) * 0.7f) << 8 | (int) ((rgb & 0xFF) * 0.85f);
		if (whole) {
			if (!calm()) rim = HudColors.mix(rim, rgb, 0.5f + 0.5f * Mth.sin(now / 260f));
			long since = now - ClientCooldowns.shellWholeAt();
			if (since < FLASH_MILLIS) {
				float f = 1f - since / (float) FLASH_MILLIS;
				rim = HudColors.mix(rim, 0xFFFFFF, f);
				deep = HudColors.mix(deep, 0xFFFFFF, f);
			}
		}

		float seg = 360f / max, gap = Math.min(16f, 48f / max);
		int reach = (int) Math.ceil(SHELL_OUTER);
		for (int y = -reach; y < reach; y++) {
			for (int x = -reach; x < reach; x++) {
				float dx = x + 0.5f, dy = y + 0.5f, r = Mth.sqrt(dx * dx + dy * dy);
				if (r < SHELL_INNER || r >= SHELL_OUTER) continue;
				float angle = (float) Math.toDegrees(Math.atan2(dx, -dy));
				if (angle < 0) angle += 360f;
				int i = Math.min(max - 1, (int) (angle / seg));
				float along = (angle - i * seg - gap / 2) / (seg - gap); // 0..1 along this layer's arc
				if (along < 0 || along > 1) continue;
				int color;
				if (i < layers - 1 || i == layers - 1 && along <= top) color = 0xFF000000 | (r >= SHELL_RIM ? rim : deep);
				else if (i == layers && along <= rebuild) color = 0x80000000 | rgb;
				else color = 0xE61A2438;
				g.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, color);
			}
		}

		if (layers == 0) {
			float secs = (shell == null ? 0 : shell.nextTicks()) / 20f;
			if (secs > 0 && AuraClientConfig.COOLDOWN_TEXT.get() != AuraClientConfig.CooldownText.OFF) {
				String text = secs >= 10 || AuraClientConfig.COOLDOWN_TEXT.get() == AuraClientConfig.CooldownText.SECONDS
						? String.valueOf((int) Math.ceil(secs)) : String.format(java.util.Locale.ROOT, "%.1f", secs);
				// Clean writes every countdown small, so the icon stays visible
				if (AuraClientConfig.clean()) CleanHud.small(g, font, text, cx, cy - 3, 0.75f, 0xFFEDEDF5);
				else g.drawString(font, text, cx - font.width(text) / 2, cy - 4, 0xFFFFFFFF, true);
			}
		}
		g.pose().popPose();
	}

	/** The bar eases toward the server's value, so the 2-tick updates don't look steppy. */
	private static float shownCharge = 0;
	/** When the charge last crossed the ready notch (the snap), and whether it was past it last frame. */
	private static long snapAt = 0;
	private static boolean wasReady = false;
	private static long lastSpark = 0;

	/**
	 * Fire Bending charge: a vertical bar (left edge by default, or right / by the crosshair). It fills from the
	 * bottom with sparks spraying off the fill line; a white notch marks where the orb can be shot - crossing
	 * it the bar snaps wide with a flash, and past it burns brighter and pulses, trembling once full.
	 * Only drawn while an orb is held.
	 */
	private static void renderFireCharge(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		// the Clean HUD shows the charge as a ring round the crosshair instead (CleanExtras.renderCross)
		if (!ClientAuraState.fireBending || AuraClientConfig.clean() || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			shownCharge = 0;
			wasReady = false;
			BAR_FX.clear();
			return;
		}
		float target = ClientAuraState.fireCharge;
		shownCharge += (target - shownCharge) * 0.35f;
		float readyAt = ClientAuraState.fireReadyAt;
		boolean ready = target >= readyAt;
		long now = System.currentTimeMillis();
		if (ready && !wasReady) snapAt = now;
		wasReady = ready;
		Font font = mc.font;
		// the same bar serves Air Bending (Wind) and Ice Spike (Frost), in their colors
		boolean wind = ClientAuraState.aura == AuraType.WIND;
		boolean frost = ClientAuraState.aura == AuraType.FROST;
		// Mjölnir spinning: its own icon and words, in thunder colors
		boolean hammer = mc.player.getMainHandItem().is(com.toast.aurapoints.AuraPoints.MJOLNIR_ITEM.get());
		boolean thunder = hammer || ClientAuraState.aura == AuraType.THUNDER;
		boolean resonance = !hammer && ClientAuraState.aura == AuraType.RESONANCE;
		if (hammer) {
			wind = false;
			frost = false;
		}
		AuraType colorOf = resonance ? AuraType.RESONANCE : wind ? AuraType.WIND : frost ? AuraType.FROST : thunder ? AuraType.THUNDER : AuraType.FIRE;
		int rgb = AuraClientConfig.PALETTE.get() == AuraClientConfig.Palette.OFF
				? (resonance ? AuraType.RESONANCE.rgb : wind ? AuraType.WIND.rgb : frost ? AuraType.FROST.rgb : thunder ? 0x7FC8FF : AuraType.FIRE.rgb) & 0xFFFFFF
				: HudColors.palette(colorOf);

		int w = HudLayout.BAR_W, h = HudLayout.BAR_H;
		int[] at = HudLayout.bar(g.guiWidth(), g.guiHeight());
		float s = HudLayout.chargeScale();
		boolean full = target >= 0.999f;
		float tremble = full && !calm() ? (float) Math.sin(now / 23.0) * 0.8f : 0f;
		float snap = calm() ? 0f : Math.max(0f, 1f - (now - snapAt) / 260f);

		g.pose().pushPose();
		g.pose().translate(at[0] + tremble, at[1], 0);
		g.pose().scale(s, s, 1);
		int left = 0, top = 0;
		int grow = Math.round(2 * snap);

		// frame like the cooldown panel: dark body, colored outline (snapping wide as the notch is crossed)
		g.fillGradient(left - 3 - grow, top - 3, left + w + 3 + grow, top + h + 3, HudColors.panelTop(), HudColors.panelBottom());
		g.renderOutline(left - 3 - grow, top - 3, w + 6 + grow * 2, h + 6, 0xB0000000 | rgb);
		g.fill(left, top, left + w, top + h, 0xFF101016);

		int fill = Math.round(h * Math.min(1f, shownCharge));
		if (fill > 0) {
			double pulse = ready ? 0.75 + 0.25 * Math.sin(now / 90.0) : 1.0;
			int a = (int) (255 * pulse) << 24;
			// fire: deep red at the bottom, orange, then hot yellow at full charge. wind: grey-blue to white
			if (resonance) g.fillGradient(left, top + h - fill, left + w, top + h, a | 0xE040FF, a | 0x1A0526);
			else if (wind) g.fillGradient(left, top + h - fill, left + w, top + h, a | 0xF4FFFF, a | 0x4A7A90);
			else if (frost) g.fillGradient(left, top + h - fill, left + w, top + h, a | 0xF4FBFF, a | 0x2F6FA8);
			// thunder: deep storm blue at the bottom up to white-hot blue, with sparks flickering through it
			else if (thunder) {
				g.fillGradient(left, top + h - fill, left + w, top + h, a | 0xE8F6FF, a | 0x1E3FBF);
				java.util.Random flicker = new java.util.Random(now / 60);
				for (int i = 0; i < 1 + fill / 25; i++) {
					int sy = top + h - 1 - flicker.nextInt(Math.max(1, fill));
					g.fill(left + flicker.nextInt(w - 2), sy, left + w - flicker.nextInt(3), sy + 1, 0xC0FFFFFF);
				}
			}
			else g.fillGradient(left, top + h - fill, left + w, top + h, a | 0xFFD040, a | 0xC0200A);
			// with a colorblind palette the fill takes the palette color over its top, so it reads the same as the frame
			if (AuraClientConfig.PALETTE.get() != AuraClientConfig.Palette.OFF) {
				g.fillGradient(left, top + h - fill, left + w, top + h - fill / 2, 0xA0000000 | rgb, 0x00000000 | rgb);
			}
			g.fill(left, top + h - fill, left + w, top + h - fill + 1, 0xFFFFFFFF);
			// sparks off the rising fill line, more as it climbs
			if (!calm() && fill < h && now - lastSpark > (ready ? 45 : 90)) {
				lastSpark = now;
				BAR_FX.sparks(left + 1 + (float) Math.random() * (w - 2), top + h - fill, ready ? 2 : 1, rgb);
			}
		}
		if (snap > 0) g.fill(left, top, left + w, top + h, HudColors.argb(0.55f * snap, 0xFFFFFF));
		BAR_FX.draw(g, now, 1f);
		// "ready" notch
		int notchY = top + h - Math.round(h * readyAt);
		g.fill(left - 3 - grow, notchY, left + w + 3 + grow, notchY + 1, ready ? 0xFFFFFFFF : 0xFFAAAAAA);
		if (ready) {
			double glow = calm() ? 0.7 : 0.5 + 0.5 * Math.sin(now / 120.0);
			g.renderOutline(left - 4 - grow, top - 4, w + 8 + grow * 2, h + 8, ((int) (glow * 200) << 24) | rgb);
		}

		// small icon above, status text below
		g.renderItem(hammer ? mc.player.getMainHandItem() : icon(resonance ? Ability.ABYSSAL_GRASP : wind ? Ability.SUPER_WIND_CHARGE : frost ? Ability.ICE_SPIKE : thunder ? Ability.CHIDORI : Ability.FIRE_BENDING), left + w / 2 - 8, top - 22);
		String text = ready ? (resonance ? "MAX REACH" : hammer ? "CHARGED!" : wind ? "BLAST!" : frost ? "FREEZE!" : thunder ? "CHIDORI!" : "FIRE!") : Math.round(100 * Math.min(1f, target / Math.max(0.01f, readyAt))) + "%";
		int color = ready ? (resonance ? 0xFFE080FF : wind || frost || thunder ? 0xFF9FE3FF : 0xFFFFE066) : 0xFFFFFFFF;
		float textScale = 0.75f * (1f + 0.35f * snap);
		g.pose().pushPose();
		g.pose().translate(left + w / 2.0f, top + h + 6, 0);
		g.pose().scale(textScale, textScale, 1);
		g.drawString(font, text, -font.width(text) / 2, 0, color, true);
		g.pose().popPose();
		g.pose().popPose();
	}

	/**
	 * Cooldown pips under the crosshair, one per ability in the panel: a dim dot filling up while it
	 * cools down, a bright one in the aura color when ready, flaring for a moment when it comes back.
	 * First person only, and only where the crosshair itself is drawn.
	 */
	private static void renderPips(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		AuraType aura = ClientAuraState.aura;
		if (aura == null || !AuraClientConfig.CROSSHAIR_PIPS.get() || mc.player == null || mc.options.hideGui
				|| mc.player.isSpectator() || !mc.options.getCameraType().isFirstPerson() || ClientAuraState.bubble != null
				|| !com.toast.aurapoints.client.CrosshairState.shown(delta)) return;
		List<Ability> abilities = shownAbilities(aura);
		abilities.removeIf(a -> a == Ability.ICE_SHELL);
		if (abilities.isEmpty()) return;
		long now = System.currentTimeMillis();
		int rgb = HudColors.of(aura);
		boolean flying = mc.player.isFallFlying();
		if (AuraClientConfig.clean()) {
			CleanExtras.pips(g, abilities, flying, rgb, now);
			return;
		}
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		int n = abilities.size();
		for (int i = 0; i < n; i++) {
			Ability a = abilities.get(i);
			boolean flight = flying && ClientAuraState.hasFlightVersion(a);
			long[] cd = ClientAuraState.cooldown(a, flight ? AuraAbilities.Slot.FLIGHT : null);
			// spread along an arc under the crosshair
			double ang = Math.toRadians(90 + (i - (n - 1) / 2.0) * 16);
			int px = Math.round(cx + (float) Math.cos(ang) * 11), py = Math.round(cy + (float) Math.sin(ang) * 11);
			boolean cooling = cd != null && now < cd[1];
			float blood = a == Ability.BLOOD_MOON ? ClientAuraState.bloodMoonFill() : 1f;
			if (cooling || blood < 1f) {
				// cooling down, or Blood Moon still filling its blood bar
				float done = cooling ? 1f - (cd[1] - now) / (float) Math.max(1, cd[1] - cd[0]) : blood;
				g.fill(px - 1, py - 1, px + 1, py + 1, HudColors.argb(0.25f + 0.35f * done, 0x9A9AA8));
			} else {
				Long readyAt = ClientCooldowns.readyAt(a, flight);
				float flare = readyAt == null || calm() ? 0f : Math.max(0f, 1f - (now - readyAt) / 500f);
				int r = flare > 0.4f ? 2 : 1;
				g.fill(px - r, py - r, px + r, py + r, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, flare));
			}
		}
	}

	/**
	 * Abyssal Bubble aim guide. A glowing ring marks where you looked when the bubble opened (the
	 * spot to stay on) and a dotted circle around it the allowed zone - your crosshair has to stay
	 * inside. A dotted line leads from the crosshair back to the target; if the target is off screen,
	 * an arrow at the edge points to it. Everything pales and then flashes red as you near the edge.
	 * Under it: how long the bubble has been held, out of its maximum.
	 */
	private static void renderBubbleStability(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		var bubble = ClientAuraState.bubble;
		if (bubble == null || mc.player == null || mc.options.hideGui || !com.toast.aurapoints.client.CrosshairState.shown(delta)) return;
		float strain = Math.min(1f, com.toast.aurapoints.client.BubbleShake.strain());
		long now = System.currentTimeMillis();
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		boolean flash = (now / 120) % 2 == 0;
		int rgb = strain < 0.5f ? 0x2E9BFF : strain < 0.8f ? 0xC8F0FF : (flash ? 0xFF4040 : 0xFFA0A0);

		float[] t = com.toast.aurapoints.client.BubbleShake.target(g.guiHeight());
		if (t != null) {
			float tx = cx + t[0], ty = cy + t[1];
			int margin = 12;
			boolean onScreen = t[2] == 0 && tx >= margin && tx <= g.guiWidth() - margin && ty >= margin && ty <= g.guiHeight() - margin;
			if (onScreen) {
				// allowed zone around the target
				float zone = (float) (t[3] * Math.tan(Math.toRadians(bubble.breakDegrees())));
				int dots = Math.max(24, Math.min(96, (int) (zone / 3)));
				int zoneColor = ((strain > 0.8f ? 0xE0 : 0x90) << 24) | rgb;
				for (int i = 0; i < dots; i++) {
					double a = Math.PI * 2 * i / dots + now / 3000.0;
					int px = Math.round(tx + (float) Math.cos(a) * zone), py = Math.round(ty + (float) Math.sin(a) * zone);
					g.fill(px, py, px + 1, py + 1, zoneColor);
				}
				// dotted line from the crosshair back to the target
				float dx = tx - cx, dy = ty - cy;
				float dist = (float) Math.hypot(dx, dy);
				if (dist > 8) {
					for (float s = 6; s < dist - 6; s += 5) {
						int px = Math.round(cx + dx * s / dist), py = Math.round(cy + dy * s / dist);
						g.fill(px, py, px + 1, py + 1, 0xA0000000 | rgb);
					}
				}
				// the target: a pulsing ring with a dot in the middle
				double pulse = 0.5 + 0.5 * Math.sin(now / 150.0);
				int r = 5 + (int) Math.round(pulse);
				for (int i = 0; i < 20; i++) {
					double a = Math.PI * 2 * i / 20;
					int px = Math.round(tx + (float) Math.cos(a) * r), py = Math.round(ty + (float) Math.sin(a) * r);
					g.fill(px, py, px + 1, py + 1, 0xFF000000 | rgb);
				}
				int ix = Math.round(tx), iy = Math.round(ty);
				g.fill(ix - 1, iy - 1, ix + 1, iy + 1, 0xFFFFFFFF);
			} else {
				// off screen (or behind you): an arrow on the edge pointing at it
				double ang = Math.atan2(t[1], t[0]);
				float ex = cx + (float) Math.cos(ang) * (cx - margin), ey = cy + (float) Math.sin(ang) * (cy - margin);
				ex = Math.max(margin, Math.min(g.guiWidth() - margin, ex));
				ey = Math.max(margin, Math.min(g.guiHeight() - margin, ey));
				for (int i = 0; i < 6; i++) {
					float back = i * 1.5f, wing = (6 - i) * 0.9f;
					float bx = ex - (float) Math.cos(ang) * back, by = ey - (float) Math.sin(ang) * back;
					float wx = -(float) Math.sin(ang) * wing, wy = (float) Math.cos(ang) * wing;
					g.fill(Math.round(bx - wx), Math.round(by - wy), Math.round(bx - wx) + 1, Math.round(by - wy) + 1, 0xFF000000 | rgb);
					g.fill(Math.round(bx + wx), Math.round(by + wy), Math.round(bx + wx) + 1, Math.round(by + wy) + 1, 0xFF000000 | rgb);
				}
				g.fill(Math.round(ex) - 1, Math.round(ey) - 1, Math.round(ex) + 1, Math.round(ey) + 1, 0xFFFFFFFF);
			}
		}

		// strain bar and time under the crosshair
		int w = 50, h = 3;
		int left = cx - w / 2;
		int top = cy + 14;
		g.fill(left - 1, top - 1, left + w + 1, top + h + 1, 0xC0000000);
		int fill = Math.round(w * strain);
		if (fill > 0) g.fill(left, top, left + fill, top + h, 0xFF000000 | rgb);
		float held = Math.min(bubble.maxSeconds(), (now - ClientAuraState.bubbleSince) / 1000f);
		String text = strain >= 0.8f ? "HOLD STEADY!" : String.format(java.util.Locale.ROOT, "%.1f / %.0fs", held, bubble.maxSeconds());
		g.pose().pushPose();
		g.pose().translate(cx, top + h + 3, 0);
		g.pose().scale(0.6f, 0.6f, 1);
		g.drawString(mc.font, text, -mc.font.width(text) / 2, 0, strain >= 0.8f ? 0xFF000000 | rgb : 0xFFBFE6FF, true);
		g.pose().popPose();
	}

	/** Short name of the key that triggers the ability, or null if it isn't bound. */
	public static String keyLabel(Ability ability) {
		if (ability == Ability.DOUBLE_JUMP) return "2x Jump";
		if (ability == Ability.ICE_SHELL) return "";
		if (ability == Ability.THORN_SENTINEL) return "Sneak+RMB";
		if (com.toast.aurapoints.ability.Handhelds.auraOf(ability) != null) return "RMB";
		if (com.toast.aurapoints.ability.Ultimates.auraOf(ability) != null) {
			KeyMapping ultKey = ClientKeyHandler.KEYS[com.toast.aurapoints.network.AbilityKeyPacket.ULTIMATE];
			if (ultKey.isUnbound()) return null;
			String name = ultKey.getTranslatedKeyMessage().getString();
			return name.length() > 8 ? name.substring(0, 8) : name;
		}
		AuraType aura = ClientAuraState.aura;
		int index = aura == null ? -1 : ClientAuraState.keySlots().indexOf(ability);
		if (index < 0) return null;
		KeyMapping key = ClientKeyHandler.KEYS[index];
		if (key.isUnbound()) return null;
		String name = key.getTranslatedKeyMessage().getString();
		return name.length() > 8 ? name.substring(0, 8) : name;
	}

	/**
	 * The ability icons: the ability_icon item, custom_model_data = position here + 1
	 * (models/item/ability_icon.json). Only ever append: the numbers are baked into the models.
	 */
	private static final java.util.List<Ability> ICON_ORDER = com.toast.aurapoints.item.Icons.ORDER;
	private static final Map<Ability, ItemStack> ICONS = new EnumMap<>(Ability.class);
	/** Wind's Dash (5.46.0): Dash is shared with Shadow, whose purple icon it used to show. Model data after ICON_ORDER. */
	private static final int WIND_DASH_ICON = 44;
	private static ItemStack windDash;

	/** The panel's icon for an ability (the HUD editor's preview uses them too). */
	public static ItemStack icon(Ability ability) {
		// an Elementalist's Conjure shows the held roll, Page the next kept page (client/ElementFx)
		Ability shown = com.toast.aurapoints.client.ElementFx.shown(ability);
		if (shown != null) ability = shown;
		if (ability == Ability.DASH && ClientAuraState.aura == AuraType.WIND) {
			if (windDash == null) {
				windDash = new ItemStack(com.toast.aurapoints.AuraPoints.ABILITY_ICON.get());
				windDash.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(WIND_DASH_ICON));
			}
			return windDash;
		}
		int n = ICON_ORDER.indexOf(ability);
		if (n < 0) return ItemStack.EMPTY;
		return ICONS.computeIfAbsent(ability, a -> {
			ItemStack stack = new ItemStack(com.toast.aurapoints.AuraPoints.ABILITY_ICON.get());
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(n + 1));
			return stack;
		});
	}
}
