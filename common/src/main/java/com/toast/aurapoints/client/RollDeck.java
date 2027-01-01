package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * CLIENT ONLY. Rolling an aura as a card trick (5.91.0, FxPacket.ROLL from menu/AuraRoll). The deck is shuffled and fanned
 * out face down; the card under the mouse (or the scroll wheel) stands up, and holding the button pulls it out. It flies to
 * the middle, cracks with light, turns over into pure white, and only when the light breaks off does the aura show. Last, the
 * other cards turn over too. Only the server knows what lies where until the card is yours.
 * Every card has one place that glides from phase to phase ({@link Glide}), so nothing jumps or is swapped (5.92.0).
 * Reduced motion: no shuffle, shaking or flying, and the flash is weak.
 */
public final class RollDeck extends Screen {

	private static final char FIELD = '\u001F';
	/** Shuffling and fanning out, then (from the pulled card) the flip, the face and the others; AuraRoll.REVEAL_TICKS is the same time. */
	private static final int INTRO = 1450, CRACK = 380, FLIP = 1500, FLIPPED = 1900, REVEAL = 2500, OTHERS = REVEAL + 900, CLOSE = 380;
	/** How long the light takes to break off the card, and to open the picture behind it. */
	private static final int BREAK = 420, OPEN = 620;
	/** How long a card is pulled, its size in the fan and in the row at the end. */
	private static final float PULL_SECONDS = 0.7f, SMALL = 0.52f;
	private static final int MINI_W = 20, MINI_H = 28;
	/** Before the card is pulled. */
	private static final double NOT_YET = -1e9;
	private static final int GOLD = WildMagicSpinner.GOLD, LIGHT = 0xFFFBE8;

	/** Where a card is. */
	private static final class Lying {
		final Glide x = new Glide(0), y = new Glide(0), turn = new Glide(0), size = new Glide(SMALL);

		void follow(float[] to, float dt) {
			x.follow(to[0], dt);
			y.follow(to[1], dt);
			turn.follow(to[2], dt);
			size.follow(to[3], dt);
		}

		void glide(float[] to, float quick, float dt) {
			x.to(to[0], quick, dt);
			y.to(to[1], quick, dt);
			turn.to(to[2], quick, dt);
			size.to(to[3], quick, dt);
		}
	}

	private static final class Deck {
		int size, price, have;
		boolean preview;
		final double openedAt = AuraCard.now();
		/** The cards the wheel left on the screen: they become the first ones of the deck. */
		List<ChoiceScreen.Dealt> from = List.of();
		Lying[] cards;
		int at;
		/** Glides after {@link #at}; the whole fan is a function of it. */
		final Glide pos = new Glide(0);
		float pull;
		boolean holding;
		/** Pulled, and since when the server is asked. */
		double sentAt;
		int drawn = -1;
		/** The trick's own time since the pull, and the moment the server drew the card. */
		double clock = NOT_YET, drawnAt;
		/** Until then the fan glides back after a refusal. */
		double settling;
		boolean hurry, kicked;
		double shakeAt = NOT_YET, closedAt;
		final List<AuraType> order = new ArrayList<>();
		AuraCard card;
		AuraType aura;
		String note = "";
		int cues;
		int ticks;

		/** The card that is (being) pulled. */
		int mine() {
			return drawn >= 0 ? drawn : at;
		}

		boolean pulled() {
			return clock >= 0;
		}
	}

	private static Deck deck;
	private double lastFrame;
	private double scrolled, mouseX = Double.NaN, mouseY;
	/** Scrolled or keyed: the mouse only counts again once it really moves. */
	private boolean mouseWaits;

	private RollDeck() {
		super(Component.literal("Roll"));
	}

	/** From ScreenFx. */
	public static void onPacket(int value, String text) {
		String[] f = text.split(String.valueOf(FIELD), -1);
		Minecraft mc = Minecraft.getInstance();
		if (f[0].equals("deck") && f.length >= 5) {
			Deck d = new Deck();
			d.size = Mth.clamp(number(f[1]), 1, 64);
			d.price = number(f[2]);
			d.have = number(f[3]);
			d.preview = f[4].equals("1");
			d.at = d.size / 2;
			d.pos.set(d.at);
			d.cards = new Lying[d.size];
			for (int i = 0; i < d.size; i++) d.cards[i] = new Lying();
			d.from = ChoiceScreen.handOver();
			deck = d;
			if (!(mc.screen instanceof DeathScreen)) mc.setScreen(new RollDeck());
		} else if (f[0].equals("drawn") && f.length >= 4 && deck != null) {
			Deck d = deck;
			for (String id : f[2].split(",")) d.order.add(AuraType.byId(id));
			d.card = AuraCard.of(f[3], null);
			if (d.card == null || d.order.size() != d.size) {
				deck = null;
				return;
			}
			d.drawn = Mth.clamp(number(f[1]), 0, d.size - 1);
			d.aura = AuraType.byId(d.card.id());
			d.at = d.drawn;
			d.drawnAt = AuraCard.now() + value * 50L - REVEAL;
		}
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	// ---------------------------------------------------------------
	// Choosing a card
	// ---------------------------------------------------------------

	private static boolean choosing() {
		double now = AuraCard.now();
		return deck != null && deck.closedAt == 0 && deck.drawn < 0 && deck.sentAt == 0 && now > deck.settling && now - deck.openedAt > (AuraClientConfig.calm() ? 300 : INTRO);
	}

	private int fanY() {
		return Math.round(height * 0.6f);
	}

	private float gap() {
		return Math.min(27, (width - 100f) / Math.max(1, deck.size - 1));
	}

	/** How far the cards beside the chosen one are pushed away; it grows softly from nothing. */
	private static float push(float d) {
		return 17 * d / Mth.sqrt(d * d + 0.3f);
	}

	private static void look(int i) {
		i = Mth.clamp(i, 0, deck.size - 1);
		if (i == deck.at || !choosing() || deck.holding) return;
		deck.at = i;
		deck.note = "";
		ClientSounds.ui(AuraSounds.UI_CARD_SLIDE.value(), 0.7f, 0.85f + 0.35f * i / deck.size);
	}

	/** The card at this place as the fan lies around the chosen one, or -1 away from it. The one you are on holds on a little. */
	private int over(double x, double y) {
		if (y < fanY() - 72 || y > fanY() + 62) return -1;
		float mid = (deck.size - 1) / 2f, reach = (float) Math.abs(x - width / 2.0);
		if (reach > mid * gap() + 17 + 34) return -1;
		int best = -1;
		double least = 1e9;
		for (int i = 0; i < deck.size; i++) {
			double away = Math.abs(x - width / 2.0 - (i - mid) * gap() - push(i - deck.at)) - (i == deck.at ? 5 : 0);
			if (away < least) {
				least = away;
				best = i;
			}
		}
		return best;
	}

	private void hold() {
		if (!choosing()) return;
		if (deck.have < deck.price) {
			deck.note = "A reroll costs " + deck.price + " Aura, you have " + deck.have + ".";
			deck.shakeAt = AuraCard.now();
			ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.6f, 0.6f);
			return;
		}
		deck.holding = true;
		deck.note = "";
	}

	private void letGo() {
		if (deck == null || !deck.holding) return;
		deck.holding = false;
		if (deck.sentAt == 0) deck.note = "Keep holding to pull the card out.";
	}

	// ---------------------------------------------------------------
	// Where every card belongs
	// ---------------------------------------------------------------

	/** 1 for the chosen card, 0 for all but its neighbours, and everything between while the fan moves on. */
	private static float lift(Deck d, int i) {
		float a = Math.abs(i - d.pos.at);
		return a >= 1 ? 0 : 0.5f + 0.5f * Mth.cos(a * Mth.PI);
	}

	/** In the open fan: x, y, turn, size. */
	private float[] fanned(Deck d, int i, double now, boolean calm) {
		float mid = (d.size - 1) / 2f, off = i - mid, side = mid < 1 ? 0 : off / mid, lift = lift(d, i), pull = i == d.mine() ? CardArt.smooth(d.pull) : 0;
		return new float[]{width / 2f + off * gap() + push(i - d.pos.at),
				fanY() + 17 * side * side - 25 * lift - 32 * pull + (calm ? 0 : 1.6f * Mth.sin((float) (now / 590 % (Math.PI * 2)) - i * 0.55f)),
				13 * side * (1 - lift), SMALL * (1 + 0.16f * lift + 0.08f * pull)};
	}

	/** On the way there: from the wheel (or from below) onto one stack, riffled twice, then the fan. */
	private float[] dealt(Deck d, int i, double now, double open, boolean calm) {
		float[] to = fanned(d, i, now, calm);
		if (open >= INTRO + 400) return to;
		float mid = (d.size - 1) / 2f, cx = width / 2f, by = fanY();
		ChoiceScreen.Dealt was = was(d, i);
		float in = CardArt.smooth((float) (open - (was != null ? 0 : 60 + i * 9)) / 400);
		float x = cx + (i - mid) * 0.5f, y = by - 14 - i * 0.6f, turn = 0;
		for (int r = 0; r < 2; r++) {
			float u = Mth.clamp((float) (open - 430 - r * 270 - (i % 4) * 14) / 300, 0, 1), k = Mth.sin(u * Mth.PI), side = (i + r) % 2 == 0 ? -1 : 1;
			k *= k;
			x += side * 32 * k;
			turn += side * 15 * k;
			y -= 10 * k * (i % 3 - 1);
		}
		x = Mth.lerp(in, was != null ? was.x() : cx + (i - mid) * 6, x);
		y = Mth.lerp(in, was != null ? was.y() : height + 60, y);
		float size = Mth.lerp(in, was != null ? was.size() : SMALL, SMALL), fan = CardArt.smooth((float) (open - 1000 - i * 12) / 400);
		return new float[]{Mth.lerp(fan, x, to[0]), Mth.lerp(fan, y, to[1]), Mth.lerp(fan, turn, to[2]), Mth.lerp(fan, size, to[3])};
	}

	/** The wheel's card that became this one, or null: they lie on top. */
	private static ChoiceScreen.Dealt was(Deck d, int i) {
		int k = i - (d.size - d.from.size());
		return k < 0 || k >= d.from.size() ? null : d.from.get(k);
	}

	private float rowStep(Deck d) {
		return Math.min(25, (width - 16f) / d.size);
	}

	/** In the row along the bottom, where the others wait to turn over. */
	private float[] row(Deck d, int i) {
		float step = rowStep(d);
		return new float[]{width / 2f + (i - (d.size - 1) / 2f) * step, height - 22, 0, Math.min(MINI_W, step - 2) / AuraCard.W};
	}

	/** Moves every card on by one frame. */
	private void move(Deck d, float dt, double now, double open, boolean calm) {
		if (calm) d.pos.set(d.at);
		else d.pos.to(d.at, 17, dt);
		int mine = d.mine();
		for (int i = 0; i < d.size; i++) {
			Lying c = d.cards[i];
			if (d.closedAt > 0) {
				if (i == mine && d.pulled()) c.glide(new float[]{width / 2f, height - 30, 0, 0.06f}, 13, dt);
				else c.glide(new float[]{c.x.at, height + 90, c.turn.at, c.size.at}, 11, dt);
			} else if (d.pulled() && i == mine) {
				float heat = heat(d);
				float[] to = {width / 2f, height / 2f + 2, 0, d.clock < FLIP ? 0.94f * (1 + 0.08f * heat) : 1};
				if (calm) c.follow(to, dt);
				else {
					if (d.clock >= REVEAL && !d.kicked) {
						// the light gives it a push
						d.kicked = true;
						c.size.speed += 6;
					}
					c.glide(to, d.clock < REVEAL ? 8.5f : 13, dt);
				}
			} else if (d.pulled()) {
				// the others go down one after another, those next to the gap first
				float[] to = d.clock > 45 * Math.abs(i - mine) ? row(d, i) : fanned(d, i, now, calm);
				if (calm) c.follow(to, dt);
				else c.glide(to, 7.5f, dt);
			} else if (now < d.settling) c.glide(fanned(d, i, now, calm), 11, dt);
			else c.follow(dealt(d, i, now, open, calm), dt);
		}
	}

	private static float heat(Deck d) {
		return CardArt.smooth((float) (d.clock - CRACK) / (FLIP - CRACK));
	}

	/** The trick's time: it starts with the pull, waits in the cracks for the server and is back in step with it before the flip. */
	private static void time(Deck d, float dt, double now) {
		if (d.closedAt > 0 || d.drawn < 0 && d.sentAt == 0) return;
		double ms = dt * 1000, real = now - d.drawnAt;
		if (d.hurry && d.clock < FLIP) d.clock = Math.min(FLIP, d.clock + ms * 5);
		else if (d.sentAt == 0 && !d.hurry) d.clock = real;
		else if (d.drawn < 0) d.clock += ms * (d.clock < 900 ? 1 : Math.max(0, (FLIP - 120 - d.clock) / (FLIP - 120 - 900)));
		else if (d.hurry || d.clock > FLIP) d.clock += ms;
		else d.clock += ms * Mth.clamp(1 + (real - d.clock) / 350, 0.4, 1.8);
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		// own, darker background below
	}

	/** Runs something once when the pulled card is this far. */
	private static boolean cue(int bit, boolean when) {
		if (!when || (deck.cues & 1 << bit) != 0) return false;
		deck.cues |= 1 << bit;
		return true;
	}

	private static float ease(float u) {
		u = 1 - Mth.clamp(u, 0, 1);
		return 1 - u * u * u;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		Deck d = deck;
		if (d == null) return;
		double now = AuraCard.now();
		float dt = lastFrame == 0 ? 0 : (float) Math.min(0.1, (now - lastFrame) / 1000), t = AuraCard.time();
		lastFrame = now;
		boolean calm = AuraClientConfig.calm();
		double open = now - d.openedAt + (calm ? INTRO + 400 : 0);
		time(d, dt, now);
		pull(d, dt);
		move(d, dt, now, open, calm);
		cues(d, open, calm);

		double c = d.clock;
		float gone = d.closedAt == 0 ? 0 : Mth.clamp((float) (now - d.closedAt) / CLOSE, 0, 1), in = Math.min(1, (float) (now - d.openedAt) / 300) * (1 - gone);
		background(g, d, t, in, calm);
		others(g, d, t, now, open, calm);
		if (d.pulled()) pulled(g, d, t, calm);

		g.pose().pushPose();
		g.pose().translate(0, 0, 900);
		texts(g, d, now, open, 1 - gone);
		// the light that fills the screen: white as the card turns, then once more in the aura's color
		if (c > FLIP && gone == 0) {
			float up = CardArt.smooth((float) (c - FLIP) / 200), first = up * Math.max(0.16f, 1 - 0.84f * CardArt.smooth((float) (c - FLIP - 200) / 480)), second = 1 - (float) (c - REVEAL) / 480;
			float flash = AuraClientConfig.flash();
			if (c < REVEAL) g.fill(0, 0, width, height, HudColors.argb(0.8f * first * flash, 0xFFFFFF));
			else if (second > 0) g.fill(0, 0, width, height, HudColors.argb(0.55f * second * second * flash, HudColors.mix(d.card.rgb(), 0xFFFFFF, 0.6f)));
		}
		g.pose().popPose();
	}


	private static void pull(Deck d, float dt) {
		if (d.drawn >= 0 && d.sentAt == 0) {
			// the server chose (roll without picking): the card rises by itself
			d.pull = Math.max(d.pull, Mth.clamp((float) (d.clock + 350) / 350, 0, 1));
			return;
		}
		if (d.sentAt > 0 || d.closedAt > 0) return;
		d.pull = Mth.clamp(d.pull + (d.holding ? dt / PULL_SECONDS : -dt / 0.3f), 0, 1);
		int step = (int) (d.pull * 7);
		if (d.holding && step > d.ticks) ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 0.6f + 0.06f * step, 0.8f + 0.14f * step);
		d.ticks = step;
		if (d.pull >= 1) {
			// it flies at once; the answer comes on the way
			d.sentAt = AuraCard.now();
			d.clock = 0;
			d.holding = false;
			WildMagicScreen.command("aura roll draw " + d.at);
		}
	}

	private static void cues(Deck d, double open, boolean calm) {
		double c = d.clock;
		if (!calm) {
			if (cue(6, !d.from.isEmpty())) ClientSounds.ui(AuraSounds.UI_CARD_FLIP.value(), 0.5f, 1.2f);
			if (cue(0, open > 430)) ClientSounds.ui(AuraSounds.UI_CARD_RIFFLE.value(), 0.8f, 1f);
			if (cue(1, open > 700)) ClientSounds.ui(AuraSounds.UI_CARD_RIFFLE.value(), 0.8f, 1.12f);
		}
		if (cue(2, open > 1000)) ClientSounds.ui(AuraSounds.UI_CARD_FAN.value(), 0.8f, 1f);
		if (c < 0 || d.closedAt > 0) return;
		if (cue(3, true)) ClientSounds.ui(AuraSounds.UI_CARD_DRAW.value(), 0.9f, 1f);
		if (cue(4, c > FLIP + 20)) {
			ClientSounds.ui(AuraSounds.UI_CARD_FLIP.value(), 1f, 1f);
			if (!calm) CameraFx.punch(0.3f, 0.008f);
		}
		if (cue(5, c > REVEAL)) {
			ClientSounds.ui(AuraSounds.UI_CARD_REVEAL.value(), 1f, 1f);
			ClientSounds.voice(d.aura);
			if (!calm) CameraFx.punch(0.55f, 0.016f);
		}
		int turned = Math.min(d.size, (int) ((c - OTHERS) / 70) + 1);
		if (c > OTHERS && turned > d.ticks - 100) {
			// 100 and up: the cards that have turned
			d.ticks = Math.max(100, d.ticks);
			if (turned > d.ticks - 100) {
				d.ticks = 100 + turned;
				ClientSounds.ui(AuraSounds.UI_CARD_SLIDE.value(), 0.5f, 0.9f + 0.05f * turned);
			}
		}
	}

	/** How strong the light behind the pulled card is. */
	private static float strong(Deck d) {
		if (!d.pulled()) return 0;
		float r = (float) (d.clock - REVEAL) / 1000;
		return d.clock < FLIP ? 0.75f * heat(d) : r < 0 ? 0.75f + 0.15f * CardArt.smooth((float) (d.clock - FLIP) / 200) : 0.28f + 0.62f * (float) Math.exp(-r * 2.2f);
	}

	private static int glow(Deck d, float t) {
		int hue = CardArt.hue(t * 0.2f, 0.45f);
		if (!d.pulled()) return HudColors.mix(hue, LIGHT, d.pull);
		if (d.clock < FLIP || d.card == null) return LIGHT;
		return HudColors.mix(LIGHT, d.card.rgb(), 0.75f * CardArt.smooth((float) (d.clock - REVEAL + 320) / 320));
	}

	/** The room goes dark for the trick; afterwards it belongs to the aura, whose picture opens pixel by pixel from the card. */
	private void background(GuiGraphics g, Deck d, float t, float in, boolean calm) {
		g.fillGradient(0, 0, width, height, HudColors.argb(0.72f * in, 0x05040C), HudColors.argb(0.82f * in, 0x0B0820));
		int cell = 3;
		double c = d.clock;
		Lying card = d.cards[d.mine()];
		boolean opening = c >= REVEAL && c < REVEAL + 1100;
		PixelTexture tex = PixelTexture.of("roll_room", 0, 0, width + cell, height + cell, cell);
		tex.paint(opening ? (long) (c / 16) : PixelTexture.step(t * 1.7f, "roll_room"), p -> {
			float heat = c < 0 ? d.pull * 0.4f : Math.min(1, 0.4f + (float) c / 1500), open = calm ? (c >= REVEAL ? 1 : 0) : (float) (c - REVEAL) / OPEN;
			float w = p.w * cell, h = p.h * cell, x = card.x.at, y = card.y.at;
			if (open < 1) {
				// a spotlight in the colors of every aura there is
				float cx = width / 2f;
				p.oval(cx, fanY(), width * 0.55f, height * 0.5f, HudColors.argb(0.3f + 0.3f * heat, CardArt.hue(t * 0.06f, 0.25f)), 0);
				p.quad(cx - 26, 0, HudColors.argb(0.24f, LIGHT), cx - 150, h, HudColors.argb(0, LIGHT), cx + 150, h, HudColors.argb(0, LIGHT), cx + 26, 0, HudColors.argb(0.24f, LIGHT));
			}
			if (open <= 0) light(p, d, t, x, y, calm);
			CardArt.steps(p, 7);
			if (open <= 0 || d.card == null) return;
			// what was there stays until the picture has reached it
			int[] before = open < 1 ? p.pixels.clone() : null;
			p.clear();
			CardArt.scene(p, d.card.scene(), d.card.rgb(), 0, 0, w, h, t, cell, calm);
			float see = calm ? 0.5f : 0.5f + 0.45f * CardArt.clamp(1 - (float) (c - REVEAL) / 1800), far = Mth.sqrt(p.w * p.w + p.h * p.h) * 0.55f;
			for (int j = 0; j < p.h; j++) for (int i = 0; i < p.w; i++) {
				int k = j * p.w + i;
				if (before != null && CardArt.spread(i, j, x / cell, y / cell, far) > open) {
					p.pixels[k] = before[k];
					continue;
				}
				// darker round the card, in steps
				float dx = (i - p.w / 2f) / (p.w * 0.42f), dy = (j - p.h / 2f) / (p.h * 0.75f), shade = Math.max(0, 1 - Mth.sqrt(dx * dx + dy * dy));
				shade = (int) (shade * 6 + 0.3f + 0.4f * PixelCanvas.pattern(i, j)) / 6f;
				p.pixels[k] = HudColors.argb(see, HudColors.mix(p.pixels[k], 0x040308, 0.65f * shade));
			}
			light(p, d, t, x, y, calm);
		});
		tex.draw(g, in);
		if (c >= REVEAL) return;
		// dust in the light, drawn to the card once it is pulled
		CardArt.Dots dots = AuraCard.dots(g);
		g.drawManaged(() -> {
			for (int i = 0; i < 34; i++) {
				float u = CardArt.frac(CardArt.rnd(i, 1) + t * (0.03f + 0.05f * CardArt.rnd(i, 2))), x = width * CardArt.rnd(i, 3) + 9 * Mth.sin(t * 0.6f + i), y = height * (1.05f - 1.1f * u), a = Mth.sin(u * Mth.PI);
				if (c > 0 && !calm) {
					float near = CardArt.frac(CardArt.rnd(i, 6) + (float) c / 900), come = CardArt.smooth((float) c / 500);
					x = Mth.lerp(come * near * near, x, card.x.at);
					y = Mth.lerp(come * near * near, y, card.y.at);
					a = Mth.lerp(come, a, Mth.sin(near * Mth.PI));
				}
				dots.dot(x, y, i % 4 == 0 ? 2 : 1, HudColors.argb(in * a * 0.8f, CardArt.hue(CardArt.rnd(i, 5), 0.55f)));
			}
		});
	}

	/** Rays, halo and rings behind the pulled card. */
	private static void light(PixelCanvas p, Deck d, float t, float x, float y, boolean calm) {
		float strong = strong(d), pull = d.pulled() ? 0 : d.pull * 0.5f;
		int glow = glow(d, t);
		CardArt.rays(p, x, y, 18, d.pulled() ? d.clock < FLIP ? 80 + 130 * heat(d) : 230 : 70 + 60 * d.pull, t * 1.4f, 13, glow, Math.max(strong * 0.75f, pull));
		if (strong > 0.02f) p.disc(x, y, 70 + 70 * strong, HudColors.argb(strong, glow), HudColors.argb(0, glow));
		float r = (float) (d.clock - REVEAL) / 1000;
		if (r <= 0 || calm) return;
		for (int k = 0; k < 3; k++) {
			float u = (r - 0.09f * k) / 0.85f;
			if (u > 0 && u < 1) p.ring(x, y, 40 + 280 * ease(u), 9 * (1 - u) + 3, HudColors.argb((1 - u) * 0.9f, k == 1 ? 0xFFFFFF : d.card.rgb()));
		}
	}

	/** Every card but the pulled one, from the first stack to the row where they turn over. */
	private void others(GuiGraphics g, Deck d, float t, double now, double open, boolean calm) {
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < d.size; i++) if (!(d.pulled() && i == d.mine())) order.add(i);
		// what stands higher is further in front, so two cards change places while they are apart
		if (!d.pulled()) order.sort(Comparator.comparingDouble((Integer i) -> lift(d, i)).thenComparingInt(i -> i));
		int glow = glow(d, t);
		for (int rank = 0; rank < order.size(); rank++) {
			int i = order.get(rank);
			Lying c = d.cards[i];
			ChoiceScreen.Dealt was = was(d, i);
			float lift = d.pulled() || open < INTRO - 200 ? 0 : lift(d, i), pull = i == d.at && !d.pulled() ? d.pull : 0, x = c.x.at, wide = 1;
			// the wheel's cards turn face down on their way to the stack
			float over = was == null || calm ? 1 : CardArt.smooth((float) (open - 20) / 300);
			if (over < 1) wide = Math.max(0.04f, Math.abs(Mth.cos(over * Mth.PI)));
			if (!calm) {
				x += pull * 0.9f * Mth.sin((float) (now / 17 % (Math.PI * 2)));
				float shake = (float) (now - d.shakeAt);
				if (i == d.at && shake < 260) x += 3 * Mth.sin(shake / 18) * (1 - shake / 260);
			}
			float small = CardArt.smooth((0.42f - c.size.at) / 0.12f), turnOver = !d.pulled() ? 0 : calm ? (d.clock > OTHERS ? 1 : 0) : CardArt.smooth((float) (d.clock - OTHERS - i * 70) / 280);
			if (turnOver > 0 && turnOver < 1) wide = Math.max(0.05f, Math.abs(Mth.cos(turnOver * Mth.PI)));
			g.pose().pushPose();
			g.pose().translate(x, c.y.at, d.clock > REVEAL ? 640 : was != null && over < 0.5f ? 200 * (rank - d.size + 4) : 10 + rank * 3);
			if (Math.abs(c.turn.at) > 0.02f) g.pose().mulPose(Axis.ZP.rotationDegrees(c.turn.at));
			g.pose().scale(c.size.at * wide, c.size.at, 1);
			if (was != null && over < 0.5f) {
				was.card().draw(g, font, 0, "", 0, false, 0, 0);
				AuraCard.veil(g, HudColors.argb(0.42f * Math.min(1, was.away()), 0x08070E));
			} else {
				if (lift > 0.02f) light(g, "roll_glow", glow, lift * (0.65f + 0.35f * pull));
				if (small < 1) {
					AuraCard.back(g, pull > 0 ? "roll_back_pull" : "roll_back", 0.25f * pull, 0, 0);
					AuraCard.veil(g, HudColors.argb(0.34f * (1 - lift) * CardArt.smooth((float) (open - 1000) / 400), 0x05040C));
				}
				if (small > 0) mini(g, turnOver < 0.5f ? null : d.order.get(i), false, small);
			}
			g.pose().popPose();
		}
		// your own place in the row fills up when the others turn
		float mine = CardArt.smooth((float) (d.clock - OTHERS) / 260);
		if (d.pulled() && mine > 0 && d.closedAt == 0) {
			float[] at = row(d, d.drawn);
			g.pose().pushPose();
			g.pose().translate(at[0], at[1] - 4 * mine, 640);
			g.pose().scale(at[3] * mine, at[3] * mine, 1);
			mini(g, d.aura, true, 1);
			g.pose().popPose();
		}
		// how far the pull is: a bar that fills
		if (!d.pulled() && d.pull > 0.02f) {
			int w = 34, x = Math.round(d.cards[d.at].x.at) - w / 2, y = fanY() + 50;
			g.pose().pushPose();
			g.pose().translate(0, 0, 600);
			g.fill(x, y, x + w, y + 5, 0xFF0B0920);
			g.fill(x + 1, y + 1, x + w - 1, y + 4, 0xFF35307A);
			int full = Math.round((w - 2) * d.pull);
			g.fill(x + 1, y + 1, x + 1 + full, y + 4, HudColors.argb(1, GOLD));
			g.fill(x + 1, y + 1, x + 1 + full, y + 2, 0xFFFFF3CF);
			g.pose().popPose();
		}
	}

	/** The light round a card, in the card's own size. */
	private static void light(GuiGraphics g, String key, int rgb, float a) {
		PixelTexture tex = AuraCard.sheet(key, AuraCard.W, AuraCard.H);
		tex.paint(PixelTexture.step(AuraCard.time(), key), p -> CardArt.rim(p, AuraCard.W, AuraCard.H, CardArt.RIM - 1, rgb, 1));
		tex.draw(g, a);
	}

	/** A card of the row, at the size of a whole one (the pose makes it small); null = face down. */
	private static void mini(GuiGraphics g, AuraType aura, boolean yours, float a) {
		String key = "mini_" + (aura == null ? "back" : aura.id() + (yours ? "_yours" : ""));
		PixelTexture tex = PixelTexture.of(key, -MINI_W / 2f, -MINI_H / 2f, MINI_W, MINI_H, 1);
		tex.paint(0, p -> CardArt.mini(p, aura == null ? -1 : HudColors.palette(aura), yours));
		float scale = (float) AuraCard.W / MINI_W;
		g.pose().pushPose();
		g.pose().scale(scale, scale, 0.1f);
		tex.draw(g, a);
		if (aura != null) {
			g.pose().scale(0.875f, 0.875f, 1);
			AuraCard.lit(g);
			g.renderFakeItem(Icons.tome(aura.id()), -8, -8);
		}
		g.pose().popPose();
	}

	/** The card that was pulled: to the middle, cracking, over into light, and the face. */
	private void pulled(GuiGraphics g, Deck d, float t, boolean calm) {
		Lying at = d.cards[d.mine()];
		double c = d.clock;
		float heat = heat(d), x = at.x.at, y = at.y.at, size = at.size.at, turn = at.turn.at, wide = 1, strong = strong(d);
		if (d.closedAt > 0 && size < 0.12f) return;
		if (c < FLIP && !calm) {
			// it trembles more and more
			x += 1.9f * heat * heat * Mth.sin((float) c / 13);
			y += 1.5f * heat * heat * Mth.sin((float) c / 11 + 1);
		} else if (c < FLIPPED && !calm) {
			float u = CardArt.smooth((float) (c - FLIP) / (FLIPPED - FLIP)), k = Mth.sin(u * Mth.PI);
			wide = Math.max(0.03f, Math.abs(Mth.cos(u * Mth.PI)));
			size *= 1 + 0.2f * k * k;
			turn -= 8 * k * k;
		} else if (c >= REVEAL && !calm && d.closedAt == 0) y += 1.4f * Mth.sin((float) (c - REVEAL) / 560) * CardArt.smooth((float) (c - REVEAL) / 1000);
		boolean still = Math.abs(size - 1) < 0.004f;
		int glow = glow(d, t);
		float r = (float) (c - REVEAL) / 1000;
		g.pose().pushPose();
		g.pose().translate(still ? AuraCard.onPixel(x) : x, still ? AuraCard.onPixel(y) : y, 330);
		if (Math.abs(turn) > 0.02f) g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
		g.pose().scale((still ? 1 : size) * wide, still ? 1 : size, 1);
		light(g, "roll_glow_pulled", glow, Math.min(1, 0.65f + 0.4f * strong));
		if (c < (FLIP + FLIPPED) / 2.0) AuraCard.back(g, "roll_back_pull", 0.25f + 0.75f * heat, 0, 0);
		else {
			// light, and under it the face as soon as the light breaks
			float broken = (float) (c - REVEAL + 60) / BREAK;
			if (broken > 0) d.card.draw(g, font, 1, d.preview ? "Preview: nothing changed" : "Your new aura", d.preview ? GOLD : 0x6BE08A, false, 0, 0);
			if (broken < 1) {
				int white = 0xFF000000 | HudColors.mix(0xFFFFFF, d.card.rgb(), 0.35f * CardArt.smooth((float) (c - REVEAL + 320) / 320));
				PixelTexture tex = AuraCard.sheet("roll_light", AuraCard.W, AuraCard.H);
				tex.paint((long) (c * 1000), p -> {
					int x0 = p.col(-AuraCard.W / 2f), y0 = p.row(-AuraCard.H / 2f);
					for (int j = 0; j < AuraCard.H; j++) for (int i = 0; i < AuraCard.W; i++) {
						if (Math.min(i, AuraCard.W - 1 - i) + Math.min(j, AuraCard.H - 1 - j) < 2) continue;
						if (broken <= 0 || CardArt.spread(i, j, AuraCard.W / 2f, AuraCard.H / 2f, 90) > broken) p.set(x0 + i, y0 + j, white);
					}
				});
				g.pose().pushPose();
				g.pose().translate(0, 0, 180);
				tex.draw(g, 1);
				g.pose().popPose();
			}
		}
		g.pose().popPose();
		if (r > 0 && !calm && d.closedAt == 0) {
			float keep = AuraClientConfig.effectKeep();
			CardArt.Dots dots = AuraCard.dots(g);
			g.pose().pushPose();
			g.pose().translate(width / 2f, height / 2f + 2, 600);
			g.drawManaged(() -> {
				CardArt.shards(dots, Math.round(70 * keep), AuraCard.W, AuraCard.H, r, d.card.rgb(), 3);
				CardArt.sparks(dots, Math.round(90 * keep), 520, r, 1.5f, d.card.rgb(), 11);
				CardArt.sparks(dots, Math.round(34 * keep), 300, r - 0.18f, 1.8f, HudColors.mix(d.card.rgb(), 0xFFFFFF, 0.5f), 29);
			});
			g.pose().popPose();
		}
	}

	private void texts(GuiGraphics g, Deck d, double now, double open, float a) {
		if (a <= 0.05f) return;
		float cx = width / 2f;
		double c = d.clock;
		if (c >= REVEAL) {
			// the name slams in above the card
			float u = Mth.clamp((float) (c - REVEAL - 260) / 170, 0, 1), top = height / 2f + 2 - AuraCard.H / 2f;
			if (u > 0) {
				String name = d.card.name().toUpperCase(Locale.ROOT);
				float size = AuraCard.crisp(Math.min(Math.min(2.2f, (top - 8) / 9f), (width - 16f) / font.width(name)) - 0.08f) * (1 + 1.5f * (1 - u) * (1 - u));
				g.pose().pushPose();
				g.pose().translate(cx, AuraCard.onPixel(top / 2f - 1), 0);
				g.pose().scale(size, size, 1);
				int w = font.width(name), dark = HudColors.argb(u * a, HudColors.mix(d.card.rgb(), 0x000000, 0.8f));
				for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) g.drawString(font, name, -w / 2 + o[0], -4 + o[1], dark, false);
				g.drawString(font, name, -w / 2, -4, HudColors.argb(Math.max(0.05f, u * a), HudColors.mix(d.card.rgb(), 0xFFFFFF, 0.5f)), false);
				g.pose().popPose();
			}
			if (c > OTHERS + d.size * 70L + 300 && d.closedAt == 0) TrialHud.text(g, font, "Click to go on", cx, height - 6, AuraCard.crisp(0.5625f), HudColors.argb(0.6f + 0.35f * Mth.sin((float) (now / 260 % (Math.PI * 2))), 0xFFFFFF));
			return;
		}
		// out of the way of a card on its way up
		float in = Mth.clamp((float) (open - 1050) / 300, 0, 1) * Mth.clamp(1.15f - d.pull * 2.2f, 0, 1) * a, y = Math.max(14, fanY() - 102);
		if (d.pulled() || in <= 0.05f) return;
		TrialHud.text(g, font, "Pick a card", cx, y, AuraCard.crisp(1.25f), HudColors.argb(in, GOLD));
		String line = !d.note.isEmpty() ? d.note : d.preview ? "A preview: it costs nothing and nothing changes."
				: d.price == 0 ? "This roll is free." : "The card you pull costs " + d.price + " Aura. You have " + d.have + ".";
		TrialHud.text(g, font, line, cx, y + 14, Math.min(AuraCard.crisp(0.75f), (width - 12f) / font.width(line)), HudColors.argb(in, d.note.isEmpty() ? 0xDEDBEA : 0xFFB05A));
		String how = "Scroll or point at a card · hold the button to pull it · Esc: leave";
		TrialHud.text(g, font, how, cx, Math.min(height - 12, fanY() + 64), Math.min(AuraCard.crisp(0.625f), (width - 12f) / font.width(how)), HudColors.argb(0.85f * in, 0xC9C3DA));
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
		Deck d = deck;
		double now = AuraCard.now();
		if (d == null || d.closedAt > 0 && now - d.closedAt > CLOSE) {
			deck = null;
			super.onClose();
			return;
		}
		// no answer: the server said no, and why, in the chat; the card goes back to its place
		if (d.drawn < 0 && d.sentAt > 0 && now - d.sentAt > 2500) {
			d.sentAt = 0;
			d.clock = NOT_YET;
			d.settling = now + 700;
			d.pull = 0;
			d.ticks = 0;
			d.cues &= ~(1 << 3);
			d.note = "That did not work. The chat says why.";
		}
	}

	/** Esc, or a click when it is over. While the card is still turning it only goes faster. */
	@Override
	public void onClose() {
		Deck d = deck;
		if (d != null) {
			if (d.closedAt > 0) return;
			if (d.drawn >= 0 && d.clock < REVEAL) {
				d.hurry = true;
				return;
			}
			// asked and not answered yet: the card is paid for, so it is shown
			if (d.drawn < 0 && d.sentAt > 0) return;
			d.closedAt = AuraCard.now();
			d.holding = false;
			if (d.drawn >= 0) {
				// the card breaks up and flies into you
				BlessingPicker.burst(width / 2 - AuraCard.W / 2, height / 2 + 2 - AuraCard.H / 2, AuraCard.W, AuraCard.H, d.card.rgb());
				ClientSounds.ui(AuraSounds.WAVE_BLESSING_PICK.value(), 0.8f, 1.1f);
			}
			if (!AuraClientConfig.calm()) return;
		}
		deck = null;
		super.onClose();
	}

	@Override
	public void mouseMoved(double x, double y) {
		if (mouseWaits && !Double.isNaN(mouseX) && Math.hypot(x - mouseX, y - mouseY) < 5) return;
		mouseWaits = false;
		mouseX = x;
		mouseY = y;
		if (!choosing()) return;
		int i = over(x, y);
		if (i >= 0) look(i);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (button != 0 || deck == null || deck.closedAt > 0) return true;
		if (deck.drawn >= 0) {
			// the click that pulled the card doesn't skip it, and the face gets its moment
			if (deck.clock > 400 && deck.clock < FLIP || deck.clock > REVEAL + 900) onClose();
			return true;
		}
		int i = choosing() ? over(x, y) : -1;
		if (i >= 0) {
			// after scrolling, a click means the card that stands up
			if (!mouseWaits) look(i);
			hold();
		}
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		if (button == 0) letGo();
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		if (!choosing()) return true;
		scrolled += dy != 0 ? dy : dx;
		while (Math.abs(scrolled) >= 1) {
			mouseWaits = true;
			look(deck.at + (scrolled > 0 ? -1 : 1));
			scrolled -= Math.signum(scrolled);
		}
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (deck != null) {
			if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
				mouseWaits = true;
				if (choosing()) look(deck.at - 1);
				return true;
			}
			if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
				mouseWaits = true;
				if (choosing()) look(deck.at + 1);
				return true;
			}
			if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) {
				if (deck.drawn >= 0 && deck.clock > REVEAL + 900) onClose();
				else if (!deck.holding) hold();
				return true;
			}
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public boolean keyReleased(int key, int scan, int mods) {
		if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) letGo();
		return super.keyReleased(key, scan, mods);
	}

	/** Another window took this one's place (or the world is gone): the trick is over. */
	@Override
	public void removed() {
		if (minecraft == null || minecraft.player == null || deck != null && deck.closedAt > 0) deck = null;
	}
}
