# Device hints (0.6.3.16)
- Open each incomplete server with no board, CPU, RAM, disk or PSU; verify exact missing-part label and disabled power button tooltip in RU/EN. Repeat after installing the part.
- Test broken hardware, cooling after shutdown, missing rack power and insufficient PSU. Check actual readiness after reconnect. In DataOS hover the power cell and open properties.
- Insert servers without NIC, with a working onboard NIC, with a PCIe NIC and with a damaged NIC. Open switch, inspect red NIC label and disabled bay tooltip. Repeat with missing cable, busy port and existing link. A valid setup must still connect.
- Test on dedicated server and with different GUI scales. No inventory or task behavior should change.
