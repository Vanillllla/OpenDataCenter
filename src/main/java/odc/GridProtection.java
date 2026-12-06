package odc;
import java.util.*;

/** Persisted cell latches: a merge takes the strongest state of its cells.
 * A verified source-free live fragment cannot own a tripped breaker. Its
 * obsolete trip marks are removed without resetting any actual source. */
final class GridProtection {
    static final int ON=0, OFF=1, TRIPPED=2;
    static final int LAMP_OFF=0,LAMP_GREEN=1,LAMP_RED=2;
    /** Trip isolates output; the input may refill storage for manual recovery. */
    static boolean canRecharge(int state){return state==ON||state==TRIPPED;}
    static int lamp(int state,boolean powered){return state==TRIPPED?LAMP_RED:state==ON&&powered?LAMP_GREEN:LAMP_OFF;}
    static int transformerModel(boolean enabled,int lamp){return lamp==LAMP_RED?3:!enabled?0:lamp==LAMP_GREEN?2:1;}
    private final Map<Long,Integer> cells=new HashMap<>();
    int state(Collection<Long> footprint){
        int state=ON;for(long cell:footprint)state=Math.max(state,cells.getOrDefault(cell,ON));return state;
    }
    boolean set(Collection<Long> footprint,int state){
        if(state<ON||state>TRIPPED)throw new IllegalArgumentException("state");
        boolean changed=false;
        for(long cell:footprint){
            if(state==ON)changed|=cells.remove(cell)!=null;
            else changed|=!Objects.equals(cells.put(cell,state),state);
        }
        return changed;
    }
    boolean forget(long cell){return cells.remove(cell)!=null;}
    Map<Long,Integer> snapshot(){return new HashMap<>(cells);}
    void restore(Map<Long,Integer> saved){cells.clear();for(Map.Entry<Long,Integer> e:saved.entrySet())if(e.getValue()==OFF||e.getValue()==TRIPPED)cells.put(e.getKey(),e.getValue());}
    /** Disconnection is loss of supply, not a capacity fault of a breaker.
     * Virtual domains still require conservative protection. */
    static boolean tripForCapacity(boolean hasSource,boolean virtual){return hasSource||virtual;}
    /** Repair old detached-branch TRIPPED marks and discard inherited trip
     * marks on a fully verified source-free fragment. Never clear manual OFF,
     * a source's actual breaker, or an incompletely loaded footprint. */
    boolean clearDetachedTrips(Collection<Long> footprint,boolean hasSource,boolean complete,boolean virtual){
        if(hasSource||!complete||virtual)return false;
        boolean changed=false;
        for(long cell:footprint)changed|=cells.remove(cell,TRIPPED);
        return changed;
    }
    static boolean sufficient(long capacity,long demand){return capacity>=0&&demand>=0&&demand<=capacity;}
}
