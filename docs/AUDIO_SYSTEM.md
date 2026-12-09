# Rack and power audio groundwork (experimental 0.8.5.2, incomplete)

This experimental branch prepares the dynamic rack and transformer sound systems. No recording has been acquired or bundled yet, so the sound engine deliberately skips events which have no sound resource. Do not treat this branch as a finished audio release.

## Integration

The thermal profile builds a cached fan profile from functional hardware; the existing task plan supplies CPU allocation and GPU mask. One rack aggregate is calculated after the existing scheduler cycle or inventory/power changes, quantized to 5% load increments and sent in a small tracking packet only when changed. Initial chunk data carries the aggregate without persisting it in world saves. Case fans contribute a constant baseline. Active CPU air coolers and stock air-cooled GPU cards contribute a baseline and load-dependent gain. The current hardware schema has no explicit count of blades/fans per cooler or card: each active cooler/card counts as one modeled source. The mean is per eligible powered server (then per air-cooled CPU/GPU within it). Closed glass multiplies volume by 0.30. The client searches only loaded chunks within 16 blocks and limits continuous loops to 24. It does not scan individual components.

## Transformer and grid integration

All T1–T3 transformers use the same event identifiers, gain (0.60 for the loop, 0.65 for start/stop) and pitch (1.0). The existing green power lamp proves actual sampled external input/output; a closed breaker alone is not sufficient. The loop also requires a complete 2×2 multiblock and is centered on the controller plus half a block towards its output and half a block up. The client shares the existing 24-loop budget and 16-block scan radius with racks.

Server-side edge detection observes the existing indicator publication, skips the initial observation after load, and emits start or stop only when the working state changes. Grid shutdown selects one loaded source across all affected fragments; only a genuine ON-to-TRIPPED shutdown emits the overload event (0.85 gain, 20-tick cooldown at that source). An actual battery-only grid can emit the single protection event at the battery, without any battery loop or switch sounds. Virtual-only events with no physical source are silent. No extra grid polling and no changes to energy settlement, conversion, capacity or breaker rules.

The same client engine manages rack and transformer loops, clearing them on world changes and invalid/missing controllers. Rack volume, pitch and glass coefficients are unchanged. The power packet uses dimension, coordinates, server tick and event type; recent duplicate events are suppressed. State follows the existing sampled power lamp (approximately once per scheduler cycle, not a continuous electrical waveform).

## Pending resources

The sound events are odc:rack.loop, odc:rack.start, odc:rack.stop, odc:rack.insert and odc:rack.remove, odc:transformer.loop, odc:transformer.start, odc:transformer.stop and odc:grid.overload. Add the corresponding sounds.json definitions and mono Vorbis assets only after the actual source recordings have been acquired, edited, checked and documented. No empty or synthetic replacement sound is supplied.

See [SOUND_CREDITS.md](SOUND_CREDITS.md) for license-checked candidates. The chosen coefficients are initial engineering values, not in-game loudness measurements. Full Forge and Cleanroom validation and manual listening are still required.
