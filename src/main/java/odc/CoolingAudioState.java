package odc;

/** Presentation-only rules; no new hydraulic or thermal simulation. */
final class CoolingAudioState {
    static final float CHILLER_GAIN=.65f, MANIFOLD_GAIN=.32f;
    private CoolingAudioState(){}
    static boolean active(boolean installedOrOnline,double confirmedCapacity){
        return installedOrOnline&&Double.isFinite(confirmedCapacity)&&confirmedCapacity>0;
    }
    static float chillerVolume(boolean confirmed,boolean online){
        return confirmed&&online?CHILLER_GAIN:0;
    }
    static float manifoldVolume(boolean confirmed,boolean installed,boolean closedGlass){
        return confirmed&&installed?MANIFOLD_GAIN*(closedGlass?RackAudioMix.GLASS_FACTOR:1f):0;
    }
}
