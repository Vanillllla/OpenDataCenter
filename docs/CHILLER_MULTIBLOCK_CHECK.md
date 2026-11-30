# 0.6.4.8 — liquid chiller manual checks

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.

- [x] All three tiers/four orientations: exactly two horizontal full collision cells and a single item/controller. Test placement against obstruction, breaking either half, survival/creative drops, adjacent devices, chunk boundary and reload.
- [x] Replace old single-block chillers, reconnect liquid pipes and power. Only front short face accepts liquid; every other external face of both halves accepts ODC power. Check actual cooling and grid accounting, not only cable geometry.
- [x] Verify static fans with no power, 4-frame fans and ascending white cloud particles at both fans while actually cooling. The existing control logic requires a connected rack contour as well as allocated power; disconnected chillers remain off.
- [x] Verify all tiers' original power/cooling ratings, no extra loads or thermal capacity, offline snapshots, F3+T, dedicated server without rendering.
- Visual indicator brightness is rendering-only. Steam uses local randomDisplayTick, no additional server ticks or network packets.
