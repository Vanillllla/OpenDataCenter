package odc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.DoubleSupplier;
import odc.api.FailureReason;
import odc.api.ReliabilityProfile;

/** One instance per server thread. Simulation advances only on funded operation. */
final class ReliabilityEngine<K> {
    static final long CHECK_NANOS = 5_000_000_000L;
    private static final int EVENT_BUDGET = 1024;

    static final class Component {
        final ReliabilityProfile profile;
        long lifetime, used, installedAt;
        double retained = 1;
        FailureReason failure;
        boolean inService = true;

        Component(ReliabilityProfile profile, long lifetime, long used, FailureReason failure) {
            this.profile = profile;
            this.lifetime = Math.max(0, lifetime);
            this.used = Math.min(this.lifetime, Math.max(0, used));
            this.failure = failure;
        }

        long usedAt(long clock) {
            return lifetime == 0 || !inService || !profile.enabled ? used : used + Math.min(lifetime - used, clock - installedAt);
        }

        void retire(long clock) {
            used = usedAt(clock);
            inService = false;
        }

        boolean fail(FailureReason reason, long clock) {
            if (failure != null) return false;
            used = usedAt(clock);
            installedAt = clock;
            failure = reason;
            return true;
        }
    }

    static final class Device {
        final Component[] parts;
        long clock;
        int next = -1;
        long deadline = Long.MAX_VALUE;
        boolean initialized;

        Device(Component[] parts) { this.parts = parts; }

        void initialize(DoubleSupplier random, double multiplier) {
            if (initialized) return;
            initialized = true;
            for (Component part : parts) if (part != null && part.inService && part.failure == null && part.profile.enabled && part.lifetime == 0) {
                part.lifetime = part.profile.sample(random.getAsDouble(), multiplier * part.retained);
                part.installedAt = clock;
            }
            select();
        }

        void select() {
            next = -1;
            deadline = Long.MAX_VALUE;
            for (int i = 0; i < parts.length; i++) {
                Component part = parts[i];
                if (part == null || !part.inService || part.failure != null || !part.profile.enabled || part.lifetime == 0) continue;
                long due = add(clock, part.lifetime - part.usedAt(clock));
                if (next < 0 || due < deadline) {
                    deadline = due;
                    next = i;
                }
            }
        }
    }

    interface Owner {
        boolean valid();
        void failed(int slot);
    }

    private static final class Event<K> {
        final K key;
        final Device device;
        final Owner owner;
        final long tick;
        final int slot;
        Event(K key, Device device, Owner owner, long tick) {
            this.key = key;
            this.device = device;
            this.owner = owner;
            this.tick = tick;
            this.slot = device.next;
        }
    }

    private final Map<K, Event<K>> active = new HashMap<>();
    private final PriorityQueue<Event<K>> queue = new PriorityQueue<>(Comparator.comparingLong(event -> event.tick));
    private long checkedAt;
    private boolean started, draining;

    /** Returns whether the complete service interval fits within the remaining life. */
    boolean operated(K key, Device device, Owner owner, long tick, int elapsed) {
        if (elapsed < 0) throw new IllegalArgumentException("Negative operating interval");
        if (device.next < 0) return true;
        long remaining = device.deadline - device.clock;
        Event<K> event = active.get(key);
        if (event == null || event.device != device || event.owner != owner || event.slot != device.next)
            schedule(key, device, owner, add(tick, Math.max(0, remaining - elapsed)));
        device.clock += Math.min(remaining, elapsed);
        return remaining >= elapsed;
    }

    void stop(K key, Owner owner) {
        Event<K> event = active.get(key);
        if (event != null && event.owner == owner) {
            active.remove(key);
            compact();
        }
    }

    void changed(K key, Device device, Owner owner) {
        stop(key, owner);
        device.select();
    }

    void tick(long tick, long nanos) {
        if (!started) {
            started = true;
            checkedAt = nanos;
        }
        if (nanos - checkedAt >= CHECK_NANOS) {
            checkedAt = nanos;
            draining = true;
        }
        if (!draining) return;
        if (queue.isEmpty() || queue.peek().tick > tick) {
            draining = false;
            return;
        }
        ArrayList<Event<K>> waiting = new ArrayList<>();
        int budget = EVENT_BUDGET;
        while (budget-- > 0 && !queue.isEmpty() && queue.peek().tick <= tick) {
            Event<K> event = queue.remove();
            if (active.get(event.key) != event) continue;
            active.remove(event.key);
            if (!event.owner.valid()) continue;
            Device device = event.device;
            if (device.next != event.slot) continue;
            if (device.clock < device.deadline) {
                waiting.add(new Event<>(event.key, device, event.owner, add(tick, device.deadline - device.clock)));
                continue;
            }
            if (device.parts[event.slot].fail(FailureReason.NATURAL_WEAR, device.clock)) event.owner.failed(event.slot);
            device.select();
            if (event.owner.valid() && device.next >= 0)
                schedule(event.key, device, event.owner, add(tick, device.deadline - device.clock));
        }
        draining = !queue.isEmpty() && queue.peek().tick <= tick;
        for (Event<K> event : waiting) {
            active.put(event.key, event);
            queue.add(event);
        }
        compact();
    }

    private void schedule(K key, Device device, Owner owner, long tick) {
        Event<K> event = new Event<>(key, device, owner, tick);
        active.put(key, event);
        queue.add(event);
        compact();
    }

    private void compact() {
        if (queue.size() > 2L * active.size() + 64) {
            queue.clear();
            queue.addAll(active.values());
        }
    }

    static long add(long left, long right) {
        return left + Math.min(right, Long.MAX_VALUE - left);
    }
}
