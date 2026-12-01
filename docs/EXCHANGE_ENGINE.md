# Open by Biit — 0.7.4.1-alpha

Server-only game exchange, KC/NC. No real money, external API, registered exchange packet or active application. ODNS and DataOS are unchanged except KC history now displays the correct side of an exchange.

## Баланс 0.7.6.26-alpha

Новый рынок начинает с 1 500 NC/KC, работает в коридоре 100–5 000 NC/KC и обновляется каждые 6 000 игровых тиков. Hard добавляет 5% комиссии, Normal и Easy используют 0%. Котировка показывает полную стоимость, комиссию и итог. Комиссия округляется до ближайшего милли-NCoin методом HALF_UP. Старые сделки и рыночная история читаются из существующего WAL. [Действующие настройки](GAMEPLAY_BALANCE.md)

## Market (0.7.4.1)

One state per existing overworld economy store; all dimensions share it. The overworld daylight clock is worldTime + 6000 (Minecraft tick 0 = 06:00). The default 12000-tick grid therefore updates at 12:00 and 00:00. Initial observation is created at first server tick, not backfilled. Daylight rollback does not reprocess previously completed boundaries. Sleep/forward commands process each missed rate/trend event in chronological order, max 64 per call; quotes are unavailable while catching up. The server tick checks a cheap due/retention predicate; no per-player scheduler or chunk loading. No real-time catch-up while stopped. Trend changes use elapsed game days, independent of price boundaries; if both events coincide the new trend applies. Random stream uses SHA-256 of a private 256-bit seed and durable counter; clients never receive the seed or future trend end. Price changes use uniform configured percentage ranges and clamp to bounds, rounded to milli-NC. Equal price observations are retained. The next trend excludes the old one; at least two weights must be positive.

## Configuration [exchange] in odc.cfg (restart to apply)

initialRate=100.0, minRate=20.0, maxRate=500.0 (NC per KC, up to 3 decimal places; max 1,000,000 NC/KC).
rateUpdateIntervalDays=0.5, trendMinDurationDays=2, trendMaxDurationDays=7.
bullMarketWeight=1.0, bearMarketWeight=1.0, sidewaysMarketWeight=1.0.
bullMinChangePercent=-4, bullMaxChangePercent=10; bearMinChangePercent=-10, bearMaxChangePercent=4; sidewaysMinChangePercent=-3, sidewaysMaxChangePercent=3.
historyRetentionDays=100. Days convert by multiplying 24000 and rounding half-up to whole ticks. Interval and trend durations 240 ticks through 365 days; retention 1–3650 days, max 8192 points (config combinations exceeding capacity rejected). Invalid configuration fails with diagnostic before server startup. New interval schedules the next aligned boundary strictly after the current clock or last processed cursor, whichever is later; skips old-interval backlog rather than retroactively guessing old configuration. Existing trend end is preserved; new durations/weights apply to subsequent trends. New bounds clamp on next observation or configuration adjustment; if clock is rolled back, trading remains unavailable until a new valid observation. Initial rate affects new markets only. Existing balances never reset. Retention uses elapsed market time, keeps latest observation even when older than retention, page max 256.

## Durability and trade arithmetic

Market state (including history and random counter) in MKT1 extension of existing CRC/fsynced WAL and checkpoint. Legacy frames and KEY1 remain readable. Old binaries cannot read MKT1/new kinds; back up whole world, do not downgrade. Same WAL commit path handles two-currency trades in a single Operation: appended EXCHANGE_BUY/EXCHANGE_SELL kinds, original ordinals unchanged, amount=NC milli-units, cryptoAmount=KC milli-units, rate=milli-NC/KC, marketPeriod, both accounts, actor, time and one receipt ID. from/to follow actual debit/credit direction; amountFor(account) returns correct side. Generic system/task APIs cannot post exchange kinds. On insufficient funds or overflow neither balance changes. Receipt keys bind all trade fields except display time, so replay is idempotent even after market advance. Trade history is paged from existing retained bank history (512 latest account entries; not limited by graph time); pair filter includes only this player's bank and authenticated wallet. Both accounts have the same receipt. No new balance storage.

Cost NC milli-units = KC milli-units * rate / 1000; exact integer division only. If fractional, reject rather than charge a hidden rounding spread. Minimum quantity increment in milli-KC = 1000/gcd(rate,1000), e.g. 0.001 KC at 100.000 NC, 1 KC at 100.001 NC. Future UI must display step, reject incompatible quantities, and allow user to adjust. No fee. Same price both directions, no effect on rate. Intermediate BigInteger prevents overflow; final long exact. Direction and amount are fixed in server quote.

## Future application API

ExchangeRuntime.open(player,window) only from validated Open by Biit navigation; requires live installed LaptopMenu and authenticated USB. close on navigation away; container closure already clears session. view exposes current rate/period/last, personal NC and current KC, quantity step; history(offset,count), trades(offset,count), cost(kc), quote(buy,kc), confirm(token). All called on server thread with current player/window; actual tile, range, alive/not spectator, bank identity and key are resolved every call. Application authorization and one-use quote bind menu, player, bank, wallet, port revision and market rate/period. Key removal/replacement revokes access, stale quotes cannot execute, price changes require new offer. No caller-supplied bank, wallet, amount or rate in confirm. Only send public DTO fields, not server objects or credentials. Next stage must add validated navigation, bounded requests, safe UI and cleanup; no existing handler exposes these methods. All market access is per-save, not per dimension.

## Verification and limits

Standalone ExchangeEngineTest covers clock alignment, trends, bounds, retention, deterministic catch-up and serialization, exact arithmetic, atomic purchase/sale, replay, stale quotes, authentication, concurrent debit and checkpoint/reopen. Actual Forge/Cleanroom runtime, time commands, sleep, GUI and dedicated-server integration require game checks. No change to marketplace backlog or economic balance beyond the provisional market defaults. 

## 0.7.4.2 — Open by Biit
The installed laptop now exposes the exchange only after server validation of the physical Crypto Key. The application uses ExchangeRuntime and the existing ledger; its navigation, paged chart and trades, quote/confirm protocol and limits are documented in [OPEN_BY_BIIT.md](OPEN_BY_BIIT.md). Portable ODNS remains unchanged. Game verification is pending.

## 0.7.6.13 — Percentage shortcuts

Minimum new trade is 1000 milli-KC (1 KC) for both directions, independently of the exact settlement step. Existing financial receipts remain readable and idempotent. The client calculates the purchase budget as floor(bank NC × percentage / 100), or the sale quantity as floor(wallet KC × percentage / 100). It floors the resulting KC to the exact step and respects the receiving account's representable balance. If the result is below 1 KC, no valid quantity is selected. Changing the amount invalidates any previous quote; the ordinary quote/confirm workflow remains mandatory. All calculations use integer arithmetic.
