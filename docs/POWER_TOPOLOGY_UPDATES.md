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
