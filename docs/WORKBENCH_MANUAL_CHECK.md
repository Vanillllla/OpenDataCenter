# Workbench hotfix — проверка в Minecraft 1.12.2

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.


Сборка: JDK 8, Forge 14.23.5.2860, `build.bat` (Windows) или `bash build.sh` (Linux). Gradle `verifyWorkbenchTransfers` входит в `check`. Для проверки отдельно после подготовки Gradle wrapper: `gradlew.bat verifyWorkbenchTransfers`.

- [x] В режиме выживания положить в стол пустой корпус, подходящую плату и взять **одну** планку RAM из инвентаря обычным ЛКМ. Поставить её в первый слот DIMM. Курсор должен быть пуст. Нажать ЛКМ по второму слоту — второй предмет не появляется. Повторить с ПКМ.
- [x] Забрать компонент обычным кликом и через Shift+ЛКМ; количество предметов в корпусе, инвентаре и на курсоре в сумме не меняется. Повторить с несколькими RAM в одной стопке и заполненным инвентарём.
- [x] Проверить CPU, накопители, PCIe-устройства и БП, замены совместимых деталей, отказ при несовместимой детали, защиту установленной платы с компонентами. Горячие клавиши и перетаскивание по нескольким аппаратным слотам по-прежнему заблокированы.
- [x] Извлечь собранный корпус обычным кликом и Shift+ЛКМ, вставить обратно. Его NBT сохраняет компоненты ровно в одном экземпляре.
- [x] Положить 1U, 2U, 4U по очереди; закрыть GUI и проверить модель корпуса на столе. После извлечения модель исчезает. Проверить четыре направления размещения стола, перезагрузку мира, выгрузку чанка и видимость для другого игрока.
- [x] На выделенном сервере с задержкой сети повторить быстрые клики и Shift+ЛКМ. Другой игрок не должен иметь доступ к одновременно открытому столу. Сломать стол после закрытия GUI: выпадает ровно один корпус с установленными компонентами.

Реализация использует четыре состояния модели (пустой стол, 1U, 2U, 4U), выбираемые из фактического слота. Это динамическая смена модели без отдельной сущности-предмета и без плавного перемещения корпуса. Старые коллизии блока оставлены без изменений.

Проверка в среде подготовки: `tools/validate_assets.py` и `tools/test-core.sh` пройдены. Полноценная Forge-сборка и `verifyWorkbenchTransfers` не выполнены: JDK 8 отсутствует, зависимости Forge недоступны по сети. На момент подготовки игровая проверка не была выполнена; позднее подтверждена владельцем.


## 0.6.3.10 — масштаб и ванильный инвентарь

- [x] GUI Scale Small/Normal/Large/Auto, в том числе окно 854×480, полный экран и изменение размера окна; весь верх, 27 слотов и hotbar видны.
- [x] ЛКМ/ПКМ, Shift-click в обе стороны, клавиши 1–9, курсор с предметом и подсказки совпадают с отображаемыми позициями; вне слотов нет ложных нажатий.
- [x] Нижний инвентарь выглядит как стандартный сундук Minecraft, локализован; ресурс-пак применяется, верх не изменён. После закрытия глобальный GUI scale прежний.

## 0.6.3.14 — mouse gestures
- [x] With 8 RAM on the cursor, hold RMB and visit compatible empty DIMMs: one per slot, exact remainder. Repeat with LMB, fans, disks and player inventory; try occupied, incompatible and hidden slots.
- [x] Creative middle-button drag fills compatible slots even with a one-item cursor; survival cannot use creative drag. Try a two-slot GPU over adjacent positions; invalid placements never consume an item. Verify final cursor and slots after reconnect.
- [x] Rapid alternating LMB clicks (including within 250 ms), one-slot drag, Shift-click, replacing hardware with linked cooler, and full inventory at GUI scales Normal/Large/Auto. Verify item conservation in survival and with latency on a dedicated server. Closing during a drag must not commit it.

## 0.6.3.15 — visual layout
- [x] RU/EN, all GUI scales: labels above/beside sockets without overlap; fans above status, eight physical positions; empty, compact, dual CPU and 4U chassis.
- [x] All 54 machine slot hitboxes match displayed sockets, including second fan row and GPU blocks. Verify drag and tooltip targeting; unchanged vanilla inventory below.
