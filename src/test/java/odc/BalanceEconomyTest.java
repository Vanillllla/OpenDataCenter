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
        check(balance.prices.size()==141,"all ODNS products");
        check(balance.prices.get("odc:cpu_introll_celoron_g1820")==90000L,"CPU price in milli-NCoin");
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<Workload.count();i++)check(ids.add(Workload.at(i).id),"unique workload ID");
        check(ids.size()==38&&Workload.at(0).netTenths()==8&&Workload.at(15).netTenths()==1600,"network units");
        check(Workload.at(15).preview(5).cpu==20&&Workload.at(15).preview(5).netTenths==8000,"task preview");
        check(OdnsRules.inflatedPrice(90000,balance.multiplier.multiply(
            OdnsRules.inflation(8000*EconomyStore.SCORE_SCALE,balance.inflationScoreStep,balance.inflationPercent)))==99000,"linear inflation");
        check(balance.exchange.initial==100000&&balance.exchange.interval==12000,"exchange defaults");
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
