# Render performance — 0.8.0.1-alpha

## Architecture and scope

RackRenderer is a TESR: one opaque submission per rack and two additional submissions for glass door frame and glass. RackPowerMesh, RackCoolingMesh and PatchCordMesh already cache local geometry. This release removes per-vertex coordinate array allocation for procedural faces, repeated sprite lookup and redundant server NBT decoding within a render pass. It does not yet cache the final rack mesh between frames. The original OpenGL culling and state transitions are retained: winding and transparent surfaces need separate validation. Static JSON blocks use Minecraft chunk batches; EmissiveModels already caches baked glow quads, so no change to the emissive overlay is made without visual validation.

## Client commands

No server permission needed. Commands are local, temporary and disabled by default.

| Command | Effect |
|---|---|
| /odc_render_stats start | Reset and begin sampling |
| /odc_render_stats stop | Freeze counters |
| /odc_render_stats reset | Clear counters without changing running state |
| /odc_render_stats report | JSON report in gameDir/odc-render-reports |
| /odc_render_stats overlay | Toggle aggregate HUD |
| /odc_render_stats layer <name> <on/off> | Toggle one rendering layer |
| /odc_render_stats particles <0..100> | Set fraction of normal chiller particles |
| /odc_render_stats restore | Restore all visual layers and particle rate |

Layer names: rack, servers, switches, lan, power, pdu, hoses, manifold, leds, door, door_animation, particles. Door animation off displays the authoritative target state immediately, not a change to collision or permissions. World unload stops sampling and restores visual switches. Animated atlas textures are unchanged.

FPS is count / elapsed time between render tick starts; includes frame pacing, VSync and GUI. Percentiles use the last 120,000 frame intervals; mean/min/max span the session. Counters are cumulative, not unique visible objects. Rack CPU time includes submission overhead; geometry CPU time includes opaque submission and excludes measured hardware preparation. Door time includes both door submissions. No GPU timer query is used. Draw/vertex counts cover ODC rack submissions only. Tile packets and rebuild requests count explicit ODC client handlers/calls, not actual vanilla chunk rebuilds. Vanilla may discard particle requests; particle counter measures spawn requests. Reports include current diagnostic switches; do not change switches during a benchmark.

## Model audit

Run `python3 tools/analyze_render_models.py`. JSON report: build/render-model-report.json. CI uploads it separately. The tool resolves local parent inheritance and blockstate references including multipart, counts quads and identifies conservative axis-aligned overlap candidates. Unsupported alpha-bearing textures and external resources are unknown. Supported RGBA PNGs are decoded to verify opacity. The analyzer never removes faces automatically. A narrowly scoped transformer cleanup removes only metal faces strictly inside closed, fully opaque dark boxes. Custom resource packs making these occluders transparent may reveal the missing interior faces. See RENDER_MODEL_BASELINE.md for inspected counts.

## Repeatable benchmark

Use the same world, resolution, render distance, graphics, resource pack, camera position, time of day and power state. Disable FPS cap/VSync for diagnostic comparison, warm up 30 seconds, then sample for 60 seconds with overlay off. Repeat three times per scene. Compare mean, median, P95 and P99 frame time; also record /forge tps separately. Record hardware and mod list.

Scenes: empty platform; 10 empty ordinary racks; 10 empty glass racks; 10 filled racks; same with LAN, power and coolant connections; 10 transformers; 10 chillers; 10 network terminals; towers; mixed operational data center. Test powered/unpowered and front/rear view at fixed distances. For an A/B test restore defaults, disable one layer, start a new sample and save a separate report. No FPS gains are claimed without in-game measurements.

## Next stage

Cache compact visual snapshots and final rack meshes, split indicator and door geometry, investigate explicit chunk render invalidations, and evaluate batch submission and culling. Preserve server-side topology and simulation. The current update does not modify balance, network, power, thermal or financial logic.

## 0.8.0.2-alpha update

See [RENDER_ARCHITECTURE.md](RENDER_ARCHITECTURE.md). Cached CPU meshes replace per-frame vertex generation; static modules and indicators are submitted together. JSON reports now include cache and mesh statistics. No in-game FPS result is claimed.

## 0.8.0.3-alpha

See [GRAPHICS_SETTINGS.md](GRAPHICS_SETTINGS.md) and [RENDER_BENCHMARK.md](RENDER_BENCHMARK.md). LOD and profile changes are client-only. Frame-rate/MSPT measurements remain pending manual testing.
