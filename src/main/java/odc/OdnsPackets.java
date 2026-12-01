package odc;

import io.netty.buffer.ByteBuf;
import java.util.*;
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
        List<OdnsRules.CartLine> cart=Collections.emptyList();long[] quotes=new long[0];
        public Request(){}
        Request(int window,int action,UUID nonce,String item,int quantity,long quote){
            this.window=window;this.action=action;this.nonce=nonce==null?new UUID(0,0):nonce;this.item=item;this.quantity=quantity;this.quote=quote;
        }
        Request(int window,UUID nonce,List<OdnsRules.CartLine> lines,long[] quotes,long total){
            this(window,4,nonce,"",0,total);cart=new ArrayList<>(lines);this.quotes=quotes.clone();
        }
        public void toBytes(ByteBuf b){
            b.writeInt(window);b.writeByte(action);b.writeLong(nonce.getMostSignificantBits());b.writeLong(nonce.getLeastSignificantBits());
            b.writeInt(quantity);b.writeLong(quote);ByteBufUtils.writeUTF8String(b,item);
            if(action==4){
                b.writeByte(cart.size());
                for(int i=0;i<cart.size();i++){
                    OdnsRules.CartLine line=cart.get(i);ByteBufUtils.writeUTF8String(b,line.id);b.writeByte(line.quantity);b.writeBoolean(line.assembled);b.writeLong(quotes[i]);
                    String[] parts=line.components();b.writeByte(parts.length);for(String part:parts)ByteBufUtils.writeUTF8String(b,part);
                }
            }
        }
        public void fromBytes(ByteBuf b){
            if(b.readableBytes()>28000)throw new IllegalArgumentException("ODNS request too large");
            window=b.readInt();action=b.readUnsignedByte();nonce=new UUID(b.readLong(),b.readLong());quantity=b.readInt();quote=b.readLong();item=ByteBufUtils.readUTF8String(b);
            if(item.length()>128||action!=0&&action!=2&&action!=4)throw new IllegalArgumentException("Invalid ODNS request");
            if(action==4){
                int n=b.readUnsignedByte();if(n<1||n>OdnsRules.CART_LINES)throw new IllegalArgumentException("Invalid cart size");
                cart=new ArrayList<>();quotes=new long[n];
                for(int i=0;i<n;i++){
                    String id=ByteBufUtils.readUTF8String(b);int count=b.readUnsignedByte();boolean assembled=b.readBoolean();quotes[i]=b.readLong();
                    int slots=b.readUnsignedByte();if(slots!=0&&slots!=ServerSpec.COUNT)throw new IllegalArgumentException("Invalid slots");
                    String[] parts=new String[slots];for(int k=0;k<slots;k++)parts[k]=ByteBufUtils.readUTF8String(b);
                    cart.add(new OdnsRules.CartLine(id,count,assembled,parts));
                }
            }
            if(b.isReadable())throw new IllegalArgumentException("Invalid ODNS request");
        }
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
        LaptopMenu menu=LaptopMenu.active(p,m.window);if(menu==null||(m.action!=0&&m.action!=2&&m.action!=4))return;
        if(m.action==2){menu.marketNonce=null;return;}
        if(m.action==0)menu.exchange.close();
        long now=p.getServerWorld().getTotalWorldTime();
        // At most one catalogue request per tick; purchases are independently nonce-bound.
        if(m.action==0&&menu.lastMarketRequest==now&&menu.marketNonce!=null)return;
        menu.lastMarketRequest=now;
        if(m.action==4&&(menu.marketNonce==null||!menu.marketNonce.equals(m.nonce)))return;
        menu.marketNonce=null;
        NBTTagCompound tag=new NBTTagCompound();
        try{
            EconomyStore store=EconomyAccess.get(p.world);EconomyStore.Account bank=EconomyAccess.bank(p);
            String status=m.action==0?OdnsMarket.recover(p,store,bank):OdnsMarket.checkout(p,store,bank,m.nonce,m.cart,m.quotes,m.quote);
            // A refresh after a lost reply checks the same immutable financial operation.
            if(m.action==4||m.action==0&&!m.nonce.equals(new UUID(0,0))){
                EconomyStore.Receipt receipt=store.receipt("odns:"+bank.id+":"+m.nonce);
                tag.setUniqueId("CheckoutToken",m.nonce);tag.setBoolean("CheckoutPaid",receipt!=null&&receipt.ok());
                if(m.action==0&&receipt!=null&&receipt.ok()&&"READY".equals(status))status="OK";
            }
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
