package odc;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Hardware-dependent fan profile, rebuilt with the existing thermal profile. */
final class RackAudioProfile {
    final int caseFans, airFans;
    private final int[][] cpus, gpus;

    private RackAudioProfile(int caseFans, List<int[]> cpus, List<int[]> gpus) {
        this.caseFans = caseFans;
        this.cpus = cpus.toArray(new int[0][]);
        this.gpus = gpus.toArray(new int[0][]);
        // Current balance has no fan-count field for a GPU card or active CPU cooler.
        this.airFans = this.cpus.length + this.gpus.length;
    }

    static RackAudioProfile from(int[] physical, int[] functional) {
        int cases = 0;
        for (int slot = ServerSpec.FAN; slot < ServerSpec.COUNT; slot++)
            if (Part.at(functional[slot]).kind == Part.Kind.FAN) cases++;
        List<int[]> cpu = new ArrayList<>(), gpu = new ArrayList<>();
        int cpuOffset = 0;
        for (int slot : new int[]{ServerSpec.CPU, ServerSpec.CPU2}) {
            Part p = Part.at(functional[slot]);
            if (p.kind != Part.Kind.CPU) continue;
            Part cooler = Part.at(functional[ServerSpec.linkedCoolingSlot(slot)]);
            if (p.cores > 0 && (cooler.cooling == ChassisSpec.Cooling.FLAT ||
                               cooler.cooling == ChassisSpec.Cooling.TOWER))
                cpu.add(new int[]{cpuOffset, p.cores});
            cpuOffset += p.cores;
        }
        int gpuOffset = 0;
        for (int slot = ServerSpec.PCIE; slot < ServerSpec.PSU; slot++) {
            Part p = Part.at(functional[slot]);
            if (p.kind != Part.Kind.GPU || p.chips <= 0) continue;
            Part installedCooler = Part.at(physical[ServerSpec.linkedCoolingSlot(slot)]);
            // A card fitted with a waterblock has no stock air fan, even if the block fails.
            if (installedCooler.cooling != ChassisSpec.Cooling.LIQUID)
                gpu.add(new int[]{gpuOffset, p.chips});
            gpuOffset += p.chips;
        }
        return new RackAudioProfile(cases, cpu, gpu);
    }

    double load(BitSet allocated, int gpuMask) {
        if (airFans == 0) return 0;
        double total = 0;
        for (int[] range : cpus) {
            int used = 0;
            if (allocated != null)
                for (int c = allocated.nextSetBit(range[0]); c >= 0 && c < range[0] + range[1]; c = allocated.nextSetBit(c + 1)) used++;
            total += used / (double)range[1];
        }
        for (int[] range : gpus) {
            int used = 0;
            for (int i = range[0]; i < Math.min(32, range[0] + range[1]); i++)
                if ((gpuMask & (1 << i)) != 0) used++;
            total += used / (double)range[1];
        }
        return RackAudioMix.unit(total / airFans);
    }
}
