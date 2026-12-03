# 0.7.2.2-alpha — ODNS Marketplace

ODNS is an original in-game parody storefront, not an external website. The laptop's existing shell opens a separate orange/white UI with home, category navigation, filterable list and product detail. The random selection is chosen once per laptop view. Search uses the model ID/name, current localized item name and bundled RU/EN names. Category facets use an explicit buying-oriented whitelist of actual Part fields, ChassisSpec, SwitchLimits, NetworkEquipment, transformer and chiller configuration; unspecified attributes are not invented. Since 0.7.5.6, numeric facets have dual-handle inclusive ranges snapped to catalogue values (keyboard arrows, Home/End after selecting a handle), categorical compatibility checkboxes allow multiple values, and all different facets combine with AND. Constant or absent attributes are omitted. Cross-category search has only the price facet. Scroll the filters and the five-card product list separately; product details preserve list state and all original technical specifications. Sorting is by ascending or descending price. Generic blocks without a structured parameter source have no invented specifications.

## Стартовый комплект и цены 0.7.6.26-alpha

В категории готовых серверов появляется бесплатный заказ на комплект дата-центра. Сервер резервирует один номер заказа на постоянный банковский профиль и сохраняет комплектацию до выдачи. Статус выдачи и перенос предметов записываются вместе в NBT игрока. При заполненном инвентаре заказ остаётся ожидающим. Получение комплекта обходит денежное списание, исторический журнал платных покупок работает по обычным правилам.

Поставляются 18 готовых конфигураций. Стандартная цена каждой равна 93% базовой суммы корпуса и деталей. Верхний предел инфляции Normal даёт множитель ×3,5. [Состав комплекта и цены](GAMEPLAY_BALANCE.md)

## Configuration and prices (historical)

Standard prices ship in `odc/balance/default/economy/prices.json` as integer milli-NCoin. OpenDataCenter 0.7.6.4 imports legacy prices and inflation settings into the lower-priority layer described in [Balance profiles](BALANCE_PROFILES.md). Previously converted price data is honored during that import. The paragraph below records the earlier configuration and the retained pricing formula.

On the server (or integrated server), odc.cfg section odns, worldPriceMultiplier defaults to 1.0. Decimal values >0 up to 1000 with at most six fractional digits are accepted; invalid configuration fails rather than silently allowing free purchases. config/odns-prices.properties is initialized on first catalogue access with provisional base NCoin prices keyed by odc registry ID. Edit and restart to apply. Base price in milli-coins times world multiplier rounds HALF_UP to the nearest milli-coin; zero and overflow are rejected. Total = rounded unit price × quantity (1–64). The base catalogue is cached; the effective price catalogue is rebuilt only when the multiplier changes. Since 0.7.5.11, `inflationScoreStep` (default 4000) and `inflationPercent` (default 5, 0 disables) configure additive inflation: effective multiplier = worldPriceMultiplier × (1 + floor(globalScore / inflationScoreStep) × inflationPercent / 100). All players and dimensions share one durable score counter in the economy WAL. Actual earned contract Score and confirmed mining/service compute-rate equivalents are counted; paused, unfunded, duplicated settlement, transfers and purchases do not count. Existing worlds start tracking at zero. Prices are rounded once from raw base prices; extremely large inflated unit prices saturate at the maximum representable long, and order totals remain checked. Catalogue refresh on opening, R, or stale quote; an old quote is rejected before debit. Price balance remains provisional. Creative battery and test rack are not sold. Catalog is restricted to actual registered ODC equipment.

## Security and purchase lifecycle

OdnsPackets uses a dedicated channel and server-thread handlers. LaptopMenu.active verifies the current player/hand/world/window. Opening ODNS obtains a server snapshot and single-use UUID; purchases require that UUID and consume it before attempting the operation. Client quoted price is only a stale-price check, not authority. Server resolves item, metadata, pack, quantity, price and bank. MARKET_PURCHASE appended to the enum (old ordinals unchanged) debits only NCoin BANK_ACCOUNT. No center or crypto balance can fund a purchase. No new economy or scheduler.

OdnsJournal stores a CRC-checked active record per bank and archived order files under world/data/odc-economy/odns-orders. PREPARED is fsynced and atomically renamed before debit. Receipt key odns:<bank>:<nonce> identifies the durable debit. On a later ODNS open, PREPARED without successful receipt is rejected; PREPARED with a successful receipt can safely proceed. DELIVERING is durably persisted before touching inventory or spawning entities. Items fill matching stacks and empty main inventory slots, then residual stacks spawn beside the player; player data is saved before DONE. DONE/REJECTED archive the record and remove the active pointer. Filesystems without atomic rename reject operation; directory sync may be platform-dependent.

**Residual crash limitation:** Minecraft's inventory and chunk entities do not share a transaction with WAL. If the process dies during DELIVERING or a spawn is cancelled, the order remains blocked; no auto-redelivery or auto-refund is performed. Administrator must inspect receipt, player inventory and world backup, then reconcile manually; no automated administrator GUI/command yet. DONE records retain purchase identity for audit but cannot prove that independently saved dropped entities survived power loss. Back up the entire world; do not delete pending records to bypass the block. Normal purchases have no extra logistics mechanic. No absolute exactly-once physical delivery claimed.

## Checks and limitations

OdnsTest checks pricing, overflow, quantity, search, multi-filter/sorting, duplicate debit, insufficient funds and journal stages/reopen. Real Forge/Cleanroom gameplay, actual packet replay, registry/asset appearance, full inventory and crash tests still require the manual checklist. No real MSPT benchmark. Catalogue characteristics and price view are cached, only visible cards are rendered. The current list of selected ideas for future updates is maintained in [OpenDataCenter-SELECTED-IDEAS.md](../OpenDataCenter-SELECTED-IDEAS.md).

## Placed laptop (0.7.2.3)
The same ODNS window is accessible from a placed laptop. LaptopMenu.active validates the placed block, loaded chunk, world and distance, or the original portable hand session. The catalogue skips the block's duplicate registry ID and retains the original laptop product and price. No purchase/ledger changes.

## Crypto Key (0.7.3.1)
ODNS offers a new blank `odc:crypto_key` for a provisional base price of 20 NCoin (configurable; multiplied by worldPriceMultiplier). Purchases do not create wallets. Initialization is reserved for the USB integration stage; no recipe or exchange is added.

## Акции ODNS (0.7.6.9)

Поля `economy/odns.json` в профиле баланса: `categoryDiscountEnabled`, `categoryIntervalHours` (24), `categoryDiscountMinPercent`/`categoryDiscountMaxPercent` (3/5); `randomDiscountEnabled`, `randomIntervalMinDays`/`randomIntervalMaxDays` (3/7), `randomDurationMinHours`/`randomDurationMaxHours` (12/24), `randomDiscountMinPercent`/`randomDiscountMaxPercent` (30/65). Границы включительные; одинаковые границы задают фиксированную величину. Normal, Easy и Hard наследуют одинаковые значения. Новая акция заменяет предыдущую при пересечении интервалов.

Время — накопленные тики верхнего мира: 1000 тиков = игровой час, 24000 = сутки. Сон, /time set и выключенный сервер не ускоряют акции. Категории меняются по границам интервала; первая случайная акция возникает через случайный интервал после инициализации календаря. Состояние хранится в WorldSavedData; смена параметров соответствующей акции запускает новый календарь этой акции. Все измерения используют один календарь.

Цена = базовая цена × множитель мира × инфляция × (1 − скидка категории) × (1 − скидка товара). Округление до милли-NCoin, минимум 1. Истекшие котировки отклоняются при изменении цены; списание и выдача товара сохраняют прежнюю транзакционную защиту. Акции отображаются на главной, в каталоге и карточке товара.

## Готовые серверы (0.7.6.10)

Отдельная вкладка Servers использует обычный каталог и транзакции ODNS. Файл баланса `economy/prebuilt_servers.json` содержит восемь стабильных SKU (три включённых и пять отключённых заготовок). Настраиваются название, enabled, chassis, serverPriceMilliNCoin (фиксированная базовая цена), slot0…slot52 (ID комплектующего либо none). Позиции соответствуют ServerSpec. Профили наследуют одинаковые значения; цены независимы от суммы деталей и получают обычные множители инфляции и акций. Несовместимые включённые сборки скрываются и диагностируются сервером; редактор проверяет конфигурацию. Оплата привязана к серверной цене; журнал заказа версии 2 сохраняет неизменяемые ID корпуса и всех комплектующих, читает прежние записи версии 1. Каждый доставленный сервер имеет свой UUID, обычную NBT Hardware и может быть установлен или разобран как вручную собранный сервер. Питание и охлаждение по-прежнему проверяются симуляцией, а не гарантируются магазином.

## Конфигуратор (0.7.6.11)

Вкладка Configurator позволяет выбрать корпус, плату, затем физические слоты. Используется тот же ServerSpec, что и при ручной сборке. Смена корпуса или платы очищает остальные компоненты; смена CPU/GPU очищает связанный кулер. Неполные совместимые наборы можно заказать по деталям; платная сборка требует состояния READY. Проверка PSU при полной нагрузке предупреждает, но не гарантирует охлаждение, питание и сеть в реальной стойке.

Цена заказа = количество × (сумма текущих цен корпуса и каждой детали + плата за сборку, если выбрана). Скидки/инфляция входят в текущие цены товаров; услуга не индексируется и не участвует в акциях. `assemblyFeeMilliNCoin` в `economy/odns.json` — фиксированная плата за один сервер, по умолчанию 25000 (25 NCoin), допустим ноль. Все профили наследуют значение.

Запрос действия 3 содержит точный массив из 53 ID физических слотов, корпус, количество, признак сборки, одноразовый nonce и итоговую котировку. Сервер повторно проверяет совместимость, состав, количество, сумму и банковский баланс до списания. Один заказ — одна транзакция и одна запись журнала v3, читающая версии 1/2. Без сборки выдаются пустые корпуса и агрегированные количества деталей; со сборкой — серверы с уникальными UUID. Излишки инвентаря выпадают рядом по прежним правилам, новый способ доставки не вводится.

## Корзина (0.7.6.12)

Прямые покупки в интерфейсе заменены добавлением в корзину. Строки обычных товаров и готовых серверов содержат SKU и количество; собственные сборки дополнительно сохраняют неизменяемый массив слотов и признак сборки. Идентичные строки объединяются до 64 единиц, отличающиеся конфигурации и режимы сборки остаются отдельными. Корзина сохраняется при переключении приложений в рамках открытого ноутбука, но не между закрытиями его интерфейса.

Действие 4 отправляет весь заказ с одноразовым nonce, итоговой котировкой и котировками строк. Сервер повторно проверяет каждую цену, совместимость, лимиты и баланс. При несовпадении цен возвращает PRICE_CHANGED и актуальный каталог без списания; игрок подтверждает заказ повторно. Оплата — одна операция MARKET_PURCHASE; журнал версии 4 сохраняет все линии выдачи до списания и читает версии 1–3. При неопределённом результате интерфейс проверяет финансовую квитанцию при обновлении. Наличие квитанции очищает оплаченную корзину, не повторяя оплату; DELIVERING по-прежнему требует ручной сверки после сбоя.

Ограничения: 32 строки, 64 единицы на строку, 8192 физических предмета и 1024 стека выдачи на заказ; ограничен также размер сетевого запроса. Выдача в инвентарь, излишки выпадают рядом. Новые параметры баланса не добавлены, стоимость услуги сборки берётся из существующего профиля.

## 0.7.6.14 — Market-first equipment

The laptop is the only ODC crafting recipe. Existing market equipment, including the historical precision chip, retains its registered IDs, prices and purchasing mechanics. The chip has no crafting use and its localized tooltip identifies it as a deliberately useless purchasable item.

## 0.7.6.15 — Navigation polish

Готовые серверы доступны через Каталог → Готовые серверы (не через отдельную кнопку в шапке). Поиск работает при вводе и Enter, стрелка и кнопка R удалены из шапки и корзины. Каталог и баланс автоматически обновляются при смене акции, не реже одного раза в 600 накопленных тиков при открытом приложении; при неопределённом результате покупки повторная проверка через 200 тиков. Кнопка повторной попытки остаётся только при отсутствии каталога. Шрифт не масштабируется; координаты шапки проверяются на непересечение с CLOSE.

## 0.7.6.16 — Inventory delivery synchronization

The server already inserted goods into all 36 main inventory slots, but LaptopMenu has no player slots. Ordinary window-0 slot updates can be ignored by the client for backpack slots while the laptop window is open. After delivery, send vanilla SPacketSetSlot with window -2 and raw InventoryPlayer indices 0–35, independently of the active container. Keep server-side stack insertion, persistence, transaction journal and actual overflow drops unchanged. Forge regression tests exercise full hotbar, last backpack slot, partial stacks, NBT separation and direct packet indices; live client/server verification remains open.

## 0.7.6.17 — Catalogue organization

Шесть разделов в фиксированном порядке: Компоненты (платы, CPU, GPU, их охлаждение, HDD, SATA SSD, NVMe, PCIe storage, NIC, RAM, PSU); Сеть (кабели, патч-корды, антенны/башни, коммутаторы, сетевые терминалы); Питание (кабели/реле, трансформаторы); Оснащение (корпуса, управляющие терминалы, стойки, корпусные вентиляторы); Сборки (готовые серверы); Прочее (сборочный стол, ноутбук/чип/ключ, чиллеры, жидкостные трубы/коллекторы и декор). Навигация отделена от технической группы Product.group: FAN по-прежнему является комплектующим для конфигуратора и проверки цены заказа. Все SKU и категории акций сохранены. Главная сохраняет баннеры и карточки, быстрые переходы отражают новую структуру. Компоненты помещаются в две колонки по шесть кнопок.

## 0.7.6.20 — Configurator layout and LAN requirement

Three columns fill the application area: server specifications, physical slots, compatible parts with a compact quantity/assembly/price/cart footer. Independent scrolling in the build and parts lists. The summary uses ServerSpec and ThermalProfile for CPU, GPU, VRAM, RAM, drive classes, LAN, PSU capacity, nominal DC load, AC idle/peak input and fan/thermal ratings. Thermal figures are nominal and do not predict actual rack temperature. A paid custom assembly now requires ServerSpec.nic(parts)>0 (onboard LAN counts); the same Configuration.ready gate is used by CartLine.price during server checkout. Incomplete compatible orders remain available as loose parts. The existing server simulation and prebuilt offers are unchanged.

## 0.7.6.21 — Persistent laptop cart

Replaces session-only cart storage. Each placed laptop stores ODNSCart in its tile NBT; portable mode stores the same data in the laptop ItemStack. Ordinary harvest/drop and placement carry the cart, not the physical USB credential (which still drops separately). Other laptops have independent carts, shared by players using that device. The client sends bounded action-5 snapshots on every edit; the server checks the active laptop and revision, returns authoritative state and marks the tile/inventory dirty. Private cart storage is excluded from public tile sync. Checkout requires the saved revision and exact cart, then records bank/nonce and settles using the financial receipt. A paid cart is emptied, a rejected cart remains. Catalogue prices are never persisted; unavailable lines can be removed. World and player saves use normal Minecraft persistence, not a cross-file atomic disk transaction. Unadded configurator drafts are not persisted.

## 0.7.6.22 — Liquid cooling catalogue

Категории `chiller` и `pipe` (чиллеры, жидкостные трубы и коллекторы) перенесены из «Прочее» в «Оснащение» (Equipment). Техническая группа `cooling`, фильтры, SKU, цены и акции не изменены.

## 0.7.6.23 — Pool configurator

`odc:pool_configurator` is a reusable red USB-shaped item under Other / Misc. Default price 25000 milli-NCoin (25 NCoin), editable as the other equipment price. Main-hand right-click on air or a passive block opens a single name field and Save; Enter also saves, Escape cancels. The name is stored in item NBT (32 characters, blank means Default). Right-click on a rack server's front applies the saved name via TaskData.setPool instead of opening the server menu. Rack ownership, reach, glass door and existing active-task/retained-data restrictions remain. The tool is not consumed and does not create an alternate crafting recipe.

> Update 0.8.0.11-alpha: the starter kit is now presented as a mandatory first-use laptop welcome, with server-confirmed completion before opening applications. Existing starter archive and atomic inventory delivery remain authoritative; see [laptop welcome](LAPTOP_SHELL_0721.md).
