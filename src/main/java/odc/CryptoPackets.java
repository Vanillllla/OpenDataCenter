package odc;

import java.util.UUID;
import java.util.List;
import java.io.IOException;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fml.common.network.*;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

/** Client sends slot index, action and amount only. Never accepts wallet credentials or recipient ID. */
public final class CryptoPackets {
    static SimpleNetworkWrapper channel;
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_crypto");
        channel.registerMessage(RequestHandler.class,Request.class,0,Side.SERVER);
        channel.registerMessage(ViewHandler.class,View.class,1,Side.CLIENT);
    }
    public static final class Request implements IMessage{
        int window,action,index,page;UUID token;String amount="";
        public Request(){}
        Request(int w,int a,int i,int p,UUID t,String s){window=w;action=a;index=i;page=p;token=t==null?new UUID(0,0):t;amount=s;}
        public void toBytes(ByteBuf b){b.writeInt(window);b.writeByte(action);b.writeInt(index);b.writeInt(page);b.writeLong(token.getMostSignificantBits());b.writeLong(token.getLeastSignificantBits());ByteBufUtils.writeUTF8String(b,amount);}
        public void fromBytes(ByteBuf b){window=b.readInt();action=b.readUnsignedByte();index=b.readInt();page=b.readInt();token=new UUID(b.readLong(),b.readLong());amount=ByteBufUtils.readUTF8String(b);if(amount.length()>32||b.isReadable())throw new IllegalArgumentException("Invalid crypto request");}
    }
    public static final class View implements IMessage{
        int window;NBTTagCompound tag;
        public View(){}View(int w,NBTTagCompound t){window=w;tag=t;}
        public void toBytes(ByteBuf b){b.writeInt(window);ByteBufUtils.writeTag(b,tag);}
        public void fromBytes(ByteBuf b){window=b.readInt();tag=ByteBufUtils.readTag(b);}
    }
    public static final class RequestHandler implements IMessageHandler<Request,IMessage>{
        public IMessage onMessage(Request r,MessageContext ctx){EntityPlayerMP p=ctx.getServerHandler().player;p.getServerWorld().addScheduledTask(()->process(p,r));return null;}
    }
    private static void process(EntityPlayerMP p,Request r){
        if(p.isDead||p.isSpectator()||p.connection==null||r.action<0||r.action>4||r.page<0||r.page>127)return;
        Container c=p.openContainer;if(c.windowId!=r.window)return;
        CryptoPort port;TileEntity tile;CryptoSession session;PanelMenu terminal=null;
        if(c instanceof PanelMenu){
            terminal=(PanelMenu)c;
            if(!terminal.canUseWallet(p)){terminal.crypto.invalidate();return;}
            tile=terminal.tile;port=((Tiles.Computer)tile).usb;session=terminal.crypto;
        }else if(c instanceof LaptopMenu){
            LaptopMenu laptop=LaptopMenu.active(p,r.window);
            if(laptop==null||laptop.usbTile()==null)return;
            tile=laptop.usbTile();port=((LaptopTile)tile).usb;session=laptop.crypto;
        }else return;
        long tick=p.world.getTotalWorldTime();
        if(r.action==0&&session.lastPoll!=Long.MIN_VALUE&&tick-session.lastPoll>=0&&tick-session.lastPoll<5)return;
        session.lastPoll=tick;
        NBTTagCompound out=new NBTTagCompound();String status="";
        try{
            UUID center=terminal==null?null:TaskData.get(p.world).financialCenter((Tiles.Computer)tile);
            if(r.action!=0){
                if(!session.consume(r.token,port,port.revision(),center))status="STALE";
                else if(r.action==1)status=port.insert(tile,p,r.index);
                else if(r.action==2)status=port.extract(tile,p);
                else if(terminal==null||center==null)status="DENIED";
                else{
                    EconomyStore store=EconomyAccess.get(p.world);
                    EconomyStore.Account source=store.account(center);
                    if(source==null||!p.getUniqueID().equals(source.owner))status="DENIED";
                    else{
                        long amount=0;
                        try{amount=r.action==4?source.kc:EconomyStore.amount(r.amount);}
                        catch(IllegalArgumentException|ArithmeticException bad){status="INVALID";}
                        if(amount<=0)status=r.action==4?"INSUFFICIENT":"INVALID";
                        else{
                            EconomyStore.Receipt receipt=CryptoKeyAccess.deposit(p.world,port.stack(),center,p.getUniqueID(),r.token,amount,TaskData.get(p.world).ticks);
                            status=receipt.status.name();terminal.lastRefresh=Long.MIN_VALUE;
                        }
                    }
                }
            }
            if(port.present()&&CryptoKeyAccess.state(port.stack())==CryptoKeyAccess.State.PENDING)port.activate(tile);
            EconomyStore.Account wallet=CryptoKeyAccess.authenticate(p.world,port.stack());
            out.setBoolean("Present",port.present());out.setBoolean("Valid",wallet!=null);
            if(wallet!=null){
                out.setString("Address",CryptoCredential.address(wallet.id));out.setLong("Balance",wallet.kc);
                List<EconomyStore.History> rows=CryptoKeyAccess.history(p.world,port.stack(),r.page*4,4);
                NBTTagList list=new NBTTagList();for(EconomyStore.History h:rows){
                    EconomyStore.Operation op=h.operation;NBTTagCompound row=new NBTTagCompound();
                    row.setString("Kind",op.kind.name());row.setString("Status",h.receipt.status.name());
                    long value=op.amountFor(wallet.id);row.setLong("Amount",wallet.id.equals(op.from)?-value:value);
                    row.setLong("Time",op.time);row.setString("Other",String.valueOf(wallet.id.equals(op.from)?op.to:op.from));row.setUniqueId("Id",h.receipt.id);list.appendTag(row);
                }out.setTag("Rows",list);
                out.setBoolean("More",rows.size()==4&&r.page<127);out.setInteger("Page",r.page);
            }
            if(center!=null){
                EconomyStore.Account dc=EconomyAccess.get(p.world).account(center);
                if(dc!=null){out.setLong("SourceKC",dc.kc);out.setBoolean("CanDeposit",wallet!=null&&dc.kc>0&&p.getUniqueID().equals(dc.owner));}
            }
            if(c instanceof LaptopMenu&&!((LaptopMenu)c).exchange.isOpenFor(port.revision()))((LaptopMenu)c).exchange.close();
            out.setUniqueId("Token",session.quote(port,port.revision(),center));
        }catch(IOException|RuntimeException ex){session.invalidate();out=new NBTTagCompound();status="ERROR";}
        out.setString("Result",status);channel.sendTo(new View(r.window,out),p);
    }
    public static final class ViewHandler implements IMessageHandler<View,IMessage>{
        public IMessage onMessage(View m,MessageContext ctx){net.minecraftforge.fml.common.FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->ClientView.accept(m));return null;}
    }
    @net.minecraftforge.fml.relauncher.SideOnly(Side.CLIENT)
    static final class ClientView{
        static void accept(View m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.player==null||mc.player.openContainer.windowId!=m.window||m.tag==null)return;
            if(mc.currentScreen instanceof DataOSScreen)((DataOSScreen)mc.currentScreen).cryptoUpdate(m.tag);
            else if(mc.currentScreen instanceof LaptopScreen)((LaptopScreen)mc.currentScreen).cryptoUpdate(m.tag);
        }
    }
}
