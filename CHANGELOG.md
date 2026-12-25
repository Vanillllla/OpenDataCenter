## 0.8.6.6 — Power Grid and Parcel Delivery Fixes

- Исправлен краш сервера при изменении списка загруженных блоков во время обновления индикаторов питания. Стойки и трансформаторы в выгруженных чанках, а также заменённые блоки пропускаются.
- Исправлен краш при регистрации другого постамата во время выпадения посылки на месте разобранного постамата. Если чанк выгружен, посылка ждёт его загрузки.

## 0.8.6.4 — Interactive Hardware Repair Overhaul

- Ремонтный стол показывает пиксельные изображения 13 категорий оборудования с позициями из заводских схем. Стрелки переключают слои, колесо меняет масштаб, ПКМ перемещает изображение. Открытая крышка или снятое охлаждение сохраняются на предмете и блокируют запуск до сборки.
- Мультиметр проверяет выбранную позицию. Результат сразу сохраняется, в том числе при нескольких неисправностях. Клиент получает только известные повреждения. Старые полные отчёты остаются действительными.
- Для пайки нужно расплавить припой на контактах, для термофена равномерно нагреть зоны чипа. При монтаже совместите метки. Отвёртка реагирует на направление вращения, подшипники и двигатели требуют запрессовки. Очиститель реагирует на движение вдоль контактов. При прогреве кристалла игрок регулирует мощность нагревателя.
- Панель справа показывает параметры, потери от известных неисправностей и действия для выбранной позиции. Совместимость подсвечивается в обе стороны. Выбор запчасти сохраняется для последовательной работы. Сервер проверяет движения и время, повторно сверяет устройство и расходует деталь при завершении.
- Модули и тестовый стенд стали компактнее. Появились творческие вкладки «Комплектующие» и «Запчасти». Вкладка Testing и генерация тестовых сборок удалены. Автономная стойка осталась рядом с обычными стойками под прежним ID.
- Обновлены русское и английское [руководства](docs/HARDWARE_REPAIR.md) и статьи на ноутбуке. Игровая проверка интерфейса и моделей этой версии остаётся открытой.

## 0.8.6.3 — Component Market

- На рабочем столе ноутбука появился ODigiKey. В него перенесены шесть инструментальных модулей и 99 запчастей из реестра ремонтного стола. Сам стол остался в ODNS.
- Подсказка на схеме ремонта показывает коды совместимых запчастей. В каталоге можно найти деталь по коду или названию, отобрать варианты для модели оборудования и сравнить характеристики, цены и остатки.
- Корзина оплачивается с личного счёта NCoin. Розничные цены учитывают мировой множитель ODNS. Запас общий для игроков мира, сохраняется между запусками и пополняется по игровому времени.
- ODigiKey выкупает исправные запчасти из инвентаря. Сервер проверяет состояние предметов и рассчитывает выкуп без инфляционной надбавки. Целые устройства, инструменты и повреждённые детали к продаже не принимаются.
- Обновлено руководство на ноутбуке на русском и английском языках. Добавлены инструкции по разбору, модернизации видеокарты, проверке на стенде и торговле в [ODigiKey](docs/HARDWARE_REPAIR.md#odigikey).

## 0.8.6.2 — Hardware Engineering & Salvage

- Ремонтный стол позволяет снимать и устанавливать детали на исправном и повреждённом оборудовании. Состояние запчастей сохраняется. Кристаллы и магнитную пластину можно получить с донора той же модели.
- Для 92 моделей добавлены заводские схемы и 102 варианта запчастей. Новые чипы меняют объём ОЗУ, VRAM и накопителей. Улучшенные контроллеры, вентиляторы и элементы охлаждения влияют на расчёты серверов.
- Разобранное устройство сохраняет модель и износ. Снятие и последующая установка вместе снижают ресурс один раз, даже при сохранении мира между операциями.
- Вторая вкладка стола хранит 12 комплектующих и проверяет запуск по правилам базового 4U. Стенд работает без питания и не выполняет задачи. [Руководство](docs/HARDWARE_REPAIR.md)

## 0.8.6.1 — Hardware Repair & Diagnostics

- Добавлен ремонтный стол 2×1×1 без подключения к сети. Обе половины открывают общий инвентарь. Стол, шесть инструментов и 17 запчастей продаются в ODNS.
- У 92 моделей комплектующих появились индивидуальные позиции. Неисправности генерируются при первой диагностике или ремонте вслепую. Проверка мультиметром раскрывает их в подсказке.
- Добавлены пайка, замена микросхем, механический ремонт, очистка контактов и однократное восстановление повреждённого кристалла. Сервер проверяет последовательность действий и списывает запчасть при установке.
- После каждого успешного вмешательства сохраняется 65–85% ожидаемого ресурса. Коэффициент учитывается в общей очереди отказов физических и виртуальных серверов. [Руководство](docs/HARDWARE_REPAIR.md)

## 0.8.4.2-alpha — Shared Switch Bandwidth

- Removed the artificial per-port speed cap from live scheduling, physical/virtual bandwidth routing and the ODNS switch catalogue. Each switch retains its total shared throughput, physical port count and power use; NIC, patch cable and upstream constraints still apply.
- Removed portBandwidthMbps from defaults/schema; older catalog files and profile overrides are accepted and the obsolete field is ignored.
- Added regression coverage for one 50 Gb/s client, multiple competing clients, all switch/cable tiers and legacy balance compatibility.

## 0.8.4.1-alpha — Hardware Reliability Engine & Component Wear

- Server parts receive a model-dependent lifetime on first powered operation. Wear follows the part across racks, saves and virtual data centers.
- A server-wide failure queue checks deadlines every five real seconds. Overheating keeps its existing checks and stores its own cause of failure.
- Functional capacity now reflects failed parts. Healthy redundant fans and power supplies can keep a server running.
- Added failure diagnostics, configurable lifetimes, an addon API and [hardware reliability documentation](docs/HARDWARE_RELIABILITY.md).

## 0.8.3.13-alpha — Keep Laptop Window Size Consistent

- The desktop and apps share the same 440×250 window, scale and controls. The desktop keeps its compact shortcuts and unified background.

## 0.8.3.12-alpha — Compact Laptop Desktop

- Replaced large launcher tiles and their surrounding panels with two rows of compact desktop shortcuts. Disabled app hints appear in the taskbar on hover. Apps and the welcome screen retain their full canvas.

## 0.8.3.11-alpha — Store Purchase Sources in JEI

- Added a purchase category for ODNS and OMazon in JEI-compatible recipe viewers. The laptop is shown as the required item, and the active server catalogue supplies the shop and item variants.

## 0.8.3.10-alpha — Remove OMazon Orders Tab

- Removed the Orders screen from the laptop. Payment, delivery and server-side order records continue to work.

## 0.8.3.9-alpha — OMazon Cart Quantity Controls

- Show the calculated total per cart line. Edit quantities directly or adjust them with the −64, −1, +1 and +64 buttons.

## 0.8.3.8-alpha — Open OMazon Categories Directly

- Selecting a category opens its product list with fresh filters. The category header provides access to subcategories.

## 0.8.3.7-alpha — Persist OMazon Laptop Carts

- OMazon saves cart items and quantities on the individual laptop, including during placement and normal harvest. Paid orders clear the saved cart, and rejected purchases keep it.

## 0.8.3.6-alpha — Retire Legacy Storefront and Stale Documentation

- Removed the disabled terminal storefront and its generated configuration. Preserved one-time imports of existing personal bank balances.
- Updated the README and laptop manual to direct players to ODNS hardware and the server-configured OMazon catalog. Removed superseded documentation and roadmap images.

## 0.8.3.5-alpha — Marketplace Catalog Readability

- Short locked-item labels fit catalog rows and grid cards. The layout toggle uses a drawn icon at every font setting.
- Verified in integrated Forge 1.12.2 and with the release JAR in Cleanroom Loader 0.7.14-alpha on Java 25: personal bank debit, item delivery, historical unit price and shared post-purchase price on a second, placed laptop.

## 0.8.3.4-alpha — OMazon Search and Checkout Polish

- Match Russian material nouns such as железо against localized item names and open order confirmation directly from Buy now.

## 0.8.3.3-alpha — OMazon Marketplace Documentation and Stability

- Cached catalog paging, category icons and grid view, player-bound crash recovery, bilingual configuration manuals and headless marketplace regressions.

## 0.8.3.2-alpha — OMazon Storefront and Order Settlement

- Laptop storefront, server quotes, shared inventory and pricing, personal bank checkout, durable deliveries, history and favorites.

## 0.8.3.1-alpha — OMazon Marketplace Foundation

- Server-owned JSON catalogs, nested categories, registered stack templates, advancement requirements and demonstration products.

## 0.8.2.8-alpha — Hand Harvest Quality of Life

- Laptop, data cable, fiber cable, power cable and liquid pipe can be harvested by hand in survival. Hardness reduced to 0.3, 0.2 for cables, and 0.25 for liquid pipe. Retain solid metal-like material, map color, metal sounds and original drop/teardown paths.
- Laptop harvest still copies the ODNS cart into the dropped item and ejects the inserted Crypto Key separately. Grid/network/cooling invalidation remains unchanged. Power relay and machinery retain their existing properties.
- Added a headless block-property regression; actual survival drops and laptop recovery require in-game validation.

## 0.8.2.7-alpha — Transformer Input Recovery

- Transformer HE/FE charging uses a physical per-tile, shared 20-tick input budget independent of live/virtual output-grid receipt windows. Idle, completed jobs, source-ticket release and topology rebuilds no longer suppress input merely because a previous output window is missing.
- HBM subscriber attachment is reconciled with the current adjacent conductor network, including unregister on chunk unload/replacement, and renewed if HBM removes the subscriber. No direct mutation of HBM energy or network destruction.
- TRIPPED isolates the output but allows real buffer charging, enabling manual restart after external power returns. Manual OFF still rejects input; output capacity protection, real energy accounting and incomplete-grid reset safeguards remain unchanged. GUI explains recharge/restart.
- Added input-cycle regression coverage. Dedicated-server reproduction with actual HBM remains required.

## 0.8.2.6-alpha — Shared LAN Infrastructure

- Infrastructure no longer stores a builder UUID or restricts interaction by that UUID. Adjacent LAN devices and data cables define a shared simulation, visible servers, resource pools and account access. Market offers are scoped to a confirmed center account, not a player.
- Existing single-account LANs retain their account UUID, balances, debts and task bindings regardless of old builder identities. Fully observed unused accounts can be reconciled atomically. Conflicting accounts with funds/history/tasks or members outside the LAN, and detected splits of a previously shared account into separate controller networks, fail closed; no automatic division of existing money.
- Any player with a validated live terminal session can deposit/withdraw NCoin to/from their own bank and transfer KC to an authenticated inserted key. Session, range, server-side nonce, power and credential checks remain. No passwords yet; personal banks and crypto credentials retain their existing identity rules.
- Preserve legacy journal records, task identities and pending thermal damage; old pool IDs are normalized to the shared namespace. Update RU/EN manual, add tests. Existing upgrade allocation reset remains in effect; back up worlds before installing.

## 0.8.2.5-alpha — Complete In-Game Manual

- ODC Manual expanded from four demo pages to 48 bilingual player articles across ten chapters: getting started, hardware, networking, power, cooling, DataOS, workloads, economy, offline simulation and troubleshooting.
- Practical instructions, real-item diagrams, recipe, reference tables, numerical examples and cross-links; custom balance differences and existing limitations documented. No new gameplay or laptop applications.
- Sidebar wraps long localized titles without reducing font size; search and article rendering retain the established style. Added article coverage, reachability and translation checks.
- Full manual content implemented; visual verification in Minecraft and external Wiki remain separate. Existing version-triggered resource allocation reset policy remains unchanged.

## 0.8.2.4-alpha — Task Admission and Contract Recovery

- DataOS opens the resource draft directly from the accepted contract returned by the market, preserving its UUID and pool; acceptance failures now display a specific status rather than silently closing the picker.
- Contract fees use the verified data-center account and retain durable replay protection. Failed acceptance/start does not consume a task ID. Mining/service financial failures are distinguished from resource shortages.
- Reconcile loaded LAN cells before rejecting financial identity because of an outdated physical index; keep unloaded branches, ambiguous IDs and incompatible account bindings protected. Ignore nonexistent vertical neighbors outside world bounds.
- Added action and economy integration regressions. In-game reproduction still required. Existing upgrade allocation reset behavior remains unchanged.

## 0.8.2.3-alpha — Terminal Overlay Compatibility

- DataOS и интерактивная карта сетевого терминала теперь публикуют фактические масштабированные границы GuiContainer (`guiLeft`, `guiTop`, `xSize`, `ySize`) при открытии и перерасчёте размеров. Это позволяет JEI и другим модам, использующим стандартные границы Forge, размещать боковые панели вне терминала.
- Логические координаты, масштаб, обработка мыши и интерфейс ноутбука сохранены. Список сетевого терминала уже использует реальные границы и не изменён. Добавлены регрессии размеров и округления для разных разрешений; игровая проверка с JEI требуется.
- GitHub Actions больше не публикует отдельный артефакт `OpenDataCenter-render-model-report`; анализ моделей сохранён, публикуется JAR.

## 0.8.2.2-alpha — ODC Manual Framework

- Пятое приложение ноутбука ODC Manual: автономное руководство с оглавлением, локализованным поиском, отдельной прокруткой, историей переходов и ссылками.
- JSON-каталог статей и RU/EN-тексты; поддержка абзацев, заголовков, заметок, рецептов с реальными предметами, двухколоночных таблиц и простых схем оборудования.
- Четыре демонстрационные статьи: введение, рецепт ноутбука, серверы и стойки, обзор сети. Полное наполнение, 3D-сборки и калькуляторы оставлены на следующие этапы.
- Сохранены стартовая книга, приветственное окно, ODNS и биржа; добавлены проверки геометрии рабочего стола, навигации и ресурсов руководства.

## 0.8.2.1-alpha — Introductory Guide Book

- Добавлена вводная книга OpenDataCenter: пять страниц RU/EN, точный рецепт ноутбука, открытие, получение бесплатного комплекта и первые шаги.
- Однократная серверная выдача с сохранением отметки игрока; при полном инвентаре выдача откладывается. Настройка `guide.giveStarterGuide`, повторный крафт из обычной книги.
- Используется стандартный интерфейс чтения книги Minecraft; приложения и интерфейс ноутбука не изменены. Этап 0.8.2 открыт по решению владельца; 0.8.1 не отмечен завершённым.
- Обновлены проверки ресурсов, рецептов и локализаций. Ручная проверка в игре требуется.

## 0.8.0.16-alpha — DataOS Wallet Transfer Controls

- Объединены условия отображения и обработки кнопок вывода, полного вывода и пополнения NCoin; разрешения, баланс источника и одноразовый токен по-прежнему проверяются сервером.
- Исправлено отображение прав владельца при нулевом балансе. В кошельке показывается причина блокировки: не подтверждённый дата-центр, отсутствие прав/средств либо ожидание авторизации. После отклонения устаревшего токена запрашивается новая авторизация без повторного перевода.
- Ввод суммы принимает десятичную запятую и точку; поддерживается прежняя точность до трёх знаков. Дизайн, история и криптокошелёк сохранены.
- Добавлены регрессии состояния кнопок, дробных сумм и двусторонних переводов после восстановления прежнего финансового центра, включая повтор nonce, проверку владельца и сохранение результата.

## 0.8.0.15-alpha — Persistent Data Center Identity & Terminal Recovery

- Исправлено преждевременное создание отдельного финансового центра для нового терминала, пока он ещё не подключён к стойкам. Регистрация теперь опирается на UUID стоек/серверов либо на уже известную привязку инфраструктуры. Уже сохранённые пустые временные счета старой версии безопасно перепривязываются; счета с балансом, историей, задачами или собственными серверами не объединяются.
- ControllerId больше не зависит от координат установки. Перенесённый терминал подключается к прежнему финансовому центру по сохранённым идентификаторам серверов.
- Задачи автоматически возвращаются к новому контроллеру только при совпадении прежнего финансового центра и наличии всех серверов, необходимых конкретной задаче. Это исключает двойную симуляцию при разделённых LAN и не объединяет независимые дата-центры.
- Добавлены регрессии переноса терминала, повторного обнаружения серверов, двух терминалов в одной LAN, независимых дата-центров и защиты от преждевременной регистрации.

## 0.8.0.14-alpha — Remove Obsolete ODNS Starter Banner

- Удалена плашка «Стартовый комплект получен» из каталога ODNS → Сборки: стартовый комплект теперь выдаётся обязательным приветственным окном ноутбука.
- Удалён устаревший клиентский обработчик получения стартового комплекта из каталога и старый сетевой маршрут действия каталога; защищённая выдача через приветственное окно сохранена.
- Обновлены русская и английская локализации; каталог сборок, фильтры, сортировка, корзина и покупки не изменены.

## 0.8.0.13-alpha — DataOS Wallet Redesign & Bank Deposits

- Переработана вкладка кошелька: счета дата-центра и личный счёт показаны в двух чётких колонках; переводы, оборот, штрафы, USB-кошелёк и история разделены на отдельные вертикальные секции. Сохранены исходный размер шрифта, восемь вкладок, прокрутка, фильтры, история и все прежние операции.
- Добавлен перевод NCoin с личного банковского счёта на счёт дата-центра. Поступление сначала погашает задолженность дата-центра; остаток зачисляется на его баланс.
- Перевод защищён серверной проверкой владельца, одноразовым nonce и идемпотентной записью в EconomyStore. Добавлены регрессии на частичное/полное погашение долга, повтор запроса, недостаток средств, чужого владельца и сохранение после перезапуска.

## 0.8.0.12-alpha — Automatic Task Income Preview

- Удалён ручной ввод Score/с. Для доступных задач верхняя строка дохода и калькулятор используют единую расчётную производительность на единицу с множителем задачи и минимальными бонусами оборудования действующего каталога.
- Суммарная производительность и выплаты пересчитываются по количеству единиц. Оценка не является гарантией для конкретной сборки; фактическое распределение и начисления не изменены.
- Предварительный расчёт скрыт для принятых, приостановленных и завершённых задач; освобождённое место доступно для подробностей выполнения.
- Добавлены проверки эталонной производительности и видимости калькулятора.

## 0.8.0.11-alpha — Laptop Starter Welcome

- При первом входе в переносной или установленный ноутбук отображается большое приветственное окно с кнопкой получения бесплатного стартового комплекта.
- Рабочий стол и приложения доступны после серверного подтверждения доставки. Уже получившие комплект игроки сразу переходят на рабочий стол после проверки журнала.
- Используется существующая защищённая одноразовая доставка ODNS; состав комплекта, цены и баланс не изменены. При недостатке места игрок может закрыть ноутбук, освободить инвентарь и повторить получение.
- Сохранена идентичность предмета ноутбука в руке при выдаче. Добавлены локализация и регрессионные проверки состояния окна, повторных запросов и доставки.

## 0.8.0.10-alpha — Power Grid Reconnection Fix

- Исправлено ложное отключение трансформаторов при повторном подключении ранее запитанного терминала, сетевого оборудования, чиллера или другого потребителя.
- Отсоединённый участок без источника остаётся обесточенным, но больше не создаёт переносимую аварийную защёлку TRIPPED. Старые защёлки TRIPPED на полностью проверенных участках без источника удаляются; ручное OFF и защита настоящих источников сохраняются.
- Реальные перегрузки, длительные дефициты энергии и консервативная защита виртуальных контуров не изменены. Добавлены регрессии повторного разрыва/восстановления кабеля, сохранённых защёлок и настоящих аварий.

## 0.8.0.9-alpha — Concurrent Service Admission Fix

- Перед запуском задачи проверяется итоговый план всех зарезервированных ресурсов, реальная пропускная способность с приоритетом подтверждённых резервов и запас общей электрической мощности.
- Новая услуга не вытесняет уже работающую на другом пуле: при недостатке общих ресурсов запуск отклоняется без изменения старых задач.
- При расчёте начислений проверяются именно серверы и энергоконтуры соответствующей задачи, а не общий флаг успешной резервации всех серверов LAN.
- Добавлены регрессии двух почтовых сервисов в разных пулах, перегрузки общей сети, независимости финансовых записей и действительных аварий. Тарифы, интервалы выплат и реальные SLA-штрафы не изменены.

## 0.8.0.8-alpha — Persistent Simulation Transition Stability

- Переходы LIVE/PARTIAL/VIRTUAL согласуются с секундным циклом сервера: немедленная приостановка при неопределённости, две последовательные проверки для передачи режима.
- Временная частичная загрузка не стирает сертифицированные сетевые записи и не считается автоматически обрывом питания; отсутствующий виртуальный энергоконтур приостанавливает расчёт, реальные аварии и рубильники остаются авторитетными.
- До пяти циклов перехода сохраняются назначения задач и накопленный доход без начисления за простой; добавлены проверки дребезга режимов и восстановления.
- Постоянный PARTIAL остаётся паузой, гибридная симуляция не реализована.

## 0.8.0.7-alpha — Transformer Energy Buffer

- Реальный сохраняемый буфер каждого трансформатора на 15 секунд номинальной мощности, с зарядкой от HE/FE и выдачей по фактической нагрузке.
- Номинальная мощность ограничивает суммарную зарядку и выдачу за секунду; неиспользованный заряд сохраняется, в том числе при отключении рубильника. Новые и старые трансформаторы без сохранённого заряда начинают с нуля.
- Секундное подтверждение питания использует реальный расход буфера; защитный порог считает фактические дефициты, а не неудачные прогнозы входа. Виртуальная симуляция использует тот же физический трансформатор. Частично загруженные центры по-прежнему приостанавливаются.
- Индикатор батареи справа в GUI, процент заряда и подсказка с энергией в джоулях; добавлены тесты и локализация.

## 0.8.0.6-alpha — DataOS Task Details & Income Preview

- Для доступных задач убраны нулевые показатели выполнения и внутренний множитель; сохранены требования, условия контракта, выплата и расчётный штраф на единицу.
- Калькулятор ресурсов показывает прогноз выплаты и дохода в час по введённому Score/с на единицу и выбранному количеству единиц; для контрактов — фиксированная выплата и оценка времени. Фактические начисления не изменены.
- Добавлены регрессионные проверки расчёта на основе текущего каталога баланса.

## 0.8.0.5-alpha — Infrastructure Price Rebalance

- Базовые цены всех трёх тиров трансформаторов, сетевых терминалов и жидкостных чиллеров увеличены ровно в 4 раза (9 товаров).
- Normal использует новые базовые цены; Easy и Hard наследуют их с прежними множителями ×0,30 и ×1,38. Остальные цены, доходы, акции, инфляция и бесплатный стартовый комплект не изменены.
- Добавлены проверки цен и профилей сложности.

## 0.8.0.4-alpha — Balance Synchronization Timeout Fix

- Тайм-аут подтверждения каталога увеличен с 30 до 180 секунд; настройка `network.balanceSyncTimeoutSeconds` в `config/odc.cfg` допускает 30–600 секунд.
- Локальное соединение встроенного сервера использует общий проверенный каталог без передачи, распаковки и подтверждения сетевых пакетов. Удалённые клиенты, включая гостей LAN, сохраняют синхронизацию с проверкой SHA-256.
- Добавлены регрессионные проверки границ тайм-аута и выбора локального/удалённого транспорта. Экономические параметры и формат сетевых пакетов не изменены.

## 0.8.0.3-alpha — Dynamic LOD & Graphics Settings

- Клиентские Ultra/High/Medium/Low/Custom, независимые настройки, сохранение в odc-graphics.properties и меню Graphics.
- Пять уровней детализации стоек с гистерезисом, упрощённые кабели, панели, разъёмы, индикаторы и ручки; сохранены корпуса и прозрачность.
- Управление обновлением анимированных спрайтов, частицами и дополнительной эмиссивной геометрией статических моделей; расширена диагностика.
- Дополнительные упрощённые baked-модели трансформаторов, чиллеров и сетевых шкафов, LOD4 в пределах видимых чанков, переключение профиля командой и эффективные параметры в отчёте.
- Игровой баланс и серверная симуляция не изменены.

## 0.8.0.2-alpha — Cached & Batched Rendering

- Клиентские визуальные снимки стойки и переиспользуемые упакованные CPU-меши модулей, индикаторов, дверей; независимые ключи, ограниченный LRU и обновление lightmap без генерации геометрии.
- Объединение непрозрачных слоёв в одну отправку на стойку; прозрачность двери сохранена. Снижение лишних клиентских запросов перестроения чанков при неизменном baked state.
- Расширенная диагностика кэша, тесты и описание архитектуры. Игровая механика и экономика не изменены.

## 0.8.0.1-alpha — Render Diagnostics & Basic Optimization

- Клиентская диагностика кадров, CPU-рендера стоек, вершин, draw calls, пакетов и запросов обновления чанков; JSON-отчёт, overlay и независимые временные переключатели.
- Однократная распаковка комплектующих на модуль за проход, кэш спрайтов с очисткой при перезагрузке ресурсов, примитивные координаты вместо массивов вершин.
- Анализатор JSON-моделей и методика измерений; удалено 60 полностью скрытых граней в вариантах трансформаторов (подтверждена непрозрачность штатной текстуры). Игровая симуляция и баланс не изменены.

## 0.8.0.0-alpha — Optimization Branch Baseline

- Создана отдельная ветка `оптимизация` от 0.7.6.27-alpha для последовательной оптимизации клиентской отрисовки.
- Обновлена версия мода; игровые механики, каталог баланса и визуальные модели пока не изменены.

## 0.7.6.28-alpha — Balance Synchronization Timeout Fix

- Тайм-аут подтверждения каталога увеличен с 30 до 180 секунд; настройка `network.balanceSyncTimeoutSeconds` в `config/odc.cfg` допускает 30–600 секунд.
- Локальное соединение встроенного сервера использует общий проверенный каталог без передачи, распаковки и подтверждения сетевых пакетов. Удалённые клиенты, включая гостей LAN, сохраняют синхронизацию с проверкой SHA-256.
- Добавлены регрессионные проверки границ тайм-аута и выбора локального/удалённого транспорта. Экономические параметры и формат сетевых пакетов не изменены.

## 0.7.6.27-alpha — DataOS Task Table Columns

- В списках задач DataOS выделены фиксированные колонки ID, задача/заказчик, тип, требуемый Score, выплата/взнос и состояние. Заказчик отображается второй строкой, взнос отделён обратной косой чертой.
- Длинные значения ограничены границами ячеек; полные данные доступны при наведении. Денежные значения используют существующий формат NCoin, задачи без фиксированной выплаты или Score показывают прочерк.
- Синхронизированы высота строк, выбор, прокрутка и подсказки; добавлены проверки геометрии и границ. Механики задач и экономики не изменены.

## 0.7.6.26-alpha — Comprehensive Gameplay & Economy Balance

- Одноразовый стартовый комплект ODNS с деталями рабочего T1, отдельным журналом выдачи и повторной доставкой при освобождении инвентаря.
- Новые цены, 18 готовых конфигураций в девяти корпусах, акции ODNS и три экономических профиля.
- Мировой рынок контрактов, долгосрочные контракты T2/T3, штрафы и погашение задолженности через финансовый журнал.
- Подтверждённая доходность задач с независимым периодом выплат, потолок инфляции и точная биржевая комиссия.
- Баланс сетевых требований, дискового потребления и воздушного охлаждения. Подробности и результаты в [расчёте баланса](docs/BALANCE_ANALYSIS.md).

## 0.7.6.25-alpha — Economy Administration Commands

- Команды оператора `/odc_givenc <amount> [player]`, `/odc_givekc <amount> [player]` и `/odc_economy [config]`. NC зачисляются в личный банк, KC — на действующий Crypto Key в основной руке получателя.
- Начисления проходят через существующий WAL как CORRECTION_CREDIT, не увеличивая мировой Score; проверяются точность, положительная сумма, валюта и полномочия.
- Диагностика показывает активный профиль, Score, инфляцию, скидки, курс, рыночный календарь, параметры выплат и контрактов; вариант config дополнительно выводит настройки экономики из действующего каталога без списка цен и комплектаций.

## 0.7.6.24-alpha — Cable and Pipe End Faces

- Добавлены текстурированные наружные торцы всех направлений силовых кабелей, реле, дата-кабелей, оптоволокна и жидкостных труб. Использованы существующие цветные торцевые текстуры и металлическая форма жидкостного контура.
- Внутренние стыки, боковые текстуры, размеры, инвентарные модели и логика соединений сохранены. Проверка ресурсов охватывает все состояния и отсутствие дублирующихся поверхностей внутри модели.

## 0.7.6.23-alpha — Pool Configurator Tool

- Красный USB-подобный настройщик пула: ПКМ по воздуху или обычному блоку открывает поле имени, ПКМ по установленному серверу назначает сохранённый пул без открытия меню. Название хранится в NBT предмета.
- Используются существующие ограничения доступа и смены пула; инструмент не расходуется и не снимает оборудование при приседании. Смена пула у занятого сервера не обходит защиту задач и данных.
- Товар ODNS в «Прочее → Другие предметы», цена по умолчанию 25 NCoin, настраивается через баланс. Крафты не добавлены.

## 0.7.6.22-alpha — ODNS Liquid Cooling Catalogue

- Чиллеры и жидкостный контур (трубы и коллекторы) перенесены из «Прочее» в «Оснащение». Цены, акции и технические категории сохранены.

## 0.7.6.21-alpha — Persistent Laptop Cart

- Корзина ODNS хранится на ноутбуке (NBT установленного блока или предмета). Добавление, изменение количества и удаление сохраняются на сервере сразу; обычное поднятие и установка ноутбука переносят корзину.
- Ревизии предотвращают перезапись корзины устаревшим сеансом; успешная оплата очищает корзину, неуспешная сохраняет. Цены не сохраняются, проверяются при оформлении.
- Добавлены тесты NBT, разных ноутбуков, смешанных сборок, ревизий, квитанций и пакетов.

## 0.7.6.20-alpha — ODNS Configurator Layout

- Три колонки конфигуратора: характеристики, физические слоты и совместимые детали с компактными элементами заказа. Больше строк сборки и подробные показатели CPU, GPU, памяти, дисков, сети, питания и охлаждения.
- Платная сборка требует действующего LAN-адаптера (включая встроенный). Проверка на клиенте и при серверном оформлении корзины; заказ отдельных комплектующих сохранён.

## 0.7.6.19-alpha — Rack Front Cable Drops

- LAN-патч-корды и кабели uplink, освобождаемые при снятии сервера или коммутатора, выпадают перед лицевой панелью стойки с учётом её направления. Возврат непосредственно в инвентарь при ручном отключении сохранён.
- Исключён случайный старт внутри стойки и случайный начальный толчок назад. Добавлен тест геометрии для четырёх направлений.

## 0.7.6.18-alpha — Compact Laptop Taskbar

- Удалена панель USB / Crypto Key из ноутбука; физический USB, авторизация биржи и интерфейс криптокошелька DataOS сохранены.
- Высота панели задач уменьшена с 34 до 17, кнопка рабочего стола заменена квадратной пиксельной иконкой дома.
- ODNS использует освободившееся пространство для дополнительных строк товаров, корзины, конфигуратора и характеристик; увеличен график биржи, адаптированы история, кнопки и области нажатия.

## 0.7.6.17-alpha — ODNS Catalogue Organization

- Фиксированный порядок каталога: Компоненты, Сеть, Питание, Оснащение, Сборки, Прочее. Корпусные вентиляторы перенесены в Оснащение, сборочные столы и внешнее жидкостное оборудование — в Прочее.
- В каталоге отображаются до 12 подкатегорий без прокрутки; быстрые переходы главной используют тот же порядок. Технические группы товаров, цены, скидки и совместимость конфигуратора не изменены.

## 0.7.6.16-alpha — ODNS Inventory Delivery Fix

- Исправлена синхронизация доставки ODNS при открытом ноутбуке: все 36 основных слотов инвентаря отправляются клиенту напрямую, независимо от активного контейнера.
- Сохранены заполнение существующих стаков, размещение в свободных слотах и выбрасывание только фактического остатка. Добавлены тесты заполненного хотбара, последнего слота, NBT и сетевых индексов.

## 0.7.6.15-alpha — ODNS Navigation Polish

- Готовые серверы перенесены в отдельную группу каталога; корпусам и остальным категориям сохранена прежняя навигация.
- Компактные кнопки шапки и каталога без масштабирования шрифта, расширенный поиск без стрелки и ручного обновления, отдельные непересекающиеся области корзины и закрытия ноутбука.
- Автоматическое обновление каталога и баланса не реже 600 игровых тиков, сохранена проверка котировки и восстановление заказа.

## 0.7.6.14-alpha — Laptop-only Crafting

- Единственный рецепт верстака — ноутбук: три стеклянные панели, два железных блока, алмаз и три каменные кнопки. Удалён 121 старый рецепт; стандартный JSON-рецепт совместим с обычным механизмом крафта Forge и просмотрщиками рецептов.
- Прецизионный чип сохранён под прежним ID и остаётся товаром ODNS; добавлена шуточная подсказка на русском и английском.
- Проверка ресурсов запрещает появление других рецептов и фиксирует точный состав ноутбука.

## 0.7.6.13-alpha — Exchange Percentage Shortcuts

- Кнопки 25%, 50%, 75%, 100% при покупке и продаже KC, заполнение поля количества без совершения сделки.
- Расчёт от доступного NC или KC с округлением вниз до точного шага курса; минимум сделки 1 KC, проверяется клиентом и сервером. Существующее подтверждение котировки сохранено.

## 0.7.6.12-alpha — ODNS Shopping Cart

- Корзина ODNS заменяет прямые покупки товаров, готовых серверов и собственных конфигураций; изменение количества, удаление строк, единое оформление заказа.
- Собственные сборки сохраняют независимый снимок деталей и признак платной сборки; выдача комплектов и готовых серверов в одном заказе.
- Сервер повторно проверяет каждую цену и весь заказ, одна финансовая транзакция и журнал v4 с неизменяемым списком выдачи; старые журналы читаются.

## 0.7.6.11-alpha — ODNS Server Configurator

- Вкладка конфигуратора ODNS: корпус, плата и физические слоты, список совместимых деталей, характеристики, предупреждения об отсутствии обязательных деталей и недостаточной мощности PSU.
- Заказ 1–64 одинаковых конфигураций с ценой по сумме актуальных цен компонентов; опциональная сборка за фиксированную плату на сервер.
- Настройка платы за сборку в профилях баланса (25 NCoin по умолчанию), серверная проверка комплектации и цены; атомарная покупка, журнал заказа v3 с режимом выдачи деталей или собранных серверов.

## 0.7.6.10-alpha — ODNS Prebuilt Servers

- Отдельная вкладка готовых серверов ODNS: три стартовые сборки и пять отключённых редактируемых заготовок; цены, названия, корпуса и все физические слоты задаются балансом.
- Выдача обычных серверных предметов с установленными комплектующими, уникальными UUID и без специальных привилегий; журнал заказа сохраняет точную комплектацию на момент покупки.
- Несовместимые сборки исключаются из продажи. Инфляция и акции ODNS применяются к готовым серверам. 

## 0.7.6.9-alpha — ODNS Market Promotions

- Общая для мира категория со скидкой 3–5% каждые 24 игровых часа; отдельная случайная акция на один товар со скидкой 30–65%, интервал 3–7 игровых дней, длительность 12–24 игровых часа.
- Все диапазоны и выключатели доступны в JSON профиле баланса и Balance Editor; Normal/Easy/Hard используют одинаковые начальные значения.
- Скидки перемножаются после инфляции; цена покупки проверяется сервером. Календарь сохраняется в мире, интерфейс показывает акции и обновляет каталог при смене цен.

## 0.7.6.8-alpha — Pool Task Failover

- При отказе, извлечении или выключении сервера гибкие задачи теряют только его физические резервы. На следующем подтверждённом цикле планировщика восстанавливается не более потерянного числа единиц в том же пуле; работающие резервы и чужие задачи не вытесняются.
- При нехватке ресурсов остаются доступные единицы, DataOS показывает предупреждение и число потерянных единиц. При отсутствии работающих единиц задача приостанавливается. Fixed/Pinned сохраняют прежние ограничения; Single остаётся одноузловым.
- Перенос использует реальные CPU/GPU/RAM, диски, I/O и сетевые резервы; начисления идут только после подтверждения питания, охлаждения и сети. Ожидающий перенос сохраняется вместе с задачей; физическая репликация данных не симулируется. Добавлены регрессии ограниченного подбора и сохранения ожидания.

## Tooling — Balance Editor branch separation

- Moved the standalone Balance Editor, Python regression tests, documentation and ZIP packaging to the [balance-editor branch](https://github.com/Vanillllla/OpenDataCenter/tree/balance-editor). The mod version and runtime catalog are unchanged.

## 0.7.6.7-alpha — Difficulty Profiles

- Добавлены встроенные `easy`, `normal` и `hard` с общим набором начальных характеристик. `default` остаётся псевдонимом `normal`.
- В меню Forge можно сохранить сложность одиночного мира или установить профиль по умолчанию для новых миров. Выделенный сервер использует `settings.json` и синхронизирует действующий каталог с клиентами.
- Balance Editor переключает и сравнивает встроенные профили, копирует характеристики и открывает собранный JAR для создания внешних профилей по его схеме.
- При смене эффективных характеристик применяется административная пауза из 0.7.6.6. Равные профили в одной версии сохраняют текущие назначения задач.

## 0.7.6.6-alpha — Version & Balance Reset Protection

- При смене версии мода или эффективного профиля все незавершённые задачи приостанавливаются с освобождением всех физических резервов. Согласованные условия, прогресс, накопленные выплаты и финансовая история сохраняются. Штрафы за административную остановку услуг не начисляются.
- Финансовые снимки всех измерений обновляются до допуска к расчётам, без денежных проводок; старые виртуальные снимки не используются для начислений. Повторный запуск той же версии и профиля не сбрасывает новые назначения.
- Для Fixed/Pinned разрешено однократное переназначение ресурсов после сброса, без отмены Single и остальных условий. Grace не расходуется во время административной паузы; дедлайны сохраняются.
- Добавлены регрессии смены версии/профиля, многомерного WAL, восстановления старого NBT и идемпотентности.

## 0.7.6.5-alpha — OpenDataCenter Balance Editor

- Added the English and Russian Tkinter editor for repository, server and standalone profiles.
- Added schema-driven forms, compatibility registries, batch preview and undo/redo, comparisons, profile import/export and CSV.
- Added Python regression checks and a standalone Balance Editor ZIP to GitHub Actions.

## 0.7.6.4-alpha — Balance Profiles, Synchronization & Migration

- Added validated server profile overlays, one-time legacy imports, stock catalog export and SHA-256 verification.
- Forge sessions synchronize the effective catalog before ODC menus open. A disconnect releases the remote catalog.
- World saves retain physical bindings and contract terms. A changed catalog triggers reservation checks and suspends unverified virtual snapshots until their blocks can be checked.

## 0.7.6.3-alpha — Data-Driven Workloads & Economy

- Moved the 38 workloads, 141 ODNS base prices and contract, income, inflation and exchange settings into JSON.
- Preserved workload indices, per-device allocations and durable economy state. Contract obligations stay in the accepted terms.
- Existing accounting windows retain their original duration and carry fractional amounts into the next window. Legacy ODNS prices are imported once.

## 0.7.6.2-alpha — Data-Driven Infrastructure

- Moved chassis, switches, WAN equipment, patch cables, transformers, chillers and creative sources into the standard catalog.
- Read thermal and power coefficients from validated settings. Preserved electrical accounting, liquid arbitration, rack dimensions and physical connector positions.
- Updated catalog-driven tooltips and added regressions for structural and network limits.

## 0.7.6.1-alpha — Data-Driven Hardware

- Moved 92 component models to the bundled JSON catalog and preserved their registry IDs and persisted indices.
- Socket and memory compatibility use named registries. Board NIC capacity, storage interfaces and hardware tooltips read from the catalog.
- Added schema, reference and server-wide GPU mask validation with Java 8 regression coverage.

## 0.7.5.11-alpha — Global ODNS Inflation

- Глобальный накопительный Score по всем дата-центрам и измерениям: реальные очки контрактов и эквивалент подтверждённой вычислительной работы майнинга/услуг. Счётчик хранится атомарно с расчётом задач в финансовом WAL, сохраняется после перезапуска и не растёт от переводов, покупки или простаивающей техники.
- ODNS: каждые 4000 Score добавляют 5% базовой цены (линейно, не сложный процент). Настройки odc.cfg → odns: inflationScoreStep, inflationPercent (0 отключает), прежний worldPriceMultiplier сохраняется. Цены серверные, обновляются при входе/ручном обновлении и при устаревшей котировке; покупка по старой цене отклоняется до списания.
- Старые миры начинают счётчик с нуля; новая WAL-запись несовместима с откатом на старый код без восстановления резервной копии. Добавлены тесты границ, восстановления, повторного расчёта и конфигурации.

## 0.7.5.10-alpha — Persistent Network Disconnect & Task Pause

- При фактическом разрушении Data Cable удаляются логические uplink только между реально разделёнными участками физической сети (без выпадения предмета). Восстановление блока не создаёт uplink заново; альтернативный маршрут, выгрузка чанка и отключение питания сами по себе не удаляют связи.
- Задачи на отделённых от DataOS серверах или потерявших последний uplink приостанавливаются с сохранением прогресса и дисковых резервов; требуется ручной запуск. При выключении, снятии, перегреве или поломке сервера майнинг и контракты также переходят в паузу. Для услуг сохранены существующие правила SLA и штрафов.
- Сохранены идентификаторы контроллеров в физическом индексе для проверки разделения в частично выгруженных сетях. Старые сохранения получают их при загрузке устройств. Добавлены проверки разрыва, альтернативного пути, сохранения паузы и экономического восстановления.

## 0.7.5.9-alpha — Task Resource Preview

- В подробностях задач DataOS добавлен предварительный расчёт требований для 1–100 единиц: ядра CPU, чипы GPU, минимальная VRAM на GPU, RAM, объём накопителей, I/O и сеть. Слайдер и кнопки ± работают локально, без привязки к наличию оборудования и без резервирования.
- Расчёт использует тот же каталог Workload и сетевые единицы, что планировщик задач; отображается минимальный целочисленный резерв сети и напоминание о локальности ресурсов или ограничении контракта на один сервер.
- Панель закреплена внизу; подробности прокручиваются отдельно. Добавлены проверки всех типов задач, границ слайдера и геометрии.

## 0.7.5.8-alpha — Compact DataOS Crypto Wallet

- Удалена панель подсказок вставки и извлечения криптоключа из вкладки кошелька DataOS; элементы вывода и истории подняты на 44 логических пикселя. Синхронизированы размеры, зоны нажатия и прокрутка.
- USB-панель ноутбука, физическое взаимодействие с ключом, авторизация и финансовые операции не изменены. Добавлены проверки геометрии.

## 0.7.5.7-alpha — Maximum Allocation Button Fix

- Кнопка максимального выделения ресурсов перемещена в правую верхнюю часть сводки задачи. Возвращена высота списка оборудования.
- Автоматический подбор теперь использует то же разрешение на редактирование, что и ручной выбор, включая приостановленные задачи с ранее сохранёнными привязками. Фиксированные контракты остаются защищёнными. Закреплённые серверы и сохранённые данные учитываются в подборе; при невозможности корректного распределения предыдущий черновик сохраняется.
- Регрессия для двухъядерного CPU-майнинга, повторного распределения после паузы и сохранения дисковых резервов.

## 0.7.5.6-alpha — Compact ODNS Marketplace & Range Filters

- Список товаров ODNS на ноутбуке показывает пять компактных карточек вместо трёх без уменьшения шрифта. Уплотнены панель фильтров, кнопка сортировки и краткие характеристики; подробная карточка товара сохранена.
- Оставлены сортировка по цене (возрастание/убывание), тир и основные параметры конкретной категории. Числовые фильтры используют двойные слайдеры с точными значениями каталога, поддержкой клавиатуры и сбросом; совместимость по сокету, типу памяти и другим категориальным признакам остаётся в виде галочек.
- Фильтры с постоянным значением скрыты, обе области прокручиваются отдельно. Цены, баланс, покупка и серверная авторизация не изменены. Добавлены автономные проверки диапазонов, сортировки и прокрутки.

## 0.7.5.5-alpha — Maximum Pool Resource Allocation

- В редакторе ресурсов новой задачи добавлена кнопка автоматического заполнения черновика: полные локальные единицы работы распределяются по доступным серверам выбранного пула с учётом уже занятых ресурсов, VRAM, дискового пространства и I/O, NIC и общей пропускной способности.
- Предпочтение менее производительным достаточным компонентам на каждом сервере (HDD → SSD → NVMe); при ограничении сети учитывается округление до целых Mb/s. Для сложных маршрутов предусмотрен ограниченный поиск, без длительного комбинаторного перебора на серверном тике.
- Черновик по-прежнему требует подтверждения; уже запущенные задачи и сохранённые данные не перераспределяются. Добавлены регрессионные проверки локальности, баланса, ограничений сети, выбора дисков и сохранённых резервов.

## 0.7.5.4-alpha — Emissive crypto key and laptop screen

- Индикатор вставленного криптоключа на серверном терминале и ноутбуке использует существующую светящуюся зелёную текстуру; корпус ключа и пустые порты не светятся. Размеры корпуса, коннектора и линзы одинаковы на обоих устройствах с учётом поворота модели.
- Лицевая поверхность экрана установленного ноутбука использует тот же клиентский emissive lightmap, что и другие терминалы. Освещение мира, питание, USB-механика и сетевые пакеты не изменены.
- Добавлены проверки одинаковых размеров ключей, текстуры индикатора и эмиссии экрана. Визуальная проверка в Minecraft требуется.

## 0.7.5.3-alpha — Exchange Desktop Hint

- Неактивная иконка Open by Biit на установленном ноутбуке показывает «Вставьте криптоключ» вместо «Позже». В портативном режиме — «Установите ноутбук». Подсказки RU/EN в две строки; DataOS/NetOS сохраняют «Позже».
- Доступ к бирже и финансовая логика не изменены. Добавлены регрессии выбора подсказок; визуальная проверка в игре впереди.

## 0.7.5.2-alpha — Power Grid Recovery

- Изолированная сеть без источников и предшествующего питания остаётся обесточенной без ложного защёлкивания защиты при попытке питания терминала/стойки. Присоединение такой сети к работающей не переносит искусственную аварию.
- Внешнее питание HBM/FE: отключение рубильника после трёх подряд недоплаченных 20-тиковых окон неизменной электрической сети, а не после первого. Настройка energy.externalShortfallWindows (1–10, по умолчанию 3). При изменении состава сети проверка начинает новую последовательность, фактические квитанции по-прежнему принадлежат конкретным источникам.
- Во время восстановления оплаченные фиксированные нагрузки имеют прежний приоритет; неоплаченное оборудование, вычисления и охлаждение не получают бесплатную энергию. Реальная перегрузка номинала, отключение питаемой ветви, ручное отключение и сохранённые аварийные защёлки не сбрасываются автоматически.
- Регрессии холодного подключения, восстановления после кратковременного дефицита, длительного дефицита, смены топологии и независимости квитанций. Старые ложные защёлки неотличимы от реальных в сохранении: при необходимости один раз вручную включить рубильник после объединения. Игровая проверка HBM/FE остаётся открытой.

## 0.7.5.1-alpha — Physical Crypto Key Interaction

- Shift+ПКМ по терминалу DataOS (любая половина) или установленному ноутбуку с Crypto Key в основной руке вставляет ключ; Shift+ПКМ пустой основной рукой извлекает ключ непосредственно в руку. Обычный ПКМ открывает интерфейс.
- Удалены выбор слота инвентаря и кнопка извлечения из GUI. Старые сетевые команды вставки/извлечения отклоняются сервером. Балансы, история, вывод валют и биржа сохранены.
- Сохранены права доступа, активация ключа, NBT, визуальная модель USB и отзыв токенов при смене ключа. Физические действия не требуют питания; финансовые операции DataOS по-прежнему требуют питания.
- Добавлены регрессии правил взаимодействия. Игровые проверки остаются открытыми.

## 0.7.4.2-alpha — Open by Biit

- Приложение Open by Biit установленного ноутбука, оригинальная иконка и тёмный интерфейс; доступ только при подтверждённом Crypto Key.
- Линейный график реальных наблюдений курса, автошкала, подсказки времени/цены, постраничная история сделок; банковский и криптовалютный балансы.
- Покупка/продажа с предварительным расчётом, серверным предложением и отдельным подтверждением; изменение курса, USB или закрытие приложения отзывают предложение. ODNS сохранён, DataOS/NetOS не активированы.
- Добавлены ограниченные сетевые запросы, локализация RU/EN, регрессии графика и навигации. Игровые проверки впереди. [Документация](docs/OPEN_BY_BIIT.md).

## 0.7.4.1-alpha — Exchange Engine

- Open by Biit: единый мировой курс KC/NC, бычьи, медвежьи и боковые тенденции, интервал 0.5 игровых суток, история 100 суток по умолчанию, серверная конфигурация.
- Состояние рынка, секретное случайное состояние и история сохраняются в существующем WAL; ограниченное последовательное восполнение пропущенных периодов.
- Атомарные EXCHANGE_BUY/EXCHANGE_SELL в Transaction Engine, один идентификатор сделки для двух счетов, точная арифметика без комиссии/спреда, авторизация через фактический USB ноутбука и одноразовые предложения.
- Серверный API подготовлен; приложение и сетевые торговые пакеты не активированы. [Документация](docs/EXCHANGE_ENGINE.md).

## 0.7.3.3-alpha — DataOS Wallet Improvements

- Разделены счета дата-центра, личный банк и USB-криптокошелёк; вывод суммы и всего доступного остатка NCoin/KriptoCoin, более точные границы кнопок и проверка ввода.
- NCoin, необходимый для погашения долга, зарезервирован: личный вывод не может уменьшить баланс ниже долга; KriptoCoin остаётся отдельной валютой.
- Одноразовые разрешения NCoin отзываются при смене вкладки, потере питания, недоступности терминала и закрытии контейнера; криптооперации проверяют тот же актуальный доступ и ревизию USB.
- Добавлены регрессии долгового резерва, обеих валют, параллельного вывода, переполнения, повторов и перезапуска. Игровые проверки остаются открытыми.

## 0.7.3.2-alpha — Crypto Wallet Integration

- Постоянный USB-разъём в каждом DataOS и установленном ноутбуке, серверное перемещение фактического ключа из инвентаря, извлечение и выпадение при разрушении; условная геометрия вставленной флешки.
- Авторизация и первая активация в устройствах, баланс, публичный адрес, постраничная история. DataOS: перевод суммы или всего остатка KriptoCoin с подтверждением и токеном, связанным с разъёмом и финансовым счётом.
- Ноутбук: панель USB доступна на рабочем столе и в ODNS. Портативный ODNS сохранён без USB. Exchange не активирован.
- Секреты исключены из публичных tile update tags; старые устройства получают пустой разъём. Добавлены проверки токенов, NBT и ресурсов. Игровые проверки не проведены. [Документация](docs/CRYPTO_WALLET_INTEGRATION.md).

## 0.7.3.1-alpha — Crypto Key

- Физический Crypto Key / Криптоключ: компактная 3D-модель USB с серым/зелёным индикатором, стак 1, без рецепта, продажа пустых ключей через ODNS (предварительная цена 20 NCoin до множителя).
- Серверная инициализация из доверенного ItemStack, 256-битный секрет, независимый публичный UUID и SHA-256-проверка; баланс и история остаются в EconomyStore. Копии действующего ключа авторизуют один и тот же счёт.
- Запись счёта и проверочного значения в одном WAL-кадре; совместимое чтение старых кадров, сохранение при checkpoint. Повторная инициализация сохранённого pending-ключа не создаёт новый счёт.
- Подготовлены авторизованные серверные API истории, баланса и перевода KriptoCoin с дата-центра. Ни один новый финансовый пакет, USB-разъём или интерфейс не добавлен.
- Регрессии авторизации, восстановления, конкурентных операций и NBT. [Технические гарантии и ограничения](docs/CRYPTO_KEY.md).

## 0.7.2.3-alpha — Placeable Laptop

- Ноутбук можно установить на твёрдую поверхность; ПКМ открывает существующий рабочий стол и ODNS Market. Shift+ПКМ в воздухе сохраняет портативный режим.
- В мире используется прежний дизайн и текстуры с равномерным масштабом 80%: ширина 0,7 блока, глубина 0,65, высота 0,57. Модель опущена до поверхности. Контур ограничен моделью, коллизии повторяют основание и экран.
- Сохранён ID odc:laptop, прежний рецепт и модель предмета. Сессия установленного ноутбука проверяет наличие блока, мир, дистанцию и состояние игрока; маркет использует прежний банк и токены.
- Добавлены проверки геометрии и допуска сессии. Игровые проверки ещё не проводились.

## 0.7.2.2-alpha — ODNS Marketplace

- ODNS: главная с устойчивой случайной подборкой, иерархический каталог, поиск RU/EN, фильтры, сортировка, игровые модели и страницы товаров с характеристиками.
- Серверный каталог новых предметов ODC, предварительные базовые цены в odns-prices.properties, мировой множитель worldPriceMultiplier (по умолчанию 1.0).
- Покупки за личный NCoin через Transaction Engine, одноразовый токен, выдача в инвентарь и выброс остатка; журнал незавершённых выдач с безопасной блокировкой неоднозначного восстановления.
- Не добавлены динамические цены, биржа, Crypto Key, подключение других приложений, корзина и доставка. Игровые проверки не подтверждены. [Документация](docs/ODNS_MARKETPLACE.md).

## 0.7.2.1-alpha — Laptop Shell

- Новый предмет Laptop / Ноутбук, оригинальная объёмная модель с пиксельными текстурами, предварительный рецепт, стак 1; не требует питания или заряда.
- Отдельный адаптивный рабочий стол, четыре иконки приложений, панель задач, игровые часы, закрытие и возврат на рабочий стол. DataOS, NetOS и Exchange не активны.
- ODNS Market: оригинальная оранжево-белая оболочка и предварительная страница в стиле интернет-магазина; каталог и покупки не реализованы.
- Серверный контейнер Forge проверяет игрока, мир, руку и наличие ноутбука; основа сессии для будущего магазина. Экономический код не изменён.
- RU/EN, автоматические тесты состояния/геометрии/допуска сессии, проверки ресурсов, документация и отдельный список идей магазина (текущий перечень: [отобранные идеи](OpenDataCenter-SELECTED-IDEAS.md)). Игровые проверки ещё не проведены.

## 0.7.1.2-alpha — Economy Integration & DataOS Wallet

- Единый долговременный финансовый журнал подключён к планировщику задач, контрактным взносам, выплатам, штрафам и долгам; загруженные и подтверждённые виртуальные вычисления используют один путь расчёта.
- Выплаты и контрольные точки заданий фиксируются атомарным пакетом за расчётный цикл. Финансовые UUID не объединяются при изменении LAN; неоднозначные связи блокируются.
- DataOS: NCoin/KriptoCoin дата-центра, личный NCoin, доход/расход, долг, удержанная история с фильтрами, перевод NCoin по одноразовому серверному токену. Вывод KriptoCoin закрыт до Crypto Key.
- Повторно безопасная миграция однозначно сопоставленных старых остатков; неподтверждённые счета сохранены в прежнем хранилище, не доступны для расходования. Старые покупки и обмен отключены до соответствующих этапов.
- Регрессии финансовых пакетов и восстановления NBT, синтетические нагрузки 100/1000/10000 задач. Фактический CI и проверки Minecraft не подменяются тестами исходников. [Технические подробности и ограничения](docs/ECONOMY_INTEGRATION_0712.md).

## 0.7.1.1-alpha — Economy Core & Transaction Engine

- Серверное ядро с фиксированной точностью 1/1000 монеты, раздельными NCoin/KriptoCoin, счетами дата-центров, банковскими счетами по никнейму и серверными криптокошельками.
- Транзакции, атомарные пакеты, долговой учёт, устойчивые ключи операций, WAL с CRC и fsync, восстановление оборванного хвоста и контрольные снимки.
- Финансовые UUID и привязки оборудования/задач независимо от терминального якоря; неоднозначное объединение блокируется. Подготовлены серверный адаптер и явный повторно безопасный импорт старых балансов.
- Действующие начисления, магазин и DataOS пока не переключены на новое ядро. Новое хранилище не активируется автоматически, миграция и игровые проверки не заявлены завершёнными.
- Добавлен автономный набор EconomyStoreTest (Java 8, Bash/PowerShell/Gradle). Проверки фактической сборки — в CI конкретного коммита. См. [интеграцию экономики](docs/ECONOMY_INTEGRATION_0712.md).

## 0.6.4.16-alpha — Emissive terminal displays

- Самосвечение лицевой поверхности экранов DataOS и сетевых терминалов T1/T2/T3 во включённом состоянии через существующий Forge lightmap; выключенные экраны, корпус, клавиатура и боковины не светятся.
- Без изменения освещённости мира, энергетической логики, сетевых пакетов и тиков. Сохранена анимация дисплея DataOS.

## 0.6.4.15-alpha — Industrial radio infrastructure

- Новые модели радиоантенны, спутниковой тарелки и телекоммуникационной вышки; вышка занимает 2×2×5 блоков, антенна и тарелка имеют по два несущих блока с декоративным выносом.
- Только два выделенных разъёма в основании: питание сзади, оптоволокно слева. Визуальные соединения кабелей и серверные графы используют одинаковое ограничение.
- Старая расстановка устройств требует демонтажа и повторной установки; ранее проложенные кабели нужно перенести к разъёмам. Скорости и потребление не изменены.

## 0.6.4.14-alpha — Industrial transformer control panel

- Общий интерфейс T1/T2/T3: механический рубильник энергосети, номинал трансформатора, установленная мощность всей сети и схема HE/FE → трансформатор → фактическая выдача в ваттах за последний цикл.
- Положение рубильника отражает подтверждённое сервером состояние; сохранены блокировка восстановления неполной сети и индикация аварии. Энергетическая логика и сохранения не изменены.
- Добавлены регрессии геометрии, состояний рубильника и определения типа входной энергии.

## 0.6.4.13-alpha — Per-device CPU and GPU allocation

- В редакторе ресурсов DataOS каждая физическая CPU и GPU показана отдельной строкой с моделью, сервером и номером сокета/PCIe. Один слайдер выбирает количество доступных ядер/чипов конкретного устройства, без раскрытия отдельных ядер или моделей GPU.
- Сохранены точные физические резервы и ограничения доступности; CPU/GPU используют независимую постраничную загрузку. RAM, накопители и сеть не изменены.
- Добавлены регрессии для двухсокетных серверов, нескольких GPU и занятых ядер.

## 0.6.4.12-alpha — Stable terminal power indicators

- Отделено предварительное резервирование мощности от подтверждённого состояния устройств: мониторы и сетевые терминалы не получают ложные обновления питания до завершения расчёта.
- При изменении общей нагрузки подтверждённые HE/FE сначала покрывают фиксированное потребление ранее включённых терминалов и сетевого оборудования. Неоплаченные вычисления и охлаждение по-прежнему приостанавливаются; защита от реального отключения и перегрузки сохранена.
- Зелёный индикатор трансформатора отражает реально полученную энергию конкретного источника, а не достаточность энергии для всех запланированных потребителей.

## 0.6.4.11-alpha — Stable power topology updates

- Перестроение электрического графа выполняется на границе секундного цикла, а не во время чтения состояния после изменения LAN или блоков. Текущие окна приёма HE/FE не отменяются при обычном строительстве.
- Фактически полученная энергия сопоставляется с сохранившимися экземплярами трансформаторов; при разделении и объединении сетей каждый платёж учитывается только один раз. Стабильная опорная точка колебаний мощности — трансформатор, а не случайный край сети.
- Недостаток подтверждённой энергии при изменении нагрузки не считается немедленной аварией: ожидание нового окна не выключает намерение запуска серверов и не создаёт ложное предупреждение Terminal power lost. Реальные отключения, недостаток мощности в стабильной сети, ручное отключение и перегрузка сохраняют защиту.
- Снята ложная аварийная фиксация при обычной инвалидации виртуального снимка загруженного блока. Непроверенные виртуальные топологии не получают бесплатное питание. Полный сценарий частичной загрузки и перезапуска HBM требует отдельной проверки.

## 0.6.4.10-alpha — Simplified task list

- Удалены локальные фильтры, поиск, сброс, сортировка по столбцам и счётчик результатов во вкладке задач. Активные, история и четыре раздела каталога сохранены; список показывает все задачи выбранного раздела.
- Таблица начинается непосредственно под навигацией и занимает всю доступную высоту до кнопки «Подробнее». Прокрутка, выбор строк, размер ползунка и его перемещение используют общую геометрию. При выделении сохраняется компактная строка статуса, полные характеристики доступны в подробностях.
- Остальные вкладки, редактор ресурсов и серверная логика задач не изменены. Добавлены тесты размеров, последней строки и прокрутки.

## 0.6.4.9-alpha — Coolant pipe visual polish

- Жидкостная труба получила более тонкое скруглённое пиксельное сечение (5,5/16 блока), матовый серый металл и узкие бирюзовые полосы соединений. Повороты и разветвления используют общую геометрию, торцы закрываются только при отсутствии соединения; иконка отображает прямой участок трубы.
- Физика, рецепты, жидкостный граф и все остальные блоки не изменены. Добавлена проверка геометрии всех 64 комбинаций соединений. Требуется визуальная проверка в игре.

## 0.6.4.8-alpha — Industrial liquid chillers

- Три чиллера получили общий корпус 2×1×1 блока, два верхних вентилятора, объёмные радиаторы, цветовые акценты и 3D-иконки. Зелёный/синий/фиолетовый тир; существующая производительность и энергопотребление сохранены.
- Единственный жидкостный порт находится на торце контроллера. Все остальные внешние грани обеих половин принимают питание ODC. Электрический и жидкостный графы считают один чиллер, обе ячейки входят в его физический снимок.
- Во время работы вентиляторы используют 4 кадра по 2 тика; белые частицы пара поднимаются над обоими вентиляторами только на клиенте. Выключенные вентиляторы неподвижны. Старые одноблочные чиллеры необходимо переустановить; игровые проверки требуются.

## 0.6.4.7-alpha — Network cabinets

- Сетевые терминалы T1–T3 теперь занимают 2×1×2 блока с одним контроллером. Объёмный экран, клавиатура, вентиляция, дверцы, задние вентиляторы, цветовые акценты тира и 3D-иконки. Светятся только рабочие индикаторы, без источников света.
- Два отдельных порта сзади в нижних блоках: жёлтый WAN (оптоволокно), голубой POWER (питание ODC). DATA и соседние стойки/терминалы соединяются со всеми четырьмя ячейками. Физический индекс и электрическая сеть учитывают порты; WAN-направление сохраняется в NBT. Пропускная способность и потребление не изменены.
- Старые одноблочные терминалы необходимо переустановить и заново подключить uplink/кабели. Требуется проверка в игре; отдельно известная проблема восстановления питания после перезапуска не исправляется этим изменением.

## 0.6.4.6-alpha — Industrial transformers

- Все три трансформатора имеют общий новый корпус 2×1×1,5 блока, полную физическую область 2×1×2, объёмные радиаторы, верхнюю вентиляционную крышку, предупреждающую панель и зелёный/синий/фиолетовый акцент тира. Индикатор состояния остаётся отдельным светящимся элементом.
- Один контроллер на четыре блока, четыре ориентации, единое взаимодействие и выпадение одного предмета. Текстуры 16×16, полноценная 3D-иконка.
- Жёлтый порт принимает HE/FE только на нижнем входном торце; голубой порт соединяется с силовой сетью ODC только на противоположном нижнем торце. Визуальная и электрическая топологии используют одну проверку порта. Лимиты мощности и преобразование сохранены.
- Старые одиночные трансформаторы необходимо снять и установить заново; автоматическое расширение не выполняется во избежание замены соседних блоков. Перезапуск HBM и поведение в реальной игре требуют проверки.

## 0.6.4.5-alpha — Uniform DataOS window scale

- Все восемь вкладок, подменю задач и экран без питания используют общий расчёт масштаба, высоты и положения окна. При переходе между вкладками интерфейс больше не меняет размер.
- Масштаб — среднее арифметическое двух прежних масштабов для текущего размера окна. Сохраняется вертикальная прокрутка, минимум шесть строк задач в проверяемых размерах окна и увеличение полезной высоты при наличии места.
- Добавлены тесты среднего масштаба, границ окна и геометрии всех вкладок; требуется визуальная проверка в Minecraft.

## 0.6.4.4-alpha — Emissive status indicators

- Индикаторы серверов, коммутаторов и стоек получили выступающие линзы и отдельную яркость lightmap. Мигающая текстура активности сохранена; выключенные лампы и корпус используют обычное освещение.
- Индикаторы трансформаторов, охладителей, радио-/спутниковых антенн, вышек, сетевых терминалов, DataOS и реле отрисовываются с собственной яркостью. Для встроенных в панель индикаторов выделены только соответствующие пиксели, а не вся панель. Существующие цвета и логика состояний сохранены.
- Статические светящиеся грани запекаются в обычные чанковые модели Forge; новых TileEntity, источников света, серверных тиков и сетевых пакетов нет. Требуется визуальная проверка в тёмной комнате и с установленными модами рендеринга.

## 0.6.4.3-alpha — Rack face relief and lightweight icons

- Лицевые панели серверов получили объёмную фасцию и выступающие крепёжные края. Существующие текстуры и индикаторы сохранены; глубина не пересекает закрытое стекло. Коммутаторы, патч-корды, задние разъёмы и охлаждение в стойке не изменены.
- Сервер определяет нажатый модуль пересечением луча с геометрией его лицевой панели, включая обе половины 9U. Клик по рамке или щели не извлекает соседний модуль. Извлечение по приседанию остаётся серверным.
- Иконки девяти корпусов и десяти коммутаторов — облегчённые 3D-модели; отдельные 16×16 текстуры генерируются из оригиналов при Gradle-сборке. Мировые текстуры не уменьшены. Состояния готовности сохранены.
- Добавлены регрессии геометрии и путей ресурсов; визуальная проверка Minecraft необходима.

## 0.6.4-alpha — 3D Chassis & Switch Models

- У девяти корпусов появились индивидуальные лицевые панели. Например, 2U Compact узнаётся по узким вертикальным корзинам, 4U Storage — по четырём рядам лотков, а 4U GPU — по двум крупным воздухозаборникам.
- Пустой и собранный корпус в инвентаре используют ту же лицевую текстуру, которую рендер стойки выбирает для этого состояния. В руке и на земле видны крышка, боковины и задняя панель.
- Десять моделей коммутаторов получили объёмные предметы с исходной панелью на 2, 4 или 8 портов и погашенными индикаторами. [Сравнительный лист оборудования](docs/art/rack-equipment-0.6.4.png)
- Собранный JAR проверен в клиенте Forge 14.23.5.2860. Игровой рендер отрисовал 28 вариантов в инвентаре, в каждой руке от первого и третьего лица и на земле. Отдельно проверены панели этих же вариантов рендером обычных, стеклянных и тестовых стоек 4U и 9U.

## 0.6.4.1-alpha — 2D Pixel Art

- Для 18 предметов охлаждения нарисованы плоские иконки 32×32 с прозрачным фоном и пиксельными контурами. Серия использует графитовые, серебристые и медные оттенки существующего каталога.
- У корпусных вентиляторов Breeze 40, Breeze 60 и Breeze Turbo пять, семь и девять лопастей соответственно. Пассивные радиаторы различаются формой оребрения, а среди активных кулеров есть низкопрофильная турбина и двухбашенная конструкция.
- У водоблоков видны парные порты, крепёж и контактная пластина. [Сравнение с 0.6.3.17-alpha](docs/art/cooling-before-after-0.6.4.1.png) · [Все комплектующие по категориям](docs/art/component-catalog-0.6.4.1.png)
- Проверены целостность 238 PNG, прозрачность и пути 92 иконок, содержимое итогового JAR. Выполнены 35 507 штатных проверок ресурсов, существующие тесты ядра и Gradle build на JDK 8. Игровой просмотр остаётся неподтверждённым — тестовый клиент завершился с NullPointerException в Forge NetworkRegistry.newChannel до загрузки атласа.

## 0.6.3.17-alpha — Compact task catalog

- Активные и история остаются прямыми вкладками; постоянные задачи, рынок, контракты и услуги доступны через выпадающий каталог. Сохранены исходные идентификаторы разделов и серверная механика.
- Независимые фильтры вида задачи и тира T1–T3 действуют во всех разделах. Поиск, расширенные фильтры и сортировка сохранены, добавлены сброс и количество результатов.
- Вкладка задач масштабируется с минимальной логической высотой 384 и увеличенной высотой списка (не менее 10 строк), в том числе при широком оконном режиме. Остальные вкладки DataOS не изменены. Добавлены тесты геометрии и фильтрации; требуется визуальная игровая проверка.

## 0.6.3.16-alpha — Equipment diagnostics

- Панель сервера объясняет блокировку включения: отсутствующие/несовместимые детали, повреждения, ожидание температуры, питание и перегрузка PSU. Подсказки на кнопке питания, в DataOS и в свойствах сервера.
- Коммутатор отмечает серверы без NIC, объясняет отсутствие или повреждение сетевого адаптера, занятый порт, существующую связь и отсутствие патч-корда. Подсказки доступны и для выключенных кнопок. Русский/английский интерфейс.
- Существующие проверки включения и соединений сохранены; общие коды причин покрыты автоматическими тестами. Игровая проверка требуется.

## 0.6.3.15-alpha — Workbench visual polish

- Перекомпонован рабочий стол: зелёная плата, отдельная серая секция накопителей и PSU, вентиляторы в два ряда справа над статусом. Заголовки отделены от слотов и декоративных дорожек.
- Единая геометрия отрисовки, подсказок и контейнера; 54 позиции, включая корпус, проверяются на пересечение областей клика. Нижний стандартный инвентарь и масштабирование сохранены.
- Игровой визуальный контроль при разных масштабах GUI и языках ещё требуется.

## 0.6.3.14-alpha — Workbench mouse interaction fix

- Восстановлены раскладка ЛКМ/ПКМ и заполнение СКМ в творческом режиме; перед каждой записью повторно проверяются физические ограничения слотов. Неудачная установка не списывает предмет.
- Убрано перехватывание быстрых повторных кликов двойным кликом (PICKUP_ALL всё ещё запрещён). Обычные клики, перемещение курсора и раскладка сравнивают итоговое состояние клиента и сервера; при расхождении используется штатная полная синхронизация окна.
- Добавлены независимые тесты протокола раскладки и пересечения PCIe. Игровые тесты мыши на двух клиентах ещё необходимы.

## 0.6.3.13-alpha — Rack extraction desync fix

- Извлечение серверов и коммутаторов использует штатное состояние приседания на сервере (любая назначенная клавиша), один vanilla RMB путь. Старый пакет Remove оставлен только как неактивный идентификатор протокола; Ctrl больше не перехватывается.
- Приседание с предметом в руке не переключается на установку предмета при клике по передней стороне стойки; стек выдаётся только после удаления из мастер-инвентаря. Синхронизация изменённых слотов игрока с сервером; остаток при заполненном инвентаре выпадает.
- Анимация стеклянной двери не перехватывает извлечение. Задний коллектор сохраняет собственное взаимодействие. Проверка двух клиентов в Minecraft требуется.

## 0.6.3.12-alpha — Creative test kit

- Исправлен провал теста теплового запаса 4U Storage: HDD IronWolf 8 и более эффективные PSU Titanium вместо прежних компонентов. Критерии тепловой безопасности не ослаблены.

- Отдельная вкладка тестирования: шесть собранных серверов (по два 1U/2U/4U), автономная стойка 50 кВт, сетевой и энергетический набор. Серверы имеют реальные детали, обычные температуры и PSU; UUID назначается при установке. Все пресеты воздушные, без внешнего контура.
- Тестовая стойка отдельным блоком, без рецепта: локальная изолированная электрическая сеть, не питает соседние блоки, поддерживает 4U/9U, LAN и обычную защиту. Виртуальные снимки учитывают её локальный источник.
- Автономные тесты проверяют валидность, PSU, LAN и 3600 секунд максимальной нагрузки при 25 °C и +10% мощности. Игровая проверка ещё нужна. Терминал, WAN и охладители требуют отдельного питания.

## 0.6.3.11-alpha — Rack and terminal geometry fix

- Внутренние поверхности крышек и боковин стоек доведены до задней кромки (z=16) без восстановления задней стенки. Исправлены обычные/стеклянные 4U и 9U, модели предметов. PDU, коллектор и двери не изменены.
- Закрыт горизонтальный стык под клавиатурой терминала (включённое/выключенное состояние и модель предмета).
- Добавлены проверки целостности этих граней в validate_assets.py; визуальная проверка в Minecraft ещё требуется.

## 0.6.3.10-alpha — Workbench GUI bugfix

- Стол сборки автоматически вписывается в доступную область экрана при большом GUI scale; виртуальные координаты используются для рендера, ввода и подсказок без изменения глобального масштаба Minecraft.
- Нижний инвентарь использует ванильную текстуру GuiChest, стандартные 27+9 слотов и локализованную подпись; верхняя область сборки сохранена. Индексы слотов и логика переноса не изменены.
- Добавлены автономные проверки размеров, видимости всех 36 слотов и преобразования координат; игровая проверка ещё нужна.

## 0.6.3.9-alpha — Cooling Finalization & Full Regression

- Первая полная Forge-сборка CI 46144447215 — success, JAR опубликован. Дополнительно: страницы оборудования по 32 строки, ограниченная история, кэш совместимости охлаждения, исключение невалидных кулеров из теплоотвода, тесты шлангов/границ/пагинации. Сборки следующих коммитов проверяются отдельно.

- Исправлен конфликт двух методов Rack.onLoad, появившийся в 0.6.3.7: единый обработчик сохраняет сброс powered/running/switchOnline и восстановление pending thermal после загрузки.
- Зафиксирована исходная контрольная точка CI 46143166106 (0.6.3.8): test-core и 35 485 проверок ресурсов прошли; compileJava не прошёл из-за duplicate onLoad. Итоговый статус 0.6.3.9 проверяется по GitHub Actions конкретного коммита, не по этой контрольной точке.
- Ручные игровые проверки не выполнены; см. docs/COOLING_MANUAL_CHECK.md. Согласованные ограничения: виртуальное охлаждение только сертифицированных эксклюзивных контуров, пауза активных частичных снимков, история DataOS за сеанс, ремонт и троттлинг отложены.

## 0.6.3.8-alpha — Cooling UI & Visuals

- Стол сборки: слоты кулеров непосредственно под CPU, водоблоки под физическими позициями PCIe, FAN, PSU и PCIe с учётом модели корпуса и платы; подсветка несовместимого предмета, недоступных и перекрытых слотов, повреждённых комплектующих. Индексы, сохранение NBT и серверная валидация не менялись.
- DataOS: кнопка «Свойства» открывает прежнее окно сервера; выбор пула и переходы к задачам остаются внутри. Добавлены температуры физических CPU/GPU и пределы, внутренний воздух и компоненты, установленные кулеры/вентиляторы, контур, повреждения, причина аварии и доступность перезапуска.
- Cooling tab (ID 4): тепловая мощность, средняя температура измеряемых узлов и общий максимум, жидкостный теплоотвод и подтверждённая мощность, фактический воздушный отвод, список контуров/охладителей, ссылки на thermal_shutdown/thermal_damage. Общие контуры считаются один раз; их мощность общая для всех подключённых стоек, а не эксклюзивная мощность текущего LAN.
- График ограничен 120 отсчётами (раз в 20 игровых тиков), хранится только в текущем сеансе просмотра, сбрасывается при изменении набора серверов или перерыве. В одном пакете до 128 строк оборудования и 12 событий. Мониторинг показывает загруженные подключённые серверы владельца, а не виртуальные снимки; это ограничение экрана, не отключение offline simulation. Воздушное охлаждение не имеет фиксированного доступного номинала в ваттах. Снимок читает уже вычисленные данные; не запускает повторный thermal step, не резервирует питание и не загружает чанки.
- Визуализация: отдельные пиксельные текстуры и модели шести дополнительных корпусов; 18 уникальных иконок охлаждения, двухцветные объёмные 0U коллекторы и трубки в заднем левом канале, внешние трубы с существующим multipart соединением, корпуса охладителей T1–T3 с индикаторами. Красный индикатор охладителя означает недоступность питания/работы, а не новую механику повреждения охладителя. PDU, передние LAN-патч-корды и отдельный проход стеклянной двери сохранены. Кэш геометрии шлангов ограничен высотой стойки, позицией и размером сервера; тот же непрозрачный батч.
- Предварительные рецепты новых корпусов, охлаждения, коллектора, трубы и охладителей; ru/en. Баланс рецептов не финальный. Готовность определяется существующими свойствами Hardware.

### 0.6.3.9 — обязательная проверка

1. Forge compileJava, test-core, verifyDataOSUi и validate_assets; проверить размер пакета в игре и максимальную конфигурацию.
2. Все девять корпусов, оба CPU, широкие GPU, отсутствие материнской платы и жидкости, совместимость кулеров, извлечение при заполненном инвентаре, сохранение повреждённых предметов.
3. DataOS: переходы между восемью вкладками, скролл и масштаб, выбор пула/переименование, доступы чужих игроков, обновление температур, отсутствие данных, общие контуры, события и возврат.
4. Четыре направления стойки, 4U и 9U, открытые двери, все сочетания PDU/LAN/коллектора, пересечения и Z-fighting; проверить модели охладителей и соединения труб, индикаторы и состояние без питания.
5. Live/partial/offline, аварии, повторный запуск и сохранение после перезагрузки; нагрузочный тест 200/500/1000. Итоговая сборка и интеграционные проверки ещё не выполнены. Не считать этот этап релизом с подтверждённой игровой работоспособностью.

## 0.6.3.7-alpha — Persistent Cooling & Optimization

- Температуры всех загруженных серверов и точных контуров сохраняются с ограниченной периодичностью; snapshot schema 6 хранит тепловые характеристики и контуры.
- Виртуальный цикл использует существующие DC breakdown и подтверждённый бюджет, учитывает idle и охладители; при частичной загрузке — пассивное охлаждение без бесплатной мощности. Без новых chunk tickets.
- Виртуальная термическая авария блокирует settlement, фиксирует повреждения и причину, сохраняет независимую pending запись. При загрузке применяется к совпавшему UUID/владельцу/месту/моделям, без создания предметов.
- Стабильный набор виртуальных снимков больше не вызывает принудительный rebuild PowerGrid каждый цикл. Тепловой профиль переиспользуется, линейное распределение по контуру, тесты NBT и реальный автономный benchmark 200/500/1000.
- Ограничения: общие между независимыми LAN контуры не сертифицируются для виртуальной работы; частично выгруженные активные снимки паузятся; старый schema 5 требует пересъёмки; восстановление температур точного состава, изменённый состав может начинать с ambient. Результаты тестов по CI; игровая проверка не проводилась.

## 0.6.3.6-alpha — Thermal Protection & Hardware Failure

- Проверка индивидуальных пределов CPU/GPU и общей температуры остальных электронных деталей после теплового цикла, до settlement. Аварийное отключение целого сервера, отсутствие новой оплаты результата с остановленного оборудования.
- Независимый шанс 5% на каждую установленную электронную деталь однократно при аварии, конфиг cooling.thermalFailurePercent 0–100. Охлаждение и корпуса не повреждаются.
- NBT ODCBroken на первоначальной модели детали, физические индексы/ширина PCI-E и UUID сохранены. Повреждённая сборка не запускается, сломанную деталь можно извлечь, но нельзя вновь установить. Каталог ресурсов исключает повреждённые детали; существующие привязки не перенумеровываются.
- Причины OVERHEAT/HARDWARE_FAILURE, журнал с температурой/пределом, отдельная запись каждой повреждённой детали, подсказка и предварительные статусы.
- Ручной запуск после остывания на 10 °C ниже каждого индивидуального порога и замены всех повреждённых деталей. Защёлка ThermalFault и контрольный снимок температур в NBT корпуса.
- Автономные тесты порогов, поломок, повторного пуска и NBT/извлечения. Полная виртуальная симуляция и сохранение всех температур — этап 7; троттлинг/ремонт не реализованы. CI 0.6.3.5: 46137788752 success.

## 0.6.3.5-alpha — Liquid Cooling Infrastructure

- Коллектор 0U, установка/снятие сзади стойки, NBT, поддержка 4U/9U, сохранение при объединении и разделении без дублирования.
- Универсальная труба, независимая кэшируемая топология жидкостных контуров и автоматическое подключение CPU/GPU водоблоков через коллектор.
- Охладители T1/T2/T3: 5/25/100 кВт тепловой мощности, 1.5/6/20 кВт электрической; постоянное потребление при подключении к стойке. PowerGrid подтверждает питание, общий множитель снижает доступную мощность, номинал не превышается.
- Двухфазная симуляция: подготовка тепла и всех запросов, пропорциональное выделение, обновление общей температуры контура с тепловой инерцией. Без насоса, объёма и CFD.
- Предварительные модели, локализации, автономные тесты LiquidCoreTest. Финальные трубки внутри стоек, рецепты и DataOS позже.
- Пока только загруженные контуры; температура контура сбрасывается при изменении состава, виртуальное охлаждение не реализовано. Предыдущая версия CI 46137237714 success.

## 0.6.3.4-alpha — Thermal Engine

- Секундная модель отдельных CPU/GPU, общего воздуха и внутренних деталей; теплообмен с инерцией, без CFD, с сохранением энергии при обмене.
- FixedResources/TaskEngine сохраняют DC breakdown в кэше плана; реальная AC нагрузка определяется из дельты существующего бюджета, после подтверждения сети. Потери PSU и электричество вентиляторов учитываются однократно.
- Кэш профиля и коэффициентов, пассивное остывание при отключении, жидкостный API с нулевым охлаждением без контура. Настройка cooling.ambientTemperature (25 °C, 0–100).
- Добавлены автономные тесты теплового баланса и сценариев. Исправлена проверка реестра item-моделей 0.6.3.3: regex учитывает CPU_COOLER/GPU_COOLER.
- Пока температура только в памяти загруженных стоек, защита, выгруженные чанки, физические жидкостные контуры и UI — следующие этапы.

## 0.6.3.3-alpha — Cooling Components

- 18 моделей охлаждения (3 вентилятора, 12 CPU-кулеров четырёх типов, 3 GPU-водоблока), добавлены в конец каталога без изменения прежних индексов.
- Временный интерфейс верстака с 17 дополнительными слотами, совместимость по корпусу и установленному CPU/GPU; GPU-водоблок привязан к старту физической карты, не к числу логических GPU.
- При извлечении/замене CPU/GPU охлаждение возвращается в инвентарь; недостаток места блокирует операцию. Shift-click требует место для обоих предметов.
- Индивидуальные критические температуры всех электронных моделей и предварительные тепловые параметры; детали охлаждения исключены из термической поломки.
- Потребление вентиляторов и активных кулеров включено в номинальную/расчётную DC нагрузку и преобразуется существующим КПД PSU. ThermalProfile и необязательный per-slot результат TaskEngine.Node.watts готовы для следующего этапа.
- Пока нет температурной симуляции, поломок и жидкостной инфраструктуры. Временные иконки, рецепты и финальный GUI отложены. Предыдущая сборка 0.6.3.2: CI success 46136586847.

## 0.6.3.2-alpha — Chassis Architecture

- Единый каталог девяти корпусов, отдельные registry ID, ограничения PCI-E/PSU/вентиляторов, платы по числу сокетов, воздушное/жидкостное охлаждение.
- Старые индексы 0–35 сохранены, добавлены зарезервированные 17 позиций охлаждения; прежние NBT сборки читаются без перемещения и смены UUID.
- Верстак, готовность, рендер PSU и планировщик учитывают модель. Виртуальные снимки schema 5 содержат ID корпуса; старые снимки отбрасываются до повторной загрузки, задачи/пулы/аварии остаются.
- Исправлена тестовая конфигурация dual CPU из 0.6.3.1: убрано пересечение PCI-E в фикстуре, ограничения не ослаблены.
- Временные общие текстуры, новые корпуса пока в творческом каталоге; GUI охлаждения и рецепты позже. См. docs/COOLING_IMPLEMENTATION.md.

## 0.6.3.1-alpha — Hardware Fixes

- PCI-E размещение проверяет непрерывный диапазон с учётом корпуса и материнской платы; свободные позиции под широкой картой серые и отключены, освобождаются при замене/извлечении.
- Проверки на сервере для обычной установки, замены, shift-click и прямой записи инвентаря; клиентские пакеты синхронизации принимают авторитетное состояние.
- Старые пересекающиеся сборки возвращают CAPACITY; существующие предметы не удаляются, не перемещаются автоматически и доступны для извлечения на верстаке. Формат NBT не меняется.
- Расширены ServerSpecTest и WorkbenchTransferTest; добавлен журнал этапов охлаждения. Minecraft вручную не запускался.

## 0.6.2.10-alpha — Power Indicators

- Три цвета индикаторов на трансформаторах T1–T3 и задних PDU 4U/9U: зелёный — подтверждённое питание, красный — авария, погашенный — выключено/нет подтверждения.
- Рубильник сохраняет положение; зелёный трансформатор требует фактически принятой HE/FE, PDU показывает состояние физической сети независимо от включения серверов. Локальный PSU fault не окрашивает исправную сеть в красный.
- Синхронизация через существующие пакеты TileEntity только при смене цвета, без нового NBT состояния на диске и без дополнительного обхода графа. Тесты состояний и ресурсов добавлены; игровой визуал не проверен.

## 0.6.2.9-alpha — Power Fluctuations

- Случайный множитель суммарной нагрузки отдельной энергосети каждые 20 тиков, ±10% по умолчанию; настройка energy.powerFluctuationPercent (0–100, 0 отключает).
- Один множитель на весь цикл, общий для предварительных и фактических резервирований. Округление суммарного расхода, без изменения топологии, номиналов PSU или мощности источников.
- Запрос HE/FE использует множитель следующего цикла для текущей базовой нагрузки, чтобы постоянная нагрузка не теряла подтверждение при изменении случайного коэффициента. Недостаток питания по-прежнему вызывает аварию.
- DataOS показывает изменённое суммарное потребление и категории, индивидуальные карточки показывают базовое потребление. Виртуальные снимки сохраняют базовую нагрузку, без накопления множителя. История остаётся с шагом 5 игровых секунд.
- Добавлены автономные проверки диапазона, округления, предварительного бюджета и прогноза следующего цикла. Игровая проверка требуется.

## 0.6.2.8-alpha — Rack PDU & Finalization

- Убраны задние стенки всех вариантов обычных и стеклянных стоек, включая инвентарные модели. Передние рамы, стеклянная дверь и её анимация сохранены.
- Добавлен встроенный 0U PDU с розеткой на каждый U и объёмные силовые провода. 1/2/4U серверы: ровно один провод на каждый установленный PSU, пустые места закрыты заглушками; любой коммутатор: один провод.
- Геометрия автоматически следует синхронизированному инвентарю стойки, повороту и размеру; 9U рендерится целиком мастером. Передние патч-корды сохранены.
- PDU исключительно визуальный, без нового предмета, NBT, GUI, сетевых пакетов и ограничений питания. Восемь новых текстур, кэшированные меши с отдельными высотными дорожками.
- Добавлены тесты геометрии, количества проводов, поворотов, слотов и моделей; полный существующий набор тестов сохранён. Завершён исходный объём 0.6.2, игровые интеграционные проверки перечислены отдельно. Охлаждение не начато.

## 0.6.2.7-alpha — Power Monitoring

- Переработана вкладка «Питание» DataOS: отдельные физические энергосети, переключение, подтверждённая доступная мощность, фактический расход, свободная подтверждённая мощность и установленный номинал.
- Серверная история за 10 игровых минут (120 точек, шаг 5 игровых секунд), две линии, разрывы при отсутствии подтверждённых данных; история в памяти, не сохраняется при перезапуске.
- Категории: серверы, коммутаторы, сетевые терминалы, антенны/вышки, DataOS, прочее. Отдельный список серверов не добавлен. Источники с номиналом, полученной мощностью, HE/FE, координатами и состояниями.
- Отображаются аварии и ручное отключение; неполные сети и отключённая проверка питания не выдаются за подтверждённый запас. Статистика общей физической сети включает все её потребители, независимо от LAN.
- Внешние источники показывают только фактически полученную мощность; неиспользуемый потенциальный запас внешнего генератора неизвестен. Старые виртуальные снимки без разбивки фиксированной нагрузки отображают её как «прочее» до нового подтверждения.
- Снимок выбранной сети и до 32 источников передаются по существующему окну DataOS. Добавлены автономные тесты истории, суммирования и независимости сетей; необходимы игровые проверки GUI/пакетов.

## 0.6.2.6-alpha — Persistent Power Simulation

- Сохранены отдельные позиции потребителей, физические энергогруппы, источники, соседние внешние подключения и постоянная нагрузка; снимки старой схемы заменяются после подтверждения на загруженном дата-центре, аварии сохранены.
- Виртуальные потребители используют общий PowerGrid, реальные HE/FE-квитанции и лимиты трансформаторов. Загрузка источника сама по себе не мешает виртуальной симуляции.
- Forge-билеты только для чанков трансформаторов и подтверждённых соседних точек подключения; дедупликация, лимит 64 на измерение (настраиваемый), освобождение при остановке/аварии/инвалидации.
- При неоднозначной частичной загрузке снимок и намерение включения сохраняются, вычисления приостанавливаются; после полной загрузки работает обычный планировщик. При отсутствии источника или недостатке полученной энергии авария сохраняется и требует ручного восстановления.
- Экономические часы продвигаются ровно на секунду за 20 игровых тиков, без компенсации серверных лагов или выключенного сервера.
- Добавлены автономные тесты учёта и тест NBT. Полная игровая проверка HBM/FE, чанков и многопользовательского режима необходима.

## 0.6.2.5-alpha — External Energy Integration

- Нативный HE-вход по API HBM Extended 3.0.3, подписка на энергосети HBM; необязательная интеграция, декларации ABI не включаются в JAR.
- FE-вход через CapabilityEnergy, приём от push-кабелей и извлечение из соседних extract-совместимых хранилищ; Ender IO/IE используют FE без специальных зависимостей.
- Общее окно запроса 20 тиков с учётом фактически принятых HE/FE, номинала каждого трансформатора и остатка запроса сети. Творческая мощность покрывает спрос первой. Симуляция приёма не создаёт энергию.
- Реальное подтверждение питания перед начислением результатов; начальный запрос/увеличение нагрузки может потребовать один цикл подтверждения, недопоставка запрошенного окна отключает всю сеть. Неиспользованные квитанции не переносятся, энергия не экспортируется.
- GUI отображает HE и FE отдельно и подтверждённую мощность, коэффициенты сохранены. Внешние сети исключены из виртуальной симуляции до 0.6.2.6.
- Добавлены тесты бухгалтерии энергии; проверка с реальными модами и выделенным сервером ещё не проводилась.

## 0.6.2.4-alpha — Creative Battery & Protection

- Исправлено открытие GUI творческой батареи; настройка мощности 1–100 000 000 Вт на блок, сохранение NBT, кнопка восстановления сети при аварии.
- Общий рубильник трансформаторов, состояния ON/OFF/TRIPPED на физической энергосети, не LAN. При дефиците отключаются источники и все потребители; серверы включаются вручную.
- Состояния записываются в dimension-local WorldSavedData; разделённые сети наследуют отключение, объединённые наследуют наиболее строгий статус. Сброс ранее известной частично выгруженной сети запрещён до загрузки.
- Начисление вычислительных результатов после проверки всех загруженных энергосетей. Перегрузка PSU остаётся локальной. События аварии в журнале.
- Виртуальные снимки используют бюджеты физических групп, авария маркирует всю соответствующую группу; старые снимки инвалидируются, сохранённые аварии остаются.
- Добавлены регрессионные тесты; внешняя HE/FE интеграция и полная поддержка частично загруженных сетей остаются следующими этапами. Игровая проверка необходима.

## 0.6.2.3-alpha — Hardware Power Consumption

- Удалены старые FE-рейтинги PSU; КПД 80/80/90/90/92/94% (предварительно).
- Нагрузка распределяется пропорционально выходным номиналам PSU; точный расчёт суммарного входа, округление вверх один раз. Номиналы PSU суммируются, перегрузка проверяется по выходу.
- Оба планировщика и автономное питание стоек используют входные ватты. CPU/GPU сохраняют 10–100% линейный расчёт, прочие компоненты — постоянный.
- Предварительные постоянные номиналы: DataOS 30 Вт, сетевые терминалы 20/50/100 Вт, радио 150 Вт, спутник 500 Вт, вышка 1500 Вт, коммутаторы 10–150 Вт.
- Подсказки PSU, коммутаторов, сетевого оборудования и серверные карточки обновлены. Состояния перегрузки PSU и отсутствия/нехватки внешнего питания различаются. Отключённые серверы показывают нулевой вход.
- Старые виртуальные снимки до учёта КПД инвалидируются; сохранённые аварии остаются. Тесты расчётов добавлены; игровые проверки необходимы.

## 0.6.2.2-alpha — Transformers

- Три новых блока T1/T2/T3, 5/25/100 кВт по умолчанию; лимиты в конфигурации.
- 3D-модели с радиаторными рёбрами, изоляторами, разъёмами, индикатором и рубильником; отдельные текстуры и объёмные иконки.
- Светлый GUI с номинальной и фактической мощностью, внешним входом и состоянием рубильника. Локальный рубильник сохраняется в NBT; общая защита сети в 0.6.2.4.
- Трансформаторы входят в физическую энергосеть, но номинал не считается доступной энергией. Без внешнего адаптера фактическая выдача 0 Вт.
- Основа HE/FE: настраиваемые мДж на внешнюю единицу, консервативное округление и расчёт оплаченной мощности; реальные адаптеры в 0.6.2.5. Начальные коэффициенты 50 мДж/ед. — условные, не подтверждённый баланс HBM/FE.
- Автономные тесты и проверки ресурсов добавлены; игровые проверки моделей, GUI и NBT необходимы. Новые блоки пока доступны только в творческом меню.

## 0.6.2.1-alpha — Power Engine

- Независимые физические энергосети; общий бюджет мощности в ваттах, точный внутренний учёт в ватт-тиках (1/20 Дж).
- Суммирование творческих источников без двойного учёта; универсальные кабели и реле; питание всех модулей стойки автоматически.
- Планировщик, терминалы и коммутаторы используют общий бюджет; FE-буферы и прямые FE-capabilities оборудования удалены.
- Старые снимки виртуального питания в FE инвалидируются, новые снимки только для подтверждённых эксклюзивных творческих сетей. Состояния аварий серверов сохраняются.
- Числовые номиналы сетевых устройств и батареи временно трактуются как Вт; Старый коэффициент FE PSU не используется в ядре и скрыт в подсказке; КПД PSU будет переработан в 0.6.2.3. Индивидуальное отключение при дефиците пока сохраняется, общая защита — 0.6.2.4.
- Автономные тесты ядра добавлены в скрипты и Gradle; игровая проверка требуется.

## 0.6.1.16-alpha — DataOS Network Tab Removal

- Удалена вкладка «Сеть» из DataOS; оставшиеся семь вкладок равномерно распределены по панели.
- Подробный сетевой мониторинг остаётся в сетевом терминале, сводные показатели ресурсов сохранены.
- Сервер отклоняет запросы удалённой вкладки; внутренние ID остальных вкладок сохранены.

## 0.6.1.15-alpha — Animated Glass Rack Doors

- Стеклянные шкафы 4U и 9U получили единую дверцу с ручкой, плавным поворотом на 90° за 10 тиков и звуком открытия/закрытия.
- ПКМ по закрытому фасаду открывает шкаф, ПКМ по открытой двери закрывает его (с серверной проверкой луча и расстояния).
- Установка, снятие и локальные интерфейсы модулей заблокированы до полного открытия; удалённое управление DataOS не меняется.
- Состояние двери сохраняется и синхронизируется. При объединении и разделении стойки дверь сбрасывается в закрытое положение.
- Открытая дверь визуальная, без дополнительной коллизии движения игрока. Обычные стойки и модели предметов не изменены.

## 0.6.1.14-alpha — LAN Pool Membership Bugfix

- Пулы, сводка ресурсов, список серверов и редактор задач используют только серверы с физическим LAN-подключением к коммутатору.
- Отключённые серверы не участвуют в вычислениях, но сохраняют UUID, назначение пула и существующие резервы; после подключения возвращаются автоматически.
- Пул без подключённых серверов исчезает из списка. Питание сервера не зависит от наличия LAN-кабеля.

## 0.6.1.13-alpha — Terminal Power Screen Bounds

- Экран «Нет питания» ограничен стандартными размерами окна DataOS, сетевой карты и списочного меню uplink, с рамкой и видимым фоном Minecraft.
- Размер окна пересчитывается независимо от состояния питания; блокировка управления и восстановление работы не изменены.

## 0.6.1.12-alpha — Hardware Tooltip & Icon Polish

- Подсказка материнских плат со встроенной сетевой картой показывает её номинальную скорость (1000 Мбит/с); источник характеристик общий с ServerSpec.
- Все 10 иконок коммутаторов уменьшены на 20% только в GUI; модели в стойках и текстуры не изменены.
- Добавлены регрессионные проверки встроенных NIC и масштаба иконок.

## 0.6.1.11-alpha — Network Map & Overview UI

- Компактные карточки и линии в экранных координатах при масштабе ниже 75%; сохранены выбор, перетаскивание и подсказки.
- Верхний блок обзора DataOS — статистика серверов, задач и ошибок без кнопок; задачи разделены на выполняющиеся, ожидающие и приостановленные.
- Добавлены автономные проверки геометрии мини-карточек и их соединений.

## 0.6.1.10-alpha — Antenna GUI Cleanup

- Убрано открытие интерфейсов радиоантенны, спутниковой тарелки и всех секций телекоммуникационной вышки.
- Серверный GUI-обработчик разрешает сетевые окна только сетевым терминалам; характеристики антенн доступны на сетевой карте.
- Питание, топология и пропускная способность антенн не изменены.

## 0.6.1.9-alpha — Terminal Bugfix

- Терминалы DataOS и Network показывают чёрный экран без питания; действия проверяются сервером.
- В подсказках сетевых терминалов указана номинальная ёмкость.
- Вкладка серверов DataOS отображает только серверы с подключением к коммутатору; физический учёт ресурсов не изменён.

## 0.6.1.8-alpha — Switch Catalogue
- 10 вариантов 1U-коммутаторов: 2P 100/500/1000/10000, 4P 200/1000/10000, 8P 1000/10000/50000 Мбит/с суммарно.
- Общие характеристики в SwitchLimits для стоек, GUI и сетевого графа. Старые ID switch_basic и switch_pro сохранены, номинал Pro изменён на 1000 Мбит/с.
- 2-портовая лицевая панель, объёмные патч-корды и LED; иконки и локализация всех моделей.
- 482 проверки каталога и маршрутизации, 139048 проверок геометрии, 27696 проверок ресурсов. Forge/игра не проверены. Новые модели доступны в творческом меню, рецепты пока не добавлены.

## 0.6.1.7-alpha — Network Integration & Finalization
- Единый глобальный WAN-движок для допуска задач, исполнения, редактора ресурсов и мониторинга; сохранение физических резервов и диагностика ограничений.
- Расчёт остаточной полосы до серверов, защита принятых резервов от новых запросов, события потери и восстановления маршрутов, подключения оборудования и uplink.
- Консервативная виртуальная симуляция полностью выгруженных подтверждённых независимых сетей; неподтверждённые маршруты не предоставляют ёмкость. LAN API без новых контрактов.
- Автономные проверки пройдены; Forge, игровой клиент, NBT round-trip и мультиплеер требуют проверки.

## 0.6.1.6-alpha — Interactive Network Editor
- Shared persisted card coordinates, snap and auto layout, map uplink editing, link properties and route diagnostics.
- Forge/game verification pending.

## 0.6.1.5-alpha — Network Terminal Interface
- Светлая карта: антенны, терминалы, коммутаторы, серверы, линии оптики/LAN, номиналы и расчётная загрузка, свойства и поиск.
- Масштабирование относительно курсора, перемещение камеры, вписывание карты, поиск устройства, прокрутка панелей. Координаты существующих карточек и камера сохраняются при получении снимка.
- Серверные снимки с атомарной сборкой по пакетам и ограничением области локальной сетью. Общая нагрузка разделяемой антенны не дублируется; дополнительная WAN-ёмкость на входе рассчитана по остаточному графу.
- Старый списочный редактор uplink доступен отдельно. Графическое редактирование, сохранение ручной раскладки и интеграция с запуском задач отложены.
- Автономные проверки пройдены; Forge и игра не проверены.

## 0.6.1.4-alpha — Network Bandwidth Engine
- Общий серверный расчёт WAN/LAN по UUID устройств и связей; отдельные лимиты антенн, терминалов, коммутаторов, NIC, портов и кабелей.
- Прогрессивное заполнение с равными долями по терминалам; дополнительный max-flow для справедливого распределения WAN при конкурирующих маршрутах.
- Приоритет уже принятых резервов перед незарезервированными запросами, без приоритетов задач. Результат содержит обслуженную полосу, недостачу, ограничения и маршруты.
- Кэширование графа и результата; недостоверные пути через выгруженные чанки не получают ёмкость. Временный GUI показывает расчёт по резервам.
- Контракты, вычислительные назначения, оплата и старый admission пока не изменены; интеграция — 0.6.1.7. LAN API готов, действующие задачи пока формируют WAN-запросы.
- Автономные проверки пройдены. Forge и игровая проверка не выполнены.

## 0.6.1.3-alpha — Logical Connections & LAN Cables
- LAN T1/T2/T3, номиналы 100/1000/100000 Мбит/с, цвет серый/синий/фиолетовый.
- UUID uplink, серверная проверка, сохранение при разрывах, возврат/модернизация кабелей.
- Типизированные патч-корды и NIC/номинал в GUI коммутатора. Временный списочный редактор терминала.
- Общий API логических связей; новый WAN и действительная загрузка uplink отложены до Stage 4/7.
- Автономные тесты пройдены; Forge/NBT/игровая интеграция не проверены.

## 0.6.1.2-alpha — Antennas & Network Terminals
- Redesigned radio and satellite models; three-block telecommunications tower with a single base controller.
- Three network terminal tiers and centralized nominal ratings / idle FE costs.
- Server-authoritative optical peer discovery and read-only equipment GUI.
- Stage 2 hardware available in creative; no new crafting recipes yet. Actual WAN allocation remains deferred.
- Core and asset tests passed; Forge compilation and in-game multiblock behavior not verified.

## 0.6.1.1-alpha — Physical Network Foundation
- Добавлен постоянный индекс LAN и оптических сегментов, обнаружение оборудования и автоматических FIBER/PATCH-связей, UUID сетевых устройств и коммутаторов.
- Индекс хранится в WorldSavedData отдельно по измерениям; выгрузка сохраняет записи и снимает верификацию. Обновление по изменениям блоков и чанков; структурный граф кэшируется.
- Два тестовых блока: оптоволокно и сетевой терминал T1 с информационным ПКМ; существующие модели и рецепты не изменены.
- Переходный старый WAN сохранён для задач, станции больше не соединяют LAN; новый WAN/логические uplink/редактор запланированы на следующие этапы.
- Автономные тесты: 9806 проверок новой топологии, 23788 проверок ресурсов. Forge, реальный NBT round-trip и игра не проверены.

## 0.5.4.3-alpha — Dashboard, Resources & Wallet
- Единая серверная модель физических ресурсов для Обзора, Ресурсов и карточек/таблицы серверов. Резервы не исчезают при потере питания; отдельно вычисляются свободные и недоступные ресурсы, общий предел WAN и коммутаторов.
- Обзор: инфраструктурные счётчики, переходы, последние пять событий, фильтр ERROR+CRITICAL, актуальные задачи.
- Информационный кошелёк: NCoin/KriptoCoin, валовой почасовой прогноз регулярных выплат, финансовые события и связанные задачи, переходы в Журнал. Без новых транзакций.
- Вкладки Сеть и Питание: базовые показания из общей модели; дальнейшая переработка в 0.6.x.
- Автономные тесты пройдены (42 128 новых проверок), синтаксис 56 Java-файлов и 19 675 проверок ресурсов пройдены. Forge и игровое тестирование не выполнены; общая предельная мощность энергосети недоступна в существующей модели. Следующий этап 0.6.0.

## 0.5.4.2-alpha — Event System & Log
- Структурированные серверные события, хранение в TaskData NBT, настраиваемый лимит 256, уровни и категории.
- Записи привязаны к UUID оборудования и контроллеров; при разделении сети история не копируется, при объединении применяется общий лимит. Неопределённая топология выгруженных чанков не выдаётся за подтверждённое разделение.
- События задач, резервов, сетевых подключений, питания, оборудования, пулов, выплат и штрафов; агрегация выплат по минутным интервалам симуляции, объединение повторяющихся предупреждений/ошибок.
- Вкладка «Журнал»: поиск, фильтры, сортировка, скроллинг, отдельная UUID-карточка, переход к доступному источнику; окно выдачи 32 записи.
- Автономные тесты и синтаксис Java пройдены. Реальный NBT round-trip и игровая интеграция требуют Forge. Подробности: docs/EVENT_SYSTEM.md.

## 0.5.4.1-alpha — DataOS Interface
- Общие визуальные компоненты DataOS и независимая модель фильтров, прокрутки и истории переходов.
- Серверная фильтрация/сортировка полного списка перед постраничной выдачей; поиск имени и ID, фильтры пула и питания.
- Карточка сервера по UUID независимо от видимой страницы, переименование и редактирование пула, переходы к задачам и пулу.
- Поиск и сортировка задач, выпадающие фильтры, подтверждения действий; ссылки к физическим серверам. Статистика ресурсов дополнена списком серверов и задач выбранного пула.
- При обновлении снимка состояние ввода и UI сохраняется; переходы к другим задачам не уничтожают незавершённый черновик. Вычислительная логика не изменена.
- Автономные тесты пройдены (666779 новых проверок модели UI), синтаксис Java проверен. Полная компиляция Forge и визуальная проверка в игре ещё не проведены.

## 0.5.3-alpha — Resource Manager (Stage 1 + 2)

- Именованные пулы и ручной редактор по моделям и физическим экземплярам, вертикальная прокрутка, виртуализированный список устройств.
- Фиксированные назначения по серверу/слоту/ядру/чипу/модели, отдельные GB и MB/s для дисков; общая проверка NIC, коммутатора и WAN.
- Предварительный Score и доход, проверка локальных вычислительных единиц и условий контракта; никаких приоритетов и фонового переназначения.
- Пауза освобождает вычисления, сеть и I/O, сохраняет дисковое пространство; при потере оборудования нет замены на свободные ресурсы. Сохранение физических резервов в NBT.
- Новые автономные проверки `FixedResourcesTest`; игровые ресурсы не изменены. Forge и игровой клиент не проверены.

## 0.5.3 Stage 1 — промежуточные исходники (версия 0.5.2-alpha)

- Именованные пулы, постоянные идентификаторы, выбор пула при принятии задачи.
- Обновлены Серверы, карточка сервера, физическая панель и сводка Ресурсов.
- Добавлен каталог компонентов и сохраняемая модель физических привязок.
- Старый редактор выключен до Stage 2; номер версии не изменён.

## 0.5.2-alpha — Task UI Fix

- Stable UUID/type selection; reset on tab/filter changes and expired/finished jobs.
- Context-aware disabled actions, server-side action and selection validation, revision-based click protection.
- Removed standalone Mining tab; mining remains in Tasks.
- Added roadmap and checklist to project root.

# 0.4.3-alpha — DataOS stage 1

- New scrollable Overview and Servers tabs.
- Network-local numeric IDs, group input, power toggle.
- CPU core reservations, per-type disk statistics, two-currency ledger.
- Other tabs deferred; not compiled.

# Changelog

## 0.4.4-alpha

- 74 component models, inventory sprites and recipes. Socket, DIMM and shared PCIe constraints on the assembly bench.
- Independent GPU chips, per-unit allocations, cached rates, timed payments and maintenance notices.
- Server-authoritative quick transfers including fully assembled chassis.

## 0.4.1-alpha — Light DataOS

- Light Minecraft/Windows XP-inspired DataOS, server and switch panels.
- Beveled buttons, blue title bar, readable text, selected tabs and light input fields.
- World models, assets and server-side computation unchanged.

## 0.4.0-alpha — Compute & DataOS

- Независимые задачи и планирование CPU/GPU/RAM/диска/сети; эксклюзивные GPU, ручные и автоматические назначения.
- Встроенная DataOS с вкладками, группы, имена, индивидуальные GUI серверов и схема коммутации.
- Три игровые валюты, динамические сложность/курсы, два кошелька, банк, обучение и инференс ИИ.
- Динамическая энергия, перегрузка PSU, ручное восстановление, ПКМ/Ctrl+ПКМ.
- Экспериментальная виртуальная симуляция полностью выгруженных изолированных сетей.
- Модели, текстуры, рецепты и 3D-патч-корды 0.3.2 неизменны. Полная Forge-компиляция не подтверждена.


## 0.3.2-alpha — 3D Patch Cords

- Реальная трёхмерная геометрия патч-кордов с отдельными штекерами и непрерывными угловатыми изгибами.
- Точное совмещение гнёзд и штекеров T1/T2, возврат кабеля в межсерверный зазор, сохранение зазора до стекла.
- Кэширование мешей, прежняя пакетная отрисовка; отдельные тесты геометрии.
- Остальные механики и модели не изменены. Полный Forge runtime ещё не проверен.

## 0.3.1-alpha — Visual Update

- Новые текстуры и геометрия стоек, кабелей, реле, радиоантенны и спутниковой станции.
- Двухблочный терминал с анимированным синим экраном, обе половины используют один контроллер.
- Патч-корды и индивидуальные индикаторы портов в TESR; пакетная отрисовка через атлас.
- Удалены совпадающие грани рамок и торцы соединённых кабелей. Исправлена проверка вставки второго коммутатора.
- Игровые интерфейсы и основной планировщик сохранены. Обратная совместимость не поддерживается.

## 0.3.0-alpha — Hardware & Infrastructure

- Стойки 4U/9U с объединением двух рамок, универсальным центральным юнитом и безопасным разделением.
- Отдельный клиентский рендерер оборудования 1U/2U/4U и коммутаторов; индикаторы питания и активности, полупрозрачное стекло, вынесенная ручка.
- Новый Data Cable (жгут) и Power Cable (бронированный); коллизия центральной части и ответвлений.
- Power Relay: нормально замкнут, Redstone разрывает питание.
- Radio Network Station и Satellite Network Station с разными моделями и характеристиками.
- Коммутаторы теперь предметы 1U, два тира, ручное назначение порта с расходованием патч-кабеля.
- Рабочий стол — единый способ сборки и разборки. Корпуса содержат NBT-инвентарь, готовность влияет на иконку.
- Материнские платы определяют RAM/SATA/NVMe; размеры корпуса ограничивают GPU и PSU. Добавлены PSU, NIC, HDD/SSD/NVMe, новые платы и RAM.
- Базовый центральный терминал: выбор серверов, питание, запуск/остановка майнинга, страницы, обновление списка, WAN/LAN/баланс.
- Удалены прежние банковские и AI-задачи из активного движка. Майнинг CPU + GPU.
- Исправлены имена методов, вызвавшие ошибки с stable_39 в журнале сборки 0.2.0.
- Не поддерживается перенос старых миров. Полный Forge runtime ещё требуется проверить.

## 0.4.2-alpha — Component inventory and PCIe
- 31 original 32×32 component sprites, four motherboard models (T1–T3 + dual-socket T4), and all requested component tier counts. World block assets and block inventory models unchanged.
- Shared PCIe slots (1/2/4 by chassis, limited by motherboard): GPU, NIC or PCIe NVMe adapter. Advanced T3 and dual T4 have 1 Gbit/s onboard NIC. A single server patch lead uses the fastest NIC, without link aggregation. Second CPU optional on dual board; its compute and power are summed when installed. Values and recipes provisional.
- New components are registered, craftable, localized in EN/RU. Scheduler reserves physical GPU slot indices, never NIC or SSD slots; storage includes PCIe NVMe.
- Java core regression and asset validation passed; full Forge build and in-game GUI testing not performed (no Forge dependency cache/JDK 8). New world recommended as per alpha policy.
