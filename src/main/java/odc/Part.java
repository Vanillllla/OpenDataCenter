package odc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable hardware model. Persisted indices come from the shipped identity table. */
final class Part {
    enum Kind {
        EMPTY(null), BOARD("motherboards"), CPU("processors"), RAM("memory"), HDD("hdd"),
        SSD("sata_ssd"), NVME("m2_nvme"), PCIE("pcie_storage"), GPU("graphics_cards"),
        NIC("network_cards"), PSU("power_supplies"), FAN("fans"), CPU_COOLER("cpu_coolers"), GPU_COOLER("gpu_blocks");
        final String file;
        Kind(String file){this.file=file==null?null:"hardware/"+file+".json";}
    }
    enum StorageBus { SATA, M2, PCIE }
    static final String SOCKETS="compatibility/sockets.json", MEMORY_TYPES="compatibility/memory_types.json",
        PCIE_GENERATIONS="compatibility/pcie.json", STORAGE_INTERFACES="compatibility/interfaces.json";
    private static final String IDENTITIES="hardware-identities.json";

    final int index, tier;
    final Kind kind;
    final String name, id, socket, memoryType;
    private final String socketLabel, memoryLabel, pcieLabel;
    final String storageInterfaceName;
    final StorageBus storageBus;
    final int pci, watts, sockets, ramSlots, pciSlots, m2Slots, sataSlots;
    final int cores, mhz, gb, speed, chips, width, mbps, efficiency;
    final int criticalC, coolingWatts;
    final double conductance, resistance, heatCapacity;
    final ChassisSpec.Cooling cooling;
    private final int onboardNic;
    final odc.api.ReliabilityProfile reliability;

    private Part(int index,Kind kind,String id,BalanceData data,BalanceData.Row row){
        this.index=index;
        this.kind=kind;
        this.id=id;
        name=row==null?"":row.text("name");
        tier=integer(row,"tier");
        socket=text(row,"socket");
        memoryType=text(row,"memoryType");
        String generation=text(row,"pcieGeneration"), storageInterface=text(row,"storageInterface");
        socketLabel=socket.isEmpty()?"":data.row(SOCKETS,socket).text("name");
        memoryLabel=memoryType.isEmpty()?"":data.row(MEMORY_TYPES,memoryType).text("name");
        pcieLabel=generation.isEmpty()?"":data.row(PCIE_GENERATIONS,generation).text("name");
        pci=generation.isEmpty()?0:data.row(PCIE_GENERATIONS,generation).integer("generation");
        BalanceData.Row storage=storageInterface.isEmpty()?null:data.row(STORAGE_INTERFACES,storageInterface);
        storageInterfaceName=storage==null?"":storage.text("name");
        storageBus=storage==null?null:StorageBus.valueOf(storage.text("bus"));
        watts=integer(row,kind==Kind.PSU?"outputWatts":"ratedWatts");
        sockets=integer(row,"cpuSockets");
        ramSlots=integer(row,"ramSlots");
        pciSlots=integer(row,"pcieSlots");
        m2Slots=integer(row,"m2Slots");
        sataSlots=integer(row,"sataSlots");
        cores=integer(row,"cores");
        mhz=integer(row,"frequencyMHz");
        gb=integer(row,kind==Kind.GPU?"vramPerChipGB":"capacityGB");
        speed=integer(row,"readWriteSpeedMBps");
        chips=integer(row,"chips");
        width=integer(row,"slotWidth");
        mbps=integer(row,"bandwidthMbps");
        efficiency=integer(row,"efficiencyPercent");
        criticalC=integer(row,"criticalTemperatureC");
        coolingWatts=integer(row,"coolingCapacityWatts");
        conductance=number(row,"conductanceWPerK");
        resistance=number(row,"thermalResistanceKPerW");
        heatCapacity=number(row,"heatCapacityJPerK");
        cooling=row!=null&&row.has("cooling")?ChassisSpec.Cooling.valueOf(row.text("cooling")):null;
        onboardNic=integer(row,"onboardNicMbps");
        reliability=row==null?odc.api.ReliabilityProfile.DISABLED:new odc.api.ReliabilityProfile(
            row.flag("wearEnabled"),row.whole("averageLifetimeHours"),row.number("lifetimeDeviationPercent"));
    }

    // Stable simulation keys survive int[] snapshots and pool bindings. Registry IDs
    // and the original ordered catalog are unchanged. Only resolved variants are cached.
    private static final int CUSTOM=1<<28;
    int baseIndex(){return (index&CUSTOM)==0?index:index&255;}
    static int variant(Part base,int gb,int grade){
        if(gb==base.gb && grade==0)return base.index;
        return CUSTOM | base.index | (gb==base.gb?0:gb<<8) | grade<<25;
    }
    private Part(Part base,int key,int capacity,int grade){
        index=key;
        id=base.id; name=base.name; tier=base.tier; kind=base.kind;
        socket=base.socket; memoryType=base.memoryType; socketLabel=base.socketLabel;
        memoryLabel=base.memoryLabel; pcieLabel=base.pcieLabel; storageInterfaceName=base.storageInterfaceName;
        storageBus=base.storageBus; pci=base.pci; sockets=base.sockets; ramSlots=base.ramSlots;
        pciSlots=base.pciSlots; m2Slots=base.m2Slots; sataSlots=base.sataSlots;
        cores=base.cores; mhz=base.mhz; chips=base.chips; width=base.width;
        efficiency=base.efficiency; criticalC=base.criticalC; cooling=base.cooling;
        onboardNic=base.onboardNic; reliability=base.reliability;
        gb=capacity;
        speed=(int)Math.round(base.speed*(1+.20*grade));
        mbps=(int)Math.round(base.mbps*(1+.25*grade));
        conductance=base.conductance*(1+.30*grade);
        coolingWatts=(int)Math.round(base.coolingWatts*(1+.12*grade));
        resistance=base.resistance/(1+.12*grade);
        heatCapacity=base.heatCapacity*(kind==Kind.GPU?1+.12*grade:1);
        double memoryLoad=base.gb==0?0:((double)gb/base.gb-1)*.12;
        watts=base.watts+(int)Math.ceil(base.watts*memoryLoad)+(base.watts==0?0:grade);
    }

    private static String text(BalanceData.Row row,String name){return row!=null&&row.has(name)?row.text(name):"";}
    private static int integer(BalanceData.Row row,String name){return row!=null&&row.has(name)?row.integer(name):0;}
    private static double number(BalanceData.Row row,String name){return row!=null&&row.has(name)?row.number(name):0;}

    static final class Catalog {
        private final List<Part> models;
        private final Map<String,Part> byId;
        Catalog(BalanceData data){
            List<Part> ordered=new ArrayList<>();
            Map<String,Part> ids=new HashMap<>();
            ordered.add(new Part(0,Kind.EMPTY,"empty_",data,null));
            JsonElement identities=BalanceData.read(BalanceData::resource,IDENTITIES);
            for(JsonElement record:identities.getAsJsonArray()){
                JsonObject identity=record.getAsJsonObject();
                String key=identity.get("id").getAsString();
                Kind kind=Kind.valueOf(identity.get("type").getAsString());
                if(!key.matches("odc:[a-z0-9_]+")||kind==Kind.EMPTY||ids.containsKey(key))
                    throw BalanceData.invalid(IDENTITIES,"invalid or duplicate identity "+key);
                Part part=new Part(ordered.size(),kind,key.substring(4),data,data.row(kind.file,key));
                ordered.add(part);
                ids.put(key,part);
            }
            for(Kind kind:Kind.values())if(kind.file!=null){
                for(String id:data.ids(kind.file)){
                    Part part=ids.get(id);
                    if(part==null||part.kind!=kind)throw BalanceData.invalid(kind.file,"unknown hardware ID "+id);
                }
            }
            // Cards can repeat. Compute the largest possible chip count for the whole PCIe bay.
            int[] chipsBySlots=new int[ServerSpec.PSU-ServerSpec.PCIE+1];
            for(int slots=1;slots<chipsBySlots.length;slots++){
                chipsBySlots[slots]=chipsBySlots[slots-1];
                for(Part card:ordered)if(card.kind==Kind.GPU&&card.width<=slots)
                    chipsBySlots[slots]=Math.max(chipsBySlots[slots],card.chips+chipsBySlots[slots-card.width]);
            }
            if(chipsBySlots[chipsBySlots.length-1]>31)
                throw BalanceData.invalid(Kind.GPU.file,"a server can exceed the 31 GPU chip reservation limit");
            models=Collections.unmodifiableList(ordered);
            byId=Collections.unmodifiableMap(ids);
        }
        private final Map<Integer,Part> variants=new java.util.concurrent.ConcurrentHashMap<>();
        Part at(int index){
            if(index>=0&&index<models.size())return models.get(index);
            if((index&0xf0000000)!=CUSTOM)return models.get(0);
            Part cached=variants.get(index);
            if(cached!=null)return cached;
            int base=index&255,gb=(index>>>8)&0x1ffff,grade=(index>>>25)&7;
            if(base==0||base>=models.size()||grade>3)return models.get(0);
            Part factory=models.get(base);
            if(gb==0)gb=factory.gb;
            if(gb<factory.gb || gb>2L*factory.gb)return models.get(0);
            Part resolved=new Part(factory,index,gb,grade);
            variants.put(index,resolved);
            return resolved;
        }
        List<Part> models(){return models;}
        Part byId(String id){return byId.get(id.startsWith("odc:")?id:"odc:"+id);}
    }

    static Catalog catalog(){return BalanceCatalog.current().parts;}
    static List<Part> models(){return catalog().models;}
    static Part at(int index){return catalog().at(index);}
    static Part byId(String id){return catalog().byId(id);}

    boolean electronic(){return criticalC>0;}
    boolean liquidCooling(){return cooling==ChassisSpec.Cooling.LIQUID;}
    String socketName(){return socketLabel;}
    String memoryName(){return memoryLabel;}
    String pcieName(){return pcieLabel;}
    int onboardNicMbps(){return onboardNic;}

    private static String compatibilityName(String file,String id){
        BalanceData data=BalanceCatalog.current().data;
        return data.ids(file).contains(id)?data.row(file,id).text("name"):id;
    }
    static String socketName(String id){return compatibilityName(SOCKETS,id);}
    static String memoryName(String id){return compatibilityName(MEMORY_TYPES,id);}
    String[] details(){
        String info;
        switch(kind){
            case BOARD:info=socketName()+"  "+memoryName()+"  "+pcieName()+"\n"+sockets+" CPU   "+ramSlots+" DIMM   "+pciSlots+" PCIe\n"+m2Slots+" M.2   "+sataSlots+" SATA";break;
            case CPU:info=socketName()+"  "+memoryName()+"\n"+cores+" cores   "+mhz/1000.0+" GHz";break;
            case RAM:info=memoryName()+"   "+gb+" GB   "+mhz+" MHz";break;
            case GPU:info=chips+" GPU \u00d7 "+gb+" GB VRAM   "+mhz+" MHz\n"+pcieName()+"   "+width+" slots";break;
            case NIC:info=mbps/1000.0+" Gbit/s   "+pcieName();break;
            case PSU:info=watts+" W | "+efficiency+"%";break;
            case FAN:info=conductance+" W/K";break;
            case CPU_COOLER:case GPU_COOLER:info=cooling+" | "+coolingWatts+" W thermal | "+(Math.round(resistance*10000)/10000.0)+" K/W";break;
            default:info=storageInterfaceName+"   "+gb+" GB   "+speed+" MB/s";
        }
        return ("T"+tier+"  |  "+kind+"\n"+info+(kind==Kind.PSU?"":"\n"+watts+" W")).split("\n");
    }
}
