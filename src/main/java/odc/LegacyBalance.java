package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraftforge.common.config.Configuration;

/** Converts the legacy Forge config and price overrides into the lower-priority layer once. */
final class LegacyBalance {
    private LegacyBalance(){}

    static void migrate(Path config,Path forgeConfig)throws IOException{
        Path root=BalanceProfiles.root(config), target=root.resolve("legacy.json");
        if(Files.exists(target))return;
        BalanceCatalog defaults=BalanceCatalog.defaults();
        Configuration old=new Configuration(forgeConfig.toFile());
        old.load();
        JsonObject overrides=new JsonObject();
        String energy="energy", cooling="cooling", power=Infrastructure.POWER_FILE, thermal=Infrastructure.THERMAL_FILE;
        Infrastructure i=defaults.infrastructure;
        integer(old,overrides,energy,"creativeBatteryOutput",i.creativeBatteryWatts,1,1000000,Infrastructure.CREATIVE,"creative_battery","outputWatts");
        for(int tier=1;tier<=3;tier++)
            integer(old,overrides,energy,"transformerT"+tier+"Watts",i.transformerWatts(tier),1,TransformerCore.MAX_WATTS,
                Infrastructure.TRANSFORMERS,"transformer_t"+tier,"outputWatts");
        integer(old,overrides,energy,"heMilliJoulesPerUnit",i.power.heMilliJoules,1,100000000,power,"power","heMilliJoulesPerUnit");
        integer(old,overrides,energy,"feMilliJoulesPerUnit",i.power.feMilliJoules,1,100000000,power,"power","feMilliJoulesPerUnit");
        integer(old,overrides,energy,"powerFluctuationPercent",i.power.fluctuationPercent,0,100,power,"power","powerFluctuationPercent");
        integer(old,overrides,energy,"externalShortfallWindows",i.power.externalShortfallWindows,1,10,power,"power","externalShortfallWindows");
        decimal(old,overrides,cooling,"ambientTemperature",(float)i.thermal.ambient,thermal,"thermal","ambientTemperatureC");
        integer(old,overrides,cooling,"thermalFailurePercent",i.thermal.failurePercent,0,100,thermal,"thermal","failurePercent");

        BalanceEconomy e=defaults.economy;
        String income=BalanceEconomy.INCOME_FILE, odns=BalanceEconomy.ODNS_FILE;
        if(old.hasKey("tasks","NCoinPerScore")){
            BigDecimal price=new BigDecimal((double)old.getFloat("NCoinPerScore","tasks",.01f,0,100,"")).movePointRight(3).stripTrailingZeros();
            if(price.scale()>120)price=price.setScale(120,java.math.RoundingMode.HALF_UP);
            if(price.compareTo(e.ncoinPerScoreMilli)!=0)set(overrides,income,"income","ncoinPerScoreMilli",price);
        }
        decimal(old,overrides,"tasks","miningFactor",(float)e.miningFactor,income,"income","miningFactor");
        decimal(old,overrides,"tasks","serviceFactor",(float)e.serviceFactor,income,"income","serviceFactor");
        decimal(old,overrides,"tasks","scoreFactor",(float)e.scoreFactor,income,"income","scoreFactor");
        if(old.hasKey("odns","worldPriceMultiplier")){
            BigDecimal multiplier=OdnsRules.multiplier(old.getCategory("odns").get("worldPriceMultiplier").getString());
            if(multiplier.compareTo(e.multiplier)!=0)set(overrides,odns,"odns","worldPriceMultiplier",multiplier);
        }
        integer(old,overrides,"odns","inflationScoreStep",e.inflationScoreStep,1,Integer.MAX_VALUE,odns,"odns","inflationScoreStep");
        decimal(old,overrides,"odns","inflationPercent",e.inflationPercent.floatValue(),odns,"odns","inflationPercent");
        exchange(old,overrides,e.exchange);
        for(Map.Entry<String,Long> row:LegacyPrices.load(config,e.prices,BigDecimal.ONE).entrySet())
            if(!row.getValue().equals(e.prices.get(row.getKey())))
                set(overrides,BalanceEconomy.PRICE_FILE,row.getKey().substring(4),"basePriceMilliNCoin",row.getValue());

        // Check the imported layer before creating its marker or publishing any catalog.
        new BalanceCatalog(BalanceData.merge(defaults.data,overrides,null));
        Path backup=root.resolve("backups").resolve("odc.cfg");
        Files.createDirectories(backup.getParent());
        if(Files.isRegularFile(forgeConfig)&&Files.notExists(backup))Files.copy(forgeConfig,backup);
        LegacyPrices.atomicWrite(target,BalanceData.encoded(overrides));
    }

    private static void exchange(Configuration old,JsonObject out,ExchangeMarket.Config e){
        String file=BalanceEconomy.EXCHANGE_FILE;
        String[] keys={"initialRate","minRate","maxRate","rateUpdateIntervalDays","trendMinDurationDays","trendMaxDurationDays","historyRetentionDays"};
        String[] fields={"initialRateMilliNCoin","minRateMilliNCoin","maxRateMilliNCoin","updateIntervalTicks","minTrendTicks","maxTrendTicks","historyRetentionTicks"};
        long[] baseline={e.initial,e.min,e.max,e.interval,e.trendMin,e.trendMax,e.retention};
        for(int i=0;i<keys.length;i++)if(old.hasKey("exchange",keys[i])){
            String value=old.getCategory("exchange").get(keys[i]).getString();
            long converted=i<3?EconomyStore.amount(value):ExchangeMarket.ticks(value);
            if(converted!=baseline[i])set(out,file,"exchange",fields[i],converted);
        }
        String[] trends={"bull","bear","sideways"};
        String[] suffix={"MarketWeight","MinChangePercent","MaxChangePercent"};
        String[] names={"weight","minChangePercent","maxChangePercent"};
        for(int i=0;i<trends.length;i++){
            double[] initial={e.weight(i),e.low(i),e.high(i)};
            for(int j=0;j<names.length;j++){
                String key=trends[i]+suffix[j];
                if(old.hasKey("exchange",key)){
                    BigDecimal value=new BigDecimal(old.getCategory("exchange").get(key).getString());
                    if(value.compareTo(BigDecimal.valueOf(initial[j]))!=0)set(out,BalanceEconomy.TRENDS_FILE,trends[i],names[j],value);
                }
            }
        }
    }

    private static void integer(Configuration cfg,JsonObject out,String group,String key,int standard,int min,int max,String file,String id,String field){
        if(!cfg.hasKey(group,key))return;
        int value=cfg.getInt(key,group,standard,min,max,"");
        if(value!=standard)set(out,file,id,field,value);
    }
    private static void decimal(Configuration cfg,JsonObject out,String group,String key,float standard,String file,String id,String field){
        if(!cfg.hasKey(group,key))return;
        float value=cfg.getFloat(key,group,standard,0,100,"");
        if(value!=standard)set(out,file,id,field,new BigDecimal(Float.toString(value)));
    }
    private static void set(JsonObject out,String file,String id,String field,Number value){
        JsonArray rows=out.getAsJsonArray(file);
        if(rows==null){rows=new JsonArray();out.add(file,rows);}
        id="odc:"+id;
        for(com.google.gson.JsonElement entry:rows){
            JsonObject row=entry.getAsJsonObject();
            if(id.equals(row.get("id").getAsString())){row.addProperty(field,value);return;}
        }
        JsonObject row=new JsonObject();row.addProperty("id",id);row.addProperty(field,value);rows.add(row);
    }
}
