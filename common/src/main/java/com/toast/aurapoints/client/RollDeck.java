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
import java.util.List;
import java.util.Locale;

/**
 * CLIENT ONLY. Rolling an aura as a card trick (5.91.0, FxPacket.ROLL from menu/AuraRoll). The deck is shuffled and fanned
 * out face down; the card under the mouse (or the scroll wheel) stands up, and holding the button pulls it out. It flies to
 * the middle, cracks with light, turns over into pure white, and only when the light breaks off does the aura show. Last, the
 * other cards turn over too. Only the server knows what lies where until the card is yours.
 * Reduced motion: no shuffle, shaking or flying, and the flash is weak.
 */
public final class RollDeck extends Screen {

	private static final char FIELD = '\u001F';
	/** Shuffling and fanning out, then (from the pulled card) the flip, the face and the others; AuraRoll.REVEAL_TICKS is the same time. */
	private static final int INTRO = 1550, FLY = 550, FLIP = 1500, FLIPPED = 1850, REVEAL = 2500, OTHERS = REVEAL + 900;
	/** How long a card is pulled, and its size in the fan. */
	private static final float PULL_SECONDS = 0.7f, SMALL = 0.52f;
	private static final int GOLD = WildMagicSpinner.GOLD, LIGHT = 0xFFFBE8;

	private static final class Deck {
		int size, price, have;
		boolean preview;
		final long openedAt = System.currentTimeMillis();
		int at;
		/** The smooth {@link #at}, and how far each card stands up. */
		float pos;
		float[] lift;
		float pull;
		boolean holding;
		/** Pulled, and the server hasn't answered yet. */
		long sentAt;
		int drawn = -1;
		long drawnAt, shakeAt;
		final List<AuraType> order = new ArrayList<>();
		AuraCard card;
		AuraType aura;
		String note = "";
		int cues;
		int ticks;
	}

	private static Deck deck;
	private long lastFrame;
	private double scrolled;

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
			d.pos = d.at;
			d.lift = new float[d.size];
			deck = d;
			ChoiceScreen.handOver();
			if (!(mc.screen instanceof DeathScreen)) mc.setScreen(new RollDeck());
		} else if (f[0].equals("drawn") && f.length >= 4 && deck != null) {
			Deck d = deck;
			for (String id : f[2].split(",")) d.order.add(AuraType.byId(id));
			d.drawn = Mth.clamp(number(f[1]), 0, d.size - 1);
			d.card = AuraCard.of(f[3], null);
			if (d.card == null || d.order.size() != d.size) {
				deck = null;
				return;
			}
			d.aura = AuraType.byId(d.card.id());
			d.at = d.drawn;
			d.drawnAt = System.currentTimeMillis() + value * 50L - REVEAL;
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
		return deck != null && deck.drawn < 0 && deck.sentAt == 0 && System.currentTimeMillis() - deck.openedAt > (AuraClientConfig.calm() ? 300 : INTRO);
	}

	private int fanY() {
		return Math.round(height * 0.6f);
	}

	private float gap() {
		return Math.min(27, (width - 84f) / Math.max(1, deck.size - 1));
	}

	private static void look(int i) {
		i = Mth.clamp(i, 0, deck.size - 1);
		if (i == deck.at || !choosing() || deck.holding) return;
		deck.at = i;
		deck.note = "";
		ClientSounds.ui(AuraSounds.UI_CARD_SLIDE.value(), 0.7f, 0.85f + 0.35f * i / deck.size);
	}

	/** The card at this place, or -1 away from the fan. */
	private int over(double x, double y) {
		if (y < fanY() - 72 || y > fanY() + 62) return -1;
		double i = (x - width / 2.0) / gap() + (deck.size - 1) / 2.0;
		return i < -1.2 || i > deck.size + 0.2 ? -1 : Mth.clamp((int) Math.round(i), 0, deck.size - 1);
	}

	private void hold() {
		if (!choosing()) return;
		if (deck.have < deck.price) {
			deck.note = "A reroll costs " + deck.price + " Aura, you have " + deck.have + ".";
			deck.shakeAt = System.currentTimeMillis();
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
		long now = System.currentTimeMillis();
		float dt = Math.min(0.1f, (now - lastFrame) / 1000f), t = AuraCard.time();
		lastFrame = now;
		boolean calm = AuraClientConfig.calm();
		long open = now - d.openedAt + (calm ? INTRO : 0);
		long a = d.drawn < 0 ? -1 : now - d.drawnAt;
		advance(d, dt, open, a, calm);
		cues(d, open, a, calm);
		if (deck == null) return;

		CardArt.Pen p = AuraCard.pen(g);
		float cx = width / 2f, cy = height / 2f + 2;
		background(g, p, d, t, a, Math.min(1, (now - d.openedAt) / 300f), calm);
		if (a < REVEAL) fan(g, p, d, t, now, open, a, calm);
		else others(g, p, d, a, calm);
		if (a >= 0) pulled(g, p, d, t, a, cx, cy, calm);

		g.pose().pushPose();
		g.pose().translate(0, 0, 900);
		texts(g, d, now, open, a);
		// the light that fills the screen: white as the card turns, then once more in the aura's color
		if (a > FLIP) {
			float first = a < 1675 ? (a - FLIP) / 175f : Math.max(0.16f, 1 - (a - 1675) / 420f), second = 1 - (a - REVEAL) / 480f;
			float flash = AuraClientConfig.flash();
			if (a < REVEAL) p.rect(0, 0, width, height, HudColors.argb(0.85f * first * flash, 0xFFFFFF));
			else if (second > 0) p.rect(0, 0, width, height, HudColors.argb(0.75f * second * second * flash, HudColors.mix(d.card.rgb(), 0xFFFFFF, 0.6f)));
		}
		g.pose().popPose();
	}

	private static void advance(Deck d, float dt, long open, long a, boolean calm) {
		float quick = calm ? 1 : 1 - (float) Math.exp(-15 * dt);
		d.pos += (d.at - d.pos) * quick;
		boolean fanned = open >= INTRO - 150;
		for (int i = 0; i < d.size; i++) d.lift[i] += ((fanned && i == d.at ? 1 : 0) - d.lift[i]) * quick;
		if (d.drawn >= 0) {
			// the server chose (roll without picking): the card rises by itself
			d.pull = Math.max(d.pull, Mth.clamp((a + 350) / 350f, 0, 1));
			return;
		}
		if (d.sentAt > 0) return;
		d.pull = Mth.clamp(d.pull + (d.holding ? dt / PULL_SECONDS : -dt / 0.22f), 0, 1);
		int step = (int) (d.pull * 7);
		if (d.holding && step > d.ticks) ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 0.6f + 0.06f * step, 0.8f + 0.14f * step);
		d.ticks = step;
		if (d.pull >= 1) {
			d.sentAt = System.currentTimeMillis();
			d.holding = false;
			WildMagicScreen.command("aura roll draw " + d.at);
		}
	}

	private static void cues(Deck d, long open, long a, boolean calm) {
		if (!calm) {
			if (cue(0, open > 300)) ClientSounds.ui(AuraSounds.UI_CARD_RIFFLE.value(), 0.8f, 1f);
			if (cue(1, open > 650)) ClientSounds.ui(AuraSounds.UI_CARD_RIFFLE.value(), 0.8f, 1.12f);
		}
		if (cue(2, open > 1000)) ClientSounds.ui(AuraSounds.UI_CARD_FAN.value(), 0.8f, 1f);
		if (a < 0) return;
		if (cue(3, true)) ClientSounds.ui(AuraSounds.UI_CARD_DRAW.value(), 0.9f, 1f);
		if (cue(4, a > FLIP + 20)) {
			ClientSounds.ui(AuraSounds.UI_CARD_FLIP.value(), 1f, 1f);
			if (!calm) CameraFx.punch(0.3f, 0.008f);
		}
		if (cue(5, a > REVEAL)) {
			ClientSounds.ui(AuraSounds.UI_CARD_REVEAL.value(), 1f, 1f);
			ClientSounds.voice(d.aura);
			if (!calm) CameraFx.punch(0.55f, 0.016f);
		}
		int turned = Math.min(d.size, (int) ((a - OTHERS) / 70) + 1);
		if (a > OTHERS && turned > d.ticks - 100) {
			// 100 and up: the cards that have turned
			d.ticks = Math.max(100, d.ticks);
			if (turned > d.ticks - 100) {
				d.ticks = 100 + turned;
				ClientSounds.ui(AuraSounds.UI_CARD_SLIDE.value(), 0.5f, 0.9f + 0.05f * turned);
			}
		}
	}

	/** The room goes dark for the trick; afterwards it belongs to the aura. */
	private void background(GuiGraphics g, CardArt.Pen p, Deck d, float t, long a, float in, boolean calm) {
		float cx = width / 2f, cy = height / 2f;
		p.grad(0, 0, width, height, HudColors.argb(0.72f * in, 0x05040C), HudColors.argb(0.82f * in, 0x0B0820));
		if (a >= REVEAL) {
			// the picture of the card, all over the screen
			p.alpha = calm ? 0.45f : 0.45f + 0.5f * Math.max(0, 1 - (a - REVEAL) / 1800f);
			CardArt.scene(p, d.card.scene(), d.card.rgb(), -4, -4, width + 8, height + 8, t, height / 64f, calm);
			p.alpha = 1;
			p.oval(cx, cy, width * 0.42f, height * 0.75f, 0xA0040308, 0x00040308);
			return;
		}
		// a spotlight in the colors of every aura there is, dust in it
		float heat = a < 0 ? d.pull * 0.4f : Math.min(1, 0.4f + a / 1500f);
		p.oval(cx, fanY(), width * 0.55f, height * 0.5f, HudColors.argb((0.28f + 0.3f * heat) * in, CardArt.hue(t * 0.06f, 0.25f)), 0);
		p.quad(cx - 26, 0, HudColors.argb(0.2f * in, LIGHT), cx - 150, height, HudColors.argb(0, LIGHT), cx + 150, height, HudColors.argb(0, LIGHT), cx + 26, 0, HudColors.argb(0.2f * in, LIGHT));
		for (int i = 0; i < 34; i++) {
			// drawn to the card once it is pulled
			float u = CardArt.frac(CardArt.rnd(i, 1) + t * (0.03f + 0.05f * CardArt.rnd(i, 2))), x = width * CardArt.rnd(i, 3) + 9 * Mth.sin(t * 0.6f + i), y = height * (1.05f - 1.1f * u);
			if (a > 0 && !calm) {
				float pullIn = CardArt.frac(u * 3 + a / 900f);
				x = Mth.lerp(pullIn * pullIn, x, cx);
				y = Mth.lerp(pullIn * pullIn, y, cy);
			}
			p.star(x, y, 1.4f + 2.4f * CardArt.rnd(i, 4), HudColors.argb(in * Mth.sin(u * Mth.PI) * 0.8f, CardArt.hue(CardArt.rnd(i, 5), 0.55f)));
		}
	}

	private void fan(GuiGraphics g, CardArt.Pen p, Deck d, float t, long now, long open, long a, boolean calm) {
		float cx = width / 2f, by = fanY(), mid = (d.size - 1) / 2f, gap = gap();
		float sink = a < 0 ? 0 : ease(a / 700f) * (height - by + 24);
		for (int pass = 0; pass < 2; pass++) for (int i = 0; i < d.size; i++) {
			// the one standing up last, over its neighbours
			if ((i == d.at) != (pass == 1) || i == d.drawn && a >= 0) continue;
			float[] at = place(d, i, t, now, open, calm);
			g.pose().pushPose();
			g.pose().translate(at[0], at[1] + sink * (1 + 0.04f * Math.abs(i - mid)), 10 + i * 2 + (pass == 1 ? 250 : 0));
			g.pose().mulPose(Axis.ZP.rotationDegrees(at[2]));
			g.pose().scale(at[3], at[3], 1);
			float up = d.lift[i], pull = i == d.at ? d.pull : 0;
			if (up > 0.05f) {
				CardArt.glow(p, AuraCard.W, AuraCard.H, 14 + 22 * pull + (calm ? 0 : 2 * Mth.sin(t * 4)), HudColors.mix(CardArt.hue(t * 0.2f, 0.4f), LIGHT, pull), up * (0.5f + 0.4f * pull));
				if (pull > 0) CardArt.rays(p, 30, 80 + 90 * pull, t * 2, 11, LIGHT, 0.5f * pull);
			}
			CardArt.back(p, AuraCard.W, AuraCard.H, t + i * 0.37f, 0.25f * pull);
			AuraCard.veil(g, p, HudColors.argb((a < 0 ? 0.34f : 0.6f) * (1 - up) * Mth.clamp((open - 1000) / 400f, 0, 1), 0x05040C));
			g.pose().popPose();
		}
		// how far the pull is
		if (a < 0 && d.pull > 0.02f) {
			float x = cx + (d.pos - mid) * gap, y = by + 50;
			p.arc(x, y, 6, 2, -0.25f, 0.75f, 0x60FFFFFF, 0x60FFFFFF);
			p.arc(x, y, 6, 2, -0.25f, -0.25f + d.pull, HudColors.argb(1, GOLD), 0xFFFFFFFF);
		}
	}

	/** Where card i lies: x, y, turn, size. First one stack, riffled twice, then the fan. */
	private float[] place(Deck d, int i, float t, long now, long open, boolean calm) {
		float cx = width / 2f, by = fanY(), mid = (d.size - 1) / 2f;
		float fan = CardArt.smooth((open - 1000 - i * 14) / 340f);
		float sx = cx + (i - mid) * 0.5f, sy = by - 14 - i * 0.6f - (1 - ease(open / 300f)) * (by + 90), turn = 0;
		for (int r = 0; r < 2; r++) {
			float u = Mth.clamp((open - 300 - r * 350 - (i % 4) * 14) / 310f, 0, 1), k = Mth.sin(u * Mth.PI), side = (i + r) % 2 == 0 ? -1 : 1;
			sx += side * 32 * k;
			turn += side * 15 * k;
			sy -= 10 * k * (i % 3 - 1);
		}
		float off = i - mid, lift = d.lift[i], pull = i == d.at ? d.pull : 0;
		float push = 11 * Mth.clamp(i - d.pos, -1, 1), bow = mid < 1 ? 0 : 17 * (off / mid) * (off / mid);
		float fx = cx + off * gap() + push, fy = by + bow - 25 * lift - 30 * pull + (calm ? 0 : 1.6f * Mth.sin(t * 1.7f - i * 0.55f)), ft = mid < 1 ? 0 : 13 * off / mid * (1 - 0.8f * lift);
		if (!calm) {
			fx += pull * 0.9f * Mth.sin(now / 17f);
			if (i == d.at && now - d.shakeAt < 260) fx += 3 * Mth.sin((now - d.shakeAt) / 18f) * (1 - (now - d.shakeAt) / 260f);
		}
		return new float[]{Mth.lerp(fan, sx, fx), Mth.lerp(fan, sy, fy), Mth.lerp(fan, turn, ft), SMALL * (1 + 0.16f * lift + 0.08f * pull)};
	}

	/** The card that was pulled: to the middle, cracking, over into light, and the face. */
	private void pulled(GuiGraphics g, CardArt.Pen p, Deck d, float t, long a, float cx, float cy, boolean calm) {
		float[] from = place(d, d.drawn, t, 0, INTRO + 9999, true);
		float fly = calm ? 1 : CardArt.smooth(a / (float) FLY), heat = Mth.clamp((a - FLY) / (float) (FLIP - FLY), 0, 1);
		float x = Mth.lerp(fly, from[0], cx), y = Mth.lerp(fly, from[1], cy) - 26 * Mth.sin(fly * Mth.PI), size = Mth.lerp(fly, from[3], 0.94f), turn = Mth.lerp(fly, from[2], 0) + (calm ? 0 : 9 * Mth.sin(fly * Mth.PI));
		float wide = 1;
		boolean back = a < (FLIP + FLIPPED) / 2;
		int rgb = d.card.rgb();
		if (a < FLIP) {
			size *= 1 + 0.08f * heat;
			if (!calm) {
				x += 1.9f * heat * heat * Mth.sin(a / 13f);
				y += 1.5f * heat * heat * Mth.sin(a / 11f + 1);
			}
		} else if (a < FLIPPED) {
			float u = (a - FLIP) / (float) (FLIPPED - FLIP);
			wide = calm ? 1 : Math.max(0.03f, Math.abs(Mth.cos(u * Mth.PI)));
			size = 1.015f + (calm ? 0 : 0.2f * Mth.sin(u * Mth.PI));
			turn = calm ? 0 : -8 * Mth.sin(u * Mth.PI);
		} else if (a >= REVEAL && !calm) {
			float r = (a - REVEAL) / 1000f;
			size = 1 + 0.2f * (float) Math.exp(-r * 6) * Mth.cos(r * 17);
			y += 1.4f * Mth.sin(t * 1.8f) * Mth.clamp(r, 0, 1);
		}
		float r = (a - REVEAL) / 1000f, warm = a < REVEAL ? Mth.clamp((a - REVEAL + 320) / 320f, 0, 1) : 1;
		int glow = a < FLIP ? HudColors.mix(CardArt.hue(t * 0.3f, 0.5f), LIGHT, heat) : HudColors.mix(0xFFFFFF, rgb, warm * 0.75f);
		g.pose().pushPose();
		g.pose().translate(x, y, 330);
		// the light behind it
		float strong = a < FLIP ? 0.75f * heat : a < REVEAL ? 0.9f : 0.28f + 0.6f * (float) Math.exp(-r * 2.2f);
		CardArt.rays(p, 18, a < FLIP ? 60 + 130 * heat : 230, t * (a < REVEAL ? 2.4f : 0.8f), 13, glow, strong * 0.75f);
		p.disc(0, 0, 70 + 70 * strong, HudColors.argb(strong, glow), HudColors.argb(0, glow));
		if (r > 0 && !calm) {
			for (int k = 0; k < 3; k++) {
				float u = (r - 0.09f * k) / 0.75f;
				if (u > 0 && u < 1) p.ring(0, 0, 40 + 260 * ease(u), 7 * (1 - u) + 1, HudColors.argb((1 - u) * 0.9f, k == 1 ? 0xFFFFFF : rgb));
			}
		}
		g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
		g.pose().scale(size * wide, size, 1);
		CardArt.glow(p, AuraCard.W, AuraCard.H, 12 + 22 * strong, glow, 0.55f + 0.4f * strong);
		if (back) CardArt.back(p, AuraCard.W, AuraCard.H, t + d.drawn * 0.37f, 0.25f + 0.75f * heat);
		else if (a < REVEAL) AuraCard.veil(g, p, 0xFF000000 | HudColors.mix(0xFFFFFF, rgb, warm * 0.35f));
		else {
			d.card.draw(g, p, font, 1, d.preview ? "Preview: nothing changed" : "Your new aura", d.preview ? GOLD : 0x6BE08A, false, 0, 0);
			AuraCard.veil(g, p, HudColors.argb(1 - r / 0.45f, 0xFFFFFF));
		}
		g.pose().popPose();
		if (r > 0 && !calm) {
			float keep = AuraClientConfig.effectKeep();
			g.pose().pushPose();
			g.pose().translate(x, y, 560);
			CardArt.shards(p, Math.round(46 * keep), AuraCard.W, AuraCard.H, r, rgb, 3);
			CardArt.sparks(p, Math.round(110 * keep), 520, r, 1.5f, rgb, 11);
			CardArt.sparks(p, Math.round(40 * keep), 300, r - 0.18f, 1.8f, HudColors.mix(rgb, 0xFFFFFF, 0.5f), 29);
			g.pose().popPose();
		}
	}

	/** What the other cards were: they turn over one after another along the bottom. */
	private void others(GuiGraphics g, CardArt.Pen p, Deck d, long a, boolean calm) {
		float step = Math.min(24, (width - 16f) / d.size), size = Math.min(0.18f, step / (AuraCard.W + 14)), y = height - 23;
		for (int i = 0; i < d.size; i++) {
			float in = ease((a - OTHERS + 350) / 300f), u = calm ? (a > OTHERS ? 1 : 0) : Mth.clamp((a - OTHERS - i * 70) / 240f, 0, 1);
			if (in <= 0) return;
			AuraType aura = d.order.get(i);
			boolean yours = i == d.drawn;
			g.pose().pushPose();
			g.pose().translate(width / 2f + (i - (d.size - 1) / 2f) * step, y + (1 - in) * 40 - (yours ? 4 : 0), 640);
			g.pose().scale(size * Math.max(0.04f, Math.abs(Mth.cos(u * Mth.PI))), size, 1);
			if (u < 0.5f || aura == null) CardArt.back(p, AuraCard.W, AuraCard.H, 1 + i, 0);
			else {
				int rgb = HudColors.palette(aura);
				if (yours) CardArt.glow(p, AuraCard.W, AuraCard.H, 34, 0xFFFFFF, 0.9f);
				p.rect(-AuraCard.W / 2f, -AuraCard.H / 2f, AuraCard.W, AuraCard.H, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, yours ? 0.8f : 0.2f));
				p.clip(-AuraCard.W / 2f + 5, -AuraCard.H / 2f + 5, AuraCard.W - 10, AuraCard.H - 10);
				CardArt.scene(p, CardArt.scene(aura.id(), ""), rgb, -AuraCard.W / 2f, -AuraCard.H / 2f, AuraCard.W, AuraCard.H, AuraCard.time() + i, 2, true);
				p.free();
				g.pose().pushPose();
				g.pose().scale(4, 4, 0.1f);
				g.renderFakeItem(Icons.tome(aura.id()), -8, -8);
				g.pose().popPose();
			}
			g.pose().popPose();
		}
	}

	private void texts(GuiGraphics g, Deck d, long now, long open, long a) {
		float cx = width / 2f;
		if (a >= REVEAL) {
			// the name slams in above the card
			float u = Mth.clamp((a - REVEAL - 260) / 170f, 0, 1), top = height / 2f + 2 - AuraCard.H / 2f;
			if (u > 0) {
				String name = d.card.name().toUpperCase(Locale.ROOT);
				float size = Math.min(Math.min(2.2f, (top - 8) / 9f), (width - 16f) / font.width(name)) * (1 + 1.5f * (1 - u) * (1 - u));
				g.pose().pushPose();
				g.pose().translate(cx, top / 2f - 1, 0);
				g.pose().scale(size, size, 1);
				int w = font.width(name), dark = HudColors.argb(u, HudColors.mix(d.card.rgb(), 0x000000, 0.8f));
				for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) g.drawString(font, name, -w / 2 + o[0], -4 + o[1], dark, false);
				g.drawString(font, name, -w / 2, -4, HudColors.argb(Math.max(0.05f, u), HudColors.mix(d.card.rgb(), 0xFFFFFF, 0.5f)), false);
				g.pose().popPose();
			}
			if (a > OTHERS + d.size * 70L + 300) TrialHud.text(g, font, "Click to go on", cx, height - 6, 0.5625f, HudColors.argb(0.6f + 0.35f * Mth.sin(now / 260f), 0xFFFFFF));
			return;
		}
		if (a >= 0 || d.sentAt > 0) return;
		// out of the way of a card on its way up
		float in = Mth.clamp((open - 1050) / 300f, 0, 1) * Mth.clamp(1.15f - d.pull * 2.2f, 0, 1), y = Math.max(14, fanY() - 102);
		if (in <= 0.05f) return;
		TrialHud.text(g, font, "Pick a card", cx, y, 1.25f, HudColors.argb(in, GOLD));
		String line = !d.note.isEmpty() ? d.note : d.preview ? "A preview: it costs nothing and nothing changes."
				: d.price == 0 ? "This roll is free." : "The card you pull costs " + d.price + " Aura. You have " + d.have + ".";
		TrialHud.text(g, font, line, cx, y + 14, Math.min(0.75f, (width - 12f) / font.width(line)), HudColors.argb(in, d.note.isEmpty() ? 0xDEDBEA : 0xFFB05A));
		String how = "Scroll or point at a card · hold the button to pull it · Esc: leave";
		TrialHud.text(g, font, how, cx, Math.min(height - 12, fanY() + 64), Math.min(0.625f, (width - 12f) / font.width(how)), HudColors.argb(0.85f * in, 0xC9C3DA));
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
		if (deck == null) {
			super.onClose();
			return;
		}
		// no answer: the server said no, and why, in the chat
		if (deck.drawn < 0 && deck.sentAt > 0 && System.currentTimeMillis() - deck.sentAt > 2500) {
			deck.sentAt = 0;
			deck.pull = 0;
			deck.note = "That did not work. The chat says why.";
		}
	}

	/** Esc, or a click when it is over. While the card is still turning it only goes faster. */
	@Override
	public void onClose() {
		if (deck != null && deck.drawn >= 0) {
			long a = System.currentTimeMillis() - deck.drawnAt;
			if (a < REVEAL) {
				if (a < FLIP) deck.drawnAt = System.currentTimeMillis() - FLIP;
				return;
			}
			// the card breaks up and flies into you
			BlessingPicker.burst(width / 2 - AuraCard.W / 2, height / 2 + 2 - AuraCard.H / 2, AuraCard.W, AuraCard.H, deck.card.rgb());
			ClientSounds.ui(AuraSounds.WAVE_BLESSING_PICK.value(), 0.8f, 1.1f);
		}
		deck = null;
		super.onClose();
	}

	@Override
	public void mouseMoved(double x, double y) {
		if (!choosing()) return;
		int i = over(x, y);
		if (i >= 0) look(i);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (button != 0 || deck == null) return true;
		if (deck.drawn >= 0) {
			long a = System.currentTimeMillis() - deck.drawnAt;
			// the click that pulled the card doesn't skip it, and the face gets its moment
			if (a > 400 && a < FLIP || a > REVEAL + 900) onClose();
			return true;
		}
		int i = choosing() ? over(x, y) : -1;
		if (i >= 0) {
			look(i);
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
			look(deck.at + (scrolled > 0 ? -1 : 1));
			scrolled -= Math.signum(scrolled);
		}
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (deck != null) {
			if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
				if (choosing()) look(deck.at - 1);
				return true;
			}
			if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
				if (choosing()) look(deck.at + 1);
				return true;
			}
			if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) {
				if (deck.drawn >= 0 && System.currentTimeMillis() - deck.drawnAt > REVEAL + 900) onClose();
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
		if (minecraft == null || minecraft.player == null) deck = null;
	}
}
