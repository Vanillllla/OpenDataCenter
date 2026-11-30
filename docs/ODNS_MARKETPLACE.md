# 0.7.2.2-alpha — ODNS Marketplace

ODNS is an original in-game parody storefront, not an external website. The laptop's existing shell opens a separate orange/white UI with home, category navigation, filterable list and product detail. The random selection is chosen once per laptop view. Search uses the model ID/name, current localized item name and bundled RU/EN names. Category facets use actual Part fields, ChassisSpec, SwitchLimits, NetworkEquipment, transformer and chiller configuration; unspecified attributes are not invented. Numeric fields allow min/max, checkboxes allow multiple values, all different facets combine with AND. Scroll the filters and product list separately; product details preserve list state. Sorting by performance uses a category-specific existing numeric attribute, not a benchmark. Generic blocks without a structured parameter source have no invented specifications.

## Configuration and prices

On the server (or integrated server), odc.cfg section odns, worldPriceMultiplier defaults to 1.0. Decimal values >0 up to 1000 with at most six fractional digits are accepted; invalid configuration fails rather than silently allowing free purchases. config/odns-prices.properties is initialized on first catalogue access with provisional base NCoin prices keyed by odc registry ID. Edit and restart to apply. Base price in milli-coins times world multiplier rounds HALF_UP to the nearest milli-coin; zero and overflow are rejected. Total = rounded unit price × quantity (1–64). A single server catalogue is cached; all players see the same prices. No automatic multiplier change, discounts or dynamic prices. Price balance remains provisional. Creative battery and test rack are not sold. Catalog is restricted to actual registered ODC equipment.

## Security and purchase lifecycle

OdnsPackets uses a dedicated channel and server-thread handlers. LaptopMenu.active verifies the current player/hand/world/window. Opening ODNS obtains a server snapshot and single-use UUID; purchases require that UUID and consume it before attempting the operation. Client quoted price is only a stale-price check, not authority. Server resolves item, metadata, pack, quantity, price and bank. MARKET_PURCHASE appended to the enum (old ordinals unchanged) debits only NCoin BANK_ACCOUNT. No center or crypto balance can fund a purchase. No new economy or scheduler.

OdnsJournal stores a CRC-checked active record per bank and archived order files under world/data/odc-economy/odns-orders. PREPARED is fsynced and atomically renamed before debit. Receipt key odns:<bank>:<nonce> identifies the durable debit. On a later ODNS open, PREPARED without successful receipt is rejected; PREPARED with a successful receipt can safely proceed. DELIVERING is durably persisted before touching inventory or spawning entities. Items fill matching stacks and empty main inventory slots, then residual stacks spawn beside the player; player data is saved before DONE. DONE/REJECTED archive the record and remove the active pointer. Filesystems without atomic rename reject operation; directory sync may be platform-dependent.

**Residual crash limitation:** Minecraft's inventory and chunk entities do not share a transaction with WAL. If the process dies during DELIVERING or a spawn is cancelled, the order remains blocked; no auto-redelivery or auto-refund is performed. Administrator must inspect receipt, player inventory and world backup, then reconcile manually; no automated administrator GUI/command yet. DONE records retain purchase identity for audit but cannot prove that independently saved dropped entities survived power loss. Back up the entire world; do not delete pending records to bypass the block. Normal purchases have no extra logistics mechanic. No absolute exactly-once physical delivery claimed.

## Checks and limitations

OdnsTest checks pricing, overflow, quantity, search, multi-filter/sorting, duplicate debit, insufficient funds and journal stages/reopen. Real Forge/Cleanroom gameplay, actual packet replay, registry/asset appearance, full inventory and crash tests still require the manual checklist. No real MSPT benchmark. Catalogue characteristics and price view are cached, only visible cards are rendered. Future dynamic inflation, remote apps and delivery remain in MARKETPLACE_BACKLOG.md.

## Placed laptop (0.7.2.3)
The same ODNS window is accessible from a placed laptop. LaptopMenu.active validates the placed block, loaded chunk, world and distance, or the original portable hand session. The catalogue skips the block's duplicate registry ID and retains the original laptop product and price. No purchase/ledger changes.

## Crypto Key (0.7.3.1)
ODNS offers a new blank `odc:crypto_key` for a provisional base price of 20 NCoin (configurable; multiplied by worldPriceMultiplier). Purchases do not create wallets. Initialization is reserved for the USB integration stage; no recipe or exchange is added.
