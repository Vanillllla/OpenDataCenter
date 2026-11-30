# 0.6.4.4 — emissive status indicators

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.

- [x] Check a sealed dark room: no changes to adjacent block light from toggling devices; compare red, green, off and animated activity.
- [x] All 4U/9U rack variants, all chassis and switches: raised lenses are clear of mounting ears, patch cords and glass; off lenses and housings darken normally.
- [x] Check transformer on/tripped/armed/off, chiller on/off, radio/satellite stations, tower base/top, network terminal all tiers, DataOS lower panel, relay open/closed. Verify only indicator pixels and the front of active terminal screens glow, not copper traces, keyboard, screen edges, or metal.
- [x] Network ports retain their original blue/green/violet tier colors; relay retains its existing red/green semantics. Battery artwork is a static painted graphic, not a state-dependent lamp.
- [x] Check F3+T, all facings, dedicated server, stock Forge light pipeline and any OptiFine/shader replacements. The static block faces depend on the Forge light pipeline; the rack uses explicit lightmap vertices. No block light changes, no new ticking or networking.

## 0.6.4.16 — emissive terminal displays
- [x] In a sealed dark room, toggle DataOS and each network terminal tier. Verify the active front of the animated DataOS display and both halves of the network display remain bright; off screens and monitor edges darken normally. Test all four facings, chunk reload and F3+T. Adjacent block light must remain unchanged.

## Laptop and inserted Crypto Key (0.7.5.4)
- In a dark room, rotate the placed laptop and computer through all four facings. The laptop display and inserted key's green lens remain visible; casing, keyboard, key body and empty socket retain normal light.
- Compare connector, body and lens dimensions on both devices, including the unpowered computer. Check insertion/removal and reload. The existing inserted-key visual state is unchanged, and no new world light is emitted.
