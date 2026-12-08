<div align="center">

# OpenDataCenter

**Build and operate your own data center in Minecraft**

Minecraft 1.12.2 · Forge 14.23.5.2860 · **0.8.3.3-alpha**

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

The OMazon laptop app lets modpack authors sell vanilla and modded items for NCoin using a server-side JSON catalog. [Marketplace configuration guide](docs/OMAZON_MARKETPLACE.md)

### Roadmap

<div align="center">
<img src="docs/art/roadmap-en.webp" alt="OpenDataCenter development roadmap" width="100%">
</div>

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
| **0.7.5.x** | Bugfixes & Economy Improvements | **In progress: physical Crypto Key interaction and power stability** |
| 0.7.6.1–0.7.6.11 | JSON balance, difficulty profiles, pool task failover, ODNS promotions, prebuilt servers, custom configurator and shopping cart | Implemented in source |
| **0.7.6.x** | Survival progression, balance tuning, previous-stage fixes and agreed improvements | **In progress** |
| 0.8.1 | Energy integrations (HBM, Forge Energy and other energy mods) | Planned |
| 0.8.2 | Built-in in-game mod guide | Full player manual and introductory book implemented in source; in-game checks pending |
| 0.8.3 | Equipment sounds, mechanical interactions, UI audio and spatial ambience | Planned |
| 0.9.x | Stability, performance, multiplayer testing and release preparation | Planned |
| 1.0.0 | Full release | Planned |

The project owner has confirmed in-game checks for completed milestones. The scheduler and DataOS now use the durable financial ledger. Legacy balances are imported only when their owners can be determined; back up your world before upgrading. Audio is planned for 0.8.3, after energy integrations and the in-game guide. [Economy integration and migration](docs/ECONOMY_INTEGRATION_0712.md). Data centers are shared physical LANs, not player-owned equipment. Anyone who can access a live terminal can manage its account until terminal access controls are implemented. [Shared LAN accounts](docs/SHARED_LAN_ACCOUNTS.md). The laptop recipe uses three glass panes, two iron blocks, one diamond and three stone buttons. The introductory book can be crafted from a vanilla book; other survival equipment is sold through ODNS Market. [Starter guide](docs/STARTER_GUIDE.md). The laptop also includes the offline [ODC Manual](docs/ODC_MANUAL.md). The craftable, placeable laptop (right-click to use; Shift+right-click in air for portable use) provides a portable desktop and ODNS Market with a catalogue, filters and personal NCoin purchases; DataOS and NetOS laptop icons are inactive; Open by Biit is available on a placed laptop with an authenticated Crypto Key. [Laptop architecture](docs/LAPTOP_SHELL_0721.md). [ODNS configuration and recovery](docs/ODNS_MARKETPLACE.md).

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

> **Альфа-версия:** перед обновлением создавайте резервную копию мира. Некоторые многоблочные устройства из старых версий необходимо переустановить и переподключить. Игровые проверки и тестирование интеграций продолжаются. Финансовое ядро интегрировано; маркет и баланс выживания ещё не завершены. Рецепт ноутбука на обычном верстаке: 3 стеклянные панели, 2 железных блока, 1 алмаз и 3 каменные кнопки. Вводная книга также создаётся из обычной книги; остальное оборудование для выживания приобретается в ODNS Market. [Стартовая книга](docs/STARTER_GUIDE.md). На ноутбуке доступна автономная [руководство ODC Manual](docs/ODC_MANUAL.md). [Миграция и технические ограничения](docs/ECONOMY_INTEGRATION_0712.md). Дата-центр определяется физической LAN, а не игроком, установившим оборудование. До реализации защиты терминала доступ к общему счёту открыт всем, кто может пользоваться терминалом. [Общие счета LAN](docs/SHARED_LAN_ACCOUNTS.md).

Через приложение OMazon автор сборки может продавать ванильные и модовые предметы за NCoin. Каталог настраивается на сервере через JSON. [Руководство по настройке магазина](docs/OMAZON_MARKETPLACE_RU.md)

### Дорожная карта

<div align="center">
<img src="docs/art/roadmap-ru.webp" alt="Дорожная карта развития OpenDataCenter" width="100%">
</div>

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
| **0.7.5.x** | Исправление ошибок и доработка экономики | **В работе: физическое подключение Crypto Key и стабильность питания** |
| 0.7.6.1–0.7.6.11 | JSON-баланс, профили сложности, восстановление задач, акции, готовые серверы, конфигуратор и корзина ODNS | Реализовано в исходниках |
| **0.7.6.x** | Прогрессия выживания, балансировка, исправления прежних этапов и согласованные доработки | **В работе** |
| 0.8.1 | Энергетические интеграции (HBM, Forge Energy и другие энергетические моды) | Запланировано |
| 0.8.2 | Встроенный игровой гайд по моду | Вводная книга и полное игровое руководство в исходниках; проверка в игре впереди |
| 0.8.3 | Звуки оборудования, механических взаимодействий, интерфейсов и пространственная аудиоатмосфера | Запланировано |
| 0.9.x | Стабилизация, производительность, мультиплеер и подготовка релиза | Запланировано |
| 1.0.0 | Полноценный релиз | Запланировано |

Игровые проверки завершённых этапов подтверждены владельцем проекта. Экономическое ядро реализовано в исходниках; игровые начисления пока используют прежние балансы до этапа интеграции. Звуковое оформление — в 0.8.3, после энергетических интеграций и встроенного гайда. [Техническая документация ядра](docs/ECONOMY_CORE_0711.md).

[Полная дорожная карта](OpenDataCenter-ROADMAP-FULL.md) · [Чек-лист разработки](OpenDataCenter-ROADMAP-CHECKLIST.md) · [Журнал изменений](CHANGELOG.md)

[Crypto Key: server architecture / серверная архитектура](docs/CRYPTO_KEY.md)

[Crypto wallet integration / интеграция криптокошельков](docs/CRYPTO_WALLET_INTEGRATION.md)

[Open by Biit — Exchange Engine](docs/EXCHANGE_ENGINE.md)

[Open by Biit application / приложение биржи](docs/OPEN_BY_BIIT.md)

Graphics settings / Настройки графики: [Graphics profiles and LOD](docs/GRAPHICS_SETTINGS.md).

Transformer energy buffer / Энергетический буфер трансформаторов: [15-second reserve](docs/TRANSFORMER_BUFFER.md).

Persistent simulation transitions / Стабилизация фоновой симуляции: [technical notes](docs/PERSISTENT_TRANSITIONS.md).
