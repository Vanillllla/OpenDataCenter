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
        java.math.BigDecimal five=new java.math.BigDecimal("5");
        long step=4000*EconomyStore.SCORE_SCALE;
        check(inflation(0,4000,five).compareTo(java.math.BigDecimal.ONE)==0);
        check(inflation(step-1,4000,five).compareTo(java.math.BigDecimal.ONE)==0);
        check(inflatedPrice(100000,inflation(step,4000,five))==105000);
        check(inflatedPrice(100000,inflation(2*step,4000,five))==110000);
        check(inflatedPrice(100000,inflation(2*step,4000,five).multiply(multiplier("2")))==220000);
        check(inflation(Long.MAX_VALUE,4000,java.math.BigDecimal.ZERO).compareTo(java.math.BigDecimal.ONE)==0);
        check(inflatedPrice(Long.MAX_VALUE,inflation(Long.MAX_VALUE,1,five))==Long.MAX_VALUE);
        check(inflatedPrice(100000,inflation(2000*EconomyStore.SCORE_SCALE,2000,new java.math.BigDecimal("2.5")))==102500);
        check(EconomyStore.scoreForMillis(EconomyStore.SCORE_SCALE,500)==50000);
        Map<String,String> a=new LinkedHashMap<>();a.put("cores","4");a.put("socket","A");
        Map<String,String> b=new LinkedHashMap<>();b.put("cores","16");b.put("socket","B");
        Product p=new Product("odc:cpu_a","parts","CPU","A",1000,0,1,a,"cores"),q=new Product("odc:cpu_b","parts","CPU","B",2000,0,1,b,"cores");
        Product assembledOffer=new Product("odc:prebuilt_test","prebuilt","prebuilt","Ready server",3000,0,1,Collections.emptyMap(),"");
        Product chassisProduct=new Product("odc:chassis_test","server","chassis","Empty chassis",2000,0,1,Collections.emptyMap(),"");
        List<Product> catalog=Arrays.asList(p,q,assembledOffer,chassisProduct);
        check(new ArrayList<>(catalogGroups(catalog)).equals(Arrays.asList("parts","network","power","server","prebuilt","other")));
        check(catalogCategories(catalog,"prebuilt").equals(Collections.singleton("prebuilt")));
        check(catalogCategories(catalog,"server").equals(Collections.singleton("chassis")));
        check(catalogGroups(Collections.singletonList(p)).contains("prebuilt"));
        check(catalogCategories(Collections.singletonList(p),"prebuilt").equals(Collections.singleton("prebuilt")));
        check(query(catalog,"prebuilt","",Collections.emptyMap(),new Filter(),PRICE_ASC).equals(Collections.singletonList(assembledOffer)));
        // Full catalogue order and relocation are navigation-only. Technical product groups remain unchanged.
        String[][] layout={
            {"parts","BOARD","CPU","CPU_COOLER","GPU","GPU_COOLER","HDD","SSD","NVME","PCIE","NIC","RAM","PSU"},
            {"network","network_cable","patch","radio","switch","terminal"},
            {"power","power_cable","transformer"},
            {"server","chassis","control","rack","FAN","chiller","pipe"},
            {"prebuilt","prebuilt"},
            {"other","assembly","repair","spares","misc","decor"}
        };
        List<Product> full=new ArrayList<>();
        int sku=0;
        for(String[] section:layout)for(int i=1;i<section.length;i++){
            String category=section[i],technicalGroup=section[0];
            if(category.equals("FAN"))technicalGroup="parts";
            if(category.equals("assembly"))technicalGroup="server";
            if(category.equals("chiller")||category.equals("pipe"))technicalGroup="cooling";
            full.add(new Product("odc:catalog_test_"+sku++,technicalGroup,category,category,100,0,1,Collections.emptyMap(),""));
        }
        Collections.reverse(full);
        Set<String> seen=new HashSet<>();
        for(String[] section:layout){
            List<String> expected=Arrays.asList(section).subList(1,section.length);
            check(new ArrayList<>(catalogCategories(full,section[0])).equals(expected));
            for(String cat:expected){
                check(seen.add(cat)&&catalogGroup(cat).equals(section[0]));
                check(query(full,cat,"",Collections.emptyMap(),new Filter(),PRICE_ASC).size()==1);
            }
        }
        check(seen.size()==full.size()&&catalogCategories(full,"parts").size()==12);
        check(catalogGroup("future_equipment").equals("other"));
        Product fan=full.stream().filter(x->x.category.equals("FAN")).findFirst().get();
        check(fan.group.equals("parts")&&catalogGroup(fan.category).equals("server"));
        Filter f=new Filter();List<Product> all=Arrays.asList(p,q);Map<String,String> names=new HashMap<>();names.put(q.id,"Процессор Б");
        check(query(all,"CPU","процессор",names,f,0).equals(Collections.singletonList(q)));
        check(query(all,"CPU","",names,f,PRICE_DESC).get(0)==q);check(query(all,"CPU","",names,f,PRICE_ASC).get(0)==p);
        f.toggle("socket","A");f.toggle("socket","B");f.ranges.put("cores",new String[]{"8","20"});check(query(all,"CPU","",names,f,0).equals(Collections.singletonList(q)));
        f.toggle("socket","B");check(query(all,"CPU","",names,f,0).isEmpty());f.clear();check(query(all,"CPU","",names,f,0).size()==2);
        check(filterKeys("PSU").equals(Arrays.asList("price","tier","watts","efficiency")));
        check(filterKeys("CPU").containsAll(Arrays.asList("socket","cores","mhz"))&&!filterKeys("CPU").contains("criticalC")&&!filterKeys("CPU").contains("heatCapacity"));
        check(filterKeys("HDD").containsAll(Arrays.asList("gb","speed"))&&!filterKeys("HDD").contains("interface"));
        check(filterKeys("").equals(Collections.singletonList("price")));
        NumericFacet power=new NumericFacet("watts",Arrays.asList("1000","500","650","1500","750","1000.0"));
        check(power.values.size()==5&&power.text(0).equals("500")&&power.text(power.last()).equals("1500"));
        check(power.indexAt(-100,19,105)==0&&power.indexAt(999,19,105)==power.last());
        for(int i=0;i<=power.last();i++)check(power.indexAt(power.position(i,19,105),19,105)==i);
        check(power.handle(19,19,105,0,4)==0&&power.handle(124,19,105,0,4)==1);
        power.move(f,0,2);power.move(f,1,3);check(Arrays.equals(power.bounds(f),new int[]{2,3}));
        power.move(f,0,4);check(Arrays.equals(power.bounds(f),new int[]{3,3}));
        power.move(f,1,0);check(Arrays.equals(power.bounds(f),new int[]{3,3}));
        power.move(f,0,0);power.move(f,1,4);check(!f.ranges.containsKey("watts"));
        NumericFacet cores=new NumericFacet("cores",Arrays.asList("4","16"));
        cores.move(f,0,1);check(query(all,"CPU","",names,f,PRICE_ASC).equals(Collections.singletonList(q)));
        f.clear();NumericFacet prices=new NumericFacet("price",Arrays.asList("1.000","2.000"));
        prices.move(f,1,0);check(query(all,"CPU","",names,f,PRICE_ASC).equals(Collections.singletonList(p)));f.clear();
        check(VISIBLE_PRODUCTS==6&&productOffset(100,9)==3&&productOffset(1,6)==0&&productOffset(-1,15)==0&&productOffset(2,15)==2);
        Path path=Files.createTempDirectory("odns-test");
        UUID bank,nonce=UUID.randomUUID();OdnsJournal.Order o;UUID taskId=UUID.randomUUID();
        try{
            try(EconomyStore store=EconomyStore.open(path.resolve("finance"))){
                bank=store.bank("Player",UUID.randomUUID()).id;
                check(store.totalScore()==0);
                EconomyStore.TaskMark mark=new EconomyStore.TaskMark(taskId,1,new byte[]{1});
                store.postTaskBatch(Collections.emptyList(),Collections.singletonList(mark),step);
                check(store.totalScore()==step);
                try{store.postTaskBatch(Collections.emptyList(),Collections.singletonList(mark),step);throw new AssertionError("Replayed score");}catch(IllegalStateException expected){checks++;}
                store.postTaskBatch(Collections.emptyList(),Collections.singletonList(new EconomyStore.TaskMark(taskId,2,new byte[]{2})),step);
                check(store.totalScore()==2*step);store.checkpoint();
                store.postSystem(EconomyStore.Operation.credit("grant",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,10000,bank,"test",0,null));
                OdnsJournal j=new OdnsJournal(path.resolve("orders"));o=new OdnsJournal.Order(bank,nonce,p.id,0,3,3000,OdnsJournal.Stage.PREPARED);j.prepare(o);
                check(store.receipt(o.key())==null);check(j.pending(bank).stage==OdnsJournal.Stage.PREPARED);
                EconomyStore.Operation op=EconomyStore.Operation.debit(o.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,o.total,bank,"ODNS",0,null);
                check(store.postSystem(op).ok());check(store.postSystem(op).ok());check(store.account(bank).nc==7000);
                check(store.postSystem(EconomyStore.Operation.debit("tooMuch",EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,8000,bank,"ODNS",0,null)).status==EconomyStore.Status.INSUFFICIENT);
                check(store.account(bank).nc==7000);
            }
            try(EconomyStore store=EconomyStore.open(path.resolve("finance"))){
                check(store.totalScore()==2*step);
                OdnsJournal j=new OdnsJournal(path.resolve("orders"));check(store.receipt(o.key()).ok());check(j.pending(bank).stage==OdnsJournal.Stage.PREPARED);
                j.transition(o,OdnsJournal.Stage.DELIVERING);
                check(new OdnsJournal(path.resolve("orders")).pending(bank).stage==OdnsJournal.Stage.DELIVERING);
                try{j.prepare(o);throw new AssertionError("Duplicate pending accepted");}catch(java.io.IOException expected){checks++;}
                j.transition(o.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);check(j.pending(bank)==null);check(Files.exists(j.archive(o)));
                try{j.prepare(o);throw new AssertionError("Duplicate archive accepted");}catch(java.io.IOException expected){checks++;}
                check(store.account(bank).nc==7000);
                OdnsJournal.Order starter=new OdnsJournal.Order(bank,OdnsJournal.STARTER_NONCE,"odc:rack",0,1,0,OdnsJournal.Stage.PREPARED);
                j.prepare(starter);
                j.transition(starter,OdnsJournal.Stage.DELIVERING);
                OdnsJournal restarted=new OdnsJournal(path.resolve("orders"));
                check(!restarted.starterClaimed(bank)&&restarted.pending(bank).starter());
                restarted.transition(restarted.pending(bank),OdnsJournal.Stage.DONE);
                check(new OdnsJournal(path.resolve("orders")).starterClaimed(bank)&&store.receipt(starter.key())==null);
                check(store.account(bank).nc==7000);
                try{restarted.prepare(starter);throw new AssertionError("Duplicate starter accepted");}catch(java.io.IOException expected){checks++;}
            }
        }finally{EconomyStoreTest.cleanup(path);}
        check(BalanceEconomy.current().assemblyFee==1300000);
        BalanceEconomy.ServerOffer offer=BalanceEconomy.current().serverOffers.get("odc:prebuilt_cpu");
        String[] configuration=offer.components();
        OdnsRules.Configuration config=new OdnsRules.Configuration(offer.chassis,configuration);
        check(config.ready());
        Map<String,Product> catalogue=new HashMap<>();
        catalogue.put(offer.chassis,new Product(offer.chassis,"server","chassis","body",100,0,1,Collections.emptyMap(),""));
        for(String id:configuration)if(!"none".equals(id))catalogue.put(id,new Product(id,"parts","CPU",id,10,0,1,Collections.emptyMap(),""));
        long looseCost=OdnsRules.Configuration.cost(catalogue,offer.chassis,configuration,25,false,5);
        check(OdnsRules.Configuration.cost(catalogue,offer.chassis,configuration,25,true,5)==looseCost+125);
        check(OdnsRules.Configuration.looseItems(offer.chassis,configuration,5).get("odc:ram_susung_server_16")==5);
        String[] noNic=configuration.clone();noNic[ServerSpec.PCIE]="none";
        OdnsRules.Configuration disconnected=new OdnsRules.Configuration(offer.chassis,noNic);
        check(disconnected.compatible()&&disconnected.state()==ServerSpec.READY&&!disconnected.hasNetwork()&&!disconnected.ready());
        rejects(()->cartTotal(Collections.singletonList(new CartLine(offer.chassis,1,true,noNic)),catalogue,25));
        check(cartTotal(Collections.singletonList(new CartLine(offer.chassis,1,false,noNic)),catalogue,25)>0);
        BalanceEconomy.ServerOffer storageOffer=BalanceEconomy.current().serverOffers.get("odc:prebuilt_storage");
        String[] onboard=storageOffer.components();onboard[ServerSpec.PCIE]="none";
        OdnsRules.Configuration onboardConfig=new OdnsRules.Configuration(storageOffer.chassis,onboard);
        check(onboardConfig.hasNetwork()&&onboardConfig.ready());
        configuration[ServerSpec.PSU]="none";
        config=new OdnsRules.Configuration(offer.chassis,configuration);check(config.compatible()&&!config.ready()&&config.state()==ServerSpec.NO_PSU);
        configuration[ServerSpec.RAM]="odc:cpu_introll_corex_4770";check(!new OdnsRules.Configuration(offer.chassis,configuration).compatible());
        // Mixed checkout: ordinary goods, ready-made product, and two custom delivery modes.
        catalogue.put(p.id,p);
        catalogue.put(offer.id,new Product(offer.id,"prebuilt","prebuilt",offer.name,150,0,1,Collections.emptyMap(),""));
        CartLine goods=new CartLine(p.id,3,false,new String[0]);
        CartLine prebuilt=new CartLine(offer.id,2,false,new String[0]);
        String[] snapshot=offer.components();
        CartLine built=new CartLine(offer.chassis,5,true,snapshot);
        CartLine kit=new CartLine(offer.chassis,2,false,snapshot);
        snapshot[0]="none";
        check(built.components()[0].equals(offer.components()[0])&&!built.same(kit)&&built.same(built.quantity(1)));
        List<CartLine> cart=Arrays.asList(goods,prebuilt,built,kit);
        long mixed=cartTotal(cart,catalogue,25);
        check(mixed==3000+300+looseCost+125+Configuration.cost(catalogue,offer.chassis,offer.components(),25,false,2));
        check(cartTotal(Arrays.asList(goods.quantity(4),prebuilt,built,kit),catalogue,25)==mixed+1000);
        rejects(()->cartTotal(Collections.emptyList(),catalogue,25));
        rejects(()->cartTotal(Collections.nCopies(CART_LINES+1,goods),catalogue,25));
        rejects(()->cartTotal(Collections.singletonList(new CartLine("odc:missing",1,false,new String[0])),catalogue,25));
        rejects(()->new CartLine(p.id,65,false,new String[0]));
        rejects(()->new CartLine(p.id,1,true,new String[0]));
        rejects(()->cartTotal(Collections.singletonList(new CartLine(offer.chassis,1,true,configuration)),catalogue,25));
        rejects(()->cartTotal(Collections.nCopies(CART_LINES,kit.quantity(64)),catalogue,25));
        catalogue.put(p.id,new Product(p.id,"parts","CPU","A",1100,0,1,a,"cores"));
        check(cartTotal(cart,catalogue,25)==mixed+300);
        catalogue.put(p.id,p);
        Path assemblyPath=Files.createTempDirectory("odns-assembly");
        try{
            String[] components=new String[ServerSpec.COUNT];Arrays.fill(components,"none");components[0]="odc:board_asbrick_h81_s";
            OdnsJournal.Order order=new OdnsJournal.Order(UUID.randomUUID(),UUID.randomUUID(),"odc:chassis_1u",0,2,1000,OdnsJournal.Stage.PREPARED,components);
            components[0]="none";
            OdnsJournal journal=new OdnsJournal(assemblyPath);journal.prepare(order);
            OdnsJournal.Order loaded=new OdnsJournal(assemblyPath).pending(order.bank);
            check(loaded.components()[0].equals("odc:board_asbrick_h81_s")&&loaded.count==2);
            OdnsJournal.Order loose=new OdnsJournal.Order(UUID.randomUUID(),UUID.randomUUID(),"odc:chassis_1u",0,5,1000,OdnsJournal.Stage.PREPARED,offer.components(),true);
            journal.prepare(loose);check(journal.pending(loose.bank).loose&&journal.pending(loose.bank).count==5);
            List<OdnsJournal.Line> delivery=new ArrayList<>(Arrays.asList(
                new OdnsJournal.Line(p.id,0,3,new String[0],false),
                new OdnsJournal.Line(offer.chassis,0,2,offer.components(),false),
                new OdnsJournal.Line(offer.chassis,0,5,built.components(),false),
                new OdnsJournal.Line(offer.chassis,0,2,kit.components(),true)));
            UUID mixedBank=UUID.randomUUID(),mixedNonce=UUID.randomUUID();
            OdnsJournal.Order batch=new OdnsJournal.Order(mixedBank,mixedNonce,mixed,OdnsJournal.Stage.PREPARED,delivery);
            delivery.clear();journal.prepare(batch);
            OdnsJournal.Order restored=new OdnsJournal(assemblyPath).pending(mixedBank);
            check(restored.lines.size()==4&&restored.total==mixed&&restored.lines.get(2).count==5&&restored.lines.get(3).loose);
            check(Arrays.equals(restored.lines.get(3).components(),kit.components()));
            journal.transition(restored,OdnsJournal.Stage.DELIVERING);
            check(new OdnsJournal(assemblyPath).pending(mixedBank).stage==OdnsJournal.Stage.DELIVERING);
            journal.transition(restored.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);
            check(journal.pending(mixedBank)==null&&Files.exists(journal.archive(batch)));
            try(EconomyStore store=EconomyStore.open(assemblyPath.resolve("finance"))){
                UUID owner=store.bank("MixedCheckout",UUID.randomUUID()).id;
                store.postSystem(EconomyStore.Operation.credit("cart-grant",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,mixed+100,owner,"test",0,null));
                OdnsJournal.Order paid=new OdnsJournal.Order(owner,UUID.randomUUID(),mixed,OdnsJournal.Stage.PREPARED,batch.lines);
                journal.prepare(paid);
                EconomyStore.Operation debit=EconomyStore.Operation.debit(paid.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,paid.total,owner,"cart",0,null);
                check(store.postSystem(debit).ok()&&store.postSystem(debit).ok()&&store.account(owner).nc==100);
                check(store.receipt(paid.key()).ok()&&journal.pending(owner).lines.size()==4);
            }
            // Read the exact pre-cart binary layout (v3), rather than only testing the new writer.
            UUID oldBank=UUID.randomUUID(),oldNonce=UUID.randomUUID();
            java.io.ByteArrayOutputStream oldBytes=new java.io.ByteArrayOutputStream();
            try(java.io.DataOutputStream d=new java.io.DataOutputStream(oldBytes)){
                d.writeInt(3);d.writeUTF(oldBank.toString());d.writeUTF(oldNonce.toString());d.writeUTF(offer.chassis);
                d.writeInt(0);d.writeInt(2);d.writeLong(123);d.writeByte(OdnsJournal.Stage.PREPARED.ordinal());
                d.writeInt(53);for(String part:offer.components())d.writeUTF(part);d.writeBoolean(true);
            }
            byte[] oldBody=oldBytes.toByteArray();java.util.zip.CRC32 oldCrc=new java.util.zip.CRC32();oldCrc.update(oldBody);
            try(java.io.DataOutputStream d=new java.io.DataOutputStream(Files.newOutputStream(journal.active(oldBank)))){
                d.writeInt(oldBody.length);d.write(oldBody);d.writeInt((int)oldCrc.getValue());
            }
            check(journal.pending(oldBank).lines.size()==1&&journal.pending(oldBank).loose&&journal.pending(oldBank).total==123);
            journal.transition(loaded,OdnsJournal.Stage.DELIVERING);
            check(new OdnsJournal(assemblyPath).pending(order.bank).components()[0].equals("odc:board_asbrick_h81_s"));
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(assemblyPath)){for(Path entry:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(entry);}}
        System.out.println("PASS ODNS: "+checks+" pricing, filter, purchase and journal checks");
    }
}
