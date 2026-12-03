package odc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable balances for prices and rules. Player and market state live in EconomyStore. */
final class BalanceEconomy {
    static final String PRICE_FILE="economy/prices.json", ODNS_FILE="economy/odns.json",
        INCOME_FILE="economy/income.json", EXCHANGE_FILE="economy/exchange.json",
        TRENDS_FILE="economy/exchange_trends.json";
    final Map<String,Long> prices;
    final long assemblyFee;
    final Map<String,ServerOffer> serverOffers;
    final BigDecimal multiplier,inflationPercent,maxInflationPercent,ncoinPerScoreMilli;
    final int inflationScoreStep,servicePenaltyPeriods;
    final double miningFactor,serviceFactor,scoreFactor;
    final long miningInterval,serviceInterval,serviceNotice;
    final Contracts contracts;
    final ExchangeMarket.Config exchange;
    final OdnsRules.PromotionConfig promotions;

    BalanceEconomy(BalanceData data,Workload.Catalog workloads){
        BalanceData.Row odns=Infrastructure.only(data,ODNS_FILE,"odns");
        assemblyFee=odns.whole("assemblyFeeMilliNCoin");
        multiplier=odns.decimal("worldPriceMultiplier");
        if(multiplier.stripTrailingZeros().scale()>6)throw odns.error("worldPriceMultiplier","at most six decimal places");
        inflationPercent=odns.decimal("inflationPercent");inflationScoreStep=odns.integer("inflationScoreStep");
        maxInflationPercent=odns.decimal("maxInflationPercent");
        try{promotions=new OdnsRules.PromotionConfig(odns.flag("categoryDiscountEnabled"),odns.integer("categoryIntervalHours"),
            odns.integer("categoryDiscountMinPercent"),odns.integer("categoryDiscountMaxPercent"),odns.flag("randomDiscountEnabled"),
            odns.integer("randomIntervalMinDays"),odns.integer("randomIntervalMaxDays"),odns.integer("randomDurationMinHours"),
            odns.integer("randomDurationMaxHours"),odns.integer("randomDiscountMinPercent"),odns.integer("randomDiscountMaxPercent"));}
        catch(IllegalArgumentException ex){throw odns.error("promotions",ex.getMessage());}
        Set<String> products=new HashSet<>();
        for(String file:data.fileNames())if(file.startsWith("hardware/")||file.startsWith("infrastructure/"))products.addAll(data.ids(file));
        products.remove("odc:test_rack");products.remove("odc:creative_battery");
        products.removeIf(id->id.startsWith("odc:telecom_tower_section_"));
        if(!products.equals(data.ids(PRICE_FILE)))throw BalanceData.invalid(PRICE_FILE,"each existing ODNS product needs exactly one price");
        Map<String,Long> stock=new LinkedHashMap<>();
        for(BalanceData.Row row:data.rows(PRICE_FILE)){
            long price=row.whole("basePriceMilliNCoin");
            try{OdnsRules.price(price,multiplier);}
            catch(IllegalArgumentException|ArithmeticException e){throw row.error("basePriceMilliNCoin",e.getMessage());}
            stock.put(row.text("id"),price);
        }
        prices=Collections.unmodifiableMap(stock);
        Map<String,ServerOffer> offers=new LinkedHashMap<>();
        for(BalanceData.Row row:data.rows("economy/prebuilt_servers.json")){
            ServerOffer offer=new ServerOffer(row,data);
            try{OdnsRules.price(offer.price,multiplier);}catch(IllegalArgumentException|ArithmeticException e){throw row.error("serverPriceMilliNCoin",e.getMessage());}
            if(stock.containsKey(offer.id)||!offer.id.startsWith("odc:prebuilt_")||offers.put(offer.id,offer)!=null)throw row.error("id","invalid server offer ID");
        }
        if(offers.size()>64)throw BalanceData.invalid("economy/prebuilt_servers.json","at most 64 offers");
        serverOffers=Collections.unmodifiableMap(offers);
        BalanceData.Row income=Infrastructure.only(data,INCOME_FILE,"income");
        ncoinPerScoreMilli=income.decimal("ncoinPerScoreMilli");
        miningFactor=income.number("miningFactor");serviceFactor=income.number("serviceFactor");scoreFactor=income.number("scoreFactor");
        miningInterval=1000L*income.integer("miningIntervalSeconds");serviceInterval=1000L*income.integer("serviceIntervalSeconds");
        serviceNotice=1000L*income.integer("serviceNoticeSeconds");servicePenaltyPeriods=income.integer("servicePenaltyPeriods");
        contracts=new Contracts(data,workloads);
        exchange=exchange(data);
    }

    static final class ServerOffer {
        final String id,name,chassis;final long price;final boolean enabled;
        private final String[] components=new String[ServerSpec.COUNT];
        ServerOffer(BalanceData.Row row,BalanceData data){
            id=row.text("id");name=row.text("name");chassis=row.text("chassis");price=row.whole("serverPriceMilliNCoin");enabled=row.flag("enabled");
            if(ChassisSpec.byId(chassis.substring(4))==null)throw row.error("chassis","unknown chassis");
            Set<String> hardware=new HashSet<>();
            for(String file:data.fileNames())if(file.startsWith("hardware/"))hardware.addAll(data.ids(file));
            for(int i=0;i<components.length;i++){
                String id=row.text("slot"+i);
                if(!"none".equals(id)&&!hardware.contains(id))throw row.error("slot"+i,"unknown component "+id);
                components[i]=id;
            }
        }
        String[] components(){return components.clone();}
        ChassisSpec chassis(){return ChassisSpec.byId(chassis.substring(4));}
        int[] parts(){
            int[] p=new int[components.length];
            for(int i=0;i<p.length;i++)if(!"none".equals(components[i]))p[i]=Part.byId(components[i]).index;
            return p;
        }
        boolean ready(){return ServerSpec.state(chassis(),parts())==ServerSpec.READY;}
    }
    static final class Contracts {
        private final BalanceData.Row[] tiers,sizes,rules,deadlines,grace;
        private final List<List<Integer>> contractTypes=new ArrayList<>();
        final int expiresMin,expiresMax,refreshSeconds,offersPerPlayer,deadlineSizingCores,bonusPercent,singlePercent,fixedPercent,pinnedPercent;
        final int developedScore;
        Contracts(BalanceData data,Workload.Catalog workloads){
            tiers=series(data,"tiers","tier",3);sizes=series(data,"sizes","size",6);rules=series(data,"rules","rule",8);
            deadlines=series(data,"deadlines","deadline",5);grace=series(data,"grace","grace",4);
            requireWeights(java.util.Arrays.copyOf(sizes,sizes.length-1));requireWeights(rules);
            for(int i=0;i<tiers.length;i++){
                List<Integer> types=workloads.contracts(i+1);
                if(types.isEmpty())throw tiers[i].error("weight","no contract workloads in this tier");
                contractTypes.add(types);
            }
            for(int i=1;i<deadlines.length;i++)if(deadlineMinutes(i)<=deadlineMinutes(i-1))
                throw deadlines[i].error("minutes","must exceed the preceding deadline window");
            for(int i=0;i<rules.length;i++){
                if(timed(i)!=(i==2||i==4||i>=6)||continuous(i)!=(i==3||i>=5))
                    throw rules[i].error("timed","rule behavior belongs to the contract identity");
            }
            BalanceData.Row row=Infrastructure.only(data,"economy/contract_market.json","contract_market");
            expiresMin=row.integer("offerExpiresMinMinutes");expiresMax=row.integer("offerExpiresMaxMinutes");
            if(expiresMax<expiresMin)throw row.error("offerExpiresMaxMinutes","must be at least the minimum expiration");
            refreshSeconds=row.integer("refreshSeconds");offersPerPlayer=row.integer("offersPerPlayer");
            deadlineSizingCores=row.integer("deadlineSizingCores");bonusPercent=row.integer("deadlineBonusMaxPercent");
            singlePercent=row.integer("singleServerPercent");fixedPercent=row.integer("fixedAllocationPercent");
            pinnedPercent=row.integer("pinnedHardwarePercent");
            developedScore=row.integer("developedScore");
        }
        private static BalanceData.Row[] series(BalanceData data,String file,String key,int count){
            String path="economy/contract_"+file+".json";
            BalanceData.Row[] rows=new BalanceData.Row[count];
            String[] ids=new String[count];
            for(int i=0;i<count;i++){ids[i]="contract_"+key+"_"+(i+1);rows[i]=data.row(path,"odc:"+ids[i]);}
            Infrastructure.requireIds(data,path,ids);
            return rows;
        }
        private static void requireWeights(BalanceData.Row[] rows){
            for(BalanceData.Row row:rows)if(row.integer("weight")>0)return;
            throw rows[0].error("weight","at least one weight must be positive");
        }
        private int pick(java.util.Random random,BalanceData.Row[] rows){
            int total=0;for(BalanceData.Row row:rows)total+=row.integer("weight");
            int n=random.nextInt(total);
            for(int i=0;i<rows.length;i++){n-=rows[i].integer("weight");if(n<0)return i;}
            throw new AssertionError("contract weight");
        }
        int pickType(java.util.Random r){return pickType(r,0);}
        int pickType(java.util.Random r,long score){
            double progress=Math.min(1,score/(EconomyStore.SCORE_SCALE*(double)developedScore));
            double[] weights=new double[tiers.length];
            double total=0;
            for(int i=0;i<tiers.length;i++){
                weights[i]=Math.max(1,tiers[i].integer("weight")*(1-progress)+tiers[i].integer("developedWeight")*progress);
                total+=weights[i];
            }
            double n=r.nextDouble()*total;
            for(int i=0;i<weights.length;i++){
                n-=weights[i];
                if(n<0)return pickTier(r,i+1,false);
            }
            throw new AssertionError("contract tier weight");
        }
        int pickTier(java.util.Random r,int tier,boolean introductory){
            List<Integer> set=contractTypes.get(tier-1);
            if(introductory){
                // Always offer one job that can be run on the kit's two-core CPU without a GPU.
                return set.get(r.nextBoolean()?0:set.size()-1);
            }
            return set.get(r.nextInt(set.size()));
        }
        int pickSize(java.util.Random r,int tier){
            int count=tier==1?sizes.length-1:sizes.length, total=0;
            for(int i=0;i<count;i++)total+=sizes[i].integer("weight");
            int n=r.nextInt(total);
            for(int i=0;i<count;i++){
                n-=sizes[i].integer("weight");
                if(n<0)return i;
            }
            throw new AssertionError("contract size weight");
        }
        int pickSize(java.util.Random r){return pickSize(r,2);}
        int pickRule(java.util.Random r){return pick(r,rules);}
        BigDecimal goal(int size){return sizes[size].decimal("goalMultiplier");}
        BigDecimal price(int size){return sizes[size].decimal("priceMultiplier");}
        BigDecimal fee(int rule){return rules[rule].decimal("feeMultiplier");}
        BigDecimal reward(int rule){return rules[rule].decimal("rewardMultiplier");}
        BigDecimal penalty(int rule){return rules[rule].decimal("penaltyPercent").movePointLeft(2);}
        BigDecimal tierReward(int tier){return tiers[tier-1].decimal("rewardMultiplier");}
        boolean timed(int rule){return rules[rule].flag("timed");}
        boolean continuous(int rule){return rule>=0&&rule<rules.length&&rules[rule].flag("continuous");}
        int deadlineCount(){return deadlines.length;}
        int deadlineMinutes(int i){return deadlines[i].integer("minutes");}
        int graceSeconds(java.util.Random r){return grace[r.nextInt(grace.length)].integer("seconds");}
    }

    private static ExchangeMarket.Config exchange(BalanceData data){
        BalanceData.Row row=Infrastructure.only(data,EXCHANGE_FILE,"exchange");
        String[] ids={"bull","bear","sideways"};
        Infrastructure.requireIds(data,TRENDS_FILE,ids);
        double[] weights=new double[3],low=new double[3],high=new double[3];
        for(int i=0;i<ids.length;i++){
            BalanceData.Row trend=data.row(TRENDS_FILE,"odc:"+ids[i]);
            weights[i]=trend.number("weight");low[i]=trend.number("minChangePercent");high[i]=trend.number("maxChangePercent");
        }
        try{return new ExchangeMarket.Config(row.whole("initialRateMilliNCoin"),row.whole("minRateMilliNCoin"),row.whole("maxRateMilliNCoin"),
            row.whole("updateIntervalTicks"),row.whole("minTrendTicks"),row.whole("maxTrendTicks"),row.whole("historyRetentionTicks"),weights,low,high,row.integer("feePercent"));}
        catch(IllegalArgumentException e){throw row.error("updateIntervalTicks",e.getMessage());}
    }

    static BalanceEconomy current(){return BalanceCatalog.current().economy;}
    long interval(int type){return Workload.contract(type)?1000:Workload.service(type)?serviceInterval:miningInterval;}
    double factor(int type){return Workload.contract(type)?scoreFactor:Workload.service(type)?serviceFactor:miningFactor;}
    /** Planning input only; never used as an actual allocation or credited income. */
    static long previewCompute(String value){
        try{BigDecimal score=new BigDecimal(value);if(score.signum()<=0||score.compareTo(BigDecimal.valueOf(100000))>0)return 0;return score.multiply(BigDecimal.valueOf(TaskEngine.SCALE)).longValueExact();}catch(IllegalArgumentException|ArithmeticException invalid){return 0;}
    }
    long previewReward(int type,long compute,long millis){
        if(Workload.contract(type)||compute<=0||millis<=0)return 0;
        return java.math.BigInteger.valueOf(ratePerSecond(type,compute)).multiply(java.math.BigInteger.valueOf(millis)).divide(java.math.BigInteger.valueOf(1000L*TaskEngine.SCALE)).min(java.math.BigInteger.valueOf(Long.MAX_VALUE)).longValue();
    }
    long previewPenalty(int type,long compute){
        if(!Workload.service(type))return 0;
        long payment=previewReward(type,compute,interval(type));
        long total=0;for(int i=0;i<servicePenaltyPeriods;i++)total=EventJournal.saturate(total,payment);return total;
    }
    long ratePerSecond(int type,long compute){
        return Math.round(compute*factor(type)*(Workload.contract(type)?1:1000));
    }

    BigDecimal priceMultiplier(long score){
        return multiplier.multiply(OdnsRules.inflation(score,inflationScoreStep,inflationPercent,maxInflationPercent));
    }

    long contractGoal(int type,int size){
        return Math.max(1,java.math.BigDecimal.valueOf(Workload.at(type).score).multiply(contracts.goal(size))
            .setScale(0,java.math.RoundingMode.HALF_UP).longValueExact());
    }
    BigDecimal contractStandard(int type,int size){
        Workload w=Workload.at(type);
        return BigDecimal.valueOf(w.score).multiply(ncoinPerScoreMilli).multiply(contracts.tierReward(w.tier))
            .multiply(contracts.price(size));
    }
}
