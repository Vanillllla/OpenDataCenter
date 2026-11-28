package odc;

/** Shared, language-independent diagnostic codes; no world or client access. */
final class DeviceHints {
    static final int OK=0, PENDING_THERMAL=20, HOT=21, NO_GRID=22, PSU_OVERLOAD=23;
    static final int NO_NIC=1, BROKEN_NIC=2, ALREADY_LINKED=3, PORT_BUSY=4, NO_CABLE=5, INVALID_PORT=6;
    static int start(int hardware,boolean pending,boolean cooled){
        if(hardware!=ServerSpec.READY)return hardware;
        if(pending)return PENDING_THERMAL;
        return cooled?OK:HOT;
    }
    static int power(int start,boolean fed,int fault){
        if(start!=OK)return start;
        if(!fed)return NO_GRID;
        if(fault==ComputeEngine.PSU_OVERLOAD)return PSU_OVERLOAD;
        return OK;
    }
    static int link(int nic,int physicalNic,boolean linked,boolean busy,boolean portValid,int cables){
        if(nic<=0)return physicalNic>0?BROKEN_NIC:NO_NIC;
        if(linked)return ALREADY_LINKED;
        if(!portValid)return INVALID_PORT;
        if(busy)return PORT_BUSY;
        if(cables<=0)return NO_CABLE;
        return OK;
    }
    static String powerKey(int code){
        return code>=ServerSpec.NO_BOARD&&code<=ServerSpec.BROKEN?"gui.odc.boot."+code:"gui.odc.hint.power."+code;
    }
    static String linkKey(int code){return "gui.odc.hint.link."+code;}
}
