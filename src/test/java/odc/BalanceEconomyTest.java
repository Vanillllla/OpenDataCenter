package odc;

import com.google.gson.JsonArray;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.stream.Stream;

public final class BalanceEconomyTest {
    public static void main(String[] args)throws Exception{
        BalanceEconomy balance=BalanceEconomy.current();
        check(balance.prices.size()==248,"all ODNS and ODigiKey products");
        check(balance.prices.get("odc:pool_configurator")==400000L,"pool tool price");
        check(balance.prices.get("odc:liquid_chiller_t1")==38400000L,"infrastructure price: odc:liquid_chiller_t1");
        check(balance.prices.get("odc:liquid_chiller_t2")==168000000L,"infrastructure price: odc:liquid_chiller_t2");
        check(balance.prices.get("odc:liquid_chiller_t3")==580000000L,"infrastructure price: odc:liquid_chiller_t3");
        check(balance.prices.get("odc:network_terminal")==4400000L,"infrastructure price: odc:network_terminal");
        check(balance.prices.get("odc:network_terminal_t2")==92000000L,"infrastructure price: odc:network_terminal_t2");
        check(balance.prices.get("odc:network_terminal_t3")==460000000L,"infrastructure price: odc:network_terminal_t3");
        check(balance.prices.get("odc:transformer_t1")==9600000L,"infrastructure price: odc:transformer_t1");
        check(balance.prices.get("odc:transformer_t2")==92000000L,"infrastructure price: odc:transformer_t2");
        check(balance.prices.get("odc:transformer_t3")==388000000L,"infrastructure price: odc:transformer_t3");
        check(balance.serverOffers.size()==23,"prebuilt catalog and spare slots");
        check(balance.serverOffers.values().stream().filter(x->x.enabled).count()==18,"18 default offers");
        for(BalanceEconomy.ServerOffer offer:balance.serverOffers.values())if(offer.enabled){
            check(offer.ready(),"compatible default server: "+offer.id);
            String[] copy=offer.components();copy[0]="none";
            check(!offer.components()[0].equals("none"),"immutable configuration");
            long sum=balance.prices.get(offer.chassis);
            for(String id:offer.components())if(!"none".equals(id))sum+=balance.prices.get(id);
            check(offer.price*100==sum*93,"prebuilt discount: "+offer.id);
        }
        check(balance.prices.get("odc:cpu_introll_celoron_g1820")==880000L,"CPU price in milli-NCoin");
        BalanceEconomy.ServerOffer starter=balance.serverOffers.get("odc:prebuilt_starter_reference");
        int[] parts=starter.parts();
        TaskEngine.Node node=new TaskEngine.Node(new java.util.UUID(0,1),0,100,parts,null,starter.chassis());
        for(int type:new int[]{9,11,21}){
            TaskEngine.Task task=new TaskEngine.Task(type,type);task.enabled=true;
            FixedResources.Ledger ledger=new FixedResources.Ledger(java.util.Collections.singletonList(node),
                new int[]{200},100,java.util.Collections.emptySet(),java.util.Collections.emptyList(),null);
            task.bindings.addAll(MaxResourceAllocator.allocate(task,ledger,false));
            check(FixedResources.evaluate(task,ledger,true).result.units>0,"starter workload "+type);
        }
        check(ServerSpec.nic(parts)==1000&&ServerSpec.maxInputWatts(parts)>0,"starter NIC and PSU");
        java.util.Locale previous=java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
        try{
            java.util.Locale.setDefault(java.util.Locale.Category.FORMAT,java.util.Locale.US);
            check(EconomyStore.formatNC(1500000).equals("1,500"),"whole NCoin");
            check(EconomyStore.formatNC(-1500010).equals("-1,500.01"),"exact fractional NCoin and debt");
            check(EconomyStore.format(1125).equals("1.125"),"exact KC");
        }finally{java.util.Locale.setDefault(java.util.Locale.Category.FORMAT,previous);}
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<Workload.count();i++)check(ids.add(Workload.at(i).id),"unique workload ID");
        check(ids.size()==38&&Workload.at(0).netTenths()==8&&Workload.at(15).netTenths()==1600,"network units");
        check(Workload.at(15).preview(5).cpu==20&&Workload.at(15).preview(5).netTenths==8000,"task preview");
        long sample=125000;
        for(int i=0;i<Workload.count();i++){Workload w=Workload.at(i);long reference=w.referenceRate();check(reference>=Math.round(TaskEngine.SCALE*w.x),"reference includes task multiplier "+i);check(reference==w.referenceRate(),"stable reference "+i);}
        Workload cpuMining=Workload.at(0);double cpuMin=Double.POSITIVE_INFINITY,ramMin=Double.POSITIVE_INFINITY;for(Part p:Part.models()){if(p.kind==Part.Kind.CPU)cpuMin=Math.min(cpuMin,p.mhz*cpuMining.weight(0));if(p.kind==Part.Kind.RAM)ramMin=Math.min(ramMin,p.mhz*cpuMining.weight(3));}
        check(cpuMining.referenceRate()==Math.round((TaskEngine.SCALE+cpuMin+ramMin)*cpuMining.x),"CPU mining reference uses catalog and multiplier");
        for(int type:new int[]{0,21}){long duration=balance.interval(type);long expected=balance.ratePerSecond(type,sample)*duration/(1000L*TaskEngine.SCALE);check(balance.previewReward(type,sample,duration)==expected,"preview uses settlement rate");}
        check(balance.previewReward(21,2*TaskEngine.SCALE,balance.interval(21))==2*balance.previewReward(21,TaskEngine.SCALE,balance.interval(21)),"service forecast scales with units");
        check(balance.previewPenalty(21,sample)==balance.servicePenaltyPeriods*balance.previewReward(21,sample,balance.interval(21))&&balance.previewPenalty(0,sample)==0&&balance.previewReward(9,sample,1000)==0,"penalty and contract forecast");
        long firstStep=balance.inflationScoreStep*EconomyStore.SCORE_SCALE;
        check(balance.priceMultiplier(firstStep).compareTo(new BigDecimal("1.01"))==0,"first inflation step");
        check(balance.priceMultiplier(Long.MAX_VALUE).compareTo(new BigDecimal("3.50"))==0,"inflation cap");
        check(OdnsRules.inflation(Long.MAX_VALUE,1,BigDecimal.ZERO,new BigDecimal("250")).compareTo(BigDecimal.ONE)==0,"disabled inflation");
        check(balance.exchange.initial==1500000&&balance.exchange.interval==6000,"exchange defaults");
        OdnsRules.PromotionConfig c=balance.promotions;
        check(c.dailyHours==24&&c.dailyMin==8&&c.dailyMax==15&&c.intervalMin==3&&c.intervalMax==7&&c.durationMin==12&&c.durationMax==24&&c.randomMin==19&&c.randomMax==38,"promotion defaults");
        java.util.List<String> cats=java.util.Arrays.asList("CPU","GPU"),items=java.util.Arrays.asList("odc:a","odc:b");
        OdnsRules.Promotions promo=new OdnsRules.Promotions();
        check(promo.advance(c,123,0,cats,items)&&promo.categoryUntil==24000&&promo.categoryPercent>=8&&promo.categoryPercent<=15,"daily category");
        check(promo.nextSpecial>=72000&&promo.nextSpecial<=168000&&promo.special.isEmpty(),"random first interval");
        String initial=promo.category;
        check(!promo.advance(c,123,23999,cats,items),"stable category before boundary");
        check(promo.advance(c,123,24000,cats,items)&&!initial.equals(promo.category),"category rotates");
        long start=promo.nextSpecial;
        promo.advance(c,123,start,cats,items);
        check(items.contains(promo.special)&&promo.specialPercent>=19&&promo.specialPercent<=38,"random single product");
        check(promo.specialUntil-start>=12000&&promo.specialUntil-start<=24000,"random duration");
        check(promo.nextSpecial-start>=72000&&promo.nextSpecial-start<=168000,"next randomized interval");
        promo.advance(c,123,promo.specialUntil,cats,items);check(promo.special.isEmpty()&&promo.specialPercent==0,"expiry");
        OdnsRules.PromotionConfig fixed=new OdnsRules.PromotionConfig(true,24,5,5,true,3,3,12,12,40,40);
        promo.advance(fixed,123,200000,cats,items);check(promo.nextSpecial==272000&&promo.categoryPercent==5,"fixed intervals");
        promo.advance(fixed,123,272000,cats,items);check(promo.specialUntil==284000&&promo.specialPercent==40&&promo.nextSpecial==344000,"fixed duration and rate");
        check(OdnsRules.discountedPrice(100000,new BigDecimal("1.1"),5,40)==62700,"discounts applied multiplicatively after inflation");
        check(OdnsRules.discountedPrice(1,BigDecimal.ONE,99,99)==1,"positive minimum price");
        try{new OdnsRules.PromotionConfig(true,24,5,3,true,3,7,12,24,30,65);throw new AssertionError("inverted range accepted");}catch(IllegalArgumentException expected){}

        String file="workloads/mining.json";
        BalanceData.Source source=name->BalanceData.resource("default/"+name);
        JsonArray rows=BalanceData.read(source,file).getAsJsonArray();
        rows.get(0).getAsJsonObject().addProperty("cpuWeight",7);
        byte[] replacement=rows.toString().getBytes(StandardCharsets.UTF_8);
        Workload.Catalog edited=new Workload.Catalog(BalanceData.load(name->name.equals(file)?new ByteArrayInputStream(replacement):source.open(name)));
        check(edited.at(0).weight(0)==7&&edited.at(3).weight(0)==3&&Workload.at(0).weight(0)==3,"per-task independent weights");

        Path config=Files.createTempDirectory("odc-price-migration");
        try{
            Path legacy=config.resolve("odns-prices.properties");
            Files.write(legacy,"odc\\:cpu_introll_celoron_g1820=123.456\n".getBytes(StandardCharsets.US_ASCII));
            check(LegacyPrices.load(config,balance.prices,BigDecimal.ONE).get("odc:cpu_introll_celoron_g1820")==123456,"custom legacy price");
            Files.write(legacy,"odc\\:cpu_introll_celoron_g1820=2.000\n".getBytes(StandardCharsets.US_ASCII));
            check(LegacyPrices.load(config,balance.prices,BigDecimal.ONE).get("odc:cpu_introll_celoron_g1820")==123456,"legacy import occurs once");
            check(Files.isRegularFile(config.resolve("odc/balance/backups/odns-prices.properties")),"legacy backup");
        }finally{
            try(Stream<Path> walk=Files.walk(config)){
                for(Path p:walk.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(p);
            }
        }
        System.out.println("PASS balance economy: workloads, integer currency, linear inflation, exchange and one-time ODNS migration");
    }
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
}
