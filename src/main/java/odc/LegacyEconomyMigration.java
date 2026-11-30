package odc;

import java.io.IOException;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import odc.EconomyStore.Currency;
import static odc.EconomyStore.*;

/**
 * Read-only legacy inventory and explicit import plan. The live 0.7.1.1 economy
 * remains TaskData/Market. Stage 2 must freeze every legacy writer before invoking
 * apply; this helper is never called by the scheduler or login events.
 */
final class LegacyEconomyMigration {
    private LegacyEconomyMigration(){}
    static final class Row {
        final String source;
        final UUID legacyId;
        final Type destination;
        final Currency currency;
        final long amount;
        final boolean debt;
        Row(String source,UUID id,Type destination,Currency currency,long amount,boolean debt){
            this.source=source;this.legacyId=id;this.destination=destination;this.currency=currency;this.amount=amount;this.debt=debt;
            if(amount<=0)throw new IllegalArgumentException("Invalid legacy amount");
        }
        String key(){return "legacy:v1:"+source+":"+legacyId+":"+currency+(debt?":debt":":balance");}
    }
    private static String scope(String source){
        if(source==null||!source.matches("[A-Za-z0-9_.:/-]{1,160}"))throw new IllegalArgumentException("Canonical storage scope required");
        return source;
    }
    /** source is the canonical backing storage identity, not an arbitrary repeated dimension label. */
    static List<Row> taskRows(TaskData d,String source){
        List<Row> rows=new ArrayList<>();String s=scope(source);
        for(Map.Entry<UUID,long[]> e:d.wallets.entrySet()){
            long[] v=e.getValue();
            if(v[0]>0)rows.add(new Row(s+":task",e.getKey(),Type.DATA_CENTER,Currency.NCOIN,v[0],false));
            if(v[0]<0)rows.add(new Row(s+":task",e.getKey(),Type.DATA_CENTER,Currency.NCOIN,Math.negateExact(v[0]),true));
            if(v[1]<0)throw new IllegalStateException("Negative legacy crypto balance");
            if(v[1]>0)rows.add(new Row(s+":task",e.getKey(),Type.DATA_CENTER,Currency.KRIPTOCOIN,v[1],false));
        }
        // Old contract debts are owner-wide, not attributable to a center automatically.
        for(String key:d.market.data.getKeySet()){
            NBTTagCompound book=d.market.data.getCompoundTag(key);
            long debt=book.getLong("Debt");
            if(debt<0)throw new IllegalStateException("Negative legacy debt");
            if(debt>0)rows.add(new Row(s+":owner-debt",UUID.fromString(key),Type.DATA_CENTER,Currency.NCOIN,debt,true));
        }
        return rows;
    }
    static List<Row> marketRows(Market.Ledger old,String source){
        List<Row> rows=new ArrayList<>();String s=scope(source);
        for(Map.Entry<UUID,Long> e:old.legacyBalances().entrySet()){
            if(e.getValue()<0)throw new IllegalStateException("Negative legacy bank balance");
            if(e.getValue()>0)rows.add(new Row(s+":market",e.getKey(),Type.BANK_ACCOUNT,Currency.NCOIN,e.getValue(),false));
        }
        return rows;
    }
    /** Every source row must be mapped explicitly, including orphan anchors and owner-wide debt. */
    static List<Receipt> apply(EconomyStore store,List<Row> rows,Map<String,UUID> destinations)throws IOException{
        List<Operation> ops=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Row row:rows){
            String key=row.key();
            if(!seen.add(key))throw new IllegalArgumentException("Duplicate legacy source: "+key);
            UUID id=destinations.get(key);Account a=store.account(id);
            if(a==null||a.type!=row.destination||!a.accepts(row.currency))throw new IllegalArgumentException("Unresolved legacy source: "+key);
            ops.add(Operation.credit(key,row.debt?Kind.IMPORT_DEBT:Kind.IMPORT_CREDIT,row.currency,row.amount,id,"migration:v1",0,null));
        }
        return store.importLegacy(ops);
    }
}
