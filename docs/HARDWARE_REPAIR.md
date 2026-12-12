# Hardware Repair & Diagnostics · 0.8.6.1

## Ремонт в игре

1. В ODNS откройте «Прочее». В разделах «Ремонт и инструменты» и «Запчасти» продаются стол, модули и детали. Оставьте два соседних блока свободными. Стол работает без электричества.
2. Выключите сервер, извлеките шасси и снимите неисправное комплектующее на сборочном столе. Откройте любую половину ремонтного стола. Положите один предмет в верхний правый слот. Снизу справа установите инструменты по номерам и положите запчасти в лоток. Можно переносить предметы с Shift.
3. Для диагностики установите мультиметр и нажмите «Диагностика». ЛКМ коснитесь подсвечиваемых элементов схемы по очереди. Ошибка сбрасывает последовательность. После последней проверки в отчёте и красных строках подсказки появятся неисправности. Знак X означает необратимое повреждение. Проверка бесплатна, ресурс не меняется.
4. Выберите позицию по номеру на схеме. Наведите мышь на кнопку операции, чтобы узнать нужную запчасть. Замену можно провести вслепую. Ошибка в выборе позиции стоит запчасти и ресурса даже при замене целого элемента. Итоговый статус сообщает, заработало ли устройство.
5. Следуйте подсветке. При демонтаже и установке обработайте обе последовательности. Для термофена, подогрева и очистки можно вести мышь с зажатой ЛКМ. Закрытие окна отменяет незавершённую операцию. Содержимое остаётся в столе. При разборе стола выпадет его содержимое.
6. Верните исправное комплектующее в шасси на сборочном столе. Если у детали остались повреждения, восстановите остальные позиции или замените комплектующее целиком.

| Слот | Модуль | Действия |
| --- | --- | --- |
| 1 | Мультиметр | Проверка отдельных точек схемы |
| 2 | Паяльная станция | Выпайка и установка конденсаторов, MOSFET, предохранителей и разъёмов |
| 3 | Термовоздушная станция | Обход микросхемы по контуру для снятия и установки |
| 4 | Нижний подогрев | Прогрев кристалла CPU или GPU. Шанс успеха 25% и 40% соответственно. Неудача необратима |
| 5 | Набор механика | Снятие и установка по креплениям крест-накрест |
| 6 | Очиститель контактов | Обработка дорожек CPU и RAM |

## Баланс и данные

Все 92 модели комплектующих получают схемы из [positions.json](../src/main/resources/odc/balance/default/repair/positions.json). Вес применяется к каждому экземпляру. Для GPU число кристаллов берётся из модели. При выборе исключается уже выбранная позиция. Первая поломка гарантирована, вторая выпадает в 22% случаев, третья в 9% случаев при наличии второй. Для повреждённого кристалла вероятность исходного разрушения составляет 18%. Повреждение магнитной пластины HDD всегда необратимо.

[Параметры](../src/main/resources/odc/balance/default/repair/rules.json), веса и [цены](../src/main/resources/odc/balance/default/economy/prices.json) доступны в профилях баланса. Сохраняйте идентификаторы позиций. Веса и шансы не меняют уже сгенерированные поломки.

При отказе сохраняются прежние признаки `ODCBroken` и причины отказа. Только сервер при запуске допустимой операции впервые заполняет `ODCDefects`. Значения 1 и 2 означают устранимую и необратимую неисправности. `ODCDiagnosed` открывает отчёт. `ODCPositions` хранит изменения по физическим адресам, включая NBT установленных запчастей и результат прогрева. У старых предметов отсутствующие записи соответствуют заводским позициям.

После каждой успешной операции `ODCReliability.Retained` умножается на случайное число от 0,65 до 0,85. При устранении последней поломки старый цикл завершается. При следующей работе под питанием [общая очередь](HARDWARE_RELIABILITY_RU.md) использует новый случайный ресурс с накопленным коэффициентом. Данные о времени будущего отказа в игровой интерфейс не передаются.

## English quick start

Buy a Hardware Repair Workbench, modules and spare parts in ODNS under Other. Place the two-block bench, remove a failed component from a powered-down server at the assembly bench and put it in the top-right slot. Install tools in the numbered slots and load the spare tray. Shift-click also transfers items.

With a multimeter, run diagnostics and probe the highlighted positions in order. The report and item tooltip identify faulty positions after the scan. X marks irreversible damage. Diagnostics are free. Alternatively, select a position directly for blind repair. Replacing a healthy part still costs one spare and reduces future life. Follow the gold targets for removal and installation. Hot air, reflow and contact cleaning support dragging with the left mouse button held down.

CPU and GPU reflow have a 25% and 40% success chance respectively. Failed reflow destroys that die permanently. Replacements with compatible parts always succeed. Each successful operation multiplies expected lifetime by 0.65–0.85. Only clearing every fault restores function. Closing the menu cancels the current sequence and leaves the inventory in the bench.
