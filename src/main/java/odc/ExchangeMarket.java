package odc;

import java.io.*;
import java.math.*;
import java.security.*;
import java.nio.ByteBuffer;
import java.util.*;

/** World market, deterministic from a private durable seed. All rates are milli-NC per KC. */
final class ExchangeMarket {
    static final long DAY=24000, OFFSET=6000, MAX_CLOCK=Long.MAX_VALUE/4;
    static final int MAX_POINTS=8192, MAX_EVENTS=64;
    enum Trend { BULL, BEAR, SIDEWAYS }
    static final class Config {
        final long initial,min,max,interval,trendMin,trendMax,retention;
        final int feePercent;
        private final double[] weights,low,high;
        Config(long initial,long min,long max,long interval,long trendMin,long trendMax,long retention,
               double[] weights,double[] low,double[] high){
            this(initial,min,max,interval,trendMin,trendMax,retention,weights,low,high,0);
        }
        Config(long initial,long min,long max,long interval,long trendMin,long trendMax,long retention,
               double[] weights,double[] low,double[] high,int feePercent){
            if(min<1||max<min||initial<min||initial>max||max>1000000000L||
               interval<240||interval>365*DAY||trendMin<240||trendMax<trendMin||trendMax>365*DAY||
               retention<DAY||retention>3650*DAY||retention/interval+2>MAX_POINTS||feePercent<0||feePercent>50)
                throw new IllegalArgumentException("Invalid exchange rate, interval, trend duration or history capacity");
            this.initial=initial;this.min=min;this.max=max;this.interval=interval;this.trendMin=trendMin;this.trendMax=trendMax;this.retention=retention;
            this.feePercent=feePercent;
            this.weights=weights.clone();this.low=low.clone();this.high=high.clone();
            if(weights.length!=3||low.length!=3||high.length!=3)throw new IllegalArgumentException("Three market trends required");
            double total=0;int enabled=0;
            for(int i=0;i<3;i++){
                if(!Double.isFinite(weights[i])||weights[i]<0||weights[i]>1000000||!Double.isFinite(low[i])||!Double.isFinite(high[i])||low[i]<=-100||high[i]>100||low[i]>high[i])
                    throw new IllegalArgumentException("Invalid exchange trend parameters");
                total+=weights[i];if(weights[i]>0)enabled++;
            }
            if(total<=0||enabled<2)throw new IllegalArgumentException("At least two positive trend weights required");
        }
        static Config defaults(){return BalanceEconomy.current().exchange;}
        double weight(int trend){return weights[trend];}
        double low(int trend){return low[trend];}
        double high(int trend){return high[trend];}
    }
    static long ticks(String days){return new BigDecimal(days).multiply(BigDecimal.valueOf(DAY)).setScale(0,RoundingMode.HALF_UP).longValueExact();}
    static long clock(long worldTime){return Math.max(0,Math.min(MAX_CLOCK,worldTime>MAX_CLOCK-OFFSET?MAX_CLOCK:worldTime+OFFSET));}
    static long nextBoundary(long time,long interval){return (time/interval+1)*interval;}
    /** Exact-only cost, no spread or hidden rounding fee. */
    static long cost(long kc,long rate){
        if(kc<=0||rate<=0||rate>1000000000L)throw new IllegalArgumentException("Invalid exchange amount/rate");
        BigInteger[] parts=BigInteger.valueOf(kc).multiply(BigInteger.valueOf(rate)).divideAndRemainder(BigInteger.valueOf(1000));
        if(parts[1].signum()!=0)throw new IllegalArgumentException("Amount must be a multiple of "+stepSize(rate)+" milli-KC");
        return parts[0].longValueExact();
    }
    static long stepSize(long rate){if(rate<=0)throw new IllegalArgumentException("Invalid rate");return 1000/BigInteger.valueOf(rate).gcd(BigInteger.valueOf(1000)).longValueExact();}
    static final long MIN_TRADE_KC=1000; // 1 KC; the exact settlement step is independent.
    static long tradeCost(long kc,long rate){
        if(kc<MIN_TRADE_KC)throw new IllegalArgumentException("Minimum exchange amount is 1 KC");
        return cost(kc,rate);
    }
    static long fee(long gross,int percent){
        if(gross<0||percent<0||percent>50)throw new IllegalArgumentException("Invalid exchange commission");
        return (gross/100)*percent+((gross%100)*percent+50)/100;
    }
    static long net(boolean buy,long gross,int percent){
        long fee=fee(gross,percent);
        return buy?Math.addExact(gross,fee):gross-fee;
    }
    /** Floor the percentage budget to a legal exact-price quantity; never spend more than selected.
     * Also respect the receiving account's remaining representable balance. */
    static long percentageQuantity(boolean buy,long bank,long wallet,long rate,int percent){
        return percentageQuantity(buy,bank,wallet,rate,percent,0);
    }
    static long percentageQuantity(boolean buy,long bank,long wallet,long rate,int percent,int feePercent){
        if(bank<0||wallet<0||rate<=0||rate>1000000000L||percent<1||percent>100)
            throw new IllegalArgumentException("Invalid percentage selection");
        if(feePercent<0||feePercent>50)throw new IllegalArgumentException("Invalid exchange commission");
        BigInteger scale=BigInteger.valueOf(1000),r=BigInteger.valueOf(rate),hundred=BigInteger.valueOf(100);
        BigInteger selected=BigInteger.valueOf(buy?bank:wallet).multiply(BigInteger.valueOf(percent)).divide(BigInteger.valueOf(100));
        BigInteger gross=buy?selected.multiply(hundred).add(BigInteger.valueOf(49)).divide(BigInteger.valueOf(100+feePercent)):
            BigInteger.valueOf(Long.MAX_VALUE-bank).multiply(hundred).add(BigInteger.valueOf(50)).divide(BigInteger.valueOf(100-feePercent));
        BigInteger limit=gross.min(BigInteger.valueOf(Long.MAX_VALUE)).multiply(scale).divide(r)
            .min(buy?BigInteger.valueOf(Long.MAX_VALUE-wallet):selected);
        BigInteger step=BigInteger.valueOf(stepSize(rate));
        long kc=limit.divide(step).multiply(step).longValueExact();
        return kc>=MIN_TRADE_KC?kc:0;
    }
    static boolean canTrade(boolean buy,long bank,long wallet,long kc,long rate){
        return canTrade(buy,bank,wallet,kc,rate,0);
    }
    static boolean canTrade(boolean buy,long bank,long wallet,long kc,long rate,int feePercent){
        try{
            long nc=net(buy,tradeCost(kc,rate),feePercent);
            return bank>=0&&wallet>=0&&(buy?bank>=nc&&Long.MAX_VALUE-wallet>=kc:wallet>=kc&&Long.MAX_VALUE-bank>=nc);
        }catch(IllegalArgumentException|ArithmeticException e){return false;}
    }
    static final class Point {
        final long time,rate,period;final Trend trend;
        Point(long time,long rate,long period,Trend trend){this.time=time;this.rate=rate;this.period=period;this.trend=trend;}
    }
    static final class State {
        final long rate,period,last,trendStart,trendEnd,next,interval,cursor,randomIndex;
        final Trend trend;private final byte[] seed;final List<Point> history;
        State(long rate,long period,long last,Trend trend,long trendStart,long trendEnd,long next,long interval,long cursor,long randomIndex,byte[] seed,List<Point> history){
            this.rate=rate;this.period=period;this.last=last;this.trend=trend;this.trendStart=trendStart;this.trendEnd=trendEnd;this.next=next;this.interval=interval;this.cursor=cursor;this.randomIndex=randomIndex;this.seed=seed.clone();this.history=Collections.unmodifiableList(new ArrayList<>(history));
            if(rate<=0||rate>1000000000L||period<0||last<0||trendStart<0||trendEnd<=trendStart||trendStart>cursor||trendEnd<=cursor||last>cursor||next<=cursor||interval<240||interval>365*DAY||cursor>MAX_CLOCK||randomIndex<0||seed.length!=32||history.isEmpty()||history.size()>MAX_POINTS)
                throw new IllegalArgumentException("Invalid market state");
            long prev=-1,prevPeriod=-1;
            for(Point p:history){if(p.time<=prev||p.period<=prevPeriod||p.rate<=0||p.rate>1000000000L||p.time>last||p.period>period)throw new IllegalArgumentException("Invalid market history");prev=p.time;prevPeriod=p.period;}
            Point end=history.get(history.size()-1);if(end.time!=last||end.period!=period||end.rate!=rate)throw new IllegalArgumentException("Market history mismatch");
        }
        boolean ready(long now,Config c){return interval==c.interval&&rate>=c.min&&rate<=c.max&&Math.min(next,trendEnd)>now;}
        List<Point> page(int offset,int count){
            if(offset<0||count<0||count>256)throw new IllegalArgumentException("Invalid market page");
            int start=Math.min(offset,history.size());return Collections.unmodifiableList(new ArrayList<>(history.subList(start,Math.min(history.size(),start+count))));
        }
    }
    private static final class RandomStream {
        final byte[] seed;long index;
        RandomStream(byte[] seed,long index){this.seed=seed;this.index=index;}
        double unit(){
            try{
                MessageDigest m=MessageDigest.getInstance("SHA-256");m.update(seed);m.update(ByteBuffer.allocate(8).putLong(index).array());index=Math.addExact(index,1);
                return (ByteBuffer.wrap(m.digest()).getLong()>>>11)*0x1.0p-53;
            }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        }
    }
    private static Trend choose(Config c,Trend old,RandomStream r){
        double total=0;for(Trend t:Trend.values())if(t!=old)total+=c.weights[t.ordinal()];
        double pick=r.unit()*total;Trend fallback=null;
        for(Trend t:Trend.values())if(t!=old&&c.weights[t.ordinal()]>0){fallback=t;pick-=c.weights[t.ordinal()];if(pick<0)return t;}
        return Objects.requireNonNull(fallback);
    }
    private static long duration(Config c,RandomStream r){return c.trendMin+(long)(r.unit()*(c.trendMax-c.trendMin+1));}
    static State initial(Config c,long now,byte[] seed){
        RandomStream r=new RandomStream(seed,0);Trend trend=choose(c,null,r);long end=now+duration(c,r);
        return new State(c.initial,0,now,trend,now,end,nextBoundary(now,c.interval),c.interval,now,r.index,seed,Collections.singletonList(new Point(now,c.initial,0,trend)));
    }
    static long change(long rate,Config c,Trend t,double unit){
        int i=t.ordinal();double pct=c.low[i]+unit*(c.high[i]-c.low[i]);
        long n=BigDecimal.valueOf(rate).multiply(BigDecimal.ONE.add(BigDecimal.valueOf(pct).movePointLeft(2))).setScale(0,RoundingMode.HALF_UP).longValueExact();
        return Math.max(c.min,Math.min(c.max,n));
    }
    /** At most MAX_EVENTS per invocation. Backlog is processed in order; no trading until caught up. */
    static State advance(State s,Config c,long now){
        if(s.ready(now,c)&&(s.history.size()==1||s.history.get(0).time>=Math.max(0,Math.max(now,s.cursor)-c.retention)))return s;
        long rate=s.rate,period=s.period,last=s.last,start=s.trendStart,end=s.trendEnd,cursor=s.cursor,next=s.next;
        Trend trend=s.trend;boolean dirty=false;
        List<Point> points=new ArrayList<>(s.history);RandomStream r=new RandomStream(s.seed,s.randomIndex);
        if(s.interval!=c.interval){next=nextBoundary(Math.max(cursor,now),c.interval);dirty=true;}
        for(int i=0;i<MAX_EVENTS&&Math.min(next,end)<=now;i++){
            long time=Math.min(next,end);cursor=time;dirty=true;
            if(end==time){trend=choose(c,trend,r);start=time;end=time+duration(c,r);}
            if(next==time){rate=change(rate,c,trend,r.unit());period=Math.addExact(period,1);last=time;points.add(new Point(time,rate,period,trend));next=time+c.interval;}
        }
        // A changed bound applies immediately, creates a new quote revision at a new logical timestamp.
        // If clock is rolled back, defer until the next real market observation.
        if((rate<c.min||rate>c.max)&&now>cursor&&Math.min(next,end)>now){
            rate=Math.max(c.min,Math.min(c.max,rate));period=Math.addExact(period,1);last=cursor=now;points.add(new Point(now,rate,period,trend));dirty=true;
        }
        long cutoff=Math.max(0,Math.min(Math.max(now,cursor),Math.min(next,end)-1)-c.retention);
        // Keep latest observation even when the update interval exceeds retention.
        int remove=0;while(remove<points.size()-1&&(points.get(remove).time<cutoff||points.size()-remove>MAX_POINTS))remove++;
        if(remove>0){points=new ArrayList<>(points.subList(remove,points.size()));dirty=true;}
        return dirty?new State(rate,period,last,trend,start,end,next,c.interval,cursor,r.index,s.seed,points):s;
    }
    static void write(DataOutputStream out,State s)throws IOException{
        out.writeLong(s.rate);out.writeLong(s.period);out.writeLong(s.last);out.writeByte(s.trend.ordinal());out.writeLong(s.trendStart);out.writeLong(s.trendEnd);out.writeLong(s.next);out.writeLong(s.interval);out.writeLong(s.cursor);out.writeLong(s.randomIndex);out.write(s.seed);out.writeInt(s.history.size());
        for(Point p:s.history){out.writeLong(p.time);out.writeLong(p.rate);out.writeLong(p.period);out.writeByte(p.trend.ordinal());}
    }
    static State read(DataInputStream in)throws IOException{
        long rate=in.readLong(),period=in.readLong(),last=in.readLong();Trend trend=Trend.values()[in.readUnsignedByte()];long start=in.readLong(),end=in.readLong(),next=in.readLong(),interval=in.readLong(),cursor=in.readLong(),index=in.readLong();byte[] seed=new byte[32];in.readFully(seed);
        int n=in.readInt();if(n<1||n>MAX_POINTS)throw new IOException("Invalid market history count");List<Point> points=new ArrayList<>();
        while(n-->0)points.add(new Point(in.readLong(),in.readLong(),in.readLong(),Trend.values()[in.readUnsignedByte()]));
        return new State(rate,period,last,trend,start,end,next,interval,cursor,index,seed,points);
    }
}
