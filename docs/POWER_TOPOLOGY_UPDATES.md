# Electrical topology updates (0.6.4.11)

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Исторические сведения о тестировании при выпуске сохранены / historical release-time test reports retained.
## Architecture
- Network: loaded LAN components; PhysicalNetwork: persistent LAN/WAN index and bandwidth routes. These are distinct from PowerGrid.
- PowerGrid: connected electrical domains through power cables, closed relays, allowed equipment contacts. One watt-tick budget per domain per 20 world ticks.
- ExternalWindow: actual HE/FE receipts during a 20-tick interval. Each transformer has a per-source limit and shares the remaining grid demand. Closed receipts are claimed once per source, even when electrical domains merge or split.
- Network.invalidate clears LAN cache and marks power topology dirty. PowerGrid.begin commits the new graph before the scheduler reserves power. Existing current-window receipts remain valid until settlement; actual removal or disconnection is checked against the new graph at the next boundary.
- PowerState: persistent breaker latches and last verified electrical footprint. Ordinary block placement no longer cancels payment windows. Explicit switching and tripping still cancel them.
- ClusterScheduler: plans resource allocations, checks power/thermal constraints, settles only funded work. OfflineState saves certified footprints for unloaded equipment; invalidated snapshots cannot be simulated until verified again.
- New demand exceeding previously received energy can require a fresh interval. No free progress; a provisional funding pause is not a breaker trip. Actual sustained shortfall still trips.
## Manual regressions (Forge 1.12.2 + HBM) — confirmed by project owner
1. [x] Start a task on a stable powered rack. Add/remove DATA/fiber cable, decorations, and an unpowered rack. The existing electrical receipt and breaker stay intact.
2. [x] Extend an energized power cable without load, add a source, then add a small load within capacity. Existing servers retain enabled state; no false terminal power lost warnings. Higher demand may need a new funding interval.
3. [x] Merge/split two powered grids. Each receipt belongs to the source that actually paid it, never duplicated. Disconnect the only source or exceed the rating: real protection must still trip.
4. [x] Toggle transformer and relay, then reconnect. Manual restart requirements for actual faults remain.
5. [x] Repeat near chunk boundaries, with unloaded consumers and with HBM/FE. Check no free progress and no duplicate credit. Full restart recovery is a separate known issue.
6. [x] Task list: all four catalogs, active/history, scrolling to final row and Details, resource assignment and contract acceptance.

## 0.6.4.12: Fixed-load settlement and indicators
- Powered devices reserve load provisionally without publishing Online. The scheduler may use the plan for routing, then commits actual device state at settlement.
- If aggregate demand grows beyond the receipt, fixed terminal/network loads are admitted from one actual funded budget (previously online first). Racks and chillers remain paused on insufficient aggregate funding; virtual settlement still requires full funding. A real grid trip clears all plans immediately.
- Transformer lamp is based on its own measured receipt, independent of total grid demand confirmation. No receipt means no green lamp.
- [x] Manual regression: while jobs run, repeatedly add/remove DATA, NET, coolant and power branches; check existing monitors and source lamps do not blink when their own loads are covered. Add an unfunded terminal, remove external input, and overload the grid; verify that unpaid devices remain off and true faults still trip.

## 0.7.5.2 — Power Grid Recovery
A source-less live domain which has not just lost its previously supplied consumers stays dark without a synthetic TRIPPED latch. A later merge can therefore start supplying a cold terminal/racks without inheriting a false fault. An actual source disconnection from a previously funded live domain, a rated-capacity overload, real saved latches and manual OFF retain protection. Legacy saved false latches cannot be distinguished from actual faults; reset the breaker manually once after joining a healthy installation if necessary.
External supply failure uses consecutive closed insufficient windows with an exact matching footprint and source identities. Default 3 windows of 20 ticks; config energy.externalShortfallWindows=1..10. A sufficient window resets the streak; changed topology starts a new streak and still claims each surviving source receipt once. The threshold affects the breaker latch only. Actual funding, priority for fixed loads, unpaid rack/chiller pauses and no unpaid compute/rewards remain unchanged. The incomplete/partial unloaded topology path retains its conservative interruption protection. No stored energy buffer or new chunk tickets.

New manual tests (not yet run):
- [ ] HBM: 1–2 transformers, network terminal and two antennas; separately place four empty racks and DataOS without supply, wait, join via power cable. Cold branch must not pre-trip the live grid; newly funded equipment starts after receipt settlement.
- [ ] Repeat with FE, mixed supply, source split/merge, temporary one/two-window HBM input deficit and recovery. No duplicate energy, unpaid work or cooling.
- [ ] Sustained external deficit trips after configured consecutive windows; exceeding nameplate or removing the only supply still protects. Manually switched off and persisted real faults remain latched.
- [ ] Check old worlds: a previous false latch may require a one-time manual reset; no saved fault is silently erased.

## 0.8.0.10-alpha — Reconnection without synthetic breaker trips

Root cause: the previous-supply check made a disconnected live consumer fragment persist TRIPPED even though it contained no breaker/source. A subsequent cable placement merged its saved cell latches into an energized grid using the strongest-state rule. This explains why cold equipment could connect once but reconnecting after a scheduler cycle failed even at very low demand.

A live fragment without a source cannot create a capacity-trip latch. It has zero funded power; terminal/antenna/chiller power checks fail normally, and racks still stop unpowered servers through their normal protection. At domain reset, a complete verified source-free live footprint drops obsolete TRIPPED marks (including inherited marks after splitting a genuinely tripped grid); actual source latches are never cleared by this cleanup. OFF marks, incomplete footprints and virtual protection are retained. The source-bearing side of an actual trip still requires manual reset. If an old false trip has already propagated to a source, its stored state cannot safely be distinguished from a genuine trip: reset that breaker once manually after confirming adequate supply. Existing energy buffer and receipt accounting are unchanged.

Regression: connect a low-power device to a charged transformer; wait several cycles; remove cable, wait at least four seconds, reconnect, repeat five times. Repeat with DataOS, network terminal, antenna and chiller with an active coolant circuit; verify genuine overload and manual OFF still remain latched, no power or income during disconnection, and no reset of an actual tripped source. Repeat with an old saved detached branch, and near chunk boundaries. Pure protection/budget tests cover the policy; live Forge/HBM verification remains to be done.
