package com.toast.aurapoints.client.anim;

/** What a layer wants to be seen of itself through the player's own eyes. */
public enum FirstPersonMode {
	/** Nothing: the next layer below decides. */
	NONE,
	/** The game's own hands. */
	VANILLA,
	/** The arms of the player model, in this layer's pose. */
	THIRD_PERSON_MODEL;

	/** The player model is being drawn for its own first person view right now (only its arms show). */
	public static boolean isFirstPersonPass() {
		return com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.isFirstPersonPass();
	}
}
