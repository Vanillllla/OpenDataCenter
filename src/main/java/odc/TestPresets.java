package odc;
import static odc.ServerSpec.*;

/** Ordinary editable hardware, no special thermal or task privileges. */
final class TestPresets {
    static final class Preset {
        final String name; final ChassisSpec chassis; final int[] parts=new int[COUNT];
        private boolean incompatible;
        Preset(String name,ChassisSpec chassis){this.name=name;this.chassis=chassis;}
        Preset put(int slot,String id){
            Part found=Part.byId(id);
            if(found==null||!accepts(chassis,parts,slot,found))incompatible=true;
            else parts[slot]=found.index;
            return this;
        }
        Preset fill(int first,int count,String id){for(int i=0;i<count;i++)put(first+i,id);return this;}
    }
    static Preset[] create(){
        Preset[] available={
            new Preset("1u_cpu",ChassisSpec.BASIC_1)
                .put(BOARD,"board_asbrick_h81_s").put(CPU,"cpu_introll_corex_4770")
                .fill(RAM,2,"ram_susung_server_16").put(SATA,"ssd_kingstoned_a500")
                .put(PCIE,"nic_faketek_g1000").put(PSU,"psu_aerohot_vx500")
                .put(CPU_COOLER,"cpu_cooler_flat_turbo").fill(FAN,4,"fan_breeze_turbo"),
            new Preset("1u_gpu",ChassisSpec.COMPUTE_1)
                .put(BOARD,"board_asbrick_x99_pro").put(CPU,"cpu_introll_zeon_2630_v4")
                .fill(RAM,2,"ram_kingstoned_fury_32").put(NVME,"nvme_susung_980_evo")
                .put(PCIE,"gpu_novideo_teslo_p4").put(PCIE+1,"nic_faketek_g1000")
                .put(PSU,"psu_corserror_rm750_gold").put(CPU_COOLER,"cpu_cooler_flat_turbo").fill(FAN,8,"fan_breeze_turbo"),
            new Preset("2u_cpu",ChassisSpec.COMPUTE_2)
                .put(BOARD,"board_supermacro_x612_dual").put(CPU,"cpu_introll_zeon_2630_v4").put(CPU2,"cpu_introll_zeon_2630_v4")
                .fill(RAM,4,"ram_susung_enterprise_64").put(NVME,"nvme_susung_990_pro")
                .put(PSU,"psu_corserror_rm750_gold").fill(CPU_COOLER,2,"cpu_cooler_flat_turbo").fill(FAN,8,"fan_breeze_turbo"),
            new Preset("2u_gpu",ChassisSpec.BASIC_2)
                .put(BOARD,"board_asbrick_x99_pro").put(CPU,"cpu_introll_zeon_2680_v4")
                .fill(RAM,4,"ram_kingstoned_fury_32").put(NVME,"nvme_susung_990_pro")
                .fill(PCIE,2,"gpu_novideo_teslo_t4").put(PCIE+2,"nic_introll_ethernet_x550")
                .fill(PSU,2,"psu_corserror_rm750_gold").put(CPU_COOLER,"cpu_cooler_flat_turbo").fill(FAN,4,"fan_breeze_turbo"),
            new Preset("4u_storage",ChassisSpec.STORAGE_4)
                .put(BOARD,"board_supermacro_x612_dual").put(CPU,"cpu_introll_zeon_2630_v4").put(CPU2,"cpu_introll_zeon_2630_v4")
                .fill(RAM,4,"ram_susung_enterprise_64").fill(SATA,4,"hdd_seabait_ironwolf_8")
                .fill(SATA+4,2,"ssd_susung_870_pro").put(NVME,"nvme_susung_990_pro")
                .put(PCIE,"nic_introll_ethernet_x550").fill(PSU,2,"psu_supermacro_1500_titanium")
                .fill(CPU_COOLER,2,"cpu_cooler_tower_titan").fill(FAN,6,"fan_breeze_turbo"),
            new Preset("4u_gpu",ChassisSpec.GPU_4)
                .put(BOARD,"board_asbrick_rack_ep2c612_ws").put(CPU,"cpu_introll_zeon_2696_v4").put(CPU2,"cpu_introll_zeon_2696_v4")
                .fill(RAM,4,"ram_susung_enterprise_64").put(NVME,"nvme_susung_990_pro")
                .fill(PCIE,4,"gpu_novideo_teslo_t4").put(PCIE+4,"nic_melonox_connect_25")
                .fill(PSU,2,"psu_supermacro_1200_platinum").fill(CPU_COOLER,2,"cpu_cooler_tower_titan").fill(FAN,8,"fan_breeze_turbo")
        };
        return java.util.Arrays.stream(available).filter(p->!p.incompatible&&state(p.chassis,p.parts)==READY).toArray(Preset[]::new);
    }
}
