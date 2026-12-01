package odc;

import java.io.IOException;
import java.util.*;
import net.minecraft.world.World;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Global overworld clock and trusted server API. No registered exchange packets in 0.7.4.1. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ExchangeRuntime {
    static final String NAME="Open by Biit";
    private static final Set<net.minecraft.server.MinecraftServer> failed=Collections.newSetFromMap(new IdentityHashMap<>());
    private ExchangeRuntime(){}
    static void reset(){failed.clear();}
    private static long now(World world){return ExchangeMarket.clock(world.getMinecraftServer().getWorld(0).getWorldTime());}
    private static ExchangeMarket.State state(World world)throws IOException{
        if(world==null||world.isRemote||world.getMinecraftServer()==null||failed.contains(world.getMinecraftServer()))throw new IllegalStateException("Exchange unavailable");
        long now=now(world);ExchangeMarket.Config config=BalanceEconomy.current().exchange;ExchangeMarket.State s=EconomyAccess.get(world).advanceMarket(config,now);
        if(!s.ready(now,config))throw new IllegalStateException("Market catching up; retry after next server tick");
        return s;
    }
    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent event){
        World w=event.world;if(event.phase!=TickEvent.Phase.END||w.isRemote||w.provider.getDimension()!=0||failed.contains(w.getMinecraftServer()))return;
        try{EconomyAccess.get(w).advanceMarket(BalanceEconomy.current().exchange,now(w));}
        catch(IOException|RuntimeException ex){failed.add(w.getMinecraftServer());System.err.println("[ODC] Open by Biit disabled: "+ex);}
    }
    private static LaptopMenu menu(EntityPlayerMP p,int window){
        LaptopMenu m=LaptopMenu.active(p,window);if(m==null||m.usbTile()==null)throw new IllegalStateException("Placed laptop required");return m;
    }
    private static final class Access {
        final LaptopMenu menu;final CryptoPort port;final EconomyStore.Account bank,wallet;final EconomyStore store;final ExchangeMarket.State market;
        Access(EntityPlayerMP p,int window,boolean requireOpen)throws IOException{
            menu=menu(p,window);port=menu.usbTile().usb;
            if(requireOpen&&!menu.exchange.isOpenFor(port.revision())){menu.exchange.close();throw new IllegalStateException("Exchange application closed or key replaced");}
            store=EconomyAccess.get(p.world);
            wallet=CryptoKeyAccess.authenticateTrusted(store,port.stack());
            if(wallet==null){menu.exchange.close();throw new IllegalStateException("Valid Crypto Key required");}
            bank=EconomyAccess.bank(p);market=state(p.world);
        }
    }
    /** Called only by the future validated application navigation handler, not by ODNS or USB packets. */
    static void open(EntityPlayerMP p,int window)throws IOException{Access a=new Access(p,window,false);a.menu.exchange.open(a.port.revision());}
    static void close(EntityPlayerMP p,int window){LaptopMenu m=LaptopMenu.active(p,window);if(m!=null)m.exchange.close();}
    static final class View {
        final long rate,period,last,bank,wallet,step,first;final int pointCount,feePercent;
        View(Access a){rate=a.market.rate;period=a.market.period;last=a.market.last;bank=a.bank.nc;wallet=a.wallet.kc;step=ExchangeMarket.stepSize(rate);first=a.market.history.get(0).time;pointCount=a.market.history.size();feePercent=BalanceEconomy.current().exchange.feePercent;}
    }
    static View view(EntityPlayerMP p,int window)throws IOException{return new View(new Access(p,window,true));}
    static List<ExchangeMarket.Point> history(EntityPlayerMP p,int window,int offset,int count)throws IOException{return new Access(p,window,true).market.page(offset,count);}
    static List<EconomyStore.History> trades(EntityPlayerMP p,int window,int offset,int count)throws IOException{
        Access a=new Access(p,window,true);return a.store.exchangeHistory(a.bank.id,a.wallet.id,offset,count);
    }
    static long cost(EntityPlayerMP p,int window,long kc)throws IOException{return ExchangeMarket.tradeCost(kc,new Access(p,window,true).market.rate);}
    static ExchangeSession.Quote quote(EntityPlayerMP p,int window,boolean buy,long kc)throws IOException{
        Access a=new Access(p,window,true);
        a.menu.exchange.invalidate();
        int feePercent=BalanceEconomy.current().exchange.feePercent;
        if(!ExchangeMarket.canTrade(buy,a.bank.nc,a.wallet.kc,kc,a.market.rate,feePercent))throw new IllegalArgumentException("Insufficient funds or invalid trade");
        return a.menu.exchange.issue(a.menu.sessionId(),p.getUniqueID(),a.bank.id,a.wallet.id,a.port.revision(),buy,kc,a.market.rate,a.market.period,feePercent);
    }
    static EconomyStore.Receipt confirm(EntityPlayerMP p,int window,UUID token)throws IOException{
        Access a=new Access(p,window,true);
        ExchangeSession.Quote q=a.menu.exchange.consume(token,a.menu.sessionId(),p.getUniqueID(),a.bank.id,a.wallet.id,a.port.revision(),a.market.rate,a.market.period);
        if(q==null||q.feePercent!=BalanceEconomy.current().exchange.feePercent)return new EconomyStore.Receipt(UUID.randomUUID(),EconomyStore.Status.CONFLICT,new byte[32]);
        return CryptoKeyAccess.exchange(p.world,a.port.stack(),a.bank.id,p.getUniqueID(),q.token,q.buy,q.kc,q.rate,q.period,now(p.world));
    }
}
