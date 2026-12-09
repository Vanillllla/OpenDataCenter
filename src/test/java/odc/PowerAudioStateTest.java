package odc;

public final class PowerAudioStateTest {
    private static int checks;
    private static void check(boolean condition,String name){if(!condition)throw new AssertionError(name);checks++;}
    public static void main(String[] args){
        PowerAudioState s=new PowerAudioState();
        check(!PowerAudioState.working(true,GridProtection.LAMP_OFF,true),"closed breaker alone is silent");
        check(!PowerAudioState.working(false,GridProtection.LAMP_GREEN,true),"disabled");
        check(!PowerAudioState.working(true,GridProtection.LAMP_RED,true),"tripped");
        check(!PowerAudioState.working(true,GridProtection.LAMP_GREEN,false),"incomplete structure");
        check(PowerAudioState.working(true,GridProtection.LAMP_GREEN,true),"confirmed activity");
        check(s.observe(true)==PowerAudioState.NONE,"initial active snapshot silent");
        check(s.observe(true)==PowerAudioState.NONE,"repeat active");
        check(s.observe(false)==PowerAudioState.STOP,"power loss");
        check(s.observe(false)==PowerAudioState.NONE,"repeat stop");
        check(s.observe(true)==PowerAudioState.START,"power restoration");
        s.reset();
        check(s.observe(false)==PowerAudioState.NONE,"initial off snapshot silent");
        check(s.observe(true)==PowerAudioState.START,"actual start after baseline");
        check(PowerAudioState.allowTrip(Long.MIN_VALUE,0),"first trip");
        check(!PowerAudioState.allowTrip(100,100),"duplicate trip");
        check(!PowerAudioState.allowTrip(100,119),"cooldown");
        check(PowerAudioState.allowTrip(100,120),"after cooldown");
        check(PowerAudioState.allowTrip(100,1),"time reset");
        System.out.println("Power audio checks: "+checks);
    }
}
