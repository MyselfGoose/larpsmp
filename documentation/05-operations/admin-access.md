# Administrator access (persistent roles, optional step-up)

## The model

- **Admin** and **server operator** are roles on the LarpSMP *account* (`account_plugin_admins`, `account_server_operators`), not Minecraft UUIDs. An operator is also an admin.
- The role persists until revoked. There is **no elevation**, no 12-hour email code and no "elevated session". Signing in as an admin is enough to open every page under `/ops`.
- Every website request re-reads the role from the database, and the plugin re-checks it for every queued command, so a revoke applies on the very next website click or queued command, even in a browser tab that is already open. In-game `/larp` commands read the same tables, but that path has not been exercised in a live game session. (Gladiators keeps a 30 s admin cache for its own listener; that is the only exception.)
- **Step-up** is an optional, per-action safeguard: a fresh emailed code (valid 30 minutes, `web_sessions.step_up_at`). It is asked for only where the command manifest has `stepUp: true` (admin grant/revoke, policy changes, large money moves, and so on) or where the platform policy says `step_up`. The code is requested at `/ops/verify`. `web_sessions.mfa_verified_at` is no longer read or written (the column stays; migrations are append-only).

## Who can do what

| | Admin | Server operator |
|---|---|---|
| Use every `/ops` page and command | yes | yes |
| Grant and revoke **admins** (`/ops/admins`, reason required, fresh code) | yes, unless they compete | yes |
| Revoke their **own** admin role from the website | no (ask another admin or use the console) | no |
| Revoke an admin who is also an operator | no (refused as `still_server_operator`) | must first remove the operator role |
| Create or remove **server operators** | no (console or an operator only) | yes |
| Edit the platform policy (`/ops/policy`) | no | yes |

An admin who also competes is still bound by the policy safeguards (`admin.self.*`, `admin.team.*`). In addition, **a competing admin who is not an operator cannot grant or revoke administrators from the website at all** (`competing_admin_appoint`, whatever the policy says): otherwise they could appoint an outsider who then acts for them, which the target-based policy cannot see. A non-competing admin or an operator does it instead. A competing operator may, judged under the team-standing rule. In-game `/larp op` is open to plugin admins as before.

## The first admin

There is no public admin registration, no auto-promoted first user and no hardcoded admin. The first admin is created in the **server console**: `/larp op <username>` (and `/larp serverop <username>` for an operator). From then on admins manage admins on `/ops/admins`.

## Audit

Every grant and revoke, from the website *and* from the console or in game, is written to `admin_audit_events` (origin WEB, CONSOLE or GAME, actor, target, outcome, reason for website changes). `/ops/admins` shows the recent permission history; `/ops/audit` shows everything.

## Revoking and cancelling

- Revoke an admin: `/ops/admins`. Their sessions stay, but the role check fails immediately.
- Cancel a queued website command: `/ops/commands` → **Cancel** (only while it is still PENDING; the plugin never claims a cancelled row). A command the plugin is already running cannot be cancelled.

## Not supported

- Restoring an archived team (the plugin has no restore command).
- Defining a capture point (done in game).
