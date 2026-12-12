package odc;

import java.util.Random;
import static odc.RepairCatalog.Tool;

/** Server generates a fresh route per operation. Only the current target goes over the wire. */
final class RepairGame {
    final Tool tool;
    final int position;
    enum Action { SERVICE, REMOVE, INSTALL }
    final Action action;
    private final int[] route;
    private long last;
    int step;

    RepairGame(Tool tool,int position,int count,Random random,long tick){
        this(tool,position,count,random,tick,Action.SERVICE);
    }
    RepairGame(Tool tool,int position,int count,Random random,long tick,Action action){
        this.action=action;
        this.tool=tool;
        this.position=position;
        last=tick;
        int[] path;
        switch(tool){
            case METER:
                path=new int[count];
                for(int i=0;i<count;i++){
                    int j=random.nextInt(i+1);
                    path[i]=path[j];
                    path[j]=i;
                }
                break;
            case IRON:path=new int[]{0,3,6,8,5,2, 2,5,8,6,3,0};break;
            case AIR:path=new int[]{0,1,2,5,8,7,6,3,4, 3,6,7,8,5,2,1,0,4};break;
            case HEATER:path=new int[]{6,7,8,5,2,1,0,3,4};break;
            case MECHANIC:path=new int[]{0,8,2,6, 6,2,8,0};break;
            case CLEANER:path=new int[]{0,3,6,7,4,1,2,5,8};break;
            default:throw new IllegalArgumentException();
        }
        int half=path.length/2;
        route=action==Action.SERVICE?path:action==Action.REMOVE?
            java.util.Arrays.copyOfRange(path,0,half):java.util.Arrays.copyOfRange(path,half,path.length);
        if(tool!=Tool.METER){
            int rotation=random.nextInt(4);
            for(int i=0;i<route.length;i++)
                for(int r=0;r<rotation;r++)route[i]=3*(route[i]%3)+2-route[i]/3;
        }
    }
    int target(){return route[step];}
    int size(){return route.length;}
    boolean complete(){return step==route.length;}
    boolean hit(int cell,long tick){
        if(complete()||tick<=last)return false;
        last=tick;
        if(cell!=target()){
            step=0;
            return false;
        }
        step++;
        return true;
    }
}
