package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.network.ClientKeyHandler;
import com.toast.aurapoints.network.FxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * CLIENT ONLY. The moments the server points out (FxPacket), drawn on this player's screen:
 *  - hit confirm: little ticks on the crosshair when one of your abilities lands, a bigger cross on a kill;
 *  - stunt popups: the stunt's name punched in above the crosshair;
 *  - the /aura roll reel: aura names spinning, slowing and landing on yours as the reveal comes;
 *  - the points toast: "+20 Aura" sliding in at the corner (gains in a row add up);
 *  - stuns and Lifesteal go to StatusOverlays.
 * Also the keybind hint when an ability key of your aura is unbound or shares its key.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ScreenFx {

	private ScreenFx() {
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath("aurapoints", "hit_confirm"), ScreenFx::renderHit);
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "popups"), ScreenFx::renderPopups);
	}

	// ---------------------------------------------------------------
	// Incoming
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			// drain what came in while there was no player, and start fresh next time
			while (ClientAuraState.pollFx() != null) ;
			stunts.clear();
			streak = 0;
			reel = null;
			warnedFor = null;
			itemKeysChecked = false;
			return;
		}
		FxPacket p;
		while ((p = ClientAuraState.pollFx()) != null) handle(mc, p);
		checkKeybinds(mc);
		devDemo(mc);
	}

	private static void handle(Minecraft mc, FxPacket p) {
		long now = System.currentTimeMillis();
		switch (p.kind()) {
			case FxPacket.HIT -> {
				if (!AuraClientConfig.HIT_CONFIRM.get()) return;
				boolean kill = (p.value() & 1) != 0;
				// hits close together build a streak: it grows the crosshair ticks, and a kill that ends a streak of
				// three or more hits rings the bigger bell (ui.kill_big)
				streak = now - hitAt < STREAK_MILLIS ? Math.min(streak + 1, 12) : 0;
				boolean big = kill && streak >= 3;
				hitAt = now;
				if (kill) {
					killAt = now;
					killBig = big || now - flourishAt < 200; // keep the flourish's double ring (its DAMAGE packet came first)
				}
				// a kill the flourish already rang for (its DAMAGE packet comes first): no second bell
				if (AuraClientConfig.HIT_SOUND.get() && !(kill && now - flourishAt < 200)) {
					if (kill) ClientSounds.ui(big ? AuraSounds.UI_KILL_BIG.value() : AuraSounds.UI_KILL.value(), (float) (double) AuraClientConfig.KILL_BELL_VOLUME.get(), 1.0f);
					else if (now - lastHitSound > 70) ClientSounds.ui(AuraSounds.UI_HIT.value(), 1.0f, 1.0f);
					lastHitSound = now;
				}
				if (kill) streak = 0;
			}
			case FxPacket.DAMAGE -> {
				DamageNumbers.add(mc, p.value(), p.text());
				com.toast.aurapoints.network.CleanExtras.onHit();
				flourish(p.text(), now);
			}
			case FxPacket.DEATH_RECAP -> DeathRecapCard.set(p.text());
			case FxPacket.MASTERY -> MasteryFeel.onPacket(p.value(), p.text());
			case FxPacket.STUNT -> {
				if (!AuraClientConfig.STUNT_POPUPS.get()) return;
				stunts.add(new Stunt(title(p.text()), p.value() == 1, now));
				while (stunts.size() > 3) stunts.remove(0);
				ClientSounds.ui(AuraSounds.UI_STUNT.value(), 1.0f, 1.0f);
			}
			case FxPacket.POINTS -> {
				if (!AuraClientConfig.POINTS_TOAST.get()) return;
				ToastComponent toasts = mc.getToasts();
				PointsToast open = toasts.getToast(PointsToast.class, PointsToast.TOKEN);
				if (open != null) open.add(p.value(), p.text());
				else toasts.addToast(new PointsToast(p.value(), p.text()));
				ClientSounds.ui(AuraSounds.UI_POINTS.value(), 1.0f, 1.0f);
			}
			case FxPacket.ROLL -> {
				if (!AuraClientConfig.ROLL_REEL.get()) return;
				String[] ids = p.text().split(",");
				if (ids.length < 2) return;
				AuraType rolled = AuraType.byId(ids[0]);
				List<AuraType> all = new ArrayList<>();
				for (int i = 1; i < ids.length; i++) {
					AuraType t = AuraType.byId(ids[i]);
					if (t != null) all.add(t);
				}
				if (rolled == null || all.isEmpty()) return;
				if (!all.contains(rolled)) all.add(rolled);
				reel = new Reel(rolled, all, now, Math.max(400, p.value() * 50L));
			}
			case FxPacket.STUNNED -> {
				StatusOverlays.stunned(p.value());
				com.toast.aurapoints.network.CleanExtras.onStunned(p.value());
			}
			case FxPacket.CHAIN -> com.toast.aurapoints.network.CleanExtras.onChain(p.value(), p.text());
			case FxPacket.OPEN_HUD -> HudEditorScreen.requestOpen();
			case FxPacket.CLIENT_OPTS -> BookOptions.onPacket(p.value(), p.text());
			case FxPacket.LIFESTEAL -> StatusOverlays.lifesteal(p.value() / 10f);
			case FxPacket.BLOOD_MOON -> BloodMoonSky.start(p.value());
			case FxPacket.CHRONO -> ChronoFx.onPacket(p.value(), p.text());
			case FxPacket.WARDEN -> WardenFx.onPacket(p.value(), p.text());
			case FxPacket.BLACK -> BlackMageFx.onPacket(p.value(), p.text());
			case FxPacket.ELEMENT -> ElementFx.onPacket(p.value(), p.text());
			case FxPacket.SUMMON -> SummonFx.onPacket(p.value(), p.text());
			case FxPacket.BLIZZARD -> Blizzard.start(p.value());
			case FxPacket.RITUAL -> RitualCutscene.onPacket(p.value(), p.text());
			case FxPacket.PORTAL -> StatusOverlays.portal(p.value(), p.text());
			case FxPacket.RIFT_CAM -> RiftCamera.onPacket(p.value(), p.text());
			case FxPacket.SKILL_CHECK -> SkillCheckHud.onPacket(p.value(), p.text());
			case FxPacket.TRIAL_HUD -> com.toast.aurapoints.network.TrialHud.onPacket(p.value(), p.text());
			case FxPacket.COMBO_PROMPT -> com.toast.aurapoints.network.ComboPrompt.onPacket(p.value(), p.text());
			case FxPacket.DUEL_CARD -> com.toast.aurapoints.network.DuelCards.onPacket(p.value(), p.text());
			case FxPacket.WEEKLY_RECAP -> com.toast.aurapoints.network.WeeklyRecapCard.onPacket(p.text());
			case FxPacket.PARTY_HUD -> com.toast.aurapoints.network.PartyFrames.onPacket(p.value(), p.text());
			case FxPacket.RIFT_SKY -> RiftSky.set(p.text());
			case FxPacket.RIFT_MUSIC -> AuraMusic.onPacket(p.value(), p.text());
			case FxPacket.AIM -> AimAssist.onPacket(p.text());
			case FxPacket.BLESSING -> BlessingPicker.onPacket(p.text());
			case FxPacket.SPELLED -> SpellMarks.onPacket(p.value(), p.text());
			case FxPacket.CHOICE -> ChoiceScreen.onPacket(p.text());
			case FxPacket.WILD_MAGIC -> WildMagicSpinner.onPacket(p.text());
			case FxPacket.WAVE_RUN -> com.toast.aurapoints.network.WaveRunHud.onPacket(p.value(), p.text());
			case FxPacket.WAVE_BOSS -> CameraFx.add(0, p.value() * 0.009f, 0f); // calm players and "no shake" are CameraFx's business
			case FxPacket.WAVE_EVENT -> WaveEyes.onPacket(p.text());
			case FxPacket.WATCH -> com.toast.aurapoints.network.WatchFrames.onPacket(p.text());
			default -> {
			}
		}
	}

	/** "flame_lance" -> "Flame Lance". */
	private static String title(String id) {
		StringBuilder out = new StringBuilder();
		for (String w : id.split("_")) {
			if (w.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
		}
		return out.toString();
	}

	// ---------------------------------------------------------------
	// Hit confirm
	// ---------------------------------------------------------------

	private static long hitAt = 0, killAt = 0, lastHitSound = 0, flourishAt = 0;
	private static final long FLOURISH_MILLIS = 300;

	/**
	 * Kill flourish (5.74, plan Z1, Toast's rule): on every player kill, on a mob kill inside a kill chain (DAMAGE flag 8)
	 * and on the last mob of a wave (flag 16): the view narrows for 0.3 s, the screen edges go grey and the big
	 * kill bell rings with the double ring at the crosshair. Reduced motion keeps the bell and the ring only.
	 */
	private static void flourish(String text, long now) {
		if (!AuraClientConfig.KILL_FLOURISH.get()) return;
		String[] parts = text.split(";");
		int flags;
		try {
			flags = parts.length < 2 ? 0 : Integer.parseInt(parts[1]);
		} catch (NumberFormatException e) {
			return;
		}
		boolean kill = (flags & 2) != 0, player = (flags & 1) != 0, chain = (flags & 8) != 0, lastWave = (flags & 16) != 0;
		if (!kill || !(player || chain || lastWave) || now - flourishAt < FLOURISH_MILLIS) return;
		flourishAt = now;
		killAt = now;
		killBig = true;
		if (AuraClientConfig.HIT_SOUND.get()) ClientSounds.ui(AuraSounds.UI_KILL_BIG.value(), (float) (double) AuraClientConfig.KILL_BELL_VOLUME.get(), 1.0f);
		if (!AuraClientConfig.calm()) CameraFx.squeeze(0.08f, FLOURISH_MILLIS);
	}

	/** 0..1: in fast, held, out by the end of the flourish. */
	private static float flourishLevel(long now) {
		long age = now - flourishAt;
		if (age < 0 || age >= FLOURISH_MILLIS) return 0f;
		return age < 50 ? age / 50f : age < 150 ? 1f : 1f - (age - 150) / (float) (FLOURISH_MILLIS - 150);
	}

	/** The grey screen edges: bands that thin out toward the middle. */
	private static void flourishEdges(GuiGraphics g, float level) {
		int w = g.guiWidth(), h = g.guiHeight();
		int depth = Math.max(12, Math.min(w, h) / 5), steps = 16;
		for (int i = 0; i < steps; i++) {
			float f = 1f - i / (float) steps;
			int alpha = (int) (level * 0x78 * f * f);
			if (alpha <= 0) continue;
			int col = (alpha << 24) | 0x707070;
			int d0 = depth * i / steps, d1 = depth * (i + 1) / steps;
			g.fill(0, d0, w, d1, col);
			g.fill(0, h - d1, w, h - d0, col);
			g.fill(d0, d1, d1, h - d1, col);
			g.fill(w - d1, d1, w - d0, h - d1, col);
		}
	}
	private static boolean killBig = false;
	private static int streak = 0;
	private static final long STREAK_MILLIS = 1500;

	private static void renderHit(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
		long now = System.currentTimeMillis();
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		long sinceKill = now - killAt, sinceHit = now - hitAt;
		float flourish = flourishLevel(now);
		if (flourish > 0 && !AuraClientConfig.calm()) flourishEdges(g, flourish);
		if (sinceKill < KILL_MILLIS) {
			killBell(g, cx, cy, sinceKill, 0, 1f);
			// a kill after a streak rings twice, like the bigger bell's stacked tones
			if (killBig && sinceKill > 80) killBell(g, cx, cy, sinceKill - 80, 1, .8f);
		} else if (sinceHit < 240) {
			float t = sinceHit / 240f;
			int rgb = ClientAuraState.aura == null ? 0xFFFFFF : HudColors.mix(HudColors.of(ClientAuraState.aura), 0xFFFFFF, 0.4f);
			int hot = Math.min(streak, 5);
			ticks(g, cx, cy, 3 + (2 + hot * 0.6f) * easeOut(Math.min(1f, t * 2.5f)), 3 + hot * 0.8f, HudColors.argb(1 - t, rgb), hot >= 4 ? 2 : 1);
		}
	}

	private static final long KILL_MILLIS = 750;

	/**
	 * One ring of the kill bell: a thin ring spreading from the crosshair (white at the strike, then the aura's colour)
	 * with four-point glints riding on it. {@code seed} turns the glints so a second ring does not sit on the first.
	 * Calm mode keeps the ring still and only fades it.
	 */
	private static void killBell(GuiGraphics g, int cx, int cy, long age, int seed, float strength) {
		float t = Math.min(1f, age / (float) KILL_MILLIS);
		boolean calm = AuraClientConfig.calm();
		float r = calm ? 14 : 4 + 20 * easeOut(Math.min(1f, t * 1.6f));
		float fade = (1 - t) * (1 - t) * strength;
		int aura = ClientAuraState.aura == null ? 0xFFFFFF : HudColors.mix(HudColors.of(ClientAuraState.aura), 0xFFFFFF, 0.35f);
		int rgb = HudColors.mix(0xFFFFFF, aura, Math.min(1f, t * 3f));
		int dots = Math.max(24, (int) (r * 5));
		int thick = t < .2f ? 2 : 1;
		for (int i = 0; i < dots; i++) {
			double a = i * Math.PI * 2 / dots;
			int px = (int) Math.round(cx + Math.cos(a) * r), py = (int) Math.round(cy + Math.sin(a) * r);
			g.fill(px, py, px + thick, py + thick, HudColors.argb(fade, rgb));
		}
		// glints: little four-point stars that pop big, then shrink, as the ring spreads
		int stars = killBig ? 8 : 4;
		float pop = t < .15f ? t / .15f : Math.max(0f, 1 - (t - .15f) / .6f);
		int len = Math.round(1 + 3 * pop);
		for (int i = 0; i < stars; i++) {
			double a = (i + .5 * seed) * Math.PI * 2 / stars + .4;
			int sx = (int) Math.round(cx + Math.cos(a) * (r + 3)), sy = (int) Math.round(cy + Math.sin(a) * (r + 3));
			int col = HudColors.argb(Math.min(1f, pop * strength), 0xFFFFFF);
			g.fill(sx - len, sy, sx + len + 1, sy + 1, col);
			g.fill(sx, sy - len, sx + 1, sy + len + 1, col);
		}
	}

	// Dev hook (-Paurapoints.hitdemo=1): replays a fixed hit sequence on the client, no server needed:
	// one plain hit, a plain kill, then a five-hit streak ending in a kill. Used for playtest recordings.
	private static int demoTick = -1;
	private static final int[][] DEMO = {{40, 0}, {110, 1}, {190, 0}, {196, 0}, {202, 0}, {208, 0}, {214, 0}, {222, 1}};

	private static void devDemo(Minecraft mc) {
		feelDemo(mc);
		if (!Boolean.getBoolean("aurapoints.hitdemo")) return;
		if (demoTick < 0) demoTick = 0;
		demoTick++;
		for (int[] d : DEMO) if (demoTick == 200 + d[0]) {
			com.toast.aurapoints.AuraPoints.LOGGER.info("[hitdemo] tick {} hit kind {}", demoTick, d[1]);
			handle(mc, new FxPacket(FxPacket.HIT, d[1], ""));
		}
	}

	private static int feelTick = 0;

	/**
	 * DEV ONLY (-Paurapoints.feeldemo=true, 5.74): from tick 200, every 3 s in turn a player-kill flourish (a fake
	 * DAMAGE packet on yourself) and a Mastery level-up of the held aura (I -> II: slot flash, sweep, chord), so a
	 * recording catches them whatever the timing.
	 */
	private static void feelDemo(Minecraft mc) {
		if (!Boolean.getBoolean("aurapoints.feeldemo") || mc.player == null) return;
		feelTick++;
		if (feelTick < 200 || (feelTick - 200) % 60 != 0) return;
		boolean flourishTurn = ((feelTick - 200) / 60) % 2 == 0;
		com.toast.aurapoints.AuraPoints.LOGGER.info("[feeldemo] tick {} {}", feelTick, flourishTurn ? "flourish" : "level-up");
		if (flourishTurn) handle(mc, new FxPacket(FxPacket.DAMAGE, 300, mc.player.getId() + ";3"));
		else {
			String id = ClientAuraState.aura == null ? "fire" : ClientAuraState.aura.id();
			MasteryFeel.onPacket(300, "1;" + id);
			MasteryFeel.onPacket(650, "2;" + id);
		}
	}

	/** Four diagonal ticks around the crosshair, from radius {@code r0} out by {@code len}. */
	private static void ticks(GuiGraphics g, int cx, int cy, float r0, float len, int argb, int thick) {
		for (int q = 0; q < 4; q++) {
			int sx = (q & 1) == 0 ? 1 : -1, sy = q < 2 ? 1 : -1;
			for (float r = r0; r < r0 + len; r += 0.7f) {
				int px = Math.round(cx + sx * r * 0.7071f), py = Math.round(cy + sy * r * 0.7071f);
				g.fill(px, py, px + thick, py + thick, argb);
			}
		}
	}

	private static float easeOut(float t) {
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	// ---------------------------------------------------------------
	// Stunt popups and the roll reel
	// ---------------------------------------------------------------

	private record Stunt(String name, boolean boss, long at) {
	}

	private static final List<Stunt> stunts = new ArrayList<>();
	private static final long STUNT_MILLIS = 2000;

	private static void renderPopups(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui) return;
		long now = System.currentTimeMillis();
		Font font = mc.font;
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;

		int row = 0;
		for (Iterator<Stunt> it = stunts.iterator(); it.hasNext(); ) {
			Stunt s = it.next();
			long age = now - s.at;
			if (age > STUNT_MILLIS) {
				it.remove();
				continue;
			}
			// punched in big, settles with a little bounce, then floats up and fades
			float scale;
			if (AuraClientConfig.calm()) scale = 1.2f;
			else if (age < 120) scale = Mth.lerp(age / 120f, 2.4f, 1.05f);
			else if (age < 220) scale = Mth.lerp((age - 120) / 100f, 1.05f, 1.25f);
			else scale = 1.2f;
			float fade = age > STUNT_MILLIS - 400 ? (STUNT_MILLIS - age) / 400f : 1f;
			float rise = age > STUNT_MILLIS - 400 ? (1 - fade) * 10 : 0;
			int y = cy - 52 - row * 22;
			String main = "✦ " + s.name.toUpperCase(Locale.ROOT) + " ✦";
			int gold = s.boss ? 0xFF7A1A : 0xFFD24A;
			g.pose().pushPose();
			g.pose().translate(cx, y - rise, 0);
			g.pose().scale(scale, scale, 1);
			int tx = -font.width(main) / 2;
			// a dark outline, then the text with a shine passing through
			int outline = HudColors.argb(fade * 0.9f, 0x2A1600);
			for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) g.drawString(font, main, tx + o[0], o[1], outline, false);
			float shine = AuraClientConfig.calm() ? 0 : Math.max(0f, 1f - Math.abs((age % 900) / 900f * 2.4f - 1.2f));
			g.drawString(font, main, tx, 0, HudColors.argb(fade, HudColors.mix(gold, 0xFFFFFF, shine * 0.6f)), false);
			g.pose().popPose();
			String sub = s.boss ? "BOSS STUNT" : "STUNT";
			g.pose().pushPose();
			g.pose().translate(cx, y - rise + 11, 0);
			g.pose().scale(0.6f, 0.6f, 1);
			g.drawString(font, sub, -font.width(sub) / 2, 0, HudColors.argb(fade * 0.85f, 0xFFF2C8), true);
			g.pose().popPose();
			row++;
		}

		if (reel != null && !reel.draw(g, font, cx, cy + 46, now)) reel = null;
	}

	private static Reel reel = null;

	/** The roll reel: a window of aura names spinning down, slowing, and landing on the rolled one. */
	private static final class Reel {
		private static final long HOLD = 1500, FADE = 400;
		private final AuraType rolled;
		private final List<AuraType> all;
		private final long start, spin;
		private final int last;
		private int lastShown = -1;
		private boolean landed;
		private final HudParticles fx = new HudParticles();

		Reel(AuraType rolled, List<AuraType> all, long start, long spin) {
			this.rolled = rolled;
			this.all = all;
			this.start = start;
			this.spin = spin;
			// spin through the list a few times and stop exactly on the rolled aura
			this.last = 3 * all.size() + all.indexOf(rolled);
		}

		/** False once it's over. */
		boolean draw(GuiGraphics g, Font font, int cx, int cy, long now) {
			long age = now - start;
			if (age > spin + HOLD + FADE) return false;
			float t = Mth.clamp(age / (float) spin, 0f, 1f);
			// fast at first, easing into the stop (quartic out)
			float pos = last * (1 - (1 - t) * (1 - t) * (1 - t) * (1 - t));
			int shown = (int) Math.floor(pos + 0.5f);
			if (shown != lastShown && t < 1f) {
				lastShown = shown;
				ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 1.0f, 1.0f + 0.4f * t);
			}
			if (t >= 1f && !landed) {
				landed = true;
				ClientSounds.ui(AuraSounds.UI_ROLL_LAND.value(), 1.0f, 1.0f);
				if (!AuraClientConfig.calm()) {
					fx.ring(cx, cy, 34, HudColors.palette(rolled));
					fx.ring(cx, cy, 22, 0xFFFFFF);
					fx.sparks(cx, cy, 14, HudColors.palette(rolled));
				}
			}
			float alpha = age > spin + HOLD ? 1f - (age - spin - HOLD) / (float) FADE : Math.min(1f, age / 150f);
			int w = 132, h = 40;
			int current = HudColors.palette(all.get(Math.floorMod(shown, all.size())));
			int frame = landed ? HudColors.palette(rolled) : current;
			float pop = landed && !AuraClientConfig.calm() ? Math.max(0f, 1f - (age - spin) / 300f) : 0f;

			g.pose().pushPose();
			g.pose().translate(cx, cy, 0);
			g.pose().scale(1 + 0.12f * pop, 1 + 0.12f * pop, 1);
			g.fillGradient(-w / 2, -h / 2, w / 2, h / 2, HudColors.argb(0.82f * alpha, 0x141420), HudColors.argb(0.82f * alpha, 0x050508));
			g.renderOutline(-w / 2, -h / 2, w, h, HudColors.argb(alpha, frame));
			g.fill(-w / 2 + 2, -h / 2 + 1, w / 2 - 2, -h / 2 + 2, HudColors.argb(alpha, frame));
			// the names: the one in the middle big and bright, its neighbours small and dim above and below
			float frac = pos - (float) Math.floor(pos);
			int base = (int) Math.floor(pos);
			g.enableScissor(cx - w / 2 + 1, cy - h / 2 + 1, cx + w / 2 - 1, cy + h / 2 - 1);
			for (int k = -2; k <= 2; k++) {
				int idx = base + k;
				AuraType type = all.get(Math.floorMod(idx, all.size()));
				float off = (k - frac) * 14f;
				float near = 1f - Math.min(1f, Math.abs(off) / 22f);
				float sc = 0.7f + 0.5f * near;
				String name = type.displayName.toUpperCase(Locale.ROOT);
				g.pose().pushPose();
				g.pose().translate(0, off, 0);
				g.pose().scale(sc, sc, 1);
				g.drawString(font, name, -font.width(name) / 2, -4, HudColors.argb(alpha * (0.35f + 0.65f * near), HudColors.palette(type)), true);
				g.pose().popPose();
			}
			g.disableScissor();
			// the pointer marks on both sides
			g.fill(-w / 2 + 3, -1, -w / 2 + 8, 1, HudColors.argb(alpha, 0xFFFFFF));
			g.fill(w / 2 - 8, -1, w / 2 - 3, 1, HudColors.argb(alpha, 0xFFFFFF));
			if (pop > 0) g.fill(-w / 2 + 1, -h / 2 + 1, w / 2 - 1, h / 2 - 1, HudColors.argb(0.5f * pop, 0xFFFFFF));
			g.pose().popPose();
			fx.draw(g, now, alpha);
			String caption = landed ? "Your new aura" : "Rolling...";
			g.pose().pushPose();
			g.pose().translate(cx, cy + h / 2f + 4, 0);
			g.pose().scale(0.6f, 0.6f, 1);
			g.drawString(font, caption, -font.width(caption) / 2, 0, HudColors.argb(alpha * 0.9f, 0xDDDDDD), true);
			g.pose().popPose();
			return true;
		}
	}

	// ---------------------------------------------------------------
	// Points toast
	// ---------------------------------------------------------------

	/** "+20 Aura" in the corner; more gains while it shows add up and keep it open. */
	private static final class PointsToast implements Toast {
		static final Object TOKEN = new Object();
		private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
		private static final ItemStack ICON = new ItemStack(Items.AMETHYST_SHARD);
		private int amount;
		private String total;
		private long changedAt = -1;
		private boolean changed = true;

		PointsToast(int amount, String total) {
			this.amount = amount;
			this.total = total;
		}

		void add(int more, String total) {
			amount += more;
			this.total = total;
			changed = true;
		}

		@Override
		public Object getToken() {
			return TOKEN;
		}

		@Override
		public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
			// wall clock, not {@code time}: that restarts when a hiding toast is shown again (a gain as it slides out),
			// which made the age negative and blew the icon up (5.83.1)
			long now = System.currentTimeMillis();
			if (changed) {
				changedAt = now;
				changed = false;
			}
			long age = Math.max(0, now - changedAt);
			g.blitSprite(BACKGROUND, 0, 0, width(), height());
			float bump = AuraClientConfig.calm() ? 0f : Mth.clamp(1f - age / 250f, 0f, 1f);
			g.pose().pushPose();
			g.pose().translate(16, 16, 0);
			g.pose().scale(1 + 0.25f * bump, 1 + 0.25f * bump, 1);
			g.renderFakeItem(ICON, -8, -8);
			g.pose().popPose();
			Font font = toasts.getMinecraft().font;
			g.drawString(font, Component.literal("+" + amount + " Aura").withStyle(ChatFormatting.BOLD), 30, 7,
					0xFF000000 | HudColors.mix(0xFFD24A, 0xFFFFFF, bump), false);
			g.drawString(font, "Total: " + total, 30, 18, 0xFFC8C8D0, false);
			return age >= 3500 ? Visibility.HIDE : Visibility.SHOW;
		}
	}

	// ---------------------------------------------------------------
	// Keybind hint
	// ---------------------------------------------------------------

	/** The aura the hint was last checked for (once per aura per session), and since when it's been held. */
	private static AuraType warnedFor = null;
	private static com.toast.aurapoints.ability.Branch warnedBranch = null;
	private static AuraType pending = null;
	private static int pendingTicks = 0;
	/** The Item Use / Secondary / Tertiary keys are checked once per session (they don't depend on the aura). */
	private static boolean itemKeysChecked = false;
	private static final String[] ITEM_KEY_NAMES = {"Item Use", "Item Secondary", "Item Tertiary"};
	private static final int[] ITEM_KEY_INDEXES = {AuraType.KEY_SLOTS, AuraType.KEY_SLOTS + 1, com.toast.aurapoints.network.AbilityKeyPacket.ITEM_TERTIARY};

	private static void checkKeybinds(Minecraft mc) {
		AuraType aura = ClientAuraState.aura;
		if (aura != pending) {
			pending = aura;
			pendingTicks = 0;
		}
		if (!AuraClientConfig.KEYBIND_WARNING.get() || ((aura == null || (aura == warnedFor && ClientAuraState.branch == warnedBranch)) && itemKeysChecked)) return;
		// wait a moment after joining or rolling, and for no screen to be open
		if (++pendingTicks < 60 || mc.screen != null || mc.player == null) return;

		List<String> problems = new ArrayList<>();
		if (aura != null && (aura != warnedFor || ClientAuraState.branch != warnedBranch)) {
			warnedFor = aura;
			warnedBranch = ClientAuraState.branch;
			List<Ability> slots = ClientAuraState.keySlots();
			for (int i = 0; i < slots.size(); i++) {
				Ability a = slots.get(i);
				if (ClientAuraState.isOwned(a) && !ClientAuraState.isDisabled(a))
					keyProblem(mc, ClientKeyHandler.KEYS[i], "Ability " + (i + 1) + " (" + a.displayName + ")", problems);
			}
			// an awakened aura's Ultimate (the server lists it with the owned abilities)
			Ability ult = com.toast.aurapoints.ability.Ultimates.of(aura, ClientAuraState.branch);
			if (ult != null && ClientAuraState.isOwned(ult) && !ClientAuraState.isDisabled(ult))
				keyProblem(mc, ClientKeyHandler.KEYS[com.toast.aurapoints.network.AbilityKeyPacket.ULTIMATE], "Ultimate (" + ult.displayName + ")", problems);
			// a Summoner gives orders with the Summon key (unbound by default)
			if (ClientAuraState.branch == com.toast.aurapoints.ability.Branch.SUMMONER)
				keyProblem(mc, ClientKeyHandler.SUMMON, "Summon (army orders; sneak: pick the minion)", problems);
		}
		List<String> unboundItems = new ArrayList<>();
		if (!itemKeysChecked) {
			itemKeysChecked = true;
			for (int i = 0; i < ITEM_KEY_INDEXES.length; i++) {
				KeyMapping key = ClientKeyHandler.KEYS[ITEM_KEY_INDEXES[i]];
				if (key.isUnbound()) unboundItems.add(ITEM_KEY_NAMES[i]);
				else keyProblem(mc, key, ITEM_KEY_NAMES[i], problems);
			}
		}
		if (problems.isEmpty() && unboundItems.isEmpty()) return;
		Component tag = Component.literal("[Aura Points] ").withStyle(ChatFormatting.LIGHT_PURPLE);
		if (!problems.isEmpty())
			mc.player.displayClientMessage(tag.copy().append(Component.literal(String.join("; ", problems) + ".").withStyle(ChatFormatting.YELLOW)), false);
		if (!unboundItems.isEmpty())
			mc.player.displayClientMessage(tag.copy().append(Component.literal(String.join(", ", unboundItems)
					+ (unboundItems.size() == 1 ? " has" : " have") + " no key (used by datapack items).").withStyle(ChatFormatting.YELLOW)), false);
		mc.player.displayClientMessage(Component.literal("  Fix it in Options > Controls > Key Binds > Aura Points (turn this hint off: Mods > Aura Points > Config > Combat feedback).").withStyle(ChatFormatting.GRAY), false);
	}

	/** Adds "<name> has no key" or "<name> shares <key> with ..." to {@code problems} if {@code key} is unbound or collides with another binding. */
	private static void keyProblem(Minecraft mc, KeyMapping key, String name, List<String> problems) {
		if (key.isUnbound()) {
			problems.add(name + " has no key");
			return;
		}
		for (KeyMapping other : mc.options.keyMappings) {
			// the creative-only hotbar keys never get in an ability's way, and keys for other contexts (GUIs) don't either
			if (other == mc.options.keyLoadHotbarActivator || other == mc.options.keySaveHotbarActivator) continue;
			if (!com.toast.aurapoints.shim.ClientPlatform.get().keysConflict(key, other)) continue;
			if (other != key && other.same(key) && !other.isUnbound()) {
				problems.add(name + " shares " + key.getTranslatedKeyMessage().getString() + " with \""
						+ Component.translatable(other.getName()).getString() + "\"");
				return;
			}
		}
	}
}
