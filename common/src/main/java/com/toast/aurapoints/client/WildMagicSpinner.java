package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.arena.WaveWildMagic;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * CLIENT ONLY. Wild Magic's spinner (5.88.0, FxPacket.WILD_MAGIC, the server side is arena/WaveWildMagic). One ability
 * after another lifts out of its slot and docks beside the spinner while percents race past. Every value that lands hits
 * the whole frame with one number, its {@code strength} (tiny at first, 1 for the last): the jump in size and what stays
 * of it, shake, tilt, sparks and sound all follow it, so the spinner swells and rocks harder the slower it gets. Then it
 * teases between a good and a bad value, slams one last time and stands still.
 * The values are the server's; the order on the reel and the tease are made up here and give nothing away.
 * Reduced motion: no shake, tilt, jumps or falling shards.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WildMagicSpinner {

	private WildMagicSpinner() {
	}

	static final int PURPLE = 0xC77BFF, GOLD = 0xFFD34E;
	private static final char FIELD = '\u001F';
	private static final Random RANDOM = new Random();
	/** The frame (before scaling). */
	private static final int W = 124, H = 54;
	/** How much bigger the frame has got by the last slam. */
	private static final float SWELL = 0.24f;

	/** How the reel ends: straight on, tips over, tips and rolls back, or both. */
	public enum Tease { STRAIGHT, OVER, BACK, DOUBLE }

	private static Show show;
	/** The question after the spin (WildMagicScreen draws it); null = none. */
	static Ask ask;
	private static final Map<Ability, Integer> TAGS = new EnumMap<>(Ability.class);
	private static final Map<Ability, Long> TAG_SINCE = new EnumMap<>(Ability.class);
	/** Where each ability's slot was last drawn: middle x, middle y, size on screen, time. */
	private static final Map<Ability, float[]> SLOT_AT = new EnumMap<>(Ability.class);
	private static final Map<Ability, Long> SLOT_SEEN = new EnumMap<>(Ability.class);

	/** The set is spun: keep it, or pay for a new one. */
	static final class Ask {
		int set, free, price, done, all;
		long until, since = System.currentTimeMillis();
		final List<Entry> values = new ArrayList<>();
		boolean answered;
	}

	record Entry(Ability ability, int value) {
	}

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	/** From ScreenFx; see WaveWildMagic for the texts. */
	public static void onPacket(String text) {
		String[] f = text.split(String.valueOf(FIELD), -1);
		Minecraft mc = Minecraft.getInstance();
		switch (f[0]) {
			case "spin" -> {
				List<Entry> list = entries(f[4]);
				if (list.isEmpty()) return;
				ask = null;
				Tease forced = f.length > 5 && !f[5].isEmpty() ? Tease.valueOf(f[5]) : null;
				show = new Show(number(f[1]), f[2].equals("1"), f[3].equals("1"), list, forced);
				for (Entry e : list) TAGS.remove(e.ability);
				WildMagicScreen.open(mc);
			}
			case "ask" -> {
				Ask a = new Ask();
				a.set = number(f[1]);
				a.free = number(f[2]);
				a.price = number(f[3]);
				a.until = a.since + number(f[4]) * 50L;
				a.values.addAll(entries(f[5]));
				ask = a;
				show = null;
				tags(f[5]);
				WildMagicScreen.open(mc);
			}
			case "wait" -> {
				if (ask == null) return;
				ask.done = number(f[1]);
				ask.all = number(f[2]);
				ask.until = System.currentTimeMillis() + number(f[3]) * 50L;
			}
			case "done", "tags" -> {
				ask = null;
				show = null;
				tags(f[1]);
			}
			case "clear" -> clear();
			default -> {
			}
		}
	}

	static void clear() {
		show = null;
		ask = null;
		TAGS.clear();
		TAG_SINCE.clear();
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static List<Entry> entries(String s) {
		List<Entry> out = new ArrayList<>();
		for (String one : s.split(",")) {
			int c = one.indexOf(':');
			if (c <= 0) continue;
			try {
				out.add(new Entry(Ability.valueOf(one.substring(0, c)), number(one.substring(c + 1))));
			} catch (IllegalArgumentException ignored) {
				// an ability this version doesn't know
			}
		}
		return out;
	}

	private static void tags(String s) {
		TAGS.clear();
		for (Entry e : entries(s)) TAGS.put(e.ability, e.value);
	}

	/** The spinner or its question is up. */
	static boolean busy() {
		return show != null || ask != null;
	}

	static boolean spinning() {
		return show != null;
	}

	/** Space, a click: straight to this ability's last slam; after it, on to the next ability. */
	static void skip() {
		if (show != null) show.skip(System.currentTimeMillis());
	}

	// ---------------------------------------------------------------
	// The slots on the ability panel
	// ---------------------------------------------------------------

	/** Both HUD styles, over a slot's icon (the pose is the slot's): remembers the place, dims, shows the value tag. */
	public static void slot(GuiGraphics g, Ability ability, int x0, int y0, int size) {
		if (show == null && TAGS.isEmpty()) return;
		long now = System.currentTimeMillis();
		Matrix4f m = g.pose().last().pose();
		Vector4f mid = m.transform(new Vector4f(x0 + size / 2f, y0 + size / 2f, 0, 1)), edge = m.transform(new Vector4f(x0 + size, y0 + size / 2f, 0, 1));
		SLOT_AT.put(ability, new float[]{mid.x, mid.y, (edge.x - mid.x) * 2});
		SLOT_SEEN.put(ability, now);
		g.pose().pushPose();
		g.pose().translate(0, 0, 260);
		if (show != null) {
			// the one that spins has left its slot, the others wait in the dark
			boolean lifted = show.current() != null && show.current().ability == ability && show.current().lifted(now);
			g.fill(x0 + 1, y0 + 1, x0 + size - 1, y0 + size - 1, lifted ? 0xF00A0A12 : 0x8C06060C);
		}
		Integer v = TAGS.get(ability);
		if (v != null) {
			Font font = Minecraft.getInstance().font;
			String s = v + "%";
			int rgb = color(v);
			float w = font.width(s) * 0.5f;
			Long since = TAG_SINCE.get(ability);
			float pop = since == null || AuraClientConfig.calm() ? 0 : Math.max(0, 1 - (now - since) / 260f);
			g.pose().translate(x0 + size / 2f, y0, 0);
			g.pose().scale(1 + pop, 1 + pop, 1);
			int hw = Mth.ceil(w / 2) + 2;
			g.fill(-hw, -3, hw, 3, 0xFF0A0A12);
			g.fill(-hw, 3, hw, 4, 0xFF000000 | rgb);
			g.pose().scale(0.5f, 0.5f, 1);
			g.drawString(font, s, -font.width(s) / 2, -4, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.25f + 0.75f * pop), false);
		}
		g.pose().popPose();
	}

	/** The middle of an ability's slot and its size; beside the hotbar when the panel isn't shown. */
	private static float[] home(Ability a, int w, int h) {
		Long seen = SLOT_SEEN.get(a);
		if (seen != null && System.currentTimeMillis() - seen < 500) return SLOT_AT.get(a);
		return new float[]{w / 2f - 130, h - 16, 22};
	}

	// ---------------------------------------------------------------
	// Colours
	// ---------------------------------------------------------------

	/** Green for a short cooldown, red for a long one (blue and orange in the red-green palette). */
	static int color(int v) {
		boolean rg = AuraClientConfig.PALETTE.get() == AuraClientConfig.Palette.RED_GREEN;
		if (v <= 100) return HudColors.mix(0xFFE27A, rg ? 0x45B4FF : 0x46E886, Math.min(1, (100 - v) / 35f));
		return HudColors.mix(0xFFB24A, rg ? 0xFF7A00 : 0xFF2E36, Math.min(1, (v - 100) / 35f));
	}

	private static boolean jackpot(Ability a, int v) {
		return v <= (Ultimates.auraOf(a) != null ? 60 : 35);
	}

	// ---------------------------------------------------------------
	// Sparks: own little list, in screen pixels
	// ---------------------------------------------------------------

	private static final class Spark {
		float x, y, vx, vy, age, life, size, gravity;
		int rgb;
	}

	private static final int MAX_SPARKS = 420;
	private static final List<Spark> SPARKS = new ArrayList<>();
	private static long sparksAt;

	private static void spark(float x, float y, float vx, float vy, float life, float size, float gravity, int rgb) {
		if (SPARKS.size() >= MAX_SPARKS) return;
		Spark s = new Spark();
		s.x = x;
		s.y = y;
		s.vx = vx;
		s.vy = vy;
		s.life = life;
		s.size = size;
		s.gravity = gravity;
		s.rgb = rgb;
		SPARKS.add(s);
	}

	private static void drawSparks(GuiGraphics g, long now) {
		float dt = sparksAt == 0 ? 0 : Math.min(0.05f, (now - sparksAt) / 1000f);
		sparksAt = now;
		for (Iterator<Spark> it = SPARKS.iterator(); it.hasNext(); ) {
			Spark s = it.next();
			s.age += dt;
			if (s.age >= s.life) {
				it.remove();
				continue;
			}
			s.vy += s.gravity * dt;
			s.vx *= 1 - 1.6f * dt;
			s.x += s.vx * dt;
			s.y += s.vy * dt;
			float f = 1 - s.age / s.life;
			float speed = Mth.sqrt(s.vx * s.vx + s.vy * s.vy);
			float len = Math.min(9, speed * 0.035f) * f + 0.6f;
			float dx = speed < 1 ? 0 : s.vx / speed * len, dy = speed < 1 ? len : s.vy / speed * len;
			int c = HudColors.argb(Math.min(1, f * 1.8f), HudColors.mix(s.rgb, 0xFFFFFF, Math.max(0, f - 0.55f)));
			line(g, s.x - dx, s.y - dy, s.x, s.y, s.size * (0.5f + 0.5f * f), c);
		}
	}

	// ---------------------------------------------------------------
	// Shapes that aren't boxes
	// ---------------------------------------------------------------

	static void tri(GuiGraphics g, float ax, float ay, float bx, float by, float cx, float cy, int argb) {
		// GUI quads are culled from behind: the same turn as fill()
		if ((bx - ax) * (cy - ay) - (by - ay) * (cx - ax) > 0) {
			float x = bx, y = by;
			bx = cx;
			by = cy;
			cx = x;
			cy = y;
		}
		Matrix4f m = g.pose().last().pose();
		VertexConsumer v = g.bufferSource().getBuffer(RenderType.gui());
		v.addVertex(m, ax, ay, 0).setColor(argb);
		v.addVertex(m, bx, by, 0).setColor(argb);
		v.addVertex(m, cx, cy, 0).setColor(argb);
		v.addVertex(m, cx, cy, 0).setColor(argb);
	}

	static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float width, int argb) {
		float dx = x1 - x0, dy = y1 - y0, l = Mth.sqrt(dx * dx + dy * dy);
		if (l < 0.01f) return;
		float nx = -dy / l * width / 2, ny = dx / l * width / 2;
		tri(g, x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, argb);
		tri(g, x0 + nx, y0 + ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, argb);
	}

	/** The frame cut into triangles: the cracks run along their edges, and it breaks into exactly these. */
	private static final class Glass {
		static final int COLS = 8, ROWS = 4;
		final float[][] points = new float[(COLS + 1) * (ROWS + 1)][];
		/** Three points each. */
		final List<int[]> shards = new ArrayList<>();
		/** Two points each, nearest the hit first. */
		final List<int[]> edges = new ArrayList<>();
		final float[][] fly;

		Glass() {
			float hitX = (RANDOM.nextFloat() - 0.5f) * W * 0.5f, hitY = (RANDOM.nextFloat() - 0.5f) * H * 0.4f;
			for (int r = 0; r <= ROWS; r++) {
				for (int c = 0; c <= COLS; c++) {
					boolean ex = c == 0 || c == COLS, ey = r == 0 || r == ROWS;
					points[r * (COLS + 1) + c] = new float[]{
							-W / 2f + W * (c + (ex ? 0 : (RANDOM.nextFloat() - 0.5f) * 0.8f)) / COLS,
							-H / 2f + H * (r + (ey ? 0 : (RANDOM.nextFloat() - 0.5f) * 0.8f)) / ROWS};
				}
			}
			for (int r = 0; r < ROWS; r++) {
				for (int c = 0; c < COLS; c++) {
					int a = r * (COLS + 1) + c, b = a + 1, d = a + COLS + 1, e = d + 1;
					if (RANDOM.nextBoolean()) {
						shards.add(new int[]{a, b, d});
						shards.add(new int[]{b, e, d});
						edges.add(new int[]{b, d});
					} else {
						shards.add(new int[]{a, b, e});
						shards.add(new int[]{a, e, d});
						edges.add(new int[]{a, e});
					}
					if (r > 0) edges.add(new int[]{a, b});
					if (c > 0) edges.add(new int[]{a, d});
				}
			}
			edges.sort(java.util.Comparator.comparingDouble(e -> {
				double x = (points[e[0]][0] + points[e[1]][0]) / 2 - hitX, y = ((points[e[0]][1] + points[e[1]][1]) / 2 - hitY) * 1.6;
				return x * x + y * y + (e[0] * 37 + e[1] * 17) % 97 * 4; // ragged, not a perfect circle
			}));
			fly = new float[shards.size()][];
			for (int i = 0; i < fly.length; i++) {
				float[] m = middle(i);
				fly[i] = new float[]{(m[0] - hitX) * (2.2f + RANDOM.nextFloat() * 2.4f), (m[1] - hitY) * 3f - 60 - RANDOM.nextFloat() * 90, (RANDOM.nextFloat() - 0.5f) * 900, RANDOM.nextFloat()};
			}
		}

		float[] middle(int i) {
			int[] s = shards.get(i);
			return new float[]{(points[s[0]][0] + points[s[1]][0] + points[s[2]][0]) / 3, (points[s[0]][1] + points[s[1]][1] + points[s[2]][1]) / 3};
		}

		/** The broken frame {@code sec} after the break; {@code drop} = how far down the screen ends. */
		void falling(GuiGraphics g, float sec, float drop, int rim) {
			for (int i = 0; i < fly.length; i++) {
				float[] f = fly[i];
				float x = f[0] * sec, y = f[1] * sec + 430 * sec * sec;
				if (y < drop) shard(g, i, x, y, f[2] * sec, 1, rim);
			}
		}

		/** The frame putting itself together, {@code t} 0..1. */
		void building(GuiGraphics g, float t, float drop, int rim) {
			for (int i = 0; i < fly.length; i++) {
				float[] f = fly[i];
				float u = Mth.clamp((t - f[3] * 0.35f) / 0.65f, 0, 1), away = (1 - u) * (1 - u) * (1 - u);
				shard(g, i, f[0] * 0.9f * away, drop * away, f[2] * away, 1, rim);
			}
		}

		private void shard(GuiGraphics g, int i, float dx, float dy, float degrees, float size, int rim) {
			int[] s = shards.get(i);
			float[] m = middle(i);
			g.pose().pushPose();
			g.pose().translate(m[0] + dx, m[1] + dy, 0);
			g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
			g.pose().scale(size, size, 1);
			float[] a = points[s[0]], b = points[s[1]], c = points[s[2]];
			int body = i % 3 == 0 ? 0xFF1E1C2C : i % 3 == 1 ? 0xFF15141F : 0xFF272438;
			tri(g, a[0] - m[0], a[1] - m[1], b[0] - m[0], b[1] - m[1], c[0] - m[0], c[1] - m[1], body);
			line(g, a[0] - m[0], a[1] - m[1], b[0] - m[0], b[1] - m[1], 0.8f, 0xFF000000 | HudColors.mix(rim, 0xFFFFFF, i % 4 == 0 ? 0.6f : 0.1f));
			g.pose().popPose();
		}

		/** The first {@code share} of the cracks. */
		void cracks(GuiGraphics g, float share, int rgb) {
			int n = Math.round(edges.size() * Mth.clamp(share, 0, 1));
			for (int i = 0; i < n; i++) {
				float[] a = points[edges.get(i)[0]], b = points[edges.get(i)[1]];
				line(g, a[0] + 0.5f, a[1] + 0.5f, b[0] + 0.5f, b[1] + 0.5f, 1.4f, 0xFF000000);
				line(g, a[0], a[1], b[0], b[1], 0.8f, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.55f));
			}
		}
	}

	// ---------------------------------------------------------------
	// One ability's spin
	// ---------------------------------------------------------------

	private static final class Spin {
		final Ability ability;
		final int value;
		final ItemStack icon;
		final boolean jackpot;
		final Tease tease;
		/** Milliseconds: the icon is up, the last slam, the value leaves, the end. */
		final int up, slam, leave, end;
		/** The values on the reel, when each one lands and how hard (0..1); the last entry is only ever shown by the tease. */
		final List<Integer> strip = new ArrayList<>();
		final List<Integer> landsAt = new ArrayList<>();
		final List<Float> strength = new ArrayList<>();
		final int finalIndex, fastCount;
		/** The frame lands broken: more than 130% shatters it. */
		final boolean shatters;
		final float cracks;
		int landed = -1;
		long lastTickSound;
		boolean slammed, broke, tipped, left;

		Spin(Entry e, boolean first, Tease forced) {
			ability = e.ability;
			value = e.value;
			icon = Icons.ability(ability);
			jackpot = jackpot(ability, value);
			shatters = value > 130;
			cracks = value <= 100 ? 0 : shatters ? 1 : 0.12f + 0.5f * (value - 100) / 30f;
			Tease[] all = Tease.values();
			// a reroll is quick: no double tease there
			tease = forced != null ? forced : all[RANDOM.nextInt(first ? all.length : 3)];
			int min = Ultimates.auraOf(ability) != null ? 50 : 20;
			up = first ? 420 : 90;
			fastCount = first ? 16 : 6;
			int[] slow = first ? new int[]{80, 110, 145, 190, 245, 310} : new int[]{65, 90, 120};
			int t = up, last = -1;
			int n = fastCount + slow.length;
			for (int i = 0; i < n; i++) {
				int v;
				do v = min + 5 * RANDOM.nextInt((150 - min) / 5 + 1);
				while (v == last);
				last = v;
				strip.add(v);
				t += i < fastCount ? (first ? 42 + i : 34) : slow[i - fastCount];
				landsAt.add(t);
				strength.add(i < fastCount ? 0.03f + 0.11f * i / fastCount : 0.2f + 0.62f * (i - fastCount + 1) / slow.length);
			}
			// the two the reel hangs between: the result and its opposite
			int other = value <= 100 ? 105 + 5 * RANDOM.nextInt(10) : min + 5 * RANDOM.nextInt(Math.max(1, (80 - min) / 5 + 1));
			boolean shownFirst = tease == Tease.BACK;
			strip.set(n - 1, shownFirst ? value : other);
			strip.add(shownFirst ? other : value);
			finalIndex = shownFirst ? n - 1 : n;
			slam = t + (first ? switch (tease) {
				case STRAIGHT -> 380;
				case OVER, BACK -> 700;
				case DOUBLE -> 950;
			} : tease == Tease.STRAIGHT ? 140 : 210);
			end = (first ? WaveWildMagic.SPIN_TICKS : WaveWildMagic.REROLL_TICKS) * 50;
			leave = end - (first ? 330 : 130);
		}

		boolean lifted(long now) {
			long t = show == null ? 0 : show.time(now);
			return t > 0 && t < end;
		}

		private static float drop(float u, float rest) {
			// it rests, then falls into the next one: fastest at the hit
			float f = Mth.clamp((u - rest) / (1 - rest), 0, 1);
			return f * f * f;
		}

		/** Where the reel stands: 3.4 = between the values 3 and 4. */
		float position(long t) {
			if (t >= slam) return finalIndex;
			int n = landsAt.size();
			if (t < up) return -1;
			int i = 0;
			while (i < n && landsAt.get(i) <= t) i++;
			if (i < n) {
				int from = i == 0 ? up : landsAt.get(i - 1);
				float u = (t - from) / (float) (landsAt.get(i) - from);
				return i - 1 + (i < fastCount ? u : drop(u, 0.3f));
			}
			int from = landsAt.get(n - 1);
			return n - 1 + lean((t - from) / (float) (slam - from));
		}

		/** The tease, 0 = on the value that just landed, 1 = on the next one. */
		private float lean(float u) {
			return switch (tease) {
				case STRAIGHT -> drop(u, 0.35f);
				case OVER -> u < 0.4f ? 0.5f * smooth(u / 0.4f) : u < 0.8f ? 0.5f + wobble(u) : 0.5f + 0.5f * drop((u - 0.8f) / 0.2f, 0);
				case BACK -> u < 0.4f ? 0.54f * smooth(u / 0.4f) : u < 0.8f ? 0.54f + wobble(u) : 0.54f * (1 - drop((u - 0.8f) / 0.2f, 0));
				case DOUBLE -> u < 0.28f ? 0.5f * smooth(u / 0.28f) : u < 0.5f ? Mth.lerp(smooth((u - 0.28f) / 0.22f), 0.5f, 0.12f)
						: u < 0.72f ? Mth.lerp(smooth((u - 0.5f) / 0.22f), 0.12f, 0.52f) : u < 0.88f ? 0.52f + wobble(u) : 0.52f + 0.48f * drop((u - 0.88f) / 0.12f, 0);
			};
		}

		private static float smooth(float f) {
			f = Mth.clamp(f, 0, 1);
			return f * f * (3 - 2 * f);
		}

		private static float wobble(float u) {
			return 0.035f * Mth.sin(u * 60);
		}

		/** 0..1 while it hangs between the two. */
		float tension(long t) {
			int from = landsAt.get(landsAt.size() - 1);
			return t < from || t >= slam ? 0 : Mth.clamp((t - from) / (float) (slam - from) * 1.6f, 0, 1);
		}
	}

	// ---------------------------------------------------------------
	// A whole set
	// ---------------------------------------------------------------

	private static final class Show {
		final int set;
		final boolean mage;
		final List<Spin> spins = new ArrayList<>();
		int at = 0;
		/** When the ability {@link #at} began. */
		long began = System.currentTimeMillis() + WaveWildMagic.LEAD_TICKS * 50L;
		final long opened = System.currentTimeMillis();
		boolean skipped;
		long over;
		Glass glass = new Glass();
		/** The frame now is in pieces (the one before broke it): the next spin puts it together. */
		boolean inPieces;
		// what the last hit did
		long hitAt;
		float hit, swell, swellFrom;
		int side = 1;

		Show(int set, boolean first, boolean mage, List<Entry> list, Tease forced) {
			this.set = set;
			this.mage = mage;
			for (Entry e : list) spins.add(new Spin(e, first, forced));
			SPARKS.clear();
			ClientSounds.ui(AuraSounds.WILD_BUILD.value(), 0.7f, 1f);
		}

		Spin current() {
			return at < spins.size() ? spins.get(at) : null;
		}

		long time(long now) {
			return now - began;
		}

		void skip(long now) {
			Spin s = current();
			if (s == null) return;
			long t = time(now);
			if (t < s.slam) {
				skipped = true;
				s.landed = s.landsAt.size() - 1;
				swell = swellFrom = SWELL;
				began = now - s.slam;
			} else if (t > s.slam + 250 && t < s.leave) {
				skipped = true;
				began = now - s.leave;
			}
		}

		private float keep() {
			return AuraClientConfig.effectKeep();
		}

		/** Everything a landing value does to the frame, by its strength; the pose's values are last frame's. */
		private void land(long now, int value, float k, Frame f) {
			boolean calm = AuraClientConfig.calm();
			hitAt = now;
			hit = k;
			side = -side;
			swellFrom = swell(now);
			if (calm) return;
			int n = Math.round((2 + 30 * k * k + 8 * k) * keep());
			burst(f, n, color(value), 35 + 150 * k, 0.22f + 0.4f * k, 0.8f + 1.1f * k);
			if (k > 0.4f) CameraFx.punch(0.1f + 0.28f * k, 0.004f * k);
		}

		/** Sparks off the whole frame, outwards. */
		private void burst(Frame f, int n, int rgb, float speed, float life, float size) {
			for (int i = 0; i < n; i++) {
				float d = RANDOM.nextFloat() * 2 * (W + H), x, y, ox, oy;
				if (d < W) {
					x = d - W / 2f;
					y = -H / 2f;
					ox = 0;
					oy = -1;
				} else if (d < W + H) {
					x = W / 2f;
					y = d - W - H / 2f;
					ox = 1;
					oy = 0;
				} else if (d < 2 * W + H) {
					x = d - W - H - W / 2f;
					y = H / 2f;
					ox = 0;
					oy = 1;
				} else {
					x = -W / 2f;
					y = d - 2 * W - H - H / 2f;
					ox = -1;
					oy = 0;
				}
				float a = (RANDOM.nextFloat() - 0.5f) * 1.5f, cos = Mth.cos(a + f.tilt * Mth.DEG_TO_RAD), sin = Mth.sin(a + f.tilt * Mth.DEG_TO_RAD);
				float v = speed * (0.45f + RANDOM.nextFloat() * 0.8f);
				float c = Mth.cos(f.tilt * Mth.DEG_TO_RAD), s = Mth.sin(f.tilt * Mth.DEG_TO_RAD);
				spark(f.x + (x * c - y * s) * f.scale, f.y + (x * s + y * c) * f.scale, (ox * cos - oy * sin) * v, (ox * sin + oy * cos) * v,
						life * (0.6f + RANDOM.nextFloat() * 0.7f), size, 170, i % 4 == 0 ? HudColors.mix(rgb, 0xFFFFFF, 0.6f) : rgb);
			}
		}

		/** What stays of every jump: the frame keeps growing a little with each value. */
		private float swell(long now) {
			float f = Mth.clamp((now - hitAt) / 70f, 0, 1);
			return Mth.lerp(f, swellFrom, swell);
		}

		/** False = the show is over. */
		boolean draw(GuiGraphics g, Font font, int w, int h, long now) {
			boolean calm = AuraClientConfig.calm();
			Spin s = current();
			while (s != null && time(now) >= s.end) {
				// the value sits in its slot
				TAGS.put(s.ability, s.value);
				TAG_SINCE.put(s.ability, now);
				ClientSounds.ui(AuraSounds.WILD_SET.value(), 0.6f, s.value <= 100 ? 1.25f : 0.85f);
				began += s.end;
				if (began < now - 400) began = now; // the game stood still: no pile-up
				at++;
				inPieces = s.shatters;
				if (!inPieces) glass = new Glass();
				swell = swellFrom = 0;
				hit = 0;
				s = current();
				if (s == null) over = now;
				else if (inPieces) ClientSounds.ui(AuraSounds.WILD_BUILD.value(), 0.8f, 1.1f);
				else ClientSounds.ui(AuraSounds.WILD_LIFT.value(), 0.6f, 1f);
			}
			int x = w / 2, y = Math.max(64, Math.round(h * 0.28f));
			if (s == null) {
				float out = (now - over) / (WaveWildMagic.TAIL_TICKS * 50f);
				if (out < 1 && !inPieces) frame(g, x, y, 1 - out * out, 0, PURPLE, 1 - out);
				drawSparks(g, now);
				if (out >= 1) {
					if (skipped) WildMagicScreen.command("aura arena match blessing seen " + set);
					return false;
				}
				return true;
			}
			long t = time(now);
			Frame f = pose(s, t, now, x, y, calm);
			play(s, t, now, f, calm);
			f = pose(s, t, now, x, y, calm);

			int seen = Mth.clamp(Math.round(s.position(t)), 0, s.strip.size() - 1);
			boolean done = t >= s.slam;
			int rgb = t < s.up ? PURPLE : done ? color(s.value) : color(s.strip.get(seen));
			float since = (t - s.slam) / 1000f;
			float leaving = t < s.leave ? 0 : (t - s.leave) / (float) (s.end - s.leave);

			// the tug of war: the screen's edges beat in the colour it leans to
			float tension = s.tension(t);
			if (tension > 0 && !calm) {
				float beat = 0.55f + 0.45f * Mth.sin(now / 62f);
				StatusOverlays.edges(g, w, h, rgb, 0.4f * tension * beat * AuraClientConfig.flash(), Math.round(h * 0.07f));
			}

			// behind the frame: the light of a good one
			if (done && s.value < 100 && !calm) good(g, s, f, since, leaving);

			// the frame
			float intro = Mth.clamp((now - opened) / 360f, 0, 1);
			boolean gone = done && s.shatters && since > 0.14f;
			g.pose().pushPose();
			g.pose().translate(f.x, f.y, 0);
			g.pose().mulPose(Axis.ZP.rotationDegrees(f.tilt));
			g.pose().scale(f.scale, f.scale, 1);
			float flash = calm || hitAt == 0 ? 0 : hit * Math.max(0, 1 - (now - hitAt) / (80f + 120 * hit));
			if (gone) {
				if (!calm) glass.falling(g, since - 0.14f, (h - f.y) / f.scale + 20, rgb);
			} else if (inPieces && t < s.up && !calm) {
				glass.building(g, Math.max(0, t) / (float) s.up, (h - f.y) / f.scale + 20, PURPLE);
			} else {
				body(g, rgb, at == 0 ? intro : 1, flash, s.position(t), done);
				if (done && s.cracks > 0) glass.cracks(g, s.cracks * Math.min(1, since / 0.12f), rgb);
			}
			values(g, font, s, t, now, rgb, done, gone, since, leaving, calm);
			g.pose().popPose();

			name(g, font, s, f, t, rgb, leaving);
			icon(g, s, f, t, w, h, leaving, calm);
			if (leaving > 0) flyHome(g, font, s, f, leaving, w, h);
			drawSparks(g, now);
			return true;
		}

		/** Where and how the frame stands right now. */
		private Frame pose(Spin s, long t, long now, int x, int y, boolean calm) {
			Frame f = new Frame();
			f.x = x;
			f.y = y;
			f.scale = HudLayout.scale();
			if (calm) return f;
			float dt = hitAt == 0 ? 9999 : now - hitAt;
			boolean done = t >= s.slam;
			float grown = 1 + swell(now);
			// the jump: up at once, back down over a moment that gets longer with the weight
			float jump = hitAt == 0 ? 0 : (0.012f + 0.17f * hit * hit + 0.05f * hit) * (float) Math.exp(-dt / (45 + 70 * hit));
			if (done) {
				// the last one: the hardest jump, then dead still
				float pop = Math.max(0, 1 - (t - s.slam) / 190f);
				f.scale *= grown + 0.3f * pop * pop;
				return f;
			}
			f.scale *= grown + jump;
			float rock = side * 8.5f * hit * hit * (float) Math.exp(-dt / 170) * Mth.cos(dt / 48);
			float tension = s.tension(t);
			// it leans the way the reel tips, and trembles with it
			float lean = tension > 0 ? (s.position(t) - (s.landsAt.size() - 1)) * 11 : 0;
			f.tilt = rock * (1 - tension * 0.7f) + lean + tension * 0.9f * Mth.sin(now / 19f);
			float shake = 4.2f * hit * (float) Math.exp(-dt / 110) + tension * 0.9f;
			f.x += shake * Mth.sin(now / 11f);
			f.y += shake * Mth.cos(now / 8.3f) * 0.8f;
			return f;
		}

		/** The sounds and hits that came up since the last frame. */
		private void play(Spin s, long t, long now, Frame f, boolean calm) {
			if (t >= 0 && !s.left) {
				s.left = true;
				if (at == 0) ClientSounds.ui(AuraSounds.WILD_LIFT.value(), 0.6f, 1f);
			}
			int n = s.landsAt.size();
			boolean any = false;
			while (s.landed + 1 < n && s.landsAt.get(s.landed + 1) <= t && t < s.slam) {
				s.landed++;
				any = true;
				float k = s.strength.get(s.landed);
				swell = Math.max(swell, SWELL * 0.9f * (s.landed + 1) / n * (0.35f + 0.65f * k));
				land(now, s.strip.get(s.landed), k, f);
			}
			if (any) {
				float k = s.strength.get(s.landed);
				// ticks that deepen, then real hits
				if (s.landed < s.fastCount) {
					if (now - s.lastTickSound >= 34) {
						s.lastTickSound = now;
						ClientSounds.ui(AuraSounds.WILD_TICK.value(), 0.35f + k, 1.5f - 0.5f * s.landed / s.fastCount);
					}
				} else ClientSounds.ui(AuraSounds.WILD_SLAM.value(), 0.35f + 0.6f * k, 1.35f - 0.5f * k);
			}
			if (!s.tipped && s.tease != Tease.STRAIGHT && s.tension(t) > 0.2f) {
				s.tipped = true;
				ClientSounds.ui(AuraSounds.WILD_TIP.value(), 0.8f, s.end < 2000 ? 1.7f : s.tease == Tease.DOUBLE ? 0.85f : 1f);
			}
			if (t >= s.slam && !s.slammed) {
				s.slammed = true;
				swell = SWELL;
				land(now, s.value, 1, f);
				swellFrom = swell;
				ClientSounds.ui(AuraSounds.WILD_FINAL.value(), 1f, s.value <= 100 ? 1.05f : 0.9f);
				if (s.value < 100) ClientSounds.ui((s.jackpot ? AuraSounds.WILD_JACKPOT : AuraSounds.WILD_GOOD).value(), 0.9f, s.jackpot ? 1f : 0.9f + 0.3f * (100 - s.value) / 65f);
				else if (s.value > 100) ClientSounds.ui(AuraSounds.WILD_CRACK.value(), 0.6f + 0.4f * s.cracks, 1.1f - 0.25f * s.cracks);
				if (!calm) {
					CameraFx.punch(s.jackpot || s.shatters ? 0.85f : 0.6f, s.value <= 100 ? 0.02f : 0.012f);
					if (s.value < 100) {
						burst(f, Math.round((s.jackpot ? 90 : 45) * keep()), color(s.value), 210, 0.8f, 1.8f);
						burst(f, Math.round((s.jackpot ? 90 : 30) * keep()), GOLD, 170, 1f, 1.8f);
					} else if (s.value > 100) burst(f, Math.round(24 * keep()), 0x6A6474, 60, 0.9f, 2.2f);
				}
			}
			if (s.shatters && !s.broke && t >= s.slam + 140) {
				s.broke = true;
				ClientSounds.ui(AuraSounds.WILD_SHATTER.value(), 1f, 1f);
				if (!calm) {
					CameraFx.punch(0.7f, 0.02f);
					burst(f, Math.round(70 * keep()), 0xD8D2EC, 190, 0.8f, 1.2f);
				}
			}
			// a jackpot keeps raining gold for a moment
			if (s.jackpot && !calm && t > s.slam && t < s.slam + 900 && RANDOM.nextFloat() < 0.6f * keep()) {
				spark(f.x + (RANDOM.nextFloat() - 0.5f) * 230, f.y - 60, (RANDOM.nextFloat() - 0.5f) * 20, 20 + RANDOM.nextFloat() * 50, 1.1f, 1.8f, 120, RANDOM.nextBoolean() ? GOLD : 0xFFF2B8);
			}
		}

		private void frame(GuiGraphics g, float x, float y, float scale, float tilt, int rgb, float alpha) {
			g.pose().pushPose();
			g.pose().translate(x, y, 0);
			g.pose().scale(scale * HudLayout.scale(), scale * HudLayout.scale(), 1);
			body(g, rgb, alpha, 0, 0, true);
			g.pose().popPose();
		}

		/** The box itself: dark glass, a double rim in the value's colour, notches running along the sides with the reel. */
		private void body(GuiGraphics g, int rgb, float in, float flash, float position, boolean still) {
			if (in < 1) g.pose().scale(0.6f + 0.4f * in, in, 1);
			TrialHud.outline(g, -W / 2 - 2, -H / 2 - 2, W + 4, H + 4, HudColors.argb(0.35f + 0.5f * flash, rgb));
			boxed(g, 0xF20E0D16);
			if (flash > 0) boxed(g, HudColors.argb(0.5f * flash * AuraClientConfig.flash(), HudColors.mix(rgb, 0xFFFFFF, 0.4f)));
			TrialHud.outline(g, -W / 2, -H / 2, W, H, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.15f + 0.6f * flash));
			float roll = position - Mth.floor(position);
			for (int i = -3; i <= 3; i++) {
				float y = (i - roll) * 8;
				if (Math.abs(y) > H / 2f - 5) continue;
				int c = HudColors.argb(1 - Math.abs(y) / (H / 2f), HudColors.mix(PURPLE, rgb, 0.5f));
				line(g, -W / 2f + 3, y, -W / 2f + 7, y, 1, c);
				line(g, W / 2f - 7, y, W / 2f - 3, y, 1, c);
			}
			// the two pointers
			int p = 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, still ? 0.6f : 0.25f);
			tri(g, -W / 2f + 9, -4, -W / 2f + 9, 4, -W / 2f + 14, 0, p);
			tri(g, W / 2f - 9, -4, W / 2f - 9, 4, W / 2f - 14, 0, p);
		}

		private static void boxed(GuiGraphics g, int argb) {
			g.fill(-W / 2 + 2, -H / 2, W / 2 - 2, -H / 2 + 2, argb);
			g.fill(-W / 2, -H / 2 + 2, W / 2, H / 2 - 2, argb);
			g.fill(-W / 2 + 2, H / 2 - 2, W / 2 - 2, H / 2, argb);
		}

		/** The reel as a drum (small and dark toward its edges), then the one that stays. */
		private void values(GuiGraphics g, Font font, Spin s, long t, long now, int rgb, boolean done, boolean gone, float since, float leaving, boolean calm) {
			if (t < s.up * 0.6f || leaving > 0) return;
			g.pose().pushPose();
			g.pose().translate(0, 0, 5);
			if (done) {
				float pop = calm ? 0 : Math.max(0, 1 - since / 0.22f);
				TrialHud.text(g, font, s.value + "%", 0, -17 - 6 * pop * pop, 3 + 1.4f * pop * pop, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.2f + 0.8f * pop));
				String what = Ultimates.auraOf(s.ability) == null && mage ? "your spell now costs " + s.value + "% as much" : "your cooldown is now " + s.value + "% as long";
				float in = Mth.clamp((since - 0.15f) / 0.2f, 0, 1);
				if (in > 0.05f) TrialHud.text(g, font, what, 0, 14, Math.min(0.62f, (W - 14f) / font.width(what)), HudColors.argb(in, gone ? 0xFFFFFF : 0xD6D3E4));
			} else {
				float pos = s.position(t);
				int mid = Math.round(pos);
				for (int i = mid - 1; i <= mid + 1; i++) {
					if (i < 0 || i >= s.strip.size()) continue;
					float off = (i - pos) * 1.15f, c = Mth.cos(off);
					if (c < 0.12f) continue;
					float size = 3 * c;
					int v = s.strip.get(i);
					float near = c * c;
					TrialHud.text(g, font, v + "%", 0, Mth.sin(off) * 23 - 4 * size, size, HudColors.argb(0.1f + 0.9f * near, HudColors.mix(color(v), 0xFFFFFF, 0.15f)));
				}
			}
			g.pose().popPose();
		}

		/** The ability's name over the frame, and which one of how many. */
		private void name(GuiGraphics g, Font font, Spin s, Frame f, long t, int rgb, float leaving) {
			float in = Math.min(Mth.clamp(t / (s.up * 0.8f), 0, 1), 1 - leaving);
			if (in <= 0.05f) return;
			float base = HudLayout.scale();
			TrialHud.text(g, font, s.ability.displayName, f.x, f.y - (H / 2f) * f.scale - 12 * base, base, HudColors.argb(in, 0xF4F1FF));
			if (spins.size() > 1) TrialHud.text(g, font, (at + 1) + "/" + spins.size(), f.x + (W / 2f) * f.scale - 8 * base, f.y + (H / 2f) * f.scale + 4 * base, 0.5f * base, HudColors.argb(in * 0.8f, 0xB9B2CC));
		}

		/** Out of its slot, up beside the spinner (bobbing with every hit), and home again. */
		private void icon(GuiGraphics g, Spin s, Frame f, long t, int w, int h, float leaving, boolean calm) {
			if (t < 0) return;
			float[] home = home(s.ability, w, h);
			float u = Mth.clamp(t / (float) s.up, 0, 1), k = u - 1, e = calm ? u : 1 + 2.2f * k * k * k + 1.2f * k * k;
			float dockX = f.x - (W / 2f + 20) * f.scale, dockY = f.y;
			if (leaving > 0) e = 1 - leaving * leaving * leaving;
			float x = Mth.lerp(e, home[0], dockX), y = Mth.lerp(e, home[1], dockY) - 26 * Mth.sin(Mth.clamp(e, 0, 1) * Mth.PI);
			float size = Mth.lerp(e, home[2] / 22f, 1.75f * f.scale);
			g.pose().pushPose();
			g.pose().translate(x, y, 40);
			// it takes the result personally: a good one makes it hop (a jackpot spins it), a bad one knocks it over
			float after = (t - s.slam) / 1000f;
			if (!calm && after > 0 && leaving <= 0) {
				if (s.value < 100) {
					g.pose().translate(0, -Math.abs(Mth.sin(after * 9)) * 9 * Math.max(0, 1 - after * 1.3f), 0);
					if (s.jackpot) g.pose().mulPose(Axis.ZP.rotationDegrees(360 * Mth.clamp(after / 0.5f, 0, 1)));
				} else if (s.value > 100) {
					float fall = Math.min(1, after / 0.25f);
					g.pose().translate(0, 5 * fall * fall, 0);
					g.pose().mulPose(Axis.ZP.rotationDegrees((s.shatters ? 24 : 12) * fall * fall));
				}
			}
			g.pose().scale(size, size, 1);
			if (e > 0.5f) {
				g.fill(-10, -10, 10, 10, 0xF20E0D16);
				TrialHud.outline(g, -11, -11, 22, 22, 0xFF000000 | (Ultimates.auraOf(s.ability) != null ? GOLD : PURPLE));
			}
			if (!s.icon.isEmpty()) g.renderFakeItem(s.icon, -8, -8);
			g.pose().popPose();
			if (!calm && u < 1 && RANDOM.nextFloat() < keep()) spark(x, y, (RANDOM.nextFloat() - 0.5f) * 40, 20 + RANDOM.nextFloat() * 30, 0.5f, 1.2f, 60, PURPLE);
		}

		/** The value shrinks into the slot, with a tail. */
		private void flyHome(GuiGraphics g, Font font, Spin s, Frame f, float leaving, int w, int h) {
			float[] home = home(s.ability, w, h);
			float e = leaving * leaving * (3 - 2 * leaving);
			float x = Mth.lerp(e, f.x, home[0]), y = Mth.lerp(e, f.y - 6, home[1] - home[2] / 2) - 22 * Mth.sin(e * Mth.PI);
			float size = Mth.lerp(e, 3 * f.scale, 0.5f);
			g.pose().pushPose();
			g.pose().translate(0, 0, 320);
			TrialHud.text(g, font, s.value + "%", x, y - 4 * size, size, 0xFF000000 | HudColors.mix(color(s.value), 0xFFFFFF, 0.3f));
			g.pose().popPose();
			if (!AuraClientConfig.calm() && RANDOM.nextFloat() < keep()) spark(x, y, (RANDOM.nextFloat() - 0.5f) * 26, (RANDOM.nextFloat() - 0.5f) * 26, 0.4f, 1.4f, 0, color(s.value));
		}

		/** A good one: shockwaves in the frame's shape, and rays; a jackpot gets both twice and turning gold light. */
		private void good(GuiGraphics g, Spin s, Frame f, float since, float leaving) {
			g.pose().pushPose();
			g.pose().translate(f.x, f.y, -20);
			g.pose().scale(f.scale, f.scale, 1);
			int rgb = color(s.value);
			int waves = s.jackpot ? 4 : 2;
			for (int i = 0; i < waves; i++) {
				float u = (since - i * 0.11f) / 0.5f;
				if (u <= 0 || u >= 1) continue;
				float out = 1 - (1 - u) * (1 - u);
				int dx = Math.round(70 * out), dy = Math.round(48 * out);
				int c = HudColors.argb((1 - u) * 0.9f, i % 2 == 0 ? rgb : GOLD);
				TrialHud.outline(g, -W / 2 - dx, -H / 2 - dy, W + 2 * dx, H + 2 * dy, c);
				TrialHud.outline(g, -W / 2 - dx - 1, -H / 2 - dy - 1, W + 2 * dx + 2, H + 2 * dy + 2, c);
			}
			float life = s.jackpot ? 1.4f : 0.55f, a = (1 - Mth.clamp(since / life, 0, 1)) * (1 - leaving);
			if (a > 0) {
				int rays = s.jackpot ? 18 : 12;
				for (int i = 0; i < rays; i++) {
					double ang = Math.PI * 2 * i / rays + since * (s.jackpot ? 0.7 : 0.25);
					float c = (float) Math.cos(ang), sn = (float) Math.sin(ang), wide = s.jackpot ? 0.075f : 0.05f;
					float r0 = 34, r1 = r0 + (s.jackpot ? 92 : 62) * Math.min(1, since / 0.16f) * (i % 2 == 0 ? 1 : 0.7f);
					float cx = (float) Math.cos(ang + wide), sx = (float) Math.sin(ang + wide), dx = (float) Math.cos(ang - wide), ds = (float) Math.sin(ang - wide);
					int col = HudColors.argb(a * 0.5f, i % 2 == 0 ? GOLD : rgb);
					tri(g, c * r0 * 1.5f, sn * r0, cx * r1 * 1.3f, sx * r1 * 0.85f, dx * r1 * 1.3f, ds * r1 * 0.85f, col);
				}
			}
			g.pose().popPose();
		}
	}

	private static final class Frame {
		float x, y, scale, tilt;
	}

	// ---------------------------------------------------------------
	// Events
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		if (Minecraft.getInstance().player == null && (busy() || !TAGS.isEmpty())) clear();
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath("aurapoints", "wild_magic"), WildMagicSpinner::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		long now = System.currentTimeMillis();
		g.pose().pushPose();
		g.pose().translate(0, 0, 300);
		if (show != null) {
			Show s = show;
			if (!s.draw(g, mc.font, g.guiWidth(), g.guiHeight(), now) && show == s) show = null;
		} else if (ask != null && !(mc.screen instanceof WildMagicScreen)) {
			// the window was closed: one line says it still waits
			long left = Math.max(0, ask.until - now + 999) / 1000;
			if (!ask.answered) TrialHud.text(g, mc.font, "Wild Magic: Ready or Reroll? Open the chat to click - " + left + "s", g.guiWidth() / 2f, g.guiHeight() - 76, 0.75f, 0xFF000000 | PURPLE);
		}
		g.pose().popPose();
	}
}
