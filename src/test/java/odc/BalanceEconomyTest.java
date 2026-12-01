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
        check(balance.prices.size()==142,"all ODNS products");
        check(balance.prices.get("odc:pool_configurator")==25000L,"pool tool price");
        check(balance.serverOffers.size()==8,"prebuilt catalog and spare slots");
        check(balance.serverOffers.values().stream().filter(x->x.enabled).count()==3,"three default offers");
        for(BalanceEconomy.ServerOffer offer:balance.serverOffers.values())if(offer.enabled){
            check(offer.ready(),"compatible default server: "+offer.id);
            String[] copy=offer.components();copy[0]="none";
            check(!offer.components()[0].equals("none"),"immutable configuration");
            long sum=balance.prices.get(offer.chassis);
            for(String id:offer.components())if(!"none".equals(id))sum+=balance.prices.get(id);
            check(offer.price>sum,"assembly markup: "+offer.id);
        }
        check(balance.prices.get("odc:cpu_introll_celoron_g1820")==90000L,"CPU price in milli-NCoin");
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<Workload.count();i++)check(ids.add(Workload.at(i).id),"unique workload ID");
        check(ids.size()==38&&Workload.at(0).netTenths()==8&&Workload.at(15).netTenths()==1600,"network units");
        check(Workload.at(15).preview(5).cpu==20&&Workload.at(15).preview(5).netTenths==8000,"task preview");
        check(OdnsRules.inflatedPrice(90000,balance.multiplier.multiply(
            OdnsRules.inflation(8000*EconomyStore.SCORE_SCALE,balance.inflationScoreStep,balance.inflationPercent)))==99000,"linear inflation");
        check(balance.exchange.initial==100000&&balance.exchange.interval==12000,"exchange defaults");
        OdnsRules.PromotionConfig c=balance.promotions;
        check(c.dailyHours==24&&c.dailyMin==3&&c.dailyMax==5&&c.intervalMin==3&&c.intervalMax==7&&c.durationMin==12&&c.durationMax==24&&c.randomMin==30&&c.randomMax==65,"promotion defaults");
        java.util.List<String> cats=java.util.Arrays.asList("CPU","GPU"),items=java.util.Arrays.asList("odc:a","odc:b");
        OdnsRules.Promotions promo=new OdnsRules.Promotions();
        check(promo.advance(c,123,0,cats,items)&&promo.categoryUntil==24000&&promo.categoryPercent>=3&&promo.categoryPercent<=5,"daily category");
        check(promo.nextSpecial>=72000&&promo.nextSpecial<=168000&&promo.special.isEmpty(),"random first interval");
        String initial=promo.category;
        check(!promo.advance(c,123,23999,cats,items),"stable category before boundary");
        check(promo.advance(c,123,24000,cats,items)&&!initial.equals(promo.category),"category rotates");
        long start=promo.nextSpecial;
        promo.advance(c,123,start,cats,items);
        check(items.contains(promo.special)&&promo.specialPercent>=30&&promo.specialPercent<=65,"random single product");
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
