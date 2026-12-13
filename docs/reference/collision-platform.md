# Collision platform (`aurapoints:platform`)

A solid, flat box that players and mobs can stand on, like a shulker. It is made for datapacks: give a mount, a display-entity model or a moving ship a floor to walk on. It can carry passengers, ride other entities, move by its `Motion` and turn by its `Rotation`, and it can be made invisible.

It is a saved living entity without AI (the same base as the Shadow dragon head). It never falls, flies through blocks and fluids, cannot be hit, pushed or clicked, and only `/kill` and the void remove it.

## Quick start
```mcfunction
# a 3 x 0.5 floor here, facing your way
aura platform spawn 3 0.5

# or with NBT
summon aurapoints:platform ~ ~ ~ {Width:3f,Height:0.5f,Seats:2,Rotation:[90f,0f],Tags:["deck"]}

# an invisible floor (nothing drawn, still solid)
effect give @e[tag=deck] minecraft:invisibility infinite 0 true

# make it a mount's walkable back: it sits with its centre on the mount's seat point
ride @e[tag=deck,limit=1] mount @e[tag=my_mount,limit=1]
```

## NBT
Every key is optional; `/summon` and `/data merge` can set just the ones you need.

| Key | Default | Meaning |
|---|---|---|
| `Width` | `2.0f` | width of the box in blocks (X and Z; the box is always square). 0.0625 to 64 |
| `Height` | `0.5f` | height of the box in blocks. 0.0625 to 64 |
| `Seats` | `4` | how many passengers it takes (0 to 16). Extra riders are dropped, also ones added with `/ride` |
| `SeatSpread` | `0.0f` | passengers sit in a ring of this radius around the centre; 0 = all on the centre |
| `SeatY` | `0.0f` | passenger height, relative to the middle of the box (passengers sit at mid height, not on top) |
| `MountY` | `0.0f` | when it rides something: height of its centre above the vehicle's seat point |
| `Carry` | `1b` | entities standing on top move and turn with it |
| `FollowYaw` | `1b` | when it rides something: turns with the vehicle |
| `Motion` | `[0,0,0]` | vanilla motion: it moves by this every tick, with vanilla air drag (x0.91 sideways, x0.98 up and down) and no gravity |
| `Rotation` | `[0f,0f]` | the yaw turns the seat ring, the facing arrow and what it carries. The collision box itself never turns (vanilla hitboxes are axis-aligned) |

All sizes and seat offsets are multiplied by the scale attribute:
```mcfunction
attribute @e[tag=deck,limit=1] minecraft:generic.scale base set 2
```

## Commands
Permission level 2 (operators, command blocks, datapack functions). `<targets>` that are not platforms are skipped.

| Command | Does |
|---|---|
| `/aura platform spawn [width] [height]` | spawns one at the command's position, facing its way |
| `/aura platform size <targets> <width> <height>` | sets `Width` / `Height` |
| `/aura platform seats <targets> <count> [spread] [seatY]` | sets `Seats`, `SeatSpread`, `SeatY` |
| `/aura platform mounty <targets> <y>` | sets `MountY` |
| `/aura platform rotate <targets> <yaw>` | turns it (same as `Rotation`) |
| `/aura platform carry <targets> <true\|false>` | sets `Carry` |
| `/aura platform followyaw <targets> <true\|false>` | sets `FollowYaw` |

## Effects
It takes only two effects; any other is refused.
- **Invisibility:** nothing is drawn at all: no box, no shadow, no hitbox outline (F3+B), no effect particles. It stays solid and keeps its passengers.
- **Glowing:** an outline around the visible box (handy while building).

When visible, it is drawn as an opaque purpur slab of its exact hitbox size, with a dark arrow on top pointing where it faces.

## How it behaves
- **Standing on it:** it blocks movement like a shulker or a boat. Players, mobs, items and armor stands land on it.
- **Moving it:** set `Motion` every tick, `/tp` it, or let it ride a mount. Whatever stands on top moves along and is turned with it when its yaw changes (unless `Carry` is off). A jump of more than 8 blocks in one tick counts as a teleport and carries nothing.
- **Riding a mount:** unlike a shulker (which sits on top of its vehicle), the platform's centre is placed on the vehicle's seat point, so it wraps around the mount's back. Raise or lower it with `MountY`. Its own vehicle and everything riding the same vehicle pass through it.
- **Big platforms:** boxes wider or taller than 3.5 blocks work, including their edges. A mod that rewrites vanilla entity collision may make the outer parts of such big boxes passable; small ones are not affected.

## Tips
- Need a floor that is not a square? Let more platforms ride the first one (it takes up to 16): each can have its own size and `MountY`, and `SeatSpread` pushes them apart into a ring. Many mounts only take one passenger, so put one platform on the mount and the rest on that platform.
- Tag your platforms (`Tags:["deck"]`) so your functions can find them, and `/kill @e[tag=deck]` cleans up.
- The platform has no AI and makes no sound; drive it with your own functions.

[← for datapack makers](datapacks.md) · [← docs index](../README.md)
