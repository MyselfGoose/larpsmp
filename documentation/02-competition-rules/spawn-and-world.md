# Spawn and world

**Status:** Spawn protection rules **Confirmed** and **Implemented** (`spawn/` package). Map build list **Planned**. World border / seed / difficulty mostly **Open**.

## Spawn protection

**Confirmed (GitHub issue #19) — supersedes the earlier "10 seconds after respawn" rule:**

- Spawn is **permanently safe** from other players, for as long as a player is inside.
- Players inside spawn cannot damage other players either.
- Escaping a fight into spawn is handled by **host rules and fines**, not by the plugin.
- Protection prevents **player-caused damage** only.
- Environmental damage (mobs, fire, lava, falling, hunger, etc.) remains active.
- Spawn blocks **cannot be broken**.

### Implementation details

| Topic | Choice |
|-------|--------|
| Boundary | Axis-aligned box in `config.yml` (`spawn.region`), set with `/larp spawn define pos1\|pos2 [x y z]` |
| Scope | Checked from where the victim and attacker stand when the hit lands |
| Projectiles / pets / TNT / crystals | **Cancelled** when the damage resolves to another player |
| Placed lava/fire | **Not cancelled** (treated as environmental for protection; kill attribution may still credit ownership) |
| Block place | Allowed; only **break** is cancelled inside the region |
| Region undefined | No protection and no block lock until corners are defined |

## Map requirements (build checklist)

Needed for the event (design / build; not all plugin work):

- Spawn and gathering area for twelve competitors + admins
- Auction space at spawn (representatives can stand and see lot info)
- Gladiator arena for three teams (coliseum with spectator seats separated by barriers — see [Gladiators](events/gladiators.md))
- Two to four capture locations with clear platforms and visible boundaries
- Survival space for three team bases and resource gathering
- Ace Hunt separated territories / islands (see [Ace Hunt](events/ace-hunt.md))

**Suggestion:** Name capture points (e.g. Quarry, Tower, Ruins) so chat messages are readable.

## Unchosen world settings

**Open:** map size, world border, seed, difficulty, base rules, item restrictions, event travel distances.

**Suggestion (travel):** normal survival travel for capture points; admin teleportation for Gladiators and auctions.

## Capture visual boundaries

**Suggestion:** differently coloured platform + corner markers (pillars/banners) + occasional particles. Physical markings matter even if particles are disabled.

## Hosting context

Hosting provider, region, RAM, and budget are ops decisions outside this repository.
