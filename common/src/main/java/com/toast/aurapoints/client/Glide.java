package com.toast.aurapoints.client;

/**
 * CLIENT ONLY. A number that glides to where it should be and never jumps: it keeps its speed when the goal changes, and
 * comes out the same at any frame rate (a critically damped spring).
 */
final class Glide {

	float at, speed;

	Glide(float at) {
		this.at = at;
	}

	/** {@code quick}: about 5 / quick seconds to get there. */
	void to(float goal, float quick, float dt) {
		if (dt <= 0) return;
		float d = at - goal, k = (speed + quick * d) * dt, e = (float) Math.exp(-quick * dt);
		at = goal + (d + k) * e;
		speed = (speed - quick * k) * e;
	}

	/** Exactly there now, and the speed that took: a later {@link #to} goes on from it. */
	void follow(float goal, float dt) {
		if (dt > 0) speed = Math.max(-4000, Math.min(4000, (goal - at) / dt));
		at = goal;
	}

	void set(float value) {
		at = value;
		speed = 0;
	}
}
