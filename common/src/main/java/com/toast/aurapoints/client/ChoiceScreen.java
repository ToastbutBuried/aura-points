package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * CLIENT ONLY. Your auras or your aura's branches as cards (5.89.0, FxPacket.CHOICE from menu/AuraCards). One card at a time
 * (5.91.0): it stands up front, alive, and the next ones look out behind it; scroll, the arrow keys or a click on them turn
 * the wheel. Rolling a new aura is a button of its own below ({@link RollDeck}). Anything that costs Aura wants a second
 * click. In the break after a Wave Survival boss the cards have a time limit, come back after the chat or an inventory, and
 * Esc keeps what you have.
 */
public final class ChoiceScreen extends Screen {

	private static final char FIELD = '\u001F', CARD = '\u001E';
	private static final int GOLD = WildMagicSpinner.GOLD;
	/** How far the cards beside the front one stand, and the gap between two dots. */
	private static final int SIDE = 64, DOT = 9;
	private static final long POP = 380;

	/** One offer: what the server sent, and how far you are with it. */
	private static final class Offer {
		boolean branch, wave;
		int aura, price, rollPrice, rollLeft = -1;
		String hint = "", title = "";
		final List<AuraCard> cards = new ArrayList<>();
		long dealtAt, until, length, poppedAt, shakeAt, rollAt;
		int popped = -1, armed = -1, shaken = -1;
		/** The card in front, counted on when the wheel goes round; {@code pos} follows it. */
		int at;
		float pos;
		/** The line above the card after a click that did nothing. */
		String note = "";

		/** Enough cards for a wheel without an end. */
		boolean round() {
			return cards.size() >= 5;
		}
	}

	private static Offer offer;
	private double scrolled;
	private long lastFrame;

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
					AuraCard c = AuraCard.of(one, o.branch ? held : null);
					if (c != null) o.cards.add(c);
				}
				if (o.cards.isEmpty()) return;
				// the first card you see is your own
				for (int i = 0; i < o.cards.size(); i++) if (o.cards.get(i).state() == AuraCard.YOURS) o.at = i;
				o.pos = o.at;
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

	/** The middle of the front card. */
	private int cardY() {
		return Math.max(AuraCard.H / 2 + 22, height / 2 - 8);
	}

	private int dotsY() {
		return cardY() + AuraCard.H / 2 + 9;
	}

	private int[] rollButton() {
		return new int[]{width / 2 - 62, dotsY() + 8, 124, 15};
	}

	private boolean overRoll(double mx, double my) {
		int[] b = rollButton();
		return offer.rollLeft >= 0 && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
	}

	/** The number of the card in front. */
	private static int shown() {
		return Math.floorMod(offer.at, offer.cards.size());
	}

	private static void move(int by) {
		if (offer == null || offer.popped >= 0) return;
		int to = offer.round() ? offer.at + by : Mth.clamp(offer.at + by, 0, offer.cards.size() - 1);
		if (to == offer.at) return;
		offer.at = to;
		offer.armed = -1;
		offer.note = "";
		ClientSounds.ui(AuraSounds.UI_CARD_SLIDE.value(), 0.7f, 0.95f + 0.1f * (Math.floorMod(to, 3)));
	}

	/** Turns the wheel to card {@code i}, the short way round. */
	private static void show(int i) {
		int n = offer.cards.size(), by = i - shown();
		if (offer.round() && Math.abs(by) > n / 2) by -= Integer.signum(by) * n;
		move(by);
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
		AuraCard c = o.cards.get(i);
		if (c.state() == AuraCard.YOURS) {
			if (!o.wave) {
				onClose();
				return;
			}
			// keeping the aura leads on to its branches; keeping the branch ends it
			pop(i, o.branch ? "aura arena match aura keep" : "aura arena match aura " + c.id());
			return;
		}
		if (c.state() == AuraCard.LOCKED) {
			refuse(i, !o.hint.isEmpty() ? o.hint : "You never had " + c.name() + ": only a roll can give it.");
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
		pop(i, o.branch ? "aura branch " + c.id() : o.wave ? "aura arena match aura " + c.id() : "aura switch " + c.id());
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
		if (offer.rollLeft == 0) {
			refuse(-1, "You've had every aura: there is nothing left to roll.");
			return;
		}
		if (offer.aura < offer.rollPrice) {
			refuse(-1, "A reroll costs " + offer.rollPrice + " Aura, you have " + offer.aura + ".");
			return;
		}
		if (System.currentTimeMillis() - offer.rollAt < 1500) return;
		// looking at the deck is free: the Aura goes when a card is pulled. The deck takes this window's place when it comes.
		offer.rollAt = System.currentTimeMillis();
		ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
		WildMagicScreen.command("aura roll deck");
	}

	private void pop(int i, String command) {
		offer.popped = i;
		offer.poppedAt = System.currentTimeMillis();
		ClientSounds.ui(AuraSounds.WAVE_BLESSING_PICK.value(), 0.9f, 1.1f);
		BlessingPicker.burst(width / 2 - AuraCard.W / 2, cardY() - AuraCard.H / 2, AuraCard.W, AuraCard.H, offer.cards.get(i).rgb());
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
		float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		boolean calm = AuraClientConfig.calm();
		o.pos = calm ? o.at : o.at + (o.pos - o.at) * (float) Math.exp(-13 * dt);
		float gone = o.popped < 0 ? 0 : Mth.clamp((now - o.poppedAt) / (float) POP, 0, 1), in = Mth.clamp((now - o.dealtAt) / 250f, 0, 1) * (1 - gone);
		// the front card comes up from below, the others slide out from behind it
		float k = (calm ? 1 : Mth.clamp((now - o.dealtAt) / 340f, 0, 1)) - 1, up = 1 + 2.4f * k * k * k + 1.4f * k * k, spread = calm ? 1 : CardArt.smooth((now - o.dealtAt - 220) / 320f);
		CardArt.Pen pen = AuraCard.pen(g);
		int cy = cardY(), n = o.cards.size(), middle = Math.round(o.pos);
		List<Integer> seen = new ArrayList<>();
		for (int at = middle - 2; at <= middle + 2; at++) if ((o.round() || at >= 0 && at < n) && Math.abs(at - o.pos) <= 1.95f) seen.add(at);
		// the nearest last, each a whole card (icon and shade included) in front of the one before
		seen.sort(Comparator.comparingDouble(at -> -Math.abs(at - o.pos)));
		for (int rank = 0; rank < seen.size(); rank++) {
			int at = seen.get(rank);
			float d = at - o.pos, a = Math.abs(d);
			int i = Math.floorMod(at, n);
			boolean front = i == shown() && a < 0.6f;
			// a wheel seen from the front: past the neighbours the cards go back behind them
			float x = Math.signum(d) * (a <= 1 ? SIDE * Mth.sin(a * Mth.HALF_PI) : SIDE - (a - 1) * 34) * spread, y = 9 * Math.min(1, a) + 5 * Math.max(0, a - 1), size = 1 - 0.2f * Math.min(1, a) - 0.14f * Math.max(0, a - 1), turn = 3 * Mth.clamp(d, -1, 1) * spread;
			y += (1 - up) * (height - cy + AuraCard.H);
			if (front && !calm) y += 1.4f * Mth.sin(now / 560f);
			if (o.popped >= 0) {
				if (i != o.popped) {
					y += gone * gone * (height - cy + AuraCard.H);
					turn += gone * 16 * Math.signum(d);
				} else {
					float u = (now - o.poppedAt) / 110f;
					if (u >= 1) continue;
					size *= 1 + 0.14f * u;
				}
			} else if (i == o.shaken && now - o.shakeAt < 260 && !calm) x += 3 * Mth.sin((now - o.shakeAt) / 18f) * (1 - (now - o.shakeAt) / 260f);
			else if (i == o.armed && front) size *= calm ? 1.03f : 1.03f + 0.01f * Mth.sin(now / 110f);
			g.pose().pushPose();
			g.pose().translate(width / 2f + x, cy + y, 200 * rank);
			g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
			g.pose().scale(size, size, 1);
			float lookX = front && !calm ? Mth.clamp((mouseX - width / 2f) / 120f, -1, 1) : 0, lookY = front && !calm ? Mth.clamp((mouseY - cy) / 120f, -1, 1) : 0;
			face(g, pen, o, i, 1 - Math.min(1, a), lookX, lookY);
			AuraCard.veil(g, pen, i == o.popped ? HudColors.argb((now - o.poppedAt) / 70f, HudColors.mix(o.cards.get(i).rgb(), 0xFFFFFF, 0.7f)) : HudColors.argb(0.42f * Math.min(1, a), 0x08070E));
			g.pose().popPose();
		}
		if (in <= 0.05f) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 1200);
		head(g, o, in, now);
		dots(g, pen, o, in);
		foot(g, o, mouseX, mouseY, in, now);
		g.pose().popPose();
	}

	private void face(GuiGraphics g, CardArt.Pen pen, Offer o, int i, float bright, float lookX, float lookY) {
		AuraCard c = o.cards.get(i);
		boolean armed = i == o.armed, button = c.state() == AuraCard.PICK;
		String tag = switch (c.state()) {
			case AuraCard.YOURS -> o.wave ? "Keep this one" : o.branch ? "Your branch" : "Your aura";
			case AuraCard.LOCKED -> o.hint.isEmpty() ? "Only a roll can give it" : "";
			default -> armed ? "Click again: " + o.price + " Aura" : o.price > 0 ? "Switch: " + o.price + " Aura" : "Choose";
		};
		c.draw(g, pen, font, bright, tag, armed ? 0xFFC93A : c.state() == AuraCard.YOURS ? 0x6BE08A : c.state() == AuraCard.LOCKED ? 0xA9A3BF : c.rgb(), button, lookX, lookY);
	}

	private void head(GuiGraphics g, Offer o, float in, long now) {
		int y = cardY() - AuraCard.H / 2 - 15;
		String line = !o.note.isEmpty() ? o.note : !o.hint.isEmpty() ? o.hint : o.title;
		float fit = Math.min(line.equals(o.title) ? 0.875f : 0.75f, (width - 12f) / font.width(line));
		TrialHud.text(g, font, line, width / 2f, y, fit, HudColors.argb(in, line.equals(o.title) ? GOLD : 0xFF7A6A));
		if (!o.wave || o.length <= 0) return;
		long left = Math.max(0, o.until - now);
		int half = Math.round(52 * Mth.clamp(left / (float) o.length, 0, 1));
		g.fill(width / 2 - 52, y - 5, width / 2 + 52, y - 3, HudColors.argb(0.6f * in, 0x2A2838));
		g.fill(width / 2 - half, y - 5, width / 2 + half, y - 3, HudColors.argb(in, left < 5000 ? 0xFF5A4A : GOLD));
	}

	/** A gem per card in its color, the one in front larger. */
	private void dots(GuiGraphics g, CardArt.Pen pen, Offer o, float in) {
		int n = o.cards.size();
		if (n < 2) return;
		for (int i = 0; i < n; i++) {
			AuraCard c = o.cards.get(i);
			float away = Math.abs(Mth.positiveModulo(o.pos - i + n / 2f, n) - n / 2f), near = Math.max(0, 1 - away), r = 2.4f + 1.6f * near, x = width / 2f + (i - (n - 1) / 2f) * DOT, y = dotsY();
			int color = HudColors.argb(in * (0.8f + 0.2f * near), c.state() == AuraCard.LOCKED ? HudColors.mix(c.rgb(), 0x5A586A, 0.6f) : HudColors.mix(c.rgb(), 0xFFFFFF, 0.35f * near));
			pen.quad(x, y - r, color, x - r, y, color, x, y + r, color, x + r, y, color);
		}
	}

	private void foot(GuiGraphics g, Offer o, int mouseX, int mouseY, float in, long now) {
		int y = dotsY() + 9;
		if (o.rollLeft >= 0) {
			int[] b = rollButton();
			boolean on = o.rollLeft > 0, hover = on && overRoll(mouseX, mouseY);
			int rgb = on ? 0x6BE08A : 0x6A6678;
			g.fill(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + b[3] - 1, HudColors.argb(0.94f * in, HudColors.mix(0x100F19, rgb, hover ? 0.45f : on ? 0.22f : 0.12f)));
			TrialHud.outline(g, b[0], b[1], b[2], b[3], HudColors.argb(in, hover ? 0xFFFFFF : rgb));
			String label = !on ? "You've had every aura" : o.rollPrice == 0 ? "Roll an aura: free" : "Roll a new aura: " + o.rollPrice + " Aura";
			TrialHud.text(g, font, label, width / 2f, b[1] + 5, Math.min(0.75f, (b[2] - 8f) / font.width(label)), HudColors.argb(in, on ? 0xFFFFFF : 0x9A96A8));
			y += 18;
		}
		if (y > height - 6) return;
		String line = "Scroll to look through" + (o.wave ? " · Esc: keep what you have" : o.price > 0 || o.rollPrice > 0 ? " · You have " + o.aura + " Aura" : "");
		float fit = Math.min(0.5625f, (width - 12f) / font.width(line));
		int half = Mth.ceil(font.width(line) * fit / 2) + 4;
		if (in > 0.9f) TrialHud.backing(g, width / 2 - half, y - 2, 2 * half, 9);
		TrialHud.text(g, font, line, width / 2f, y, fit, HudColors.argb(in, 0xD6D1E4));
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
		if (overRoll(x, y)) {
			roll();
			return true;
		}
		double dx = x - width / 2.0, dy = y - cardY();
		if (Math.abs(dy) <= AuraCard.H / 2.0 + 4) {
			if (Math.abs(dx) <= AuraCard.W / 2.0) choose(shown());
			else if (Math.abs(dx) <= SIDE + AuraCard.W * 0.42) move(dx < 0 ? -1 : 1);
		} else if (Math.abs(y - dotsY()) <= 5) {
			int i = (int) Math.round((x - width / 2.0) / DOT + (offer.cards.size() - 1) / 2.0);
			if (i >= 0 && i < offer.cards.size()) show(i);
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		// touchpads send crumbs: a card per whole step
		scrolled += dy != 0 ? dy : dx;
		while (Math.abs(scrolled) >= 1) {
			move(scrolled > 0 ? -1 : 1);
			scrolled -= Math.signum(scrolled);
		}
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (offer != null) {
			if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) {
				if (key - InputConstants.KEY_1 < offer.cards.size()) show(key - InputConstants.KEY_1);
				return true;
			}
			if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
				move(-1);
				return true;
			}
			if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
				move(1);
				return true;
			}
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE) {
				choose(shown());
				return true;
			}
			if (key == InputConstants.KEY_R && offer.rollLeft >= 0) {
				roll();
				return true;
			}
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

	/** The roll's deck takes over. */
	static void handOver() {
		offer = null;
	}
}
