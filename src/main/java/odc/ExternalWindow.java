package odc;

import java.util.*;

/** A non-persistent receipt ledger for one 20-tick demand window. All transformers
 * on a grid share the same outstanding demand, even for different external units.
 * Receipts cannot be spent twice or carried forward as stored energy. */
final class ExternalWindow {
    final long demandMilliJoules;
    private long paidMilliJoules;
    private boolean closed;
    private final int precedingShortfalls;
    final Map<Object,Receipt> receipts=new IdentityHashMap<>();
    static final class Receipt {
        final long limit;
        long mj,he,fe;
        boolean claimed;
        Receipt(long limit){this.limit=limit;}
    }
    ExternalWindow(long demandWatts){this(demandWatts,0);}
    ExternalWindow(long demandWatts,int precedingShortfalls){
        if(precedingShortfalls<0)throw new IllegalArgumentException("shortfall count");
        this.precedingShortfalls=precedingShortfalls;demandMilliJoules=TransformerCore.energyMilliJoules(demandWatts,20);
    }
    int consecutiveShortfalls(){
        if(!closed)throw new IllegalStateException("Unsettled external window");
        return sufficient()?0:precedingShortfalls==Integer.MAX_VALUE?Integer.MAX_VALUE:precedingShortfalls+1;
    }
    void add(Object source,long ratedWatts){if(closed)throw new IllegalStateException();receipts.putIfAbsent(source,new Receipt(TransformerCore.energyMilliJoules(ratedWatts,20)));}
    long remaining(Object source){
        Receipt r=receipts.get(source);
        return closed||r==null?0:Math.max(0,Math.min(demandMilliJoules-paidMilliJoules,r.limit-r.mj));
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
    long paidWatts(){return paidMilliJoules/1000;}
    /** One closed receipt may be assigned once, by the exact live source identity. */
    Receipt claim(Object source){Receipt r=receipts.get(source);if(!closed||r==null||r.claimed)return null;r.claimed=true;return r;}
    static Map<Object,ExternalWindow> bySource(Collection<ExternalWindow> windows){Map<Object,ExternalWindow> out=new IdentityHashMap<>();for(ExternalWindow w:windows)for(Object source:w.receipts.keySet())out.putIfAbsent(source,w);return out;}
    boolean sufficient(){return paidMilliJoules>=demandMilliJoules;}
    void close(){closed=true;}
}
