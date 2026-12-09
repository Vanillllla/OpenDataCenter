package odc;

/** Presentation-only edge detector. No power budget or breaker mutation. */
final class PowerAudioState {
    static final int NONE=0, START=1, STOP=2, TRIP=3;
    static final float LOOP_GAIN=.60f, SWITCH_GAIN=.65f, TRIP_GAIN=.85f;
    static final int TRIP_COOLDOWN=20;
    private boolean known, active;

    void reset(){known=false;active=false;}

    static boolean working(boolean enabled,int lamp,boolean complete){
        return enabled&&lamp==GridProtection.LAMP_GREEN&&complete;
    }

    int observe(boolean working){
        if(!known){known=true;active=working;return NONE;}
        if(active==working)return NONE;
        active=working;
        return working?START:STOP;
    }

    static boolean allowTrip(long previous,long now){
        return previous==Long.MIN_VALUE||now<previous||now-previous>=TRIP_COOLDOWN;
    }
}
