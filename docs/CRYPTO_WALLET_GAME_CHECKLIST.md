# Crypto Wallet — игровой чек-лист (не выполнен)

- [ ] Forge singleplayer, dedicated server, Cleanroom, online/offline-mode.
- [ ] Купить пустой ключ ODNS; первая активация отдельно в DataOS и ноутбуке; повторная вставка, некорректный ключ, неподходящие предметы.
- [ ] Слот из инвентаря исчезает один раз; извлечение в свободный слот, заполненный инвентарь, два игрока и две GUI-сессии.
- [ ] Закрытие GUI, выход, выгрузка чанка, перезапуск, отключение питания; содержимое сохраняется.
- [ ] Старые терминалы и ноутбуки получают пустой разъём; registry ID, направление, хитбокс и ODNS сохраняются.
- [ ] Повороты моделей, пустой и занятый USB, отсутствие секрета в публичном пакете; визуальная проверка RU/EN и GUI Scale.
- [ ] Разрушение обеих половин терминала, ноутбука, опоры, взрыв, creative; не выпадает дважды.
- [ ] Сумма KC, весь остаток, недостаточные средства, переполнение, отказ чужому владельцу, отсутствие питания; NCoin не изменяется.
- [ ] Подмена/извлечение ключа перед переводом, повтор пакета, закрытие GUI, разные терминалы, копии ключа и одновременные переводы.
- [ ] История по страницам, нет доступа без ключа, смена ключа очищает старый баланс.
- [ ] Передача, смерть, keepInventory, потеря/уничтожение и копирование NBT; один серверный баланс.
- [ ] Ноутбук: USB на рабочем столе/ODNS, портативный ODNS без USB, остальные иконки неактивны.
- [ ] Аварийное завершение на этапах инициализации/перевода/извлечения в копии мира; нет создания денег.

## 0.7.3.3 additional checks (pending in Minecraft)
- [ ] Withdraw NCoin with no USB key; partial and all, current player's personal bank only; NCoin debt reserve.
- [ ] Withdraw KC partial/all; missing/invalid key and zero balance disable actions; replace/extract before confirmation.
- [ ] Switch tabs, disconnect power, restore power, close GUI, unload terminal, repeat old requests; no stale withdrawal authorization.
- [ ] Scroll wallet at small GUI Scale; exact button boundaries, input focus, empty history, fresh balances and visible result messages.
