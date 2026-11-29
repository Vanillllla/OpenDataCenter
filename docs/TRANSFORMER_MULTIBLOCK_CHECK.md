# 0.6.4.6 — transformer multiblock verification
- Back up old worlds; existing single-cell transformers must be removed and placed again with three free cells. No automatic expansion. Reconnect HBM/FE and ODC cables to the new ports and reset any existing tripped grid manually.
- All three tiers, all four rotations: 2 wide × 1 deep × 2 tall full collision; geometry 24/16 tall. Yellow input, cyan output. Compare inventory, ground, world.
- Attempt placement with each of the four cells blocked, occupied by an entity, at build limit, at chunk boundary. No item loss or partial multiblock on normal rejected placement.
- Click any cell to open the same controller; break each quadrant in survival and creative, explosion; verify one drop in survival and none in creative. Reload across chunk boundaries.
- Connect HBM Extended HE and Forge Energy to input and all other faces separately. Only input advertises FE and HBM connection. HBM uses its directional discovery API; its legacy transferPower callback itself carries no sender/side, so nonconforming external mods bypassing discovery are not covered.
- ODC cables must connect only to the output port; verify actual power graph, not just cable model. No connections to top, bottom, front, back or input. Rated values unchanged.
- Check red/green/off state lamps in darkness, no world light emission, dedicated server without HBM, and HBM installed. Test persistent jobs and source chunk boundary; the separate previously reported restart recovery issue is not addressed by this visual update.
