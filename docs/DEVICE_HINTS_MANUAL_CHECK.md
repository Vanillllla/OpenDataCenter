# Device hints (0.6.3.16)

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.

- [x] Open each incomplete server with no board, CPU, RAM, disk or PSU; verify exact missing-part label and disabled power button tooltip in RU/EN. Repeat after installing the part.
- [x] Test broken hardware, cooling after shutdown, missing rack power and insufficient PSU. Check actual readiness after reconnect. In DataOS hover the power cell and open properties.
- [x] Insert servers without NIC, with a working onboard NIC, with a PCIe NIC and with a damaged NIC. Open switch, inspect red NIC label and disabled bay tooltip. Repeat with missing cable, busy port and existing link. A valid setup must still connect.
- [x] Test on dedicated server and with different GUI scales. No inventory or task behavior should change.
