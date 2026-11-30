# LarpSMP Testing Handbook — Coverage Inventory

Statuses: `NOT INVESTIGATED` · `INVESTIGATED` · `DOCUMENTED` · `VERIFIED` · `BLOCKED` · `NOT APPLICABLE`

Verified means the handbook text was checked against the MoneyEvent implementation while writing.

Plugin: MoneyEvent **0.1.0** · Minecraft / Paper **1.21.11** · Package `com.larpsmp.moneyevent`

---

## Features and systems

| ID | Item | Status | Guide section | Notes |
|----|------|--------|---------------|-------|
| F-01 | Competition overview / win condition | DOCUMENTED | Ch.3 | Highest team wealth = sum of personal wallets |
| F-02 | Pre-join authentication (dialogs) | DOCUMENTED | Ch.6 | Paper Dialogs; auth.messages in config.yml |
| F-03 | Email verify + recovery | DOCUMENTED | Ch.6 | Resend; code pepper required |
| F-04 | Account-linked wallets | DOCUMENTED | Ch.7 | Whole dollars; non-negative |
| F-05 | Competitor starting balance $200 | DOCUMENTED | Ch.7 | Once on first competitor enrollment |
| F-06 | Wallet HUD / sidebar | DOCUMENTED | Ch.7 | Team Money, Wallet, top teams/players |
| F-07 | Teams (create/assign/captain/tier) | DOCUMENTED | Ch.7, 14 | Not auto-seeded |
| F-08 | Competitor / spectator roles | DOCUMENTED | Ch.4, 14 | Mutually exclusive |
| F-09 | Plugin admin / server operator | DOCUMENTED | Ch.13 | DB-backed; not Bukkit permission nodes |
| F-10 | Player state (body) persistence | DOCUMENTED | Ch.8 | Per account; autosave |
| F-11 | Combat kill attribution (60s) | DOCUMENTED | Ch.8 | KillDeathListener → MoneyService |
| F-12 | Death payment + shortfall + rescue | DOCUMENTED | Ch.8 | Implemented; economy.md outdated |
| F-13 | Kill money scopes | DOCUMENTED | Ch.15 | global / event / player |
| F-14 | Spawn region + respawn protection | DOCUMENTED | Ch.8, 16 | 10s default; break lock |
| F-15 | Capture points | DOCUMENTED | Ch.9, 17 | $50 payout implemented |
| F-16 | Mystery shulker auctions | DOCUMENTED | Ch.10, 17 | Manual delivery |
| F-17 | Ace Hunt | DOCUMENTED | Ch.11, 17 | Points only; config points unused by scorer |
| F-18 | Gladiators | DOCUMENTED | Ch.12, 17 | Separate payout step |
| F-19 | Offline /pay notifications | DOCUMENTED | Ch.7 | PaymentNotificationStore |
| F-20 | Team totals visibility toggle | DOCUMENTED | Ch.15 | /larp visibility teamtotals |
| F-21 | Competition calendar / auto-end | NOT APPLICABLE | Ch.3, App | No plugin automation — documented as host-owned |
| F-22 | /larp money history | NOT APPLICABLE | App | Not implemented — documented as absent |
| F-23 | auth.auto-login-bound-uuid | DOCUMENTED | Ch.6, App | Loaded; unused in AuthConnectionListener |
| F-24 | Capture floating text | NOT APPLICABLE | App | Not implemented — documented as absent |
| F-25 | Ace Hunt / Gladiators mutual exclusion | DOCUMENTED | Ch.17 | Enforced in services |

---

## Player commands

| ID | Command | Status | Guide section |
|----|---------|--------|---------------|
| C-P-01 | `/help` (+ alias `/larphelp`) | DOCUMENTED | Ch.19 |
| C-P-02 | `/balance [player]` | DOCUMENTED | Ch.19 |
| C-P-03 | `/pay <player> <amount>` | DOCUMENTED | Ch.19 |
| C-P-04 | `/top <teams\|money\|kills>` | DOCUMENTED | Ch.19 |
| C-P-05 | `/team` | DOCUMENTED | Ch.19 |
| C-P-06 | `/team balance` | DOCUMENTED | Ch.19 |
| C-P-07 | `/bid <amount>` | DOCUMENTED | Ch.19 |
| C-P-08 | `/auction pay` | DOCUMENTED | Ch.19 |
| C-P-09 | `/gladiator` | DOCUMENTED | Ch.19 |
| C-P-10 | `/gladiator ban <kit>` | DOCUMENTED | Ch.19 |

---

## Admin commands — money & accounts

| ID | Command | Status | Guide section |
|----|---------|--------|---------------|
| C-A-01 | `/larp money give\|take\|set` | DOCUMENTED | Ch.20 |
| C-A-02 | `/larp killmoney …` | DOCUMENTED | Ch.20 |
| C-A-03 | `/larp killreward set <1-4> <amount>` | DOCUMENTED | Ch.20 |
| C-A-04 | `/larp visibility teamtotals show\|hide` | DOCUMENTED | Ch.20 |
| C-A-05 | `/larp op\|deop\|ops` | DOCUMENTED | Ch.20 |
| C-A-06 | `/larp serverop\|serverdeop\|serverops` | DOCUMENTED | Ch.20 |

---

## Admin commands — teams

| ID | Command | Status | Guide section |
|----|---------|--------|---------------|
| C-T-01 | `/larp teams` (UI) | DOCUMENTED | Ch.20 |
| C-T-02 | `/larp team list\|create\|rename\|color\|delete\|set\|unset` | DOCUMENTED | Ch.20 |
| C-T-03 | `/larp captain set\|clear` | DOCUMENTED | Ch.20 |
| C-T-04 | `/larp tier set\|clear\|list` | DOCUMENTED | Ch.20 |
| C-T-05 | `/larp role set\|clear` | DOCUMENTED | Ch.20 |

---

## Admin commands — world & events

| ID | Command | Status | Guide section |
|----|---------|--------|---------------|
| C-W-01 | `/larp spawn define\|status\|reload` | DOCUMENTED | Ch.20 |
| C-W-02 | `/larp capture start\|pause\|resume\|stop\|status\|define\|reload` | DOCUMENTED | Ch.20 |
| C-Auct-01 | `/larp auction session start` | DOCUMENTED | Ch.20 |
| C-Auct-02 | `/larp auction payee\|rep\|open\|countdown\|close\|forfeit\|delivered\|status\|end` | DOCUMENTED | Ch.20 |
| C-AH-01 | `/larp acehunt ace\|hunt\|cycle\|define\|spawn\|y\|lockup\|prep\|begin\|stop\|status\|reload` | DOCUMENTED | Ch.20 |
| C-G-01 | `/larp gladiators arena\|spawn\|barriers\|kit\|open\|stop\|schedule\|lineup\|fight\|winner\|duel\|ban\|quota\|points\|payout\|status\|reload` | DOCUMENTED | Ch.20 |

---

## Workflows

| ID | Workflow | Status | Guide section |
|----|----------|--------|---------------|
| W-01 | Local server bootstrap | DOCUMENTED | Ch.5 |
| W-02 | Sign up → verify → join | DOCUMENTED | Ch.6 |
| W-03 | Log in on reconnect | DOCUMENTED | Ch.6 |
| W-04 | Password / username recovery | DOCUMENTED | Ch.6 |
| W-05 | Grant first plugin admin from console | DOCUMENTED | Ch.13 |
| W-06 | Build roster (teams, captain, tier, competitor) | DOCUMENTED | Ch.14 |
| W-07 | Host capture session | DOCUMENTED | Ch.17 |
| W-08 | Host auction session | DOCUMENTED | Ch.17 |
| W-09 | Host Ace Hunt | DOCUMENTED | Ch.17 |
| W-10 | Host Gladiators + payout | DOCUMENTED | Ch.17 |
| W-11 | Death settlement (player view) | DOCUMENTED | Ch.8 |
| W-12 | Issue reporting | DOCUMENTED | Ch.21 |

---

## Roles and permissions

| ID | Role | Status | Guide section |
|----|------|--------|---------------|
| R-01 | Unauthenticated | DOCUMENTED | Ch.4, 6 |
| R-02 | Registered account (wallet) | DOCUMENTED | Ch.4 |
| R-03 | Competitor | DOCUMENTED | Ch.4 |
| R-04 | Spectator (account) | DOCUMENTED | Ch.4 |
| R-05 | Captain | DOCUMENTED | Ch.4 |
| R-06 | Auction representative | DOCUMENTED | Ch.4, 10 |
| R-07 | Plugin admin | DOCUMENTED | Ch.13 |
| R-08 | Server operator | DOCUMENTED | Ch.13 |
| R-09 | Console | DOCUMENTED | Ch.13 |

---

## Edge cases and troubleshooting

| ID | Scenario | Status | Guide section |
|----|----------|--------|---------------|
| E-01 | Auth timeout / DB down / already online | DOCUMENTED | Ch.6, 22 |
| E-02 | Pay self / insufficient funds / offline pay | DOCUMENTED | Ch.7, 22 |
| E-03 | Friendly fire / no tier / non-competitor death | DOCUMENTED | Ch.8 |
| E-04 | Rescue threshold | DOCUMENTED | Ch.8 |
| E-05 | Capture no eligible points / already captured today | DOCUMENTED | Ch.9, 17 |
| E-06 | Auction countdown lock / forfeit / wrong /pay | DOCUMENTED | Ch.10 |
| E-07 | Ace Hunt incomplete territory / other event live | DOCUMENTED | Ch.11, 17 |
| E-08 | Gladiators fight quota / payout already done | DOCUMENTED | Ch.12, 17 |
| E-09 | Email sandbox recipient limit | DOCUMENTED | Ch.5, 22 |
| E-10 | Team totals hidden | DOCUMENTED | Ch.7, 15 |

---

## Testing procedures

| ID | Area | Status | Guide section |
|----|------|--------|---------------|
| T-01 | Automated vs manual scope | DOCUMENTED | Ch.21 |
| T-02 | Auth / wallet / pay checklists | DOCUMENTED | Ch.21 |
| T-03 | Teams / roles checklists | DOCUMENTED | Ch.21 |
| T-04 | Combat / spawn checklists | DOCUMENTED | Ch.21 |
| T-05 | Capture / auction / Ace Hunt / Gladiators checklists | DOCUMENTED | Ch.21 |
| T-06 | Issue report template | DOCUMENTED | Ch.21 |
| T-07 | Testing boundaries (no prod DB) | DOCUMENTED | Ch.21 |

---

## Update log

| Date | Change |
|------|--------|
| 2026-11-30 | Initial inventory from code investigation (controllers, services, config.yml, documentation/). All rows INVESTIGATED pending chapter authorship. |
| 2026-11-30 | Handbook authored and PDF rendered (127 pages). Rows set to DOCUMENTED; command syntax verified against controllers during chapter writing. Live Minecraft screenshots BLOCKED (no client capture in build environment); interface figures labeled reconstructions. |
| 2026-11-30 | Compact rewrite (v1.1): collapsed to 9 sections, target ≤30 pages. |
