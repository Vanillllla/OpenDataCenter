package odc;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import odc.api.FailureReason;
import odc.api.ReliabilityProfile;

/** Server-thread API for addon-managed devices. Store each component tag with that component. */
public final class HardwareReliability {
    private static final Map<ResourceLocation, ReliabilityProfile> PROFILES = new HashMap<>();
    private static final Map<UUID, Device> DEVICES = new HashMap<>();

    /** Register a namespaced model during mod initialization. */
    public static void registerModel(ResourceLocation model, ReliabilityProfile profile) {
        if (PROFILES.putIfAbsent(Objects.requireNonNull(model), Objects.requireNonNull(profile)) != null)
            throw new IllegalArgumentException("Reliability model already registered: " + model);
    }

    public interface Participant {
        /** Slots are stable until the device is closed and opened again. */
        int slots();
        ResourceLocation model(int slot);
        NBTTagCompound load(int slot);
        void save(int slot, NBTTagCompound state);
        void failed(int slot, FailureReason reason);
    }

    /** The persistent ID identifies a particular device within the namespaced type. */
    public static Device open(MinecraftServer server, ResourceLocation type, UUID persistentId, Participant participant) {
        checkThread(server);
        UUID id = UUID.nameUUIDFromBytes((Objects.requireNonNull(type) + "/" + Objects.requireNonNull(persistentId)).getBytes(StandardCharsets.UTF_8));
        if (DEVICES.containsKey(id)) throw new IllegalStateException("Reliability device already open: " + id);
        Device device = new Device(server, id, participant);
        DEVICES.put(id, device);
        return device;
    }

    public static final class Device implements AutoCloseable {
        private final MinecraftServer server;
        private final UUID id;
        private final Participant participant;
        private final ReliabilityEngine.Device state;
        private final UUID[] instances;
        private boolean operating;
        private final ReliabilityEngine.Owner owner = new ReliabilityEngine.Owner() {
            @Override public boolean valid() { return operating && DEVICES.get(id) == Device.this; }
            @Override public void failed(int slot) {
                persist(slot);
                participant.failed(slot, FailureReason.NATURAL_WEAR);
            }
        };

        private Device(MinecraftServer server, UUID id, Participant participant) {
            this.server = server;
            this.id = id;
            this.participant = Objects.requireNonNull(participant);
            ReliabilityEngine.Component[] components = new ReliabilityEngine.Component[participant.slots()];
            instances = new UUID[components.length];
            for (int slot = 0; slot < components.length; slot++) {
                ResourceLocation model = participant.model(slot);
                if (model == null) continue;
                ReliabilityProfile profile = PROFILES.get(model);
                if (profile == null) throw new IllegalArgumentException("Unknown reliability model: " + model);
                NBTTagCompound tag = participant.load(slot);
                if (tag == null) tag = new NBTTagCompound();
                FailureReason reason = null;
                if ("NATURAL_WEAR".equals(tag.getString("Failure"))) reason = FailureReason.NATURAL_WEAR;
                if ("OVERHEATING".equals(tag.getString("Failure"))) reason = FailureReason.OVERHEATING;
                if (tag.hasUniqueId("Instance")) instances[slot] = tag.getUniqueId("Instance");
                components[slot] = new ReliabilityEngine.Component(profile, tag.getLong("Lifetime"), tag.getLong("Used"), reason);
            }
            state = new ReliabilityEngine.Device(components);
        }

        /** Call once per funded simulation interval. A false result withholds that interval's output. */
        public boolean operated(int simulationTicks) {
            requireOpen();
            if (simulationTicks < 1) throw new IllegalArgumentException("Expected a positive interval");
            if (!ODC.naturalWear) return true;
            operating = true;
            state.initialize(ThreadLocalRandom.current()::nextDouble, ODC.lifetimeMultiplier);
            return ReliabilityRuntime.engine().operated(id, state, owner, ReliabilityRuntime.tick(), simulationTicks);
        }

        public void stop() {
            requireOpen();
            operating = false;
            ReliabilityRuntime.engine().stop(id, owner);
        }

        /** Record an external thermal failure once and cancel any stale schedule. */
        public boolean overheated(int slot) {
            requireOpen();
            ReliabilityEngine.Component component = state.parts[slot];
            if (component == null || !component.fail(FailureReason.OVERHEATING, state.clock)) return false;
            ReliabilityRuntime.engine().changed(id, state, owner);
            persist(slot);
            participant.failed(slot, FailureReason.OVERHEATING);
            return true;
        }

        public void checkpoint() {
            requireOpen();
            for (int slot = 0; slot < state.parts.length; slot++)
                if (state.parts[slot] != null) persist(slot);
        }

        private void persist(int slot) {
            ReliabilityEngine.Component component = state.parts[slot];
            NBTTagCompound tag = new NBTTagCompound();
            if (component.lifetime > 0) {
                if (instances[slot] == null) instances[slot] = UUID.randomUUID();
                tag.setUniqueId("Instance", instances[slot]);
                tag.setLong("Lifetime", component.lifetime);
                tag.setLong("Used", component.failure == null ? component.usedAt(state.clock) : component.used);
            }
            if (component.failure != null) tag.setString("Failure", component.failure.name());
            participant.save(slot, tag);
        }

        /** Checkpoint and release ownership before replacing components or switching simulation owner. */
        @Override public void close() {
            stop();
            checkpoint();
            DEVICES.remove(id);
        }

        private void requireOpen() {
            checkThread(server);
            if (DEVICES.get(id) != this) throw new IllegalStateException("Reliability device is closed");
        }
    }

    static void reset() { DEVICES.clear(); }

    private static void checkThread(MinecraftServer server) {
        if (!server.isCallingFromMinecraftThread()) throw new IllegalStateException("Expected the Minecraft server thread");
    }

    private HardwareReliability() {}
}
