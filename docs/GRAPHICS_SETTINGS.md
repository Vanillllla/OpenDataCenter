# Graphics — 0.8.0.3-alpha

Mods → OpenDataCenter → Config → Graphics. Local file: config/odc-graphics.properties. High is default. Select a preset, click individual options (Shift-click reverses values), use arrows to page, Apply to persist; Defaults selects High. Cancelling leaves active settings unchanged. Presets are independent of server balance and other clients. Applying changes clears the bounded CPU mesh cache once; changing baked glow settings rebuilds client chunk renderers once. No network messages are sent.

| Profile | Minimum rack LOD | LOD thresholds (blocks) | Cable detail | Particles | Animation |
|---|---:|---|---|---:|---|
| Ultra | 0 | 16/32/64/128 | Full | 100% | On |
| High | 0 | 8/16/32/64 | Full | 50% | On |
| Medium | 1 | 8/16/32/64 | Simplified | 25% | On |
| Low | 2 | 4/8/16/32 | Minimal | 0% | Off |

LOD uses squared camera-relative distance and 10% hysteresis; the minimum detail setting remains active when distance LOD is disabled. Geometry is lazy and keyed by LOD in the existing bounded LRU. LOD1 uses simplified cables and flat LEDs; LOD2 removes raised front-panel geometry; LOD3 keeps panels, connection hints and static activity LEDs, simplifies door handles; LOD4 keeps installed modules visible but drops tiny patch plugs. Glass still uses its separate blend pass. Physical door interaction is unchanged.

Known animated sprites are registered through Forge's texture-stitch hook as ordinary TextureAtlasSprite subclasses; disabled animations skip updateAnimation (freeze current frame, not reset to frame zero). A custom loader that already owns an entry is not overwritten; its animation may remain enabled. Other mods' sprites and animations are untouched. Static glow detail omits additional tiny emissive overlay quads in baked models, not the underlying full JSON geometry. Full alternate simplified static tower/chiller/transformer models are not implemented; moving the camera does not rebuild chunks. Graphics mods/resource packs and third-person view require real-client testing.

Particles use the selected rate and camera distance, in addition to the temporary diagnostic particle gate. Temporary /odc_render_stats switches remain separate; restore restores diagnostic switches, not saved graphics preferences.

Reports include profile, cumulative per-LOD rack render calls, switches, per-LOD cache accesses including doors, omitted details and simplified source-quad estimates during mesh construction, particle spawn requests and skipped requests. These are not GPU timing or unique object counts.
