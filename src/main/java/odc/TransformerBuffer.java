package odc;

/** Physical stored energy in millijoules, charged only by actual external input. */
final class TransformerBuffer {
    static final int SECONDS=15;
    private static final long MAX_MJ=capacity(TransformerCore.MAX_WATTS);
    private long stored;
    static long capacity(long ratedWatts){
        if(ratedWatts<0||ratedWatts>TransformerCore.MAX_WATTS)throw new IllegalArgumentException("rating");
        return TransformerCore.energyMilliJoules(ratedWatts,SECONDS*PowerEngine.TICKS_PER_SECOND);
    }
    void restore(long mj){stored=Math.max(0,Math.min(MAX_MJ,mj));}
    long saved(){return stored;}
    long stored(long rated){return Math.min(stored,capacity(rated));}
    long room(long rated){return capacity(rated)-stored(rated);}
    boolean clamp(long rated){long before=stored;stored=stored(rated);return before!=stored;}
    long charge(long mj,long rated){
        if(mj<0)throw new IllegalArgumentException("charge");
        clamp(rated);long accepted=Math.min(mj,room(rated));stored+=accepted;return accepted;
    }
    long availableWatts(long rated){return Math.min(rated,stored(rated)/1000);}
    long discharge(long demandWatts,long rated){
        if(demandWatts<0)throw new IllegalArgumentException("demand");
        clamp(rated);long supplied=Math.min(demandWatts,availableWatts(rated));
        stored-=supplied*1000;return supplied;
    }
    static int nextShortfalls(int previous,boolean funded){
        if(previous<0)throw new IllegalArgumentException("shortfall count");
        return funded?0:previous==Integer.MAX_VALUE?previous:previous+1;
    }
}
