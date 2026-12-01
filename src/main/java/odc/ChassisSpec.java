package odc;

/** Stable item IDs and physical constraints independent of rack height. */
enum ChassisSpec {
    BASIC_1("chassis_1u",1),
    COMPACT_1("chassis_1u_compact",1),
    COMPUTE_1("chassis_1u_compute",1),
    BASIC_2("chassis_2u",2),
    COMPACT_2("chassis_2u_compact",2),
    COMPUTE_2("chassis_2u_compute",2),
    BASIC_4("chassis_4u",4),
    STORAGE_4("chassis_4u_storage",4),
    GPU_4("chassis_4u_gpu",4);
    enum Cooling { PASSIVE, FLAT, TOWER, LIQUID }
    final String id;
    final int units;
    ChassisSpec(String id,int units){this.id=id;this.units=units;}
    private Infrastructure.Chassis spec(){return Infrastructure.current().chassis(this);}
    int pcieSlots(){return spec().pcieSlots;}
    int psuSlots(){return spec().psuSlots;}
    int fanSlots(){return spec().fanSlots;}
    int maxSockets(){return spec().maxSockets;}
    boolean liquid(){return supports(Cooling.LIQUID);}
    String frontPanel(boolean ready) {
        if (this == legacy(units)) return "server_" + units + (ready ? "_ready" : "_empty");
        return id + (ready ? "_front" : "_front_empty");
    }
    boolean supports(Part board){return board.kind==Part.Kind.BOARD&&board.sockets<=maxSockets();}
    boolean supports(Cooling cooling){return cooling!=null&&(spec().coolingMask&(1<<cooling.ordinal()))!=0;}
    static ChassisSpec legacy(int units){return units==1?BASIC_1:units==2?BASIC_2:units==4?BASIC_4:null;}
    static ChassisSpec byId(String id){for(ChassisSpec model:values())if(model.id.equals(id))return model;return null;}
}
