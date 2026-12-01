package odc;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import static odc.EconomyStore.*;
import odc.EconomyStore.Currency;

public final class ExchangeEngineTest {
    private static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("Exchange check "+checks);}
    static UUID id(){return UUID.randomUUID();}
    static ExchangeMarket.Config config(long interval,long retention){
        return new ExchangeMarket.Config(100000,20000,500000,interval,48000,168000,retention,new double[]{1,1,1},new double[]{-4,-10,-3},new double[]{10,4,3});
    }
    static ExchangeMarket.State catchup(ExchangeMarket.State s,ExchangeMarket.Config c,long now){
        for(int i=0;i<10000&&!s.ready(now,c);i++)s=ExchangeMarket.advance(s,c,now);
        check(s.ready(now,c));return s;
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-exchange-");
        try{
            market();percentages();quotes();ledger(root);commission(root.resolve("commission"));
            System.out.println("PASS ExchangeEngine: "+checks+" checks");
        }finally{EconomyStoreTest.cleanup(root);}
    }
    static void market()throws Exception{
        ExchangeMarket.Config c=ExchangeMarket.Config.defaults();byte[] seed=new byte[32];Arrays.fill(seed,(byte)7);
        check(ExchangeMarket.clock(6000)==12000&&ExchangeMarket.clock(18000)==24000);
        check(ExchangeMarket.ticks("0.25")==6000&&ExchangeMarket.ticks("0.5")==12000);
        ExchangeMarket.State s=ExchangeMarket.initial(c,6000,seed);
        check(s.rate==1500000&&s.next==12000&&s.history.size()==1);
        check(ExchangeMarket.advance(s,c,11999)==s);
        s=ExchangeMarket.advance(s,c,12000);check(s.period==1&&s.last==12000);
        s=ExchangeMarket.advance(s,c,24000);check(s.period==3&&s.last==24000);
        check(ExchangeMarket.advance(s,c,12000)==s);
        long oldEnd=s.trendEnd;ExchangeMarket.Config quarter=new ExchangeMarket.Config(1500000,100000,5000000,3000,48000,168000,2400000,new double[]{1,1,1},new double[]{-4,-10,-3},new double[]{10,4,3});
        ExchangeMarket.State changed=ExchangeMarket.advance(s,quarter,24000);
        check(changed.period==s.period&&changed.trendEnd==oldEnd&&changed.next==27000);
        check(ExchangeMarket.advance(changed,quarter,27000).period==4);
        ExchangeMarket.State big=catchup(s,c,24000*400L);
        check(big.history.size()<=402&&big.history.get(0).time>=big.last-c.retention);
        check(big.rate>=c.min&&big.rate<=c.max&&big.page(0,128).size()==128);
        ExchangeMarket.State gradual=s;for(long now=36000;now<=24000*400L;now+=12000)gradual=catchup(gradual,c,now);
        check(big.rate==gradual.rate&&big.period==gradual.period&&big.trend==gradual.trend&&big.trendEnd==gradual.trendEnd);
        check(big.trendEnd-big.trendStart>=c.trendMin&&big.trendEnd-big.trendStart<=c.trendMax);
        for(ExchangeMarket.Trend trend:ExchangeMarket.Trend.values()){
            double sum=0;boolean up=false,down=false;
            for(int i=0;i<1000;i++){long v=ExchangeMarket.change(1500000,c,trend,i/1000d);sum+=v-1500000;up|=v>1500000;down|=v<1500000;}
            check(up&&down);check(trend==ExchangeMarket.Trend.BULL?sum>0:trend==ExchangeMarket.Trend.BEAR?sum<0:Math.abs(sum)<25000);
        }
        check(ExchangeMarket.change(c.max,c,ExchangeMarket.Trend.BULL,.99)==c.max);
        check(ExchangeMarket.change(c.min,c,ExchangeMarket.Trend.BEAR,.01)==c.min);
        check(ExchangeMarket.cost(2500,100000)==250000);
        check(ExchangeMarket.stepSize(100001)==1000&&ExchangeMarket.cost(1000,100001)==100001);
        try{ExchangeMarket.cost(1,100001);throw new AssertionError("rounded trade");}catch(IllegalArgumentException expected){checks++;}
        try{ExchangeMarket.cost(Long.MAX_VALUE,100000);throw new AssertionError("overflow");}catch(ArithmeticException expected){checks++;}
        try{config(0,2400000);throw new AssertionError("invalid interval");}catch(IllegalArgumentException expected){checks++;}
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();ExchangeMarket.write(new DataOutputStream(bytes),big);
        ExchangeMarket.State read=ExchangeMarket.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(read.rate==big.rate&&read.period==big.period&&read.history.size()==big.history.size());
        check(catchup(read,c,24000*401L).rate==catchup(big,c,24000*401L).rate);
    }
    static void percentages(){
        for(int p:new int[]{25,50,75,100}){
            check(ExchangeMarket.percentageQuantity(true,400000,0,100000,p)==40L*p);
            check(ExchangeMarket.percentageQuantity(false,0,4000,100000,p)==40L*p);
        }
        check(ExchangeMarket.percentageQuantity(true,399999,0,100000,25)==0);
        check(ExchangeMarket.percentageQuantity(false,0,3999,100001,25)==0);
        check(ExchangeMarket.percentageQuantity(true,250000,0,100001,100)==2000);
        check(ExchangeMarket.percentageQuantity(false,0,2750,100001,100)==2000);
        check(ExchangeMarket.percentageQuantity(false,0,2750,100000,100)==2750);
        check(ExchangeMarket.percentageQuantity(true,Long.MAX_VALUE,Long.MAX_VALUE-500,1,100)==0);
        check(ExchangeMarket.percentageQuantity(false,Long.MAX_VALUE-100,Long.MAX_VALUE,100000,100)==0);
        for(long rate:new long[]{1,17,100000,100001,100005,999999999}){
            for(int p:new int[]{25,50,75,100}){
                long balance=987654321;
                long buy=ExchangeMarket.percentageQuantity(true,balance,0,rate,p);
                if(buy>0){
                    check(ExchangeMarket.cost(buy,rate)<=balance*p/100);
                    check(ExchangeMarket.canTrade(true,balance,0,buy,rate));
                    check(ExchangeMarket.cost(buy+ExchangeMarket.stepSize(rate),rate)>balance*p/100);
                }
                long sell=ExchangeMarket.percentageQuantity(false,0,balance,rate,p);
                if(sell>0){check(sell<=balance*p/100&&sell%ExchangeMarket.stepSize(rate)==0);check(ExchangeMarket.canTrade(false,0,balance,sell,rate));}
            }
        }
        long max=ExchangeMarket.percentageQuantity(true,Long.MAX_VALUE,0,1,100);
        check(max>0&&ExchangeMarket.canTrade(true,Long.MAX_VALUE,0,max,1));
        check(!ExchangeMarket.canTrade(true,Long.MAX_VALUE,0,999,100000));
        try{ExchangeMarket.tradeCost(999,100000);throw new AssertionError("Sub-minimum trade");}catch(IllegalArgumentException expected){checks++;}
    }
    static void quotes(){
        ExchangeSession a=new ExchangeSession(),b=new ExchangeSession();UUID session=id(),player=id(),bank=id(),wallet=id(),rev=id();
        a.open(rev);ExchangeSession.Quote q=a.issue(session,player,bank,wallet,rev,true,1000,100000,1);
        check(b.consume(q.token,session,player,bank,wallet,rev,100000,1)==null);
        check(a.consume(q.token,session,player,bank,wallet,rev,100000,2)==null);
        check(a.consume(q.token,session,player,bank,wallet,rev,100000,1)==null);
        q=a.issue(session,player,bank,wallet,rev,true,1000,100000,1);
        check(a.consume(q.token,session,player,bank,wallet,id(),100000,1)==null);
        q=a.issue(session,player,bank,wallet,rev,false,1000,100000,1);
        check(a.consume(q.token,session,player,bank,wallet,rev,100000,1)==q);
        check(a.consume(q.token,session,player,bank,wallet,rev,100000,1)==null);
        q=a.issue(session,player,bank,wallet,rev,true,1000,100000,1);a.close();
        check(a.consume(q.token,session,player,bank,wallet,rev,100000,1)==null);
    }
    static void ledger(Path root)throws Exception{
        Path path=root.resolve("world");UUID player=id(),other=id(),bank,wallet,nonce=id();byte[] key=CryptoCredential.generate(),wrong=CryptoCredential.generate();
        ExchangeMarket.Config c=config(12000,2400000);
        try(EconomyStore s=EconomyStore.open(path)){
            bank=s.bank("Trader",player).id;wallet=s.initializeCrypto(key).id;
            check(s.postSystem(Operation.credit("cash",Kind.CREDIT,Currency.NCOIN,300000,bank,"test",0,null)).ok());
            ExchangeMarket.State m=s.advanceMarket(c,6000);check(m.rate==100000&&m.period==0);
            check(s.exchange(bank,other,wallet,key,id(),true,1000,m.rate,m.period,1).status==Status.DENIED);
            check(s.exchange(bank,player,wallet,wrong,id(),true,1000,m.rate,m.period,1).status==Status.DENIED);
            check(s.exchange(bank,player,null,null,id(),true,1000,m.rate,m.period,1).status==Status.DENIED);
            check(s.exchange(bank,player,wallet,key,id(),true,999,m.rate,m.period,1).status==Status.INVALID);
            check(s.exchange(bank,player,wallet,key,id(),false,999,m.rate,m.period,1).status==Status.INVALID);
            check(s.exchange(bank,player,wallet,key,id(),true,4000,m.rate,m.period,1).status==Status.INSUFFICIENT);
            check(s.exchange(bank,player,wallet,key,id(),true,Long.MAX_VALUE,m.rate,m.period,1).status==Status.OVERFLOW);
            check(s.exchange(bank,player,wallet,key,nonce,true,2000,m.rate,m.period,1).ok());
            check(s.exchange(bank,player,wallet,key,nonce,true,2000,m.rate,m.period,2).ok());
            check(s.exchange(bank,player,wallet,key,nonce,false,2000,m.rate,m.period,2).status==Status.CONFLICT);
            check(s.account(bank).nc==100000&&s.account(wallet).kc==2000);
            check(s.exchange(bank,player,wallet,key,id(),false,3000,m.rate,m.period,3).status==Status.INSUFFICIENT);
            check(s.exchange(bank,player,wallet,key,id(),false,1000,m.rate,m.period,4).ok());
            check(s.account(bank).nc==200000&&s.account(wallet).kc==1000);
            ExecutorService pool=Executors.newFixedThreadPool(2);
            try{
                Callable<Receipt> sell=()->s.exchange(bank,player,wallet,key,id(),false,1000,m.rate,m.period,5);
                Future<Receipt> a=pool.submit(sell),b=pool.submit(sell);check(a.get().ok()!=b.get().ok());
            }finally{pool.shutdownNow();}
            check(s.account(bank).nc==300000&&s.account(wallet).kc==0);
            List<History> trades=s.exchangeHistory(bank,wallet,0,128);
            check(trades.stream().filter(h->h.receipt.ok()).count()==3);
            History buy=trades.stream().filter(h->h.operation.kind==Kind.EXCHANGE_BUY&&h.receipt.ok()).findFirst().get();
            check(buy.operation.amountFor(wallet)==2000&&buy.operation.amountFor(bank)==200000&&buy.operation.rate==100000);
            check(s.history(wallet,0,128).stream().anyMatch(h->h.receipt.id.equals(buy.receipt.id)));
            s.advanceMarket(c,12000);
            check(s.exchange(bank,player,wallet,key,id(),true,1000,m.rate,m.period,6).status==Status.CONFLICT);
            check(s.checkpoint());
        }
        try(EconomyStore s=EconomyStore.open(path)){
            check(s.market().period==1&&s.market().history.size()==2);
            check(s.account(bank).nc==300000&&s.account(wallet).kc==0);
            check(s.exchange(bank,player,wallet,key,nonce,true,2000,100000,0,7).ok());
            check(s.account(bank).nc==300000&&s.account(wallet).kc==0);
            check(s.exchangeHistory(bank,wallet,0,128).stream().filter(h->h.receipt.ok()).count()==3);
            long rate=s.market().rate;check(s.advanceMarket(c,6000).rate==rate);
        }
        try(EconomyStore s=EconomyStore.open(root.resolve("other"))){check(s.market()==null);check(s.advanceMarket(c,6000).period==0);check(s.account(bank)==null);}
    }
    static void commission(Path path)throws Exception{
        check(ExchangeMarket.fee(100009,5)==5000&&ExchangeMarket.fee(100010,5)==5001);
        check(ExchangeMarket.net(true,100010,5)==105011&&ExchangeMarket.net(false,100010,5)==95009);
        check(ExchangeMarket.percentageQuantity(true,104999,0,100000,100,5)==0);
        check(ExchangeMarket.percentageQuantity(true,105000,0,100000,100,5)==1000);
        UUID owner=id(),wallet,bank,token=id();
        byte[] key=CryptoCredential.generate();
        BalanceCatalog.activateServer(BalanceProfiles.resolve(path,"hard"));
        try(EconomyStore store=EconomyStore.open(path)){
            bank=store.bank("commission",owner).id;
            wallet=store.initializeCrypto(key).id;
            store.postSystem(Operation.credit("cash",Kind.CREDIT,Currency.NCOIN,204999,bank,"test",0,null));
            ExchangeMarket.State state=store.advanceMarket(config(6000,2400000),6000);
            check(store.exchange(bank,owner,wallet,key,token,true,1000,state.rate,state.period,1).ok());
            check(store.account(bank).nc==99999&&store.account(wallet).kc==1000);
            check(store.exchange(bank,owner,wallet,key,id(),true,1000,state.rate,state.period,1).status==Status.INSUFFICIENT);
        }finally{BalanceCatalog.activateServer(null);}
        try(EconomyStore store=EconomyStore.open(path)){
            ExchangeMarket.State state=store.market();
            check(store.exchange(bank,owner,wallet,key,token,true,1000,state.rate,state.period,2).ok());
            check(store.account(bank).nc==99999&&store.account(wallet).kc==1000);
            BalanceCatalog.activateServer(BalanceProfiles.resolve(path,"hard"));
            check(store.exchange(bank,owner,wallet,key,id(),false,1000,state.rate,state.period,3).ok());
            check(store.account(bank).nc==194999&&store.account(wallet).kc==0);
        }finally{BalanceCatalog.activateServer(null);}
    }
}
