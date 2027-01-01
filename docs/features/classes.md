# Classes (addon)

> NeoForge only, and **off by default**. `CLASSES_ENABLED` in `config/aurapoints-classes.json` (or the Balance Tome) turns all of it on or off, also while the server runs. Levels stay saved.

Your aura is your power, your class is how you fight. Pick one with `/class`, or directly with `/class duelist`; `/class none` puts it down. You can change outside a fight, as often as you like.

- **No new keys.** A class works with its gear and its situation, everything else stays vanilla.
- **Three levels.** Level 1 has the basics. A feat done in play opens the next level. Levels bring moves, never damage.
- **Classes rest** in the Aura Arena, in duels and in rifts.
- **Your party is safe** from class moves (`CLASSES_HIT_PARTY` changes that, for sparring).
- No block changes, and no item is lost. The only thing that gets used up is the food you cook.

## Staggered enemies and finishers
Many class moves take an enemy's balance. When it is gone, they are **staggered**: dazed for about two seconds. Click one with your class's gear in hand for its **finisher**. The line under the crosshair tells you when. The same enemy can be finished again after three seconds.

## Bulwark
*Nobody touches your friends while you stand.* Needs: a shield, in either hand.

| Do this | What happens | Level |
|---|---|---|
| Right click | Block. Just in time stores the hit | 1 |
| Left click, blocking | Bash with what you stored | 1 |
| The same, bar full | Wide bash, up to five enemies | 1 |
| Click a staggered enemy | Finisher: shield slam | 1 |
| Sprint, blocking | Leap in front of a friend | 1 |
| Sneak + left click, blocking | Throw the shield | 2 |
| Shield up | Friends who jump beside you fly | 3 |

Level 2 (Shield Throw): raise your shield just in time, 10 times. Level 3 (Springboard): take a hit meant for a friend, or bash with a full bar, 5 times.

**The price:** Slower the more you have stored, and open from behind.

## Freerunner
*The world is your moveset.* Needs: nothing. Just run.

| Do this | What happens | Level |
|---|---|---|
| Sprint + sneak | Slide under and into things. Click: kick | 1 |
| Hold jump at a ledge | Vault over it, 2 blocks high | 1 |
| Sneak just before landing | Roll off a fall | 1 |
| Double-tap left, right or back | Quick step, costs a quarter of the Flow | 1 |
| Click a staggered enemy, empty hand | Kick off their chest, flip back | 1 |
| Hold jump along a wall | Wall run. Jump again: off it | 2 |
| Full Flow | The next hit misses you | 3 |
| Full Flow, sprint + click, empty hand | Or spend it all: flying kick | 3 |

Level 2 (Wall Run): chain three different moves without stopping, 5 times. Level 3 (Free Dodge and Flow Kick): hit an enemy out of a wall run or slide, 10 times.

**The price:** Most of it needs things to run on. Off with an elytra, riding and in water.

## Monster Hunter
*Read the beast, then take it apart.* Needs: an axe, a sword or a bow.

| Do this | What happens | Level |
|---|---|---|
| Sneak + look, or hit it 3 times | Study: weak spots show | 1 |
| Hit a spot | Break it: head dazes, arms weaken, legs trip | 1 |
| Click a staggered enemy | Finisher, breaks a spot too (axe, sword) | 1 |
| Sneak + hold right click | Sharpen your axe or sword | 1 |
| Hold right click, axe | Big Swing, let go at the flash | 2 |
| Keep a full bow drawn | Power Shot at the flash: one arrow breaks a spot | 2 |
| Always | A trophy of your last big catch | 3 |

Level 2 (Big Swing and Power Shot): break weak spots, 10 times. Level 3 (Trophies): break a spot on different kinds of enemies, 5 times.

**The price:** Weak until you have studied your enemy, and the blade gets blunt.

## Field Cook
*They fight better because you fed them.* Needs: food in your pockets, an empty bowl for the pan.

| Do this | What happens | Level |
|---|---|---|
| Right click a campfire, food in hand | Into the pot, up to 3. Raw food: sneak | 1 |
| Right click the fire, empty hand | Done. A short wait does it too | 1 |
| Empty hand + right click a friend | Toss them a dish | 1 |
| Sneak + right click the air | Eat a dish yourself | 1 |
| Three kinds in the pot | A fourth piece fits, if it is the missing kind | 1 |
| Left click with an empty bowl | Bonk | 1 |
| Right click with an empty bowl | Pan up: arrows from the front fall down | 1 |
| Cook, then hit with the bowl | The pan is hot: it burns for a while | 1 |
| Left click a staggered enemy, empty bowl | Finisher: a huge bonk | 1 |
| Rotten food | A dish for your enemies | 2 |
| Friends put food in too | A feast for everybody around | 3 |

Level 2 (Prank Dish): feed a friend, 5 times. Level 3 (Feast): cook different dishes, 5 times.

**The price:** Needs a lit campfire and a moment of peace.

## Loot Goblin
*Finders keepers. Finders of your stuff.* Needs: an empty hand and a quiet step.

| Do this | What happens | Level |
|---|---|---|
| Sneak behind + hold right click, empty hand | Pick a pocket | 1 |
| Left click a thief | Slap your trinket loose | 1 |
| Left click a dazed enemy, empty hand | Sweep their legs, a mob drops its trinket to you | 1 |
| Sneak + left click an armed mob, empty hand | Take its weapon for a moment | 1 |
| Sneak + left click the air, empty hand | Throw the trinket you carry: mobs go and look | 1 |
| /class stash | Put your stash here | 1 |
| Always | Mobs see you later, pockets rustle later | 2 |
| Caught | Vanish in smoke | 3 |

Level 2 (Quieter Steps): steal a trinket, 3 times. Level 3 (Smoke Exit): bring trinkets to your stash, 5 times.

**The price:** Hardly any damage.

## Duelist
*One clean cut.* Needs: a sword.

| Do this | What happens | Level |
|---|---|---|
| Right click, just in time | Parry one hit. Too early = open | 1 |
| Parry at the very last moment | Perfect: the riposte lands at once | 1 |
| Click after a parry | Riposte: a stab, most damage | 1 |
| ... while stepping sideways | Cut past them, to their back | 1 |
| ... in the air | Cut from above, more Balance | 1 |
| Three parries in a row | Focus: any riposte staggers | 1 |
| Click a staggered enemy | Finisher | 1 |
| Parry an arrow | It flies back at the shooter | 2 |
| Wait, then click an enemy | Draw Cut | 3 |

Level 2 (Deflect): parry a hit, 15 times. Level 3 (Draw Cut): parry three hits in a row without being hit, 5 times.

**The price:** Every parry is a risk: too early leaves you open. Weak against groups.

The Loot Goblin's **trinkets** (a rubber duck, a crown, a fish ...) are only pictures, never real items. `/class pockets off` = nobody can steal yours, and you cannot steal. `/class goblins` lists the richest.

## Bare hands
`CLASSES_BARE_HANDS` (off by default) adds moves with an empty hand for everybody, with or without a class: a string of punches, guard and parry, flying and axe kicks, takedowns from behind, and picking up and throwing mobs and friends. Everybody has their own switches in `/hands`.

[← docs index](../README.md)
