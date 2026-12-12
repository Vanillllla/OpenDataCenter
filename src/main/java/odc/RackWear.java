package odc;

import java.util.UUID;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import odc.api.FailureReason;

/** Translates one funded simulation interval into wear for the current owner. */
final class RackWear {
    static final int STEP = 20;
    private static final String TAG = RepairState.WEAR;

    static final class Ledger {
        final ReliabilityEngine.Device device;
        final UUID[] instances = new UUID[ServerSpec.COUNT];
        long savedClock = -1;

        Ledger(int[] models, NonNullList<ItemStack> items, NBTTagList saved) {
            ReliabilityEngine.Component[] states = new ReliabilityEngine.Component[models.length];
            NBTTagCompound[] tags = new NBTTagCompound[models.length];
            if (saved != null) for (int i = 0; i < saved.tagCount(); i++) {
                NBTTagCompound tag = saved.getCompoundTagAt(i);
                int slot = tag.getInteger("Slot");
                if (slot >= 0 && slot < models.length && tag.getInteger("Model") == models[slot]) tags[slot] = tag;
            }
            for (int slot = 0; slot < models.length; slot++) {
                if (models[slot] <= 0) continue;
                ItemStack item = items == null ? ItemStack.EMPTY : items.get(slot);
                NBTTagCompound tag = tags[slot];
                if (tag == null && item.hasTagCompound()) tag = item.getTagCompound().getCompoundTag(TAG);
                if (tag == null) tag = new NBTTagCompound();
                FailureReason reason = HardwareDamage.reason(item);
                if (reason == null && "NATURAL_WEAR".equals(tag.getString("Failure"))) reason = FailureReason.NATURAL_WEAR;
                if (reason == null && "OVERHEATING".equals(tag.getString("Failure"))) reason = FailureReason.OVERHEATING;
                states[slot] = new ReliabilityEngine.Component(Part.at(models[slot]).reliability,
                    tag.getLong("Lifetime"), tag.getLong("Used"), reason);
                states[slot].retained = RepairState.factor(tag);
                if (tag.hasUniqueId("Instance")) instances[slot] = tag.getUniqueId("Instance");
            }
            device = new ReliabilityEngine.Device(states);
        }

        void disableOrphanedCooling(int[] working) {
            for(int slot=ServerSpec.CPU_COOLER;slot<ServerSpec.FAN;slot++)
                if(device.parts[slot]!=null&&working[ServerSpec.coolingTarget(slot)]==0)
                    device.parts[slot].retire(device.clock);
        }

        NBTTagCompound tag(int slot) {
            ReliabilityEngine.Component state = device.parts[slot];
            NBTTagCompound tag = new NBTTagCompound();
            if (state.retained < 1) tag.setDouble(RepairState.FACTOR, state.retained);
            if (state.lifetime > 0 || state.retained < 1) {
                if (instances[slot] == null) instances[slot] = UUID.randomUUID();
                tag.setUniqueId("Instance", instances[slot]);
                tag.setLong("Lifetime", state.lifetime);
                tag.setLong("Used", state.failure == null ? state.usedAt(device.clock) : state.used);
            }
            if (state.failure != null) tag.setString("Failure", state.failure.name());
            return tag;
        }

        NBTTagList write(int[] models) {
            NBTTagList list = new NBTTagList();
            for (int slot = 0; slot < models.length; slot++) if (device.parts[slot] != null) {
                NBTTagCompound tag = tag(slot);
                if (!tag.isEmpty()) {
                    tag.setInteger("Slot", slot);
                    tag.setInteger("Model", models[slot]);
                    list.appendTag(tag);
                }
            }
            return list;
        }

        boolean apply(NonNullList<ItemStack> parts) {
            boolean changed = false;
            for (int slot = 0; slot < parts.size(); slot++) {
                if (device.parts[slot] == null) continue;
                ItemStack part = parts.get(slot);
                if (part.isEmpty()) continue;
                NBTTagCompound state = tag(slot);
                if (state.isEmpty()) continue;
                NBTTagCompound n = part.hasTagCompound() ? part.getTagCompound() : new NBTTagCompound();
                NBTTagCompound previous = n.getCompoundTag(TAG);
                if (previous.hasUniqueId("Instance") && !previous.getUniqueId("Instance").equals(instances[slot])) continue;
                if (device.parts[slot].failure != null) changed |= HardwareDamage.mark(part, device.parts[slot].failure);
                n = part.hasTagCompound() ? part.getTagCompound() : n;
                if (state.hasUniqueId("Instance") && !state.equals(previous)) {
                    n.setTag(TAG, state);
                    part.setTagCompound(n);
                    changed = true;
                }
            }
            return changed;
        }

        void overheat(long changed) {
            while (changed != 0) {
                int slot = Long.numberOfTrailingZeros(changed);
                changed &= changed - 1;
                if (device.parts[slot] != null) device.parts[slot].fail(FailureReason.OVERHEATING, device.clock);
            }
            device.select();
        }
    }

    static int[] functional(int[] physical, long natural) {
        if (natural == 0) return physical;
        int[] parts = physical.clone();
        while (natural != 0) {
            int slot = Long.numberOfTrailingZeros(natural);
            parts[slot] = 0;
            natural &= natural - 1;
        }
        for (int slot = ServerSpec.CPU_COOLER; slot < ServerSpec.FAN; slot++)
            if (parts[ServerSpec.coolingTarget(slot)] == 0) parts[slot] = 0;
        return parts;
    }

    static int state(ChassisSpec chassis, int[] physical, int[] functional, long thermal) {
        if (thermal != 0) return ServerSpec.BROKEN;
        int state = ServerSpec.state(chassis, physical);
        if (state != ServerSpec.READY || physical == functional) return state;
        if (functional[ServerSpec.BOARD] == 0) return ServerSpec.NO_BOARD;
        if (ServerSpec.cpuCores(functional) == 0) return ServerSpec.NO_CPU;
        if (ServerSpec.ramGB(functional) == 0) return ServerSpec.NO_RAM;
        if (ServerSpec.diskGB(functional) == 0) return ServerSpec.NO_DISK;
        return ServerSpec.psu(functional) == 0 ? ServerSpec.NO_PSU : ServerSpec.READY;
    }

    static void cycle(Tiles.Rack rack) {
        if (!ODC.naturalWear) return;
        for (int bay = 0; bay < rack.capacity(); bay++) {
            ThermalRuntime.Entry entry = rack.thermal[bay];
            if (entry == null) continue;
            boolean powered = (rack.poweredMask & (1 << bay)) != 0 && rack.energy.funded();
            if (!powered) {
                stop(rack, bay);
                continue;
            }
            operated(rack,bay,entry);
        }
    }

    static void operated(Tiles.Rack rack,int bay,ThermalRuntime.Entry entry){
        if(!ODC.naturalWear)return;
        if (entry.wear == null) {
            entry.wear = new Ledger(entry.parts, Hardware.parts(entry.item), null);
            entry.wear.disableOrphanedCooling(entry.functional);
        }
        if (entry.wearOwner == null) entry.wearOwner = liveOwner(rack, bay, entry);
        UUID id = ClusterScheduler.serverId(entry.item);
        boolean first = !entry.wear.device.initialized;
        entry.wear.device.initialize(java.util.concurrent.ThreadLocalRandom.current()::nextDouble, ODC.lifetimeMultiplier);
        if(first){checkpoint(entry);rack.markDirty();}
        entry.wearPaid = ReliabilityRuntime.engine().operated(id, entry.wear.device, entry.wearOwner, ReliabilityRuntime.tick(), STEP);
    }

    static void stop(Tiles.Rack rack, int bay) {
        ThermalRuntime.Entry entry = rack.thermal[bay];
        if (entry != null && entry.wearOwner != null)
            ReliabilityRuntime.engine().stop(ClusterScheduler.serverId(entry.item), entry.wearOwner);
    }

    static void release(Tiles.Rack rack,int bay){
        stop(rack,bay);
        ThermalRuntime.Entry entry=rack.thermal[bay];
        if(entry!=null)entry.wearOwner=null;
    }

    static void checkpoint(ThermalRuntime.Entry entry) {
        Ledger wear = entry.wear;
        if (wear == null || wear.savedClock == wear.device.clock) return;
        NonNullList<ItemStack> parts = Hardware.parts(entry.item);
        if (wear.apply(parts)) {
            Hardware.writeParts(entry.item, parts);
            entry.hardware = entry.item.getTagCompound().getCompoundTag("Hardware");
        }
        wear.savedClock = wear.device.clock;
    }

    private static ReliabilityEngine.Owner liveOwner(Tiles.Rack rack, int bay, ThermalRuntime.Entry entry) {
        return new ReliabilityEngine.Owner() {
            @Override public boolean valid() {
                World world = rack.getWorld();
                return Network.live(world, rack) && rack.thermal[bay] == entry && rack.slots.get(bay) == entry.item
                    && (rack.enabledMask & rack.poweredMask & (1 << bay)) != 0;
            }

            @Override public void failed(int slot) {
                entry.broken |= 1L << slot;
                entry.natural |= 1L << slot;
                entry.rebuild();
                entry.wear.disableOrphanedCooling(entry.functional);
                entry.wear.savedClock = -1;
                checkpoint(entry);
                World world = rack.getWorld();
                TaskData data = TaskData.get(world);
                int state = state(entry.chassis, entry.parts, entry.functional, entry.broken & ~entry.natural);
                if (state != ServerSpec.READY || entry.idleAC < 0)
                    ClusterScheduler.trip(rack, bay, entry.idleAC < 0 && state == ServerSpec.READY
                        ? ComputeEngine.PSU_OVERLOAD : ComputeEngine.HARDWARE_FAILURE, data, false);
                else
                    OfflineState.refreshWear(world, rack, entry);
                PhysicalNetwork.changed(world, rack.getPos());
                EventSystem.rack(rack, bay, EventJournal.Level.ERROR, EventJournal.Category.HARDWARE, "natural_wear",
                    Part.at(entry.parts[slot]).name + " #" + (slot+1));
                rack.changed();
            }
        };
    }
}
