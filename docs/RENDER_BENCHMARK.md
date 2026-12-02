# Render benchmark worksheet

No Minecraft client or dedicated-server session was run for this change. Do not interpret the target ratios as measured results.

Use the same hardware, Java, Forge/Cleanroom build, mods/resource pack, resolution, render distance, camera, time and scene. Disable VSync and frame cap for comparisons. Warm up 30 seconds; measure 60 seconds with /odc_render_stats start, stop, report; repeat 3 times per profile. Keep the overlay off. Record /forge tps separately. Compare previous 0.8.0.2 and new High, Ultra, Medium, Low. Save reports outside the game instance before swapping jars. Use a disposable creative test world, not a production save.

| Scene | Rack counts | Variants |
|---|---|---|
| Empty baseline | 0 | Same viewpoint |
| Small mixed setup | 5–10 blocks | Powered/unpowered |
| Rack array | 10, 25, 50, 100, 200 | Empty, filled, glass, LAN, power, liquid, mixed |
| Static equipment | 10 each | Transformers, chillers, cabinets, towers, stations, terminals, laptops |
| Server simulation | 10,25,50,100,200 | Off, idle, loaded tasks, unloaded chunks |

Use creative inventory and vanilla clone for empty racks only; install equipment normally to preserve unique IDs and valid links. Do not clone populated inventory NBT or financial identities. No survival equipment-spawning command is added.

Record FPS, mean/median/P95/P99 frame ms, GC count/pause and heap from JVM profiler, cache bytes/entries, mesh build time, vertices/draws, chunk requests and server MSPT/TPS. GPU memory is not measured by the CPU cache.

| Rack count | Target FPS / empty | Observed High | Observed Low | MSPT |
|---|---:|---|---|---|
| 10 | 80–95% | not measured | not measured | not measured |
| 25 | 70–90% | not measured | not measured | not measured |
| 50 | 60–80% | not measured | not measured | not measured |
| 100 | 50–70% | not measured | not measured | not measured |
| 200 | exploratory | not measured | not measured | not measured |

Check near/far transition from all directions, door open/close, behind glass, active/inactive LEDs, LAN colors, power and coolant paths, resource reload, profile apply, dimension change and reconnect. Repeat with VBO on/off, third-person and dedicated server; note shader/optimization mod compatibility individually.
