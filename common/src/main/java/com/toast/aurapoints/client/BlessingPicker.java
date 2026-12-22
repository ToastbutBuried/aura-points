package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.arena.WaveBlessings.Blessing;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.TrialHud;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * CLIENT ONLY. The blessing cards after a champion (5.88.0, FxPacket.BLESSING from arena/WaveBlessings): dealt onto the
 * screen, picked with a click or 1-5; the picked one pops into sparks that fly into you. The others' cards and picks are
 * listed below. The cards are a HUD layer; {@link Window} only lends the mouse, and Esc folds them into one line (the
 * chat buttons always work too). Also Quick Hands' clock flick on a slot.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class BlessingPicker {

	private BlessingPicker() {
	}

	private static final char FIELD = '\u001F', CARD = '\u001E', PART = '\u001D';
	private static final Random RANDOM = new Random();
	private static final int CH = 112;
	private static final long POP = 750;

	private record Card(Blessing blessing, int have, String blurb) {
	}

	private record Mate(String name, List<Blessing> offer, Blessing taken) {
	}

	private static final List<Card> CARDS = new ArrayList<>();
	private static final Map<String, Mate> MATES = new LinkedHashMap<>();
	private static long dealtAt, until, length = 1, poppedAt;
	private static int owed, popped = -1, dealtSounds;
	private static boolean folded, random;
	private static final Map<Ability, Long> FLICKS = new EnumMap<>(Ability.class);
	private static long manaFlick;

	/** A spark of the popped card: out first, then into you. */
	private static final class Spark {
		float x, y, vx, vy, age, wait;
		int rgb;
	}

	private static final List<Spark> SPARKS = new ArrayList<>();
	private static long sparksAt;

	private static Item icon(Blessing b) {
		return switch (b) {
			case ECHO -> Items.ECHO_SHARD;
			case CHAIN_REACTION -> Items.TNT;
			case SECOND_WIND -> Items.TOTEM_OF_UNDYING;
			case GLASS_CANNON -> Items.GLASS;
			case EXECUTIONERS_MARK -> Items.NETHERITE_AXE;
			case VAMPIRE -> Items.REDSTONE;
			case MOMENTUM -> Items.RABBIT_FOOT;
			case LAST_STAND -> Items.SHIELD;
			case QUICK_HANDS -> Items.CLOCK;
			case GUARDIAN -> Items.HEART_OF_THE_SEA;
			case WILD_MAGIC -> Items.ENDER_EYE;
		};
	}

	/** From ScreenFx; see WaveBlessings for the texts. */
	public static void onPacket(String text) {
		String[] f = text.split(String.valueOf(FIELD), -1);
		long now = System.currentTimeMillis();
		switch (f[0]) {
			case "offer" -> {
				CARDS.clear();
				for (String one : f[4].split(String.valueOf(CARD))) {
					String[] p = one.split(String.valueOf(PART), -1);
					Blessing b = Blessing.byId(p[0]);
					// an unknown one keeps its place: the number is what counts
					CARDS.add(new Card(b, p.length > 1 ? number(p[1]) : 0, p.length > 2 ? p[2] : ""));
				}
				length = Math.max(1, number(f[1]) * 50L);
				until = now + length;
				owed = number(f[3]);
				dealtAt = now;
				dealtSounds = 0;
				popped = -1;
				folded = false;
				Minecraft mc = Minecraft.getInstance();
				if (mc.screen == null || mc.screen instanceof ChoiceScreen) mc.setScreen(new Window());
			}
			case "time" -> until = now + number(f[1]) * 50L;
			case "took" -> {
				Blessing b = Blessing.byId(f[1]);
				random = f[3].equals("1");
				popped = -1;
				for (int i = 0; i < CARDS.size(); i++) if (CARDS.get(i).blessing == b) popped = i;
				poppedAt = now;
				ClientSounds.ui(AuraSounds.WAVE_BLESSING_PICK.value(), 0.9f, random ? 0.85f : 1f);
				if (popped < 0) CARDS.clear();
				else pop(popped, b);
			}
			case "mate" -> {
				List<Blessing> offer = new ArrayList<>();
				for (String id : f[4].split(",")) if (Blessing.byId(id) != null) offer.add(Blessing.byId(id));
				MATES.put(f[1], new Mate(f[2], offer, Blessing.byId(f[3])));
			}
			case "gone" -> MATES.remove(f[1]);
			case "close" -> {
				CARDS.clear();
				MATES.clear();
			}
			case "clear" -> clear();
			case "flick" -> {
				if (f[1].equals("MANA")) manaFlick = now;
				else {
					try {
						FLICKS.put(Ability.valueOf(f[1]), now);
						ClientSounds.ui(AuraSounds.WAVE_BLESSING_FLICK.value(), 0.5f, 1f);
					} catch (IllegalArgumentException ignored) {
						// an ability this version doesn't know
					}
				}
			}
			default -> {
			}
		}
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	static void clear() {
		CARDS.clear();
		MATES.clear();
		SPARKS.clear();
		FLICKS.clear();
		manaFlick = 0;
	}

	/** Cards (blessings, or a boss break's auras and branches) or the Wild Magic spinner are up: other popups wait. */
	public static boolean busy() {
		return !CARDS.isEmpty() || WildMagicSpinner.busy() || ChoiceScreen.busy();
	}

	private static boolean choosing() {
		return !CARDS.isEmpty() && popped < 0;
	}

	private static void choose(int i) {
		// a click still meant for the fight doesn't pick
		if (!choosing() || i < 0 || i >= CARDS.size() || System.currentTimeMillis() - dealtAt < 500) return;
		WildMagicScreen.command("aura arena match blessing " + (i + 1));
	}

	// ---- where the cards are ----

	private static int cardWidth(int w) {
		int n = Math.max(1, CARDS.size());
		return Math.min(100, (w - 12 - (n - 1) * 6) / n);
	}

	private static int cardX(int w, int i) {
		int n = CARDS.size(), cw = cardWidth(w);
		return (w - (n * cw + (n - 1) * 6)) / 2 + i * (cw + 6);
	}

	private static int cardY(int h) {
		return Math.max(30, (h - CH) / 2 - 10);
	}

	private static int over(int w, int h, double mx, double my) {
		int y = cardY(h);
		if (my < y - 4 || my >= y + CH) return -1;
		for (int i = 0; i < CARDS.size(); i++) if (mx >= cardX(w, i) && mx < cardX(w, i) + cardWidth(w)) return i;
		return -1;
	}

	private static void pop(int i, Blessing b) {
		Minecraft mc = Minecraft.getInstance();
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		burst(cardX(w, i), cardY(h), cardWidth(w), CH, b.rgb);
	}

	/** A card at x, y bursts into sparks that fly into you. */
	static void burst(int x, int y, int cw, int ch, int rgb) {
		if (AuraClientConfig.calm()) return;
		float cx = x + cw / 2f, cy = y + ch / 2f;
		int n = Math.round(90 * AuraClientConfig.effectKeep());
		for (int k = 0; k < n; k++) {
			Spark s = new Spark();
			s.x = cx + (RANDOM.nextFloat() - 0.5f) * cw;
			s.y = cy + (RANDOM.nextFloat() - 0.5f) * ch;
			double a = Math.atan2(s.y - cy, s.x - cx);
			float v = 60 + RANDOM.nextFloat() * 130;
			s.vx = (float) Math.cos(a) * v;
			s.vy = (float) Math.sin(a) * v;
			s.wait = 0.16f + RANDOM.nextFloat() * 0.2f;
			s.rgb = k % 4 == 0 ? 0xFFFFFF : k % 4 == 1 ? HudColors.mix(rgb, 0xFFFFFF, 0.4f) : rgb;
			SPARKS.add(s);
		}
		CameraFx.punch(0.35f, 0.012f);
	}

	// ---- drawing ----

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		long now = System.currentTimeMillis();
		int w = g.guiWidth(), h = g.guiHeight();
		if (popped >= 0 && now - poppedAt > POP) {
			CARDS.clear();
			popped = -1;
		}
		if (manaFlick > 0 && now - manaFlick < 260) {
			float[] at = HudLayout.mana(w, h);
			clock(g, at[0] + HudLayout.manaSize()[0] * HudLayout.manaScale() / 2, at[1] - 16, 6, (now - manaFlick) / 260f);
		}
		if (CARDS.isEmpty() && SPARKS.isEmpty()) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 300);
		if (!CARDS.isEmpty()) {
			if (folded && popped < 0) {
				long left = Math.max(0, until - now + 999) / 1000;
				TrialHud.text(g, mc.font, "✦ Choose a blessing in the chat - " + left + "s", w / 2f, h - 76, 0.75f, 0xFF000000 | WildMagicSpinner.GOLD);
			} else cards(g, mc, w, h, now);
		}
		sparks(g, w, h, now);
		g.pose().popPose();
	}

	private static void cards(GuiGraphics g, Minecraft mc, int w, int h, long now) {
		Font font = mc.font;
		boolean calm = AuraClientConfig.calm();
		int cw = cardWidth(w), y = cardY(h), hover = -1;
		if (mc.screen instanceof Window && popped < 0) {
			double s = mc.getWindow().getGuiScale();
			hover = over(w, h, mc.mouseHandler.xpos() / s, mc.mouseHandler.ypos() / s);
		}
		float gone = popped < 0 ? 0 : Mth.clamp((now - poppedAt) / 350f, 0, 1);
		if (gone < 1) {
			float in = Mth.clamp((now - dealtAt) / 250f, 0, 1) * (1 - gone);
			if (in > 0.05f) {
				TrialHud.text(g, font, owed > 1 ? "Choose a blessing (" + owed + " to pick)" : "Choose a blessing", w / 2f, y - 22, 1, HudColors.argb(in, WildMagicSpinner.GOLD));
				long left = Math.max(0, until - now);
				int half = Math.round(60 * Mth.clamp(left / (float) length, 0, 1));
				g.fill(w / 2 - 60, y - 10, w / 2 + 60, y - 8, HudColors.argb(0.6f * in, 0x2A2838));
				g.fill(w / 2 - half, y - 10, w / 2 + half, y - 8, HudColors.argb(in, left < 5000 ? 0xFF5A4A : WildMagicSpinner.GOLD));
			}
		}
		for (int i = 0; i < CARDS.size(); i++) {
			Card c = CARDS.get(i);
			// dealt one after another from below, turning straight as it arrives
			float t = calm ? 1 : Mth.clamp((now - dealtAt - i * 80) / 340f, 0, 1), k = t - 1;
			if (t <= 0) continue;
			if (i >= dealtSounds) {
				dealtSounds = i + 1;
				ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 0.6f, 0.9f + 0.15f * i);
			}
			float e = calm ? 1 : 1 + 2.4f * k * k * k + 1.4f * k * k;
			float dx = 0, dy = (1 - e) * (h - y + 20), turn = (1 - e) * (i - (CARDS.size() - 1) / 2f) * 14, size = 1;
			if (popped >= 0 && i != popped) {
				dy += gone * gone * (h - y + 30);
				turn += gone * (i % 2 == 0 ? -14 : 14);
			} else if (i == popped) {
				// swells for a blink, then it is only sparks
				float u = (now - poppedAt) / 110f;
				if (u >= 1) continue;
				size = 1 + 0.16f * u;
			} else if (i == hover) {
				dy -= 4;
				size = 1.05f;
			}
			g.pose().pushPose();
			g.pose().translate(cardX(w, i) + cw / 2f + dx, y + CH / 2f + dy, i == hover ? 60 : 0);
			g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
			g.pose().scale(size, size, 1);
			card(g, font, c, i, cw, i == hover, i == popped, now, calm);
			g.pose().popPose();
		}
		mates(g, font, w, y + CH + 12, now);
	}

	/** One size for all cards on offer: whole screen pixels, 0.75 at most, 0.5 at least. */
	private static float textSize(Font font, int cw) {
		float gui = (float) Minecraft.getInstance().getWindow().getGuiScale(), s = Math.max(0.5f, Mth.floor(0.75f * gui + 0.01f) / gui);
		for (Card c : CARDS) while (s > 0.5f && font.split(Component.literal(c.blurb), (int) ((cw - 12) / s)).size() * 9 * s > CH - 73) s = Math.max(0.5f, s - 1 / gui);
		return s;
	}

	private static void card(GuiGraphics g, Font font, Card c, int i, int cw, boolean hover, boolean white, long now, boolean calm) {
		int rgb = c.blessing == null ? 0x9A94A8 : c.blessing.rgb, x = -cw / 2, y = -CH / 2;
		if (white) {
			g.fill(x, y + 2, x + cw, y + CH - 2, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.7f));
			g.fill(x + 2, y, x + cw - 2, y + CH, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.7f));
			return;
		}
		// the same frame, paper and light as the aura cards
		String key = "blessing_" + i;
		PixelTexture tex = AuraCard.sheet(key, cw, CH);
		tex.paint(PixelTexture.step(AuraCard.time(), key), p -> {
			float t = AuraCard.time() + i * 3;
			CardArt.plain(p, x + 1, y + 1, cw - 2, 42, rgb, t, hover ? 1 : 0);
			CardArt.paper(p, x + 1, y + 42, cw - 2, CH - 43, rgb);
			CardArt.frame(p, cw, CH, 41, rgb, t, hover ? 1 : 0);
			CardArt.rim(p, cw, CH, hover ? 6 : 3, rgb, hover ? 0.95f : 0.45f);
		});
		tex.draw(g, 1);
		if (c.blessing != null) AuraCard.icon(g, new ItemStack(icon(c.blessing)), 0, y + 22 + (calm ? 0 : AuraCard.onPixel(1.5f * Mth.sin(now / 420f + i * 2))), 2);
		String name = c.blessing == null ? "?" : c.blessing.displayName + (c.have > 0 && c.blessing != Blessing.WILD_MAGIC ? " x" + (c.have + 1) : "");
		float fit = Math.min(1, (cw - 8f) / font.width(name));
		TrialHud.text(g, font, name, 0, y + 50 - 4 * fit, fit, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.35f));
		// the text, as large as it fits on every card of the offer
		float s = textSize(font, cw);
		List<FormattedCharSequence> lines = font.split(Component.literal(c.blurb), (int) ((cw - 12) / s));
		g.pose().pushPose();
		g.pose().translate(0, y + 57, 0);
		g.pose().scale(s, s, 1);
		for (int l = 0; l < lines.size(); l++) g.drawString(font, lines.get(l), -font.width(lines.get(l)) / 2, l * 9, 0xFFD6D3E4, false);
		g.pose().popPose();
		TrialHud.text(g, font, "[" + (i + 1) + "]", 0, y + CH - 12, AuraCard.crisp(0.75f), hover ? 0xFFFFFFFF : 0xFF8C86A4);
	}

	/** One row per party member: their cards small, or what they took. */
	private static void mates(GuiGraphics g, Font font, int w, int y, long now) {
		int n = Math.min(7, MATES.size()), i = 0;
		for (Mate m : MATES.values()) {
			if (i >= n) break;
			int cols = n > 3 ? 2 : 1, cx = cols == 1 ? w / 2 : w / 2 + (i % 2 == 0 ? -80 : 80), ry = y + i / cols * 12;
			i++;
			String name = m.name + (m.taken != null ? ": " + m.taken.displayName : ":");
			int icons = m.taken != null ? 1 : m.offer.size();
			float nw = font.width(name) * 0.6f, full = nw + 4 + icons * 11, x = cx - full / 2;
			TrialHud.text(g, font, name, x + nw / 2, ry + 2, 0.6f, 0xFF000000 | (m.taken != null ? m.taken.rgb : 0xB9B2CC));
			List<Blessing> show = m.taken != null ? List.of(m.taken) : m.offer;
			for (int k = 0; k < show.size(); k++) {
				g.pose().pushPose();
				g.pose().translate(x + nw + 4 + k * 11 + 5, ry + 5, 0);
				g.pose().scale(0.6f, 0.6f, 1);
				g.renderFakeItem(new ItemStack(icon(show.get(k))), -8, -8);
				g.pose().popPose();
			}
		}
	}

	private static void sparks(GuiGraphics g, int w, int h, long now) {
		float dt = sparksAt == 0 ? 0 : Math.min(0.05f, (now - sparksAt) / 1000f);
		sparksAt = now;
		// you: the middle of the bottom, where the hearts are
		float tx = w / 2f, ty = h - 36;
		CardArt.Dots dots = AuraCard.dots(g);
		for (Iterator<Spark> it = SPARKS.iterator(); it.hasNext(); ) {
			Spark s = it.next();
			s.age += dt;
			float pull = s.age - s.wait;
			if (pull > 0) {
				float dx = tx - s.x, dy = ty - s.y, d = Math.max(1, Mth.sqrt(dx * dx + dy * dy));
				float v = 120 + 900 * pull;
				s.vx = Mth.lerp(Math.min(1, 9 * dt), s.vx, dx / d * v);
				s.vy = Mth.lerp(Math.min(1, 9 * dt), s.vy, dy / d * v);
				if (d < 9 || pull > 1.2f) {
					it.remove();
					continue;
				}
			} else {
				s.vx *= 1 - 4 * dt;
				s.vy *= 1 - 4 * dt;
			}
			s.x += s.vx * dt;
			s.y += s.vy * dt;
			// a square with two paler ones behind it
			for (int k = 2; k >= 0; k--) dots.dot(s.x - s.vx * 0.012f * k, s.y - s.vy * 0.012f * k, k == 0 ? 2 : 1, HudColors.argb(1 - 0.35f * k, s.rgb));
		}
	}

	/** Quick Hands: a clock hand whips round on the slot you just used. */
	public static void slot(GuiGraphics g, Ability ability, int x0, int y0, int size) {
		Long at = FLICKS.get(ability);
		long now = System.currentTimeMillis();
		if (at == null || now - at > 260) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 255);
		clock(g, x0 + size / 2f, y0 + size / 2f, 8, (now - at) / 260f);
		g.pose().popPose();
	}

	private static void clock(GuiGraphics g, float cx, float cy, float r, float t) {
		if (AuraClientConfig.calm()) return;
		float e = 1 - (1 - t) * (1 - t);
		for (int i = 0; i < 5; i++) {
			double a = Math.PI * 2 * Math.max(0, e - i * 0.05) - Math.PI / 2;
			WildMagicSpinner.line(g, cx, cy, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, 1.3f, HudColors.argb((1 - t) * (1 - i * 0.2f), Blessing.QUICK_HANDS.rgb));
		}
	}

	// ---- the window that lends the mouse ----

	static final class Window extends Screen {
		Window() {
			super(Component.literal("Blessings"));
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}

		@Override
		public void tick() {
			if (CARDS.isEmpty()) super.onClose();
		}

		@Override
		public void onClose() {
			folded = true;
			super.onClose();
		}

		@Override
		public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
			// the game stays visible, no blur
		}

		@Override
		public boolean mouseClicked(double x, double y, int button) {
			if (button == 0) choose(over(width, height, x, y));
			return true;
		}

		@Override
		public boolean keyPressed(int key, int scan, int mods) {
			if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_5) {
				choose(key - InputConstants.KEY_1);
				return true;
			}
			if (minecraft != null && minecraft.options.keyChat.matches(key, scan)) {
				folded = true;
				minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
				return true;
			}
			return super.keyPressed(key, scan, mods);
		}
	}

	// ---- events ----

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		if (Minecraft.getInstance().player == null) clear();
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		// above the chat: a long one covered it
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "blessings"), BlessingPicker::render);
	}
}
