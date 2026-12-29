# Style meter and HUD feedback

**Style meter:** while you fight, a rank word climbs in the top right corner, with your combo under it.

Spark > Rising > Fierce > Savage > Radiant > Mythic > **Aurakill**

- Hits, crits, kills, chains and stunts push it up. Kills close together count more.
- The thin line beside the word shows how far the next rank is.
- **Aurakill has to be earned:** ranks come one at a time, and only from Mythic, once the line is full and pulses, does one more hit bring it. The word then slams in and burns in your aura's color.
- It sinks when you stop fighting. Getting hit costs nothing.
- It is only for show: no Aura, no damage.
- Move or resize it with `/aurahud`. Turn it off in the mod options (`styleMeter`), then the small streak number comes back.

**Other signals on the ability slots**

| You see | It means |
|---|---|
| Short flash on the icon | the ability really went off |
| Gold pixels running to another slot | that ability is ready to chain ([chains](chains.md)) |
| Gold frame, gold line along the bottom, own sound | your Ultimate is ready |
| Blue frame on an Arcane spell | enough mana again |
| White piece on the Mastery line | the Mastery you just gained |

## Impact frames

At the biggest moments the picture stands still for about an eighth of a second: first in hard black and white, then turned round in the aura's colour. Only the picture stands, the game runs on.

- **When:** once per Ultimate at its peak, on a very heavy hit of yours (24 damage or more, at most every 6 seconds), and on the blow that finishes a player, a boss or the last mob of a wave.
- **`/impactcolor`** opens the menu (also in the mod options, `impactFrames`): full, soft or off, and the colour: your aura's, black and white, or one you pick. *Try it* shows one right away.
- Reduced motion and flash intensity 0 turn them off too.

Reduced motion keeps all the information but nothing bounces, slides or flies.
