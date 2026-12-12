package odc;

import static odc.RepairCatalog.*;
import static odc.RepairGame.*;

/** Physical pointer traces shared with the real server-container regression. */
final class RepairGameTest {
    interface Driver { void input(int x,int y,int buttons); }

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    static void play(Tool tool,Element element,Action action,Driver driver){
        // Never feed progress or completion back to the menu. Use the same coordinates
        // a player would send, sampled at 10 Hz. The trace ends on the last input.
        RepairGame g=new RepairGame(tool,0,element,0,action);
        int[] view=new int[FIELDS];
        int sample=0,local=0;
        Stage previous=null;
        while(!g.complete()){
            check(++sample<400,"operation did not finish: "+tool+" "+element+" "+action);
            g.write(view,0);
            if((view[FLAGS]&RELEASE)!=0){
                driver.input(-1,-1,0);
                check(g.input(-1,-1,0,2L*sample),"release completed gesture");
                continue;
            }
            Stage stage=Stage.values()[view[PHASE]];
            if(stage!=previous){local=0;previous=stage;}
            int x=CX,y=CY,buttons=1;
            switch(stage){
                case PROBE:x=probeX(view[ZONES+1]<100?1:0);break;
                case SOLDER:{
                    int n=pads(element),i=n-1;
                    while(i>0&&view[ZONES+i]==100)i--;
                    x=padX(n,i);y=padY(n);break;
                }
                case REFLOW:
                    x+=local%4==0||local%4==3?-20:20;
                    y+=local%4<2?-18:18;
                    break;
                case TURN:{
                    double angle=Math.toRadians(30*local)*((view[FLAGS]&INSTALLING)==0?-1:1);
                    x=screwX(view[ZONES]<100?0:1)+(int)Math.round(15*Math.cos(angle));
                    y+=(int)Math.round(15*Math.sin(angle));
                    break;
                }
                case PRESS:break;
                case POLISH:{
                    int zone=0;
                    while(zone<5&&view[ZONES+zone]==100)zone++;
                    x=STRIP+zone*PITCH+PITCH/2;
                    y=EDGE+6+4*Math.abs(local%24-12);
                    break;
                }
                case REGULATE:
                    x=20+2*(71+view[PROGRESS]*14/100);
                    y=SLIDER;
                    break;
                case PLACE:
                    if(view[CONTROL]!=0){x=TRAY;buttons=2;break;}
                    x=TRAY-38*Math.min(3,local- (tool==Tool.AIR?1:0));
                    break;
                case LIFT:x=CX+38*Math.min(3,local);break;
                default:throw new AssertionError(stage);
            }
            driver.input(x,y,buttons);
            check(g.input(x,y,buttons,2L*sample),"valid sample");
            local++;
        }
        check(!g.input(CX,CY,1,2L*sample+2),"terminal operation cannot be replayed");
        g.write(view,0);
        check(view[PROGRESS]==100,"completion sync");
        int minimum=tool==Tool.METER?20:tool==Tool.AIR?150:tool==Tool.HEATER?200:tool==Tool.MECHANIC?60:96;
        check(2*sample>=minimum,"short operation: "+tool+" "+sample);
    }

    static void run(){
        Driver noop=(x,y,b)->{};
        play(Tool.METER,Element.CAPACITOR,Action.SCAN,noop);
        for(Element e:Element.values()){
            if(e.tool!=null)play(e.tool,e,Action.SERVICE,noop);
            if(e==Element.BASE)continue;
            Tool t=e==Element.CONTACTS?Tool.IRON:e==Element.PLATTER?Tool.MECHANIC:e.tool==Tool.HEATER?Tool.AIR:e.tool;
            play(t,e,Action.REMOVE,noop);
            play(t,e,Action.INSTALL,noop);
        }
        play(Tool.MECHANIC,Element.FAN,Action.OPEN,noop);
        play(Tool.MECHANIC,Element.FAN,Action.CLOSE,noop);

        int[] data=new int[FIELDS];
        RepairGame iron=new RepairGame(Tool.IRON,0,Element.CAPACITOR,0,Action.REMOVE);
        int pin=padX(2,0);
        check(!iron.input(-1,-1,1,1)&&!iron.input(W,0,1,1)&&!iron.input(pin,CY,3,1),"invalid sample");
        iron.input(pin,CY,1,2);
        check(!iron.input(pin,CY,1,2)&&!iron.input(pin,CY,1,1),"no same-tick or stale progress");
        iron.input(pin,CY,1,2000);
        iron.write(data,0);
        check(data[PROGRESS]==0,"no offline credit");

        RepairGame air=new RepairGame(Tool.AIR,0,Element.VRAM,0,Action.REMOVE);
        RepairGame cleaner=new RepairGame(Tool.CLEANER,0,Element.CONTACTS,0,Action.SERVICE);
        RepairGame screw=new RepairGame(Tool.MECHANIC,0,Element.FAN,0,Action.OPEN);
        RepairGame heater=new RepairGame(Tool.HEATER,0,Element.GPU_DIE,0,Action.SERVICE);
        for(int i=1;i<=200;i++){
            air.input(CX-15,CY-15,1,2L*i);
            cleaner.input(CX,CY,1,2L*i);
            double a=Math.toRadians(30*i);
            screw.input(screwX(0)+(int)Math.round(15*Math.cos(a)),CY+(int)Math.round(15*Math.sin(a)),1,2L*i);
            heater.input(220,SLIDER,1,2L*i);
        }
        air.write(data,0);
        check(data[PROGRESS]<30&&data[ZONES]==100&&data[ZONES+1]==0,"parked nozzle heats only one area");
        cleaner.write(data,0);
        check(data[PROGRESS]==0,"cleaner requires travel");
        screw.write(data,0);
        check(data[PROGRESS]==0,"clockwise does not unscrew");
        heater.write(data,0);
        check(data[PROGRESS]==0&&data[ZONES]>HIGH,"overheated, can retry without a die roll");

        RepairGame fit=new RepairGame(Tool.AIR,0,Element.VRAM,0,Action.INSTALL);
        fit.input(TRAY,CY,1,2);
        fit.input(CX,CY,1,8);
        fit.write(data,0);
        check(data[PHASE]==Stage.PLACE.ordinal()&&data[CONTROL]!=0,"misaligned mark");
        fit.input(TRAY,CY,2,10);
        fit.input(TRAY,CY,2,12);
        fit.input(CX,CY,1,14);
        fit.write(data,0);
        check(data[CONTROL]==0&&data[PROGRESS]==0,"one turn per right press, drag must start in cradle");
        fit.input(TRAY,CY,1,16);
        fit.input(-1,-1,0,18);
        fit.input(CX,CY,1,20);
        fit.write(data,0);
        check(data[PROGRESS]==0,"cancelled drag");

        RepairGame hub=new RepairGame(Tool.MECHANIC,0,Element.BEARING,0,Action.SERVICE);
        for(int i=1;i<=19;i++)hub.input(CX,CY,1,2L*i);
        hub.input(CX,CY,0,40);
        hub.input(CX,CY,1,42);
        hub.input(TRAY,CY,1,46);
        hub.input(TRAY,CY,1,48);
        hub.input(CX,CY,1,52);
        hub.write(data,0);
        check(data[PHASE]==Stage.PLACE.ordinal()&&(data[FLAGS]&RELEASE)!=0,"lift cannot pick up the replacement");
        hub.input(CX,CY,0,54);
        hub.input(TRAY,CY,1,56);
        hub.input(CX,CY,1,60);
        hub.write(data,0);
        check(data[PHASE]==Stage.PRESS.ordinal(),"fresh drag seats the new bearing");
        System.out.println("PASS RepairGame: per-tool gestures, timing, interruption and orientation");
    }
}
