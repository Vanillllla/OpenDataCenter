<div align="center">

# OpenDataCenter

**Build and operate your own data center in Minecraft**

Minecraft 1.12.2 · Forge 14.23.5.2860 · **0.6.4.16-alpha**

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
<br><br>
<img src="docs/art/cooling-before-after-0.6.4.1.png" alt="Cooling component icons and artwork comparison" width="850">
<br>
<sub>Cooling hardware and pixel-art assets</sub>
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

> **Alpha notice:** Back up existing worlds before updating. Some multiblock equipment from older versions must be placed and connected again. In-game and external-mod integration tests remain ongoing. Survival progression and the full economy are not yet finalized.

### Roadmap

| Version | Milestone | Status |
| --- | --- | --- |
| 0.5.x | DataOS, compute pools, tasks, event log and wallet overview | Implemented in source |
| 0.6.1.x | Networking, WAN/LAN, bandwidth allocation and topology editor | Implemented in source |
| 0.6.2.x | Power infrastructure, transformers, energy monitoring and protection | Implemented in source |
| 0.6.3.x | Thermal simulation, air/liquid cooling and overheating protection | Implemented in source |
| **0.6.4.x** | Models, textures, interfaces, visual polish and bug fixes | **In development** |
| 0.6.5.x | Equipment sounds, mechanical interactions, UI audio and spatial ambience | Next major milestone |
| 0.7.x | Economy, banking, organizations, marketplace, exchange and survival balancing | Planned |
| 0.8.x | Public API, configuration and external-mod integrations | Planned |
| 0.9.x | Stability, performance, multiplayer testing and release preparation | Planned |
| 1.0.0 | Full release | Planned |

In-game validation of implemented systems is ongoing. Future version numbers may change; development of the sound milestone will begin after the current visual and stabilization work.

[Full roadmap (Russian)](OpenDataCenter-ROADMAP-FULL.md) · [Development checklist (Russian)](OpenDataCenter-ROADMAP-CHECKLIST.md) · [Changelog](CHANGELOG.md)

### Project structure

| Path | Purpose |
| --- | --- |
| `src/main/java/odc/` | Java implementation of hardware, simulation, networking, power, cooling and interfaces |
| `src/main/resources/assets/odc/` | Models, textures, block states, recipes and translations |
| `src/test/java/odc/` | Automated regression tests |
| `tools/` | Asset generation, validation and standalone test scripts |
| `docs/` | Architecture, implementation notes, artwork and manual test scenarios |

[Architecture](docs/ARCHITECTURE.md) · [Cooling](docs/COOLING_IMPLEMENTATION.md) · [WAN integration](docs/NETWORK_INTEGRATION_0617.md) · [Switch catalogue](docs/SWITCH_CATALOGUE_0618.md)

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

> **Альфа-версия:** перед обновлением создавайте резервную копию мира. Некоторые многоблочные устройства из старых версий необходимо переустановить и переподключить. Игровые проверки и тестирование интеграций продолжаются. Полноценная экономика и баланс выживания ещё не завершены.

### Дорожная карта

| Версия | Этап | Статус |
| --- | --- | --- |
| 0.5.x | DataOS, вычислительные пулы, задачи, журнал и обзор кошелька | Реализовано в исходниках |
| 0.6.1.x | Сетевая инфраструктура, WAN/LAN, распределение полосы и редактор топологии | Реализовано в исходниках |
| 0.6.2.x | Электропитание, трансформаторы, мониторинг и защита энергосетей | Реализовано в исходниках |
| 0.6.3.x | Температурная симуляция, воздушное и жидкостное охлаждение, защита от перегрева | Реализовано в исходниках |
| **0.6.4.x** | Модели, текстуры, интерфейсы, доработка визуала и исправление багов | **В разработке** |
| 0.6.5.x | Звуки оборудования, механических взаимодействий, интерфейсов и пространственная аудиоатмосфера | Следующий крупный этап |
| 0.7.x | Экономика, банки, организации, магазин, биржа и баланс выживания | Запланировано |
| 0.8.x | Публичный API, конфигурация и интеграции с другими модами | Запланировано |
| 0.9.x | Стабилизация, производительность, мультиплеер и подготовка релиза | Запланировано |
| 1.0.0 | Полноценный релиз | Запланировано |

Игровые проверки реализованных систем продолжаются. Номера будущих версий могут меняться. К звуковому обновлению перейдём после завершения текущих работ над визуалом и исправлениями.

[Полная дорожная карта](OpenDataCenter-ROADMAP-FULL.md) · [Чек-лист разработки](OpenDataCenter-ROADMAP-CHECKLIST.md) · [Журнал изменений](CHANGELOG.md)

### Структура проекта

| Путь | Назначение |
| --- | --- |
| `src/main/java/odc/` | Java-код оборудования, симуляции, сети, питания, охлаждения и интерфейсов |
| `src/main/resources/assets/odc/` | Модели, текстуры, состояния блоков, рецепты и переводы |
| `src/test/java/odc/` | Автоматические регрессионные тесты |
| `tools/` | Генерация и проверка ассетов, автономные тесты |
| `docs/` | Архитектура, техническая документация, изображения и игровые сценарии проверки |

[Архитектура](docs/ARCHITECTURE.md) · [Охлаждение](docs/COOLING_IMPLEMENTATION.md) · [Интеграция WAN](docs/NETWORK_INTEGRATION_0617.md) · [Каталог коммутаторов](docs/SWITCH_CATALOGUE_0618.md)
