package odc;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.*;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

public final class OdnsPackets {
    static SimpleNetworkWrapper channel;
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_odns");
        channel.registerMessage(RequestHandler.class,Request.class,0,Side.SERVER);
        channel.registerMessage(ViewHandler.class,View.class,1,Side.CLIENT);
    }
    public static final class Request implements IMessage {
        int window,action,quantity;long quote;UUID nonce;String item="";
        boolean assembled;String[] components=new String[0];
        public Request(){}
        Request(int window,int action,UUID nonce,String item,int quantity,long quote){
            this.window=window;this.action=action;this.nonce=nonce==null?new UUID(0,0):nonce;this.item=item;this.quantity=quantity;this.quote=quote;
        }
        Request(int window,UUID nonce,String chassis,int quantity,long quote,boolean assembled,String[] components){
            this(window,3,nonce,chassis,quantity,quote);this.assembled=assembled;this.components=components.clone();
        }
        public void toBytes(ByteBuf b){b.writeInt(window);b.writeByte(action);b.writeLong(nonce.getMostSignificantBits());b.writeLong(nonce.getLeastSignificantBits());b.writeInt(quantity);b.writeLong(quote);ByteBufUtils.writeUTF8String(b,item);if(action==3){b.writeBoolean(assembled);for(String part:components)ByteBufUtils.writeUTF8String(b,part);}}
        public void fromBytes(ByteBuf b){window=b.readInt();action=b.readUnsignedByte();nonce=new UUID(b.readLong(),b.readLong());quantity=b.readInt();quote=b.readLong();item=ByteBufUtils.readUTF8String(b);if(item.length()>128)throw new IllegalArgumentException("Invalid ODNS request");if(action==3){assembled=b.readBoolean();components=new String[ServerSpec.COUNT];for(int i=0;i<components.length;i++){components[i]=ByteBufUtils.readUTF8String(b);if(!components[i].matches("none|odc:[a-z0-9_]{1,100}"))throw new IllegalArgumentException("Invalid component");}}if(b.isReadable())throw new IllegalArgumentException("Invalid ODNS request");}
    }
    public static final class View implements IMessage {
        int window;NBTTagCompound tag;public View(){}View(int window,NBTTagCompound tag){this.window=window;this.tag=tag;}
        public void toBytes(ByteBuf b){b.writeInt(window);ByteBufUtils.writeTag(b,tag);}
        public void fromBytes(ByteBuf b){window=b.readInt();tag=ByteBufUtils.readTag(b);}
    }
    public static final class RequestHandler implements IMessageHandler<Request,IMessage>{
        public IMessage onMessage(Request m,MessageContext ctx){
            EntityPlayerMP p=ctx.getServerHandler().player;p.getServerWorld().addScheduledTask(()->process(p,m));return null;
        }
    }
    private static void process(EntityPlayerMP p,Request m){
        LaptopMenu menu=LaptopMenu.active(p,m.window);if(menu==null||m.action<0||m.action>3)return;
        if(m.action==2){menu.marketNonce=null;return;}
        if(m.action==0)menu.exchange.close();
        long now=p.getServerWorld().getTotalWorldTime();
        // At most one catalogue request per tick; purchases are independently nonce-bound.
        if(m.action==0&&menu.lastMarketRequest==now&&menu.marketNonce!=null)return;
        menu.lastMarketRequest=now;
        if((m.action==1||m.action==3)&&(menu.marketNonce==null||!menu.marketNonce.equals(m.nonce)))return;
        menu.marketNonce=null;
        NBTTagCompound tag=new NBTTagCompound();
        try{
            EconomyStore store=EconomyAccess.get(p.world);EconomyStore.Account bank=EconomyAccess.bank(p);
            String status=m.action==0?OdnsMarket.recover(p,store,bank):m.action==3?OdnsMarket.buyConfiguration(p,store,bank,m.nonce,m.item,m.components,m.assembled,m.quantity,m.quote):OdnsMarket.buy(p,store,bank,m.nonce,m.item,m.quantity,m.quote);
            tag.setLong("AssemblyFee",BalanceEconomy.current().assemblyFee);
            tag.setLong("Balance",store.account(bank.id).nc);tag.setString("Result",status);tag.setString("PriceMultiplier",OdnsMarket.worldMultiplier(store).stripTrailingZeros().toPlainString());
            OdnsRules.Promotions promo=OdnsMarket.promotions(p.world);
            long clock=OdnsPromotions.overworld(p.world).getTotalWorldTime();
            tag.setTag("Products",OdnsMarket.wireCatalogue(store,p.world));
            tag.setString("PromoCategory",promo.category);tag.setInteger("PromoCategoryPercent",promo.categoryPercent);
            tag.setString("PromoItem",promo.special);tag.setInteger("PromoItemPercent",promo.specialPercent);
            tag.setLong("PromoItemRemaining",Math.max(0,promo.specialUntil-clock));
            long next=promo.nextChange(BalanceEconomy.current().promotions);
            tag.setLong("PromoRefresh",next==Long.MAX_VALUE?Long.MAX_VALUE:Math.max(1,next-clock));
            if(!"RECOVERY".equals(status)){menu.marketNonce=UUID.randomUUID();tag.setUniqueId("Nonce",menu.marketNonce);}
        }catch(Exception e){tag.setString("Result","ERROR");System.err.println("[ODC] ODNS operation failed for "+p.getName()+": "+e);}
        channel.sendTo(new View(m.window,tag),p);
    }
    public static final class ViewHandler implements IMessageHandler<View,IMessage>{
        public IMessage onMessage(View m,MessageContext ctx){net.minecraftforge.fml.common.FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->ClientView.accept(m));return null;}
    }
    @net.minecraftforge.fml.relauncher.SideOnly(Side.CLIENT)
    static final class ClientView {
        static void accept(View m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.currentScreen instanceof LaptopScreen&&mc.player!=null&&mc.player.openContainer.windowId==m.window&&m.tag!=null)((LaptopScreen)mc.currentScreen).marketUpdate(m.tag);
        }
    }
}
