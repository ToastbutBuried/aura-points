package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The style meter (5.93.0): a rank word that climbs while you fight and sinks when you stop, with your
 * combo under it. Toast's rule: only that, in the top right corner, no box and no list. A thin line at the edge lets
 * the word out from behind it and fills up to the next rank; every hit bounces the word and runs through its letters.
 * Ranks are climbed one by one, the old word breaks into pixels. AURAKILL has to be earned: only out of MYTHIC, with the
 * line full and one more hit. Then it slams in letter by letter and burns in the color of your own aura until it ends.
 * Only looks: it lives on this client, fed by the packets the HUD already gets (DAMAGE, CHAIN, STUNT), and pays
 * nothing. Option hud.styleMeter, moved and sized in /aurahud; reduced motion keeps word, combo and line, all still.
 */
public final class StyleMeter {

	private StyleMeter() {
	}

	/** The ranks: word, color and the score it starts at. */
	enum Rank {
		SPARK(0xD3DEEA, 0), RISING(0x6FD3FF, 60), FIERCE(0x7CF08A, 140), SAVAGE(0xFFE066, 240), RADIANT(0xFFA53D, 360), MYTHIC(0xFF5F4C, 500), AURAKILL(0xFFFFFF, 660);

		final int rgb, from;

		Rank(int rgb, int from) {
			this.rgb = rgb;
			this.from = from;
		}
	}

	private static final Rank[] RANKS = Rank.values();
	/** Unscaled size of the whole thing (the longest word and the combo under it). */
	static final int W = 88, H = 32;
	private static final int TOP = 800, SHOW_FROM = 18;
	private static final long MULTI_MILLIS = 1200, REST_MILLIS = 1200, LINE_MILLIS = 90, OUT_MILLIS = 170, GONE_MILLIS = 320;

	/** One rank at a time; how long MYTHIC has to hold before AURAKILL; the slam: silence, then a letter at a time. */
	private static final long CLIMB_MILLIS = 220, CHARGE_MILLIS = 1200, SLAM_WAIT = 120, SLAM_STEP = 45, SLAM_FALL = 80, SLAM_AGAIN = 6000;
	private static final int LETTERS = Rank.AURAKILL.name().length();
	private static final long SLAM_END = SLAM_WAIT + SLAM_STEP * (LETTERS - 1);

	private static float score = 0;
	private static int rank = 0, hits = 0, multi = 0;
	private static long lastAct = 0, lastHit = 0, lastKill = 0, lastStep = 0, rankAt = 0, rankSoundAt = 0, goneAt = 0;
	private static boolean shown = false;
	/** The bounce: how much bigger the word is right now, its speed, and the last hit (for the ripple). */
	private static float bounce = 0, speed = 0, ripple = 0;
	private static double lastFrame = 0, bounceAt = -10_000;
	/** The slam: when it began (0 = not), how many letters are down, and when the last one was. */
	private static long slamAt = 0, boomAt = 0;
	private static int landed = 0;
	private static float emit = 0;

	/** A square bit of light, in half units from the right end of the line (x to the left is negative). */
	private static final class Bit {
		float x, y, vx, vy, fall, age, life;
		int rgb, size;
		boolean flame;
	}

	private static final java.util.List<Bit> bits = new java.util.ArrayList<>();
	private static final java.util.Random random = new java.util.Random();

	/** Slides down below toasts and effect icons, and back up. */
	private static final Glide drop = new Glide(0);

	public static void clear() {
		score = 0;
		rank = hits = multi = 0;
		shown = false;
		goneAt = 0;
		bounce = speed = 0;
		slamAt = boomAt = 0;
		bits.clear();
	}

	public static boolean on() {
		return AuraClientConfig.STYLE_METER.get();
	}

	// ---------------------------------------------------------------
	// What you did
	// ---------------------------------------------------------------

	/** FxPacket.DAMAGE: value = damage * 10, text = "entity;flags". */
	static void onDamage(int tenths, String text, long now) {
		int flags;
		try {
			flags = Integer.parseInt(text.substring(text.indexOf(';') + 1));
		} catch (NumberFormatException e) {
			return;
		}
		boolean player = (flags & 1) != 0, kill = (flags & 2) != 0;
		// beams and burning hit many times a second: those count for little, one clean hit for a lot
		float worth = 6 + Math.min(14, tenths / 12f);
		add(now - lastHit < 150 ? worth * 0.2f : worth, now);
		lastHit = now;
		hits++;
		boolean crit = (flags & com.toast.aurapoints.ability.ImpactFeel.FLAG_CRIT) != 0;
		if (crit) add(12, now);
		kick(kill ? 14 : crit ? 11 : 8);
		if (!kill) return;
		multi = now - lastKill < MULTI_MILLIS ? multi + 1 : 1;
		lastKill = now;
		// kills close together are worth more and more
		add((player ? 150 : 40) + (multi == 1 ? 0 : multi == 2 ? 25 : multi == 3 ? 40 : 50), now);
		if ((flags & com.toast.aurapoints.ScreenFxHooks.FLAG_LAST_WAVE_MOB) != 0) add(80, now);
	}

	public static void onChain() {
		if (!on()) return;
		add(45, System.currentTimeMillis());
		kick(10);
	}

	static void onStunt(long now) {
		if (!on()) return;
		add(70, now);
		kick(13);
	}

	/** A push on the bounce; pushes while it still swings add up a little, never without end. */
	private static void kick(float push) {
		speed = Math.min(16, speed * 0.4f + push);
		ripple = push / 13f;
		bounceAt = AuraCard.now();
		// hits knock sparks off the word, more the higher you are
		if (shown && rank >= 2) spray(rank - 1 + (push >= 13 ? 6 : 0), color(rank), 26 + 5 * rank, 60);
	}

	// ---------------------------------------------------------------
	// Bits
	// ---------------------------------------------------------------

	private static Bit bit(float x, float y, float vx, float vy, float fall, float life, int rgb) {
		Bit b = new Bit();
		b.x = x;
		b.y = y;
		b.vx = vx;
		b.vy = vy;
		b.fall = fall;
		b.life = life;
		b.rgb = rgb;
		b.size = 3 + random.nextInt(3);
		if (bits.size() < 220 && !AuraClientConfig.calm()) bits.add(b);
		return b;
	}

	/** The width of a rank's word in half units. */
	private static float wide(int rank) {
		return Minecraft.getInstance().font.width(RANKS[rank].name()) * big(rank) * 2;
	}

	private static float big(int rank) {
		return rank == Rank.AURAKILL.ordinal() ? 1.7f : 1.5f;
	}

	/** Bits off the whole word, up and to the sides, then down. */
	private static void spray(int n, int rgb, float side, float up) {
		float w = wide(rank);
		for (int i = 0; i < n; i++)
			bit(-10 - random.nextFloat() * w, 12 + random.nextFloat() * 14, (random.nextFloat() - 0.5f) * 2 * side, -up * (0.3f + random.nextFloat()), 260, 0.35f + random.nextFloat() * 0.3f, rgb);
	}

	/** Bits flying away from one place. */
	private static void burst(float x, float y, int n, float fast, int rgb) {
		for (int i = 0; i < n; i++) {
			float a = random.nextFloat() * Mth.TWO_PI, v = fast * (0.35f + 0.65f * random.nextFloat());
			bit(x, y, Mth.cos(a) * v, Mth.sin(a) * v, 90, 0.3f + random.nextFloat() * 0.35f, rgb);
		}
	}

	/** What the ranks give off by themselves, and the slam's landings. */
	private static void live(float dt, long now) {
		for (int i = bits.size() - 1; i >= 0; i--) {
			Bit b = bits.get(i);
			b.age += dt;
			if (b.age >= b.life) {
				bits.remove(i);
				continue;
			}
			b.vy += b.fall * dt;
			b.x += b.vx * dt;
			b.y += b.vy * dt;
		}
		if (!shown || AuraClientConfig.calm()) return;
		int top = Rank.AURAKILL.ordinal();
		if (slamAt > 0) {
			while (landed < LETTERS && now - slamAt >= SLAM_WAIT + SLAM_STEP * landed) {
				landed++;
				burst(-10 - wide(top) * (1 - (landed - 0.5f) / LETTERS), 26, 5, 90, 0xFFFFFF);
				if (landed < LETTERS) continue;
				boomAt = now;
				kick(16);
				burst(-10 - wide(top) / 2, 19, 34, 190, color(top));
				burst(-10 - wide(top) / 2, 19, 12, 120, 0xFFFFFF);
			}
			if (landed == LETTERS) slamAt = 0;
			return;
		}
		if (rank == top) {
			// it burns, higher right after a hit
			emit += dt * (130 + 260 * Math.max(0, bounce));
			for (; emit >= 1; emit--) {
				// taller in the middle of the word than at its ends
				float at = random.nextFloat(), mid = 1 - Math.abs(at - 0.5f) * 1.1f;
				Bit b = bit(-9 - at * wide(top), 13 + random.nextFloat() * 10, (random.nextFloat() - 0.5f) * 10, -30 - random.nextFloat() * 34 * mid, -20, 0.28f + random.nextFloat() * 0.34f, color(top));
				b.flame = true;
				b.size = 5 + random.nextInt(3);
			}
		} else if (rank == top - 1) {
			// the line pulls bits in, faster and faster as it fills
			emit += dt * 50 * charge();
			for (; emit >= 1; emit--) {
				float life = 0.45f, x = -60 - random.nextFloat() * 130, y = random.nextFloat() * 56, to = 4 + random.nextFloat() * 52;
				bit(x, y, (-4 - x) / life, (to - y) / life, 0, life, random.nextInt(3) == 0 ? 0xFFFFFF : color(top));
			}
		} else emit = 0;
	}

	/** 0 to 1: how close MYTHIC is to AURAKILL. */
	private static float charge() {
		int from = Rank.MYTHIC.from;
		return Mth.clamp((score - from) / (Rank.AURAKILL.from - 6f - from), 0f, 1f);
	}

	private static void drawBits(GuiGraphics g, float right, float y, float s) {
		if (bits.isEmpty()) return;
		g.pose().pushPose();
		g.pose().translate(right, y, 0);
		g.pose().scale(s / 2, s / 2, 1);
		g.drawManaged(() -> {
			for (Bit b : bits) {
				float t = b.age / b.life;
				// white, then its color, then dark: hard steps, and smaller toward the end
				int c = t < (b.flame ? 0.3f : 0.18f) ? HudColors.mix(b.rgb, 0xFFFFFF, 0.7f) : t < 0.68f ? b.rgb : HudColors.mix(b.rgb, 0x000000, 0.4f);
				int size = Math.max(1, Math.round(b.size * (b.flame ? 1.05f - t * 0.8f : t < 0.6f ? 1 : 0.5f)));
				int x = Math.round(b.x) - size / 2, at = Math.round(b.y) - size / 2;
				g.fill(x, at, x + size, at + size, 0xFF000000 | c);
			}
		});
		g.pose().popPose();
	}

	private static void add(float worth, long now) {
		step(now);
		// AURAKILL only out of a MYTHIC that held for a moment: until then the line is full and waits for one more hit
		boolean earned = rank == Rank.AURAKILL.ordinal() || rank == Rank.MYTHIC.ordinal() && now - rankAt >= CHARGE_MILLIS;
		score = Math.min(earned ? TOP : Rank.AURAKILL.from - 1, score + worth);
		lastAct = now;
		if (!shown && score >= SHOW_FROM) {
			shown = true;
			goneAt = 0;
			rankAt = now;
		}
		climb(now);
	}

	/** One rank up if the score allows it: the old word breaks, the new one comes. */
	private static void climb(long now) {
		if (!shown || rank + 1 >= RANKS.length || score < RANKS[rank + 1].from || now - rankAt < CLIMB_MILLIS) return;
		spray(10 + 4 * rank, color(rank), 60 + 10 * rank, 70);
		rank++;
		rankAt = now;
		if (rank == Rank.AURAKILL.ordinal()) {
			score = Math.max(score, Rank.AURAKILL.from + 60); // it lasts a little, whatever you do
			if (now - boomAt > SLAM_AGAIN) {
				slamAt = now;
				landed = 0;
				rankSoundAt = now;
				ClientSounds.aurakill();
			}
			return;
		}
		// one soft sound for the high ranks only, and not again and again at the border
		if (rank >= Rank.RADIANT.ordinal() && now - rankSoundAt > 4000) {
			rankSoundAt = now;
			ClientSounds.rankUp();
		}
	}

	/** Time takes style away: slowly while you fight, faster once you rest, faster the higher you are. */
	private static void step(long now) {
		float dt = Mth.clamp((now - lastStep) / 1000f, 0f, 5f);
		lastStep = now;
		if (score <= 0) return;
		climb(now);
		score -= dt * (now - lastAct < REST_MILLIS ? 4 + 4 * rank : 22 + 16 * rank);
		// a little slack, so a rank does not flicker at its border
		while (rank > 0 && score < RANKS[rank].from - 12) {
			// the top rank does not just change its word, it crumbles
			if (rank == Rank.AURAKILL.ordinal()) {
				slamAt = 0;
				spray(40, HudColors.mix(color(rank), 0x808088, 0.4f), 16, 8);
			}
			rank--;
			rankAt = now - 10_000;
		}
		if (score > 0) return;
		score = 0;
		rank = hits = multi = 0;
		if (shown) goneAt = now;
		shown = false;
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || !on() || mc.screen instanceof HudEditorScreen) return;
		long now = System.currentTimeMillis();
		if (!mc.isPaused()) step(now);
		else lastStep = now;
		if (!shown && (goneAt == 0 || now - goneAt > GONE_MILLIS)) {
			lastFrame = 0;
			return;
		}
		double frame = AuraCard.now();
		float dt = lastFrame == 0 ? 0 : (float) Math.min(0.1, (frame - lastFrame) / 1000);
		if (lastFrame == 0) drop.set(below(mc, g.guiWidth()));
		else drop.to(below(mc, g.guiWidth()), 14, dt);
		lastFrame = frame;
		swing(dt);
		if (!mc.isPaused()) live(dt, now);
		int[] at = HudLayout.style(g.guiWidth(), g.guiHeight());
		boolean moved = AuraClientConfig.STYLE_OFFSET_X.get() != 0 || AuraClientConfig.STYLE_OFFSET_Y.get() != 0;
		float y = at[1] + (moved ? 0 : AuraCard.onPixel(drop.at)), s = HudLayout.styleScale();
		boolean top = shown && rank == Rank.AURAKILL.ordinal();
		if (top) drawBits(g, at[0] + W * s, y, s); // flames burn behind the word, everything else flies in front
		draw(g, mc.font, at[0], y, rank, score, hits, now - rankAt, shown ? -1 : now - goneAt, Mth.clamp(bounce, -0.1f, 0.42f), now); // many kills at once must not shrink it
		if (!top) drawBits(g, at[0] + W * s, y, s);
		else if (boomAt > 0) boom(g, at[0] + W * s, y, s, now - boomAt);
	}

	/** The last letter is down: a square frame jumps outward and a line runs along the top of the screen. Hard steps, half a second. */
	private static void boom(GuiGraphics g, float right, float y, float s, long age) {
		float light = AuraClientConfig.flash();
		if (age > 480 || light <= 0 || AuraClientConfig.calm()) return;
		int rgb = color(Rank.AURAKILL.ordinal());
		if (age < 210) {
			int k = (int) (age / 70), out = 2 + 4 * k, x0 = -5 - Math.round(wide(Rank.AURAKILL.ordinal()) / 2) - out, x1 = -5 + out, y0 = 1 - out, y1 = 18 + out;
			int c = HudColors.argb(light * (1f - 0.3f * k), k == 0 ? 0xFFFFFF : rgb);
			g.pose().pushPose();
			g.pose().translate(right, y, 0);
			g.pose().scale(s, s, 1);
			g.fill(x0 + 1, y0, x1 - 1, y0 + 1, c);
			g.fill(x0 + 1, y1 - 1, x1 - 1, y1, c);
			g.fill(x0, y0 + 1, x0 + 1, y1 - 1, c);
			g.fill(x1 - 1, y0 + 1, x1, y1 - 1, c);
			g.pose().popPose();
		}
		int w = g.guiWidth(), step = w / 24, head = w - (int) (age / 40) * step;
		for (int i = 0; i < 5; i++) {
			int x = head + i * step;
			if (x < w) g.fill(Math.max(x, w / 2), 0, Math.max(x + step, w / 2), 2, HudColors.argb(light * (1f - 0.2f * i), i == 0 ? 0xFFFFFF : rgb));
		}
	}

	/** How far down the corner is taken: a toast, one or two rows of effect icons, boss bars, the Summoner's badge. */
	private static float below(Minecraft mc, int guiW) {
		float y = 0;
		if (ScreenFx.pointsToastUp(mc) || mc.getToasts().getToast(net.minecraft.client.gui.components.toasts.Toast.class, net.minecraft.client.gui.components.toasts.Toast.NO_TOKEN) != null) y = 32;
		for (var e : mc.player.getActiveEffects()) if (e.showIcon()) y = Math.max(y, e.getEffect().value().isBeneficial() ? 24 : 50);
		// in a small window the boss bars reach into the corner
		if (guiW < 376) y = Math.max(y, 19 * ((com.toast.aurapoints.mixin.BossHealthOverlayAccessor) mc.gui.getBossOverlay()).aurapoints$events().size());
		return y > 18 && SummonFx.active() && AuraClientConfig.ARMY_BADGE.get() ? 82 : y;
	}

	/** An underdamped spring in small steps, the same at any frame rate. */
	private static void swing(float dt) {
		for (float left = dt; left > 0; left -= 0.004f) {
			float h = Math.min(0.004f, left);
			speed += (-820 * bounce - 13 * speed) * h;
			bounce += speed * h;
		}
	}

	/** What /aurahud shows: a made-up fight, bouncing now and then. */
	static void sample(GuiGraphics g, Font font, int x, int y, long now) {
		float t = now % 1100 / 1000f, b = 0.24f * (float) (Math.exp(-6.5 * t) * Math.sin(28 * t));
		draw(g, font, x, y, Rank.SAVAGE.ordinal(), 300, 23, 10_000, -1, b, now);
	}

	/** {@code gone}: millis since it ended, -1 while it lives. */
	private static void draw(GuiGraphics g, Font font, int x, float y, int rank, float score, int hits, long rankAge, long gone, float bounce, long now) {
		boolean calm = AuraClientConfig.calm();
		Rank r = RANKS[rank];
		boolean peak = r == Rank.AURAKILL, slam = peak && slamAt > 0 && !calm;
		int rgb = color(rank);
		float s = HudLayout.styleScale();
		if (calm) bounce = 0;
		// how far the word is out from behind the line, and how tall the line is
		float out = calm ? 1f : gone >= 0 ? 1f - ease(gone / (float) OUT_MILLIS) : slam || peak && boomAt > 0 && now - boomAt < 1000 ? 1f : ease((rankAge - (rank == 0 ? LINE_MILLIS : 0)) / (float) OUT_MILLIS);
		float tall = calm ? 1f : gone >= 0 ? 1f - ease((gone - OUT_MILLIS) / (float) (GONE_MILLIS - OUT_MILLIS)) : rank == 0 ? ease(rankAge / (float) LINE_MILLIS) : 1f;
		if (tall <= 0.02f) return;
		// each hit knocks the line toward the edge of the screen for a moment
		int knock = bounce > 0.08f || slam && landed > 0 && landed % 2 == 0 ? 1 : 0;
		// MYTHIC with a full line: it beats, one more hit
		boolean ready = r == Rank.MYTHIC && gone < 0 && charge() >= 0.9f && rankAge >= CHARGE_MILLIS;

		g.pose().pushPose();
		g.pose().translate(x + W * s, y, 0); // the right edge, everything grows to the left
		g.pose().scale(s, s, 1);
		int from = r.from, to = rank + 1 < RANKS.length ? RANKS[rank + 1].from : TOP;
		float full = Mth.clamp((score - from) / (to - from), 0f, 1f);
		int h = Math.max(2, Math.round(28 * tall)), top = 1 + (28 - h) / 2, lit = Math.round(h * full);
		g.fill(-3 + knock, top - 1, knock, top + h + 1, 0xB0101018);
		g.fill(-2 + knock, top, -1 + knock, top + h, HudColors.argb(1f, HudColors.mix(rgb, 0x000000, 0.55f)));
		if (lit > 0) g.fill(-2 + knock, top + h - lit, -1 + knock, top + h, HudColors.argb(1f, slam || rankAge < 120 || bounce > 0.12f || ready && !calm && now % 400 < 200 ? 0xFFFFFF : rgb));
		g.pose().popPose();
		if (out <= 0.01f) return;

		// the word comes out from behind the line: nothing is drawn right of it
		float edge = x + (W - 5) * s, hide = (1 - out) * W * s;
		g.enableScissor(0, 0, Math.max(0, Mth.floor(edge)), g.guiHeight());
		int ink = !slam && rankAge < 90 && !calm ? 0xFFFFFF : HudColors.mix(rgb, 0xFFFFFF, Mth.clamp(bounce * 2.2f + (peak ? 0.72f : 0f), 0f, peak ? 1f : 0.6f));
		int dark = HudColors.mix(rgb, 0x000000, peak ? 0.5f : 0.82f);
		float shake = calm || r != Rank.MYTHIC || gone >= 0 ? 0 : charge();
		word(g, font, r.name(), edge + hide, y + 9.5f * s, big(rank) * s, bounce, rank, ink, dark, calm, now, slam ? now - slamAt : -1, shake);
		if (!slam) word(g, font, "×" + Math.min(hits, 999), edge + hide * 1.6f, y + 24 * s, s, bounce * 1.5f, 0, HudColors.mix(rgb, 0xFFFFFF, 0.65f), 0x101018, calm, now, -1, 0);
		g.disableScissor();
	}

	/** A word with its right end at x and its middle at y, letter by letter: outlined, bouncing from the line, rippling. {@code slam}: millis of the slam, -1 without; {@code shake}: 0 to 1. */
	private static void word(GuiGraphics g, Font font, String word, float x, float y, float size, float bounce, int lively, int ink, int dark, boolean calm, long now, long slam, float shake) {
		float scale = AuraCard.crisp(size * (1 + bounce)), at = x - font.width(word) * scale;
		int n = word.length();
		double since = AuraCard.now() - bounceAt;
		for (int i = 0; i < n; i++) {
			String c = word.substring(i, i + 1);
			float up = 0, side = 0, large = scale;
			int tone = ink;
			if (!calm) {
				// a hit runs from the line through the letters; the high ranks never quite stand still
				float t = (float) (since - (n - 1 - i) * 24) / 170f;
				if (t > 0 && t < 1) up = 4f * ripple * Mth.sin(t * Mth.PI) * size;
				if (lively >= 3) up += (lively - 2) * 0.35f * Mth.sin(now % 100_000 / 130f - i * 0.8f) * size;
				if (shake > 0.15f) {
					// another place 15 times a second, further out the fuller the line is
					int h = (int) (now / 66 * 31 + i * 17) * 0x9E3779B9;
					side = ((h >>> 28) / 7.5f - 1) * shake * 0.9f * size;
					up += ((h >>> 20 & 15) / 7.5f - 1) * shake * 0.9f * size;
				}
			}
			if (slam >= 0) {
				// it falls out of the screen onto its place
				float t = (slam - SLAM_WAIT - SLAM_STEP * i + SLAM_FALL) / (float) SLAM_FALL;
				if (t <= 0) {
					at += font.width(c) * scale;
					continue;
				}
				if (t < 1) large = AuraCard.crisp(scale * (1 + 1.6f * (1 - t * t)));
				if (t < 1.9f) tone = 0xFFFFFF;
			}
			g.pose().pushPose();
			g.pose().translate(AuraCard.onPixel(at + side - font.width(c) * (large - scale) / 2), AuraCard.onPixel(y - up), 0);
			g.pose().scale(large, large, 1);
			int d = 0xFF000000 | dark;
			g.drawString(font, c, -1, -4, d, false);
			g.drawString(font, c, 1, -4, d, false);
			g.drawString(font, c, 0, -5, d, false);
			g.drawString(font, c, 0, -3, d, false);
			g.drawString(font, c, 1, -3, d, false);
			g.pose().translate(0, 0, 0.1f);
			g.drawString(font, c, 0, -4, 0xFF000000 | tone, false);
			g.pose().popPose();
			at += font.width(c) * scale;
		}
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0f, 1f);
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** A rank's color; the top one is your own aura's, light enough to read in the dark ones. */
	private static int color(int rank) {
		if (rank != Rank.AURAKILL.ordinal()) return RANKS[rank].rgb;
		var aura = com.toast.aurapoints.network.ClientAuraState.aura;
		int c = aura == null ? 0xFFD24A : HudColors.of(aura) & 0xFFFFFF;
		float light = ((c >> 16 & 255) * 0.3f + (c >> 8 & 255) * 0.59f + (c & 255) * 0.11f) / 255f;
		return light < 0.5f ? HudColors.mix(c, 0xFFFFFF, 0.5f - light * 0.6f) : c;
	}
}
