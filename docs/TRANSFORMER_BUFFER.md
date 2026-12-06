# Transformer energy buffer — 0.8.0.7-alpha

Each physical transformer holds real energy in millijoules, independently of other transformers. Capacity = rated watts × 15 seconds × 1000 mJ/J. Default ratings:

| Tier | Rated output | Capacity |
|---|---:|---:|
| T1 | 5 kW | 75 kJ |
| T2 | 25 kW | 375 kJ |
| T3 | 100 kW | 1.5 MJ |

The actual rating follows the balance catalog. Both input and output are capped by the rating per 20-tick cycle. HE and FE share one charging limit. Real accepted input fills available storage immediately; simulated input queries never mutate storage. Fractional joules are retained, and any final indivisible external-unit excess is discarded. Charging works with no consumers while the grid is enabled. A fully loaded transformer cannot replenish its reserve at full output with only nominal input; lower demand leaves spare charging capacity.

At each scheduler settlement, the grid pays the current planned load (including the existing consumption fluctuation factor), using creative supply first, then real buffer discharge in stable source-position order. No previous receipt is credited again. A shortfall pauses unfunded work and advances the existing consecutive-shortfall protection counter; a successful cycle resets it. Nominal overload protection remains unchanged. Energy already allocated in a failed partial funding cycle is not refunded, consistent with prior conservative settlement. Switching off or tripping prevents charging/discharge but preserves the reserve. Physical grid splits/merges do not copy it. The tile is the only owner of the persisted `BufferMilliJoules` value; older worlds and newly placed transformers start empty. Saved charge is clamped to the current rating when loaded or used. No charge is created while the server is stopped. Virtual consumers use the same loaded, complete physical transformer; no independent virtual buffer or free virtual external energy exists. Partial consumer domains remain paused. After an update, load the entire data center to refresh versioned offline snapshots.

GUI: right-side battery fills from bottom to top, red/amber/green, with percentage and hover tooltip in joules. Container properties carry two 32-bit whole-joule values (capacity at max supported rating = 1.5 billion J); the server stores exact mJ in a long. Existing HE/FE capability remains input-only; no external extraction or energy item storage is exposed. Breaker state is unaffected by GUI. PowerMonitor output now reports actual discharge, not raw input receipts.

Manual tests: idle charge for 15 simulation seconds at nominal input; disconnect input, check 15 s at rated actual load or 30 s at half rated load; reconnect input and verify recharge, save/reload and charge continuity; test FE and HBM HE, mixed sources, OFF/ON, virtual consumers and partial chunks. Check graphics and tooltip in both locales. A fluctuating load can make the real duration differ from nominal; tick duration is simulation time, not wall-clock. No in-game result is claimed by this document.

> Update 0.8.0.8-alpha: see [stable mode handoff](PERSISTENT_TRANSITIONS.md). Temporary attachment gaps do not constitute a confirmed overload.

> Update 0.8.2.7-alpha: the physical input quota is independent of the output graph. A TRIPPED transformer can accept real HE/FE into its buffer while output remains disabled; manually reset after recharging. OFF still stops charging. HBM subscription is refreshed on the current conductor and detached on tile unload/removal. See [recovery details](TRANSFORMER_INPUT_RECOVERY.md).
