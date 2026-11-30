package odc;
import java.nio.file.*;
import java.util.*;
import static odc.OdnsRules.*;

public final class OdnsTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("ODNS check "+checks);}
    static void rejects(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException|ArithmeticException expected){checks++;}}
    public static void main(String[] args)throws Exception{
        check(price(1001,multiplier("1.5"))==1502);check(price(1000,multiplier("1.0"))==1000);
        rejects(()->multiplier("0"));rejects(()->multiplier("-1"));rejects(()->multiplier("NaN"));rejects(()->price(1,multiplier("0.000001")));rejects(()->price(Long.MAX_VALUE,multiplier("2")));
        rejects(()->total(1000,-1));rejects(()->total(1000,65));rejects(()->total(Long.MAX_VALUE,2));check(total(1502,4)==6008);
        Map<String,String> a=new LinkedHashMap<>();a.put("cores","4");a.put("socket","A");
        Map<String,String> b=new LinkedHashMap<>();b.put("cores","16");b.put("socket","B");
        Product p=new Product("odc:cpu_a","parts","CPU","A",1000,0,1,a,"cores"),q=new Product("odc:cpu_b","parts","CPU","B",2000,0,1,b,"cores");
        Filter f=new Filter();List<Product> all=Arrays.asList(p,q);Map<String,String> names=new HashMap<>();names.put(q.id,"Процессор Б");
        check(query(all,"CPU","процессор",names,f,0).equals(Collections.singletonList(q)));
        check(query(all,"CPU","",names,f,2).get(0)==q);check(query(all,"CPU","",names,f,3).get(0)==q);
        f.toggle("socket","A");f.toggle("socket","B");f.ranges.put("cores",new String[]{"8","20"});check(query(all,"CPU","",names,f,0).equals(Collections.singletonList(q)));
        f.toggle("socket","B");check(query(all,"CPU","",names,f,0).isEmpty());f.clear();check(query(all,"CPU","",names,f,0).size()==2);
        Path path=Files.createTempDirectory("odns-test");
        UUID bank,nonce=UUID.randomUUID();OdnsJournal.Order o;
        try{
            try(EconomyStore store=EconomyStore.open(path.resolve("finance"))){
                bank=store.bank("Player",UUID.randomUUID()).id;
                store.postSystem(EconomyStore.Operation.credit("grant",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,10000,bank,"test",0,null));
                OdnsJournal j=new OdnsJournal(path.resolve("orders"));o=new OdnsJournal.Order(bank,nonce,p.id,0,3,3000,OdnsJournal.Stage.PREPARED);j.prepare(o);
                check(store.receipt(o.key())==null);check(j.pending(bank).stage==OdnsJournal.Stage.PREPARED);
                EconomyStore.Operation op=EconomyStore.Operation.debit(o.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,o.total,bank,"ODNS",0,null);
                check(store.postSystem(op).ok());check(store.postSystem(op).ok());check(store.account(bank).nc==7000);
                check(store.postSystem(EconomyStore.Operation.debit("tooMuch",EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,8000,bank,"ODNS",0,null)).status==EconomyStore.Status.INSUFFICIENT);
                check(store.account(bank).nc==7000);
            }
            try(EconomyStore store=EconomyStore.open(path.resolve("finance"))){
                OdnsJournal j=new OdnsJournal(path.resolve("orders"));check(store.receipt(o.key()).ok());check(j.pending(bank).stage==OdnsJournal.Stage.PREPARED);
                j.transition(o,OdnsJournal.Stage.DELIVERING);
                check(new OdnsJournal(path.resolve("orders")).pending(bank).stage==OdnsJournal.Stage.DELIVERING);
                try{j.prepare(o);throw new AssertionError("Duplicate pending accepted");}catch(java.io.IOException expected){checks++;}
                j.transition(o.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);check(j.pending(bank)==null);check(Files.exists(j.archive(o)));
                try{j.prepare(o);throw new AssertionError("Duplicate archive accepted");}catch(java.io.IOException expected){checks++;}
                check(store.account(bank).nc==7000);
            }
        }finally{EconomyStoreTest.cleanup(path);}
        System.out.println("PASS ODNS: "+checks+" pricing, filter, purchase and journal checks");
    }
}
