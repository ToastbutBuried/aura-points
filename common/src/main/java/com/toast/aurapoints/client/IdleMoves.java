package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.Key;
import com.toast.aurapoints.client.IdleGestures.Body;
import com.toast.aurapoints.client.IdleGestures.Clip;
import com.toast.aurapoints.client.IdleGestures.Style;
import com.toast.aurapoints.client.IdleGestures.Track;
import com.toast.aurapoints.network.BendingAnimPacket.Idle;
import net.minecraft.util.Mth;

import static com.toast.aurapoints.client.IdleGestures.bodyTrack;
import static com.toast.aurapoints.client.IdleGestures.track;

/**
 * CLIENT ONLY. The idles keyed whole (5.90.0): every new one, and the ones redone with them. Same terms as IdleGestures, one
 * block per idle so the parts can be timed against each other: the body starts a move, the arms follow, the head comes
 * last - except where he looks first. The moments the effects hang on (IdleFx, IdleProps) are the constants below.
 */
final class IdleMoves {

	private IdleMoves() {
	}

	private static final float PI = (float) Math.PI;

	/** Earth: the pebbles leave the ground at these ticks and land on the palm PEBBLE_FLIGHT later; the pile falls at PEBBLE_FALL. */
	static final int[] PEBBLE_UP = {12, 26, 40};
	static final int PEBBLE_FLIGHT = 8, PEBBLE_FALL = 80;
	/** Earth: the stomp, and when the rock goes down again. */
	static final int STOMP = 13, STOMP_SINK = 113;
	static final int[] DUST_STROKES = {12, 18, 24, 37, 43}, DUST_CLAPS = {56, 63};
	/** Light: the little sun rolls right to left, back again, and is closed in the hand. */
	static final int SUN_ON = 10, SUN_GO = 22, SUN_LEFT = 54, SUN_BACK = 64, SUN_RIGHT = 94, SUN_OUT = 110;
	static final int HALO_TAKE = 15, HALO_LEAVE = 98;
	static final int DAZZLE = 38;
	static final int CRYSTAL_SET = 50, CRYSTAL_TOSS = 62, CRYSTAL_CATCH = 76, CRYSTAL_CRUSH = 96;
	static final int[] PULSE = {16, 34, 52, 68, 82, 96, 112};
	static final int[] FLICKS = {35, 47};
	static final int TWIRL_TOSS = 48, TWIRL_CATCH = 64, TWIRL_PLANT = 80;
	static final int DOZE_PLANT = 12, DOZE_OFF = 62, DOZE_SLIP = 120;
	static final int RUNE_FROM = 8, RUNE_TO = 42, RUNE_POP = 64;
	static final int FLOWER_BLOOM = 52;
	static final int COIN_FLIP = 14, COIN_STOP = 26, COIN_POKE = 66, COIN_SNAP = 84, COIN_CATCH = 91, COIN_SLAP = 98;
	static final int[] KNOCKS = {24, 31, 38};
	static final int KNOCK_PUNCH = 68;
	static final int WHISPER_IN = 10, WHISPER_SIDE = 74, WHISPER_SHOO = 98;
	/** Elementalist: throws every BEAT ticks, hands in turn (right first), ball k % 3. */
	static final int JUGGLE_FROM = 16, JUGGLE_BEAT = 8, JUGGLE_THROWS = 9;
	static final int SKULL_UP = 8, SKULL_HOP = 24, SKULL_LAND = 32, SKULL_OFF = 86, SKULL_DOWN = 95, SKULL_GONE = 106;
	static final int[] SKULL_PATS = {50, 58, 66};
	static final int THREAD_FROM = 14, THREAD_SNAP = 76;
	static final int[] SHOULDER_TAPS = {54, 64, 92};
	static final int INSPECT_FROM = 28, INSPECT_TO = 50;
	static final int[] RPS_PUMPS = {13, 21, 29};
	static final int RPS_SHOW = 37, RPS_RESULT = 50;
	static final int BUMP = 15;

	/** The rune the Mage draws: a ring, then a lightning-like stroke down through it; {across, up} from the shoulder. */
	static final float[][] RUNE = rune();

	private static float[][] rune() {
		float[][] pts = new float[21][];
		for (int i = 0; i <= 16; i++) {
			double a = Math.PI / 2 - Math.PI * 2 * i / 16;
			pts[i] = new float[]{(float) Math.cos(a) * 0.23f, 0.02f + (float) Math.sin(a) * 0.23f};
		}
		pts[17] = new float[]{-0.1f, 0.02f};
		pts[18] = new float[]{0.1f, 0.05f};
		pts[19] = new float[]{0.0f, -0.21f};
		pts[20] = new float[]{0.0f, -0.28f};
		return pts;
	}

	private static Key[][] both(Track t) {
		Key[] k = t.done();
		return new Key[][]{k, k};
	}

	private static Key[][] arms(Track right, Track left) {
		return new Key[][]{right.done(), left.done()};
	}

	/** A tremble from t0 to t1 about a pose that moves from {@code a} to {@code b}, its size from s0 to s1. */
	private static Track tremble(Track track, float t0, float t1, float step, float[] a, float[] b, float s0, float s1) {
		int i = 0;
		for (float t = t0; t < t1 - 0.001f; t += step, i++) {
			float u = (t - t0) / (t1 - t0), k = (i % 2 == 0 ? 1 : -1) * Mth.lerp(u, s0, s1);
			track.at(t, Mth.lerp(u, a[0], b[0]) + k, Mth.lerp(u, a[1], b[1]), Mth.lerp(u, a[2], b[2]) + 0.7f * k);
		}
		return track;
	}

	private static float[] p(float... v) {
		return v;
	}

	/** The idle's keyframes, or null when it's still keyed in IdleGestures. */
	static Clip clip(Idle idle, int extra) {
		int end = idle.length;
		return switch (idle) {
			// ------------------------------------------------------------ redone in 5.90.0

			// a little flame tossed hand to hand (out at 13, 31, 49, caught at 23, 41, 59), the weight going with it, then snuffed
			case FIRE_JUGGLE -> {
				Track r = track().rest(0).at(7, -1.2f, 0.28f, 0.2f).at(11, -0.88f, 0.3f, 0.2f).hit(13, -1.62f, 0.12f, 0.12f).at(18, -1.0f, 0.34f, 0.3f)
						.at(30, -1.02f, 0.3f, 0.26f).at(38, -1.4f, 0.22f, 0.18f).at(41, -1.2f, 0.24f, 0.18f).at(44, -0.92f, 0.3f, 0.2f)
						.at(47, -0.84f, 0.3f, 0.2f).hit(49, -1.66f, 0.1f, 0.12f).at(54, -0.95f, 0.36f, 0.34f).at(66, -0.55f, 0.15f, 0.25f)
						.at(84, -0.1f, 0, 0.12f).rest(end);
				Track l = track().rest(0).at(8, -1.0f, 0.3f, 0.25f).at(19, -1.4f, 0.22f, 0.18f).at(23, -1.18f, 0.24f, 0.18f).at(26, -0.92f, 0.3f, 0.2f)
						.at(29, -0.84f, 0.3f, 0.2f).hit(31, -1.62f, 0.12f, 0.12f).at(36, -1.0f, 0.34f, 0.3f).at(47, -1.02f, 0.3f, 0.26f)
						.at(56, -1.42f, 0.22f, 0.18f).at(59, -1.18f, 0.24f, 0.18f).at(62, -0.95f, 0.1f, 0.12f).hit(70, -1.52f, -0.32f, 0.05f)
						.at(73, -1.44f, -0.3f, 0.05f).at(80, -1.46f, -0.3f, 0.05f).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0.02f, 0.02f, 0, 0.02f, 0, 0.1f).at(11, 0.07f, 0.1f, -0.05f, 0.08f, 0, 0.1f).at(14, -0.03f, 0.04f, -0.03f, 0, 0, 0.1f)
						.at(23, 0.02f, -0.07f, 0.06f, 0.02f, 0, 0.1f).at(28, 0.07f, -0.1f, 0.05f, 0.08f, 0, 0.1f).at(32, -0.03f, -0.04f, 0.03f, 0, 0, 0.1f)
						.at(41, 0.02f, 0.07f, -0.06f, 0.02f, 0, 0.1f).at(46, 0.07f, 0.1f, -0.05f, 0.09f, 0, 0.1f).at(50, -0.05f, 0.04f, -0.03f, 0, 0, 0.1f)
						.at(60, 0.04f, -0.08f, 0.05f, 0.04f, 0, 0.1f).at(71, 0.1f, -0.12f, 0.02f, 0.03f, 0, 0.08f).at(82, 0, -0.06f, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(9, 0.28f, 0.28f, 0).at(13, 0.1f, 0.25f, 0).at(17, -0.32f, 0.02f, 0).at(23, 0.22f, -0.28f, 0.04f)
						.at(30, 0.25f, -0.28f, 0.04f).at(35, -0.32f, -0.02f, 0).at(41, 0.22f, 0.28f, -0.04f).at(48, 0.25f, 0.28f, -0.04f)
						.at(53, -0.4f, 0, 0).at(59, 0.22f, -0.28f, 0.04f).at(70, 0.42f, -0.2f, 0).at(80, 0.18f, -0.1f, 0.16f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// slow like water: the hands pass each other like clouds, the weight rolling from foot to foot under them
			case WATER_FLOW -> {
				Track r = track().rest(0), l = track().rest(0), h = track().rest(0);
				Body b = bodyTrack().rest(0);
				for (float t = 10; t <= 86; t += 4.75f) {
					double a = Math.PI * 2 * (t - 10) / 38;
					float c = (float) Math.cos(a), s = (float) Math.sin(a);
					r.at(t, -1.3f - 0.42f * s, 0.12f + 0.62f * c, 0.3f + 0.14f * s);
					l.at(t, -1.3f + 0.42f * s, 0.12f - 0.62f * c, 0.3f - 0.14f * s);
					b.at(t, 0.04f, -0.26f * c, 0.07f * c, 0.07f + 0.04f * s * s, 0, 0.2f);
					h.at(t, 0.12f - 0.12f * s, 0.5f * c, 0.06f * c);
				}
				yield new Clip(arms(r.rest(end), l.rest(end)), b.rest(end).done(), h.rest(end).done(), new Style(2.2f, 1.4f, 2f, 1f));
			}
			// leaning back on nothing, ankles crossed, a foot wagging - the air gives a little, arms out, and nobody saw that
			case WIND_LEAN -> {
				Track r = track().rest(0).at(8, -0.25f, 0.1f, 0.4f).at(19, -1.22f, -0.85f, 0.08f).at(74, -1.22f, -0.85f, 0.08f).hit(79, -1.1f, 0.3f, 1.35f)
						.at(82, -1.7f, 0.2f, 1.15f).at(85, -0.7f, 0.2f, 1.2f).at(89, -0.5f, 0.1f, 0.6f).at(96, -0.12f, 0, 0.1f).rest(end);
				Track l = track().rest(0).at(8, -0.2f, 0.1f, 0.35f).at(21, -1.12f, -0.8f, 0.05f).at(74, -1.12f, -0.8f, 0.05f).hit(79, -0.8f, 0.3f, 1.45f)
						.at(82, -0.4f, 0.2f, 1.2f).at(85, -1.5f, 0.2f, 1.2f).at(90, -0.6f, 0.1f, 0.6f).at(97, -1.1f, -0.55f, 0.05f).at(102, -0.95f, -0.5f, 0.05f).rest(end);
				Body b = bodyTrack().rest(0).at(5, 0.05f, 0, 0, 0, 0, 0.02f).at(17, -0.34f, 0.04f, 0, 0, 0.22f, 0.03f).at(24, -0.22f, 0.05f, 0.02f, 0, 0.2f, 0.03f)
						.at(31, -0.28f, 0.05f, 0.03f, 0, 0.2f, 0.03f).at(46, -0.24f, 0.07f, 0.02f, 0, 0.2f, 0.03f).at(60, -0.29f, 0.04f, 0.03f, 0, 0.2f, 0.03f)
						.at(73, -0.25f, 0.05f, 0.02f, 0, 0.2f, 0.03f).hit(79, -0.42f, 0, -0.06f, 0.05f, 0.25f, 0.14f).at(86, 0.12f, 0, 0.03f, 0.05f, 0, 0.12f)
						.at(94, -0.04f, 0, 0, 0, 0, 0.04f).rest(end);
				Track h = track().rest(0).at(6, 0.1f, 0.75f, 0).at(13, 0.05f, 0.6f, 0).at(22, -0.15f, 0.05f, 0.12f).at(42, -0.25f, -0.35f, 0.1f).at(60, -0.18f, 0.2f, 0.16f)
						.at(73, -0.2f, 0.1f, 0.12f).hit(79, 0.3f, 0, -0.12f).at(88, 0.1f, -0.65f, 0).at(95, 0.08f, 0.6f, 0).at(102, 0.05f, 0, 0).rest(end);
				Track legs = track().at(0, 0, 0, 0).at(24, 0, 0, 0).at(31, 0.5f, 0, 0.1f).at(37, 0.12f, 0, 0.26f);
				for (int t = 42; t <= 70; t += 7) legs.at(t, 0.12f, 0, t % 2 == 0 ? 0.32f : 0.22f);
				legs.at(74, 0.12f, 0, 0.26f).at(80, 0.75f, 0, 0).at(87, 0, 0, 0).at(end, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), null, null, legs.done(), Style.BODY);
			}
			// bent over his own shadow play: the hands close into a wolf's head, bite twice, howl with the whole back, and it runs off
			case SHADOW_PUPPET -> {
				Track r = track().rest(0).at(7, -0.9f, 0.1f, 0.2f).at(14, -1.62f, -0.5f, 0).at(18, -1.5f, -0.5f, 0);
				Track l = track().rest(0).at(8, -1.38f, -0.46f, 0).at(14, -1.46f, -0.5f, 0);
				for (int t = 20; t < 44; t += 8) {
					// the jaw opens slowly and snaps
					r.at(t + 1.5f, -1.74f, -0.48f, 0).at(t + 3, -1.72f, -0.48f, 0).hit(t + 4.5f, -1.46f, -0.5f, 0);
					l.at(t + 2, -1.4f, -0.5f, 0).hit(t + 4.5f, -1.5f, -0.5f, 0);
				}
				r.at(45, -1.5f, -0.5f, 0).at(50, -2.12f, -0.42f, 0).at(54, -2.02f, -0.42f, 0).at(58, -2.1f, -0.42f, 0).at(62, -1.35f, 0.35f, 0.5f).at(72, -0.5f, 0.2f, 0.3f)
						.at(78, -2.75f, -0.15f, 0.15f).at(81, -2.62f, -0.12f, 0.2f).at(84, -2.75f, -0.15f, 0.15f).at(87, -2.62f, -0.12f, 0.2f).rest(end);
				l.at(45, -1.5f, -0.5f, 0).at(50, -1.98f, -0.42f, 0).at(54, -1.9f, -0.42f, 0).at(58, -1.98f, -0.42f, 0).at(62, -1.25f, 0.4f, 0.55f).at(74, -0.2f, 0.1f, 0.2f).rest(end);
				Body b = bodyTrack().rest(0).at(10, 0.16f, 0, 0, 0.05f, 0.12f, 0.08f).at(20, 0.14f, 0.03f, 0, 0.05f, 0.12f, 0.08f).at(22.5f, 0.1f, 0.03f, 0, 0.05f, 0.12f, 0.08f)
						.hit(24.5f, 0.2f, 0.05f, 0.02f, 0.06f, 0.12f, 0.08f).at(31, 0.12f, -0.02f, 0, 0.05f, 0.12f, 0.08f).hit(40.5f, 0.24f, 0.05f, -0.03f, 0.07f, 0.12f, 0.08f)
						.at(44, 0.16f, 0, 0, 0.05f, 0.12f, 0.08f).at(50, -0.2f, 0, 0, 0, 0.12f, 0.08f).at(58, -0.18f, 0, 0.02f, 0, 0.12f, 0.08f)
						.at(64, 0.14f, 0.06f, 0, 0.04f, 0.2f, 0.08f).at(74, 0.06f, 0.04f, 0.03f, 0, 0.1f, 0.06f).at(88, 0, 0, 0.02f, 0, 0, 0.03f).rest(end);
				Track h = track().rest(0).at(6, 0.45f, 0, 0).at(18, 0.5f, 0.03f, 0.08f).at(32, 0.52f, -0.03f, -0.08f).at(44, 0.5f, 0, 0).at(51, -0.5f, 0, 0).at(58, -0.45f, 0, 0.06f)
						.at(64, 0.35f, 0, 0).at(72, 0.1f, 0.05f, 0.1f).at(84, 0.05f, 0.1f, 0.2f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), new Style(1.2f, 0, 1f, 0.5f));
			}
			// sinking into himself as it builds, every muscle shaking harder - then it goes off and throws him open
			case THUNDER_OVERCHARGE -> {
				Track r = track().rest(0).at(8, 0.05f, 0.1f, 0.3f);
				tremble(r, 11, 61, 1.25f, p(-0.1f, 0.05f, 0.22f), p(-0.75f, -0.1f, 0.3f), 0.008f, 0.075f)
						.hit(64, -0.95f, 0.4f, 1.6f).at(68, -0.55f, 0.3f, 1.2f).at(74, -0.4f, 0.1f, 0.5f).at(80, -0.15f, 0, 0.2f).rest(end);
				Body b = bodyTrack().rest(0).at(8, -0.03f, 0, 0, 0, 0, 0.12f);
				int i = 0;
				for (float t = 11; t < 61; t += 1.25f, i++) {
					float u = (t - 11) / 50, k = (i % 2 == 0 ? 1 : -1) * Mth.lerp(u, 0.002f, 0.03f);
					b.at(t, 0.3f * u, k * 0.7f, k, 0.03f + 0.15f * u, 0, 0.16f + 0.14f * u);
				}
				b.hit(64, -0.34f, 0, 0, 0, 0, 0.3f).at(69, -0.12f, 0.08f, 0.06f, 0.04f, -0.15f, 0.2f).at(76, 0.12f, -0.05f, -0.05f, 0.03f, 0, 0.12f).at(83, 0.02f, 0, 0.02f, 0, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(10, 0.15f, 0, 0).at(35, 0.4f, 0, 0).at(60, 0.6f, 0, 0).hit(64, -0.65f, 0, 0).at(70, -0.1f, 0.1f, 0.15f).at(74, 0.25f, -0.3f, 0)
						.at(77, 0.25f, 0.3f, 0).at(80, 0.2f, -0.2f, 0).at(83, 0.12f, 0.05f, 0).rest(end);
				yield new Clip(both(r), b.done(), h.done(), new Style(0, 0, 0, 0.4f));
			}
			// a look at the wrist, a sigh through the whole body, arms crossed and the foot starts tapping
			case WAITING -> {
				Track r = track().rest(0).at(8, 0.05f, 0, 0.08f).at(28, 0, 0, 0.08f).at(37, -1.22f, -0.85f, 0.08f).at(84, -1.2f, -0.85f, 0.08f).at(92, -0.4f, -0.1f, 0.25f).rest(end);
				Track l = track().rest(0).at(5, -0.5f, 0.2f, 0.3f).at(11, -1.62f, -0.6f, 0.02f).at(15, -1.5f, -0.55f, 0.02f).at(26, -1.52f, -0.55f, 0.02f).at(34, -1.05f, -0.8f, 0.05f)
						.at(84, -1.1f, -0.82f, 0.05f).at(90, -0.35f, -0.1f, 0.22f).rest(end);
				Body b = bodyTrack().rest(0).at(10, 0.08f, -0.1f, 0.02f, 0, 0, 0.04f).at(24, 0.07f, -0.1f, 0.02f, 0, 0, 0.04f).at(30, -0.1f, 0, 0, 0, 0, 0.06f)
						.at(38, 0.04f, 0.03f, 0.06f, 0.02f, 0.06f, 0.07f).at(60, 0.02f, 0.05f, 0.07f, 0.02f, 0.06f, 0.07f).at(84, 0.02f, 0, 0.06f, 0.02f, 0.06f, 0.07f).rest(end);
				Track h = track().rest(0).at(8, 0.5f, -0.38f, 0).at(20, 0.48f, -0.38f, 0.06f).at(29, -0.35f, 0, 0).at(36, 0.05f, 0.1f, 0).at(48, -0.05f, 0.45f, 0.04f)
						.at(58, -0.05f, 0.4f, 0.04f).at(68, -0.1f, -0.45f, -0.04f).at(78, -0.05f, -0.4f, 0).at(86, 0.2f, 0, 0.1f).rest(end);
				Track legs = track().at(0, 0, 0, 0).at(38, 0, 0, 0);
				for (int t = 42; t <= 82; t += 8) legs.at(t - 2.5f, 0.2f, 0, 0).hit(t, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), null, null, legs.at(end, 0, 0, 0).done(), Style.BODY);
			}

			// ------------------------------------------------------------ Earth

			// three pebbles hop up onto the palm, the pile sways, he sways with it - and down it comes
			case EARTH_PEBBLES -> {
				Track r = track().rest(0).at(9, -1.3f, 0.14f, 0.14f).at(18, -1.34f, 0.14f, 0.14f).at(22, -1.14f, 0.14f, 0.14f).at(28, -1.3f, 0.14f, 0.14f)
						.at(33, -1.33f, 0.14f, 0.14f).at(36, -1.1f, 0.14f, 0.14f).at(42, -1.28f, 0.14f, 0.14f).at(47, -1.32f, 0.14f, 0.14f).at(50, -1.06f, 0.14f, 0.14f)
						.at(57, -1.26f, 0.14f, 0.14f).at(62, -1.3f, 0.26f, 0.2f).at(67, -1.24f, 0.0f, 0.08f).at(72, -1.32f, 0.3f, 0.24f).at(77, -1.22f, -0.06f, 0.04f)
						.at(82, -1.42f, 0.36f, 0.3f).at(88, -1.0f, 0.2f, 0.3f).at(98, -0.35f, 0, 0.15f).at(105, -0.72f, 0.45f, 0.55f).at(112, -0.7f, 0.45f, 0.52f).rest(end);
				Track l = track().rest(0).at(12, 0.05f, 0, 0.14f).at(50, 0.02f, 0, 0.16f).at(62, -0.35f, 0.1f, 0.55f).at(67, -0.3f, 0.1f, 0.4f).at(72, -0.45f, 0.1f, 0.85f)
						.at(77, -0.4f, 0.1f, 0.6f).hit(84, -1.35f, -0.45f, 0.05f).at(88, -1.2f, -0.3f, 0.1f).at(98, -0.35f, 0, 0.15f).at(106, -0.7f, 0.45f, 0.55f).at(113, -0.68f, 0.45f, 0.52f).rest(end);
				Body b = bodyTrack().rest(0).at(9, 0.06f, 0.06f, 0, 0.02f, 0, 0.08f).at(21, 0.07f, 0.06f, 0, 0.05f, 0, 0.08f).at(27, 0.05f, 0.06f, 0, 0.02f, 0, 0.08f)
						.at(35, 0.07f, 0.06f, 0, 0.06f, 0, 0.08f).at(41, 0.05f, 0.06f, 0, 0.02f, 0, 0.08f).at(49, 0.08f, 0.06f, 0, 0.08f, 0, 0.08f).at(56, 0.04f, 0.06f, 0, 0.03f, 0, 0.1f)
						.at(61, 0.04f, 0.02f, 0.06f, 0.03f, 0, 0.12f).at(66, 0.05f, 0.1f, -0.07f, 0.04f, 0, 0.14f).at(71, 0.02f, 0, 0.1f, 0.04f, 0, 0.16f).at(76, 0.06f, 0.14f, -0.1f, 0.05f, 0, 0.16f)
						.at(83, 0.22f, 0.05f, 0.04f, 0.1f, 0.1f, 0.16f).at(92, 0.16f, 0, 0, 0.05f, 0.05f, 0.1f).at(106, -0.06f, 0, 0, 0, 0, 0.07f).rest(end);
				Track h = track().rest(0).at(8, 0.5f, 0.1f, 0).at(14, 0.2f, 0.15f, 0).at(20, 0.32f, 0.2f, 0).at(34, 0.22f, 0.2f, 0).at(48, 0.12f, 0.2f, 0.05f).at(62, 0.1f, 0.24f, 0.16f)
						.at(67, 0.1f, 0.12f, -0.14f).at(72, 0.08f, 0.26f, 0.2f).at(77, 0.1f, 0.1f, -0.18f).at(86, 0.75f, 0.1f, 0).at(98, 0.7f, 0.05f, 0).at(108, 0.1f, 0, 0.16f)
						.at(114, 0.12f, 0, 0.14f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// the knee up, a stomp, a rock shoves out of the ground; foot on it, forearm on the knee, a long look over his land
			case EARTH_STOMP -> {
				Track r = track().rest(0).at(8, -0.75f, 0, 0.4f).hit(13, 0.25f, 0, 0.3f).at(20, 0, 0, 0.15f).at(28, -0.5f, 0, 0.3f).at(38, -1.02f, -0.18f, 0.02f)
						.at(100, -1.0f, -0.18f, 0.02f).at(108, -0.4f, 0, 0.25f).rest(end);
				Track l = track().rest(0).at(8, 0.4f, 0, 0.4f).hit(13, -0.35f, 0, 0.35f).at(20, -0.05f, 0, 0.15f).at(30, 0.2f, 0, 0.5f).at(40, 0.3f, 0.1f, 0.42f)
						.at(50, 0.28f, 0.1f, 0.4f).at(60, -2.5f, -0.58f, 0).at(84, -2.48f, -0.58f, 0).at(94, 0.1f, 0, 0.3f).at(106, 0.2f, 0, 0.35f).rest(end);
				Body b = bodyTrack().rest(0).at(3, 0.05f, 0, 0, 0.03f, 0, 0.04f).at(9, -0.1f, -0.05f, 0.07f, 0, 0, 0.04f).hit(13.5f, 0.2f, 0.05f, 0, 0.14f, 0, 0.06f)
						.at(21, 0.02f, 0, 0.02f, 0, 0, 0.05f).at(29, -0.04f, 0, 0.07f, 0, 0, 0.04f).at(39, 0.3f, 0.06f, 0.03f, 0, 0, 0.05f).at(58, 0.26f, 0.04f, 0.03f, 0, 0, 0.05f)
						.at(84, 0.28f, 0.08f, 0.03f, 0, 0, 0.05f).at(100, 0.26f, 0.04f, 0.03f, 0, 0, 0.05f).at(108, -0.04f, 0, 0.06f, 0, 0, 0.04f).rest(end);
				Track h = track().rest(0).at(6, 0.5f, 0.1f, 0).at(14, 0.55f, 0.1f, 0).at(24, 0.5f, 0.1f, 0.08f).at(40, 0, 0.1f, 0).at(52, -0.05f, 0.1f, 0).at(60, -0.02f, -0.5f, 0)
						.at(78, -0.04f, 0.5f, 0).at(90, 0.05f, 0.15f, 0.05f).at(104, 0.5f, 0.1f, 0).rest(end);
				Track legs = track().at(0, 0, 0, 0).at(8.5f, 1.15f, 0, 0).hit(13, 0, 0, 0).at(21, 0, 0, 0).at(29, 1.25f, 0, 0).at(35, 0.98f, 0, 0).at(101, 0.98f, 0, 0).at(107, 1.15f, 0, 0)
						.at(114, 0, 0, 0).at(end, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), null, null, legs.done(), Style.BODY);
			}
			// the dust brushed off one shoulder, then the other, hands clapped clean - into his own face; a cough
			case EARTH_DUST -> {
				Track r = track().rest(0).at(8, -1.75f, -1.0f, 0);
				for (int t : new int[]{12, 18, 24}) r.at(t - 1.5f, -1.72f, -1.02f, 0).at(t + 2, -1.12f, -0.72f, 0.05f);
				r.at(33, -0.35f, 0.1f, 0.3f).at(46, -0.35f, 0.1f, 0.3f).at(51, -1.42f, 0.02f, 0.1f).hit(56, -1.42f, -0.42f, 0).at(59.5f, -1.4f, -0.05f, 0.08f).hit(63, -1.42f, -0.42f, 0)
						.at(69, -1.2f, -0.3f, 0.1f).at(74, -2.02f, -0.6f, 0).at(84, -1.98f, -0.6f, 0).rest(end);
				Track l = track().rest(0).at(8, -0.35f, 0.1f, 0.3f).at(26, -0.35f, 0.1f, 0.3f).at(33, -1.7f, -1.0f, 0);
				for (int t : new int[]{37, 43}) l.at(t - 1.5f, -1.72f, -1.02f, 0).at(t + 2, -1.12f, -0.72f, 0.05f);
				l.at(51, -1.42f, 0.02f, 0.1f).hit(56, -1.42f, -0.42f, 0).at(59.5f, -1.4f, -0.05f, 0.08f).hit(63, -1.42f, -0.42f, 0).at(70, -1.5f, 0.3f, 0.2f);
				for (int t = 72; t <= 84; t += 4) l.at(t, -1.7f, t % 8 == 0 ? 0.45f : -0.2f, 0.15f);
				l.rest(end);
				Body b = bodyTrack().rest(0).at(8, 0.04f, 0.12f, 0.04f, 0, 0, 0.06f).at(14, 0.06f, 0.17f, 0.05f, 0, 0, 0.06f).at(20, 0.05f, 0.12f, 0.04f, 0, 0, 0.06f).at(26, 0.06f, 0.16f, 0.05f, 0, 0, 0.06f)
						.at(34, 0.04f, -0.12f, -0.04f, 0, 0, 0.06f).at(39, 0.06f, -0.17f, -0.05f, 0, 0, 0.06f).at(45, 0.06f, -0.14f, -0.04f, 0, 0, 0.06f).at(55, 0.04f, 0, 0, 0.02f, 0, 0.06f)
						.at(66, 0, 0, 0, 0, 0, 0.06f).at(70, -0.08f, 0, 0, 0, 0, 0.06f).hit(73, 0.24f, 0, 0, 0.04f, 0, 0.08f).at(77, 0.08f, 0, 0, 0, 0, 0.08f).hit(80, 0.26f, 0.03f, 0, 0.05f, 0, 0.08f)
						.at(88, 0.04f, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(5, 0.35f, -0.65f, 0).at(26, 0.38f, -0.62f, 0).at(33, 0.35f, 0.65f, 0).at(45, 0.38f, 0.62f, 0).at(52, 0.35f, 0, 0).at(64, 0.3f, 0, 0)
						.at(69, -0.2f, 0.1f, 0.06f).hit(73, 0.4f, 0, 0).at(77, 0.1f, -0.1f, 0).hit(80, 0.45f, 0, 0).at(89, 0.05f, 0.1f, 0.1f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.BODY);
			}

			// ------------------------------------------------------------ Light

			// a little sun rolls off the right hand, over both shoulders behind the neck and out to the left, and all the way back
			case LIGHT_SUN -> {
				Track r = track().rest(0).at(9, -0.9f, 0.4f, 0.7f).at(17, -0.12f, 0, 1.4f).at(22, -0.1f, 0, 1.72f).at(34, -0.1f, 0, 1.56f).at(48, -0.1f, 0, 1.66f).at(62, -0.1f, 0, 1.62f)
						.at(76, -0.1f, 0, 1.4f).at(88, -0.1f, 0, 1.3f).at(95, -0.1f, 0, 1.5f).at(102, -0.9f, 0.5f, 0.9f).at(107, -1.5f, 0.1f, 0.2f).hit(110, -1.42f, 0.05f, 0.12f)
						.at(116, -1.35f, 0.05f, 0.12f).rest(end);
				Track l = track().rest(0).at(9, -0.4f, 0.2f, 0.6f).at(18, -0.1f, 0, 1.45f).at(26, -0.1f, 0, 1.36f).at(44, -0.1f, 0, 1.3f).at(52, -0.1f, 0, 1.34f).at(57, -0.1f, 0, 1.62f)
						.at(63, -0.1f, 0, 1.74f).at(76, -0.1f, 0, 1.58f).at(94, -0.1f, 0, 1.45f).at(104, -0.15f, 0, 0.6f).rest(end);
				Body b = bodyTrack().rest(0).at(14, 0, 0.04f, 0, 0, 0, 0.14f).at(22, 0.02f, 0, 0.14f, 0.02f, 0, 0.16f).at(38, 0.12f, 0, 0.02f, 0.06f, 0, 0.16f).at(52, 0.02f, 0, -0.14f, 0.02f, 0, 0.16f)
						.at(63, 0.02f, 0, -0.12f, 0.02f, 0, 0.16f).at(79, 0.12f, 0, 0, 0.06f, 0, 0.16f).at(93, 0.02f, 0, 0.13f, 0.02f, 0, 0.16f).at(104, -0.04f, 0.1f, 0, 0, 0, 0.1f).rest(end);
				Track h = track().rest(0).at(9, 0.2f, 0.4f, 0).at(18, 0, 1.05f, 0).at(26, 0.05f, 0.95f, 0).at(34, 0.5f, 0.25f, 0).at(42, 0.5f, -0.25f, 0).at(50, 0.05f, -0.95f, 0).at(62, 0, -1.05f, 0)
						.at(73, 0.45f, -0.3f, 0).at(82, 0.5f, 0.2f, 0).at(92, 0.05f, 0.95f, 0).at(106, 0.1f, 0.12f, 0).at(118, 0.15f, 0.1f, 0.14f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), new Style(1.5f, 0, 1f, 0.4f));
			}
			// the halo taken down, breathed on, rubbed till it shines, held to the light and hung back up
			case LIGHT_HALO -> {
				Track r = track().rest(0).at(7, -1.6f, 0.2f, 0.4f).at(14, -2.88f, 0.02f, 0.12f).at(17, -2.8f, 0, 0.1f).at(27, -1.42f, -0.32f, 0.02f).at(38, -1.5f, -0.3f, 0.02f)
						.cycle(43, 73, 2.5f, p(-1.52f, -0.28f, 0.02f), p(-1.4f, -0.14f, 0.02f), p(-1.26f, -0.3f, 0.02f), p(-1.4f, -0.46f, 0.02f))
						.at(79, -1.82f, -0.28f, 0.05f).at(85, -1.78f, -0.28f, 0.05f).at(95, -2.9f, 0, 0.1f).at(99, -2.85f, 0.1f, 0.2f).at(107, -1.3f, 0.3f, 0.5f).rest(end);
				Track l = track().rest(0).at(8, -1.5f, 0.2f, 0.4f).at(14, -2.88f, 0.02f, 0.12f).at(17, -2.8f, 0, 0.1f).at(28, -1.38f, -0.34f, 0.02f).at(73, -1.36f, -0.34f, 0.02f)
						.at(79, -1.82f, -0.28f, 0.05f).at(85, -1.78f, -0.28f, 0.05f).at(95, -2.9f, 0, 0.1f).at(99, -2.85f, 0.1f, 0.2f).at(108, -1.1f, 0.3f, 0.5f).rest(end);
				Body b = bodyTrack().rest(0).at(5, 0.04f, 0, 0, 0.04f, 0, 0.05f).at(13, -0.1f, 0, 0, 0, 0, 0.06f).at(26, 0.1f, 0, 0, 0.02f, 0, 0.06f).at(34, 0.16f, 0, 0, 0.03f, 0, 0.06f)
						.at(44, 0.08f, 0.04f, 0, 0.02f, 0, 0.06f).at(54, 0.1f, -0.04f, 0.02f, 0.02f, 0, 0.06f).at(64, 0.08f, 0.05f, -0.02f, 0.02f, 0, 0.06f).at(78, -0.08f, 0, 0.03f, 0, 0, 0.06f)
						.at(94, -0.1f, 0, 0, 0, 0, 0.05f).at(106, 0.02f, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(7, -0.6f, 0, 0).at(16, -0.6f, 0, 0).at(27, 0.35f, 0, 0).at(34, 0.32f, 0, 0).at(48, 0.42f, 0.05f, 0.12f).at(60, 0.42f, -0.05f, -0.12f).at(72, 0.4f, 0, 0.08f)
						.at(79, 0, 0, 0.1f).at(86, -0.02f, 0, -0.14f).at(94, -0.6f, 0, 0).at(101, -0.4f, 0, 0).at(110, 0.12f, 0, 0.1f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// he lets a light grow between his hands, leans in to admire it - much too close
			case LIGHT_DAZZLE -> {
				Track r = track().rest(0).at(11, -1.22f, -0.12f, 0.12f).at(24, -1.35f, -0.05f, 0.14f).at(36, -1.48f, 0.04f, 0.16f).hit(40, -2.3f, 0.2f, 0.5f).at(45, -2.42f, -0.72f, 0)
						.at(60, -2.4f, -0.72f, 0).cycle(64, 80, 3, p(-2.22f, -0.5f, 0), p(-2.36f, -0.42f, 0)).at(84, -1.6f, -0.1f, 0.2f).at(94, -0.4f, 0, 0.15f).rest(end);
				Track l = track().rest(0).at(13, -1.22f, -0.12f, 0.12f).at(24, -1.35f, -0.05f, 0.14f).at(36, -1.48f, 0.04f, 0.16f).hit(40, -1.6f, 0.5f, 1.0f).at(46, -0.9f, 0.3f, 1.1f)
						.at(52, -1.3f, 0.4f, 0.9f).at(58, -1.0f, 0.1f, 0.6f).cycle(64, 80, 3, p(-2.36f, -0.42f, 0), p(-2.22f, -0.5f, 0)).at(85, -1.4f, -0.1f, 0.2f).at(95, -0.4f, 0, 0.15f).rest(end);
				Body b = bodyTrack().rest(0).at(12, 0.05f, 0, 0, 0, 0, 0.04f).at(35, 0.26f, 0, 0, 0.04f, 0.1f, 0.05f).hit(40, -0.34f, 0.1f, 0.05f, 0.03f, -0.35f, 0.12f).at(46, -0.2f, 0.15f, 0.14f, 0.05f, -0.2f, 0.16f)
						.at(53, -0.1f, -0.1f, -0.13f, 0.04f, 0.15f, 0.16f).at(60, 0.02f, 0.04f, 0.06f, 0.02f, 0, 0.12f).at(66, 0.14f, 0, 0, 0.03f, 0, 0.08f).at(80, 0.12f, 0, 0.02f, 0.02f, 0, 0.08f)
						.at(90, 0, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(12, 0.35f, 0, 0).at(34, 0.15f, 0, 0.1f).hit(40, -0.5f, 0.3f, 0.1f).at(47, -0.05f, 0.5f, 0.15f).at(55, 0.1f, 0.35f, -0.1f).at(64, 0.35f, 0, 0).at(80, 0.35f, 0, 0.05f)
						.at(84, 0.1f, -0.4f, 0).at(87, 0.1f, 0.4f, 0).at(90, 0.08f, -0.3f, 0).at(93, 0.05f, 0.2f, 0).at(100, 0.02f, 0, 0.08f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.BODY);
			}

			// ------------------------------------------------------------ Blood

			// a drop winds round the raised fingers, sets into a crystal, is thrown and caught, and crushed back to mist
			case BLOOD_CRYSTAL -> {
				Track r = track().rest(0).at(9, -1.55f, 0.08f, 0.1f).at(16, -1.45f, 0.1f, 0.12f).at(24, -1.52f, 0.0f, 0.06f).at(32, -1.44f, 0.12f, 0.14f).at(40, -1.52f, 0.04f, 0.08f)
						.at(50, -1.4f, 0.08f, 0.1f).at(59, -1.15f, 0.1f, 0.12f).hit(62, -1.68f, 0.06f, 0.08f).at(68, -1.42f, 0.1f, 0.12f).at(73, -1.6f, 0.08f, 0.1f).at(76, -1.45f, 0.08f, 0.1f)
						.at(80, -1.2f, 0.1f, 0.12f).at(88, -1.5f, 0.02f, 0.08f);
				tremble(r, 90, 96, 1, p(-1.5f, 0.02f, 0.08f), p(-1.55f, 0, 0.08f), 0.02f, 0.05f).at(99, -1.2f, 0.25f, 0.3f).at(106, -0.7f, 0.3f, 0.5f).rest(end);
				Track l = track().rest(0).at(10, 0.1f, 0, 0.15f).at(60, 0.05f, 0, 0.18f).at(76, 0.12f, 0, 0.14f).at(96, -0.1f, 0, 0.2f).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0, 0.1f, 0, 0, 0, 0.06f).at(24, 0.03f, 0.08f, 0.03f, 0, 0, 0.06f).at(40, 0.04f, 0.1f, -0.02f, 0, 0, 0.06f).at(58, 0.06f, 0.1f, 0, 0.06f, 0, 0.07f)
						.at(63, -0.05f, 0.1f, 0, 0, 0, 0.07f).at(75, -0.02f, 0.1f, 0, 0, 0, 0.07f).at(80, 0.06f, 0.1f, 0, 0.06f, 0, 0.07f).at(94, 0.1f, 0.05f, 0, 0.03f, 0, 0.07f).at(102, -0.04f, 0.1f, 0, 0, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(8, 0.05f, 0.2f, 0).at(24, 0.08f, 0.12f, 0.12f).at(42, 0.05f, 0.2f, -0.06f).at(60, 0.15f, 0.18f, 0).at(68, -0.5f, 0.14f, 0).at(77, 0.12f, 0.18f, 0)
						.at(90, 0.12f, 0.15f, 0.14f).at(102, 0.2f, 0.25f, 0.05f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// two fingers on the wrist: every beat goes through the whole body, and the glow in the chest answers it
			case BLOOD_PULSE -> {
				Track r = track().rest(0).at(9, -0.7f, -0.3f, 0.1f), l = track().rest(0).at(8, -1.22f, -0.3f, 0.05f), h = track().rest(0).at(9, 0.5f, -0.18f, 0);
				Body b = bodyTrack().rest(0).at(10, 0.08f, -0.05f, 0, 0.01f, 0, 0.05f);
				for (int i = 0; i < PULSE.length; i++) {
					int t = PULSE[i];
					float k = 0.6f + 0.13f * i, roll = i % 2 == 0 ? 0.07f : -0.05f;
					r.at(t - 2, -1.2f, -0.72f, 0).at(t + 2, -1.2f - 0.05f * k, -0.72f, 0);
					l.at(t - 2, -1.2f, -0.3f, 0.05f).at(t + 1, -1.2f - 0.07f * k, -0.3f, 0.05f);
					b.at(t - 2, 0.08f, -0.05f, 0, 0.02f, 0, 0.05f).at(t + 1, 0.08f - 0.07f * k, -0.05f, 0, 0, 0, 0.05f);
					h.at(t - 2, 0.46f, -0.2f, roll).at(t + 1.5f, 0.46f + 0.09f * k, -0.2f, roll);
				}
				r.at(118, -0.9f, -0.4f, 0.1f).rest(end);
				l.at(119, -0.8f, -0.1f, 0.1f).rest(end);
				yield new Clip(arms(r, l), b.at(119, -0.05f, 0, 0, 0, 0, 0.04f).rest(end).done(), h.at(119, -0.1f, 0, 0).rest(end).done(), Style.HANDS);
			}
			// something on the hand: looked at, flicked off hard, twice, and the rest wiped on the trousers
			case BLOOD_FLICK -> {
				Track r = track().rest(0).at(9, -1.28f, 0.02f, 0.12f).at(16, -1.22f, 0.04f, 0.18f).at(24, -1.3f, 0, 0.08f).at(31, -1.95f, 0.15f, 0.35f).hit(35, -0.45f, 0.4f, 0.8f).at(39, -0.75f, 0.35f, 0.6f)
						.at(43, -1.8f, 0.15f, 0.35f).hit(47, -0.4f, 0.4f, 0.85f).at(51, -0.7f, 0.3f, 0.5f).at(57, -1.3f, 0, 0.1f).at(63, -1.25f, 0, 0.12f)
						.at(68, -0.32f, -0.1f, 0).at(71, 0.08f, -0.05f, 0.02f).at(74, -0.32f, -0.1f, 0).at(77, 0.08f, -0.05f, 0.02f).rest(end);
				Track l = track().rest(0).at(10, 0.06f, 0, 0.12f).at(31, 0.25f, 0, 0.25f).at(35, -0.35f, 0, 0.3f).at(43, 0.2f, 0, 0.25f).at(47, -0.35f, 0, 0.3f).at(57, 0.05f, 0, 0.12f).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0.04f, 0.1f, 0, 0, 0, 0.06f).at(22, -0.05f, 0.1f, 0.03f, 0, 0, 0.06f).at(30, -0.06f, -0.16f, 0, 0, 0, 0.1f).hit(35, 0.16f, 0.2f, -0.05f, 0.05f, 0.1f, 0.12f)
						.at(42, -0.04f, -0.14f, 0, 0, 0.05f, 0.1f).hit(47, 0.18f, 0.22f, -0.05f, 0.06f, 0.1f, 0.12f).at(57, 0.02f, 0.08f, 0, 0, 0, 0.07f).at(68, 0.1f, 0.05f, -0.05f, 0.03f, 0, 0.07f)
						.at(77, 0.08f, 0.02f, -0.04f, 0.02f, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(7, 0.35f, 0.22f, 0).at(16, 0.3f, 0.22f, 0.16f).at(25, 0.15f, 0.25f, -0.1f).at(35, 0.3f, 0.5f, 0).at(43, 0.15f, 0.3f, 0).at(48, 0.35f, 0.5f, 0).at(57, 0.3f, 0.2f, 0.1f)
						.at(68, 0.55f, 0.3f, 0).at(77, 0.5f, 0.3f, 0).at(84, 0.05f, 0, 0.05f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.BODY);
			}

			// ------------------------------------------------------------ Mage

			// the staff spun in front of him, thrown up turning, caught, swept round and set down hard
			case MAGE_TWIRL -> {
				Track r = track().rest(0).at(9, -1.42f, 0.12f, 0.16f).at(16, -1.36f, 0.16f, 0.2f).at(23, -1.46f, 0.06f, 0.12f).at(30, -1.36f, 0.16f, 0.2f).at(38, -1.45f, 0.08f, 0.14f)
						.at(44, -1.02f, 0.12f, 0.16f).hit(48, -1.72f, 0.1f, 0.14f).at(55, -1.5f, 0.12f, 0.16f).at(61, -1.72f, 0.1f, 0.14f).at(64, -1.55f, 0.1f, 0.14f).at(68, -1.15f, 0.14f, 0.18f)
						.at(74, -1.6f, 0.45f, 0.3f).hit(80, -0.92f, 0.22f, 0.14f).at(98, -0.92f, 0.22f, 0.14f).rest(end);
				Track l = track().rest(0).at(10, 0.1f, 0, 0.3f).at(40, 0.12f, 0, 0.28f).at(48, -0.4f, 0.2f, 0.7f).at(62, -0.2f, 0.1f, 0.55f).at(70, 0.2f, 0, 0.3f).at(80, 0.15f, 0.1f, 0.5f)
						.at(96, 0.15f, 0.1f, 0.48f).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0, 0.14f, 0, 0, 0.08f, 0.1f).at(20, 0.03f, 0.06f, 0.03f, 0.02f, 0.08f, 0.1f).at(32, 0.03f, 0.14f, -0.03f, 0.02f, 0.08f, 0.1f).at(43, 0.1f, 0.1f, 0, 0.09f, 0.08f, 0.12f)
						.at(49, -0.1f, 0.12f, 0, 0, 0.08f, 0.12f).at(62, -0.06f, 0.1f, 0, 0, 0.08f, 0.12f).at(67, 0.08f, 0.1f, 0, 0.08f, 0.08f, 0.12f).at(73, -0.05f, -0.16f, 0.03f, 0, 0.1f, 0.14f)
						.hit(80, 0.08f, 0.1f, -0.02f, 0.05f, 0.12f, 0.16f).at(86, -0.05f, 0.08f, 0, 0, 0.12f, 0.16f).at(98, -0.04f, 0.06f, 0, 0, 0.1f, 0.14f).rest(end);
				Track h = track().rest(0).at(10, 0.08f, 0.12f, 0).at(40, 0.06f, 0.14f, 0.05f).at(50, -0.35f, 0.1f, 0).at(57, -0.55f, 0.08f, 0).at(65, 0.1f, 0.12f, 0).at(74, 0, 0.3f, 0).at(82, 0.1f, 0.05f, 0)
						.at(90, -0.15f, -0.1f, 0.12f).at(98, -0.12f, -0.1f, 0.1f).rest(end);
				// (item frame: with the arm out in front, y is up and z along the arm)
				Track pos = track().at(0, 0, 0, 0).at(TWIRL_TOSS, 0, 0, 0).at(51, 0, 9.5f, 0).at(56, 0, 14.5f, 0).at(61, 0, 8.5f, 0).hit(TWIRL_CATCH, 0, 0, 0).at(end, 0, 0, 0);
				Track rot = track().at(0, 0, 0, 0).at(10, 0, 0, 0).at(17, 0, 0, PI * 0.9f).at(38, 0, 0, PI * 5.4f).at(46, 0, 0, PI * 6).at(TWIRL_TOSS, 0, 0, PI * 6).at(50, 0, 0, PI * 6.3f)
						.at(62, 0, 0, PI * 9.8f).at(TWIRL_CATCH, 0, 0, PI * 10).at(70, 0, 0, PI * 10).at(TWIRL_PLANT, UPRIGHT * (-0.92f + PI / 2), 0, PI * 10)
						.at(98, UPRIGHT * (-0.92f + PI / 2), 0, PI * 10).at(end, 0, 0, PI * 10);
				yield new Clip(arms(r, l), b.done(), h.done(), pos.done(), rot.done(), null, Style.HANDS);
			}
			// leaning on the staff, the head sinks, sinks, the whole man tips - awake! Nobody looking? Good
			case MAGE_DOZE -> {
				float lean = -1.0f;
				Track r = track().rest(0).at(6, -1.35f, 0.05f, 0.1f).hit(12, lean, -0.2f, 0).at(60, lean, -0.2f, 0).at(90, lean - 0.05f, -0.2f, 0).at(118, lean - 0.12f, -0.2f, 0)
						.hit(122, -1.5f, -0.1f, 0.1f).at(130, -1.2f, -0.12f, 0.05f).at(152, -1.15f, -0.12f, 0.05f).rest(end);
				Track l = track().rest(0).at(14, -0.3f, 0, 0.15f).at(24, lean - 0.12f, -0.42f, 0).at(60, lean - 0.12f, -0.42f, 0).at(90, lean - 0.14f, -0.42f, 0).at(118, lean - 0.2f, -0.42f, 0)
						.hit(122, -1.7f, 0.4f, 0.9f).at(127, -0.8f, 0.3f, 0.8f).at(134, -0.5f, 0.1f, 0.4f).at(143, -1.95f, -0.58f, 0).at(150, -1.9f, -0.58f, 0).rest(end);
				Body b = bodyTrack().rest(0).at(8, -0.04f, 0.05f, 0, 0, 0, 0.06f).at(13, 0.05f, 0.05f, 0, 0.03f, 0, 0.06f).at(28, 0.16f, 0, -0.04f, 0.02f, 0.06f, 0.06f).at(42, 0.13f, 0, -0.04f, 0.01f, 0.06f, 0.06f)
						.at(56, 0.18f, 0, -0.05f, 0.02f, 0.06f, 0.06f).at(70, 0.15f, 0, -0.06f, 0.02f, 0.06f, 0.06f).at(84, 0.2f, 0, -0.08f, 0.03f, 0.06f, 0.06f).at(98, 0.18f, 0, -0.12f, 0.03f, 0.06f, 0.06f)
						.at(112, 0.24f, 0.04f, -0.2f, 0.05f, 0.06f, 0.06f).at(119, 0.3f, 0.1f, -0.3f, 0.08f, 0.06f, 0.08f).hit(123, -0.18f, 0, 0.06f, 0, 0.15f, 0.16f).at(130, 0.06f, 0, -0.03f, 0.02f, 0.05f, 0.1f)
						.at(140, -0.02f, 0, 0, 0, 0, 0.07f).at(152, 0, 0, 0, 0, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(14, 0.1f, 0.05f, 0).at(30, 0.05f, 0, 0).at(44, 0.35f, 0, 0.04f).at(48, 0.12f, 0, 0).at(64, 0.62f, 0, -0.08f).at(78, 0.56f, 0, -0.1f).at(92, 0.68f, 0, -0.12f)
						.at(106, 0.62f, 0, -0.16f).at(119, 0.75f, 0, -0.25f).hit(123, -0.35f, 0, 0).at(129, 0, -0.75f, 0).at(134, 0, -0.7f, 0).at(141, 0, 0.75f, 0).at(146, 0, 0.7f, 0).at(155, 0.05f, 0, 0.05f).rest(end);
				Track rot = track().at(0, 0, 0, 0).at(6, 0, 0, 0).at(12, UPRIGHT * (lean + PI / 2), 0, 0).at(60, UPRIGHT * (lean + PI / 2), 0, 0).at(118, UPRIGHT * (lean - 0.12f + PI / 2), 0, 0.1f)
						.at(122, UPRIGHT * 0.1f, 0, -0.25f).at(130, UPRIGHT * (-1.2f + PI / 2), 0, 0.08f).at(152, UPRIGHT * (-1.15f + PI / 2), 0, 0).at(end, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), null, rot.done(), null, Style.HANDS);
			}
			// a rune drawn in the air with a fingertip, hands on the hips, very nice - it flickers, and goes off in his face
			case MAGE_RUNE -> {
				Track r = track().rest(0).trace(RUNE_FROM, RUNE_TO, RUNE).at(48, -0.8f, 0.3f, 0.5f).at(54, 0.1f, 0.1f, 0.5f).at(62, 0.1f, 0.1f, 0.48f).hit(66, -1.9f, 0.4f, 0.8f).at(71, -1.6f, -0.2f, 0.2f)
						.at(76, -2.02f, -0.6f, 0).at(90, -1.98f, -0.6f, 0).rest(end);
				Track l = track().rest(0).at(10, 0.1f, 0, 0.14f).at(46, 0.08f, 0, 0.2f).at(55, 0.1f, 0.1f, 0.5f).at(62, 0.1f, 0.1f, 0.48f).hit(66, -1.6f, 0.5f, 1.0f).at(72, -1.2f, 0.2f, 0.4f)
						.cycle(78, 100, 4, p(-1.75f, 0.45f, 0.15f), p(-1.65f, -0.25f, 0.12f)).at(104, -0.8f, 0.1f, 0.2f).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0.02f, 0.14f, 0, 0, 0.1f, 0.06f).at(25, 0.04f, 0.1f, 0.02f, 0, 0.1f, 0.06f).at(42, 0.06f, 0.14f, 0, 0.02f, 0.1f, 0.06f).at(54, -0.1f, 0, 0, 0, 0, 0.12f)
						.at(59, -0.06f, 0, 0.02f, 0, 0, 0.12f).at(63, 0.06f, 0, 0, 0, 0, 0.12f).hit(66.5f, -0.36f, 0.06f, 0, 0.02f, -0.3f, 0.14f).at(73, -0.1f, 0, 0, 0, -0.15f, 0.12f).hit(79, 0.26f, 0, 0, 0.05f, 0, 0.1f)
						.at(83, 0.1f, 0, 0, 0, 0, 0.1f).hit(87, 0.26f, 0, 0, 0.05f, 0, 0.1f).at(96, 0.02f, 0, 0, 0, 0, 0.08f).rest(end);
				Track h = track().rest(0).at(8, -0.05f, 0.05f, 0).at(16, 0.05f, 0.15f, 0).at(25, -0.02f, -0.08f, 0).at(34, 0, 0.05f, 0).at(42, 0.2f, 0, 0).at(52, 0, 0, 0.16f).at(58, 0, 0, -0.1f).at(63, 0.02f, 0, 0.12f)
						.hit(66.5f, -0.6f, 0.1f, 0).at(74, 0, 0, 0).hit(79, 0.5f, 0, 0).at(83, 0.2f, 0, 0).hit(87, 0.5f, 0, 0).at(98, 0.05f, 0.15f, 0.08f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}

			// ------------------------------------------------------------ one for each Mage branch

			// Healer: a withered flower in one hand, the other passed over it until it opens; smelled, and let go
			case HEALER_FLOWER -> {
				Track l = track().rest(0).at(10, -1.3f, -0.12f, 0.05f).at(20, -1.22f, -0.14f, 0.05f).at(60, -1.28f, -0.14f, 0.05f).at(74, -1.85f, -0.34f, 0.02f).at(84, -1.84f, -0.34f, 0.02f)
						.at(96, -1.4f, 0.1f, 0.15f).at(102, -1.95f, 0.15f, 0.2f).at(110, -1.5f, 0.25f, 0.35f).rest(end);
				Track r = track().rest(0).at(16, -0.5f, 0.1f, 0.2f).at(24, -1.55f, -0.3f, 0.05f).cycle(30, 54, 6, p(-1.66f, -0.18f, 0.08f), p(-1.6f, -0.44f, 0.04f)).at(58, -1.5f, 0.1f, 0.25f)
						.at(66, -0.7f, 0.15f, 0.35f).at(84, -0.2f, 0, 0.15f).rest(end);
				Body b = bodyTrack().rest(0).at(9, 0.06f, -0.08f, 0, 0, 0, 0.05f).at(24, 0.12f, -0.04f, 0.02f, 0.02f, 0, 0.06f).at(38, 0.1f, -0.08f, -0.02f, 0.02f, 0, 0.06f).at(52, 0.14f, -0.04f, 0.02f, 0.03f, 0, 0.06f)
						.at(60, -0.06f, -0.06f, 0, 0, 0, 0.06f).at(72, 0.05f, -0.04f, 0, 0, 0, 0.05f).at(80, -0.08f, -0.04f, 0, 0, 0, 0.05f).at(90, 0.02f, -0.06f, 0, 0.01f, 0, 0.05f).at(102, -0.06f, -0.1f, 0.03f, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(8, 0.4f, -0.15f, 0).at(17, 0.42f, -0.15f, 0.2f).at(30, 0.38f, -0.1f, 0.05f).at(50, 0.36f, -0.12f, -0.06f).at(60, 0.22f, -0.12f, 0.12f).at(75, 0.2f, -0.05f, 0)
						.at(82, -0.1f, -0.05f, 0.1f).at(94, 0, -0.12f, 0).at(104, -0.45f, -0.2f, 0).at(114, -0.3f, -0.15f, 0.12f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// Chronomancer: the coin stops in mid-air. He looks at it from both sides, pokes it, snaps his fingers - caught, slapped down, heads
			case CHRONO_COIN -> {
				Track r = track().rest(0).at(8, -1.22f, 0, 0.08f).at(12, -1.1f, 0, 0.08f).hit(14, -1.5f, 0, 0.08f).at(18, -1.2f, 0.05f, 0.1f).at(30, -0.3f, 0.05f, 0.15f).at(56, -0.1f, 0, 0.15f)
						.at(62, -1.3f, -0.02f, 0.08f).hit(66, -2.02f, -0.08f, 0.02f).at(70, -1.8f, 0, 0.05f).at(79, -1.75f, 0.45f, 0.25f).hit(84, -1.5f, 0.55f, 0.35f).at(88, -1.5f, 0.05f, 0.08f)
						.at(91, -1.32f, -0.04f, 0.08f).at(94, -1.55f, -0.1f, 0.05f).hit(98, -1.28f, -0.55f, 0).at(106, -1.3f, -0.55f, 0).at(109, -1.5f, -0.3f, 0.05f).at(118, -1.2f, -0.1f, 0.1f).rest(end);
				Track l = track().rest(0).at(10, 0.05f, 0, 0.12f).at(34, 0.1f, 0, 0.2f).at(88, 0, 0, 0.15f).at(95, -1.1f, -0.38f, 0).hit(98, -1.16f, -0.38f, 0).at(100, -1.1f, -0.38f, 0).at(117, -1.12f, -0.38f, 0).rest(end);
				Body b = bodyTrack().rest(0).at(8, 0.03f, 0.06f, 0, 0.01f, 0, 0.06f).at(12, 0.05f, 0.06f, 0, 0.04f, 0, 0.06f).at(16, -0.06f, 0.06f, 0, 0, 0, 0.06f).at(28, -0.04f, 0, 0, 0, 0, 0.08f)
						.at(39, 0.12f, 0.02f, 0.16f, 0.04f, 0, 0.14f).at(44, 0.12f, 0.02f, 0.16f, 0.04f, 0, 0.14f).at(54, 0.12f, -0.02f, -0.16f, 0.04f, 0, 0.14f).at(58, 0.1f, -0.02f, -0.14f, 0.04f, 0, 0.14f)
						.at(66, 0.06f, 0.12f, 0, 0, 0.08f, 0.1f).at(78, -0.04f, -0.06f, 0, 0, 0, 0.1f).at(84, -0.02f, 0.06f, 0.02f, 0, 0, 0.1f).at(92, 0.05f, 0.05f, 0, 0.05f, 0, 0.08f).at(98, 0.08f, 0, 0, 0.03f, 0, 0.07f)
						.at(112, 0.1f, 0, 0, 0.02f, 0, 0.06f).at(120, -0.04f, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(9, 0.3f, 0.12f, 0).at(17, -0.2f, 0.12f, 0).at(26, -0.35f, 0.12f, 0).at(33, -0.2f, 0.1f, 0.2f).at(41, -0.25f, 0.4f, -0.1f).at(46, -0.25f, 0.4f, -0.1f).at(54, -0.25f, -0.2f, 0.1f)
						.at(62, -0.3f, 0.1f, 0).at(78, -0.28f, 0.12f, 0.1f).at(84, -0.3f, 0.12f, 0).at(91, 0.3f, 0.1f, 0).at(100, 0.5f, -0.1f, 0).at(112, 0.5f, -0.12f, 0.12f).at(117, 0.15f, 0, 0).at(120, 0.3f, 0, 0).at(123, 0.08f, 0, 0).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// Warden: the ward on his arm knocked on, sounds solid - so he punches it. It is solid
			case WARDEN_KNOCK -> {
				Track l = track().rest(0).at(7, -0.8f, 0.1f, 0.3f).hit(13, -1.5f, -0.55f, 0.05f);
				for (int t : KNOCKS) l.at(t, -1.48f, -0.55f, 0.05f).at(t + 2, -1.42f, -0.56f, 0.05f).at(t + 4, -1.48f, -0.55f, 0.05f);
				l.at(66, -1.5f, -0.55f, 0.05f).at(70, -1.3f, -0.6f, 0.05f).at(76, -1.45f, -0.5f, 0.1f).at(84, -0.7f, -0.1f, 0.2f).rest(end);
				Track r = track().rest(0).at(12, -0.1f, 0, 0.15f).at(19, -1.3f, 0.12f, 0.12f);
				for (int t : KNOCKS) r.at(t - 3, -1.5f, 0.12f, 0.12f).hit(t, -1.5f, -0.2f, 0.04f);
				r.at(44, -1.2f, 0.15f, 0.2f).at(52, -0.3f, 0, 0.2f).at(62, 0.55f, 0.1f, 0.3f).hit(68, -1.55f, -0.22f, 0.02f).at(70, -1.3f, 0.2f, 0.3f);
				for (float t = 72; t < 92; t += 2.5f) r.at(t, -0.95f + (Math.round((t - 72) / 2.5f) % 2 == 0 ? 0.3f : -0.3f) * (1 - (t - 72) / 30), 0.3f, 0.4f);
				r.at(96, -0.4f, 0.1f, 0.2f).rest(end);
				Body b = bodyTrack().rest(0).at(7, 0.02f, 0.06f, 0, 0, 0, 0.1f).at(14, 0.06f, -0.14f, 0, 0.06f, -0.15f, 0.16f).at(40, 0.06f, -0.1f, 0, 0.06f, -0.15f, 0.16f).at(50, -0.02f, -0.06f, 0, 0.02f, -0.15f, 0.16f)
						.at(61, -0.05f, -0.4f, 0, 0.05f, -0.2f, 0.18f).hit(68, 0.2f, 0.2f, 0, 0.1f, -0.15f, 0.18f).at(73, -0.18f, 0.05f, 0.04f, 0, 0, 0.14f).at(80, 0.12f, 0.06f, -0.04f, 0.05f, 0, 0.12f).at(92, 0.05f, 0, 0, 0, 0, 0.08f).rest(end);
				Track h = track().rest(0).at(8, 0.2f, -0.2f, 0).at(22, 0.2f, -0.1f, 0.12f).at(40, 0.18f, -0.1f, 0.16f).at(47, 0.05f, 0, 0).at(50, 0.25f, 0, 0).at(53, 0.05f, 0, 0).at(62, 0.1f, 0.05f, 0).hit(68, 0.2f, 0, 0)
						.at(72, -0.45f, 0.1f, 0.15f).at(80, 0.4f, 0.3f, 0).at(90, 0.35f, 0.25f, 0.1f).at(99, -0.05f, -0.2f, 0).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// Black Mage: a skull whispers into one ear, he hears it out, no; it tries the other ear - shoo
			case BLACK_WHISPER -> {
				Track r = track().rest(0).at(12, 0.05f, 0, 0.1f).at(24, -2.45f, 0.42f, 0.25f).at(52, -2.42f, 0.42f, 0.25f).at(60, -0.6f, 0.3f, 0.5f).at(70, -0.5f, 0.3f, 0.45f).at(80, 0, 0, 0.12f).rest(end);
				Track l = track().rest(0).at(14, 0.05f, 0, 0.12f).at(58, 0, 0, 0.12f).at(64, -0.6f, 0.3f, 0.5f).at(71, -0.5f, 0.3f, 0.45f).at(84, -0.2f, 0, 0.2f).at(93, -2.0f, -0.35f, 0.1f)
						.hit(98, -2.3f, 0.85f, 0.75f).at(103, -1.9f, 0.6f, 0.7f).hit(107, -2.2f, 0.9f, 0.8f).at(113, -1.2f, 0.4f, 0.5f).rest(end);
				Body b = bodyTrack().rest(0).at(14, 0, 0, 0, 0, 0, 0.05f).at(26, 0.06f, -0.08f, -0.1f, 0.02f, 0, 0.08f).at(40, 0.08f, -0.08f, -0.12f, 0.02f, 0, 0.08f).at(52, 0.06f, -0.08f, -0.1f, 0.02f, 0, 0.08f)
						.at(57, -0.1f, 0, 0.04f, 0, 0, 0.1f).at(72, -0.04f, 0, 0, 0, 0, 0.08f).at(84, 0.02f, 0.06f, 0.06f, 0, 0, 0.08f).at(93, 0, 0.16f, -0.06f, 0, 0, 0.1f).hit(98, 0.05f, -0.16f, 0.1f, 0.03f, 0, 0.12f)
						.at(107, 0.05f, -0.16f, 0.08f, 0.02f, 0, 0.1f).at(118, 0, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(12, 0, 0.5f, 0).at(22, 0.1f, -0.15f, -0.28f).at(30, 0.2f, -0.15f, -0.26f).at(35, 0.1f, -0.15f, -0.26f).at(41, 0.24f, -0.15f, -0.26f).at(46, 0.1f, -0.15f, -0.26f).at(53, 0.1f, -0.1f, -0.25f)
						.hit(57, -0.1f, 0.95f, 0).at(62, 0, -0.45f, 0).at(66, 0, 0.45f, 0).at(70, 0, -0.35f, 0).at(75, 0, 0.1f, 0).at(82, 0.1f, 0.12f, 0.22f).at(90, 0.05f, 0.12f, 0.2f).at(98, 0, -0.7f, 0)
						.at(109, 0, -0.65f, 0).at(119, 0.12f, 0, 0.08f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.BODY);
			}
			// Elementalist: three elements juggled, a real cascade (each hand throws up and in, catches out wide)
			case ELEMENT_JUGGLE -> {
				Track r = track().rest(0).at(9, -1.05f, 0.2f, 0.18f), l = track().rest(0).at(9, -1.05f, 0.2f, 0.18f), h = track().rest(0).at(10, 0.2f, 0, 0);
				Body b = bodyTrack().rest(0).at(9, 0.02f, 0, 0, 0.02f, 0, 0.1f);
				for (int k = 0; k < JUGGLE_THROWS; k++) {
					int t = JUGGLE_FROM + k * JUGGLE_BEAT;
					Track hand = k % 2 == 0 ? r : l;
					float s = k % 2 == 0 ? 1 : -1;
					hand.at(t - 3, -0.92f, 0.08f, 0.14f).at(t, -1.38f, 0.02f, 0.12f).at(t + 4, -1.22f, 0.22f, 0.18f).at(t + 8, -1.12f, 0.28f, 0.2f);
					b.at(t - 2, 0.04f, 0.04f * s, -0.025f * s, 0.05f, 0, 0.1f).at(t + 2, -0.01f, 0.02f * s, -0.01f * s, 0.01f, 0, 0.1f);
					h.at(t + 3, -0.3f, 0.14f * s, 0.03f * s);
				}
				// the last three come down into the hands, are pressed together, and go out with a puff
				r.at(102, -1.1f, 0.15f, 0.15f).hit(110, -1.45f, -0.36f, 0.03f).at(116, -1.3f, 0.25f, 0.4f).rest(end);
				l.at(102, -1.1f, 0.15f, 0.15f).hit(110, -1.45f, -0.36f, 0.03f).at(116, -1.3f, 0.25f, 0.4f).rest(end);
				b.at(103, 0.03f, 0, 0, 0.03f, 0, 0.1f).at(109, 0.1f, 0, 0, 0.05f, 0, 0.1f).at(117, -0.08f, 0, 0, 0, 0, 0.08f).rest(end);
				h.at(102, 0.25f, 0, 0).at(110, 0.3f, 0, 0).at(118, 0, 0, 0.12f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), new Style(0.6f, 0, 0, 0.2f));
			}
			// Summoner: a small skull hops up onto the hand, gets its pats, hops off and digs itself back in; a little wave
			case SUMMONER_SKULL -> {
				Track l = track().rest(0).at(14, -0.5f, 0.1f, 0.15f).at(24, -1.1f, 0.02f, 0.08f).at(32, -1.2f, 0, 0.06f).at(35, -0.98f, 0, 0.06f).at(41, -1.25f, -0.06f, 0.06f).at(80, -1.22f, -0.06f, 0.06f)
						.at(84, -1.02f, 0, 0.06f).at(87, -1.3f, 0, 0.08f).at(96, -0.5f, 0.05f, 0.15f).rest(end);
				Track r = track().rest(0).at(20, 0.05f, 0, 0.12f).at(38, 0, 0, 0.12f).at(46, -1.6f, -0.32f, 0.05f);
				for (int t : SKULL_PATS) r.at(t - 3, -1.72f, -0.4f, 0.04f).at(t, -1.5f, -0.4f, 0.04f);
				r.at(72, -1.5f, -0.1f, 0.15f).at(82, -0.4f, 0, 0.2f).at(95, -2.3f, 0.2f, 0.3f).cycle(99, 113, 3.5f, p(-2.4f, 0.25f, 0.5f), p(-2.4f, 0.1f, 0.12f)).rest(end);
				Body b = bodyTrack().rest(0).at(10, 0.2f, 0, 0, 0.05f, 0.1f, 0.08f).at(24, 0.24f, -0.06f, 0, 0.08f, 0.1f, 0.08f).at(32, 0.1f, -0.06f, 0, 0.03f, 0.08f, 0.08f).at(36, 0.1f, -0.06f, 0, 0.07f, 0.08f, 0.08f)
						.at(44, 0.04f, -0.08f, 0, 0.01f, 0.05f, 0.07f).at(58, 0.08f, -0.04f, 0.03f, 0.02f, 0.05f, 0.07f).at(72, 0.06f, -0.08f, -0.03f, 0.01f, 0.05f, 0.07f).at(88, 0.06f, -0.04f, 0, 0.03f, 0.05f, 0.07f)
						.at(96, 0.2f, 0, 0, 0.05f, 0.08f, 0.07f).at(112, 0.14f, 0, 0.03f, 0.03f, 0.05f, 0.06f).rest(end);
				Track h = track().rest(0).at(9, 0.65f, 0, 0).at(22, 0.65f, -0.05f, 0.12f).at(28, 0.25f, -0.05f, 0).at(34, 0.4f, -0.1f, 0).at(46, 0.36f, -0.12f, 0.16f).at(60, 0.36f, -0.12f, -0.1f).at(74, 0.34f, -0.12f, 0.16f)
						.at(86, 0.2f, -0.05f, 0).at(95, 0.65f, 0, 0).at(114, 0.55f, 0, 0.14f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// Blood Mage: a thread of blood pulled out between the hands, played like a string, pulled too far
			case BLOODMAGE_THREAD -> {
				Track r = track().rest(0).at(9, -1.4f, -0.4f, 0.02f).at(14, -1.44f, -0.42f, 0.02f).at(32, -1.46f, 0.22f, 0.08f).at(42, -1.66f, 0.14f, 0.08f).at(51, -1.28f, 0.24f, 0.08f).at(60, -1.62f, 0.16f, 0.08f)
						.at(67, -1.44f, 0.14f, 0.08f).at(75, -1.46f, 0.5f, 0.2f).hit(78, -1.3f, 0.95f, 0.6f).at(83, -1.1f, 0.7f, 0.55f).at(92, -0.6f, 0.35f, 0.4f).at(100, -0.55f, 0.35f, 0.4f).rest(end);
				Track l = track().rest(0).at(9, -1.4f, -0.4f, 0.02f).at(14, -1.44f, -0.42f, 0.02f).at(32, -1.46f, 0.22f, 0.08f).at(42, -1.28f, 0.24f, 0.08f).at(51, -1.66f, 0.14f, 0.08f).at(60, -1.3f, 0.22f, 0.08f)
						.at(67, -1.44f, 0.14f, 0.08f).at(75, -1.46f, 0.5f, 0.2f).hit(78, -1.3f, 0.95f, 0.6f).at(83, -1.1f, 0.7f, 0.55f).at(93, -0.6f, 0.35f, 0.4f).at(101, -0.55f, 0.35f, 0.4f).rest(end);
				Body b = bodyTrack().rest(0).at(10, 0.1f, 0, 0, 0.02f, 0, 0.05f).at(30, -0.02f, 0, 0, 0, 0, 0.07f).at(41, 0.03f, 0.1f, -0.06f, 0.01f, 0, 0.07f).at(50, 0.03f, -0.1f, 0.06f, 0.01f, 0, 0.07f)
						.at(59, 0.03f, 0.08f, -0.05f, 0.01f, 0, 0.07f).at(67, 0.05f, 0, 0, 0.02f, 0, 0.07f).at(75, 0.1f, 0, 0, 0.05f, 0, 0.12f).hit(78.5f, -0.22f, 0, 0, 0, -0.15f, 0.14f).at(86, -0.05f, 0, 0, 0, 0, 0.1f)
						.at(98, -0.04f, 0, 0, 0, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(10, 0.35f, 0, 0).at(30, 0.15f, 0, 0).at(42, 0.12f, 0.14f, 0.1f).at(51, 0.12f, -0.14f, -0.1f).at(60, 0.12f, 0.12f, 0.08f).at(74, 0.18f, 0, 0).hit(78.5f, -0.3f, 0, 0)
						.at(86, 0.3f, 0.35f, 0).at(92, 0.3f, -0.35f, 0).at(101, 0.1f, 0, 0.16f).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}

			// ------------------------------------------------------------ with a weapon in hand

			// swung up onto the shoulder, the hip out, tapping it there while he looks about
			case WEAPON_SHOULDER -> {
				Track r = track().rest(0).at(6, 0.35f, 0, 0.15f).at(15, -1.9f, 0.05f, 0.2f).at(22, -1.05f, -0.05f, 0.08f).at(27, -1.12f, -0.05f, 0.08f);
				Track rot = track().at(0, 0, 0, 0).at(7, 0, 0, 0).at(15, SHOULDER * 0.45f, 0, 0).at(23, SHOULDER, 0, 0).at(27, SHOULDER * 0.95f, 0, 0);
				for (int t : SHOULDER_TAPS) {
					r.at(t - 8, -1.1f, -0.05f, 0.08f).at(t - 3, -1.18f, -0.05f, 0.08f).hit(t, -1.08f, -0.05f, 0.08f);
					rot.at(t - 8, SHOULDER * 0.95f, 0, 0).at(t - 3, SHOULDER * 0.8f, 0, 0).hit(t, SHOULDER * 0.96f, 0, 0);
				}
				r.at(106, -1.1f, -0.05f, 0.08f).at(114, -2.1f, 0.05f, 0.15f).at(122, -0.55f, 0.15f, 0.2f).at(127, -0.1f, 0.05f, 0.2f).rest(end);
				rot.at(106, SHOULDER * 0.95f, 0, 0).at(114, SHOULDER * 0.5f, 0, 0).at(123, 0, 0, 0).at(end, 0, 0, 0);
				Track l = track().rest(0).at(14, -0.2f, 0.05f, 0.3f).at(26, 0.18f, 0.1f, 0.48f).at(60, 0.2f, 0.1f, 0.46f).at(104, 0.18f, 0.1f, 0.48f).at(116, -0.15f, 0, 0.3f).rest(end);
				Body b = bodyTrack().rest(0).at(5, 0.04f, -0.12f, 0, 0.03f, 0, 0.06f).at(14, -0.06f, 0.1f, 0, 0, 0, 0.08f).at(24, -0.04f, 0.06f, 0.08f, 0.02f, 0.06f, 0.12f).at(44, -0.05f, 0.08f, 0.09f, 0.02f, 0.06f, 0.12f)
						.at(66, -0.04f, 0.06f, 0.08f, 0.02f, 0.06f, 0.12f).at(78, -0.05f, -0.06f, -0.08f, 0.02f, -0.04f, 0.12f).at(104, -0.04f, -0.06f, -0.08f, 0.02f, -0.04f, 0.12f).at(113, -0.06f, -0.1f, 0, 0, 0, 0.1f)
						.at(122, 0.08f, 0.12f, 0, 0.04f, 0, 0.08f).rest(end);
				Track h = track().rest(0).at(12, 0.05f, 0.1f, 0).at(26, -0.05f, 0, -0.06f).at(38, -0.08f, -0.6f, -0.05f).at(56, -0.05f, -0.55f, -0.05f).at(70, -0.1f, 0.1f, 0.05f).at(82, -0.05f, 0.4f, 0.05f)
						.at(98, 0, 0.35f, 0.08f).at(112, 0.05f, 0, 0).rest(end);
				// up out of the fist's middle, so the blade lies on the shoulder and not in the arm
				Track pos = track().at(0, 0, 0, 0).at(12, 0, 0, 0).at(23, 0, 1.6f, 0).at(106, 0, 1.6f, 0).at(116, 0, 0, 0).at(end, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), pos.done(), rot.done(), null, Style.HANDS);
			}
			// the blade laid flat before the eyes, a finger run along it, turned over; two small cuts at nothing, good
			case WEAPON_INSPECT -> {
				Track r = track().rest(0).at(8, -1.2f, 0.15f, 0.2f).at(17, -1.62f, 0.12f, 0.05f).at(54, -1.6f, 0.12f, 0.05f).at(62, -1.7f, 0.2f, 0.05f).at(70, -1.62f, 0.15f, 0.05f).at(78, -2.35f, 0.15f, 0.2f)
						.hit(83, -1.0f, 0.05f, 0.1f).at(87, -1.15f, 0.3f, 0.2f).at(90, -1.5f, 0.75f, 0.3f).hit(95, -1.35f, -0.4f, 0.1f).at(102, -0.9f, 0, 0.2f).rest(end);
				Track l = track().rest(0).at(12, -0.4f, 0.1f, 0.2f).at(24, -1.6f, -0.55f, 0).at(INSPECT_FROM, -1.62f, -0.52f, 0).at(INSPECT_TO, -1.62f, 0.14f, 0.05f).at(56, -1.2f, 0.3f, 0.25f).at(66, -0.2f, 0.05f, 0.2f)
						.at(78, 0.1f, 0, 0.35f).at(95, 0.1f, 0, 0.35f).rest(end);
				Body b = bodyTrack().rest(0).at(9, 0.02f, 0.1f, 0, 0, 0, 0.06f).at(20, 0.04f, 0.06f, 0.03f, 0, 0, 0.07f).at(36, 0.07f, 0.02f, 0.02f, 0.01f, 0, 0.07f).at(52, 0.05f, 0.1f, -0.02f, 0, 0, 0.07f)
						.at(64, 0, 0.06f, 0.03f, 0, 0, 0.07f).at(76, -0.08f, -0.18f, 0, 0, -0.1f, 0.1f).at(84, 0.14f, 0.18f, 0, 0.06f, 0.15f, 0.12f).at(90, 0.04f, -0.16f, 0, 0.03f, 0.15f, 0.12f)
						.at(96, 0.08f, 0.2f, 0, 0.04f, 0.15f, 0.12f).at(106, 0, 0.04f, 0, 0, 0, 0.06f).rest(end);
				Track h = track().rest(0).at(10, 0.12f, 0.15f, 0).at(20, 0.14f, 0.25f, 0.14f).at(30, 0.12f, 0.25f, 0.1f).at(50, 0.1f, -0.3f, 0.06f).at(62, 0.08f, 0, -0.18f).at(72, 0.08f, 0, -0.1f).at(84, 0.1f, 0, 0)
						.at(96, 0.05f, -0.1f, 0).at(105, 0.3f, 0.1f, 0).at(110, 0.05f, 0, 0).rest(end);
				Track rot = track().at(0, 0, 0, 0).at(8, 0, 0, 0).at(18, 0, 0, ACROSS).at(54, 0, 0, ACROSS).at(63, 0, PI, ACROSS).at(71, 0, PI, ACROSS).at(78, 0, PI * 2, 0).at(end, 0, PI * 2, 0);
				// the blade lies on the fists, not over them
				Track pos = track().at(0, 0, 0, 0).at(8, 0, 0, 0).at(18, 0, -3, 0).at(71, 0, -3, 0).at(78, 0, 0, 0).at(end, 0, 0, 0);
				yield new Clip(arms(r, l), b.done(), h.done(), pos.done(), rot.done(), null, Style.HANDS);
			}

			// ------------------------------------------------------------ two players

			// three pumps and show; extra = own sign | the other's << 2 (0 rock, 1 paper, 2 scissors)
			case PAIR_RPS -> {
				int won = result(extra & 3, extra >> 2 & 3);
				Track r = track().rest(0).at(6, -1.5f, -0.05f, 0.08f);
				Body b = bodyTrack().rest(0).at(6, 0.02f, 0.14f, 0, 0, 0.12f, 0.1f);
				Track h = track().rest(0).at(7, 0.2f, 0, 0);
				for (int t : RPS_PUMPS) {
					r.at(t - 4, -1.85f, -0.05f, 0.08f).hit(t, -1.12f, -0.05f, 0.08f);
					b.at(t - 4, -0.02f, 0.12f, 0, 0, 0.12f, 0.1f).at(t, 0.1f, 0.16f, 0, 0.05f, 0.12f, 0.1f);
					h.at(t - 3, 0.12f, 0, 0).at(t + 0.5f, 0.25f, 0, 0);
				}
				r.at(33, -1.85f, -0.05f, 0.08f).hit(RPS_SHOW, -1.42f, -0.05f, 0.05f).at(52, -1.42f, -0.05f, 0.05f);
				b.at(33, -0.02f, 0.1f, 0, 0, 0.12f, 0.1f).hit(RPS_SHOW, 0.16f, 0.2f, 0, 0.05f, 0.2f, 0.1f).at(50, 0.15f, 0.18f, 0, 0.04f, 0.2f, 0.1f);
				h.at(33, 0.1f, 0, 0).at(38, 0.28f, 0, 0).at(48, 0.22f, 0, 0.12f);
				Track l = track().rest(0).at(8, -0.7f, -0.25f, 0.05f).at(50, -0.7f, -0.25f, 0.05f);
				if (won > 0) {
					// a fist thrown up, pulled down, hips and all
					r.at(60, -2.95f, 0, 0.15f).at(64, -2.8f, 0, 0.15f).hit(70, -1.5f, 0.25f, 0.25f).at(75, -1.7f, 0.2f, 0.25f).hit(80, -1.35f, 0.25f, 0.25f).at(94, -1.2f, 0.2f, 0.25f).rest(end);
					l.at(60, -2.75f, 0, 0.25f).at(66, -2.0f, 0.1f, 0.4f).at(76, -0.4f, 0, 0.35f).at(94, -0.1f, 0, 0.2f).rest(end);
					b.at(56, 0.08f, 0, 0, 0.1f, 0, 0.12f).at(61, -0.14f, 0, 0, 0, 0, 0.12f).at(71, 0.06f, 0.1f, 0.06f, 0.08f, 0, 0.14f).at(80, 0.03f, 0.1f, -0.06f, 0.05f, 0, 0.14f).at(96, -0.04f, 0, 0, 0, 0, 0.08f).rest(end);
					h.at(60, -0.4f, 0, 0).at(70, 0.05f, 0, 0.1f).at(80, 0, 0, -0.1f).at(96, -0.05f, 0, 0.08f).rest(end);
				} else if (won < 0) {
					// the sign looked at, the head drops, the whole man hangs; a kick at the floor
					r.at(58, -1.2f, -0.2f, 0.1f).at(70, -0.35f, 0, 0.05f).at(84, -0.28f, 0, 0.04f).at(110, -0.2f, 0, 0.05f).rest(end);
					l.at(62, -0.5f, 0, 0.1f).at(72, -0.35f, 0, 0.05f).at(86, -0.28f, 0, 0.04f).at(110, -0.2f, 0, 0.05f).rest(end);
					b.at(57, -0.06f, 0.08f, 0, 0, 0, 0.08f).at(74, 0.28f, 0, 0, 0.08f, 0, 0.06f).at(90, 0.25f, 0, 0.04f, 0.07f, 0, 0.06f).at(108, 0.2f, 0, 0, 0.04f, 0, 0.05f).rest(end);
					h.at(56, 0.45f, 0.2f, 0).at(62, -0.3f, 0, 0).at(74, 0.7f, 0, 0).at(82, 0.68f, 0.18f, 0).at(90, 0.68f, -0.18f, 0).at(108, 0.5f, 0, 0).rest(end);
				} else {
					// the same: both point, both shrug
					r.at(58, -1.5f, 0, 0.05f).hit(62, -1.6f, 0, 0.02f).at(70, -1.5f, 0, 0.05f).at(80, -0.75f, 0.45f, 0.55f).at(94, -0.72f, 0.45f, 0.5f).rest(end);
					l.at(64, -0.4f, 0, 0.1f).at(80, -0.75f, 0.45f, 0.55f).at(94, -0.72f, 0.45f, 0.5f).rest(end);
					b.at(62, 0.05f, 0.15f, 0, 0.02f, 0.1f, 0.1f).at(80, -0.08f, 0, 0, 0, 0, 0.08f).at(95, -0.05f, 0, 0.02f, 0, 0, 0.07f).rest(end);
					h.at(62, 0, 0, 0).at(80, 0.05f, 0, 0.2f).at(94, 0.05f, 0, -0.14f).rest(end);
				}
				yield new Clip(arms(r, l), b.done(), h.done(), Style.HANDS);
			}
			// drawn back, knuckles in the middle, hands blown open; extra = how far apart they stand, in 1/20 blocks
			case PAIR_BUMP -> {
				float lean = bumpLean(extra / 20f);
				Track r = track().rest(0).at(9, 0.45f, 0, 0.2f).hit(BUMP, -1.57f, -BUMP_IN, 0).at(18, -1.5f, -BUMP_IN, 0).at(25, -1.75f, 0.3f, 0.35f).at(33, -1.5f, 0.45f, 0.5f).at(42, -0.8f, 0.2f, 0.3f).rest(end);
				Track l = track().rest(0).at(9, -0.35f, 0, 0.12f).at(15, 0.35f, 0, 0.2f).at(26, 0.1f, 0, 0.2f).at(40, 0, 0, 0.12f).rest(end);
				Body b = bodyTrack().rest(0).at(8, -0.06f, -0.22f, 0, 0, -0.05f, 0.06f).hit(BUMP, lean, 0, 0, 0, 0.2f, 0.06f).at(18, lean * 0.95f, 0, 0, 0, 0.2f, 0.06f).at(27, -0.12f, -0.1f, 0.03f, 0, 0, 0.08f)
						.at(42, 0.02f, 0, 0, 0, 0, 0.05f).rest(end);
				Track h = track().rest(0).at(8, 0.12f, 0, 0).at(16, 0.15f, 0, 0).at(26, -0.12f, 0, 0.1f).at(35, -0.2f, 0, 0).at(40, 0.22f, 0, 0).at(46, -0.1f, 0, 0).at(54, 0.1f, 0, 0).rest(end);
				yield new Clip(arms(r, l), b.done(), h.done(), Style.EXACT);
			}
			default -> null;
		};
	}

	/** Turning the held item by this times (arm lift + 90 degrees) about its x keeps a staff upright under a lowered arm. */
	static final float UPRIGHT = 1f;
	/** The blade laid back over the shoulder / flat across the view. */
	private static final float SHOULDER = 1.62f, ACROSS = 1.45f;
	/** How far the bumping arm turns in, so the fists meet in the middle. */
	private static final float BUMP_IN = 0.45f;

	/** The lean that brings the fist halfway to a player standing {@code d} blocks away. */
	private static float bumpLean(float d) {
		return (float) Math.asin(Mth.clamp((d / 2 - 0.66f) / 0.68f, -0.2f, 0.6f));
	}

	/** 1 = mine beats theirs, -1 = the other way, 0 = the same (0 rock, 1 paper, 2 scissors). */
	static int result(int mine, int theirs) {
		return mine == theirs ? 0 : (mine - theirs + 3) % 3 == 1 ? 1 : -1;
	}
}
