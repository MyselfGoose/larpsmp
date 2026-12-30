# Day 5 finale

**Status:** Event **Confirmed** by stakeholders (S-01 to S-14 in [traceability](../../06-roadmap/traceability.md)). Plugin systems **Implemented** (FN-A to FN-D, migrations V021 to V024). Live website view **Implemented** (WEB-H). The finale world build is ops. **Not yet played through in the real game.**

The finale does **not** change the win condition: the highest team wealth at the cutoff still wins ([Ending and schedule](../ending-and-schedule.md)). Finale money (kills, captures, eggs, kits) simply moves wallets like any other day.

## Shape

```text
STAGE_ONE (3 capture points, one at a time)
  → INTERMISSION_ONE (3 minutes, fighting allowed)
  → STAGE_TWO (the same 3 points again)
  → INTERMISSION_TWO (3 minutes)
  → EGG_ESCAPE (5 eggs, one at a time, to the portal)
  → END: everyone is restored to their survival body
```

## Separate map

- The finale runs in its own world. On start, every competitor's survival body (inventory, location, stats) is saved, they are cleared, and they are teleported to the finale spawn.
- Competitors who join late are pulled in when they connect. Their saved body is taken once and never overwritten.
- When the finale ends or an admin stops it, everyone gets their saved survival body back. Nothing from the finale map comes home with them.
- Finale state survives a server restart and resumes where it was.

## Combat, deaths and kits

- Normal kill money applies. Finale kills count on `/top kills`.
- Items drop on death (no keep-inventory). Players respawn at the finale spawn with about **10 seconds** of spawn protection. It ends early the moment they attack.
- Each life, a player may buy the admin-saved kit **once** for **$10** with `/finale kit`. It is offered on arrival and after every respawn.

## Stages 1 and 2: captures

- Three points open in a fixed order, one at a time. The next opens only after the previous is captured.
- Capture is **3× faster** than daily captures. Occupancy, majority and decay work the same way.
- Each capture pays the capturing team **$50**, split across the roster. Stage 2 pays again for the same points.
- Finale captures do **not** count towards daily capture completions.

## Stage 3: egg escape

- Five dragon eggs spawn **one at a time**. Egg N+1 appears only after egg N is delivered through the portal.
- Pick up an egg by interacting with it. The server announces who has it, and the carrier glows.
- The egg cannot be dropped or moved. The carrier has **2 minutes** to reach the portal, or the egg returns to its spawn.
- If the carrier dies or disconnects, the egg returns to its spawn. The carrier keeps fighting.
- Delivering an egg through the portal pays the carrier's team **$50** (configurable, `0` allowed). The carrier then becomes a **spectator for the rest of the finale**.
- The fifth delivery ends the finale and restores everyone.

## Exclusivity

The finale cannot run at the same time as daily captures, Ace Hunt or Gladiators. Each blocks the others from starting.

## Admin commands

Set up the map first, in-game on the finale world:

- `/larp finale define world <name>`
- `/larp finale define spawn` (stand on the arrival point)
- `/larp finale define point <1-3> pos1|pos2` (capture points)
- `/larp finale define egg <1-5>` (egg pads)
- `/larp finale define portal pos1|pos2` (delivery volume)
- `/larp finale kit save` (saves the kit from your inventory)

Run it with `start`, `pause`, `resume`, `skip-stage`, `stop`, `status` and `reload`, plus `egg return|skip` for stuck eggs. Skips pay nothing.

Players: `/finale kit`.

## Config (`finale.*` in `config.yml`)

| Key | Default |
|-----|---------|
| `intermission-seconds` | 180 |
| `kit-price` | 10 |
| `spawn-protection-seconds` | 10 |
| `capture-speed-multiplier` | 3 |
| `egg-carry-seconds` | 120 |
| `egg-team-reward` | 50 |

`egg-carry-seconds` and `egg-team-reward` are read when the plugin starts. `/larp finale reload` does not re-read them.

## Website

`/events/finale` on the public site shows the live phase, timers, capture progress, the egg carrier, delivered count and spectators.

## Still to do (ops)

- Build the finale world (points, egg pads, portal) and define it with the commands above.
- Playtest the full run in the game: teleport and restore, drops and respawn, capture speed, egg pickup, glow, the portal and spectator mode. None of this has been tested in-world yet.

Detailed specs: [Day 5 finale category](../../06-roadmap/categories/02-day-five-finale/README.md).
