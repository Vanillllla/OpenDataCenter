# OMazon Marketplace

Open the handheld or placed ODC laptop, claim the starter kit if prompted, then select **OMazon**. ODNS sells ODC hardware and assembled servers. OMazon connects the same personal NCoin bank account to the assortment chosen by the modpack author. Each player's favorites, order history and advancement checks follow their player UUID.

## Install a catalog

The integrated or dedicated server reads UTF-8 files from `config/odc/omazon/` on startup. A new directory receives `settings.json`, `categories.json` and `catalog/vanilla.json`. Every direct `catalog/*.json` file contains an array of products. File names have no gameplay meaning. Distribute this directory with the pack or install it on the server. Clients receive the server's catalog automatically.

To remove the three sample offers, delete `catalog/vanilla.json`, replace its content with `[]`, or set individual offers' `enabled` to false. Keep the top-level OMazon directory. Restart the server or reopen the singleplayer world. To disable the entire assortment, set `settings.json` to the following.

```json
{
  "enabled": false
}
```

## Find item and advancement IDs

Enable advanced tooltips with **F3+H** and hover over the item. On an administrator account, use tab completion after `/give @p ` to check registered item IDs. The 1.12 command accepts metadata after the quantity, for example `/give @p minecraft:wool 1 14`. Confirm mod-specific damage values and NBT on the actual item. Copy only its tag compound into the JSON string. SNBT supports typed numbers, lists and nested compounds. Escape embedded double quotes for JSON.

Use tab completion after `/advancement grant @p only ` to find an installed advancement. The diamond example uses the vanilla 1.12.2 resource `assets/minecraft/advancements/story/mine_diamond.json`. Server advancement progress is checked again for the actual buyer at checkout.

## A complete working configuration

Set `settings.json` to `{"enabled":true}`. Replace `categories.json` with the following array. The example uses its own categories and replaces the demo catalog.

```json
[
  {
    "id": "workshop",
    "name": "Workshop",
    "order": 10,
    "icon": "minecraft:crafting_table",
    "translations": {
      "ru_ru": "Мастерская"
    }
  },
  {
    "id": "metals",
    "name": "Metals",
    "parent": "workshop",
    "order": 10,
    "icon": "minecraft:iron_ingot",
    "translations": {
      "ru_ru": "Металлы"
    }
  },
  {
    "id": "building",
    "name": "Building",
    "parent": "workshop",
    "order": 20,
    "icon": {
      "item": "minecraft:wool",
      "meta": 14
    },
    "translations": {
      "ru_ru": "Строительство"
    }
  }
]
```

Save the following as `catalog/workshop.json`. The cable is a registered non-vanilla item from OpenDataCenter. For a third-party mod, replace `odc:data_cable` with that installed mod's actual registry ID. For example, `yourmod:your_component` is a placeholder. Localized display names can be supplied for products, bundles and categories.

```json
[
  {
    "id": "single_iron",
    "item": "minecraft:iron_ingot",
    "categories": [
      "metals"
    ],
    "price": 150
  },
  {
    "id": "odc_cables",
    "item": "odc:data_cable",
    "count": 16,
    "categories": [
      "building",
      "metals"
    ],
    "price": 80
  },
  {
    "id": "red_wool",
    "item": "minecraft:wool",
    "meta": 14,
    "categories": [
      "building"
    ],
    "price": 4
  },
  {
    "id": "named_tool",
    "item": "minecraft:iron_pickaxe",
    "nbt": "{display:{Name:\"Survey pick\"}}",
    "categories": [
      "building"
    ],
    "price": 50
  },
  {
    "id": "iron_market",
    "item": "minecraft:iron_ingot",
    "categories": [
      "metals"
    ],
    "price": 150,
    "dynamicPricing": {
      "enabled": true,
      "increasePercent": 2,
      "decreasePercent": 5,
      "decreaseIntervalSeconds": 60,
      "minMultiplier": 1,
      "maxMultiplier": 5
    }
  },
  {
    "id": "logs",
    "item": "minecraft:log",
    "categories": [
      "building"
    ],
    "price": 10,
    "stock": {
      "initial": 64,
      "max": 64,
      "restockAmount": 1,
      "restockIntervalSeconds": 20
    }
  },
  {
    "id": "diamond_supply",
    "item": "minecraft:diamond",
    "categories": [
      "metals"
    ],
    "price": 1000,
    "requirements": {
      "advancements": [
        "minecraft:story/mine_diamond"
      ],
      "mode": "all"
    }
  },
  {
    "id": "builders_kit",
    "name": "Builder's kit",
    "translations": {
      "ru_ru": "Набор строителя"
    },
    "description": "Stone, glass and a marked pickaxe",
    "categories": [
      "building",
      "metals"
    ],
    "price": 500,
    "items": [
      {
        "item": "minecraft:stone",
        "count": 128
      },
      {
        "item": "minecraft:glass",
        "count": 32
      },
      {
        "item": "minecraft:iron_pickaxe",
        "nbt": "{display:{Name:\"Survey pick\"}}"
      }
    ],
    "stock": {
      "initial": 4,
      "max": 8,
      "restockAmount": 2,
      "restockIntervalSeconds": 300
    },
    "dynamicPricing": {
      "increasePercent": 3,
      "decreasePercent": 2,
      "decreaseIntervalSeconds": 120,
      "maxMultiplier": 2
    },
    "requirements": {
      "advancements": [
        "minecraft:story/mine_diamond",
        "minecraft:story/root"
      ],
      "mode": "any"
    }
  }
]
```

## Field reference

`!` means required. ¹ Choose exactly one of `item` and `items`. ² Required inside an enabled `requirements` object. An absent optional rules object disables that mechanic. All numeric values must be JSON numbers. Use decimal notation with up to 20 significant digits and a decimal scale of at most 12. Prices must convert exactly to integer milli-NCoin.

| Field | Type | Default | Range / form | Meaning |
|---|---|---|---|---|
| `settings.enabled` | boolean | true | true / false | Enable the marketplace catalog |
| `id` | string | ! | 1–64, [a-z0-9_.:-] | Stable unique key for a product or category |
| `name` | string | * | UTF-8 | Category title (required); product label defaults to the first item's game name |
| `translations` | object | {} | locale → string | Localized names override name in the selected client language |
| `description` | string | "" | UTF-8 | Optional description |
| `enabled` | boolean | true | true / false | Hide the entry or disable this optional rules object when false |
| `parent` | string | "" | category ID | Parent category; empty for a root category |
| `order` | integer | 0 | −2³¹ … 2³¹−1 | Ascending display order among siblings |
| `icon` | string / object | — | registry ID / {item, meta, nbt} | Category icon; object uses the stack fields below |
| `categories` | string[] | ! | 1–64 IDs | Product membership; all categories must be enabled |
| `item` | string | !¹ | namespace:path | Registered item for a single offer or a bundle component |
| `items` | object[] | !¹ | 1–32 | Bundle components using item, meta, count and nbt |
| `meta` | integer | 0 | 0–32767 | Item metadata or damage; interpretation belongs to the item |
| `count` | integer | 1 | 1–65536 | Physical items per sale unit or bundle component |
| `nbt` | string | — | SNBT compound | Minecraft 1.12 compound parsed by JsonToNBT |
| `price` | number | ! | 0.001 … 9223372036854775.807 | NCoin per sale unit, exact to a thousandth; maximum multiplied price must also fit |
| `dynamicPricing` | object | — | {} | Enable shared price changes |
| `increasePercent` | number | 2 | 0–10000 | Growth per purchased sale unit |
| `decreasePercent` | number | 5 | 0–100 | Decay per elapsed interval |
| `decreaseIntervalSeconds` | integer | 60 | 1 … 2³¹−1 | Online seconds between reductions |
| `minMultiplier` | number | 1 | 0 < x ≤ 1 | Lower price bound relative to base |
| `maxMultiplier` | number | 5 | 1 … signed milli limit | Upper price bound relative to base |
| `stock` | object | — | {} | Enable shared finite supply |
| `max` | integer | 64 | 1 … 2³¹−1 | Maximum units in stock |
| `initial` | integer | max | 0 … max | Stock on first initialization |
| `restockAmount` | integer | 1 | 0 … 2³¹−1 | Units per interval; zero turns replenishment off |
| `restockIntervalSeconds` | integer | 60 | 1 … 2³¹−1 | Online seconds between replenishments |
| `requirements` | object | — | {} + advancements | Enable individual progression rules |
| `advancements` | string[] | !² | 1–32 registry IDs | Vanilla or installed custom advancements |
| `mode` | string | all | all / any | Require every advancement or at least one |

## Shopping and recovery

With JEI or HEI, press **R** over an item and select **Store purchase**. The card shows the laptop and the shop that sells the item. Offers use the connected server’s catalogue, including configured metadata and items sold as part of bundles. Prices, stock and access requirements are checked in the shop.

Search uses the current client's item names, registry IDs, mod names, custom names, bundle contents and category ancestors. Select a category to see its products, including products in its subcategories. Use the arrow beside the category name to open its subcategories. Product lists support mod and availability filters, sorting and a list/grid toggle. Click the item for its details and hover over its model for the standard tooltip. The wheel scrolls catalogs, bundle contents and the cart. Each laptop stores its own cart. It persists across closing, placing and harvesting the laptop. Players using the same placed laptop share that laptop’s cart. A paid order clears its cart. Each cart row shows its subtotal. Type a quantity or use the −64, −1, +1 and +64 buttons. Press Enter or click outside the field to apply the input. Review quantities, then explicitly confirm payment.

All buyers and dimensions share one price and supply per product ID. A quote of 150 NCoin for ten units costs exactly 1500 NCoin. After success, the price becomes `current × (1 + growth/100)^units`. Periodic decay uses `current × (1 − decay/100)^intervals`. Adjustments clamp to the configured limits and round half up to whole milli-NCoin. One bundle is one sale unit. Replenishment and decay use overworld total simulation ticks, 20 per second at normal speed. Offline hours do not advance either clock. A changed quote or stock requires a fresh confirmation. The basket shows the nearest shared parcel locker within 512 blocks. Checkout requires enough space there for every item, the required achievements and sufficient funds.

## Worlds, updates and backups

Configuration is shared by worlds. Each world's `data/odc-economy/omazon.dat` holds product state, pending orders, player favorites and history. The existing economy store holds bank receipts. A new ID initializes fresh. Moving between categories preserves state. Removing an ID hides it and retains its state and prior orders. Reusing an ID resumes that state, including elapsed online ticks for an unchanged interval. Use a new ID for a different product. Base-price changes preserve the relative price, clamped to the new bounds. Lowering stock capacity clamps existing stock. Raising it leaves the current stock unchanged. Changing an interval starts a fresh interval. Disabling a mechanic resets its state when the new configuration initializes. Enabling it again starts at its configured initial value.

Before editing or restoring, stop the server and back up the **whole world**, including `playerdata`, `level.dat`, `data/odc-economy` and the separate config directory. Keep these files from the same backup. An existing world receives OMazon data at first initialization. Older mod versions do not understand OMazon orders. Downgrade using the pre-upgrade backup.

Orders are prepared on disk before debit. Each order has a unique financial receipt. The receipt confirms payment for stock, price and locker delivery. Each dimension stores its queue and locker contents in `data/odc-economy/lockers-<id>.dat`. Opening OMazon still recovers legacy direct deliveries. Removed mod items can block a pending delivery until the item is restored. Check server logs for `[ODC] OMazon`, the file and ID. Missing items, missing advancements and invalid entries are skipped; a malformed file cannot supply products. Duplicate IDs produce a warning; the first occurrence reserves the ID. Restore a consistent backup after storage corruption. Independent rollbacks of player data, the bank or world state cannot guarantee exactly-once delivery.

## Limits

Up to 8,192 products, 512 categories, 32 ancestors, 64 category memberships, 32 bundle components and 32 advancement IDs per product. A config file is limited to 8 MiB and a compact entry to 12,000 UTF-8 bytes. A basket holds 32 distinct lines, up to 65,536 units per line, subject to available locker space and signed 64-bit totals. Favorites are limited to 256 per player. The server retains up to 64 completed orders per player. Open **Refresh** to reload all stock, prices and progression while browsing. Visible entries update periodically. Config edits require a server restart. Stock and order saves share a world snapshot; very large persistent customer histories can increase disk write latency.
