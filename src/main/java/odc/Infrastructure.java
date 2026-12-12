package odc;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Typed, read-only simulation and infrastructure values built before use. */
final class Infrastructure {
    private static final String PREFIX="infrastructure/";
    static final String POWER_FILE="simulation/power.json", THERMAL_FILE="simulation/thermal.json",
        TRANSFORMERS=PREFIX+"transformers.json", CREATIVE=PREFIX+"creative_power.json";
    static final String[] PATCH_IDS={"ethernet_patch","ethernet_patch_t2","ethernet_patch_t3"};
    private final Chassis[] chassis;
    private final SwitchLimits.Model[] switches;
    private final Network[] network;
    private final int[] patchMbps, transformerWatts, chillerThermal, chillerElectrical;
    final int dataosWatts, singleRackUnits, combinedRackUnits, creativeBatteryWatts, testRackWatts;
    final Power power;
    final Thermal thermal;

    static final class Chassis {
        final int pcieSlots,psuSlots,fanSlots,maxSockets;
        final int coolingMask;
        Chassis(ChassisSpec model,BalanceData.Row row){
            pcieSlots=row.integer("pcieSlots");psuSlots=row.integer("psuSlots");
            fanSlots=row.integer("fanSlots");maxSockets=row.integer("maxCpuSockets");
            if(row.integer("units")!=model.units)throw row.error("units","height belongs to the item geometry");
            if(psuSlots>model.units)throw row.error("psuSlots","exceeds the physical PSU positions");
            if(row.flag("towerCoolers")&&model.units!=4)throw row.error("towerCoolers","requires a 4U chassis");
            coolingMask=(row.flag("passiveCoolers")?1:0)|(row.flag("flatCoolers")?2:0)|
                (row.flag("towerCoolers")?4:0)|(row.flag("liquidCooling")?8:0);
        }
    }

    static final class Network {
        final int mbps,watts;
        Network(BalanceData.Row row){mbps=row.integer("bandwidthMbps");watts=row.integer("ratedWatts");}
    }

    static final class Power {
        final int idlePercent,heMilliJoules,feMilliJoules,fluctuationPercent,externalShortfallWindows;
        Power(BalanceData.Row row){
            idlePercent=row.integer("cpuGpuIdlePercent");heMilliJoules=row.integer("heMilliJoulesPerUnit");
            feMilliJoules=row.integer("feMilliJoulesPerUnit");fluctuationPercent=row.integer("powerFluctuationPercent");
            externalShortfallWindows=row.integer("externalShortfallWindows");
        }
    }

    static final class Thermal {
        final double ambient,caseConductance,airCapacityPerU,internalCapacity,internalActive,internalPassive,internalAirflowFraction;
        final double bareCpu,bareGpu,liquidLeak,unpoweredCooler,unpoweredMultiplier;
        final double liquidBaseCapacity,liquidEndpointCapacity,liquidRejection,liquidRetention;
        final int failurePercent,restartMargin;
        Thermal(BalanceData.Row row){
            ambient=row.number("ambientTemperatureC");caseConductance=row.number("baseCaseConductanceWPerK");
            airCapacityPerU=row.number("airHeatCapacityJPerKPerU");internalCapacity=row.number("internalHeatCapacityJPerK");
            internalActive=row.number("internalActiveConductanceWPerK");internalPassive=row.number("internalPassiveConductanceWPerK");
            internalAirflowFraction=row.number("internalAirflowFraction");bareCpu=row.number("bareCpuResistanceKPerW");
            bareGpu=row.number("bareGpuResistanceKPerW");liquidLeak=row.number("liquidLeakResistanceKPerW");
            unpoweredCooler=row.number("unpoweredCoolerResistanceKPerW");unpoweredMultiplier=row.number("unpoweredCoolerResistanceFactor");
            liquidBaseCapacity=row.number("liquidBaseHeatCapacityJPerK");liquidEndpointCapacity=row.number("liquidEndpointHeatCapacityJPerK");
            liquidRejection=row.number("liquidHeatRejectionFraction");liquidRetention=row.number("liquidPassiveRetentionFraction");
            failurePercent=row.integer("failurePercent");restartMargin=row.integer("restartMarginC");
        }
    }

    Infrastructure(BalanceData data){
        power=new Power(only(data,POWER_FILE,"power"));
        thermal=new Thermal(only(data,THERMAL_FILE,"thermal"));
        chassis=new Chassis[ChassisSpec.values().length];
        String[] chassisIds=new String[chassis.length];
        for(ChassisSpec model:ChassisSpec.values()){
            chassisIds[model.ordinal()]=model.id;
            chassis[model.ordinal()]=new Chassis(model,data.row(PREFIX+"chassis.json","odc:"+model.id));
        }
        requireIds(data,PREFIX+"chassis.json",chassisIds);
        switches=new SwitchLimits.Model[SwitchLimits.count()+1];
        String[] switchIds=new String[SwitchLimits.count()];
        for(int i=1;i<switches.length;i++){
            String id=SwitchLimits.id(i);
            switchIds[i-1]=id;
            BalanceData.Row row=data.row(PREFIX+"switches.json","odc:"+id);
            if(row.integer("legacyIndex")!=i)throw row.error("legacyIndex","index belongs to the switch identity");
            int ports=row.integer("ports"),total=row.integer("bandwidthMbps");
            if(ports!=SwitchLimits.physicalPorts(i))throw row.error("ports","port count belongs to the switch geometry");
            switches[i]=new SwitchLimits.Model(id,ports,total,row.integer("ratedWatts"));
        }
        requireIds(data,PREFIX+"switches.json",switchIds);
        network=new Network[NetworkEquipment.values().length];
        String[] networkIds=new String[network.length];
        for(NetworkEquipment model:NetworkEquipment.values()){
            networkIds[model.ordinal()]=model.id;
            network[model.ordinal()]=new Network(data.row(PREFIX+"wan_equipment.json","odc:"+model.id));
        }
        requireIds(data,PREFIX+"wan_equipment.json",networkIds);
        dataosWatts=only(data,PREFIX+"dataos.json","computer").integer("ratedWatts");
        requireIds(data,PREFIX+"racks.json","rack","rack_glass","test_rack");
        BalanceData.Row rack=data.row(PREFIX+"racks.json","odc:rack");
        singleRackUnits=rack.integer("singleUnits");combinedRackUnits=rack.integer("combinedUnits");
        requireIds(data,CREATIVE,"creative_battery","test_rack");
        creativeBatteryWatts=data.row(CREATIVE,"odc:creative_battery").integer("outputWatts");
        testRackWatts=data.row(CREATIVE,"odc:test_rack").integer("outputWatts");
        String patches=PREFIX+"patch_cables.json";
        requireIds(data,patches,PATCH_IDS);
        patchMbps=new int[PATCH_IDS.length+1];
        for(int i=1;i<patchMbps.length;i++){
            BalanceData.Row row=data.row(patches,"odc:"+PATCH_IDS[i-1]);
            if(row.integer("tier")!=i)throw row.error("tier","tier belongs to the cable identity");
            patchMbps[i]=row.integer("bandwidthMbps");
            if(patchMbps[i]<=patchMbps[i-1])throw row.error("bandwidthMbps","must be faster than the preceding cable tier");
        }
        String chillers=PREFIX+"chillers.json";
        requireIds(data,TRANSFORMERS,"transformer_t1","transformer_t2","transformer_t3");
        requireIds(data,chillers,"liquid_chiller_t1","liquid_chiller_t2","liquid_chiller_t3");
        transformerWatts=new int[3];chillerThermal=new int[3];chillerElectrical=new int[3];
        for(int i=0;i<3;i++){
            transformerWatts[i]=data.row(TRANSFORMERS,"odc:transformer_t"+(i+1)).integer("outputWatts");
            BalanceData.Row chiller=data.row(chillers,"odc:liquid_chiller_t"+(i+1));
            chillerThermal[i]=chiller.integer("coolingCapacityWatts");chillerElectrical[i]=chiller.integer("ratedWatts");
        }
        requireIds(data,PREFIX+"cables.json","data_cable","fiber_cable","power_cable","power_relay","liquid_pipe");
        requireIds(data,PREFIX+"other_equipment.json","workbench","raised_floor","wall_panel","liquid_manifold","precision_chip","laptop","crypto_key","pool_configurator",
            "repair_meter","repair_iron","repair_air","repair_heater","repair_mechanic",
            "repair_cleaner","repair_capacitor","repair_mosfet","repair_fuse","repair_socket",
            "repair_vram","repair_regulator","repair_chipset","repair_dram","repair_disk_ic",
            "repair_nand","repair_nic_ic","repair_fan","repair_bearing","repair_motor",
            "repair_mount","repair_pipe","repair_seal","repair_bench",
            "telecom_tower_section_0","telecom_tower_section_1","telecom_tower_section_2","telecom_tower_section_3","telecom_tower_section_4");
    }
    static BalanceData.Row only(BalanceData data,String file,String id){
        requireIds(data,file,id);
        return data.row(file,"odc:"+id);
    }
    static void requireIds(BalanceData data,String file,String... ids){
        Set<String> expected=new HashSet<>();
        for(String id:ids)expected.add("odc:"+id);
        if(!data.ids(file).equals(expected))throw BalanceData.invalid(file,"expected IDs "+Arrays.toString(ids));
    }
    Chassis chassis(ChassisSpec model){return chassis[model.ordinal()];}
    Network network(NetworkEquipment model){return network[model.ordinal()];}
    SwitchLimits.Model switchModel(int tier){return switches[tier];}
    int patchMbps(int tier){return tier>0&&tier<patchMbps.length?patchMbps[tier]:0;}
    int transformerWatts(int tier){return transformerWatts[TransformerCore.tierIndex(tier)];}
    int chillerThermal(int tier){return chillerThermal[tier-1];}
    int chillerElectrical(int tier){return chillerElectrical[tier-1];}
    static Infrastructure current(){return BalanceCatalog.current().infrastructure;}
}
