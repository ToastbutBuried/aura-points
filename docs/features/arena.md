# The Aura Arena

A separate dimension with a lobby, a duel ring, stands with live boards, the [Training Hall](training-hall.md) and the [Awakening Altar](awakening-altar.md). Open it with `/aura arena`; `/aura leave` takes you out of anything and back to where you were. Nothing wears out in the arena: tools, weapons and armor lose no durability, and a hit that would kill is a knockout instead.

In duels, Free-for-All, King of the Hill and the Spar Pit, parties and teams don't count: everyone is an opponent.

## Duels
Two players, a set number of rounds, a 3-2-1 countdown on the pads. A map vote offers three of the [ring maps](#ring-maps). The loser of a round spectates until the next; after the last round the player with more rounds wins the prize and the wager pot (a tie adds sudden death). `/aura duel`, `/aura arena duel`.

## Ring maps
Every duel and match gets one, picked at random or by the duel's vote.

| Map | What it does | Not in |
|---|---|---|
| Pillars | pillars rise and sink every 20 s | |
| Shattered | trenches of lava with bridges | Wave Survival, Hold the Crystal |
| Terraces | a raised dais in the middle | |
| Overgrowth | mossy ruins to hide behind | |
| Frozen Lake | slippery ice, snow paths with grip | |
| Updraft | wind vents throw you up to platforms (sneak to stand on one; no fall damage here) | Wave Survival, Hold the Crystal |
| Low Tide | every 25 s the floor is under water for 12 s, the sandbars stay dry | |
| Clockwork | a ring wall whose four gaps turn every 15 s | |
| Eruption | after 20 s lava eats the ring from the edge in, every 10 s | everything but duels and Free-for-All |
| Blackout | every 30 s it goes dark for 8 s | everything but duels and Free-for-All |

## Matches
`/aura match` (or the NPC menu) starts a group mode:

| Mode | Players | What |
|---|---|---|
| Team Battle | 4+ | two sides |
| Free-for-All | 3+ | everyone against everyone |
| King of the Hill | 2+ | hold the zone |
| **Wave Survival** | 1-8 | hold the ring against endless waves |
| **Hold the Crystal** | 1-8 | keep the crystal in the middle standing, endless |

### Wave Survival
Mobs come through four gates; every few waves an **aura-touched champion** with a boss bar appears, and mobs get tougher the further you go. Clearing a wave pays everyone in it. After every boss wave you get a short break to heal, and can **switch to any aura you have had** and change its branch: both come up as cards, before anything else, 15 seconds each. No pick keeps what you have. Every few waves the party **votes on a twist** (three choices, in chat or on the hotbar) that stays for the rest of the run. The score is the last wave cleared; records go on the boards, and "Wave Breaker" is a title.

### Hold the Crystal
A crystal floats in the middle of the ring and mobs come through the four gates to break it. Hold it as long as you can: there is no end. Every 30 seconds is a wave, with more and stronger mobs. Most of them run for the crystal and turn on whoever hits them, but some hunt the players. Only mobs can hurt the crystal, your own spells can't.

Every 5 waves you hold are worth **20 Aura** to everyone, and the crystal gets a quarter of its health back. You are paid when the game is lost, or when you walk out with `/aura leave` (the others play on). Knocked out, you are back after 8 seconds. It is lost when the crystal breaks or when everyone is down at the same time. Numbers: `CRYSTAL_*` in the config.

Arena messages can be shown as titles or in chat (Mods > Aura Points > Config > Feedback).

[← docs index](../README.md)
