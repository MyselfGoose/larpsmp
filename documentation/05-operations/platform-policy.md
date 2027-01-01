# Platform policy (operator-editable rules)

Rules that used to be hardcoded now live in the `platform_policy` table (V031) and are edited by **operators** on `/ops/policy` (operator + fresh email code; every change is an audited `policy.set` web command; the **Reset to default** button sends `policy.set` with the value `default`, which deletes the stored row). The plugin reloads them every 10 s and right after a change, so no restart is needed. A missing, unknown or invalid stored value is the default below, so a bad row can never widen what an admin may do. The setting list is `src/main/resources/policy-settings.json`, copied to `web/src/lib/policy-settings.json`; a test fails if the copies or the `policy.set` manifest drift.

## Competing admins

An admin can also be a competitor. The guard (`AdminPolicyGuard`, run off the main thread for every admin command) classifies the command's target against the acting admin: **self**, **own team** (a teammate, or moving someone onto the admin's team), or **anyone else**. Only the first two are restricted.

| Setting | Default | Covers |
|---|---|---|
| `admin.self.money` | deny | money give/take/set on your own account |
| `admin.team.money` | step_up | money on a teammate (moves your team's total) |
| `admin.self.standing` | step_up | role, tier, team, visibility aimed at yourself |
| `admin.team.standing` | step_up | the same on a teammate or onto your team |

Choices are `deny`, `step_up` (fresh email code within 30 minutes) or `allow`. Operators who do not compete are unaffected by the team rules; set the self rule to `allow` if operators should be able to correct their own account.

## Money safeguards

| Setting | Default |
|---|---|
| `admin.money.step_up_over` | 100 (one give/take above this needs a fresh code) |
| `admin.money.window_minutes` | 10 |
| `admin.money.window_step_up_over` | 100 (rolling total of applied give/take by that admin) |
| `admin.money.window_cap` | 0 (none; otherwise a hard refusal, even with a fresh code) |
| `admin.commands_per_10_min` | 60 (website command throttle per account) |

The rolling total sums the admin's own applied `money.give` / `money.take` web commands in the window, so splitting a large change into small ones still hits the limit. Changes made in-game with `/larp` are not counted; the in-game commands keep their own rules.

## Public visibility

`public.link_totals_and_players` (default **on**): while `/larp visibility teamtotals hide` is active the public site also hides player standings, player balances and the amounts of ADD/REMOVE/SET/TRANSFER/REVERSAL events, because visitors could otherwise add the visible player balances up and recover the hidden team totals. Turn it off only if you accept that. Hiding a single player while totals are visible remains derivable (team total minus the others); hide whole teams' players or use `allplayers hide` when that matters. Known limit: a kill payment (`DEATH_PAYMENT`) stays visible, and when the victim had less than the reward it equals their whole balance, so a broke victim's balance can be read from the feed.

## Deploying

V031 creates the table and replaces three public views in place (same columns). Back up first, let the plugin migrate, then re-run `scripts/create-web-roles.sh` (it grants `platform_policy` to the web app role) and `scripts/verify-web-roles.sh` before relying on the Policy page.
