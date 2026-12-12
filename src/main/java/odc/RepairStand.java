package odc;

import java.util.Arrays;
import net.minecraft.item.ItemStack;
import static odc.ServerSpec.*;

/** A passive test fixture with the geometry of the existing basic 4U chassis. */
final class RepairStand {
    static final int[] SLOTS={BOARD,CPU,CPU_COOLER,RAM,RAM+1,SATA,NVME,PCIE,GPU_COOLER,PCIE+3,PSU,FAN};
    static final int STATE=0,CORES=1,MEMORY=2,GRAPHICS=3,VRAM=4,DISK=5,NETWORK=6,LOAD=7,SUPPLY=8,
        AIR=9,COOLING=10,IO=11,INPUT=12, FIELDS=13;
    static final int UNTESTED=-1, OVERLOAD=9;
    private static final ChassisSpec FRAME=ChassisSpec.BASIC_4;

    static boolean accepts(int index,ItemStack item){
        Part part=Hardware.part(item.getItem());
        if(part==null)return false;
        int slot=SLOTS[index];
        // Mismatched sockets and missing targets must be testable, regardless of insertion order.
        if(slot==CPU||slot==RAM||slot==RAM+1)return part.kind==(slot==CPU?Part.Kind.CPU:Part.Kind.RAM);
        return ServerSpec.compatible(slot,part,Part.at(0));
    }

    static void evaluate(RepairTile tile,int[] result){
        Arrays.fill(result,0);
        int[] parts=new int[COUNT];
        for(int i=0;i<SLOTS.length;i++){
            ItemStack item=tile.slots.get(RepairTile.STAND+i);
            if(item.isEmpty())continue;
            if(HardwareDamage.broken(item)||RepairState.incomplete(item)){
                result[STATE]=BROKEN;
                return;
            }
            parts[SLOTS[i]]=Hardware.model(item);
        }
        result[STATE]=ServerSpec.state(FRAME,parts);
        if(result[STATE]!=READY)return;
        result[CORES]=cpuCores(parts);
        result[MEMORY]=ramGB(parts);
        result[GRAPHICS]=gpuTotal(parts);
        result[VRAM]=vram(parts);
        result[DISK]=diskGB(parts);
        result[NETWORK]=nic(parts);
        result[LOAD]=drawWatts(parts);
        result[SUPPLY]=psu(parts);
        result[INPUT]=maxInputWatts(parts);
        ThermalProfile thermal=thermalProfile(FRAME,parts);
        result[AIR]=(int)Math.round(thermal.airConductance*10);
        result[COOLING]=thermal.coolingRating(CPU)+thermal.coolingRating(PCIE);
        for(int i=SATA;i<PSU;i++)result[IO]+=Part.at(parts[i]).speed;
        if(idleInputWatts(parts)<0)result[STATE]=OVERLOAD;
    }
    private RepairStand(){}
}
