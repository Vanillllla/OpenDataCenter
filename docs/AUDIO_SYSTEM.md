# Equipment audio system (experimental 0.8.5.4)

This experimental branch includes 11 original synthesized Ogg Vorbis equipment sound effects. The sounds are not field recordings. All playback still needs manual verification in Minecraft.

## Integration

The thermal profile builds a cached fan profile from functional hardware; the existing task plan supplies CPU allocation and GPU mask. One rack aggregate is calculated after the existing scheduler cycle or inventory/power changes, quantized to 5% load increments and sent in a small tracking packet only when changed. Initial chunk data carries the aggregate without persisting it in world saves. Case fans contribute a constant baseline. Active CPU air coolers and stock air-cooled GPU cards contribute a baseline and load-dependent gain. The current hardware schema has no explicit count of blades/fans per cooler or card: each active cooler/card counts as one modeled source. The mean is per eligible powered server (then per air-cooled CPU/GPU within it). Closed glass multiplies volume by 0.30. The client searches only loaded chunks within 16 blocks and limits continuous loops to 24. It does not scan individual components.

## Transformer and grid integration

All T1–T3 transformers use the same event identifiers, gain (0.60 for the loop, 0.65 for start/stop) and pitch (1.0). The existing green power lamp proves actual sampled external input/output; a closed breaker alone is not sufficient. The loop also requires a complete 2×2 multiblock and is centered on the controller plus half a block towards its output and half a block up. The client shares the existing 24-loop budget and 16-block scan radius with racks.

Server-side edge detection observes the existing indicator publication, skips the initial observation after load, and emits start or stop only when the working state changes. Grid shutdown selects one loaded source across all affected fragments; only a genuine ON-to-TRIPPED shutdown emits the overload event (0.85 gain, 20-tick cooldown at that source). An actual battery-only grid can emit the single protection event at the battery, without any battery loop or switch sounds. Virtual-only events with no physical source are silent. No extra grid polling and no changes to energy settlement, conversion, capacity or breaker rules.

The same client engine manages rack and transformer loops, clearing them on world changes and invalid/missing controllers. Rack volume, pitch and glass coefficients are unchanged. The power packet uses dimension, coordinates, server tick and event type; recent duplicate events are suppressed. State follows the existing sampled power lamp (approximately once per scheduler cycle, not a continuous electrical waveform).

## Liquid cooling integration

All T1–T3 chillers use the same event chiller.loop, gain 0.65 and pitch 1.0. The loop requires the complete two-cell structure, an online controller and positive confirmed capacity from the existing Chiller.available calculation. The sound source is the midpoint between the controller and tail cells.

A rack can also have the rack.manifold loop, gain 0.32 and pitch 1.0, independent of fan count and task demand. The existing physical LiquidNetwork.step publishes true only for an installed manifold on a live contour with positive confirmed cooling capacity. No measured coolant flow rate exists; this is the existing model's proxy for forced circulation, not a new flow calculation. Empty demand can still have circulation. Removing the manifold, losing confirmed capacity or pausing for virtual simulation clears the state. Grid/pipe changes are reflected by the next existing physical cycle. A closed glass door multiplies both rack layers by 0.30. Cooling booleans are transient, sent on change and in initial tile snapshots, not saved to disk.

The loop registry is keyed by controller position and layer, so a rack has at most one fan loop and one manifold loop. Both, along with chillers and transformers, share the same 24 nearest-source budget, 16-block radius and 10-client-tick discovery interval. Fades use the same 0.20 volume interpolation per sound tick. No extra component or pipe scan.

## Manual tuning and extension

Edit RackAudioMix.java for BASE_GAIN (0.55), LOAD_GAIN (0.65), BASE_KNEE (8), LOAD_KNEE (5), MAX_VOLUME (0.90), GLASS_FACTOR (0.30), and the pitch curve (0.94–1.10). The rack open gain is min(0.90, 0.55*(1-exp(-(caseFans+0.75*airFans)/8)) + 0.65*(1-exp(-airFans/5))*meanLoad); load is rounded to 5% steps. PowerAudioState.java sets LOOP_GAIN (0.60), SWITCH_GAIN (0.65), TRIP_GAIN (0.85) and TRIP_COOLDOWN (20 ticks). CoolingAudioState.java sets CHILLER_GAIN (0.65) and MANIFOLD_GAIN (0.32). AudioEngine.java sets MAX_LOOPS, RADIUS, SCAN_TICKS and smoothing. These are currently source constants, not runtime config options. The pump gain is about 82% of the ten-case-fan idle gain; acoustic audibility depends on recordings, spectra, RMS and distance and requires in-game listening.

For new internal devices extend LoopKind, valid/center/target and candidate discovery with an authoritative presentation snapshot. Addons currently have no stable public audio registration API; this is an internal extension point, not a promise of binary compatibility. Never mutate simulation from the audio engine.

## Bundled resources and validation

The eleven identifiers are odc:rack.loop, odc:rack.start, odc:rack.stop, odc:rack.insert, odc:rack.remove, odc:transformer.loop, odc:transformer.start, odc:transformer.stop, odc:grid.overload, odc:chiller.loop and odc:rack.manifold. EquipmentSounds registers the identifiers on the common side; sounds.json maps each to its mono Vorbis asset. The four loops are 8 seconds with 0.55-second overlap crossfades; all use buffered playback to avoid stream restarts. No Internet connection or audio synthesis is needed to play committed assets. The optional generator tools/generate_audio.py uses Python 3 + FFmpeg only for regeneration. tools/validate_audio.py verifies the source assets and JAR; Gradle refuses to package missing sounds. See [SOUND_CREDITS.md](SOUND_CREDITS.md) for generation details. Use /playsound odc:rack.loop block @p ~ ~ ~ 1 1 0 for a manual resource check in Minecraft 1.12.2, with Blocks and Master volumes enabled.
