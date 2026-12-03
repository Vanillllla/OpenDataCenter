package odc;
final class PersistentTransitionTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        PersistentPower.Mode live=PersistentPower.Mode.LIVE,partial=PersistentPower.Mode.PARTIAL,virtual=PersistentPower.Mode.VIRTUAL;
        PersistentPower.Transition t=new PersistentPower.Transition();
        check(t.effective(live)==partial,"restored snapshot must first verify readiness");
        t.certifiedLive(0);
        check(t.effective(live)==live,"live capture");
        check(t.effective(partial)==partial&&t.effective(virtual)==partial,"immediate fail closed");
        t.observe(partial,20);check(t.grace(),"first partial cycle");
        t.observe(virtual,40);check(t.effective(virtual)==partial,"one virtual observation insufficient");
        t.observe(virtual,40);check(t.effective(virtual)==partial,"same tick cannot count twice");
        t.observe(virtual,60);check(t.effective(virtual)==virtual&&!t.grace(),"stable virtual authority");
        check(t.effective(live)==partial,"loading consumers disables virtual immediately");
        t.observe(live,80);check(t.effective(live)==partial,"first live observation");
        t.observe(partial,100);t.observe(live,120);check(t.effective(live)==partial,"flapping resets observations");
        t.observe(live,140);check(t.effective(live)==live,"live authority restored");
        for(int i=1;i<=12;i++){
            t.observe(partial,140+20*i);
            check(t.effective(partial)==partial,"no simulation in partial");
            check(t.grace()==(i<=PersistentPower.Transition.GRACE_CYCLES),"bounded handoff grace");
        }
        t.observe(virtual,400);check(!t.grace(),"first stable observation cannot reset grace");
        t.observe(virtual,420);check(t.effective(virtual)==virtual,"recover after long partial");
        t.observe(live,440);check(t.grace(),"new handoff after verified mode");
        t.observe(live,460);check(t.effective(live)==live&&t.effective(virtual)==partial,"exclusive live/virtual");
        PersistentPower.Transition restart=new PersistentPower.Transition();
        restart.observe(virtual,500);check(restart.effective(virtual)==partial,"restart verifies saved virtual mode");
        restart.observe(virtual,520);check(restart.effective(virtual)==virtual,"restart recovered");
        System.out.println("PersistentTransitionTest OK");
    }
}
