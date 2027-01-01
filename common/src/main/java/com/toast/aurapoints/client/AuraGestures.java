package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.B;
import com.toast.aurapoints.client.Gestures.Key;
import com.toast.aurapoints.network.BendingAnimPacket;

import static com.toast.aurapoints.client.Gestures.aim;
import static com.toast.aurapoints.client.Gestures.b;
import static com.toast.aurapoints.client.Gestures.both;
import static com.toast.aurapoints.client.Gestures.brest;
import static com.toast.aurapoints.client.Gestures.k;
import static com.toast.aurapoints.client.Gestures.rest;

/**
 * CLIENT ONLY. The ability moves of the owner-only auras (BendingAnimPacket.GESTURE_EARTH ...), in the same terms as
 * Gestures: {right arm, left arm} keyframes and body keys, each ending at rest.
 */
final class AuraGestures {

	private AuraGestures() {
	}

	static Key[][] arms(int kind, int variant) {
		if (kind == BendingAnimPacket.GESTURE_EARTH) {
			return switch (variant) {
				// Pillar Lift: the right fist drawn back low, then driven straight up as the pillar bursts out
				case 0 -> new Key[][]{
						{rest(0), k(3, 0.5f, 0, 0.25f), k(6, -2.95f, 0.05f, -0.1f).asHit(), k(12, -2.85f, 0.05f, -0.1f), rest(18)},
						{rest(0), k(3, -0.6f, 0, 0.45f), k(6, 0.25f, 0, 0.3f), rest(18)}};
				// Boulder Toss: from both arms overhead, cocked back an inch, then heaved forward at the aim
				case 1 -> both(k(0, -2.95f, 0, 0.32f), k(2, -3.15f, 0, 0.3f), aim(5, 0.15f, 0, 0.15f), aim(8, 0.3f, 0, 0.15f), rest(14));
				// Quake: both fists swung up high, then hammered down into the ground in front
				// (the ground stops them dead at 7; the shock runs back up the arms, then he pushes himself up off them)
				case 2 -> both(rest(0), k(1.5f, -0.7f, -0.2f, 0.15f), k(4.5f, -3.1f, 0, 0.1f), k(7, -0.5f, -0.2f, 0.1f).asHit(), k(8.5f, -0.78f, -0.14f, 0.18f), k(10.5f, -0.56f, -0.2f, 0.12f),
						k(14, -0.6f, -0.18f, 0.14f), k(18, -0.25f, 0.05f, 0.28f), rest(25));
				// Metal Cable (Ironbound): the right arm flung out at the aim, held while the cable runs, then hauled in past the hip
				case 3 -> new Key[][]{
						{rest(0), k(1.5f, 0.35f, 0.1f, 0.2f), aim(3, -0.05f, 0, 0).asHit(), aim(8, 0, 0, 0), k(12, 0.1f, 0.15f, 0.15f), rest(18)},
						{rest(0), k(3, 0.3f, 0, 0.35f), aim(8, 0.25f, 0.3f, 0), k(12, -0.3f, 0, 0.2f), rest(18)}};
				// Iron Lance: both hands swept up from the sides, then thrown forward, palms out
				case 4 -> both(rest(0), k(2, -1.0f, 0.3f, 1.1f), aim(4.5f, -0.05f, -0.12f, 0).asHit(), aim(9, 0.05f, -0.1f, 0), rest(15));
				// Recall: an open hand held out, then clenched and pulled to the chest
				case 5 -> new Key[][]{
						{rest(0), aim(3, -0.05f, 0, 0), aim(5, 0, 0, 0), k(9, -1.2f, -0.75f, 0.1f), k(13, -1.15f, -0.75f, 0.1f), rest(19)},
						{rest(0), k(3, 0.25f, 0, 0.3f), rest(19)}};
				// Shard Volley: a quick flick of the right hand from the shoulder, short enough to repeat with every tap
				case 6 -> new Key[][]{
						{rest(0), k(1, -2.1f, 0.25f, 0.3f), aim(2.5f, 0.05f, 0, 0), aim(4, 0.2f, -0.1f, 0), rest(8)},
						{rest(0), k(2.5f, 0.3f, 0, 0.2f), rest(8)}};
				// Shard Burst: arms crossed low over the chest, then flung out flat to both sides
				case 7 -> both(rest(0), k(1.5f, -1.0f, -0.8f, 0), k(3.5f, -0.15f, 0.1f, 1.6f).asHit(), k(8, -0.1f, 0.1f, 1.45f), rest(14));
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_LIGHT) {
			return switch (variant) {
				// Radiant Pulse: both hands drawn in to the chest, then flung open wide and up as the light rolls out
				case 0 -> both(rest(0), k(3, -1.3f, -0.85f, 0.1f), k(6, -0.5f, 0.2f, 2.1f), k(12, -0.45f, 0.2f, 2.0f), rest(18));
				// Solar Flash: the right palm thrust at the aim, the left arm thrown up over the eyes
				case 1 -> new Key[][]{
						{rest(0), k(2, -1.3f, -0.35f, 0.2f), aim(4, -0.05f, 0, 0).asHit(), aim(9, 0, 0, 0), rest(14)},
						{rest(0), k(3, -2.0f, -0.95f, 0.1f), k(9, -2.0f, -0.95f, 0.1f), rest(14)}};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_BLOOD) {
			return switch (variant) {
				// Hemorrhage: the right hand clawed high and out, then raked down and across through the lunge
				case 0 -> new Key[][]{
						{rest(0), k(2, -2.5f, 0.3f, -0.6f), k(5, -0.6f, -0.9f, 0.1f).asHit(), k(9, -0.5f, -0.9f, 0.1f), rest(14)},
						{rest(0), k(2, 0.4f, 0, 0.3f), k(5, -0.4f, 0, 0.3f), rest(14)}};
				// Blood Tether: a clawed hand thrust out at the target, held, then dragged back to the chest
				case 1 -> new Key[][]{
						{rest(0), aim(3, -0.05f, 0, 0).asHit(), aim(8, 0, 0, 0), k(12, -1.2f, -0.7f, 0.1f), k(16, -1.15f, -0.7f, 0.1f), rest(22)},
						{rest(0), k(3, 0.3f, 0, 0.35f), rest(22)}};
				// Crimson Sacrifice: the left hand drawn across the right palm, then the right fist clenched and raised
				case 2 -> new Key[][]{
						{rest(0), k(3, -1.3f, -0.4f, 0.05f), k(7, -1.3f, -0.4f, 0.05f), k(11, -2.6f, 0.1f, -0.2f), k(17, -2.55f, 0.1f, -0.2f), rest(24)},
						{rest(0), k(3, -1.2f, -0.2f, 0.05f), k(5, -1.3f, -0.75f, 0.05f), k(7, -1.0f, -0.9f, 0.05f), rest(14)}};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_VOID) {
			return switch (variant) {
				// Void Pull: an open hand thrust out at the aim, then clenched and yanked back past the hip
				case 0 -> new Key[][]{
						{rest(0), aim(3, -0.05f, 0, 0).asHit(), aim(6, 0, 0, 0), k(9, 0.35f, 0.1f, 0.15f).asHit(), k(13, 0.3f, 0.1f, 0.15f), rest(18)},
						{rest(0), k(3, 0.3f, 0, 0.3f), k(9, -0.5f, 0, 0.25f), rest(18)}};
				// Rift Step: arms crossed in front of the chest, then torn apart and out to the sides
				case 1 -> both(rest(0), k(2, -1.4f, -0.9f, 0.05f), k(5, -0.25f, 0.3f, 1.5f).asHit(), k(9, -0.2f, 0.25f, 1.4f), rest(14));
				// Null Orb: both hands cupped at the chest round something, then pushed out at the aim
				case 2 -> both(rest(0), k(3, -1.1f, -0.65f, 0.05f), k(6, -1.15f, -0.65f, 0.05f), aim(9, 0, -0.12f, 0).asHit(), aim(13, 0, -0.1f, 0), rest(18));
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_MAGE) {
			// 5.72.5: the moves that shoot end with the STAFF aimed at the target (the arm a quarter turn below the aim), so the
			// bolt leaves the crystal (Mage.aimedTip); staffAim is that arm offset
			float staffAim = (float) (Math.PI / 2) - com.toast.aurapoints.ability.Mage.STAFF_AIM_TILT;
			return switch (variant) {
				// Arcane Bolt: the staff tipped up, then snapped level at the target, crystal first
				case 0 -> new Key[][]{
						{rest(0), aim(2, staffAim - 0.45f, 0, 0.05f), aim(4, staffAim + 0.06f, 0, 0.05f).asHit(), aim(7, staffAim, 0, 0.05f), rest(11)},
						{rest(0), aim(3, staffAim - 0.35f, 0.4f, 0), aim(7, staffAim - 0.35f, 0.45f, 0), rest(11)}};
				// charged bolt: the staff drawn back over the shoulder, then driven hard at the target with both hands
				case 1 -> new Key[][]{
						{rest(0), k(2, -2.4f, 0.2f, 0.25f), aim(4, staffAim + 0.1f, 0, 0.05f).asHit(), aim(9, staffAim, 0, 0.05f), rest(14)},
						{rest(0), k(2, -0.9f, 0.3f, 0.1f), aim(4, staffAim - 0.35f, 0.45f, 0).asHit(), aim(9, staffAim - 0.35f, 0.45f, 0), rest(14)}};
				// Arcane Barrier (5.75, ticks shared with Mage's book): both forearms forward at once, palms under the open book's
				// covers (no lead-in), held while a page turns, then lifted and clapped in on its covers as it snaps shut (the
				// palms end a book's width apart), held while it sinks away, then down
				case 2 -> both(k(0, -1.3f, -0.18f, 0.05f), k(7, -1.3f, -0.18f, 0.05f), k(9, -1.45f, -0.3f, 0f), k(13, -1.42f, -0.29f, 0f), rest(19));
				// Arcane Ray (5.67): the staff thrust straight up at the sky, held a beat, then swept down at the strike
				case 3 -> new Key[][]{
						{rest(0), k(3, -2.95f, 0.05f, -0.1f), k(6, -3.05f, 0.05f, -0.1f), aim(9, staffAim + 0.1f, 0, 0.05f).asHit(), aim(13, staffAim, 0, 0.05f), rest(18)},
						{rest(0), k(3, -0.45f, 0, 0.35f), k(9, 0.3f, 0, 0.2f), rest(18)}};
				// Arcane Orb release (5.67): from the raised staff, cocked back an inch, then hurled overhand at the aim
				case 4 -> new Key[][]{
						{k(0, -2.9f, 0.1f, 0.2f), k(2, -3.15f, 0.1f, 0.25f), aim(5, 0.1f, 0, 0).asHit(), aim(9, 0, 0, 0), rest(14)},
						{k(0, -0.6f, 0, 0.3f), k(4, 0.4f, 0, -0.2f), rest(14)}};
				// Last Prism (5.67): both hands lift the staff overhead, then bring it down level at the aim (the aim pose follows)
				case 5 -> both(rest(0), k(3, -2.9f, -0.2f, 0.25f), k(6, -3.05f, -0.2f, 0.3f), aim(9, 0, -0.1f, 0), aim(12, 0, -0.08f, 0));
				// Rune Whip crack (5.79.0, Warden.GESTURE_CRACK): the whip flung up over the shoulder, then snapped down past the
				// aim as the lash lands (tick 3), the follow-through easing back up
				case 6 -> new Key[][]{
						{rest(0), k(1, -2.95f, 0.25f, -0.25f), aim(3, staffAim + 0.5f, 0, 0.05f).asHit(), aim(6, staffAim + 0.25f, 0, 0.05f), rest(11)},
						{rest(0), k(1, -0.5f, 0, 0.35f), k(3, 0.25f, 0, 0.3f), rest(11)}};
				// Drag (Warden.GESTURE_DRAG): the same crack, a beat holding the hooked lash out, then both hands yank it back
				// past the hip
				case 7 -> new Key[][]{
						{rest(0), k(1, -2.95f, 0.25f, -0.25f), aim(3, staffAim + 0.4f, 0, 0.05f).asHit(), aim(5, staffAim + 0.35f, 0, 0.05f), k(8, 0.45f, 0.1f, 0.2f).asHit(),
								k(11, 0.4f, 0.1f, 0.2f), rest(16)},
						{rest(0), k(1, -0.5f, 0, 0.35f), k(3, -0.9f, -0.45f, 0.05f), k(5, -1.0f, -0.5f, 0.05f), k(8, 0.35f, 0, 0.25f).asHit(), k(11, 0.3f, 0, 0.25f), rest(16)}};
				// Theft's snatch (5.81.0, BlackMage.GESTURE_SNATCH): the staff drawn back, the free hand thrust out at the victim,
				// clenched round the stolen spell (a beat), then pulled back to the chest
				case 8 -> new Key[][]{
						{rest(0), k(2, -0.55f, 0.1f, 0.35f), k(9, -0.4f, 0.1f, 0.3f), rest(16)},
						{rest(0), aim(3, 0.05f, 0.08f, 0).asHit(), aim(6, 0.1f, 0.08f, 0), k(10, -1.15f, -0.6f, 0.05f), k(12, -1.1f, -0.58f, 0.05f), rest(17)}};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_SPORE) {
			return switch (variant) {
				// Puffball: an underarm lob, the hand swung back past the hip and up after the ball
				case 0 -> new Key[][]{
						{rest(0), k(1.5f, 0.75f, 0, 0.2f), aim(4, -0.15f, 0, 0.05f), aim(7, -0.4f, -0.05f, 0.05f), rest(12)},
						{rest(0), k(3, 0.3f, 0, 0.35f), rest(12)}};
				// Bounce Cap: both palms pat the ground, then spring up off it
				case 1 -> both(rest(0), k(2, -1.5f, 0.1f, 0.2f), k(4, -0.55f, -0.1f, 0.15f).asHit(), k(6, -0.6f, -0.1f, 0.15f), k(9, -1.7f, 0.15f, 0.45f), rest(15));
				// Root Network: the arms close over the head as the ground takes you, and come down once you are out
				case 2 -> both(rest(0), k(3, -0.4f, 0.2f, 0.9f), k(7, -2.95f, 0.1f, 0.18f), k(17, -3.0f, 0.1f, 0.15f), k(21, -0.6f, 0.2f, 1.0f), rest(27));
				// Hijack: the hand hangs over them like a puppeteer's and jerks the strings
				case 3 -> new Key[][]{
						{rest(0), aim(3, -0.35f, 0, 0), aim(5, 0.05f, 0.15f, 0), aim(7, -0.4f, -0.15f, 0), aim(9, 0, 0.1f, 0), aim(12, -0.3f, 0, 0), rest(18)},
						{rest(0), k(4, -1.0f, 0.3f, 0.2f), k(6, -1.25f, 0.3f, 0.2f), k(8, -0.95f, 0.3f, 0.2f), k(12, -1.1f, 0.3f, 0.2f), rest(18)}};
				// Sprout: both palms turned up and slowly raised, as if they lifted what grows
				case 4 -> both(rest(0), k(2.5f, -0.5f, -0.1f, 0.2f), k(8, -1.75f, 0.1f, 0.4f), k(12, -1.85f, 0.15f, 0.45f), rest(18));
				// Pop: a clap in front of the chest, and the hands fly apart
				case 5 -> new Key[][]{
						{rest(0), k(2, -1.35f, 0.35f, 0.2f), k(4, -1.45f, -0.6f, 0).asHit(), k(7, -1.3f, 0.4f, 0.75f), k(9, -1.25f, 0.4f, 0.8f), rest(14)},
						{rest(0), k(2, -1.35f, 0.35f, 0.2f), k(4, -1.45f, -0.6f, 0).asHit(), k(7, -1.3f, 0.4f, 0.75f), k(9, -1.25f, 0.4f, 0.8f), rest(14)}};
				// Trap Cap: low and quick, out of the wrist, so nobody notices
				case 6 -> new Key[][]{
						{rest(0), k(2, -0.35f, -0.35f, 0.05f), k(4, -0.85f, 0.15f, 0.15f), k(6, -0.75f, 0.1f, 0.15f), rest(10)},
						{rest(0), k(3, -0.2f, 0, 0.1f), rest(10)}};
				// Bad Trip: one hand draws a slow spiral out in front, the other keeps the balance
				case 7 -> new Key[][]{
						{rest(0), k(3, -1.6f, -0.35f, 0.1f), k(6, -2.1f, 0.05f, 0.15f), k(9, -1.6f, 0.4f, 0.25f), k(12, -1.1f, 0.05f, 0.15f), k(15, -1.55f, -0.15f, 0.1f), rest(21)},
						{rest(0), k(5, -0.3f, 0.1f, 0.7f), k(14, -0.25f, 0.1f, 0.6f), rest(21)}};
				// Overgrown: arms crossed over the chest while it closes, then the fists down and the chest out
				case 8 -> both(rest(0), k(3, -1.2f, -0.8f, 0.1f), k(9, -1.25f, -0.85f, 0.1f), k(12, -0.2f, 0.1f, 0.55f), k(15, -0.18f, 0.1f, 0.5f), rest(21));
				default -> null;
			};
		}
		return null;
	}

	static B[] body(int kind, int variant) {
		if (kind == BendingAnimPacket.GESTURE_MAGE) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(2, 0.05f, 0.1f, 0, 0.2f, 0), brest(11)};
				case 1 -> new B[]{brest(0), b(2, -0.12f, -0.25f, 0, 0, 0), b(4, 0.2f, 0.2f, 0.03f, 0.35f, 0).asHit(), b(9, 0.15f, 0.15f, 0.02f, 0.35f, 0), brest(14)};
				// Arcane Barrier (5.74.16): lean only, no stride/spread, so the keys never plant the legs - walking and
				// jumping keep their own leg swing while the book is held
				case 2 -> new B[]{b(0, 0.06f, 0, 0, 0, 0), b(7, 0.08f, 0, 0.01f, 0, 0), b(9, 0.1f, 0, 0.02f, 0, 0), b(13, 0.09f, 0, 0.02f, 0, 0), brest(19)};
				case 3 -> new B[]{brest(0), b(3, -0.15f, 0, 0, 0, 0.1f), b(6, -0.18f, 0, 0, 0, 0.1f), b(9, 0.25f, 0.1f, 0.05f, 0.3f, 0).asHit(), b(13, 0.2f, 0.1f, 0.04f, 0.3f, 0), brest(18)};
				case 4 -> new B[]{b(0, -0.1f, 0, 0, 0, 0.05f), b(2, -0.15f, -0.2f, 0, 0, 0.05f), b(5, 0.25f, 0.2f, 0.04f, 0.35f, 0).asHit(), b(9, 0.2f, 0.15f, 0.03f, 0.35f, 0), brest(14)};
				case 5 -> new B[]{brest(0), b(3, -0.15f, 0, 0, 0, 0.12f), b(6, -0.2f, 0, 0, 0, 0.12f), b(9, 0.15f, 0, 0.03f, 0.3f, 0), b(12, 0.12f, 0, 0.02f, 0.3f, 0)};
				case 6 -> new B[]{brest(0), b(1, -0.12f, -0.25f, 0, 0, 0.05f), b(3, 0.22f, 0.2f, 0.03f, 0.35f, 0).asHit(), b(6, 0.15f, 0.15f, 0.02f, 0.3f, 0), brest(11)};
				case 7 -> new B[]{brest(0), b(1, -0.12f, -0.25f, 0, 0, 0.05f), b(3, 0.2f, 0.2f, 0.03f, 0.35f, 0).asHit(), b(5, 0.2f, 0.15f, 0.03f, 0.35f, 0),
						b(8, -0.22f, -0.2f, 0, 0, 0.15f).asHit(), b(11, -0.18f, -0.15f, 0, 0, 0.12f), brest(16)};
				case 8 -> new B[]{brest(0), b(3, 0.18f, -0.2f, 0.02f, 0.3f, 0).asHit(), b(6, 0.18f, -0.2f, 0.02f, 0.3f, 0), b(10, -0.2f, 0.15f, 0, 0, 0.12f), brest(17)};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_EARTH) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(3, 0.3f, -0.2f, 0.1f, 0.3f, 0.15f), b(6, -0.15f, 0.15f, 0, 0.2f, 0.15f), b(12, -0.1f, 0.1f, 0, 0.2f, 0.15f), brest(18)};
				case 1 -> new B[]{b(0, -0.08f, 0, 0.05f, 0, 0.32f), b(2, -0.2f, 0, 0.03f, 0, 0.3f), b(5, 0.35f, 0, 0.06f, 0.35f, 0.2f).asHit(),
						b(8, 0.3f, 0, 0.05f, 0.35f, 0.2f), brest(14)};
				case 2 -> new B[]{brest(0), b(1.2f, 0.12f, 0, 0.1f, 0, 0.2f), b(4.2f, -0.3f, 0, 0, 0, 0.26f), b(7, 0.64f, 0, 0.28f, 0, 0.44f).asHit(), b(8.8f, 0.5f, 0, 0.2f, 0, 0.44f),
						b(11, 0.58f, 0, 0.26f, 0, 0.44f), b(14, 0.54f, 0, 0.24f, 0, 0.42f), b(19, 0.12f, 0, 0.08f, 0, 0.25f), brest(25)};
				case 3 -> new B[]{brest(0), b(1.5f, -0.05f, -0.25f, 0, 0, 0.05f), b(3, 0.18f, 0.25f, 0.03f, 0.3f, 0).asHit(), b(8, 0.15f, 0.2f, 0.03f, 0.3f, 0), b(12, -0.12f, -0.15f, 0, 0.2f, 0.05f), brest(18)};
				case 4 -> new B[]{brest(0), b(2, -0.15f, 0, 0, 0, 0.2f), b(4.5f, 0.25f, 0, 0.04f, 0.3f, 0.1f).asHit(), b(9, 0.2f, 0, 0.03f, 0.3f, 0.1f), brest(15)};
				case 5 -> new B[]{brest(0), b(3, 0.15f, 0.15f, 0.02f, 0.3f, 0), b(9, -0.12f, -0.15f, 0, 0.1f, 0), b(13, -0.1f, -0.12f, 0, 0.1f, 0), brest(19)};
				case 6 -> new B[]{brest(0), b(1, -0.04f, -0.18f, 0, 0, 0.05f), b(2.5f, 0.1f, 0.2f, 0.02f, 0.2f, 0), b(4, 0.08f, 0.15f, 0.02f, 0.2f, 0), brest(8)};
				case 7 -> new B[]{brest(0), b(1.5f, 0.3f, 0, 0.1f, 0, 0.15f), b(3.5f, -0.12f, 0, 0.03f, 0, 0.3f).asHit(), b(8, -0.08f, 0, 0.02f, 0, 0.3f), brest(14)};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_LIGHT) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(3, 0.15f, 0, 0.05f, 0, 0.1f), b(6, -0.2f, 0, 0, 0, 0.25f), b(12, -0.15f, 0, 0, 0, 0.25f), brest(18)};
				case 1 -> new B[]{brest(0), b(2, -0.05f, -0.2f, 0, 0, 0), b(4, 0.15f, 0.2f, 0.02f, 0.3f, 0).asHit(), b(9, 0.12f, 0.15f, 0.02f, 0.3f, 0), brest(14)};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_BLOOD) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(2, -0.05f, -0.3f, 0, 0, 0), b(5, 0.4f, 0.35f, 0.08f, 0.45f, 0).asHit(), b(9, 0.35f, 0.3f, 0.06f, 0.45f, 0), brest(14)};
				case 1 -> new B[]{brest(0), b(3, 0.15f, 0.1f, 0.02f, 0.3f, 0), b(8, 0.15f, 0.1f, 0.02f, 0.3f, 0), b(12, -0.1f, -0.1f, 0, 0.2f, 0), brest(22)};
				case 2 -> new B[]{brest(0), b(3, 0.15f, 0, 0.03f, 0, 0.1f), b(7, 0.2f, 0, 0.04f, 0, 0.1f), b(11, -0.15f, 0, 0, 0, 0.25f), b(17, -0.12f, 0, 0, 0, 0.25f), brest(24)};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_VOID) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(3, 0.15f, 0.1f, 0.02f, 0.3f, 0), b(9, -0.15f, -0.2f, 0, 0.2f, 0), brest(18)};
				case 1 -> new B[]{brest(0), b(2, 0.2f, 0, 0.05f, 0, 0.1f), b(5, -0.1f, 0, 0, 0, 0.3f), brest(14)};
				case 2 -> new B[]{brest(0), b(3, -0.05f, 0, 0, 0, 0.1f), b(9, 0.2f, 0, 0.03f, 0.3f, 0).asHit(), b(13, 0.18f, 0, 0.03f, 0.3f, 0), brest(18)};
				default -> null;
			};
		}
		if (kind == BendingAnimPacket.GESTURE_SPORE) {
			return switch (variant) {
				case 0 -> new B[]{brest(0), b(1.5f, 0.15f, -0.25f, 0.02f, 0.25f, 0), b(4, 0.05f, 0.25f, 0, 0.35f, 0), b(7, -0.08f, 0.2f, 0, 0.3f, 0), brest(12)};
				case 1 -> new B[]{brest(0), b(2, 0.1f, 0, 0.03f, 0, 0.1f), b(4, 0.45f, 0, 0.18f, 0.2f, 0.2f).asHit(), b(6, 0.42f, 0, 0.17f, 0.2f, 0.2f), b(9, -0.1f, 0, 0, 0, 0.12f), brest(15)};
				case 2 -> new B[]{brest(0), b(3, 0.15f, 0, 0.06f, 0, 0.1f), b(7, 0, 0, 0, 0, 0), b(17, 0, 0, 0, 0, 0), b(21, 0.12f, 0, 0.08f, 0, 0.2f), brest(27)};
				case 3 -> new B[]{brest(0), b(3, -0.08f, 0.15f, 0, 0.2f, 0.05f), b(7, -0.1f, -0.08f, 0, 0.2f, 0.05f), b(12, -0.08f, 0.08f, 0, 0.2f, 0.05f), brest(18)};
				case 4 -> new B[]{brest(0), b(2.5f, 0.2f, 0, 0.06f, 0, 0.15f), b(8, -0.12f, 0, 0, 0, 0.18f), b(12, -0.14f, 0, 0, 0, 0.18f), brest(18)};
				case 5 -> new B[]{brest(0), b(2, -0.08f, 0, 0, 0, 0.1f), b(4, 0.22f, 0, 0.05f, 0.2f, 0.1f).asHit(), b(7, -0.12f, 0, 0, 0.15f, 0.15f), b(9, -0.1f, 0, 0, 0.15f, 0.15f), brest(14)};
				case 6 -> new B[]{brest(0), b(2, 0.15f, 0.12f, 0.03f, 0.15f, 0), b(4, 0.28f, -0.1f, 0.08f, 0.25f, 0), b(6, 0.24f, -0.08f, 0.06f, 0.25f, 0), brest(10)};
				case 7 -> new B[]{brest(0), b(3, 0.05f, 0.1f, 0.02f, 0.2f, 0.05f), b(6, -0.06f, 0, 0, 0.2f, 0.05f), b(9, 0.02f, -0.15f, 0.02f, 0.2f, 0.05f), b(12, 0.12f, 0, 0.04f, 0.2f, 0.05f), b(15, 0.04f, 0.1f, 0.02f, 0.2f, 0.05f), brest(21)};
				case 8 -> new B[]{brest(0), b(3, 0.3f, 0, 0.08f, 0, 0.15f), b(9, 0.35f, 0, 0.1f, 0, 0.18f), b(12, -0.12f, 0, 0.03f, 0, 0.28f), b(15, -0.1f, 0, 0.03f, 0, 0.28f), brest(21)};
				default -> null;
			};
		}
		return null;
	}
}
