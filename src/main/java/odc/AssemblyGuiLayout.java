package odc;

/** Virtual screen dimensions keep GuiContainer drawing and vanilla input in
 * the same coordinate system without changing the user's global GUI scale. */
final class AssemblyGuiLayout {
    static final int WIDTH=300, MACHINE_HEIGHT=220, INVENTORY_X=62, INVENTORY_Y=222;
    static final int INVENTORY_WIDTH=176, INVENTORY_HEIGHT=96, HEIGHT=INVENTORY_Y+INVENTORY_HEIGHT;
    static final int MARGIN=6;
    final int width,height;
    AssemblyGuiLayout(int availableWidth,int availableHeight){
        int w=Math.max(1,availableWidth),h=Math.max(1,availableHeight);
        double factor=Math.max(1,Math.max((WIDTH+2.0*MARGIN)/w,(HEIGHT+2.0*MARGIN)/h));
        width=(int)Math.ceil(w*factor);height=(int)Math.ceil(h*factor);
    }
    // The geometry is shared by actual container slots, drawing and tooltips.
    static final int BOARD_X=5, BOARD_Y=24, BOARD_W=164, BOARD_H=156;
    static final int DRIVE_X=173, DRIVE_Y=24, DRIVE_W=122, DRIVE_H=104;
    static final int FAN_X=173, FAN_Y=131, FAN_W=122, FAN_H=49;
    static final int STATUS_X=5, STATUS_Y=183, STATUS_W=290, STATUS_H=34;
    static final int CHASSIS_X=12, CHASSIS_Y=42;
    static int partX(int i){
        if(i>=ServerSpec.FAN)return 180+(i-ServerSpec.FAN)%4*18;
        if(i>=ServerSpec.GPU_COOLER)return 12+(i-ServerSpec.GPU_COOLER)*18;
        if(i>=ServerSpec.CPU_COOLER)return i==ServerSpec.CPU_COOLER?104:130;
        if(i==ServerSpec.BOARD)return 54;
        if(i==ServerSpec.CPU)return 104;
        if(i==ServerSpec.CPU2)return 130;
        if(i<ServerSpec.SATA)return 12+(i-ServerSpec.RAM)*18;
        if(i<ServerSpec.NVME)return 180+(i-ServerSpec.SATA)%6*18;
        if(i<ServerSpec.PCIE)return 180+(i-ServerSpec.NVME)*18;
        if(i<ServerSpec.PSU)return 12+(i-ServerSpec.PCIE)*18;
        return 180+(i-ServerSpec.PSU)*18;
    }
    static int partY(int i){
        if(i>=ServerSpec.FAN)return 145+(i-ServerSpec.FAN)/4*18;
        if(i>=ServerSpec.GPU_COOLER)return 155;
        if(i>=ServerSpec.CPU_COOLER)return 63;
        if(i<=ServerSpec.CPU||i==ServerSpec.CPU2)return 42;
        if(i<ServerSpec.SATA)return 94;
        if(i<ServerSpec.NVME)return 63+(i-ServerSpec.SATA)/6*18;
        if(i<ServerSpec.PCIE)return 32;
        if(i<ServerSpec.PSU)return 124;
        return 109;
    }
    static int playerX(int column){return INVENTORY_X+8+column*18;}
    static int playerY(int row){return INVENTORY_Y+14+row*18;}
    static int hotbarY(){return INVENTORY_Y+72;}
}
