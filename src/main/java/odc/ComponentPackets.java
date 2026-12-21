package odc;

import java.util.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ComponentPackets {
    static final int OPEN=0,BUY=1,SELL=2,MAX_LINES=36;
    private static SimpleNetworkWrapper channel;
    static ComponentCatalog catalog;

    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_components");
        channel.registerMessage(Server.class,Request.class,0,Side.SERVER);
        channel.registerMessage(Client.class,View.class,1,Side.CLIENT);
    }
    static final class Line {
        final String id;
        final int quantity;
        final long price;
        Line(String id,int quantity,long price){this.id=id;this.quantity=quantity;this.price=price;}
    }
    static void send(int window,int action,UUID token,Map<String,Line> lines){
        channel.sendToServer(new Request(window,action,token,lines));
    }

    public static final class Request implements IMessage {
        int window,action;
        UUID token;
        Map<String,Line> lines=new LinkedHashMap<>();
        public Request(){}
        Request(int window,int action,UUID token,Map<String,Line> lines){
            this.window=window;this.action=action;this.token=token==null?new UUID(0,0):token;
            this.lines.putAll(lines);
        }
        public void toBytes(ByteBuf b){
            b.writeInt(window).writeByte(action).writeLong(token.getMostSignificantBits()).writeLong(token.getLeastSignificantBits());
            b.writeByte(lines.size());
            for(Map.Entry<String,Line> entry:lines.entrySet()){
                Line line=entry.getValue();
                if(action==SELL)b.writeByte(Integer.parseInt(entry.getKey()));
                ByteBufUtils.writeUTF8String(b,line.id);
                b.writeByte(line.quantity).writeLong(line.price);
            }
        }
        public void fromBytes(ByteBuf b){
            if(b.readableBytes()>4096)throw new IllegalArgumentException("ODigiKey request size");
            window=b.readInt();action=b.readUnsignedByte();token=new UUID(b.readLong(),b.readLong());
            int count=b.readUnsignedByte();
            if(action>SELL||count>MAX_LINES||(action==OPEN)!=(count==0))throw new IllegalArgumentException("Invalid action");
            for(int i=0;i<count;i++){
                int slot=action==SELL?b.readUnsignedByte():-1;
                String id=ByteBufUtils.readUTF8String(b);
                Line line=new Line(id,b.readUnsignedByte(),b.readLong());
                if(slot>=MAX_LINES||id.length()>64||line.quantity<1||line.quantity>OdnsRules.MAX_QUANTITY||
                    lines.put(action==SELL?String.valueOf(slot):id,line)!=null)
                    throw new IllegalArgumentException("Invalid ODigiKey line");
            }
            if(b.isReadable())throw new IllegalArgumentException("Trailing ODigiKey data");
        }
    }

    public static final class View implements IMessage {
        int window;
        NBTTagCompound tag;
        public View(){}
        View(int window,NBTTagCompound tag){this.window=window;this.tag=tag;}
        public void toBytes(ByteBuf b){b.writeInt(window);ByteBufUtils.writeTag(b,tag);}
        public void fromBytes(ByteBuf b){window=b.readInt();tag=ByteBufUtils.readTag(b);}
    }
    public static final class Server implements IMessageHandler<Request,IMessage> {
        public IMessage onMessage(Request r,MessageContext ctx){
            EntityPlayerMP p=ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(()->handle(r,p));return null;
        }
    }

    private static void sync(EntityPlayerMP p){
        p.inventory.markDirty();
        OdnsDeliveryInventory.sync(p.inventory.mainInventory,p.connection::sendPacket);
    }
    private static void unresolved(EntityPlayerMP p,Exception ex){
        System.err.println("[ODC] ODigiKey pending receipt "+p.getUniqueID()+": "+ex);
        // Do not let the player spend or move these items while a failed WAL is unavailable.
        p.connection.disconnect(new TextComponentTranslation("gui.odc.components.recovery"));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.player instanceof EntityPlayerMP))return;
        EntityPlayerMP p=(EntityPlayerMP)event.player;
        if(!p.getEntityData().hasKey(ComponentMarket.PENDING,10))return;
        try{
            if(new ComponentMarket.Inventory(p).recover(EconomyAccess.get(p.world)))sync(p);
        }catch(Exception ex){unresolved(p,ex);}
    }

    private static void handle(Request r,EntityPlayerMP p){
        LaptopMenu menu=LaptopMenu.active(p,r.window);
        if(menu==null||!menu.starterReady||!p.connection.netManager.isChannelOpen())return;
        long tick=p.getServerWorld().getMinecraftServer().getWorld(0).getTotalWorldTime();
        if(r.action==OPEN){
            if(menu.lastComponentOpen==tick)return;
            menu.lastComponentOpen=tick;
        }else if(!r.token.equals(menu.componentNonce))return;
        menu.componentNonce=null;
        NBTTagCompound out=new NBTTagCompound();
        try{
            EconomyStore store=EconomyAccess.get(p.world);
            EconomyStore.Account bank=EconomyAccess.bank(p);
            ComponentMarket market=new ComponentMarket(catalog,store,tick);
            String status="ready";
            if(r.action!=OPEN){
                status=market.trade(new ComponentMarket.Inventory(p),bank,r.token,r.action==SELL,r.lines);
                if("ok".equals(status)&&r.action==SELL)sync(p);
            }
            // Local registry holds names, textures and compatibility. Only initial load or
            // an explicit refresh needs every quote. Other replies include touched rows.
            NBTTagCompound quotes=new NBTTagCompound();
            if(r.action==OPEN){
                for(ComponentCatalog.Product product:ComponentCatalog.PRODUCTS.values())
                    quotes.setTag(product.id,market.quote(product));
            }else for(Line line:r.lines.values()){
                ComponentCatalog.Product product=ComponentCatalog.PRODUCTS.get(line.id);
                if(product!=null)quotes.setTag(line.id,market.quote(product));
            }
            out.setTag("quotes",quotes);
            out.setLong("balance",store.account(bank.id).nc);
            out.setString("status",status);
            menu.componentNonce=UUID.randomUUID();
            out.setUniqueId("nonce",menu.componentNonce);
        }catch(Exception ex){
            if(p.getEntityData().hasKey(ComponentMarket.PENDING)){unresolved(p,ex);return;}
            out.setString("status","error");
            System.err.println("[ODC] ODigiKey "+p.getUniqueID()+": "+ex);
        }
        channel.sendTo(new View(r.window,out),p);
    }

    public static final class Client implements IMessageHandler<View,IMessage> {
        public IMessage onMessage(View m,MessageContext ctx){
            net.minecraftforge.fml.common.FMLCommonHandler.instance().getWorldThread(ctx.netHandler)
                .addScheduledTask(()->accept(m));
            return null;
        }
        @SideOnly(Side.CLIENT) private static void accept(View m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.currentScreen instanceof LaptopScreen&&mc.player!=null&&mc.player.openContainer.windowId==m.window)
                ((LaptopScreen)mc.currentScreen).components.update(m.tag);
        }
    }
}
