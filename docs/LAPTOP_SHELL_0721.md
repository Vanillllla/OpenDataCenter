# 0.7.2.1-alpha — Laptop Shell

> Historical shell implementation. In 0.7.2.2 the marketplace placeholder was replaced by OdnsView/OdnsPackets. See [ODNS Marketplace](ODNS_MARKETPLACE.md).

## Implementation

The new item is odc:laptop, single-stack, no durability/FE/charge, available in the normal ODC creative tab. Its original cuboid model uses three 32x32 textures (case, keyboard, screen); the preliminary shaped recipe uses iron, glass pane, redstone and precision chip. No first-login grants or changes to existing recipes.

LaptopItem.onItemRightClick opens Forge GUI ID Menus.LAPTOP on the logical server, with the selected hand ordinal as x argument (not a block position). LaptopMenu is a slotless server container. Its canInteractWith checks exact player object, original world, alive/non-spectator state, held laptop, original hotbar slot when main hand is used, and closed state. There are no per-world maps, no persistent laptop identity, no tile searches, no custom packets and no financial calls. Minecraft closes invalid windows using normal container lifecycle. Any laptop in the original hand is accepted; individual laptop identity is not used for banking.

LaptopShell is side-independent application registry and navigation state. Only MARKET is enabled. LaptopScreen is client-only rendering code opened by the existing client GUI handler; no GUI class is referenced by LaptopItem or LaptopMenu. The virtual 440x250 canvas is centered and scales to the available GUI size, with the exact inverse transform used for clicks. The desktop displays four original icons and game-time clock; ODNS uses a separate light/orange palette, original wordmark and placeholder landing page. The other three icons never open any view, display notifications or send packets. Closing/reopening the window resets to desktop; switching pages within a session retains the shell object. No external websites are contacted.

## Future ODNS marketplace integration

In 0.7.2.2, replace LaptopScreen.market() with an application view/controller (may be split into separate classes). Keep the shell and navigation. Add catalogue, filter, product and purchase actions only then. On the server, schedule packet processing on the server thread and obtain EntityPlayerMP from the connection. Call LaptopMenu.active(player, windowId) before any action. It validates the current container, world, player and held item. sessionId() is a server-side session UUID, currently not synchronized to the client. The next update must implement a server-issued quote/request nonce and durable purchase idempotency; window IDs can be reused and are not a standalone replay defense. Use EconomyAccess.bank(player) and existing EconomyStore for NCoin, not a new balance. No payment or market logic exists in this release.

## Verification

LaptopShellTest is included in Gradle check and both core scripts; covers unique app IDs, disabled navigation, game clock, scaling/hitboxes across dimensions and session admission predicate. Resource validator includes laptop registry/model/recipe/translation checks. These are not live client or server tests.

Manual game checklist (not yet run):
- [ ] Forge and Cleanroom client and dedicated server startup.
- [ ] Craft laptop, creative tab, model in GUI, both hands, ground and item frame.
- [ ] Right click in either hand; desktop, clock, open ODNS, return home and close with X/Escape.
- [ ] No actions from DataOS, NetOS or Exchange icons.
- [ ] Change GUI Scale and resolution; mouse alignment and no clipped UI.
- [ ] Server closes session if laptop is removed, hotbar slot changes, player dies or changes world.
- [ ] Two simultaneous players have independent windows; no finance/scheduler side effects.
- [ ] English and Russian text, no missing textures.

No catalogue, purchases, power, networks, Crypto Key, exchange, inflation or automatic gift in this release. Recipe and detailed visual polish may be adjusted after real game tests. See [future ideas](MARKETPLACE_BACKLOG.md).

## Placeable laptop — 0.7.2.3

The item registry ID and recipe remain odc:laptop; it is now an ItemBlock bound to the laptop block. The original inventory model remains unchanged. The placed model scales all existing cuboids by 0.8 around the horizontal center and shifts the base to y=0. Its outer dimensions are 0.70 × 0.57 × 0.65 blocks (W/H/D); collision boxes follow base, screen and hinges. Facing follows the placing player. Placement needs a solid top surface; loss of support drops the item. Right-click on the placed laptop opens the existing desktop; Shift+right-click in air opens the portable mode. No power, tile data or ownership is stored in the block. The placed container checks loaded block, original world, alive/non-spectator player and squared distance ≤64. Both modes reuse the same ODNS session validation and personal account. Old laptop ItemStacks keep their registry ID; verify upgrade on a backup. No economy changes.

## 0.7.3.2 — USB integration
The placed laptop and DataOS terminal now persist one physical Crypto Key each. Only presence is included in public tile sync. Wallet transfers require the current server slot and one-use revision-bound token. Portable laptop market stays available without USB. See [integration details](CRYPTO_WALLET_INTEGRATION.md).

## 0.7.4.2 — Open by Biit
The installed laptop now exposes the exchange only after server validation of the physical Crypto Key. The application uses ExchangeRuntime and the existing ledger; its navigation, paged chart and trades, quote/confirm protocol and limits are documented in [OPEN_BY_BIIT.md](OPEN_BY_BIIT.md). Portable ODNS remains unchanged. Game verification is pending.

## 0.7.6.14 — Laptop-only crafting

The preliminary recipe above is historical. The only shipped crafting recipe is now `odc:laptop`, a normal shaped 3×3 recipe: glass pane ×3 across the top, iron block / diamond / iron block in the middle, stone button ×3 at the bottom. Output: one laptop. All other ODC crafting JSON files have been removed. Standard Forge crafting requires no JEI dependency or custom recipe adapter. Verify crafting and JEI display in a running client; no live check is claimed.

## 0.7.6.18 — Compact taskbar

Canvas remains 440×250; the taskbar occupies y=233–249 (17 instead of 34 units). A square pixel house returns to desktop. The duplicate USB / Crypto Key panel and all its laptop interactions are removed; the physical placed-laptop USB slot, exchange status polling and DataOS wallet panel remain. ODNS and Open by Biit use the larger application area without changing font scaling. The shop displays six product/cart rows, seven configuration slots, six candidate rows and six detail rows; exchange chart height increases by 17 units, with controls and hitboxes moved together.

## 0.8.0.11-alpha — First-use starter welcome

Every held or placed laptop window initially waits for the server's lightweight starter-status response. A player without a completed starter archive sees a full-canvas welcome card, not the desktop. Claim is an explicit nonce-bound action in an active laptop session; application requests are rejected until the server confirms the existing per-bank durable starter archive. Closing the window is always allowed. After delivery, the same laptop opens the desktop without another click. Returning players with a completed archive are not prompted again. A timeout or storage error offers a status retry, and insufficient inventory space offers another claim; no partial kit is issued. An already requested pending delivery may be recovered on a later status request. Existing purchase recovery rules remain in force. No change to kit contents or difficulty. The original ODNS claim control is retained as a claimed-status indicator for compatibility. Tested by client gate and staged inventory regressions; live GUI and multiplayer validation still required.
