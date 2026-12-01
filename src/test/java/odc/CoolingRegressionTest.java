package odc;

import java.util.Arrays;

/** Client-independent geometry, malformed hardware and bounded monitor tests. */
public final class CoolingRegressionTest {
    private static int checks;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    private static int model(String name){return ServerSpecTest.model(name);}
    private static void mesh(RackPowerMesh.Face[] faces,double minY,double maxY){
        for(RackPowerMesh.Face f:faces){
            check(f.material==0||f.material==1,"supply/return material");
            check(f.vertices.length==4,"quad");
            for(double[] p:f.vertices){
                check(Double.isFinite(p[0])&&Double.isFinite(p[1])&&Double.isFinite(p[2]),"finite vertex");
                check(p[0]>=0&&p[0]<.5&&p[1]>=minY-1e-9&&p[1]<=maxY+1e-9&&p[2]>.90&&p[2]<1,"rear left, outside PDU and front LAN");
                for(int facing=0;facing<4;facing++){
                    double[] q=RackLayout.Door.local(p[0],p[1],p[2],facing);
                    check(q[0]>=-1e-9&&q[0]<=1+1e-9&&q[2]>=-1e-9&&q[2]<=1+1e-9,"rotated bounds");
                }
            }
            double[] a=f.vertices[0],b=f.vertices[1],c=f.vertices[2];
            double x=(b[1]-a[1])*(c[2]-a[2])-(b[2]-a[2])*(c[1]-a[1]);
            double y=(b[2]-a[2])*(c[0]-a[0])-(b[0]-a[0])*(c[2]-a[2]);
            double z=(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]);
            check(x*x+y*y+z*z>1e-16,"nondegenerate");
        }
    }
    public static void main(String[] args){
        // The hint must agree with the same boot and network checks as the action.
        for(int reason=ServerSpec.NO_BOARD;reason<=ServerSpec.BROKEN;reason++){
            check(DeviceHints.start(reason,true,false)==reason,"hardware reason takes precedence");
            check(DeviceHints.powerKey(reason).equals("gui.odc.boot."+reason),"localized hardware reason");
        }
        check(DeviceHints.start(ServerSpec.READY,true,true)==DeviceHints.PENDING_THERMAL,"pending thermal state");
        check(DeviceHints.start(ServerSpec.READY,false,false)==DeviceHints.HOT,"cooldown");
        check(DeviceHints.start(ServerSpec.READY,false,true)==DeviceHints.OK,"ready");
        check(DeviceHints.power(DeviceHints.OK,false,0)==DeviceHints.NO_GRID,"grid unavailable");
        check(DeviceHints.power(DeviceHints.OK,true,ComputeEngine.PSU_OVERLOAD)==DeviceHints.PSU_OVERLOAD,"PSU overload");
        check(DeviceHints.link(0,0,false,false,true,1)==DeviceHints.NO_NIC,"no network adapter");
        check(DeviceHints.link(0,1000,false,false,true,1)==DeviceHints.BROKEN_NIC,"damaged network adapter");
        check(DeviceHints.link(1000,1000,true,false,true,1)==DeviceHints.ALREADY_LINKED,"already connected");
        check(DeviceHints.link(1000,1000,false,true,true,1)==DeviceHints.PORT_BUSY,"busy port");
        check(DeviceHints.link(1000,1000,false,false,true,0)==DeviceHints.NO_CABLE,"missing cable");
        check(DeviceHints.link(1000,1000,false,false,false,1)==DeviceHints.INVALID_PORT,"invalid port");
        check(DeviceHints.link(1000,1000,false,false,true,1)==DeviceHints.OK,"valid link");
        // Include the chassis and all 53 part slots; the +/-1 hitbox margin
        // used by GuiContainer must not overlap adjacent targets.
        int[][] workbenchSlots=new int[ServerSpec.COUNT+1][2];
        workbenchSlots[0]=new int[]{AssemblyGuiLayout.CHASSIS_X,AssemblyGuiLayout.CHASSIS_Y};
        for(int i=0;i<ServerSpec.COUNT;i++){
            workbenchSlots[i+1]=new int[]{AssemblyGuiLayout.partX(i),AssemblyGuiLayout.partY(i)};
            int x=workbenchSlots[i+1][0],y=workbenchSlots[i+1][1];
            boolean right=i>=ServerSpec.SATA&&i<ServerSpec.PCIE||i>=ServerSpec.PSU&&i<ServerSpec.CPU2;
            int sx=i>=ServerSpec.FAN?AssemblyGuiLayout.FAN_X:right?AssemblyGuiLayout.DRIVE_X:AssemblyGuiLayout.BOARD_X;
            int sy=i>=ServerSpec.FAN?AssemblyGuiLayout.FAN_Y:right?AssemblyGuiLayout.DRIVE_Y:AssemblyGuiLayout.BOARD_Y;
            int sw=i>=ServerSpec.FAN?AssemblyGuiLayout.FAN_W:right?AssemblyGuiLayout.DRIVE_W:AssemblyGuiLayout.BOARD_W;
            int sh=i>=ServerSpec.FAN?AssemblyGuiLayout.FAN_H:right?AssemblyGuiLayout.DRIVE_H:AssemblyGuiLayout.BOARD_H;
            check(x-1>=sx&&y-1>=sy&&x+17<=sx+sw&&y+17<=sy+sh,"part within section "+i);
        }
        for(int i=0;i<workbenchSlots.length;i++)for(int k=0;k<i;k++)
            check(Math.abs(workbenchSlots[i][0]-workbenchSlots[k][0])>=18||Math.abs(workbenchSlots[i][1]-workbenchSlots[k][1])>=18,"disjoint workbench hitboxes "+i+"/"+k);
        check(AssemblyGuiLayout.partY(ServerSpec.FAN+7)+17<AssemblyGuiLayout.STATUS_Y,"fans above status");
        check(AssemblyGuiLayout.STATUS_Y+AssemblyGuiLayout.STATUS_H<AssemblyGuiLayout.INVENTORY_Y,"status above vanilla inventory");
        WorkbenchDrag drag=new WorkbenchDrag();
        check(!drag.begin(2,1,false),"middle drag restricted to creative");
        check(drag.begin(1,4,false),"right drag starts");
        check(drag.add(8,90)&&drag.add(4,90)&&drag.add(4,90)&&drag.add(2,90)&&drag.add(3,90),"deduplicated visits");
        check(!drag.add(5,90)&&!drag.add(-1,90)&&!drag.add(90,90),"bounded selection");
        check(Arrays.equals(drag.slots(),new int[]{2,3,4,8}),"stable commit order");
        check(drag.amount(1,4)==1&&drag.amount(1,0)==0,"right drag debit");
        check(drag.begin(0,9,false)&&drag.add(2,90)&&drag.add(3,90)&&drag.add(4,90),"left drag starts");
        check(drag.amount(64,9)==3&&drag.amount(1,9)==1,"left drag split clamped to slot");
        check(drag.amount(64,2)==2,"no overdraw");
        check(drag.begin(2,1,true)&&drag.add(3,90)&&drag.add(5,90)&&drag.add(9,90),"creative drag beyond cursor count");
        check(drag.amount(1,0)==1&&drag.amount(64,0)==64,"creative fill");
        check(!drag.active(1,1)&&!drag.active(2,2),"mode/count mismatch");
        drag.reset();check(drag.slots().length==0&&drag.amount(1,1)==0&&!drag.active(2,1),"drag reset");
        // Simulate a two-slot PCIe card dragged over adjacent physical positions:
        // only the accepted slots debit the cursor.
        int[] config=ServerSpecTest.minimal();
        config[ServerSpec.PCIE]=0;config[ServerSpec.PCIE+1]=0;
        int gpu=model("NoVideo GTX 1060");
        drag.begin(1,2,false);drag.add(ServerSpec.PCIE,ServerSpec.COUNT);drag.add(ServerSpec.PCIE+1,ServerSpec.COUNT);
        int dragRemaining=2;
        for(int slot:drag.slots())if(ServerSpec.accepts(ChassisSpec.BASIC_4,config,slot,Part.at(gpu))){
            config[slot]=gpu;dragRemaining-=drag.amount(1,dragRemaining);
        }
        check(dragRemaining==1&&config[ServerSpec.PCIE]==gpu&&config[ServerSpec.PCIE+1]==0,"overlapping PCIe drag debits only accepted card");
        int[] presetSizes=new int[5];
        for(TestPresets.Preset preset:TestPresets.create()){
            int[] parts=preset.parts;int nominal=ServerSpec.maxInputWatts(parts);
            presetSizes[preset.chassis.units]++;
            check(ServerSpec.state(preset.chassis,parts)==ServerSpec.READY,preset.name+" valid hardware");
            check(nominal>0&&ServerSpec.drawWatts(parts)*1.1<ServerSpec.psu(parts),preset.name+" PSU reserve");
            check(ServerSpec.nic(parts)>0,preset.name+" LAN");
            ThermalProfile profile=ServerSpec.thermalProfile(preset.chassis,parts);
            check(profile.liquidRatedWatts==0,preset.name+" self-contained air cooling");
            int[] dc=new int[ServerSpec.COUNT];
            for(int i=0;i<dc.length;i++)dc[i]=profile.nominalWatts(i);
            ThermalEngine.State thermal=new ThermalEngine.State(profile,25);
            for(int i=0;i<3600;i++){
                thermal.step(dc,nominal,nominal*1.1,25,null);
                check(ThermalProtection.exceeded(thermal)==null,preset.name+" sustained full load");
            }
            check(ThermalProtection.cooled(thermal),preset.name+" thermal reserve");
            check(nominal*18<Infrastructure.current().testRackWatts,preset.name+" test rack power headroom");
        }
        check(presetSizes[1]==2&&presetSizes[2]==2&&presetSizes[4]==2,"two test presets per size");
        for(int w:new int[]{160,213,320,384,427,640,854,1280,1920})for(int h:new int[]{120,180,240,270,300,360,480,720,1080}){
            AssemblyGuiLayout l=new AssemblyGuiLayout(w,h);
            check(l.width>=AssemblyGuiLayout.WIDTH+12&&l.height>=AssemblyGuiLayout.HEIGHT+12,"whole workbench fits virtual viewport");
            check(l.width>=w&&l.height>=h,"never enlarge UI");
            if(w>=AssemblyGuiLayout.WIDTH+12&&h>=AssemblyGuiLayout.HEIGHT+12)check(l.width==w&&l.height==h,"native scale when fits");
            int left=(l.width-AssemblyGuiLayout.WIDTH)/2,top=(l.height-AssemblyGuiLayout.HEIGHT)/2;
            for(int c=0;c<9;c++)for(int row=0;row<4;row++){
                int x=left+AssemblyGuiLayout.playerX(c),y=top+(row==3?AssemblyGuiLayout.hotbarY():AssemblyGuiLayout.playerY(row));
                double dx=x*w/(double)l.width,dy=y*h/(double)l.height;
                check(dx>=0&&dy>=0&&(x+16)*w/(double)l.width<=w&&(y+16)*h/(double)l.height<=h,"visible player slot");
                check(Math.abs(dx*l.width/w-x)<1e-8&&Math.abs(dy*l.height/h-y)<1e-8,"inverse mapping");
            }
        }
        check(AssemblyGuiLayout.playerY(0)-1>AssemblyGuiLayout.MACHINE_HEIGHT&&AssemblyGuiLayout.hotbarY()+17<=AssemblyGuiLayout.HEIGHT,"inventory separated and hotbar inside");
        CoolingUiState.History h=new CoolingUiState.History();
        for(int i=0;i<500;i++){h.sample(i*20L,1,i,i+1);h.sample(i*20L+5,1,999,999);}
        int[] a=h.values(false),b=h.values(true);
        check(a.length==120&&b.length==120&&a[0]==380&&a[119]==499&&b[119]==500,"ring, order, rate");
        h.sample(10000,2,3,4);check(Arrays.equals(h.values(false),new int[]{3}),"scope reset");
        h.sample(10080,2,5,6);check(Arrays.equals(h.values(true),new int[]{6}),"gap reset");
        h.reset();check(h.values(false).length==0,"empty reset");
        for(int n:new int[]{0,1,32,33,128,9999})for(int offset:new int[]{-1,0,5,31,32,127,9998,Integer.MAX_VALUE}){
            int start=CoolingUiState.start(offset,n);
            check(start>=0&&start<=Math.max(0,n-1),"clamp offset");
            int count=0;for(int i=start;i<n&&i-start<CoolingUiState.PAGE;i++)if(CoolingUiState.inPage(i,start))count++;
            check(count==Math.min(CoolingUiState.PAGE,Math.max(0,n-start)),"bounded exact page");
        }
        for(int e=0;e<=12;e++){
            int y=CoolingUiState.rowsTop(e);
            check(CoolingUiState.offset(y-1,e)==0&&CoolingUiState.offset(y+22*20,e)==20,"page scroll geometry");
        }
        for(int cap:new int[]{4,9}){
            double height=cap==9?2:1;
            RackPowerMesh.Face[] rail=RackCoolingMesh.rail(cap);
            check(rail==RackCoolingMesh.rail(cap)&&rail.length==12,"cached paired rail");mesh(rail,0,height);
            for(int u:new int[]{1,2,4})for(int bay=0;bay+u<=cap;bay++){
                RackPowerMesh.Face[] hoses=RackCoolingMesh.hoses(cap,bay,u);
                check(hoses==RackCoolingMesh.hoses(cap,bay,u)&&hoses.length<=36,"cached bounded hose batch");
                double pitch=RackPowerMesh.pitch(cap);
                mesh(hoses,.0625+bay*pitch+.012,.0625+(bay+u)*pitch-.012);
                double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
                for(RackPowerMesh.Face f:hoses)for(double[] p:f.vertices){if(f.material==0)hi=Math.max(hi,p[1]);else lo=Math.min(lo,p[1]);}
                check(hi<lo,"supply and return separated");
            }
        }
        int[] parts=ServerSpecTest.minimal();
        parts[ServerSpec.CPU_COOLER]=model("Hydro CPU 300");
        check(RackCoolingMesh.connected(ChassisSpec.GPU_4,parts),"waterblock and supported chassis");
        check(!RackCoolingMesh.connected(ChassisSpec.BASIC_1,parts),"dry chassis");
        check(ServerSpec.thermalProfile(ChassisSpec.BASIC_1,parts).liquidRatedWatts==0,"incompatible coolant cannot grant cooling");
        parts[ServerSpec.CPU]=0;
        check(!RackCoolingMesh.connected(ChassisSpec.GPU_4,parts),"orphan cooler does not connect");
        check(ServerSpec.thermalProfile(ChassisSpec.GPU_4,parts).liquidRatedWatts==0,"orphan coolant ignored");
        parts[ServerSpec.FAN+7]=model("Breeze Turbo");
        check(ServerSpec.thermalProfile(ChassisSpec.BASIC_1,parts).airConductance==2,"out of range fan ignored");
        System.out.println("CoolingRegression: "+checks+" checks passed");
    }
}
