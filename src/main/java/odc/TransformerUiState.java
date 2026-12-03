package odc;

/** Shared logical-pixel breaker geometry and receipt display rules. */
final class TransformerUiState {
    static final int WIDTH=382, HEIGHT=194;
    static final int SWITCH_X=15, SWITCH_Y=49, SWITCH_W=62, SWITCH_H=94;
    private TransformerUiState(){}
    static boolean down(int tier,int state){return tier>=1&&state==GridProtection.ON;}
    static boolean canToggle(int tier,int state,boolean complete){
        return tier>=1&&(state==GridProtection.ON||complete);
    }
    static boolean hitSwitch(int x,int y){
        return x>=SWITCH_X&&x<SWITCH_X+SWITCH_W&&y>=SWITCH_Y&&y<SWITCH_Y+SWITCH_H;
    }
    static int fill(int stored,int capacity,int scale){
        if(capacity<=0||stored<=0||scale<=0)return 0;
        return (int)((long)Math.min(stored,capacity)*scale/capacity);
    }
    static int inputMask(int he,int fe){return (he>0?1:0)|(fe>0?2:0);}
}
