package odc;

import com.google.gson.JsonArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Requirements are per unit and local to one server. Network uses 0.1 Mb/s internally. */
final class Workload {
    private static final String[] FILES={"workloads/mining.json","workloads/contracts.json","workloads/services.json"};
    private static final int CONTRACTS=9,SERVICES=21,COUNT=38;
    static final int MAX_PREVIEW_UNITS=100;
    final String id,name;
    final int tier,cpu,gpu,vram,ram,disk,io,score;
    final double net,x;
    private final int netTenths;
    private final double[] weights;

    private Workload(BalanceData.Row row,boolean contract){
        id=row.text("id");name=row.text("name");tier=row.integer("tier");cpu=row.integer("cpuCores");
        gpu=row.integer("gpuCount");vram=row.integer("vramPerChipGB");ram=row.integer("ramGB");
        disk=row.integer("storageGB");io=row.integer("storageSpeedMBps");x=row.number("performanceMultiplier");
        score=contract?row.integer("baseScore"):0;
        if(cpu==0&&gpu==0)throw row.error("cpuCores","at least one CPU core or GPU is required");
        if(gpu==0&&vram!=0)throw row.error("vramPerChipGB","requires at least one GPU");
        if(disk==0&&io!=0)throw row.error("storageSpeedMBps","requires storage capacity");
        try{netTenths=row.decimal("networkMbps").movePointRight(1).intValueExact();}
        catch(ArithmeticException e){throw row.error("networkMbps","use multiples of 0.1 Mb/s");}
        net=netTenths/80.0;
        weights=new double[]{row.number("cpuWeight"),row.number("gpuFrequencyWeight"),
            row.number("gpuMemoryWeight"),row.number("ramWeight"),row.number("storageWeight")};
    }

    static final class Catalog {
        private final Workload[] entries=new Workload[COUNT];
        Catalog(BalanceData data){
            JsonArray legacy=BalanceData.read(BalanceData::resource,"workload-identities.json").getAsJsonArray();
            if(legacy.size()!=COUNT)throw BalanceData.invalid("workload-identities.json","incorrect identity count");
            for(int i=0;i<COUNT;i++){
                String id=legacy.get(i).getAsString();
                String file=FILES[contract(i)?1:service(i)?2:0];
                BalanceData.Row row=data.row(file,id);
                if(row.integer("legacyIndex")!=i)throw row.error("legacyIndex","index belongs to the workload identity");
                entries[i]=new Workload(row,contract(i));
            }
            if(data.ids(FILES[0]).size()!=CONTRACTS||data.ids(FILES[1]).size()!=SERVICES-CONTRACTS||data.ids(FILES[2]).size()!=COUNT-SERVICES)
                throw BalanceData.invalid("workloads","unexpected workload ID");
        }
        Workload at(int index){return entries[index];}
        List<Integer> contracts(int tier){
            List<Integer> ordered=new ArrayList<>();
            for(int i=CONTRACTS;i<SERVICES;i++)if(at(i).tier==tier)ordered.add(i);
            return Collections.unmodifiableList(ordered);
        }
    }

    static Catalog catalog(){return BalanceCatalog.current().workloads;}
    static Workload at(int index){return catalog().at(index);}
    static int count(){return COUNT;}
    static boolean contract(int index){return index>=CONTRACTS&&index<SERVICES;}
    static boolean service(int index){return index>=SERVICES&&index<COUNT;}
    double weight(int index){return weights[index];}
    int netTenths(){return netTenths;}

    /** Conservative reference for the displayed per-unit requirements, not an actual server allocation. */
    long referenceRate(){
        double cpuBonus=Double.POSITIVE_INFINITY,ramBonus=Double.POSITIVE_INFINITY,gpuBonus=Double.POSITIVE_INFINITY,diskBonus=Double.POSITIVE_INFINITY;
        for(Part p:Part.models()){
            switch(p.kind){
                case CPU:cpuBonus=Math.min(cpuBonus,p.mhz*weight(0));break;
                case RAM:ramBonus=Math.min(ramBonus,p.mhz*weight(3));break;
                case GPU:if(p.gb>=vram)gpuBonus=Math.min(gpuBonus,1000.0*p.gb*weight(2)+20.0*p.mhz*weight(1));break;
                case HDD:case SSD:case NVME:case PCIE:diskBonus=Math.min(diskBonus,10.0*p.speed*weight(4));break;
                default:break;
            }
        }
        // Frequencies and drive speeds are not specified by the task; use the lowest catalog contribution.
        // Storage I/O may be spread over several drives, so no single-drive I/O threshold is assumed.
        double boost=TaskEngine.SCALE+(cpu>0?finiteBonus(cpuBonus):0)+(ram>0?finiteBonus(ramBonus):0)
            +(gpu>0?(Double.isInfinite(gpuBonus)?1000.0*vram*weight(2):gpuBonus):0)+(disk>0?finiteBonus(diskBonus):0);
        return Math.max(0,Math.round(boost*x));
    }
    private static double finiteBonus(double value){return Double.isInfinite(value)?0:value;}
    Requirements preview(int units){return new Requirements(this,Math.max(1,Math.min(MAX_PREVIEW_UNITS,units)));}
    static final class Requirements {
        final int units,cpu,gpu,vramPerGpu,ram,io,netTenths,netReserved;
        final long disk;
        Requirements(Workload w,int units){
            this.units=units;cpu=w.cpu*units;gpu=w.gpu*units;vramPerGpu=w.gpu==0?0:w.vram;
            ram=w.ram*units;disk=(long)w.disk*units;io=w.io*units;netTenths=w.netTenths()*units;
            netReserved=(netTenths+9)/10;
        }
    }
}
