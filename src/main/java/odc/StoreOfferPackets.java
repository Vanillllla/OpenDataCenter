package odc;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid=ODC.ID)
public final class StoreOfferPackets {
    static final int PAGE_BYTES=24000;
    private static SimpleNetworkWrapper channel;
    private static List<byte[]> pages;
    private static final Map<NetHandlerPlayServer,Integer> transfers=new IdentityHashMap<>();
    private static final Set<NetHandlerPlayServer> requested=Collections.newSetFromMap(new IdentityHashMap<>());

    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_store_offers");
        channel.registerMessage(RequestHandler.class,Request.class,0,Side.SERVER);
        channel.registerMessage(PageHandler.class,Page.class,1,Side.CLIENT);
    }

    static void stop(){
        pages=null;
        transfers.clear();
        requested.clear();
    }

    static void request(){channel.sendToServer(new Request());}

    private static List<byte[]> serverPages(){
        if(pages==null){
            List<StoreOffers.Offer> offers=new ArrayList<>();
            try{OdnsMarket.collectStoreOffers(offers);}
            catch(Exception ex){System.err.println("[ODC] ODNS recipe viewer catalogue: "+ex);}
            for(ComponentCatalog.Product product:ComponentCatalog.PRODUCTS.values())
                offers.add(new StoreOffers.Offer(StoreOffers.Shop.ODIGIKEY,product.stack(),false));
            if(ODC.omazon!=null)StoreOffers.collectOMazon(ODC.omazon,offers);
            pages=encode(offers);
        }
        return pages;
    }

    static List<byte[]> encode(List<StoreOffers.Offer> offers){
        List<byte[]> result=new ArrayList<>();
        Set<NBTTagCompound> seen=new HashSet<>();
        ByteBuf page=Unpooled.buffer(),row=Unpooled.buffer();
        int skipped=0;
        try{
            for(StoreOffers.Offer offer:offers){
                row.clear();
                try{
                    NBTTagCompound tag=offer.write();
                    if(!seen.add(tag))continue;
                    ByteBufUtils.writeTag(row,tag);
                }catch(RuntimeException ex){
                    skipped++;
                    continue;
                }
                if(row.readableBytes()>PAGE_BYTES){skipped++;continue;}
                if(page.readableBytes()+row.readableBytes()>PAGE_BYTES)result.add(take(page));
                page.writeBytes(row);
            }
            if(page.isReadable()||result.isEmpty())result.add(take(page));
        }finally{
            page.release();
            row.release();
        }
        if(skipped>0)System.err.println("[ODC] Recipe viewer skipped "+skipped+" oversized or invalid offer stacks");
        return result;
    }

    private static byte[] take(ByteBuf page){
        byte[] bytes=new byte[page.readableBytes()];
        page.readBytes(bytes);
        page.clear();
        return bytes;
    }

    static void decode(byte[] bytes,List<StoreOffers.Offer> offers){
        ByteBuf page=Unpooled.wrappedBuffer(bytes);
        try{
            while(page.isReadable()){
                NBTTagCompound tag=ByteBufUtils.readTag(page);
                if(tag==null)throw new IllegalArgumentException("Invalid shop offer");
                StoreOffers.Offer offer=StoreOffers.Offer.read(tag);
                if(offer!=null)offers.add(offer);
            }
        }finally{page.release();}
    }

    @SubscribeEvent public static void send(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||transfers.isEmpty())return;
        List<byte[]> snapshot=serverPages();
        Iterator<Map.Entry<NetHandlerPlayServer,Integer>> pending=transfers.entrySet().iterator();
        while(pending.hasNext()){
            Map.Entry<NetHandlerPlayServer,Integer> transfer=pending.next();
            int index=transfer.getValue();
            boolean last=index+1==snapshot.size();
            channel.sendTo(new Page(last,snapshot.get(index)),transfer.getKey().player);
            if(last)pending.remove();
            else transfer.setValue(index+1);
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(!(event.player instanceof EntityPlayerMP))return;
        NetHandlerPlayServer connection=((EntityPlayerMP)event.player).connection;
        transfers.remove(connection);
        requested.remove(connection);
    }

    public static final class Request implements IMessage {
        public void toBytes(ByteBuf out){}
        public void fromBytes(ByteBuf in){}
    }

    public static final class RequestHandler implements IMessageHandler<Request,IMessage> {
        public IMessage onMessage(Request message,MessageContext context){
            NetHandlerPlayServer connection=context.getServerHandler();
            connection.player.getServerWorld().addScheduledTask(()->{
                if(connection.netManager.isChannelOpen()&&requested.add(connection))transfers.put(connection,0);
            });
            return null;
        }
    }

    public static final class Page implements IMessage {
        boolean last;
        byte[] bytes;
        public Page(){}
        Page(boolean last,byte[] bytes){this.last=last;this.bytes=bytes;}
        public void toBytes(ByteBuf out){out.writeBoolean(last).writeBytes(bytes);}
        public void fromBytes(ByteBuf in){
            if(in.readableBytes()<1||in.readableBytes()>PAGE_BYTES+1){in.skipBytes(in.readableBytes());return;}
            last=in.readBoolean();
            bytes=new byte[in.readableBytes()];
            in.readBytes(bytes);
        }
    }

    public static final class PageHandler implements IMessageHandler<Page,IMessage> {
        public IMessage onMessage(Page page,MessageContext context){
            FMLCommonHandler.instance().getWorldThread(context.netHandler)
                .addScheduledTask(()->ClientStoreOffers.receive(context.getClientHandler(),page));
            return null;
        }
    }
}
