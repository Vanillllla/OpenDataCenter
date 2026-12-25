<div align="center">

# OpenDataCenter

**Build and operate your own data center in Minecraft**

Minecraft 1.12.2 · Forge 14.23.5.2860 · **0.8.6.6**

[English](#english) · [Русский](#русский) · [Roadmap](#roadmap) · [Дорожная карта](#дорожная-карта) · [Changelog](CHANGELOG.md)

<img src="patch-preview.png" alt="OpenDataCenter server racks with physical patch cables" width="680">

</div>

## English

**OpenDataCenter** is a technology mod that brings data center infrastructure and computer hardware simulation into Minecraft. Assemble servers from individual components, build physical networks, supply electricity, manage cooling, allocate computing resources and earn in-game currency by completing jobs and contracts.

### Features

| System | What's available |
| --- | --- |
| **Server hardware** | Modular 4U and 9U racks, nine server chassis, CPUs, GPUs, RAM, storage, motherboards, power supplies and network cards. Assemble and upgrade servers at a dedicated workbench. |
| **Physical infrastructure** | Industrial equipment, animated glass rack doors, visible patch cords and power leads, tiered devices and emissive status indicators and displays. |
| **DataOS** | Centralized server and pool management, per-device resource allocation, task management, resource monitoring, event log, power and cooling statistics, and wallet overview. |
| **Networking** | Physical LAN and fiber networks, ten switch models, radio antennas, satellite dishes, telecom towers and three network terminal tiers. Interactive topology maps, configurable logical connections and bandwidth allocation. |
| **Power** | Independent electrical grids, power cables and relays, three transformer tiers, PSU efficiency, consumption monitoring and grid-wide protection. HE (HBM Extended) and Forge Energy input adapters. |
| **Hardware repair** | Inspect layers, probe individual parts, solder, heat, clean contacts and undo fasteners. Upgrade memory, storage, networking and cooling, then check boot on the built-in 4U stand. [Repair guide](docs/HARDWARE_REPAIR.md#english-quick-start) |
| **ODigiKey** | Find spares by hardware model or by the ID shown on the repair bench. Buy tools and parts from shared stock and sell working spares for NCoin. |
| **Hardware reliability** | Independent natural wear during physical and virtual operation, configurable component lifetimes, redundancy and an addon API. [Hardware reliability](docs/HARDWARE_RELIABILITY.md) |
| **Cooling** | Case fans, CPU coolers, CPU/GPU waterblocks, liquid pipes, rack manifolds and industrial chillers. Component temperature simulation, overheating protection and hardware damage. |
| **Computing** | Continuous workloads, mining, contracts and recurring services. Physical CPU, GPU, RAM, storage and bandwidth reservations, with in-game rewards. |
| **Persistent simulation** | Supported unloaded data centers can continue simulated operation using verified resource, network, power and thermal snapshots while the world is running. Unverified or ambiguous infrastructure does not receive free resources. |

All computing and financial activity is an in-game simulation. No real cryptocurrency mining or external computing workloads are performed.

### Gameplay

Read the introductory book (automatically supplied once per player by default), craft the laptop and claim the free Starter Data Center Kit in its welcome screen. Build and power your first server, then accept a free T1 contract from DataOS. The survival economy includes 18 ready-built configurations, dynamic contracts and three difficulty presets. [Gameplay balance](docs/GAMEPLAY_BALANCE.md) · [Analysis](docs/BALANCE_ANALYSIS.md)

1. Assemble servers from compatible hardware at the workbench and mount them in racks.
2. Connect the servers to rack switches, build the LAN and connect a network terminal to an internet source using fiber.
3. Supply power through transformers and install suitable cooling.
4. Use DataOS to organize compute pools, allocate hardware, accept jobs and monitor the infrastructure.
5. Earn in-game currency and expand your data center.

### Gallery

<div align="center">
<img src="docs/art/rack-equipment-0.6.4.png" alt="Server chassis and switches: inventory and installed rack models" width="850">
<br>
<sub>Server chassis and rack-mounted network equipment</sub>
<br><br>
<img src="docs/art/component-catalog-0.6.4.1.png" alt="Computer hardware component catalogue" width="850">
<br>
<sub>Hardware component catalogue</sub>
<br>
</div>

### Installation and build

- **Minecraft:** 1.12.2
- **Forge:** 14.23.5.2860
- **Build requirements:** JDK 8
- **Target environments:** singleplayer and dedicated servers; Cleanroom Loader compatibility is a development target.

Run the appropriate command from the repository root:

| Platform | Command |
| --- | --- |
| Windows | `.\build.bat` |
| Linux / macOS | `bash build.sh` |

After a successful build, place the JAR from `build/libs/` into the profile's `mods/` folder. Build status and available CI artifacts: [GitHub Actions](https://github.com/Vanillllla/OpenDataCenter/actions).

The standalone [Balance Editor](https://github.com/Vanillllla/OpenDataCenter/tree/balance-editor) is maintained and packaged separately from the mod. Open a repository, server configuration or mod JAR to work with balance profiles. In singleplayer, choose a profile through **Esc → Mods → OpenDataCenter → Config** and reopen the world to apply it. [Profile settings](docs/BALANCE_PROFILES.md). [Economy administration commands](docs/ECONOMY_COMMANDS.md).

> **Alpha notice:** Back up existing worlds before updating. Some multiblock equipment from older versions must be placed and connected again. In-game and external-mod integration tests remain ongoing. Survival progression and the full economy are not yet finalized.

The OMazon laptop app lets modpack authors sell vanilla and modded items for NCoin using a server-side JSON catalog. In JEI or HEI, open the recipes for a sold item with **R** and select **Store purchase** to see the laptop and shop. NEI setups use the JEI recipe viewer. [Marketplace configuration guide](docs/OMAZON_MARKETPLACE.md)

### Roadmap

| Version | Milestone | Status |
| --- | --- | --- |
| 0.5.x | DataOS, compute pools, tasks, event log and wallet overview | Implemented in source |
| 0.6.1.x | Networking, WAN/LAN, bandwidth allocation and topology editor | Implemented in source |
| 0.6.2.x | Power infrastructure, transformers, energy monitoring and protection | Implemented in source |
| 0.6.3.x | Thermal simulation, air/liquid cooling and overheating protection | Implemented in source |
| 0.6.4.x | Models, textures, interfaces, visual polish and bug fixes | Completed (owner-confirmed) |
| **0.7.1.x** | Economy core, persistent accounts and task payments | **Integrated in source; game checks pending** |
| **0.7.2.x** | Portable laptop and ODNS Market | **ODNS catalogue and purchases implemented; game checks pending** |
| **0.7.3.x** | Wallets and physical Crypto Key | **USB ports and both wallet withdrawals implemented; game checks pending** |
| **0.7.4.x** | Cryptocurrency exchange | **Open by Biit implemented; game checks pending** |
| 0.7.6.1–0.7.6.11 | JSON balance, difficulty profiles, pool task failover, ODNS promotions, prebuilt servers, custom configurator and shopping cart | Implemented in source |
| 0.8.1 | HBM and Forge Energy integrations | Implemented |
| 0.8.2 | Built-in in-game mod guide | Full player manual and introductory book implemented in source; in-game checks pending |
| 0.8.4.x | Hardware Reliability & Infrastructure Expansion | Natural wear implemented in 0.8.4.1-alpha |
| 0.8.3.x | OMazon Marketplace | Implemented |
| 0.8.6.6 | Power grid and parcel delivery fixes | Prevent server crashes when loaded blocks change during indicator updates or parcel drops |
| 0.8.6.4 | Interactive Hardware Repair Overhaul | Layered devices, saved per-part readings, tool gestures and separate Hardware and Spare Parts tabs |
| 0.8.6.3 | Component Market | ODigiKey with 99 spares, six tools, a shared inventory and spare buyback |
| 0.8.6.2 | Hardware Engineering & Salvage | 92 factory layouts, 102 spare variants and a passive test stand |
| 0.8.6.1 | Hardware Repair & Diagnostics | Interactive diagnostics and five repair operations |
| 0.9.x | Stability, performance, multiplayer testing and release preparation | Planned |
| 1.0.0 | Full release | Planned |

Right-click a placed laptop or Shift + right-click in the air while holding one. All three stores use your personal NCoin account.

- [ODNS](docs/ODNS_MARKETPLACE.md) sells hardware, ready-built servers and the repair bench.
- [ODigiKey](docs/HARDWARE_REPAIR.md#english-quick-start) sells tool modules and compatible spares. To recover some of the cost of a device, remove working parts to the tray and move them into your inventory for sale.
- [OMazon](docs/OMAZON_MARKETPLACE.md) reads custom vanilla and modded offers from `config/odc/omazon/catalog/` on the server.

Open [ODC Manual](docs/ODC_MANUAL.md) on the laptop for repair steps, a GPU upgrade example and a buying and selling guide.

[Full roadmap (Russian)](OpenDataCenter-ROADMAP-FULL.md) · [Development checklist (Russian)](OpenDataCenter-ROADMAP-CHECKLIST.md) · [Changelog](CHANGELOG.md)

---

## Русский

**OpenDataCenter** — технологический мод, добавляющий в Minecraft симуляцию компьютерного оборудования и инфраструктуры дата-центров. Собирайте серверы из отдельных комплектующих, стройте физические сети, обеспечивайте питание и охлаждение, распределяйте вычислительные ресурсы и зарабатывайте игровую валюту на задачах и контрактах.

### Возможности

| Система | Что доступно |
| --- | --- |
| **Серверное оборудование** | Модульные стойки 4U и 9U, девять серверных корпусов, процессоры, видеокарты, оперативная память, накопители, материнские платы, блоки питания и сетевые карты. Сборка и модернизация на специальном верстаке. |
| **Физическая инфраструктура** | Промышленные модели оборудования, анимированные стеклянные дверцы, объёмные патч-корды и силовые провода, устройства разных тиров, самосветящиеся индикаторы и экраны. |
| **DataOS** | Управление серверами и пулами, распределение ресурсов отдельных устройств, задачи, мониторинг ресурсов, журнал событий, статистика питания и охлаждения, обзор кошелька. |
| **Сети** | Физические LAN и оптоволоконные сети, десять моделей коммутаторов, радиоантенны, спутниковые тарелки, телекоммуникационные вышки и три тира сетевых терминалов. Интерактивная карта, логические подключения и распределение пропускной способности. |
| **Электропитание** | Независимые энергосети, силовые кабели и реле, три тира трансформаторов, КПД блоков питания, мониторинг потребления и общая аварийная защита. Приём HE (HBM Extended) и Forge Energy. |
| **Ремонт оборудования** | Послойный осмотр, мультиметр, пайка, прогрев, очистка и работа с крепежом. Разбор, ремонт вслепую, модернизация и проверка запуска на стенде 4U. [Руководство](docs/HARDWARE_REPAIR.md) |
| **ODigiKey** | Поиск запчастей по модели оборудования или коду с ремонтного стола. Покупка деталей и инструментов с общего склада, продажа исправных запчастей за NCoin. |
| **Надёжность оборудования** | Естественный износ в физических и виртуальных дата-центрах, настраиваемый ресурс деталей, резервирование и API для аддонов. [Руководство](docs/HARDWARE_RELIABILITY_RU.md) |
| **Охлаждение** | Корпусные вентиляторы, кулеры CPU, водоблоки CPU/GPU, жидкостные трубы, коллекторы и промышленные чиллеры. Симуляция температур компонентов, защита от перегрева и повреждения оборудования. |
| **Вычисления** | Постоянные задачи, майнинг, контракты и периодические услуги. Физическое резервирование CPU, GPU, RAM, накопителей и пропускной способности с игровыми выплатами. |
| **Виртуальная симуляция** | Поддерживаемые выгруженные дата-центры могут продолжать работу в запущенном мире по подтверждённым снимкам ресурсов, сети, питания и температур. Неподтверждённая инфраструктура не получает бесплатные ресурсы. |

Все вычислительные и финансовые операции являются игровой симуляцией. Реального майнинга криптовалют или внешних вычислительных задач нет.

### Игровой процесс

Прочитайте вводную книгу (по умолчанию выдаётся один раз на игрока), соберите ноутбук и заберите бесплатный стартовый комплект в его окне приветствия. Соберите сервер из деталей, подведите питание и примите бесплатный контракт T1 в DataOS. В режиме выживания доступны 18 готовых конфигураций, динамический рынок контрактов и три профиля сложности. [Баланс выживания](docs/GAMEPLAY_BALANCE.md) · [Расчёт](docs/BALANCE_ANALYSIS.md)

1. Соберите серверы из совместимых комплектующих и установите их в стойки.
2. Подключите серверы к коммутаторам, постройте LAN и соедините сетевой терминал с источником интернета через оптоволокно.
3. Подайте электричество через трансформаторы и установите подходящее охлаждение.
4. Создайте вычислительные пулы в DataOS, распределите ресурсы, примите задачи и следите за инфраструктурой.
5. Зарабатывайте игровую валюту и расширяйте дата-центр.

### Галерея

[Модели серверов и коммутаторов](docs/art/rack-equipment-0.6.4.png) · [Каталог комплектующих](docs/art/component-catalog-0.6.4.1.png) · [Ассеты охлаждения](docs/art/cooling-before-after-0.6.4.1.png)

### Установка и сборка

- **Minecraft:** 1.12.2
- **Forge:** 14.23.5.2860
- **Для сборки:** JDK 8
- **Целевые платформы:** одиночная игра и выделенные серверы; совместимость с Cleanroom Loader является целью разработки.

Выполните команду из корня репозитория:

| Система | Команда |
| --- | --- |
| Windows | `.\build.bat` |
| Linux / macOS | `bash build.sh` |

После успешной сборки поместите JAR из `build/libs/` в папку `mods/` игрового профиля. Статус сборок и доступные артефакты: [GitHub Actions](https://github.com/Vanillllla/OpenDataCenter/actions).

Отдельная программа [Balance Editor](https://github.com/Vanillllla/OpenDataCenter/tree/balance-editor) разрабатывается и собирается независимо от мода. Для работы с профилями можно открыть репозиторий, настройки сервера или JAR мода. В одиночной игре выберите профиль через **Esc → Mods → OpenDataCenter → Config** и заново откройте мир. [Настройка профилей](docs/BALANCE_PROFILES.md). [Команды экономики](docs/ECONOMY_COMMANDS.md).

> **Альфа-версия.** Перед обновлением сохраните резервную копию мира. Старые балансы импортируются по правилам миграции. [Миграция](docs/ECONOMY_INTEGRATION_0712.md) · [Общие счета LAN](docs/SHARED_LAN_ACCOUNTS.md)

Через приложение OMazon автор сборки может продавать ванильные и модовые предметы за NCoin. Каталог настраивается на сервере через JSON. В JEI или HEI нажмите **R** над товаром и выберите **«Покупка в магазине»**, чтобы увидеть ноутбук и название магазина. В сборках с NEI подсказка доступна через просмотрщик JEI. [Руководство по настройке магазина](docs/OMAZON_MARKETPLACE_RU.md)

### Дорожная карта

| Версия | Этап | Статус |
| --- | --- | --- |
| 0.5.x | DataOS, вычислительные пулы, задачи, журнал и обзор кошелька | Реализовано в исходниках |
| 0.6.1.x | Сетевая инфраструктура, WAN/LAN, распределение полосы и редактор топологии | Реализовано в исходниках |
| 0.6.2.x | Электропитание, трансформаторы, мониторинг и защита энергосетей | Реализовано в исходниках |
| 0.6.3.x | Температурная симуляция, воздушное и жидкостное охлаждение, защита от перегрева | Реализовано в исходниках |
| 0.6.4.x | Модели, текстуры, интерфейсы, доработка визуала и исправление багов | Завершено (подтверждено владельцем) |
| **0.7.1.x** | Экономическое ядро, постоянные счета и начисления | **Интеграция в исходниках; игровые проверки впереди** |
| **0.7.2.x** | Ноутбук и ODNS Market | **Каталог и покупки реализованы; игровые проверки впереди** |
| **0.7.3.x** | Кошельки и физический Crypto Key | **Разъёмы и вывод обеих валют реализованы; игровые проверки впереди** |
| **0.7.4.x** | Криптовалютная биржа | **Open by Biit реализована; игровые проверки впереди** |
| 0.7.6.1–0.7.6.11 | JSON-баланс, профили сложности, восстановление задач, акции, готовые серверы, конфигуратор и корзина ODNS | Реализовано в исходниках |
| 0.8.1 | Интеграции HBM и Forge Energy | Реализовано |
| 0.8.2 | Встроенный игровой гайд по моду | Вводная книга и полное игровое руководство в исходниках; проверка в игре впереди |
| 0.8.4.x | Hardware Reliability & Infrastructure Expansion | Естественный износ реализован в 0.8.4.1-alpha |
| 0.8.3.x | OMazon Marketplace | Реализовано |
| 0.8.6.6 | Исправления электросети и доставки | Устранены вылеты сервера при обновлении индикаторов питания и выпадении посылок |
| 0.8.6.4 | Интерактивный ремонт | Слои оборудования, сохранение измерений по позициям, работа с инструментами и отдельные вкладки комплектующих и запчастей |
| 0.8.6.3 | Component Market | В ODigiKey доступны 99 запчастей, шесть инструментов, общий склад и выкуп исправных деталей |
| 0.8.6.2 | Разбор и модернизация | 92 заводские схемы, 102 варианта запчастей и автономный стенд |
| 0.8.6.1 | Ремонт и диагностика | Интерактивная диагностика и пять ремонтных операций |
| 0.9.x | Стабилизация, производительность, мультиплеер и подготовка релиза | Запланировано |
| 1.0.0 | Полноценный релиз | Запланировано |

Установленный ноутбук открывается правой кнопкой, переносной — Shift + правой кнопкой в воздухе. Все три магазина используют личный счёт NCoin.

- В [ODNS](docs/ODNS_MARKETPLACE.md) продаются оборудование, готовые серверы и ремонтный стол.
- В [ODigiKey](docs/HARDWARE_REPAIR.md#odigikey) можно купить инструментальные модули и совместимые запчасти. Чтобы вернуть часть стоимости устройства, снимите исправные детали в лоток и перенесите их в инвентарь для продажи.
- [OMazon](docs/OMAZON_MARKETPLACE_RU.md) загружает ванильные и модовые товары из серверной папки `config/odc/omazon/catalog/`.

В [ODC Manual](docs/ODC_MANUAL.md) на ноутбуке описаны этапы ремонта, пример модернизации видеокарты, покупка и продажа запчастей.

[Полная дорожная карта](OpenDataCenter-ROADMAP-FULL.md) · [Чек-лист разработки](OpenDataCenter-ROADMAP-CHECKLIST.md) · [Журнал изменений](CHANGELOG.md)

[Crypto Key: server architecture / серверная архитектура](docs/CRYPTO_KEY.md)

[Crypto wallet integration / интеграция криптокошельков](docs/CRYPTO_WALLET_INTEGRATION.md)

[Open by Biit — Exchange Engine](docs/EXCHANGE_ENGINE.md)

[Open by Biit application / приложение биржи](docs/OPEN_BY_BIIT.md)

Graphics settings / Настройки графики: [Graphics profiles and LOD](docs/GRAPHICS_SETTINGS.md).

Transformer energy buffer / Энергетический буфер трансформаторов: [15-second reserve](docs/TRANSFORMER_BUFFER.md).

Persistent simulation transitions / Стабилизация фоновой симуляции: [technical notes](docs/PERSISTENT_TRANSITIONS.md).
