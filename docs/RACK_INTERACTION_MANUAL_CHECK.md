# Rack extraction — multiplayer regression (0.6.3.13)

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.


- [x] Two clients, one with Ctrl bound to sneak, another with Shift (and repeat with another key). Both use configured sneak + RMB on the front. A single module disappears on both clients and exactly one actual item is delivered to the extracting player. Release sneak and click with the other modifier: no extraction.
- [x] Repeat with 1U/2U/4U modules and a switch, ordinary, glass (open/closed), test racks, both halves and bridge slot of 9U. Verify the correct module, its UUID, installed parts, temperature, and disconnect/refund of patch cables.
- [x] Spam RMB at one module and at an empty bay with an empty or occupied hand. Two players simultaneously extract the same module; total item count across inventories, rack and drops must be conserved. No client-only ghost item after reopening the inventory or reconnecting.
- [x] Repeat with full inventory in survival and creative; one item dropped, no second copy. Test a held placeable item or chassis, offhand, spectator, rear manifold, and ordinary RMB panel access.
- [x] Save/reload, break rack after extraction; removed module must not drop again. Old discriminator 0 must never extract anything.
- This is a manual dedicated-server acceptance test; automated build alone does not prove the reported multiplayer repro is resolved.
