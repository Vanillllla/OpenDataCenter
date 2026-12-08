package odc;

import com.google.gson.JsonObject;
import java.math.*;
import static odc.OmazonCatalog.*;

/** Money is rounded once per server adjustment; an entire order uses its quoted unit price. */
final class OmazonRules {
    final int max,initial,restock;
    final long stockTicks,priceTicks,low,high;
    final BigDecimal growth,decay;
    OmazonRules(JsonObject product,long base){
        JsonObject s=optional(product,"stock"),d=optional(product,"dynamicPricing");
        max=s==null?-1:integer(s,"max",64,1,Integer.MAX_VALUE);
        initial=s==null?-1:integer(s,"initial",max,0,max);
        restock=s==null?0:integer(s,"restockAmount",1,0,Integer.MAX_VALUE);
        stockTicks=s==null?0:20L*integer(s,"restockIntervalSeconds",60,1,Integer.MAX_VALUE);
        priceTicks=d==null?0:20L*integer(d,"decreaseIntervalSeconds",60,1,Integer.MAX_VALUE);
        if(d==null)d=new JsonObject();
        BigDecimal min=number(d,"minMultiplier","1"),upper=number(d,"maxMultiplier",priceTicks==0?"1":"5");
        require(min.signum()>0&&min.compareTo(BigDecimal.ONE)<=0&&upper.compareTo(BigDecimal.ONE)>=0,"invalid price bounds");
        low=Math.max(1,money(min.multiply(BigDecimal.valueOf(base))));high=money(upper.multiply(BigDecimal.valueOf(base)));
        BigDecimal up=number(d,"increasePercent","2"),down=number(d,"decreasePercent","5");
        require(up.signum()>=0&&up.compareTo(BigDecimal.valueOf(10000))<=0&&down.signum()>=0&&down.compareTo(BigDecimal.valueOf(100))<=0,"invalid percentages");
        growth=BigDecimal.ONE.add(up.movePointLeft(2));decay=BigDecimal.ONE.subtract(down.movePointLeft(2));
    }
    static long money(BigDecimal value){return value.setScale(0,RoundingMode.HALF_UP).longValueExact();}
    long adjust(long price,long steps,boolean sale){
        if(priceTicks==0||steps<=0)return price;
        BigDecimal factor=sale?growth:decay,value=BigDecimal.valueOf(price);
        BigDecimal limit=BigDecimal.valueOf(high),floor=BigDecimal.valueOf(low);
        // Cap the squared factor too, keeping even Long.MAX_VALUE ticks bounded.
        BigDecimal cap=limit.add(BigDecimal.ONE), tiny=BigDecimal.ONE.divide(cap,MathContext.DECIMAL128);
        while(steps>0){
            if((steps&1)!=0)value=value.multiply(factor,MathContext.DECIMAL128).min(limit).max(floor);
            steps>>>=1;
            factor=factor.multiply(factor,MathContext.DECIMAL128).min(cap);
            if(factor.compareTo(tiny)<0)factor=BigDecimal.ZERO;
        }
        return money(value);
    }
    int replenish(int stock,long periods){
        if(max<0)return -1;
        return stock+(int)Math.min(max-stock,Math.min(periods,Integer.MAX_VALUE)*(long)restock);
    }
}
