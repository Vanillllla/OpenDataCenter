# Rack audio groundwork (incomplete)

This experimental branch prepares the dynamic rack sound system. No recording has been acquired or bundled yet, so the sound engine deliberately skips events which have no sound resource. Do not treat this branch as a finished audio release.

## Integration

The thermal profile builds a cached fan profile from functional hardware; the existing task plan supplies CPU allocation and GPU mask. One rack aggregate is calculated after the existing scheduler cycle or inventory/power changes, quantized to 5% load increments and sent in a small tracking packet only when changed. Initial chunk data carries the aggregate without persisting it in world saves. Case fans contribute a constant baseline. Active CPU air coolers and stock air-cooled GPU cards contribute a baseline and load-dependent gain. The current hardware schema has no explicit count of blades/fans per cooler or card: each active cooler/card counts as one modeled source. The mean is per eligible powered server (then per air-cooled CPU/GPU within it). Closed glass multiplies volume by 0.30. The client searches only loaded chunks within 16 blocks and limits continuous loops to 24. It does not scan individual components.

## Pending resources

The sound events are odc:rack.loop, odc:rack.start, odc:rack.stop, odc:rack.insert and odc:rack.remove. Add the corresponding sounds.json definitions and mono Vorbis assets only after the actual source recordings have been acquired, edited, checked and documented. No empty or synthetic replacement sound is supplied.

See [SOUND_CREDITS.md](SOUND_CREDITS.md) for license-checked candidates. The chosen coefficients are initial engineering values, not in-game loudness measurements. Full Forge and Cleanroom validation and manual listening are still required.
