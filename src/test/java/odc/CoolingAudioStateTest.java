package odc;

public final class CoolingAudioStateTest {
    private static int checks;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;}
    private static void eq(float a,float b,String name){check(Math.abs(a-b)<.00001f,name);}
    public static void main(String[] args){
        check(!CoolingAudioState.active(false,100),"missing manifold/offline chiller");
        check(!CoolingAudioState.active(true,0),"no confirmed cooling");
        check(!CoolingAudioState.active(true,-1),"invalid capacity");
        check(!CoolingAudioState.active(true,Double.NaN),"NaN");
        check(!CoolingAudioState.active(true,Double.POSITIVE_INFINITY),"infinite");
        check(CoolingAudioState.active(true,.01),"any positive funded capacity");
        eq(CoolingAudioState.chillerVolume(false,true),0,"provisional power alone is silent");
        eq(CoolingAudioState.chillerVolume(true,false),0,"power loss");
        eq(CoolingAudioState.chillerVolume(true,true),.65f,"same gain all tiers");
        eq(CoolingAudioState.manifoldVolume(false,true,false),0,"no active loop");
        eq(CoolingAudioState.manifoldVolume(true,false,false),0,"manifold removed");
        float pump=CoolingAudioState.manifoldVolume(true,true,false);
        eq(pump,.32f,"flow independent of fans");
        eq(CoolingAudioState.manifoldVolume(true,true,true),pump*.3f,"glass attenuates pump");
        float ten=RackAudioMix.volume(RackAudioMix.pack(10,0,0),false);
        check(pump>=ten*.6f&&pump<=ten,"initial gain relative to ten idle case fans");
        System.out.println("Cooling audio checks: "+checks);
    }
}
