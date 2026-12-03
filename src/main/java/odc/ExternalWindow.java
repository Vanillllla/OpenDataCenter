package odc;

import java.util.*;

/** Non-persistent 20-tick input ledger. Buffered windows limit each transformer's
 * combined HE/FE charging rate; actual energy is immediately stored in its tile.
 * Legacy direct-demand methods remain for conversion contract tests. */
final class ExternalWindow {
    final long demandMilliJoules;
    private long paidMilliJoules;
    private boolean closed;
    private final int precedingShortfalls;
    private final boolean charging;
    final Map<Object,Receipt> receipts=new IdentityHashMap<>();
    static final class Receipt {
        final long limit;
        long mj,he,fe;
        boolean claimed;
        Receipt(long limit){this.limit=limit;}
    }
    ExternalWindow(long demandWatts){this(demandWatts,0);}
    ExternalWindow(long demandWatts,int precedingShortfalls){this(demandWatts,precedingShortfalls,false);}
    static ExternalWindow charging(int shortfalls){return new ExternalWindow(0,shortfalls,true);}
    private ExternalWindow(long demandWatts,int precedingShortfalls,boolean charging){
        this.charging=charging;
        if(precedingShortfalls<0)throw new IllegalArgumentException("shortfall count");
        this.precedingShortfalls=precedingShortfalls;demandMilliJoules=TransformerCore.energyMilliJoules(demandWatts,20);
    }
    int previousShortfalls(){return precedingShortfalls;}
    int consecutiveShortfalls(){
        if(!closed)throw new IllegalStateException("Unsettled external window");
        return sufficient()?0:precedingShortfalls==Integer.MAX_VALUE?Integer.MAX_VALUE:precedingShortfalls+1;
    }
    void add(Object source,long ratedWatts){if(closed)throw new IllegalStateException();receipts.putIfAbsent(source,new Receipt(TransformerCore.energyMilliJoules(ratedWatts,20)));}
    long remaining(Object source){
        Receipt r=receipts.get(source);
        return closed||charging||r==null?0:Math.max(0,Math.min(demandMilliJoules-paidMilliJoules,r.limit-r.mj));
    }
    long offer(Object source,long units,int rate,TransformerCore.Input input,boolean simulate){
        if(units<=0||rate<=0)return 0;
        long room=remaining(source);
        if(room==0)return 0;
        // Round up only the final indivisible unit; any excess is lost, not banked.
        long accepted=Math.min(units,room/rate+(room%rate==0?0:1));
        if(!simulate){
            long funded=Math.min(room,accepted*(long)rate);
            Receipt r=receipts.get(source);r.mj+=funded;paidMilliJoules+=funded;
            if(input==TransformerCore.Input.HE)r.he+=accepted;else r.fe+=accepted;
        }
        return accepted;
    }
    /** Actual accepted input immediately enters physical storage. */
    long offerBuffered(Object source,TransformerBuffer buffer,long rated,long units,int rate,TransformerCore.Input input,boolean simulate){
        Receipt r=receipts.get(source);
        if(!charging||closed||r==null||units<=0||rate<=0)return 0;
        long room=Math.min(buffer.room(rated),Math.max(0,r.limit-r.mj));
        if(room==0)return 0;
        long accepted=Math.min(units,room/rate+(room%rate==0?0:1));
        if(!simulate){
            long mj=buffer.charge(Math.min(room,accepted*(long)rate),rated);
            r.mj+=mj;
            if(input==TransformerCore.Input.HE)r.he+=accepted;else r.fe+=accepted;
        }
        return accepted;
    }
    long paidWatts(){return paidMilliJoules/1000;}
    /** One closed receipt may be assigned once, by the exact live source identity. */
    Receipt claim(Object source){Receipt r=receipts.get(source);if(!closed||r==null||r.claimed)return null;r.claimed=true;return r;}
    static Map<Object,ExternalWindow> bySource(Collection<ExternalWindow> windows){Map<Object,ExternalWindow> out=new IdentityHashMap<>();for(ExternalWindow w:windows)for(Object source:w.receipts.keySet())out.putIfAbsent(source,w);return out;}
    boolean sufficient(){return paidMilliJoules>=demandMilliJoules;}
    void close(){closed=true;}
}
