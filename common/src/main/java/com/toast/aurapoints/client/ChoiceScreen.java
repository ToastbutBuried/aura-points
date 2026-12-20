package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. Your auras or your aura's branches as cards (5.89.0, FxPacket.CHOICE from menu/AuraCards), in the look of
 * {@link BlessingPicker}. A few cards carry their whole text; with many, the cards are small and the one under the mouse is
 * explained below. Anything that costs Aura wants a second click. In the break after a Wave Survival boss the cards have a
 * time limit, come back after the chat or an inventory, and Esc keeps what you have.
 */
public final class ChoiceScreen extends Screen {

	private static final char FIELD = '\u001F', CARD = '\u001E', PART = '\u001D';
	private static final int PICK = 0, YOURS = 1, LOCKED = 2;
	private static final int GOLD = WildMagicSpinner.GOLD, GAP = 5, SMALL_H = 54, DETAIL_H = 58;
	/** The smallest text a card may carry; below that the cards go small and the text under them. */
	private static final float MIN_TEXT = 0.5625f;
	private static final long POP = 380;

	private record Card(String id, int state, String name, int rgb, ItemStack icon, String sub, String text) {
	}

	/** One offer: what the server sent, and how far you are with it. */
	private static final class Offer {
		boolean branch, wave;
		int aura, price, rollPrice, rollLeft = -1;
		String hint = "", title = "";
		final List<Card> cards = new ArrayList<>();
		long dealtAt, until, length, poppedAt, shakeAt;
		int popped = -1, armed = -1, shaken = -1, dealtSounds;
		boolean rollArmed;
		/** The line under the title after a click that did nothing. */
		String note = "";
	}

	private static Offer offer;

	private ChoiceScreen() {
		super(Component.literal("Choose"));
	}

	/** From ScreenFx; see menu/AuraCards for the texts. */
	public static void onPacket(String text) {
		String[] f = text.split(String.valueOf(FIELD), -1);
		Minecraft mc = Minecraft.getInstance();
		switch (f[0]) {
			case "open" -> {
				if (f.length < 10) return;
				Offer o = new Offer();
				o.branch = f[1].equals("branch");
				o.wave = f[2].startsWith("wave");
				o.length = number(f[3]) * 50L;
				o.dealtAt = System.currentTimeMillis();
				o.until = o.dealtAt + o.length;
				o.aura = number(f[4]);
				o.price = number(f[5]);
				if (!f[6].isEmpty()) {
					String[] r = f[6].split(",");
					o.rollPrice = number(r[0]);
					o.rollLeft = r.length > 1 ? number(r[1]) : 0;
				}
				o.hint = f[7];
				AuraType held = AuraType.byId(f[8]);
				o.title = !o.branch ? "Choose your aura" : "Choose your " + (held == null ? "" : held.displayName + " ") + "branch";
				for (String one : f[9].split(String.valueOf(CARD))) {
					String[] p = one.split(String.valueOf(PART), -1);
					if (p.length >= 4) o.cards.add(card(o.branch, p));
				}
				if (o.cards.isEmpty()) return;
				offer = o;
				// the break's cards wait for an open window; asked for by hand they come at once
				if (!f[2].equals("wave") || mc.screen == null || mc.screen instanceof ChoiceScreen) mc.setScreen(new ChoiceScreen());
			}
			case "time" -> {
				if (offer != null && offer.wave) offer.until = System.currentTimeMillis() + number(f[1]) * 50L;
			}
			case "close" -> {
				// a card that is popping finishes first
				if (offer != null && offer.wave && offer.popped < 0) offer = null;
				else if (offer != null && offer.wave) offer.wave = false;
			}
			default -> {
			}
		}
	}

	private static Card card(boolean branch, String[] p) {
		int state = number(p[1]);
		if (branch) {
			Branch b = Branch.byId(p[0]);
			if (b == null) return new Card(p[0], state, "Default", 0x55FFFF, new ItemStack(AuraPoints.APPRENTICE_WAND.get()), p[2], p[3]);
			Integer rgb = b.color.getColor();
			return new Card(p[0], state, b.displayName, rgb == null ? 0xFFFFFF : rgb, new ItemStack(b.icon), p[2], p[3]);
		}
		AuraType a = AuraType.byId(p[0]);
		return new Card(p[0], state, a == null ? p[0] : a.displayName, a == null ? 0x9A94A8 : a.rgb, Icons.tome(p[0]), p[2], p[3]);
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** The break's cards are up: other popups wait. */
	static boolean busy() {
		return offer != null && offer.wave;
	}

	// ---------------------------------------------------------------
	// Where things are
	// ---------------------------------------------------------------

	/** Everything's place in this window: {@code big} cards carry their text at {@code textScale}. */
	private record Layout(boolean big, int cols, int cw, int ch, int top, int cardsY, int detailY, int footY, float textScale) {
	}

	private Layout layout() {
		int n = offer.cards.size(), head = 34, foot = 20;
		if (n <= 4) {
			int cw = Math.min(124, (width - 12 - (n - 1) * GAP) / n), room = Math.min(158, height - head - foot - 10);
			for (float s = 0.75f; s >= MIN_TEXT; s -= 0.0625f) {
				int most = 0;
				for (Card c : offer.cards) most = Math.max(most, lines(c.text, cw - 10, s).size());
				int ch = Math.max(112, 66 + Mth.ceil(most * 9 * s) + 15);
				if (ch > room) continue;
				int top = Math.max(4, (height - head - ch - 6 - foot) / 2);
				return new Layout(true, n, cw, ch, top, top + head, 0, top + head + ch + 6, s);
			}
		}
		// as few rows as leave the names readable
		int rows = 1;
		while (rows < 3 && (width - 12 - ((n + rows - 1) / rows - 1) * GAP) / ((n + rows - 1) / rows) < 50) rows++;
		int cols = (n + rows - 1) / rows, cw = Math.min(78, (width - 12 - (cols - 1) * GAP) / cols);
		int ch = Math.min(SMALL_H, (height - head - DETAIL_H - foot - 10 - (rows - 1) * GAP) / rows);
		int cardsH = rows * ch + (rows - 1) * GAP, top = Math.max(2, (height - head - cardsH - 4 - DETAIL_H - 4 - foot) / 2);
		return new Layout(false, cols, cw, ch, top, top + head, top + head + cardsH + 4, top + head + cardsH + 4 + DETAIL_H + 4, 0.75f);
	}

	private int cardX(Layout l, int i) {
		int row = i / l.cols, inRow = Math.min(l.cols, offer.cards.size() - row * l.cols);
		return (width - (inRow * l.cw + (inRow - 1) * GAP)) / 2 + i % l.cols * (l.cw + GAP);
	}

	private int cardY(Layout l, int i) {
		return l.cardsY + i / l.cols * (l.ch + GAP);
	}

	private int over(Layout l, double mx, double my) {
		for (int i = 0; i < offer.cards.size(); i++) {
			int x = cardX(l, i), y = cardY(l, i);
			if (mx >= x && mx < x + l.cw && my >= y && my < y + l.ch) return i;
		}
		return -1;
	}

	private int[] rollButton(Layout l) {
		return new int[]{width / 2 - 70, l.footY, 140, 16};
	}

	private boolean overRoll(Layout l, double mx, double my) {
		int[] b = rollButton(l);
		return offer.rollLeft >= 0 && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
	}

	private List<FormattedCharSequence> lines(String text, int w, float scale) {
		List<FormattedCharSequence> out = new ArrayList<>();
		for (String part : text.split("\n")) out.addAll(font.split(Component.literal(part), (int) (w / scale)));
		return out;
	}

	// ---------------------------------------------------------------
	// Choosing
	// ---------------------------------------------------------------

	private static boolean guarded() {
		// a click still meant for something else doesn't pick
		return offer == null || offer.popped >= 0 || System.currentTimeMillis() - offer.dealtAt < 500;
	}

	private void choose(int i) {
		if (guarded() || i < 0 || i >= offer.cards.size()) return;
		Offer o = offer;
		Card c = o.cards.get(i);
		o.rollArmed = false;
		if (c.state == YOURS) {
			if (!o.wave) {
				onClose();
				return;
			}
			// keeping the aura leads on to its branches; keeping the branch ends it
			pop(i, o.branch ? "aura arena match aura keep" : "aura arena match aura " + c.id);
			return;
		}
		if (c.state == LOCKED) {
			refuse(i, !o.hint.isEmpty() ? o.hint : "You never had " + c.name + ": only a roll can give it.");
			return;
		}
		if (o.price > 0) {
			if (o.aura < o.price) {
				refuse(i, "That costs " + o.price + " Aura, you have " + o.aura + ".");
				return;
			}
			if (o.armed != i) {
				o.armed = i;
				o.note = "";
				ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
				return;
			}
		}
		pop(i, o.branch ? "aura branch " + c.id : o.wave ? "aura arena match aura " + c.id : "aura switch " + c.id);
	}

	private void refuse(int i, String why) {
		offer.armed = -1;
		offer.shaken = i;
		offer.shakeAt = System.currentTimeMillis();
		offer.note = why;
		ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.6f, 0.6f);
	}

	private void roll() {
		if (guarded() || offer.rollLeft < 0) return;
		if (offer.aura < offer.rollPrice) {
			refuse(-1, "A reroll costs " + offer.rollPrice + " Aura, you have " + offer.aura + ".");
			return;
		}
		if (offer.rollPrice > 0 && !offer.rollArmed) {
			offer.rollArmed = true;
			offer.armed = -1;
			offer.note = "";
			ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
			return;
		}
		onClose();
		WildMagicScreen.command("aura roll confirm");
	}

	private void pop(int i, String command) {
		Layout l = layout();
		offer.popped = i;
		offer.poppedAt = System.currentTimeMillis();
		ClientSounds.ui(AuraSounds.WAVE_BLESSING_PICK.value(), 0.9f, 1.1f);
		BlessingPicker.burst(cardX(l, i), cardY(l, i), l.cw, l.ch, offer.cards.get(i).rgb);
		WildMagicScreen.command(command);
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		// the game stays visible, no blur
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		Offer o = offer;
		if (o == null) return;
		long now = System.currentTimeMillis();
		boolean calm = AuraClientConfig.calm();
		Layout l = layout();
		int hover = o.popped < 0 ? over(l, mouseX, mouseY) : -1;
		float gone = o.popped < 0 ? 0 : Mth.clamp((now - o.poppedAt) / (float) POP, 0, 1), in = Mth.clamp((now - o.dealtAt) / 250f, 0, 1) * (1 - gone);
		if (in > 0.05f) head(g, o, l, in, now);
		for (int i = 0; i < o.cards.size(); i++) {
			Card c = o.cards.get(i);
			// dealt one after another from below, turning straight as it arrives
			float t = calm ? 1 : Mth.clamp((now - o.dealtAt - i * 45) / 320f, 0, 1), k = t - 1;
			if (t <= 0) continue;
			if (i >= o.dealtSounds) {
				o.dealtSounds = i + 1;
				ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 0.5f, 0.9f + 0.08f * i);
			}
			float e = calm ? 1 : 1 + 2.4f * k * k * k + 1.4f * k * k;
			int y = cardY(l, i);
			float dx = 0, dy = (1 - e) * (height - y + 20), turn = (1 - e) * (i % l.cols - (l.cols - 1) / 2f) * 10, size = 1;
			if (o.popped >= 0 && i != o.popped) {
				dy += gone * gone * (height - y + 30);
				turn += gone * (i % 2 == 0 ? -14 : 14);
			} else if (i == o.popped) {
				float u = (now - o.poppedAt) / 110f;
				if (u >= 1) continue;
				size = 1 + 0.16f * u;
			} else {
				if (i == o.shaken && now - o.shakeAt < 260 && !calm) dx = 3 * Mth.sin((now - o.shakeAt) / 18f) * (1 - (now - o.shakeAt) / 260f);
				if (i == hover || i == o.armed) {
					dy -= l.big ? 4 : 2;
					size = 1.04f;
				}
			}
			g.pose().pushPose();
			g.pose().translate(cardX(l, i) + l.cw / 2f + dx, y + l.ch / 2f + dy, i == hover ? 60 : 0);
			g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
			g.pose().scale(size, size, 1);
			card(g, o, l, c, i, i == hover, now, calm);
			g.pose().popPose();
		}
		if (in <= 0.05f) return;
		if (!l.big) detail(g, o, l, hover, in);
		foot(g, o, l, mouseX, mouseY, in);
	}

	private void head(GuiGraphics g, Offer o, Layout l, float in, long now) {
		TrialHud.text(g, font, o.title, width / 2f, l.top, 1, HudColors.argb(in, GOLD));
		String line;
		int rgb = 0xD6D3E4;
		if (!o.note.isEmpty() || !o.hint.isEmpty()) {
			line = o.note.isEmpty() ? o.hint : o.note;
			rgb = 0xFF7A6A;
		} else if (o.armed >= 0) {
			line = "Click " + o.cards.get(o.armed).name + " again to switch for " + o.price + " Aura.";
			rgb = 0xFFE08A;
		} else if (o.price > 0) line = "Switching costs " + o.price + " Aura. You have " + o.aura + ".";
		else line = !o.branch ? "Free, for the rest of this run." : "Your first pick is free.";
		float fit = Math.min(0.75f, (width - 12f) / font.width(line));
		TrialHud.text(g, font, line, width / 2f, l.top + 13, fit, HudColors.argb(in, rgb));
		if (!o.wave || o.length <= 0) return;
		long left = Math.max(0, o.until - now);
		int half = Math.round(60 * Mth.clamp(left / (float) o.length, 0, 1)), y = l.top + 24;
		g.fill(width / 2 - 60, y, width / 2 + 60, y + 2, HudColors.argb(0.6f * in, 0x2A2838));
		g.fill(width / 2 - half, y, width / 2 + half, y + 2, HudColors.argb(in, left < 5000 ? 0xFF5A4A : GOLD));
	}

	private void card(GuiGraphics g, Offer o, Layout l, Card c, int i, boolean hover, long now, boolean calm) {
		int cw = l.cw, ch = l.ch, x = -cw / 2, y = -ch / 2;
		boolean armed = i == o.armed, bright = hover || armed;
		int rgb = c.state == LOCKED ? HudColors.mix(c.rgb, 0x3A3846, 0.6f) : c.rgb;
		if (i == o.popped) {
			g.fill(x, y, x + cw, y + ch, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.7f));
			return;
		}
		g.fill(x + 1, y + 1, x + cw - 1, y + ch - 1, 0xFF100F19);
		g.fillGradient(x + 2, y + 2, x + cw - 2, y + (l.big ? 46 : 30), 0xFF000000 | HudColors.mix(0x100F19, rgb, bright ? 0.5f : 0.3f), 0xFF100F19);
		TrialHud.outline(g, x, y, cw, ch, 0xFF000000 | (bright ? HudColors.mix(rgb, 0xFFFFFF, 0.5f) : rgb));
		if (bright || c.state == YOURS) TrialHud.outline(g, x - 2, y - 2, cw + 4, ch + 4, HudColors.argb(0.8f, c.state == YOURS && !bright ? 0x6BE08A : rgb));
		float iconScale = l.big ? 1.75f : 1.125f;
		g.pose().pushPose();
		g.pose().translate(0, y + (l.big ? 23 : 14) + (calm || c.state == LOCKED ? 0 : 1.2f * Mth.sin(now / 420f + i * 2)), 10);
		g.pose().scale(iconScale, iconScale, 1);
		g.renderFakeItem(c.icon, -8, -8);
		g.pose().popPose();
		int nameY = y + (l.big ? 46 : 29);
		float fit = Math.min(l.big ? 1 : 0.875f, (cw - 8f) / font.width(c.name));
		TrialHud.text(g, font, c.name, 0, nameY - 4 * fit, fit, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.35f));
		float subFit = Math.min(l.big ? 0.625f : 0.5625f, (cw - 6f) / Math.max(1, font.width(c.sub)));
		TrialHud.text(g, font, c.sub, 0, nameY + (l.big ? 7 : 6), subFit, 0xFFA9A3BF);
		if (l.big) text(g, lines(c.text, cw - 10, l.textScale), y + 62, l.textScale, 0xFFD6D3E4);
		String tag = armed ? "Again: " + o.price : c.state == YOURS ? "Yours" : c.state == LOCKED ? "" : i < 9 ? "[" + (i + 1) + "]" : "";
		int tagColor = armed ? 0xFFFFE08A : c.state == YOURS ? 0xFF6BE08A : hover ? 0xFFFFFFFF : 0xFF8C86A4;
		if (!tag.isEmpty()) TrialHud.text(g, font, tag, 0, y + ch - (l.big ? 11 : 10), l.big ? 0.75f : 0.625f, tagColor);
	}

	/** Centred lines around x = 0. */
	private void text(GuiGraphics g, List<FormattedCharSequence> lines, float y, float s, int color) {
		g.pose().pushPose();
		g.pose().translate(0, y, 0);
		g.pose().scale(s, s, 1);
		for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, i * 9, color, false);
		g.pose().popPose();
	}

	/** Under small cards: the one under the mouse (else the one you clicked, else yours) in full. */
	private void detail(GuiGraphics g, Offer o, Layout l, int hover, float in) {
		int show = hover >= 0 ? hover : o.armed;
		for (int i = 0; show < 0 && i < o.cards.size(); i++) if (o.cards.get(i).state == YOURS) show = i;
		Card c = o.cards.get(Math.max(0, show));
		int w = Math.min(350, width - 12), x = (width - w) / 2, y = l.detailY;
		g.fill(x + 1, y + 1, x + w - 1, y + DETAIL_H - 1, HudColors.argb(0.94f * in, 0x100F19));
		TrialHud.outline(g, x, y, w, DETAIL_H, HudColors.argb(0.8f * in, c.rgb));
		TrialHud.text(g, font, c.name + " · " + c.sub, width / 2f, y + 5, Math.min(0.75f, (w - 10f) / font.width(c.name + " · " + c.sub)), HudColors.argb(in, HudColors.mix(c.rgb, 0xFFFFFF, 0.35f)));
		float s = 0.75f;
		List<FormattedCharSequence> lines = lines(c.text, w - 12, s);
		while (lines.size() * 9 * s > DETAIL_H - 18 && s > 0.5f) {
			s -= 0.0625f;
			lines = lines(c.text, w - 12, s);
		}
		g.pose().pushPose();
		g.pose().translate(width / 2f, 0, 0);
		text(g, lines, y + 15, s, HudColors.argb(in, 0xD6D3E4));
		g.pose().popPose();
	}

	private void foot(GuiGraphics g, Offer o, Layout l, int mouseX, int mouseY, float in) {
		if (o.rollLeft >= 0) {
			int[] b = rollButton(l);
			boolean hover = overRoll(l, mouseX, mouseY);
			int rgb = o.rollArmed ? 0xFFE08A : 0x6BE08A;
			g.fill(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + b[3] - 1, HudColors.argb(in, HudColors.mix(0x100F19, rgb, hover ? 0.4f : 0.2f)));
			TrialHud.outline(g, b[0], b[1], b[2], b[3], HudColors.argb(in, hover ? 0xFFFFFF : rgb));
			String label = o.rollPrice == 0 ? "Roll a random aura - free" : o.rollArmed ? "Click again to roll for " + o.rollPrice : "Roll a new aura - " + o.rollPrice + " Aura";
			TrialHud.text(g, font, label, width / 2f, b[1] + 5, 0.75f, HudColors.argb(in, 0xFFFFFF));
			return;
		}
		TrialHud.text(g, font, o.wave ? "Esc: keep what you have" : "Esc: close", width / 2f, l.footY + 2, 0.625f, HudColors.argb(0.8f * in, 0xB9B2CC));
	}

	// ---------------------------------------------------------------
	// The window
	// ---------------------------------------------------------------

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		Offer o = offer;
		if (o != null && o.popped >= 0) {
			long since = System.currentTimeMillis() - o.poppedAt;
			if (!o.wave && since > POP) offer = null;
			// the server answers a pick with the next cards or a close; neither came = refused, so ask again
			else if (o.wave && since > 2000) {
				o.popped = o.armed = -1;
				o.dealtAt = System.currentTimeMillis();
			}
		}
		if (offer == null) super.onClose();
	}

	@Override
	public void onClose() {
		if (offer != null && offer.wave && offer.popped < 0) WildMagicScreen.command("aura arena match aura keep");
		offer = null;
		super.onClose();
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (button != 0 || offer == null) return true;
		Layout l = layout();
		if (overRoll(l, x, y)) roll();
		else choose(over(l, x, y));
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) {
			choose(key - InputConstants.KEY_1);
			return true;
		}
		if (minecraft != null && minecraft.options.keyChat.matches(key, scan)) {
			minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	/** Every client tick (ChoiceTicker: a Screen can't subscribe itself, the server would load the class and crash). */
	static void clientTick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) offer = null;
		if (offer == null || mc.screen != null) return;
		// the chat or an inventory was in the way: the break's cards come back, the others are done with
		if (offer.wave) mc.setScreen(new ChoiceScreen());
		else offer = null;
	}
}
