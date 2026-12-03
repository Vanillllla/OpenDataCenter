package odc;
import java.util.*;
public final class GridProtectionTest {
    static int checks;
    static void check(boolean b,String label){checks++;if(!b)throw new AssertionError(label);}
    public static void main(String[] args){
        GridProtection p=new GridProtection();
        List<Long> a=Arrays.asList(1L,2L,3L),b=Arrays.asList(4L,5L),joined=Arrays.asList(1L,2L,3L,4L,5L);
        check(p.state(a)==GridProtection.ON,"new grid");
        check(GridProtection.sufficient(2000,2000)&&!GridProtection.sufficient(2000,2001),"exact limit");
        p.set(a,GridProtection.TRIPPED);
        check(p.state(a)==GridProtection.TRIPPED&&p.state(b)==GridProtection.ON,"independent grids");
        check(p.state(joined)==GridProtection.TRIPPED,"merge inherits trip");
        p.set(joined,p.state(joined));
        check(p.state(b)==GridProtection.TRIPPED,"split inherits trip");
        p.set(a,GridProtection.ON);
        check(p.state(a)==GridProtection.ON&&p.state(b)==GridProtection.TRIPPED,"independent reset after split");
        p.set(joined,p.state(joined));p.set(joined,GridProtection.ON);
        check(p.state(a)==GridProtection.ON&&p.state(b)==GridProtection.ON,"one reset whole grid");
        p.set(a,GridProtection.OFF);p.set(b,GridProtection.TRIPPED);
        check(p.state(joined)==GridProtection.TRIPPED,"trip stronger than manual off");
        GridProtection restored=new GridProtection();restored.restore(p.snapshot());
        check(restored.state(a)==GridProtection.OFF&&restored.state(b)==GridProtection.TRIPPED,"saved cell states");
        restored.forget(4L);check(restored.state(Collections.singleton(4L))==GridProtection.ON,"removed block clears cell only");
        check(restored.state(Collections.singleton(5L))==GridProtection.TRIPPED,"other cell remains latched");
        restored.set(joined,GridProtection.ON);
        if(!GridProtection.sufficient(100,101))restored.set(joined,GridProtection.TRIPPED);
        check(restored.state(a)==GridProtection.TRIPPED&&restored.state(b)==GridProtection.TRIPPED,"retrip after reset");
        PowerEngine.Budget budget=new PowerEngine.Budget(100,20);
        check(budget.use(30)&&budget.use(70)&&!budget.use(1),"cumulative demand triggers trip");
        check(!GridProtection.sufficient(0,1),"missing source");
        GridProtection cold=new GridProtection();
        if(GridProtection.tripForCapacity(false,false))cold.set(b,GridProtection.TRIPPED);
        check(cold.state(b)==GridProtection.ON&&cold.state(joined)==GridProtection.ON,"cold terminal cannot poison newly joined powered grid");
        check(!GridProtection.tripForCapacity(false,false),"previously supplied detached branch has no breaker");
        check(GridProtection.tripForCapacity(true,false),"real rated-capacity overload trips immediately");
        check(GridProtection.tripForCapacity(false,true),"virtual unknown supply remains conservative");
        cold.set(b,GridProtection.TRIPPED);
        check(cold.state(joined)==GridProtection.TRIPPED,"real saved trip is not auto-reset on join");
        cold.set(b,GridProtection.OFF);
        check(cold.state(joined)==GridProtection.OFF,"manual off is not auto-reset on join");
        // Reproduce second attachment: a healthy grid is settled, cable is
        // removed for several scheduler cycles, and then put back.
        GridProtection reconnect=new GridProtection();
        List<Long> source=Arrays.asList(10L,11L),load=Arrays.asList(13L,14L),whole=Arrays.asList(10L,11L,12L,13L,14L);
        for(int i=0;i<5;i++){
            check(reconnect.state(whole)==GridProtection.ON,"connected healthy grid");
            check(new PowerEngine.Budget(5000,20).use(100),"terminal well below rating");
            for(int cycle=0;cycle<4;cycle++){
                PowerEngine.Budget disconnected=new PowerEngine.Budget(0,20);
                check(!disconnected.use(100),"detached consumer cannot run for free");
                if(GridProtection.tripForCapacity(false,false))reconnect.set(load,GridProtection.TRIPPED);
                check(reconnect.state(load)==GridProtection.ON,"no orphan overload latch");
            }
            check(reconnect.state(whole)==GridProtection.ON,"reconnecting load cannot trip source");
        }
        // Old saved detached marks (including multiblock aliases) are cleaned
        // only after confirming the fragment has no source or missing chunks.
        reconnect.set(load,GridProtection.TRIPPED);
        GridProtection legacy=new GridProtection();legacy.restore(reconnect.snapshot());
        check(!legacy.clearDetachedTrips(load,false,false,false),"unknown footprint preserved");
        check(!legacy.clearDetachedTrips(load,false,true,true),"virtual protection preserved");
        check(legacy.clearDetachedTrips(load,false,true,false)&&legacy.state(whole)==GridProtection.ON,"legacy orphan recovered");
        check(!legacy.clearDetachedTrips(load,false,true,false),"cleanup idempotent");
        reconnect.set(whole,GridProtection.TRIPPED);
        check(!reconnect.clearDetachedTrips(whole,true,true,false),"actual connected breaker not reset");
        check(reconnect.clearDetachedTrips(load,false,true,false),"detached fragment releases trip");
        check(reconnect.state(source)==GridProtection.TRIPPED&&reconnect.state(whole)==GridProtection.TRIPPED,"actual source still tripped after split and merge");
        // Removing the connecting cable clears its own saved cell latch,
        // as PowerState.changed(..., true) does for a replaced block.
        check(reconnect.forget(12L),"removed cable loses its old trip mark");
        reconnect.set(source,GridProtection.ON);
        check(reconnect.state(whole)==GridProtection.ON,"explicit source reset and cable removal clear the genuine trip");
        reconnect.set(load,GridProtection.OFF);
        check(!reconnect.clearDetachedTrips(load,false,true,false)&&reconnect.state(load)==GridProtection.OFF&&reconnect.state(whole)==GridProtection.OFF,"manual off survives cleanup");
        check(GridProtection.lamp(GridProtection.ON,true)==GridProtection.LAMP_GREEN,"confirmed power green");
        check(GridProtection.lamp(GridProtection.ON,false)==GridProtection.LAMP_OFF,"unconfirmed input dark");
        check(GridProtection.lamp(GridProtection.OFF,true)==GridProtection.LAMP_OFF,"manual off dark");
        check(GridProtection.lamp(GridProtection.TRIPPED,false)==GridProtection.LAMP_RED&&GridProtection.lamp(GridProtection.TRIPPED,true)==GridProtection.LAMP_RED,"trip red overrides supply");
        check(GridProtection.transformerModel(false,GridProtection.LAMP_OFF)==0&&GridProtection.transformerModel(true,GridProtection.LAMP_OFF)==1,"armed dark retains handle");
        check(GridProtection.transformerModel(true,GridProtection.LAMP_GREEN)==2&&GridProtection.transformerModel(false,GridProtection.LAMP_RED)==3,"powered and tripped models");
        System.out.println("GridProtection: "+checks+" checks passed");
    }
}
