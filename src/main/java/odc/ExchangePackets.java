package odc;

import java.util.*;
import java.io.IOException;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.*;
import net.minecraftforge.fml.common.network.*;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

/** Only public data leaves the server. Confirm carries an opaque quote token, never a price or account. */
public final class ExchangePackets {
    static final int STATUS=0,OPEN=1,CLOSE=2,GRAPH=3,QUOTE=4,CONFIRM=5,CANCEL=6,TRADES=7;
    static SimpleNetworkWrapper channel;
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_exchange");
        channel.registerMessage(RequestHandler.class,Request.class,0,Side.SERVER);
        channel.registerMessage(ViewHandler.class,View.class,1,Side.CLIENT);
    }
    public static final class Request implements IMessage {
        int window,action,serial,offset;long kc,period;boolean buy;UUID token;
        public Request(){}
        Request(int w,int a,int s,int o,long k,long p,boolean b,UUID t){
            window=w;action=a;serial=s;offset=o;kc=k;period=p;buy=b;token=t==null?new UUID(0,0):t;
        }
        public void toBytes(ByteBuf b){b.writeInt(window);b.writeByte(action);b.writeInt(serial);b.writeInt(offset);b.writeLong(kc);b.writeLong(period);b.writeBoolean(buy);b.writeLong(token.getMostSignificantBits());b.writeLong(token.getLeastSignificantBits());}
        public void fromBytes(ByteBuf b){window=b.readInt();action=b.readUnsignedByte();serial=b.readInt();offset=b.readInt();kc=b.readLong();period=b.readLong();buy=b.readBoolean();token=new UUID(b.readLong(),b.readLong());if(b.isReadable())throw new IllegalArgumentException("Invalid exchange request");}
    }
    public static final class View implements IMessage {
        int window,serial,action;NBTTagCompound tag;
        public View(){}
        View(Request r,NBTTagCompound t){window=r.window;serial=r.serial;action=r.action;tag=t;}
        public void toBytes(ByteBuf b){b.writeInt(window);b.writeInt(serial);b.writeByte(action);ByteBufUtils.writeTag(b,tag);}
        public void fromBytes(ByteBuf b){window=b.readInt();serial=b.readInt();action=b.readUnsignedByte();tag=ByteBufUtils.readTag(b);}
    }
    public static final class RequestHandler implements IMessageHandler<Request,IMessage>{
        public IMessage onMessage(Request r,MessageContext ctx){EntityPlayerMP p=ctx.getServerHandler().player;p.getServerWorld().addScheduledTask(()->process(p,r));return null;}
    }
    private static void process(EntityPlayerMP p,Request r){
        LaptopMenu m=LaptopMenu.active(p,r.window);
        if(m==null||!m.starterReady||r.action<0||r.action>TRADES||r.serial<=m.lastExchangeSerial||r.offset<0||r.offset>ExchangeMarket.MAX_POINTS)return;
        m.lastExchangeSerial=r.serial;
        long tick=p.world.getTotalWorldTime();
        // Bound read traffic per session; a client retries read-only requests after timeout.
        if(r.action==STATUS||r.action==GRAPH||r.action==TRADES){if(tick==m.lastExchangeRead)return;m.lastExchangeRead=tick;}
        if(r.action==CLOSE){m.exchange.close();return;}
        if(r.action==CANCEL){m.exchange.invalidate();return;}
        NBTTagCompound out=new NBTTagCompound();String result="";
        try{
            LaptopTile tile=m.usbTile();
            boolean present=tile!=null&&tile.usb.present();
            boolean valid=tile!=null&&CryptoKeyAccess.authenticate(p.world,tile.usb.stack())!=null;
            out.setBoolean("Present",present);out.setBoolean("Available",valid);
            if(!valid){m.exchange.close();result=present?"INVALID_KEY":"NO_KEY";}
            else {
                if(r.action==OPEN){m.marketNonce=null;ExchangeRuntime.open(p,r.window);}
                boolean active=m.exchange.isOpenFor(tile.usb.revision());
                if(!active)m.exchange.close();
                out.setBoolean("Open",active);
                if(active){
                    if(r.action==QUOTE){
                        m.exchange.invalidate();
                        ExchangeRuntime.View v=ExchangeRuntime.view(p,r.window);
                        if(r.period!=v.period)result="PRICE_CHANGED";
                        else {
                            if(r.kc<ExchangeMarket.MIN_TRADE_KC)result="BELOW_MINIMUM";
                            else if(!ExchangeMarket.canTrade(r.buy,v.bank,v.wallet,r.kc,v.rate,v.feePercent))result="INSUFFICIENT";
                            else{
                                ExchangeSession.Quote q=ExchangeRuntime.quote(p,r.window,r.buy,r.kc);
                                out.setUniqueId("Quote",q.token);out.setLong("QuoteKC",q.kc);out.setLong("QuoteNC",q.nc);out.setLong("QuoteGross",q.gross);out.setLong("QuoteFee",q.fee);out.setLong("QuotePeriod",q.period);out.setBoolean("Buy",q.buy);
                            }
                        }
                    }else if(r.action==CONFIRM){
                        EconomyStore.Receipt receipt=ExchangeRuntime.confirm(p,r.window,r.token);
                        result=receipt.status==EconomyStore.Status.CONFLICT?"PRICE_CHANGED":receipt.status.name();
                    }
                    ExchangeRuntime.View v=ExchangeRuntime.view(p,r.window);
                    out.setLong("Rate",v.rate);out.setLong("Period",v.period);out.setLong("Last",v.last);out.setLong("Bank",v.bank);out.setLong("Wallet",v.wallet);out.setLong("Step",v.step);out.setLong("First",v.first);out.setInteger("PointCount",v.pointCount);
                    out.setInteger("FeePercent",v.feePercent);
                    if(r.action==GRAPH&&r.period==v.period&&(r.offset==0||r.kc==v.first)){
                        List<ExchangeMarket.Point> points=ExchangeRuntime.history(p,r.window,r.offset,256);
                        NBTTagList list=new NBTTagList();
                        for(ExchangeMarket.Point point:points){NBTTagCompound n=new NBTTagCompound();n.setLong("Time",point.time);n.setLong("Rate",point.rate);list.appendTag(n);}
                        out.setTag("Points",list);out.setInteger("Offset",r.offset);out.setBoolean("MorePoints",points.size()==256&&r.offset+256<ExchangeMarket.MAX_POINTS);
                    }
                    if(r.action==TRADES){
                        List<EconomyStore.History> rows=ExchangeRuntime.trades(p,r.window,r.offset,7);NBTTagList list=new NBTTagList();
                        for(int i=0;i<Math.min(6,rows.size());i++){EconomyStore.History h=rows.get(i);EconomyStore.Operation o=h.operation;NBTTagCompound n=new NBTTagCompound();n.setBoolean("Buy",o.kind==EconomyStore.Kind.EXCHANGE_BUY);n.setLong("KC",o.cryptoAmount);n.setLong("NC",o.amount);n.setLong("Rate",o.rate);n.setLong("Time",o.time);n.setString("Status",h.receipt.status.name());list.appendTag(n);}
                        out.setTag("Trades",list);out.setInteger("TradeOffset",r.offset);out.setBoolean("MoreTrades",rows.size()>6);
                    }
                }else if(r.action!=STATUS)result="DENIED";
            }
        }catch(IllegalArgumentException ex){result="INVALID";m.exchange.invalidate();}
        catch(ArithmeticException ex){result="OVERFLOW";m.exchange.invalidate();}
        catch(IOException|IllegalStateException ex){m.exchange.close();out=new NBTTagCompound();result=r.action==CONFIRM?"UNCERTAIN":"UNAVAILABLE";}
        out.setString("Result",result);channel.sendTo(new View(r,out),p);
    }
    public static final class ViewHandler implements IMessageHandler<View,IMessage>{
        public IMessage onMessage(View m,MessageContext ctx){net.minecraftforge.fml.common.FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->ClientView.accept(m));return null;}
    }
    @net.minecraftforge.fml.relauncher.SideOnly(Side.CLIENT)
    static final class ClientView{
        static void accept(View m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.player!=null&&mc.currentScreen instanceof LaptopScreen&&mc.player.openContainer.windowId==m.window&&m.tag!=null)((LaptopScreen)mc.currentScreen).exchangeUpdate(m);
        }
    }
}
