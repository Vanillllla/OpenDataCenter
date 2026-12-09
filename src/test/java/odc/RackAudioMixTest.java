package odc;

public final class RackAudioMixTest {
    private static int checks;
    static void check(boolean condition,String name){if(!condition)throw new AssertionError(name);checks++;}
    static void close(double a,double b,String name){check(Math.abs(a-b)<.00001,name);}
    public static void main(String[] args){
        close(RackAudioMix.volume(0,false),0,"empty rack");
        int idle=RackAudioMix.pack(10,0,1);
        close(RackAudioMix.load(idle),0,"case fan does not react to load");
        check(RackAudioMix.volume(idle,false)>RackAudioMix.volume(RackAudioMix.pack(1,0,0),false),"fan count");
        int quiet=RackAudioMix.pack(10,4,0), busy=RackAudioMix.pack(10,4,1);
        check(RackAudioMix.volume(busy,false)>RackAudioMix.volume(quiet,false)*1.3,"audible load increase");
        close(RackAudioMix.volume(busy,true),RackAudioMix.volume(busy,false)*.3,"closed glass");
        check(RackAudioMix.volume(RackAudioMix.pack(255,255,1),false)<=RackAudioMix.MAX_VOLUME,"bounded volume");
        RackAudioMix.Accumulator a=new RackAudioMix.Accumulator();
        a.add(3,1,1);a.add(5,2,.5);a.add(2,0,0);
        int s=a.state();
        check(RackAudioMix.caseFans(s)==10&&RackAudioMix.airFans(s)==3,"aggregate fans");
        close(RackAudioMix.load(s),.75,"equal server weighting; exclude water/passive only");
        close(RackAudioMix.load(RackAudioMix.pack(0,3,Double.NaN)),0,"invalid load");
        close(RackAudioMix.load(RackAudioMix.pack(0,3,2)),1,"load clamp");
        check(RackAudioMix.pitch(busy)>RackAudioMix.pitch(quiet),"dynamic pitch");
        System.out.println("Rack audio mix checks: "+checks);
    }
}
