package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.B;
import com.toast.aurapoints.client.Gestures.Key;

import static com.toast.aurapoints.client.IdleGestures.bodyTrack;
import static com.toast.aurapoints.client.IdleGestures.track;
import static com.toast.aurapoints.client.IdleGestures.v;

/**
 * CLIENT ONLY. The Ultimates' full-body moves (BendingAnimPacket.GESTURE_ULTIMATE; the variant is the index in
 * ability/Ultimates.ORDER), in the same terms as IdleGestures, timed to the server's script for each:
 * 0 Eclipse, 1 Tidal Ascension, 2 Phoenix, 3 Tempest, 4 Permafrost, 5 Overgrowth, 6 Judgement, 7 Tectonic Rift, 8 Sunburst, 9 Blood Moon, 10 Singularity,
 * (11 Last Prism, 12 Sanctum: none), 13 Stopped Clock (timed to the default MAGE_CHRONO_CLOCK_WINDUP_TICKS = 24), (14 Aegis,
 * 15 Forbidden Rite: none), 16 Wild Roll (timed to Elementalist.ROLL_ANIM_TICKS = 28 and the default MAGE_ELEM_WILD_GAP_TICKS = 16:
 * casts at 28, 44, 60).
 */
final class UltimateGestures {

	private UltimateGestures() {
	}

	private static final int[] LENGTH = {40, 45, 120, 125, 76, 60, 56, 50, 150, 50, 100, 0, 0, 54, 0, 0, 72, 0, 0, 34, 0, 48, 34, 34, 26, 46, 26, 26, 30, 20};

	static Key[][] arms(int variant) {
		if (variant < 0 || variant >= LENGTH.length) return null;
		int end = LENGTH[variant];
		return switch (variant) {
			// Eclipse: low and ready, the right hand a blade - a slash at every blink (6, 12, ... 30), high and low in turn
			case 0 -> new Key[][]{
					track().rest(0).at(4, -0.6f, 0.4f, 0.5f)
							.cycle(5, 34, 3, v(-2.2f, -0.6f, 0.3f), v(-0.6f, 0.9f, 0.6f)).at(36, -0.6f, 0.4f, 0.4f).rest(end).done(),
					track().rest(0).at(4, 0.6f, 0, 0.3f).at(34, 0.6f, 0, 0.3f).rest(end).done()};
			// Tidal Ascension: arms rising from the sides as the water lifts you, held high, then hammered down for the wave
			case 1 -> Gestures.both(track().rest(0).at(10, -1.6f, 0.2f, 1.2f).at(16, -2.9f, 0.1f, -0.4f).at(19, -3.0f, 0.1f, -0.35f)
					.hit(23, -0.5f, -0.2f, 0.2f).at(30, -0.4f, 0.3f, 0.9f).at(38, -0.3f, 0.2f, 0.7f).rest(end).done());
			// Phoenix: arms spread like wings, slowly beating, then swept back for the dive
			case 2 -> Gestures.both(track().rest(0).at(6, -0.4f, 0.3f, 1.5f)
					.cycle(8, 100, 10, v(-0.6f, 0.3f, 1.65f), v(-0.2f, 0.3f, 1.25f)).at(104, 0.5f, 0.1f, 0.3f).at(114, 0.5f, 0.1f, 0.3f).rest(end).done());
			// Tempest: both arms up and out, turning slowly as if steering the storm
			case 3 -> Gestures.both(track().rest(0).at(8, -2.6f, 0.2f, -0.7f)
					.cycle(10, 116, 12, v(-2.4f, 0.5f, -0.8f), v(-2.7f, -0.2f, -0.6f), v(-2.5f, 0.1f, -0.9f)).at(118, -1.2f, 0.4f, 1.2f).rest(end).done());
			// Permafrost: hands up, slammed flat on the ground, held there; at the shatter, clenched and thrown up
			case 4 -> Gestures.both(track().rest(0).at(4, -2.8f, 0.1f, -0.3f).hit(8, -0.55f, 0.05f, 0.15f).at(66, -0.55f, 0.05f, 0.15f)
					.at(70, -2.3f, 0.2f, -0.3f).at(73, -2.4f, 0.3f, -0.4f).rest(end).done());
			// Overgrowth: palms raised as the tree grows behind you, held, then lowered
			case 5 -> Gestures.both(track().rest(0).at(6, -0.4f, 0.2f, 0.4f).at(25, -2.6f, 0.3f, -0.55f).at(40, -2.6f, 0.3f, -0.55f).rest(end).done());
			// Judgement: arms spread as you rise, the right one up to the sky pumping at each bolt; both up, then slammed down
			case 6 -> {
				var right = track().rest(0).at(8, -1.0f, 0.2f, 1.2f).at(11, -3.0f, 0.05f, -0.2f);
				for (int k = 0; k < 7; k++) right.at(12 + 4 * k + 1, -2.6f, 0.1f, -0.2f).at(12 + 4 * k + 3, -3.05f, 0.05f, -0.2f);
				yield new Key[][]{
						right.at(43, -3.1f, 0.05f, -0.3f).hit(46, -0.7f, -0.1f, 0.1f).at(50, -0.6f, 0, 0.2f).rest(end).done(),
						track().rest(0).at(8, -1.0f, 0.2f, 1.2f).at(40, -1.0f, 0.2f, 1.1f).at(43, -3.0f, 0.05f, -0.3f).hit(46, -0.7f, -0.1f, 0.1f)
								.at(50, -0.6f, 0, 0.2f).rest(end).done()};
			}
			// Tectonic Rift: fists up, hammered down to the ground and held as the crack runs off, then torn wide apart
			case 7 -> Gestures.both(track().rest(0).at(5, -3.0f, -0.2f, 0.25f).hit(8, -0.5f, -0.25f, 0.15f).at(20, -0.55f, -0.25f, 0.15f)
					.at(26, -0.4f, 0.2f, 1.6f).at(40, -0.35f, 0.2f, 1.55f).rest(end).done());
			// Sunburst: both hands raised to the rising sun, held up swaying gently while it burns, flung out wide at the burst
			// (raised overhead, a negative roll is outward)
			case 8 -> Gestures.both(track().rest(0).at(8, -2.75f, 0.1f, -0.3f).cycle(10, 130, 20, v(-2.8f, 0.1f, -0.25f), v(-2.65f, 0.15f, -0.4f))
					.at(134, -2.9f, 0.05f, -0.2f).hit(140, -0.4f, 0.2f, 1.9f).at(146, -0.35f, 0.2f, 1.85f).rest(end).done());
			// Blood Moon: arms flung wide and low, head thrown back to the red sky in a long howl, then drawn in
			case 9 -> Gestures.both(track().rest(0).at(6, -0.2f, 0.1f, 1.1f).at(10, -0.35f, 0.15f, 1.3f).shake(10, 34, 2, v(-0.35f, 0.15f, 1.3f), v(0.05f, 0, 0.06f), false)
					.at(38, -0.3f, 0.1f, 1.2f).at(44, -0.6f, -0.4f, 0.2f).rest(end).done());
			// Singularity: the right hand thrust at the spot and held there clawed, straining as it pulls; the left braced back.
			// At the collapse the fist is clenched and pulled in to the chest
			case 10 -> new Key[][]{
					track().rest(0).hit(4, -1.65f, -0.05f, 0.05f).shake(6, 84, 2, v(-1.6f, -0.05f, 0.05f), v(0.03f, 0.02f, 0.02f), false)
							.at(86, -1.7f, -0.05f, 0.05f).at(89, -1.1f, -0.7f, 0.1f).at(94, -1.05f, -0.7f, 0.1f).rest(end).done(),
					track().rest(0).at(5, 0.35f, 0, 0.35f).at(86, 0.35f, 0, 0.35f).at(92, -0.3f, 0, 0.2f).rest(end).done()};
			// Stopped Clock, the vampire's time stop (Toast 2026-12-08): side-on, the right hand spread before the face and trembling
			// through the windup, the left hanging loose and out; both swept in across the chest, then flung out wide at the stop
			// and held there, chest out, head back
			case 13 -> new Key[][]{
					track().rest(0).at(6, -2.0f, -0.55f, 0.15f).shake(6, 20, 2, v(-2.0f, -0.55f, 0.15f), v(0.04f, 0.03f, 0.02f), false)
							.at(21, -1.45f, -0.9f, 0.05f).hit(24, -0.5f, 0.25f, 1.95f).shake(24, 44, 3, v(-0.5f, 0.25f, 1.95f), v(0.03f, 0.02f, 0.04f), false)
							.at(46, -0.45f, 0.2f, 1.85f).rest(end).done(),
					track().rest(0).at(6, 0.15f, 0.1f, 0.45f).at(20, 0.2f, 0.1f, 0.5f).at(21, -1.45f, -0.9f, 0.05f).hit(24, -0.5f, 0.25f, 1.95f)
							.at(44, -0.48f, 0.25f, 1.9f).at(46, -0.45f, 0.2f, 1.85f).rest(end).done()};
			// Wild Roll: the left hand holds the tome open before the chest; the right riffles the pages, fast, until the
			// tome slams shut (28); then the right hand is thrust out at every cast (28, 44, 60), the tome held high
			case 16 -> {
				var right = track().rest(0).at(4, -1.3f, 0.5f, 0.2f).cycle(5, 26, 3, v(-1.25f, 0.7f, 0.25f), v(-1.4f, 0.25f, 0.15f));
				for (int k = 0; k < 3; k++) {
					int c = 28 + 16 * k;
					right.at(c - 3, -1.2f, 0.3f, 0.3f).hit(c, -1.7f, -0.1f, 0.05f).at(c + 6, -1.6f, -0.05f, 0.05f);
				}
				yield new Key[][]{
						right.rest(end).done(),
						track().rest(0).at(4, -1.15f, -0.45f, -0.15f).at(26, -1.15f, -0.45f, -0.15f).at(29, -2.2f, -0.3f, -0.2f)
								.at(64, -2.25f, -0.3f, -0.2f).rest(end).done()};
			}
			// Thousand Blades: both fists hauled up out of the ground, then the arms flung wide as the blades stand behind you
			case 19 -> Gestures.both(track().rest(0).at(4, -0.35f, -0.2f, 0.1f).at(12, -2.7f, 0.1f, 0.1f).at(16, -1.5f, 0.3f, 1.3f).at(26, -1.45f, 0.3f, 1.25f).rest(end).done());
			// Sandstorm: both arms swept round low, then thrown up as the storm rises
			case 23 -> Gestures.both(track().rest(0).at(5, -0.3f, 0.5f, 0.3f).at(11, -0.5f, -0.4f, 1.2f).at(17, -2.6f, 0.2f, -0.5f).at(26, -2.5f, 0.2f, -0.6f).rest(end).done());
			// Everywhere at Once: both arms crossed tight, then torn wide open
			case 24 -> Gestures.both(track().rest(0).at(5, -1.35f, -0.85f, 0.1f).at(9, -1.45f, -0.95f, 0.1f).hit(12, -1.25f, 0.5f, 0.9f).at(20, -1.15f, 0.5f, 1.0f).rest(end).done());
			// Shroom Titan: both hands dig into the ground, then haul it up, as the cap lifts you, and spread for balance on top
			case 25 -> Gestures.both(track().rest(0).at(5, -0.5f, -0.15f, 0.15f).at(9, -0.55f, -0.2f, 0.1f).at(24, -2.0f, 0.1f, 0.35f).at(34, -2.7f, 0.2f, 0.4f).at(39, -0.6f, 0.25f, 1.35f).rest(end).done());
			// One More Time: the watch comes out in the left hand and is looked at; the right thumb sets it going
			case 26 -> new Key[][]{
					track().rest(0).at(7, -0.9f, -0.5f, 0.05f).at(11, -1.25f, -0.62f, 0.05f).at(13, -1.1f, -0.62f, 0.05f).at(19, -1.15f, -0.6f, 0.05f).rest(end).done(),
					track().rest(0).at(4, -0.35f, -0.5f, 0.05f).at(8, -1.25f, -0.42f, 0.05f).at(20, -1.25f, -0.42f, 0.05f).rest(end).done()};
			// Wild Hunt: the horn to the mouth, then the arm sent forward
			case 27 -> new Key[][]{
					track().rest(0).at(4, -2.0f, -0.55f, 0.05f).at(13, -2.1f, -0.55f, 0.05f).at(17, -2.7f, 0.1f, 0.2f).at(20, -1.5f, 0, 0.05f).rest(end).done(),
					track().rest(0).at(5, -0.85f, -0.35f, 0.1f).at(20, -0.8f, -0.3f, 0.1f).rest(end).done()};
			// Last Stop: the bundle is swung up from behind and let go over the head; then the hand points down the track
			case 28 -> new Key[][]{
					track().rest(0).at(2, 0.9f, 0.1f, 0.3f).at(4, -2.7f, 0.05f, 0.1f).at(6, -1.2f, -0.05f, 0.05f).at(11, -1.5f, 0, 0.05f).at(24, -1.5f, 0, 0.05f).rest(end).done(),
					track().rest(0).at(2, -1.0f, -0.2f, 0.2f).at(6, 0.6f, 0, 0.35f).at(24, 0.3f, 0, 0.25f).rest(end).done()};
			// Re-entry: down on one hand, then torn off the ground, arms left behind (hidden from tick 10 on)
			case 29 -> Gestures.both(track().rest(0).at(2, -0.45f, -0.15f, 0.15f).at(4, 0.35f, 0, 0.25f).at(12, 0.3f, 0, 0.2f).rest(end).done());
			// House Rules: he is called up with both hands, and the card comes down with them (FateRules.LAID = 30)
			case 21 -> Gestures.both(track().rest(0).at(6, -0.3f, 0.2f, 0.6f).at(18, -1.0f, 0.3f, 1.35f).at(26, -1.1f, 0.3f, 1.5f).hit(30, -0.45f, 0.1f, 0.3f).at(38, -0.45f, 0.1f, 0.3f).rest(end).done());
			// Nothing But Light: the arms drift out and open as you lift off the ground
			case 22 -> Gestures.both(track().rest(0).at(5, -0.5f, -0.4f, 0.1f).at(13, -0.35f, 0.2f, 1.45f).at(26, -0.3f, 0.2f, 1.35f).rest(end).done());
			default -> null;
		};
	}

	static B[] body(int variant) {
		if (variant < 0 || variant >= LENGTH.length) return null;
		int end = LENGTH[variant];
		return switch (variant) {
			case 0 -> bodyTrack().rest(0).at(4, 0.3f, 0.2f, 0, 0.1f, 0.35f, 0.15f).shake(5, 34, 3, IdleGestures.body(0.3f, 0, 0, 0.1f, 0.35f, 0.15f), IdleGestures.body(0, 0.35f, 0, 0, 0, 0), false)
					.at(36, 0.2f, 0, 0, 0.05f, 0.3f, 0.15f).rest(end).done();
			case 1 -> bodyTrack().rest(0).at(10, -0.15f, 0, 0, 0, 0, 0.05f).at(19, -0.2f, 0, 0, 0, 0, 0.05f).hit(23, 0.35f, 0, 0, 0.12f, 0, 0.35f)
					.at(38, 0.3f, 0, 0, 0.1f, 0, 0.35f).rest(end).done();
			case 2 -> bodyTrack().rest(0).at(6, 0.2f, 0, 0, 0, 0, 0.05f).at(12, 0.9f, 0, 0, 0, 0, 0.05f).at(100, 0.9f, 0, 0, 0, 0, 0.05f)
					.at(104, 1.3f, 0, 0, 0, 0, 0.02f).at(114, 1.3f, 0, 0, 0, 0, 0.02f).rest(end).done();
			case 3 -> bodyTrack().rest(0).at(8, -0.1f, 0, 0, 0, 0, 0.1f)
					.shake(10, 116, 12, IdleGestures.body(-0.1f, 0, 0, 0, 0, 0.1f), IdleGestures.body(0, 0.4f, 0.06f, 0, 0, 0), false).at(118, 0.2f, 0, 0, 0, 0, 0.2f).rest(end).done();
			case 4 -> bodyTrack().rest(0).at(4, -0.15f, 0, 0, 0, 0, 0.2f).hit(8, 0.55f, 0, 0, 0.18f, 0.25f, 0.3f).at(66, 0.55f, 0, 0, 0.18f, 0.25f, 0.3f)
					.at(70, -0.2f, 0, 0, 0, 0, 0.25f).rest(end).done();
			case 5 -> bodyTrack().rest(0).at(25, -0.25f, 0, 0, 0, 0, 0.12f).at(40, -0.25f, 0, 0, 0, 0, 0.12f).rest(end).done();
			case 6 -> bodyTrack().rest(0).at(8, -0.2f, 0, 0, 0, 0, 0.1f).at(40, -0.15f, 0.1f, 0, 0, 0, 0.1f).at(43, -0.3f, 0, 0, 0, 0, 0.1f)
					.hit(46, 0.5f, 0, 0, 0, 0, 0.1f).at(50, 0.3f, 0, 0, 0, 0, 0.1f).rest(end).done();
			case 7 -> bodyTrack().rest(0).at(5, -0.2f, 0, 0, 0, 0, 0.3f).hit(8, 0.6f, 0, 0, 0.25f, 0, 0.45f).at(20, 0.58f, 0, 0, 0.24f, 0, 0.45f)
					.at(26, -0.1f, 0, 0, 0.02f, 0, 0.42f).at(40, -0.08f, 0, 0, 0.02f, 0, 0.42f).rest(end).done();
			case 8 -> bodyTrack().rest(0).at(8, -0.22f, 0, 0, 0, 0, 0.15f).at(134, -0.25f, 0, 0, 0, 0, 0.15f).hit(140, 0.1f, 0, 0, 0.03f, 0, 0.3f)
					.at(146, 0.08f, 0, 0, 0.03f, 0, 0.3f).rest(end).done();
			case 9 -> bodyTrack().rest(0).at(6, -0.3f, 0, 0, 0, 0, 0.3f).at(38, -0.32f, 0, 0, 0, 0, 0.3f).at(44, 0.2f, 0, 0, 0.05f, 0, 0.2f).rest(end).done();
			case 10 -> bodyTrack().rest(0).hit(4, 0.15f, 0.15f, 0, 0.03f, 0.35f, 0).at(86, 0.18f, 0.15f, 0, 0.03f, 0.35f, 0).at(90, -0.15f, -0.1f, 0, 0, 0.2f, 0.1f)
					.rest(end).done();
			// turned side-on and a little hunched in the windup; at the stop squared up, leaning back, feet wide
			case 13 -> bodyTrack().rest(0).at(6, 0.1f, 0.35f, 0, 0.02f, 0.15f, 0.12f).at(20, 0.12f, 0.4f, 0, 0.03f, 0.15f, 0.12f)
					.hit(24, -0.32f, 0, 0, 0, 0, 0.32f).at(44, -0.3f, 0, 0, 0, 0, 0.3f).rest(end).done();
			// hunched over the tome while it riffles; at each cast a lean into the thrust
			case 16 -> {
				var b = bodyTrack().rest(0).at(4, 0.15f, 0, 0, 0.02f, 0, 0.08f).at(26, 0.18f, 0, 0, 0.03f, 0, 0.08f);
				for (int k = 0; k < 3; k++) {
					int c = 28 + 16 * k;
					b.hit(c, 0.2f, -0.15f, 0, 0.04f, 0, 0.15f).at(c + 8, 0.05f, 0, 0, 0.01f, 0, 0.12f);
				}
				yield b.rest(end).done();
			}
			case 19 -> bodyTrack().rest(0).at(4, 0.35f, 0, 0, 0.05f, 0, 0.3f).at(12, -0.15f, 0, 0, 0, 0, 0.1f).at(16, -0.2f, 0, 0, 0, 0, 0.15f).at(26, -0.15f, 0, 0, 0, 0, 0.12f).rest(end).done();
			case 23 -> bodyTrack().rest(0).at(5, 0.3f, 0, 0, 0.1f, 0, 0.3f).at(11, 0.2f, 0, 0, 0.05f, 0, 0.2f).at(17, -0.18f, 0, 0, 0, 0, 0.1f).at(26, -0.15f, 0, 0, 0, 0, 0.1f).rest(end).done();
			case 24 -> bodyTrack().rest(0).at(5, 0.35f, 0, 0, 0.08f, 0, 0.25f).at(9, 0.4f, 0, 0, 0.08f, 0, 0.25f).hit(12, -0.2f, 0, 0, 0, 0, 0.1f).at(20, -0.15f, 0, 0, 0, 0, 0.1f).rest(end).done();
			case 25 -> bodyTrack().rest(0).at(5, 0.5f, 0, 0, 0.12f, 0, 0.3f).at(9, 0.55f, 0, 0, 0.14f, 0, 0.3f).at(24, 0.05f, 0, 0, 0.02f, 0, 0.2f).at(34, -0.2f, 0, 0, 0, 0, 0.15f).at(39, -0.08f, 0, 0, 0, 0, 0.12f).rest(end).done();
			case 26 -> bodyTrack().rest(0).at(8, 0.1f, 0, 0, 0.02f, 0, 0.06f).at(20, 0.1f, 0, 0, 0.02f, 0, 0.06f).rest(end).done();
			case 27 -> bodyTrack().rest(0).at(5, -0.2f, 0, 0, 0, 0, 0.1f).at(13, -0.24f, 0, 0, 0, 0, 0.1f).at(19, 0.2f, 0, 0, 0.02f, 0, 0.1f).rest(end).done();
			case 28 -> bodyTrack().rest(0).at(2, -0.2f, -0.5f, 0, 0, -0.2f, 0.06f).at(4, 0.1f, 0.2f, 0, 0.02f, 0.2f, 0.06f).at(6, 0.35f, 0.45f, 0, 0.06f, 0.4f, 0.05f).at(12, 0.1f, 0.15f, 0, 0.02f, 0.25f, 0.05f).at(24, 0.1f, 0.15f, 0, 0.02f, 0.25f, 0.05f).rest(end).done();
			case 29 -> bodyTrack().rest(0).at(2, 0.35f, 0, 0, 0.12f, 0, 0.1f).at(4, -0.1f, 0, 0, 0, 0, 0.02f).at(12, -0.05f, 0, 0, 0, 0, 0.02f).rest(end).done();
			case 21 -> bodyTrack().rest(0).at(18, -0.15f, 0, 0, 0, 0, 0.08f).at(26, -0.18f, 0, 0, 0, 0, 0.08f).hit(30, 0.35f, 0, 0, 0.1f, 0, 0.3f).at(38, 0.33f, 0, 0, 0.1f, 0, 0.3f).rest(end).done();
			case 22 -> bodyTrack().rest(0).at(5, 0.25f, 0, 0, 0.03f, 0, 0.1f).at(13, -0.25f, 0, 0, 0, 0, 0.1f).at(26, -0.22f, 0, 0, 0, 0, 0.1f).rest(end).done();
			default -> null;
		};
	}

	static Key[] head(int variant) {
		if (variant < 0 || variant >= LENGTH.length) return null;
		int end = LENGTH[variant];
		return switch (variant) {
			case 1 -> track().rest(0).at(16, -0.6f, 0, 0).at(19, -0.6f, 0, 0).hit(23, 0.4f, 0, 0).at(38, 0.3f, 0, 0).rest(end).done();
			case 4 -> track().rest(0).hit(8, 0.6f, 0, 0).at(66, 0.6f, 0, 0).at(70, -0.3f, 0, 0).rest(end).done();
			case 5 -> track().rest(0).at(25, -0.4f, 0, 0).at(40, -0.4f, 0, 0).rest(end).done();
			case 6 -> track().rest(0).at(11, -0.7f, 0, 0).at(42, -0.7f, 0, 0).hit(46, 0.5f, 0, 0).rest(end).done();
			case 7 -> track().rest(0).hit(8, 0.5f, 0, 0).at(20, 0.45f, 0, 0).at(26, -0.2f, 0, 0).at(40, -0.1f, 0, 0).rest(end).done();
			case 8 -> track().rest(0).at(10, -0.7f, 0, 0).at(134, -0.7f, 0, 0).hit(140, 0.1f, 0, 0).rest(end).done();
			case 9 -> track().rest(0).at(6, -0.85f, 0, 0).at(38, -0.85f, 0, 0).at(44, 0.35f, 0, 0).rest(end).done();
			// chin down, glaring through the fingers; thrown back at the stop
			case 13 -> track().rest(0).at(6, 0.3f, 0, 0).at(20, 0.35f, 0, 0).hit(24, -0.5f, 0, 0).at(44, -0.45f, 0, 0).rest(end).done();
			// down at the dial, then up at whoever is there
			case 25 -> track().rest(0).at(7, 0.55f, 0, 0).at(17, 0.55f, 0, 0).at(21, -0.05f, 0, 0).rest(end).done();
			// eyes down on the pages, then up to where the spells go
			case 16 -> track().rest(0).at(4, 0.45f, 0, 0).at(26, 0.45f, 0, 0).at(30, -0.05f, 0, 0).at(64, -0.05f, 0, 0).rest(end).done();
			default -> null;
		};
	}
}
