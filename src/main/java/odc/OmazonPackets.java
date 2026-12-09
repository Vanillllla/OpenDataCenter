package odc;

import java.util.*;
import java.nio.charset.StandardCharsets;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.*;
import net.minecraftforge.fml.common.network.*;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.*;

public final class OmazonPackets {
    static final int OPEN=0,PAGE=1,BUY=2,FAVORITE=3,HISTORY=4,REFRESH=5,SAVE_CART=6;
    static SimpleNetworkWrapper channel;
    static List<String> categories,products;
    static UUID generation;
    static final List<String> descriptors=new ArrayList<>();
    static OmazonMarket market;
    static void start(){
        categories=new ArrayList<>(ODC.omazon.categories.keySet());
        products=new ArrayList<>(ODC.omazon.products.keySet());market=null;
        generation=UUID.randomUUID();descriptors.clear();
        for(String id:categories)descriptors.add(ODC.omazon.categories.get(id).toString());
        for(String id:products)descriptors.add(ODC.omazon.products.get(id).json.toString());
    }
    static void openMarket(net.minecraft.world.WorldServer world)throws java.io.IOException{
        OmazonMarket opened=new OmazonMarket(world);
        opened.initialize(EconomyAccess.get(world));market=opened;
    }
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_omazon");
        channel.registerMessage(Server.class,Request.class,0,Side.SERVER);
        channel.registerMessage(Client.class,View.class,1,Side.CLIENT);
    }
    static final class Line {
        final int quantity,stock;final long price;
        Line(int quantity,long price,int stock){this.quantity=quantity;this.price=price;this.stock=stock;}
    }
    public static final class Request implements IMessage{
        int window,action,index;UUID token,cartRevision=OmazonCart.EMPTY_REVISION;String id="";
        Map<String,Line> cart=new LinkedHashMap<>();
        public Request(){}
        Request(int window,int action,UUID token){this.window=window;this.action=action;this.token=token==null?new UUID(0,0):token;}
        public void toBytes(ByteBuf b){
            b.writeInt(window);b.writeByte(action);b.writeInt(index);b.writeLong(token.getMostSignificantBits());b.writeLong(token.getLeastSignificantBits());
            ByteBufUtils.writeUTF8String(b,id);b.writeByte(cart.size());
            if(action==SAVE_CART||action==BUY)b.writeLong(cartRevision.getMostSignificantBits()).writeLong(cartRevision.getLeastSignificantBits());
            for(Map.Entry<String,Line> e:cart.entrySet()){
                ByteBufUtils.writeUTF8String(b,e.getKey());Line l=e.getValue();b.writeInt(l.quantity);b.writeLong(l.price);b.writeInt(l.stock);
            }
        }
        public void fromBytes(ByteBuf b){
            if(b.readableBytes()>4096)throw new IllegalArgumentException("OMazon packet size");
            window=b.readInt();action=b.readUnsignedByte();index=b.readInt();token=new UUID(b.readLong(),b.readLong());
            id=ByteBufUtils.readUTF8String(b);int count=b.readUnsignedByte();
            if(count>OmazonCart.MAX_LINES||action>SAVE_CART||index<0||id.length()>64)throw new IllegalArgumentException("Invalid OMazon request");
            if(action==SAVE_CART||action==BUY)cartRevision=new UUID(b.readLong(),b.readLong());
            for(int i=0;i<count;i++){
                String key=ByteBufUtils.readUTF8String(b);Line line=new Line(b.readInt(),b.readLong(),b.readInt());
                if(key.length()>64||cart.put(key,line)!=null)throw new IllegalArgumentException("Invalid OMazon cart");
            }
        }
    }
    public static final class View implements IMessage {
        int window;NBTTagCompound tag;
        public View(){}
        View(int window,NBTTagCompound tag){this.window=window;this.tag=tag;}
        public void toBytes(ByteBuf b){b.writeInt(window);ByteBufUtils.writeTag(b,tag);}
        public void fromBytes(ByteBuf b){window=b.readInt();tag=ByteBufUtils.readTag(b);}
    }
    public static final class Server implements IMessageHandler<Request,IMessage>{
        public IMessage onMessage(Request r,MessageContext ctx){
            EntityPlayerMP p=ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(()->handle(r,p));return null;
        }
    }
    static void handle(Request r,EntityPlayerMP p){
        LaptopMenu menu=LaptopMenu.active(p,r.window);
        if(menu==null||!menu.starterReady)return;
        long tick=p.getServerWorld().getMinecraftServer().getWorld(0).getTotalWorldTime();
        if(menu.omazonTick!=tick){menu.omazonTick=tick;menu.omazonRequests=0;}
        boolean rateLimited=++menu.omazonRequests>8;
        if(r.action!=OPEN&&!r.token.equals(menu.omazonNonce))return;
        if(r.action==SAVE_CART){saveCart(r,p,menu,rateLimited);return;}
        if(rateLimited&&r.action!=BUY)return;
        NBTTagCompound out=new NBTTagCompound();
        try{
            EconomyStore store=EconomyAccess.get(p.world);
            if(market==null)openMarket(p.getServerWorld().getMinecraftServer().getWorld(0));
            market.reconcile(store);
            EconomyStore.Account bank=EconomyAccess.bank(p);
            OmazonMarket.Buyer buyer=OmazonMarket.buyer(p);
            String owner=buyer.profile().toString();
            if(r.action==OPEN||r.action==BUY){
                menu.omazonNonce=UUID.randomUUID();
                String status=market.deliver(buyer);
                OmazonCart cart=reconcileCart(menu,store);
                if(r.action==BUY&&status.equals("ready")){
                    if(rateLimited||!cart.matches(r.cartRevision,r.cart))status="stale";
                    else{
                        menu.omazonCart(cart.begin(OmazonMarket.receiptKey(bank.id,r.token)));
                        try{status=market.checkout(buyer,store,bank,r.token,r.cart);}
                        finally{cart=reconcileCart(menu,store);}
                    }
                }
                out.setTag("cart",cart.view());
                menu.omazonCached=generation.toString().equals(r.id);
                out.setString("status",status);out.setBoolean("reset",!menu.omazonCached);
                out.setUniqueId("generation",generation);
                out.setUniqueId("nonce",menu.omazonNonce);
            }
            NBTTagCompound fav=OmazonMarket.child(OmazonMarket.child(market.data,"favorites"),owner);
            if(r.action==FAVORITE&&ODC.omazon.products.containsKey(r.id)){
                if(fav.hasKey(r.id))fav.removeTag(r.id);else if(fav.getSize()<256)fav.setBoolean(r.id,true);
                market.save();
            }
            if(r.action==OPEN||r.action==BUY||r.action==FAVORITE)out.setTag("favorites",fav.copy());
            if(r.action==HISTORY){
                NBTTagList history=market.data.getCompoundTag("history").getTagList(owner,10);
                int page=Math.max(0,Math.min(r.index,history.tagCount()-1));
                out.setInteger("pages",history.tagCount());out.setInteger("page",page);
                if(history.tagCount()>0)out.setTag("order",history.getCompoundTagAt(history.tagCount()-1-page));
            }
            if(r.action==OPEN||r.action==BUY||r.action==PAGE)page(p,r.action==PAGE?r.index:(menu.omazonCached?categories.size():0),menu.omazonCached,out);
            if(r.action==REFRESH){
                NBTTagList states=new NBTTagList();
                for(String id:r.cart.keySet())if(ODC.omazon.products.containsKey(id))states.appendTag(quote(p,id));
                out.setTag("states",states);
            }
            out.setLong("balance",store.account(bank.id).nc);
        }catch(Exception e){
            out=new NBTTagCompound();out.setString("status","error");
            System.err.println("[ODC] OMazon "+p.getUniqueID()+" action="+r.action+": "+e);
        }
        channel.sendTo(new View(r.window,out),p);
    }
    private static OmazonCart reconcileCart(LaptopMenu menu,EconomyStore store){
        OmazonCart saved=menu.omazonCart();
        OmazonCart current=saved.reconcile(store).retain(ODC.omazon.products.keySet());
        if(current!=saved)menu.omazonCart(current);
        return current;
    }

    private static void saveCart(Request r,EntityPlayerMP player,LaptopMenu menu,boolean rateLimited){
        OmazonCart current=menu.omazonCart();
        try{
            if(!rateLimited&&!current.locked()&&ODC.omazon.products.keySet().containsAll(r.cart.keySet())){
                OmazonCart next=current.replace(r.cartRevision,UUID.fromString(r.id),OmazonCart.quantities(r.cart));
                if(next!=current){menu.omazonCart(next);return;}
            }
        }catch(IllegalArgumentException ex){
            // Reject malformed edits and return the laptop's authoritative cart.
        }
        NBTTagCompound out=new NBTTagCompound();
        out.setTag("cart",current.view());
        out.setBoolean("cartConflict",true);
        channel.sendTo(new View(r.window,out),player);
    }

    static NBTTagCompound quote(EntityPlayerMP p,String id){
        OmazonCatalog.Product product=ODC.omazon.products.get(id);
        NBTTagCompound row=market.live(product);row.setString("id",id);
        row.setBoolean("unlocked",product.unlocked(p));row.setLong("now",market.clock.getAsLong());return row;
    }
    static void page(EntityPlayerMP p,int index,boolean cached,NBTTagCompound out){
        int total=categories.size()+products.size(),bytes=0;
        NBTTagList rows=new NBTTagList();
        while(index<total&&rows.tagCount()<32){
            boolean category=index<categories.size();
            String id=category?categories.get(index):products.get(index-categories.size());
            String json=cached?"":descriptors.get(index);
            int size=json.getBytes(StandardCharsets.UTF_8).length+512;
            if(bytes+size>22000&&rows.tagCount()>0)break;
            NBTTagCompound row=category?new NBTTagCompound():quote(p,id);
            row.setBoolean("category",category);if(!cached)row.setString("json",json);rows.appendTag(row);index++;bytes+=size;
        }
        out.setTag("rows",rows);out.setInteger("next",index<total?index:-1);
    }
    public static final class Client implements IMessageHandler<View,IMessage>{
        public IMessage onMessage(View m,MessageContext ctx){
            net.minecraftforge.fml.common.FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->accept(m));return null;
        }
        @SideOnly(Side.CLIENT) private static void accept(View m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.currentScreen instanceof LaptopScreen&&mc.player!=null&&mc.player.openContainer.windowId==m.window)
                ((LaptopScreen)mc.currentScreen).omazon.update(m.tag);
        }
    }
}
