# LarpSMP — product truth

## What it is
A five-day Minecraft money competition: 12 competitors in 3 teams (Red, Blue, Yellow). The **team with the most money at the final cutoff wins**. Money moves through kills (death payouts), captures, auctions, Ace Hunt, Gladiators, rescues, transfers and admin adjustments. The Paper plugin (`com.larpsmp.moneyevent`) is the bank and the only owner of game state. The website reads, and asks the plugin to act.

## Who arrives, and where they are
| Area | Who | Scene | Mode |
|---|---|---|---|
| Public site (`/`, standings, teams, players, events, activity) | Competitors between sessions, friends and viewers following along | Phones in the evening, sometimes a shared screen during the finale; dark rooms | Read / Experience |
| Public updates (`/updates`) | Anyone curious how the event was built; returning competitors checking what changed | Phone or desktop, unhurried | Read |
| Player portal (`/me`) | The 12 competitors, spectators | Mid-session checks: "what's my balance, who killed me, who's our auction rep" | Operate (light) |
| Ops centre (`/ops`) | 1–3 admins/operators running the event | Desktop next to the Minecraft client, under time pressure during live events | Operate (dense) |

## What must be true
- Team wealth is the score. Every page that shows standings leads with it.
- The plugin is authoritative. Web actions are **requests**: show their state honestly (queued, running, done, rejected, expired, unknown) and never pretend success.
- Hidden balances stay hidden: respect `hidden_balance_accounts`, the global visibility switches and amount masking in the public read model.
- No coordinates, inventories or live positions on public pages (competitive integrity).
- Admin power needs a plugin-issued email code (12 h elevation, 30 min step-up for sensitive actions).
- No website payments, bidding or kit purchases.

## Voice
Plain, confident, a little dry. The bank's language for money ("issued", "ledger", "the bank closes at the final cutoff"), plain English for everything else. Never militaristic. Times in the competition time zone (`Europe/London` by default), money as whole dollars `$1,240`.

## Anti-goals
- A marketing landing page. The home page is the live board, not a pitch.
- Esports/neon clichés, fake live data, decorative charts without data.
- Admin UI that hides what a command will do or what it did.
