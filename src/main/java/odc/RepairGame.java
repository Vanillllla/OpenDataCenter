package odc;

import java.util.Arrays;
import static odc.RepairCatalog.*;

/**
 * One server-owned operation. Only pointer samples come from the client. A sample can
 * advance the simulation by at most three world ticks, even after a stalled connection.
 * Slots, failures, RNG and the final transaction belong to RepairMenu / RepairState.
 */
final class RepairGame {
    enum Action { SERVICE, REMOVE, INSTALL, OPEN, CLOSE, SCAN }
    enum Stage { PROBE, SOLDER, REFLOW, TURN, PRESS, POLISH, REGULATE, LIFT, PLACE, DONE }
    static final int W=240,H=144;
    // Signed-short window properties. No damage or inventory information is encoded here.
    static final int PHASE=0, PROGRESS=1, FLAGS=2, CONTROL=3, ZONES=4, FIELDS=ZONES+6;
    static final int INSTALLING=1, DRAGGING=2, MISS=4, RELEASE=8;
    static final int CX=92, CY=76, TRAY=207, LOW=66, HIGH=75, SLIDER=122;
    static final int STRIP=30, PITCH=30, EDGE=44, BOTTOM=106;

    final Tool tool;
    final int position;
    final Element element;
    final Action action;
    private Stage stage;
    private boolean installing,dragging,miss,release;
    private final int[] levels=new int[6];
    private int count,goal,rotation,power,buttons,prevX,prevY;
    private double temperature=20;
    private long last,dragStart;

    RepairGame(Tool tool,int position,Element element,long tick,Action action){
        this.tool=tool;
        this.position=position;
        this.element=element;
        this.action=action;
        last=tick;
        if(action==Action.INSTALL || action==Action.CLOSE)place();
        else work();
    }

    private boolean replacement(){
        return action==Action.SERVICE&&(tool==Tool.IRON||tool==Tool.AIR||tool==Tool.MECHANIC);
    }

    private void place(){
        stage=Stage.PLACE;
        installing=true;
        rotation=tool==Tool.AIR?3:0;
        dragging=false;
    }

    private void work(){
        Arrays.fill(levels,0);
        dragging=false;
        switch(tool){
            case METER:stage=Stage.PROBE;count=2;goal=12;break;
            case IRON:
                stage=Stage.SOLDER;
                count=pads(element);
                goal=(replacement()?54:100)/count;
                break;
            case AIR:stage=Stage.REFLOW;count=4;goal=350;break;
            case HEATER:stage=Stage.REGULATE;count=1;goal=180;break;
            case CLEANER:stage=Stage.POLISH;count=6;goal=40;break;
            case MECHANIC:
                if(element==Element.BEARING||element==Element.MOTOR){
                    stage=Stage.PRESS;count=1;goal=replacement()?36:60;
                }else{
                    stage=Stage.TURN;count=2;goal=replacement()?360:720;
                }
                break;
            default:throw new IllegalArgumentException();
        }
    }

    boolean complete(){return stage==Stage.DONE;}

    // All coordinates are also used by the client to draw the actual contact geometry.
    static int pads(Element e){
        return e==Element.MOSFET?3:e==Element.SOCKET||e==Element.CONTACTS?4:2;
    }
    static int padX(int n,int i){return CX+(2*i-n+1)*(n==2?44:n==3?15:11);}
    static int padY(int n){return n==2?CY:CY+39;}
    static int screwX(int i){return CX+(i==0?-49:49);}
    static int probeX(int i){return i==0?43:197;}
    static boolean near(int x,int y,int cx,int cy,int radius){
        int dx=x-cx,dy=y-cy;
        return dx*dx+dy*dy<=radius*radius;
    }
    static int quadrant(int x,int y){
        if(Math.abs(x-CX)>48 || Math.abs(y-CY)>34)return -1;
        return (x<CX?0:1)+(y<CY?0:2);
    }
    static int contact(int x,int y){
        return x<STRIP||x>=STRIP+6*PITCH||y<EDGE||y>BOTTOM?-1:(x-STRIP)/PITCH;
    }
    static boolean socket(int x,int y){return Math.abs(x-CX)<=39&&Math.abs(y-CY)<=31;}
    static boolean cradle(int x,int y){return Math.abs(x-TRAY)<=26&&Math.abs(y-CY)<=32;}

    private void dwell(int x,int y,int dt,boolean held){
        int target=-1;
        for(int i=0;i<count;i++){
            int px=stage==Stage.PROBE?probeX(i):stage==Stage.PRESS?CX:padX(count,i);
            int py=stage==Stage.SOLDER?padY(count):CY;
            int radius=stage==Stage.PRESS?23:10;
            if(near(x,y,px,py,radius)){
                target=i;
                if(held&&near(prevX,prevY,px,py,radius))levels[i]=Math.min(goal,levels[i]+dt);
                break;
            }
        }
        miss=target<0;
    }

    private void reflow(int x,int y,int dt,boolean down){
        int zone=down?quadrant(x,y):-1;
        miss=down&&zone<0;
        // Saturation limits parked heat. Sweeping back and forth offsets gradual cooling.
        int elapsed=dt*(replacement()?2:1);
        for(int i=0;i<count;i++)levels[i]=i==zone?Math.min(500,levels[i]+10*elapsed):Math.max(0,levels[i]-elapsed);
    }

    private void turn(int x,int y,int dt,boolean held){
        int i=x<CX?0:1,cx=screwX(i);
        miss=!near(x,y,cx,CY,25)||near(x,y,cx,CY,4);
        if(miss||!held||!near(prevX,prevY,cx,CY,25)||near(prevX,prevY,cx,CY,4))return;
        int ax=prevX-cx,ay=prevY-CY,bx=x-cx,by=y-CY;
        // Signed angle between consecutive rays. Crossing the centre is not a turn.
        double degrees=Math.toDegrees(Math.atan2(ax*by-ay*bx,ax*bx+ay*by))*(installing?1:-1);
        if(Math.abs(degrees)>125){miss=true;return;}
        if(levels[i]==goal)return;
        // Backtracking undoes a partial turn, so rocking the pointer between
        // two spots cannot substitute for circling the screw.
        miss=degrees<0;
        int angle=Math.max(-20*dt,Math.min(20*dt,(int)Math.round(degrees)));
        levels[i]=Math.max(0,Math.min(goal,levels[i]+angle));
    }

    private void polish(int x,int y,int dt,boolean held){
        int zone=contact(x,y);
        miss=zone<0;
        if(!held||zone<0||contact(prevX,prevY)!=zone)return;
        // Count brush travel along a finger, not stationary button time or jumps across the strip.
        int distance=Math.abs(y-prevY);
        if(distance>32*dt){miss=true;return;}
        levels[zone]=Math.min(goal,levels[zone]+Math.min(2*dt,distance));
    }

    private void regulate(int x,int y,int dt,boolean down){
        if(down){
            miss=x<10||x>230||Math.abs(y-SLIDER)>12;
            if(!miss)power=Math.max(0,Math.min(100,(x-19)/2));
        }
        for(int t=0;t<dt&&levels[0]<goal;t++){
            // The warming substrate gradually draws more heat. The slider drives a
            // first-order response, so neither the temperature nor the dwell can jump.
            double equilibrium=Math.max(20,power-14.0*levels[0]/goal);
            temperature+=(equilibrium-temperature)*.03;
            long reading=Math.round(temperature);
            if(reading>=LOW&&reading<=HIGH)levels[0]++;
            else if(levels[0]>0)levels[0]--;
        }
    }

    private void drag(int x,int y,int keys,long tick){
        boolean lift=stage==Stage.LIFT;
        if(release&&keys==1)return;
        release=false;
        if(keys==2){
            if(!lift&&tool==Tool.AIR&&buttons!=2)rotation=(rotation+1)%4;
            dragging=false;
            return;
        }
        if(!dragging&&keys==1){
            boolean src=lift?socket(x,y):cradle(x,y);
            if(!src||rotation!=0){miss=true;return;}
            dragging=true;
            dragStart=tick;
        }
        if(!dragging)return;
        if(tick-dragStart>=4&&(lift?cradle(x,y):socket(x,y))){
            dragging=false;
            if(!lift)work();
            else if(replacement()){place();release=keys==1;}
            else stage=Stage.DONE;
        }else if(keys==0){
            dragging=false;
            miss=true;
        }
    }

    boolean input(int x,int y,int keys,long tick){
        if(complete()||keys<0||keys>2||tick<=last)return false;
        if((x<0||x>=W||y<0||y>=H)&&!(x==-1&&y==-1&&keys==0))return false;
        long elapsed=tick-last;
        if(elapsed>6){buttons=0;dragging=false;release=false;}
        int dt=(int)Math.min(3,elapsed);
        last=tick;
        boolean down=keys==1,held=down&&buttons==1;
        miss=false;
        if(stage==Stage.LIFT||stage==Stage.PLACE)drag(x,y,keys,tick);
        else {
            switch(stage){
                case PROBE:case SOLDER:case PRESS:if(down)dwell(x,y,dt,held);break;
                case REFLOW:reflow(x,y,dt,down);break;
                case TURN:if(down)turn(x,y,dt,held);break;
                case POLISH:if(down)polish(x,y,dt,held);break;
                case REGULATE:regulate(x,y,dt,down);break;
                default:break;
            }
            boolean finished=true;
            for(int i=0;i<count;i++)if(levels[i]<goal)finished=false;
            if(finished){
                stage=!installing&&(tool==Tool.IRON||tool==Tool.AIR||tool==Tool.MECHANIC)?
                    Stage.LIFT:Stage.DONE;
                release=stage==Stage.LIFT&&down;
            }
        }
        buttons=keys;
        prevX=x;
        prevY=y;
        return true;
    }

    private int percent(){
        if(complete())return 100;
        if(stage==Stage.PLACE)return replacement()?50:0;
        int total=0;
        for(int i=0;i<count;i++)total+=Math.min(levels[i],goal);
        int pct=100*total/(count*goal);
        if(tool==Tool.IRON||tool==Tool.AIR||tool==Tool.MECHANIC){
            pct=(installing?10:0)+90*pct/100;
            if(replacement())pct=(installing?50:0)+pct/2;
        }
        return pct;
    }

    void write(int[] data,int offset){
        data[offset+PHASE]=stage.ordinal();
        data[offset+PROGRESS]=percent();
        data[offset+FLAGS]=(installing?INSTALLING:0)|(dragging?DRAGGING:0)|(miss?MISS:0)|(release?RELEASE:0);
        data[offset+CONTROL]=tool==Tool.HEATER?power:rotation;
        for(int i=0;i<levels.length;i++)
            data[offset+ZONES+i]=i<count?Math.min(100,100*levels[i]/goal):0;
        if(tool==Tool.HEATER)data[offset+ZONES]=(int)Math.round(temperature);
    }
}
