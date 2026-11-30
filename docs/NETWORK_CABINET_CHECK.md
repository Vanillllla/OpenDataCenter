# Network cabinets 0.6.4.7

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.

- [x] Back up old worlds, replace old single-cell terminals, restore logical uplinks and cables. No automatic world expansion.
- [x] All tiers and four facings: four physical cells, single tile and UUID, one survival drop, no creative drop. Try blocked placements, build limit, adjacent cabinets, cross-chunk placement and reload. Every quadrant opens same GUI.
- [x] Connect optical cable to yellow rear lower port and ODC power cable to cyan rear lower port; no connections on other faces for those cable types. Verify routing and power, not just models. DATA can connect to every side and direct adjacent racks/cabinets.
- [x] Verify active/off render on all cells, emissive status lights, inventory rendering, existing bandwidth and power consumption, persistent optical masks and no duplicate device IDs.
- Runtime tests including HBM-powered data center and restart recovery are separate from static resource and routing tests.
