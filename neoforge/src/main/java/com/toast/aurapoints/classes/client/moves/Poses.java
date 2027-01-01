package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The poses as numbers. Degrees; the player faces -z, their right is +x, y is up, a rotation is Rz * Ry * Rx.
 * So: an arm with x = 90 points forward, 180 up; the right arm goes out with +z, the left with -z; the upper body leans forward
 * with -x and turns left with +y; a leg kicks forward with +x. Shifts are model pixels.
 */
final class Poses {
	private Poses() {
	}

	/** Whole body (3), its shift (3), upper body (3), head (3), right leg (3), left leg (3), right arm (3), left arm (3). */
	static final int BODY = 0, POS = 3, UPPER = 6, HEAD = 9, LEG_R = 12, LEG_L = 15, ARM_R = 18, ARM_L = 21, N = 24;

	static float[] p(float bx, float by, float bz, float py, float pz, float ux, float uy, float uz, float lrx, float lrz, float llx, float llz,
					 float arx, float ary, float arz, float alx, float aly, float alz) {
		return new float[]{bx, by, bz, 0, py, pz, ux, uy, uz, 0, 0, 0, lrx, 0, lrz, llx, 0, llz, arx, ary, arz, alx, aly, alz};
	}

	static float[] head(float[] p, float x, float y, float z) {
		p[HEAD] = x;
		p[HEAD + 1] = y;
		p[HEAD + 2] = z;
		return p;
	}

	static final float[] REST = p(0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, -1, 0, 0, 5, 0, 0, -5);
	/** The fighting stance: side on, left foot in front, both fists up. */
	static final float[] STANCE = p(0, 0, 0, -0.6f, 0, -7, -20, 0, -18, 6, 18, -4, 96, 46, 10, 92, -4, -6);
	/** Both forearms in front of the face. */
	static final float[] GUARD = p(0, 0, 0, -1, 0, -11, 0, 0, -12, 7, 15, -6, 126, 38, 0, 120, -40, 0);
	static final float[] PARRY = p(0, 0, 0, -1.2f, 0, -4, 34, 0, -18, 8, 20, -6, 92, 24, 26, 104, 46, -34);
	/** Arms straight up under the load. */
	static final float[] CARRY = p(0, 0, 0, -0.3f, 0, 5, 0, 0, -4, 5, 4, -5, 174, 0, 9, 174, 0, -9);
	/** Under a low ceiling: in front of the chest, like a tray. */
	static final float[] CRADLE = p(0, 0, 0, -0.5f, 0, 9, 0, 0, -5, 5, 5, -5, 72, -8, 0, 72, 8, 0);
	static final float[] CHARGE = p(0, 0, 0, -1.4f, 0.8f, 19, 0, 0, -26, 6, 24, -5, 198, 0, 11, 198, 0, -11);
	/** On the back across somebody's hands: everything hangs. */
	static final float[] HELD = head(p(0, 0, 0, 0, 0, 0, 0, 0, -14, 6, -8, -7, -46, 0, 34, -38, 0, -40), 24, 0, 0);
	static final float[] FLY = head(p(0, 0, 0, 0, 0, 0, 0, 0, -8, 8, 10, -8, 158, 0, 30, 146, 0, -34), 34, 0, 0);
	static final float[] STUN = head(p(0, 0, 0, -1, 0, -16, 0, 0, -8, 9, 10, -9, 14, 0, 14, 10, 0, -16), -20, 0, 0);
	static final float[] PRONE = p(0, 0, 0, 0, 0, 0, 0, 0, 6, 12, -4, -10, 18, 0, 72, 24, 0, -64);
	/** Down: flat on the belly, one hand reaching ahead. */
	static final float[] DOWN = head(p(0, 0, 0, 0, 0, 0, 0, 0, -4, 6, 5, -7, 166, 0, 10, 24, 0, -26), 26, 0, 0);

	/** One move: keys in ticks. A key marked as a hit is reached at full speed and stops dead. */
	record Clip(float[] times, float[][] keys, boolean[] hits) {
	}

	private static Clip clip(int hit, Object... parts) {
		int n = parts.length / 2;
		float[] t = new float[n];
		float[][] k = new float[n][];
		boolean[] h = new boolean[n];
		for (int i = 0; i < n; i++) {
			t[i] = ((Number) parts[i * 2]).floatValue();
			k[i] = (float[]) parts[i * 2 + 1];
			h[i] = i == hit;
		}
		return new Clip(t, k, h);
	}

	private static final Clip JAB = clip(1, 0, p(0, 0, 0, -0.6f, 0.4f, -6, -6, 0, -18, 6, 18, -4, 104, 46, 6, 74, -14, -16),
			1.2, p(0, 0, 0, -0.9f, -1.6f, -12, -44, 0, -26, 6, 28, -4, 108, 62, 4, 94, 44, 0), 2.6, p(0, 0, 0, -0.9f, -1.4f, -11, -42, 0, -25, 6, 27, -4, 108, 60, 4, 93, 42, 0), 7, STANCE);
	private static final Clip CROSS = clip(1, 0, p(0, 0, 0, -0.8f, 0.4f, -6, -34, 0, -22, 6, 18, -4, 78, 20, 26, 98, 10, -8),
			1.3, p(0, 0, 0, -1.4f, -2.6f, -19, 46, 0, -38, 5, 30, -4, 96, -46, 0, 112, -62, -8), 3.2, p(0, 0, 0, -1.4f, -2.4f, -18, 44, 0, -37, 5, 29, -4, 95, -44, 0, 112, -60, -8), 8, STANCE);
	private static final Clip HEAVY = clip(2, 0, STANCE, 1.2, p(0, -28, 0, -1.6f, 0, -6, -26, 0, -30, 12, 12, -4, 50, 0, 50, 92, 10, -10),
			2.9, p(0, 66, 0, 0.4f, -1.5f, 2, -34, 26, 18, 92, 0, -4, -34, 0, 48, 66, 0, -64), 4.6, p(0, 84, 0, 0.4f, -1.5f, 0, -40, 24, 24, 84, 0, -4, -40, 0, 54, 60, 0, -70),
			8, p(0, 50, 0, -0.8f, -0.5f, -8, -20, 6, 30, 26, -4, -6, 40, 20, 20, 80, 0, -24), 13, STANCE);
	private static final Clip UPPERCUT = clip(2, 0, STANCE, 2.4, p(0, -18, 0, -4.4f, 0, -40, -26, 0, 34, 10, 40, -10, -42, 0, 14, 74, 0, -10),
			4.1, p(0, 24, 0, 2.6f, -2, 12, 30, 0, -34, 4, 30, -5, 172, -20, 4, -28, 0, -26), 7.5, p(0, 34, 0, 3.4f, -1.5f, 15, 32, 0, -26, 5, 36, -6, 176, -18, 4, -34, 0, -30),
			12, p(0, 10, 0, -2.4f, 0, -16, 0, 0, 14, 8, 22, -8, 70, 10, 20, 40, 0, -20), 17, STANCE);
	private static final Clip SPIN = clip(2, 0, STANCE, 2.2, p(0, -96, 0, -2.2f, 0, -14, -30, 0, 14, 6, 10, -6, 60, 30, 0, 70, -30, 0),
			4.1, p(0, -186, 0, 0.3f, -1.5f, -46, -18, 0, -96, 6, 6, -4, 30, 0, 44, -10, 0, -40), 7, p(0, -204, 0, 0.3f, -1.5f, -42, -24, 0, -92, 8, 5, -4, 26, 0, 52, -14, 0, -46),
			11.5, p(0, -318, 0, -1.4f, 0, -14, -20, 0, -20, 10, 12, -8, 60, 20, 24, 60, 0, -24), 15, p(0, -360, 0, -0.6f, 0, -7, -20, 0, -18, 6, 18, -4, 96, 46, 10, 92, -4, -6), 18,
			p(0, -360, 0, -0.6f, 0, -7, -20, 0, -18, 6, 18, -4, 96, 46, 10, 92, -4, -6));
	private static final Clip FLYING = clip(1, 0, p(0, 0, 0, -1, 0, -22, 0, 0, 30, 5, -30, -5, 40, 0, 20, 20, 0, -20),
			2.2, p(34, 10, 0, 1.5f, 0, -4, -24, 0, 62, 2, 16, -12, -52, 0, 40, 74, 0, -26), 9, p(30, 12, 0, 1.2f, 0, -8, -26, 0, 62, 2, 26, -14, -58, 0, 46, 66, 0, -34), 11, p(4, 6, 0, -3, 0, -34, -8, 0, 40, 8, 6, -8, -20, 0, 46, 40, 0, -44), 14, STANCE);
	private static final Clip AXE = clip(9, 0, p(0, 0, 0, 0, 0, -10, 0, 0, 40, 4, -6, -4, 40, 0, 40, 40, 0, -40), 3.5, p(14, 0, 0, 1, 0, 6, 8, 0, 142, 2, -16, -4, -26, 0, 62, 26, 0, -74), 40, p(10, 0, 0, 1, 0, 2, 8, 0, 148, 2, -12, -4, -34, 0, 70, 20, 0, -82));
	private static final Clip AXE_LAND = clip(1, 0, p(4, 0, 0, 0, 0, -6, 6, 0, 118, 2, -8, -4, -20, 0, 60, 30, 0, -70),
			1.1, p(0, 0, 0, -4, -1, -48, 10, 0, 34, 4, -34, -8, -58, 0, 34, -40, 0, -40), 5, p(0, 0, 0, -3.6f, -1, -42, 10, 0, 32, 4, -32, -8, -48, 0, 36, -30, 0, -42), 12, STANCE);
	private static final Clip TAKEDOWN = clip(2, 0, p(0, 0, 0, -2, 0, -20, 0, 0, 20, 5, -20, -5, 60, 20, 20, 60, -20, -20), 2.6, p(0, 0, 0, -1, -2, -24, 0, 0, 30, 5, -26, -5, 96, 20, 24, 92, -22, -24),
			5, p(0, 0, 0, -0.5f, 0, 14, 12, 0, 8, 8, -22, -8, 100, 62, 0, 84, -58, 0), 9, p(0, 14, 0, -2, 1, 16, 18, 0, 14, 10, -24, -9, 96, 60, 0, 80, -54, 0),
			14, p(0, 20, 0, -4.8f, 0, -36, 16, 0, 44, 10, -20, -8, 62, 30, 0, 56, -28, 0), 20, REST);
	private static final Clip REACH = clip(1, 0, p(0, 0, 0, 0, 0, -4, 0, 0, -6, 3, 6, -3, 50, 0, 20, 50, 0, -20), 2.2, p(0, 0, 0, -1.4f, -1.5f, -26, 0, 0, -26, 4, 22, -4, 88, -6, 16, 88, 6, -16),
			4.4, p(0, 0, 0, -1.2f, -1, -22, 0, 0, -24, 4, 20, -4, 84, 26, 0, 84, -26, 0), 8, REST);
	private static final Clip LIFT = clip(3, 0, p(0, 0, 0, -2, -1, -44, 0, 0, 26, 8, 14, -8, 74, 4, 8, 74, -4, -8), 2, p(0, 0, 0, -4.2f, 0, -40, 0, 0, 40, 9, 30, -9, 66, 10, 0, 66, -10, 0),
			5, p(0, 0, 0, -1.5f, 0, -4, 0, 0, 10, 8, 4, -8, 128, 0, 8, 128, 0, -8), 7, p(0, 0, 0, 0.4f, 0, 11, 0, 0, -4, 6, 4, -6, 180, 0, 9, 180, 0, -9), 9, CARRY);
	private static final Clip THROW = clip(1, 0, p(0, 0, 0, -1, 1, 20, 0, 0, -30, 6, 28, -5, 200, 0, 11, 200, 0, -11), 1.5, p(0, 0, 0, -1.6f, -3, -36, 0, 0, -44, 5, 40, -5, 92, 0, 14, 92, 0, -14),
			4, p(0, 0, 0, -1.8f, -3, -44, 6, 0, -40, 5, 38, -5, 48, 0, 18, 44, 0, -18), 11, REST);
	private static final Clip SLAM = clip(1, 0, p(0, 0, 0, 1, 0, 14, 0, 0, 16, 8, 16, -8, 190, 0, 10, 190, 0, -10), 1.4, p(0, 0, 0, -5, -1, -64, 0, 0, 52, 12, 40, -12, 60, 4, 6, 60, -4, -6),
			7, p(0, 0, 0, -4.6f, -1, -58, 0, 0, 50, 12, 38, -12, 54, 6, 8, 54, -6, -8), 14, REST);
	private static final Clip PUT = clip(9, 0, p(0, 0, 0, 0, 0, 0, 0, 0, 0, 4, 0, -4, 130, 0, 8, 130, 0, -8), 3.4, p(0, 0, 0, -4, -1, -44, 0, 0, 36, 9, 26, -9, 62, 0, 8, 62, 0, -8), 5, p(0, 0, 0, -3.6f, -0.8f, -40, 0, 0, 33, 9, 24, -9, 52, 0, 20, 52, 0, -20), 9, REST);
	private static final Clip CATCH = clip(1, 0, p(0, 0, 0, 0, 0, 4, 0, 0, -10, 6, 10, -6, 130, 0, 20, 130, 0, -20), 1.6, p(0, 0, 0, -3.6f, 1.5f, 18, 0, 0, -30, 9, 34, -9, 118, 8, 6, 118, -8, -6),
			5, p(0, 0, 0, -3, 1, 14, 0, 0, -22, 9, 28, -9, 146, 2, 8, 146, -2, -8), 10, CARRY);
	private static final Clip PARRYING = clip(1, 0, GUARD, 1, PARRY, 3.5, PARRY, 9, GUARD);
	private static final Clip BLOCK = clip(1, 0, GUARD, 1, p(0, 0, 0, -2, 1.8f, 6, 0, 0, -22, 8, 20, -7, 134, 46, 0, 130, -48, 0), 6, GUARD);
	private static final Clip WALL_KICK = clip(1, 0, p(0, 0, 0, 0, 0, -20, 0, 0, 80, 10, 60, -10, 60, 0, 30, 60, 0, -30), 1.5, p(-10, 0, 0, 0, 0, 6, 0, 0, -46, 6, -20, -6, 150, 0, 30, 150, 0, -30), 5, p(0, 0, 0, 0, 0, -8, 0, 0, 24, 6, -18, -6, 80, 0, 50, 80, 0, -50), 9, REST);
	private static final Clip ARROW = clip(1, 0, p(0, 0, 0, 0, 0.5f, 10, -34, 0, -20, 5, 16, -5, 204, 0, 20, 90, 0, -10), 1.4, p(0, 0, 0, -1, -2, -26, 38, 0, -34, 5, 26, -5, 84, -20, 0, -20, 0, -24), 4, p(0, 0, 0, -1, -2, -26, 40, 0, -34, 5, 26, -5, 60, -24, 0, -26, 0, -26), 9, REST);

	// ---- Freerunner (the slide is laid back and the roll is turned over by RunnerBody; the wall run is for a wall on the right)
	private static final float[] SLID = p(0, 0, 0, 0, 0, -28, 14, 0, 4, 6, 44, -16, -58, 0, 34, 62, 0, -52);
	private static final Clip SLIDE = clip(9, 0, p(0, 0, 0, 0, 0, -14, 0, 0, 20, 5, -10, -5, 10, 0, 30, 40, 0, -30), 2.5, SLID, 14, SLID, 20, REST);
	private static final Clip SLIDE_KICK = clip(1, 0, p(0, 0, 0, 0, 0, -40, -10, 0, 34, 6, 30, -14, -50, 0, 34, 50, 0, -46), 2, p(0, 0, 0, 0, 0, -20, 20, 0, 24, -2, 14, -20, -66, 0, 44, 30, 0, -70),
			5, p(0, 0, 0, 0, 0, -22, 20, 0, 22, -2, 16, -20, -64, 0, 44, 32, 0, -68), 11, SLID);
	private static final Clip VAULT = clip(9, 0, p(0, 0, 0, 0, 0, -20, 0, 0, 40, 5, -14, -5, 100, 0, 10, 100, 0, -20), 2.4, p(-24, 0, 16, 0, 0, -26, 10, 0, 74, 34, 56, 24, 62, 0, 6, 70, 0, -60),
			6, p(-14, 0, 20, 0, 0, -14, 16, 0, 70, 40, 62, 30, 6, 0, 10, 40, 0, -80), 11, REST);
	private static final float[] ALONG = p(6, 0, 20, 0, 0, -12, 0, -6, 0, 3, 0, -3, 70, 0, 46, -20, 0, -66);
	private static final Clip WALL_RUN = clip(9, 0, p(0, 0, 0, 0, 0, -6, 0, 0, 0, 3, 0, -3, 30, 0, 20, 30, 0, -20), 2.5, ALONG, 14, ALONG, 20, REST);
	private static final Clip ROLL = clip(9, 0, p(0, 0, 0, 0, 0, -30, 0, 0, 50, 5, 30, -5, 100, 0, 10, 100, 0, -10), 2.5, p(0, 0, 0, 0, 0, -58, 0, 0, 104, 8, 96, -8, 74, 40, 0, 74, -40, 0),
			8, p(0, 0, 0, 0, 0, -50, 0, 0, 92, 8, 70, -8, 66, 36, 0, 66, -36, 0), 12, REST);
	/** To the right (RunnerBody mirrors it for the left): off the left foot, a long low reach, caught on the right one. */
	private static final Clip STEP_DASH = clip(1, 0, p(0, 0, -4, -1.6f, 0, -12, -8, 0, 16, 10, 8, -26, 44, 20, 14, 30, 0, -30), 1.4, p(0, 0, -17, -0.6f, 0, -14, -14, -6, 28, 18, -6, -46, 38, 24, 6, 14, 0, -78),
			4.4, p(0, 0, -5, -2.6f, 0, -16, -6, 8, 8, 34, 8, -18, 18, 0, 44, 34, 0, -40), 8, REST);
	/** Backwards: hips first, the feet and hands trail in front, down into a crouch. */
	static final Clip STEP_BACK = clip(1, 0, p(0, 0, 0, -1.6f, 0, -16, 0, 0, 14, 5, 20, -5, 36, 0, 16, 36, 0, -16), 1.4, p(9, 0, 0, -0.4f, 1, -32, 0, 0, 42, 6, 26, -8, 78, 0, 22, 66, 0, -26),
			4.4, p(0, 0, 0, -3.2f, 0.5f, -24, 8, 0, -20, 8, 26, -8, 40, 8, 26, 54, -8, -20), 8, REST);
	/** A side kick through the air, the right foot first; RunnerBody lays the body back behind it. */
	private static final Clip FLOW_KICK = clip(1, 0, p(0, 16, 0, -1.4f, 0, -20, -26, 0, 44, 10, -14, -5, 70, 10, 10, 60, 0, -24), 1.9, p(0, 76, 0, 2, -1, 0, -34, 20, 12, 84, 18, -38, -24, 0, 56, 84, 0, -34),
			8, p(0, 82, 0, 2, -1, -2, -38, 18, 10, 80, 22, -34, -32, 0, 62, 74, 0, -40), 11, p(0, 40, 0, -2, 0, -16, -16, 4, 20, 24, 6, -10, 30, 10, 34, 60, 0, -26), 15, REST);
	/** Both feet on the chest, tucked up for the flip (the turn itself is RunnerBody's), down on bent knees. */
	private static final Clip FINISH_KICKOFF = clip(1, 0, p(0, 0, 0, -2.4f, 0, -28, 0, 0, 34, 6, 10, -6, 56, 0, 16, 56, 0, -16), 2.7, p(0, 0, 0, 0, 0, 10, 0, 0, 88, 5, 80, -5, -26, 0, 52, -26, 0, -52),
			5, p(0, 0, 0, 0, 0, -6, 0, 0, 52, 5, 42, -5, 130, 0, 30, 130, 0, -30), 8, p(0, 0, 0, 0, 0, -46, 0, 0, 106, 7, 100, -7, 72, 24, 0, 72, -24, 0),
			13, p(0, 0, 0, -3.4f, 0, -26, 0, 0, 20, 10, -10, -10, 30, 0, 50, 30, 0, -50), 18, REST);
	// ---- Loot Goblin
	private static final Clip PICKPOCKET = clip(9, 0, REST, 6, p(0, 0, 0, -2.4f, 0, -30, 10, 0, 18, 6, 34, -6, 62, 10, 6, -20, 0, -24), 50, p(0, 0, 0, -3, -1.5f, -36, 22, 0, 16, 6, 38, -6, 78, 6, 2, -28, 0, -28), 60, REST);
	private static final Clip CAUGHT = clip(1, 0, p(0, 0, 0, -2, 0, -20, 10, 0, 10, 6, 20, -6, 60, 0, 10, 0, 0, -20), 2, p(16, 0, 0, 0, 1, 18, 0, 0, 34, 12, -14, -12, 150, 0, 44, 146, 0, -48),
			8, p(12, 0, 0, -1, 1, 14, 0, 0, 24, 12, -10, -12, 140, 0, 50, 136, 0, -54), 16, REST);
	private static final Clip SLAP = clip(1, 0, p(0, 0, 0, -0.5f, 0, -4, -40, 0, -10, 5, 14, -5, 84, -20, 74, 10, 0, -16), 1.6, p(0, 0, 0, -1, -1.5f, -16, 44, 0, -22, 5, 20, -5, 92, 62, 0, -16, 0, -26),
			4, p(0, 0, 0, -1, -1.5f, -16, 56, 0, -22, 5, 20, -5, 84, 78, 0, -18, 0, -28), 10, REST);
	/** A long arm in, a grip, and yanked back past the hip, then held up to look at. */
	private static final Clip DISARM = clip(1, 0, p(0, 0, 0, -0.8f, 0.8f, -4, -34, 0, -12, 6, 18, -5, 44, -24, 40, 36, 0, -24),
			2, p(0, 0, 0, -2, -3, -26, 38, 0, -34, 5, 34, -5, 92, -34, 0, -26, 0, -34), 4.2, p(0, 0, 0, -1.6f, 1.6f, 4, -42, 0, -18, 7, 22, -6, 20, -20, 40, 30, 0, -30),
			8, head(p(0, 0, 0, -0.6f, 0.6f, 4, -18, 0, -8, 6, 12, -6, 128, 0, 22, 14, 0, -20), 8, 0, 0), 14, REST);
	/** Underhand: the arm swings down past the leg and lets go in front of the face. */
	private static final Clip TRINKET_TOSS = clip(2, 0, p(0, 0, 0, -0.8f, 0.4f, -6, -16, 0, -12, 5, 14, -5, 20, 0, 14, 34, 0, -20), 1.1, p(0, 0, 0, -2.2f, 1, -18, -34, 0, -20, 6, 28, -6, -56, 0, 14, 66, 0, -18),
			2.4, p(0, 0, 0, -0.6f, -2, 2, 22, 0, -30, 5, 28, -5, 124, -8, 6, -18, 0, -26), 5, p(0, 0, 0, -0.4f, -1.6f, 6, 28, 0, -26, 5, 24, -5, 158, -4, 8, -22, 0, -28), 12, REST);
	/** Down on one knee and round with the long leg, from the right to the left, close over the ground. */
	private static final Clip FINISH_SWIPE = clip(2, 0, p(0, 0, 0, -0.6f, 0, -10, -14, 0, -10, 6, 14, -6, 60, 20, 20, 50, -10, -24),
			1.5, p(0, -72, 0, -0.8f, 0, -30, -26, 0, 54, 14, -56, -6, 50, 0, 50, 64, 0, -44), 3.1, p(0, 14, 0, -1, -1, -16, 24, 0, 72, 2, -62, -6, -34, 0, 58, 44, 0, -66),
			6, p(0, 104, 0, -1, -0.6f, -18, 34, 0, 68, -2, -60, -6, -44, 0, 66, 30, 0, -78), 10.5, p(0, 52, 0, -0.8f, 0, -22, 10, 0, 34, 6, -30, -8, 20, 0, 36, 30, 0, -40), 18, REST);
	// ---- Monster Hunter: a hand over the eyes, the weapon low / wound up over the right shoulder / a wide cut from right to left / stone along the blade
	private static final float[] LOOKING = head(p(0, 0, 0, -0.6f, 0, -14, -16, 0, -14, 6, 16, -6, 34, 10, 14, 142, -44, 0), -4, 0, 0);
	private static final float[] WOUND_UP = p(0, 0, 0, -1.8f, 1, 8, -46, 0, -26, 7, 26, -6, 168, -14, 34, 118, -74, 0);
	private static final Clip STUDY = clip(9, 0, REST, 4, LOOKING, 30, LOOKING, 34, REST);
	private static final Clip BIG_CHARGE = clip(9, 0, REST, 6, WOUND_UP, 18, p(0, 0, 0, -2.4f, 1.4f, 12, -56, 0, -30, 8, 28, -7, 178, -16, 38, 124, -80, 0), 70, p(0, 0, 0, -2.4f, 1.4f, 12, -56, 0, -30, 8, 28, -7, 178, -16, 38, 124, -80, 0));
	private static final Clip BIG_SWING = clip(1, 0, WOUND_UP, 2, p(0, 0, 0, -2.6f, -2.4f, -24, 14, 0, -34, 7, 34, -6, 92, 6, 12, 90, -40, 0), 4, p(0, 0, 0, -2.8f, -2.2f, -26, 62, 0, -34, 7, 32, -6, 70, 34, 0, 40, 0, -44),
			8, p(0, 0, 0, -2.6f, -2, -22, 66, 0, -32, 7, 30, -6, 62, 38, 0, 30, 0, -48), 15, REST);
	private static final float[] STONE_UP = head(p(0, 0, 0, -0.6f, 0, -14, 0, 0, -8, 6, 10, -6, 66, 40, 0, 84, -52, 0), -18, 0, 0), STONE_DOWN = head(p(0, 0, 0, -0.8f, 0, -18, 6, 0, -8, 6, 10, -6, 62, 40, 0, 62, -22, 0), -20, 0, 0);
	private static final Clip WHET = clip(99, 0, REST, 3, STONE_UP, 7, STONE_DOWN, 11, STONE_UP, 15, STONE_DOWN, 19, STONE_UP, 23, STONE_DOWN, 26, REST);

	/** Both hands high behind the head, a long step and straight down. */
	private static final Clip FINISH_CLEAVE = clip(2, 0, p(0, 0, 0, -1, 0.6f, -2, -14, 0, -20, 6, 20, -5, 112, -4, 14, 100, -34, 0), 2.6, p(0, 0, 0, 0.4f, 2.2f, 18, -14, 0, -28, 7, 30, -6, 202, 0, 14, 196, 0, -16),
			4, p(0, 0, 0, -4.4f, -3, -42, 6, 0, -44, 7, 42, -7, 66, 8, 2, 64, -10, -2), 8, p(0, 0, 0, -4.2f, -2.8f, -39, 6, 0, -42, 7, 40, -7, 60, 8, 4, 58, -10, -4),
			13, p(0, 0, 0, -2.2f, -1, -20, 4, 0, -22, 6, 22, -6, 44, 6, 8, 34, -6, -12), 20, REST);
	/** The bow stays on the target, the other hand flies back from the string. */
	private static final Clip BOW_POWER = clip(1, 0, p(0, 0, 0, -0.8f, 0.4f, -2, 34, 0, -16, 6, 20, -5, 94, -34, 4, 98, -66, 0), 1, p(0, 0, 0, -1.6f, 1.8f, 9, 48, 0, -22, 8, 26, -7, 102, -46, 6, 82, 14, -64),
			4, p(0, 0, 0, -1.4f, 1.4f, 7, 46, 0, -20, 8, 24, -7, 94, -44, 8, 72, 18, -70), 11, REST);

	// ---- Field Cook: a spoon round the pot / the dish out of the hand, flat / the bowl on the head
	private static final Clip STIR = clip(99, 0, REST, 3, p(0, 0, 0, -1, 0, -22, 6, 0, -10, 6, 10, -6, 62, 22, 0, 24, 0, -30), 6, p(0, 0, 0, -1, 0, -24, -6, 0, -10, 6, 10, -6, 74, -8, 0, 24, 0, -30),
			9, p(0, 0, 0, -1, 0, -22, 6, 0, -10, 6, 10, -6, 60, 22, 0, 24, 0, -30), 12, p(0, 0, 0, -1, 0, -24, -6, 0, -10, 6, 10, -6, 72, -8, 0, 24, 0, -30), 16, REST);
	private static final Clip DISH_TOSS = clip(1, 0, p(0, 0, 0, -1, 0.5f, 4, -40, 0, -20, 5, 18, -5, 44, -30, 40, 40, 0, -24), 2, p(0, 0, 0, -1.2f, -2, -20, 30, 0, -32, 5, 26, -5, 96, -18, 10, -10, 0, -28),
			5, p(0, 0, 0, -1.2f, -2, -20, 34, 0, -32, 5, 26, -5, 90, -10, 14, -14, 0, -30), 11, REST);
	private static final Clip BONK = clip(1, 0, p(0, 0, 0, 0.4f, 0.4f, 8, -14, 0, -16, 5, 14, -5, 184, 0, 14, 30, 0, -24), 2, p(0, 0, 0, -1.6f, -2, -24, 14, 0, -32, 5, 28, -5, 106, -8, 0, -16, 0, -26),
			4, p(0, 0, 0, -1.4f, -1.8f, -26, 12, 0, -30, 5, 26, -5, 100, -8, 0, -14, 0, -26), 11, REST);
	/** The pan flat before the face, the left hand behind it / thrown back by an arrow / with both hands from behind the head. */
	private static final float[] PAN_FRONT = p(0, 0, 0, -1.6f, 0.8f, -8, 14, 0, -16, 7, 20, -6, 98, 34, 0, 84, -52, 0);
	private static final Clip PAN_UP = clip(1, 0, p(0, 0, 0, -0.6f, 0, -4, -8, 0, -6, 5, 8, -5, 50, 0, 20, 30, 0, -16), 1.3, PAN_FRONT, 10, PAN_FRONT, 14, REST);
	private static final Clip PAN_CLANG = clip(1, 0, PAN_FRONT, 1, p(0, 0, 0, -2.2f, 2.4f, 9, 24, 0, -24, 8, 26, -7, 108, 42, 0, 88, -58, 0), 4, p(0, 0, 0, -1.9f, 1.6f, 0, 18, 0, -20, 7, 23, -6, 102, 38, 0, 86, -54, 0), 9, REST);
	private static final Clip FINISH_PAN = clip(2, 0, p(0, 0, 0, -1, 0.4f, -4, -10, 0, -14, 6, 16, -6, 120, 0, 20, 100, -20, 0), 1.6, p(0, 0, 0, 0.6f, 1.2f, 16, -12, 0, -20, 6, 22, -6, 196, 0, 12, 160, -26, 0),
			3, p(0, 0, 0, -2.4f, -3, -32, 6, 0, -38, 6, 34, -6, 122, -4, 0, 112, -30, 0), 5.5, p(0, 0, 0, -3.4f, -3, -40, 8, 0, -42, 6, 40, -6, 100, -6, 0, 90, -28, 0), 9, p(0, 0, 0, -3, -2.6f, -34, 6, 0, -38, 6, 36, -6, 96, -6, 0, 70, -20, -10), 18, REST);
	// ---- Bulwark: the shield on the left arm (Rig mirrors them when it is on the right one)
	/** Behind the shield, left shoulder in front. */
	private static final float[] BRACE = p(0, 0, 0, -1.2f, 0, -8, -24, 0, -20, 6, 20, -5, 20, 0, 22, 68, 2, 0);
	private static final Clip SHIELD_BASH = clip(2, 0, BRACE, 1.1, p(0, 0, 0, -2.4f, 2.2f, -4, 26, 0, -6, 7, 16, -6, 46, 0, 24, 82, -52, 0),
			2.2, p(0, -16, 0, -2.4f, -6, -24, -44, 0, -46, 6, 44, -5, -44, 0, 30, 76, 36, 0), 4.6, p(0, -16, 0, -2.4f, -6, -22, -42, 0, -45, 6, 43, -5, -46, 0, 32, 74, 34, 0), 11, BRACE);
	private static final Clip SHIELD_THROW = clip(2, 0, BRACE, 1.7, p(0, -30, 0, -2.6f, 1, 2, -52, 0, -6, 8, 18, -6, 34, 0, 46, 86, -66, 0),
			3, p(0, 26, 0, -1.8f, -3, -14, 36, 0, -36, 6, 34, -6, -34, 0, 44, 94, -50, 0), 5.5, p(0, 40, 0, -1.8f, -2.6f, -12, 48, 0, -34, 6, 32, -6, -40, 0, 50, 76, 16, -10), 13, REST);
	private static final Clip SHIELD_CATCH = clip(1, 0, p(0, 0, 0, -0.8f, 0, -4, -20, 0, -14, 6, 16, -5, 20, 0, 22, 84, 10, 0),
			1.1, p(0, 10, 0, -2.4f, 2.6f, 14, 8, 0, -30, 8, 26, -7, 24, 0, 40, 64, 6, 0), 3.4, p(0, 8, 0, -2.2f, 2.2f, 11, 4, 0, -28, 8, 24, -7, 24, 0, 36, 62, 4, 0), 9, BRACE);
	private static final Clip COVER_LEAP = clip(9, 0, p(0, 0, 0, -3.4f, 0, -26, -14, 0, -30, 6, 36, -6, -20, 0, 30, 70, 0, 0), 2.4, p(-8, 0, 0, 0, 0, -10, -26, 0, -46, 6, 54, -8, -40, 0, 66, 84, 10, 0),
			8, p(-4, 0, 0, 0, 0, -10, -24, 0, -34, 6, 46, -8, -30, 0, 60, 80, 8, 0), 10, p(0, 0, 0, -4.2f, -1, -22, -26, 0, -38, 9, 44, -9, -16, 0, 40, 76, 6, 0), 14, BRACE);
	private static final Clip SPRING = clip(1, 0, p(0, 0, 0, -4.4f, 0, -22, 0, 0, 30, 10, 26, -10, 40, 0, 20, 96, -16, 0),
			1.4, p(0, 0, 0, 0.8f, 0, 5, 0, 0, -4, 8, 4, -8, -20, 0, 46, 146, -14, 0), 4.6, p(0, 0, 0, 0.4f, 0, 4, 0, 0, -4, 8, 4, -8, -16, 0, 42, 142, -14, 0), 10, BRACE);
	/** Full bar: wound up across the chest, then the whole body turns and the shield goes from one side to the other. */
	private static final Clip BASH_WIDE = clip(2, 0, BRACE, 1.7, p(0, -18, 0, -2.6f, 1.5f, -2, -50, 0, -4, 8, 22, -6, 44, 24, 0, 84, -46, 0),
			3, p(0, 4, 0, -2.8f, -4.5f, -18, 20, 0, -42, 8, 42, -6, -30, 0, 38, 84, 8, 0), 5.4, p(0, 14, 0, -2.8f, -4.2f, -14, 46, 0, -40, 9, 40, -7, -38, 0, 46, 80, 32, -10),
			9, p(0, 8, 0, -2, -2, -10, 22, 0, -28, 7, 28, -6, -6, 0, 30, 74, 18, -5), 16, BRACE);
	/** Up on the toes with the shield over the head, then down on them with all the weight. */
	private static final Clip FINISH_SHIELD = clip(2, 0, BRACE, 1.8, p(0, 0, 0, 1.4f, 1.2f, 15, -12, 0, -14, 6, 20, -5, 66, 0, 24, 184, -8, 0),
			3, p(0, 0, 0, -4.2f, -3.5f, -40, -8, 0, -34, 7, 58, -7, -46, 0, 34, 102, -2, 0), 7, p(0, 0, 0, -4, -3.3f, -37, -8, 0, -33, 7, 56, -7, -42, 0, 34, 97, -2, 0),
			11, p(0, 0, 0, -2.4f, -1.5f, -20, -16, 0, -24, 6, 34, -6, -10, 0, 28, 80, 0, 0), 18, BRACE);

	/** A move with the shield: the item stays in view, and the pose belongs to the arm that has it. */
	static boolean shield(Move m) {
		return switch (m) {
			case SHIELD_BASH, SHIELD_THROW, SHIELD_CATCH, COVER_LEAP, SPRING, BASH_WIDE, FINISH_SHIELD -> true;
			default -> false;
		};
	}

	// ---- Duelist: the sword in the right hand (Rig mirrors them for left-handers), each with the turns of the wrist
	/** Side on behind the blade, which stands across the front. */
	private static final float[] EN_GARDE = p(0, 0, 0, -1.6f, 0, -6, 24, 0, 12, 8, -20, -8, 74, 34, 0, 20, 0, -34);
	private static final Clip SWORD_READY = clip(1, 0, p(0, 0, 0, -0.6f, 0, -4, 4, 0, 4, 5, -6, -5, 44, 6, 8, 8, 0, -16), 1.4, EN_GARDE, 8, EN_GARDE, 10, REST);
	private static final Clip SWORD_PARRY = clip(1, 0, EN_GARDE, 1, p(0, 0, 0, -2, 1.6f, 6, -30, 0, -6, 10, 10, -10, 92, -14, 26, 40, 0, -46), 4, p(0, 0, 0, -1.8f, 1.2f, 4, -26, 0, -4, 9, 8, -9, 86, -8, 22, 36, 0, -42), 9, REST);
	private static final Clip PARRY_MISS = clip(1, 0, EN_GARDE, 2.4, p(0, 0, 0, -3, -2.5f, -34, -44, 0, 34, 10, -28, -8, 30, -10, 58, -34, 0, -58), 9, p(0, 0, 0, -2.6f, -2, -30, -38, 0, 30, 10, -24, -8, 22, -6, 50, -26, 0, -48), 14, REST);
	private static final Clip RIPOSTE = clip(1, 0, p(0, 0, 0, -1.6f, 1.5f, 4, -44, 0, 10, 8, -16, -8, 40, -20, 24, 40, 0, -20), 1.8, p(0, 0, 0, -3.4f, -4, -20, 38, 0, 56, 5, -44, -6, 106, -34, 0, -36, 0, -46),
			5, p(0, 0, 0, -3.4f, -4, -20, 38, 0, 56, 5, -44, -6, 104, -34, 0, -34, 0, -44), 12, REST);
	private static final float[] SHEATHED = p(0, 0, 0, -3.2f, 0, -24, 40, 0, 34, 8, -30, -8, 42, 84, 0, 30, 34, 0);
	private static final Clip DRAW_CUT = clip(2, 0, p(0, 0, 0, -1.6f, 0, -12, 20, 0, 16, 6, -14, -6, 30, 40, 0, 20, 20, 0), 1.2, SHEATHED, 3, p(0, 0, 0, -3.4f, -3, -18, -48, 0, 48, 6, -40, -8, 108, 6, 34, -20, 0, -44),
			7, p(0, 0, 0, -3.2f, -2.6f, -15, -58, 0, 44, 6, -36, -8, 108, -4, 46, -24, 0, -44), 14, REST);
	/** Low and long past them, the blade from across the body to far out behind. */
	private static final float[] PASSING = p(0, 0, 0, -3.2f, -2, -24, -52, 0, -38, 8, 48, -8, 88, -24, 56, -42, 0, -34);
	private static final Clip RIPOSTE_PASS = clip(1, 0, p(0, 0, 0, -2.4f, 0, -20, 38, 0, 26, 6, -32, -6, 76, 58, 0, 12, 20, -20), 2, p(0, 0, 0, -3.4f, -2.4f, -28, -8, 0, 46, 6, -44, -6, 96, 2, 18, -30, 0, -44),
			3.6, PASSING, 8, PASSING, 13, REST);
	/** Both hands up over the head, then down with the whole body into a deep crouch. */
	private static final float[] LANDED = p(0, 0, 0, -4.4f, -2, -44, 16, 0, 62, 8, -36, -8, 86, -10, 0, -18, 0, -42);
	private static final Clip RIPOSTE_FALL = clip(1, 0, p(0, 0, 0, 0.6f, 0.6f, 14, -12, 0, 34, 6, -26, -6, 188, 0, 8, 158, 0, -16), 2, p(0, 0, 0, -1.2f, -2.4f, -34, 12, 0, 48, 6, -30, -6, 106, -10, 0, 30, 0, -28), 3.6, LANDED, 8, LANDED, 14, REST);
	/** Wound up to the right, one long cut to the left, and the blade stays out there for a moment. */
	private static final float[] CUT_OUT = p(0, 0, 0, -3.2f, -3.4f, -14, 60, 0, 52, 6, -42, -6, 92, 26, 0, -26, 0, -48);
	private static final Clip FINISH_CUT = clip(1, 0, p(0, 0, 0, -2, 1.4f, 2, -50, 0, -10, 8, 20, -8, 98, -46, 28, 70, -24, 0), 2, p(0, 0, 0, -3.4f, -4, -20, 22, 0, 54, 6, -44, -6, 96, -6, 4, -10, 0, -38),
			3.6, CUT_OUT, 12, CUT_OUT, 18, REST);
	/** {when, x, y, z} in degrees: 0 = the blade stands square to the arm; x to -90 = in line with it, z = tilted to the left. */
	private static final float[][] W_READY = {{0, 0, 0, 0}, {1.4f, 0, 0, 52}, {8, 0, 0, 52}, {10, 0, 0, 0}}, W_PARRY = {{0, 0, 0, 52}, {1, -10, 0, -36}, {4, -8, 0, -30}, {9, 0, 0, 0}},
			W_MISS = {{0, 0, 0, 52}, {2.4f, -70, 0, -20}, {9, -64, 0, -16}, {14, 0, 0, 0}}, W_RIPOSTE = {{0, -40, 0, 0}, {1.8f, -84, 0, 0}, {5, -84, 0, 0}, {12, 0, 0, 0}},
			W_DRAW = {{0, 0, 0, 0}, {1.2f, 150, 0, 0}, {2.2f, 60, 0, 60}, {3, -70, 0, 0}, {7, -74, 0, 0}, {14, 0, 0, 0}}, W_PASS = {{0, -50, 0, 0}, {2, -80, 0, 0}, {8, -84, 0, 0}, {13, 0, 0, 0}},
			W_FALL = {{0, -10, 0, 0}, {2, -66, 0, 0}, {3.6f, -80, 0, 0}, {8, -80, 0, 0}, {14, 0, 0, 0}}, W_FINISH = {{0, -46, 0, 0}, {2, -84, 0, 0}, {12, -84, 0, 0}, {18, 0, 0, 0}};

	/** Field Cook: held up, the pan's bottom faces the front; coming down, it lies flat. */
	private static final float[][] W_PAN_UP = {{0, 0, 0, 0}, {1.3f, 0, -46, 0}, {10, 0, -46, 0}, {14, 0, 0, 0}}, W_PAN_CLANG = {{0, 0, -46, 0}, {1, 8, -60, -14}, {4, 2, -52, 6}, {9, 0, 0, 0}},
			W_BONK = {{0, 10, 0, 0}, {2, -60, 0, 0}, {4, -58, 0, 0}, {11, 0, 0, 0}}, W_FINISH_PAN = {{0, 0, 0, 0}, {1.6f, 16, 0, 0}, {3, -64, 0, 0}, {5.5f, -66, 0, 0}, {9, -56, 0, 0}, {18, 0, 0, 0}};

	/** Monster Hunter: the blade hangs back, then runs on with the arms; a bow stays square. */
	private static final float[][] W_CLEAVE = {{0, 0, 0, 0}, {2.6f, 24, 0, 0}, {4, -58, 0, 0}, {9, -54, 0, 0}, {20, 0, 0, 0}}, W_BOW = {{0, 0, 0, 0}, {11, 0, 0, 0}};

	/** A move with the sword (or the axe, the bow, the cook's pan) in the main hand: the item stays in view and turns with the wrist. */
	static boolean sword(Move m) {
		return switch (m) {
			case FINISH_CLEAVE, BOW_POWER -> true;
			case BONK, PAN_UP, PAN_CLANG, FINISH_PAN -> true;
			case SWORD_READY, SWORD_PARRY, PARRY_MISS, RIPOSTE, RIPOSTE_PASS, RIPOSTE_FALL, FINISH_CUT, DRAW_CUT -> true;
			default -> false;
		};
	}

	static float[] wrist(Move m, float t) {
		float[][] k = switch (m) {
			case SWORD_READY -> W_READY;
			case SWORD_PARRY -> W_PARRY;
			case PARRY_MISS -> W_MISS;
			case RIPOSTE -> W_RIPOSTE;
			case FINISH_CLEAVE -> W_CLEAVE;
			case BOW_POWER -> W_BOW;
			case BONK -> W_BONK;
			case PAN_UP -> W_PAN_UP;
			case PAN_CLANG -> W_PAN_CLANG;
			case FINISH_PAN -> W_FINISH_PAN;
			case RIPOSTE_PASS -> W_PASS;
			case RIPOSTE_FALL -> W_FALL;
			case FINISH_CUT -> W_FINISH;
			default -> W_DRAW;
		};
		int i = 0;
		while (i < k.length - 2 && t >= k[i + 1][0]) i++;
		float u = Mth.clamp((t - k[i][0]) / (k[i + 1][0] - k[i][0]), 0, 1);
		return new float[]{Mth.lerp(u, k[i][1], k[i + 1][1]), Mth.lerp(u, k[i][2], k[i + 1][2]), Mth.lerp(u, k[i][3], k[i + 1][3])};
	}

	/** Left and right swapped. */
	static void mirror(float[] a) {
		for (int i = 0; i < 3; i++) {
			float leg = a[LEG_R + i], arm = a[ARM_R + i];
			a[LEG_R + i] = a[LEG_L + i];
			a[LEG_L + i] = leg;
			a[ARM_R + i] = a[ARM_L + i];
			a[ARM_L + i] = arm;
		}
		a[POS] = -a[POS];
		for (int k = 0; k < N; k += 3) {
			if (k == POS) continue;
			a[k + 1] = -a[k + 1];
			a[k + 2] = -a[k + 2];
		}
	}

	static Clip of(Move m) {
		return switch (m) {
			case SHIELD_BASH -> SHIELD_BASH;
			case SHIELD_THROW -> SHIELD_THROW;
			case SHIELD_CATCH -> SHIELD_CATCH;
			case COVER_LEAP -> COVER_LEAP;
			case SPRING -> SPRING;
			case BASH_WIDE -> BASH_WIDE;
			case FINISH_SHIELD -> FINISH_SHIELD;
			case SWORD_READY -> SWORD_READY;
			case SWORD_PARRY -> SWORD_PARRY;
			case PARRY_MISS -> PARRY_MISS;
			case RIPOSTE -> RIPOSTE;
			case RIPOSTE_PASS -> RIPOSTE_PASS;
			case RIPOSTE_FALL -> RIPOSTE_FALL;
			case FINISH_CUT -> FINISH_CUT;
			case DRAW_CUT -> DRAW_CUT;
			case JAB -> JAB;
			case CROSS -> CROSS;
			case HEAVY -> HEAVY;
			case FLYING -> FLYING;
			case AXE -> AXE;
			case AXE_LAND -> AXE_LAND;
			case UPPERCUT -> UPPERCUT;
			case SPIN_KICK -> SPIN;
			case TAKEDOWN -> TAKEDOWN;
			case REACH -> REACH;
			case LIFT -> LIFT;
			case THROW -> THROW;
			case SLAM -> SLAM;
			case PUT -> PUT;
			case CATCH -> CATCH;
			case PARRY -> PARRYING;
			case BLOCK -> BLOCK;
			case WALL_KICK -> WALL_KICK;
			case THROW_ARROW -> ARROW;
			case SLIDE -> SLIDE;
			case SLIDE_KICK -> SLIDE_KICK;
			case VAULT -> VAULT;
			case WALL_RUN -> WALL_RUN;
			case ROLL -> ROLL;
			case STEP_DASH -> STEP_DASH;
			case FLOW_KICK -> FLOW_KICK;
			case FINISH_KICKOFF -> FINISH_KICKOFF;
			case PICKPOCKET -> PICKPOCKET;
			case CAUGHT -> CAUGHT;
			case SLAP -> SLAP;
			case DISARM -> DISARM;
			case TRINKET_TOSS -> TRINKET_TOSS;
			case FINISH_SWIPE -> FINISH_SWIPE;
			case STUDY -> STUDY;
			case BIG_CHARGE -> BIG_CHARGE;
			case BIG_SWING -> BIG_SWING;
			case WHET -> WHET;
			case FINISH_CLEAVE -> FINISH_CLEAVE;
			case BOW_POWER -> BOW_POWER;
			case STIR -> STIR;
			case DISH_TOSS -> DISH_TOSS;
			case BONK -> BONK;
			case PAN_UP -> PAN_UP;
			case PAN_CLANG -> PAN_CLANG;
			case FINISH_PAN -> FINISH_PAN;
			// classes: no pose of their own yet (null = the body does nothing special)
			default -> null;
		};
	}

	/** When the fist or foot is out. */
	static float contact(Move m) {
		Clip c = of(m);
		if (c != null) for (int i = 0; i < c.times.length; i++) if (c.hits[i]) return c.times[i];
		return 0;
	}

	/** Do the legs belong to the move even while walking? */
	static boolean legs(Move m) {
		return switch (m) {
			case HEAVY, FLYING, AXE, AXE_LAND, UPPERCUT, SPIN_KICK, TAKEDOWN, SLAM, WALL_KICK -> true;
			case SHIELD_BASH, COVER_LEAP, SPRING, BASH_WIDE, FINISH_SHIELD -> true;
			case STEP_DASH, FLOW_KICK, FINISH_KICKOFF -> true;
			case SLIDE, SLIDE_KICK, VAULT, WALL_RUN, ROLL, CAUGHT, FINISH_SWIPE -> true;
			case FINISH_CLEAVE -> true;
			case FINISH_PAN -> true;
			case RIPOSTE, RIPOSTE_PASS, RIPOSTE_FALL, FINISH_CUT, DRAW_CUT -> true;
			default -> false;
		};
	}

	/** How much the arms follow the look up and down. */
	static float aims(Move m) {
		return switch (m) {
			case JAB, CROSS, REACH, THROW_ARROW -> 1;
			case THROW, TAKEDOWN -> 0.5f;
			case PARRY, BLOCK, BIG_SWING, BONK, DISH_TOSS -> 0.6f;
			case SHIELD_BASH, SHIELD_THROW, BASH_WIDE, FINISH_SHIELD -> 0.6f;
			case PAN_UP, PAN_CLANG, FINISH_PAN -> 0.6f;
			case RIPOSTE -> 1;
			case DISARM -> 0.8f;
			case TRINKET_TOSS -> 0.4f;
			case BOW_POWER -> 1;
			case FINISH_CLEAVE -> 0.6f;
			case SWORD_READY, SWORD_PARRY, RIPOSTE_PASS, RIPOSTE_FALL, FINISH_CUT, DRAW_CUT -> 0.6f;
			default -> 0;
		};
	}

	static void at(Clip c, float t, float[] out) {
		for (int i = 0; i < N; i++) out[i] = channel(c, t, i);
	}

	/** The smooth curve of Aura Points' own animations: through its keys at speed, soft where it turns, dead stop on a hit. */
	private static float channel(Clip c, float t, int k) {
		float[] ts = c.times;
		int n = ts.length;
		if (t <= ts[0]) return c.keys[0][k];
		if (t >= ts[n - 1]) return c.keys[n - 1][k];
		int i = 0;
		while (i < n - 2 && t >= ts[i + 1]) i++;
		float a = c.keys[i][k], b = c.keys[i + 1][k], h = Math.max(0.01f, ts[i + 1] - ts[i]), u = (t - ts[i]) / h, d = (b - a) / h;
		float m0 = c.hits[i] ? 0 : tangent(c, i, k), m1 = c.hits[i + 1] ? 2.4f * d : tangent(c, i + 1, k);
		float u2 = u * u, u3 = u2 * u;
		return a * (2 * u3 - 3 * u2 + 1) + m0 * h * (u3 - 2 * u2 + u) + b * (-2 * u3 + 3 * u2) + m1 * h * (u3 - u2);
	}

	private static float tangent(Clip c, int i, int k) {
		float[] ts = c.times;
		if (i == 0 || i == ts.length - 1) return 0;
		float h0 = Math.max(0.01f, ts[i] - ts[i - 1]), h1 = Math.max(0.01f, ts[i + 1] - ts[i]);
		float d0 = (c.keys[i][k] - c.keys[i - 1][k]) / h0, d1 = (c.keys[i + 1][k] - c.keys[i][k]) / h1;
		if (d0 * d1 <= 0) return 0;
		float w0 = 2 * h1 + h0, w1 = h1 + 2 * h0;
		return (w0 + w1) / (w0 / d0 + w1 / d1);
	}

	static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}
}
