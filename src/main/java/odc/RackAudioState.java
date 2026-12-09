package odc;

/** Common-side cache. Called from existing scheduler and rack mutation paths only. */
final class RackAudioState {
    private RackAudioState() {}

    static void baseline(Tiles.Rack rack) {
        if (rack.getWorld() != null && !rack.getWorld().isRemote && rack.audioPowerMask < 0)
            rack.audioPowerMask = rack.poweredMask;
    }

    static void refresh(Tiles.Rack rack) {
        if (rack.getWorld() == null || rack.getWorld().isRemote || rack.role == -1) return;
        RackAudioMix.Accumulator mix = new RackAudioMix.Accumulator();
        int powered = rack.poweredMask;
        for (int bay = 0; bay < rack.capacity(); bay++) {
            if ((powered & (1 << bay)) == 0) continue;
            ThermalRuntime.Entry e = rack.thermal[bay];
            if (e == null || e.item != rack.slots.get(bay) || e.audioProfile == null) continue;
            mix.add(e.audioProfile.caseFans, e.audioProfile.airFans, e.audioLoad);
        }
        int next = mix.state();
        if (rack.audioMix != next) {
            rack.audioMix = next;
            RackAudioPackets.publish(rack, RackAudioPackets.STATE);
        }
        int previous = rack.audioPowerMask;
        rack.audioPowerMask = powered;
        // The first observation after world/chunk loading is not a startup event.
        if (previous >= 0) {
            if ((powered & ~previous) != 0) event(rack, RackAudioPackets.START);
            if ((previous & ~powered) != 0) event(rack, RackAudioPackets.STOP);
        }
    }

    static void event(Tiles.Rack rack, int event) {
        if (rack.getWorld() == null || rack.getWorld().isRemote || rack.role == -1) return;
        long tick = rack.getWorld().getTotalWorldTime();
        long last = rack.audioEventAt[event];
        if (last != Long.MIN_VALUE && tick >= last && tick - last < 5) return;
        rack.audioEventAt[event] = tick;
        RackAudioPackets.publish(rack, event);
    }
}
