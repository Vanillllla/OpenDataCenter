package odc;

import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Remote connections transfer and acknowledge the catalog; local connections share the validated server snapshot. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class BalancePackets {
    private static SimpleNetworkWrapper channel;
    private static byte[] payload;
    private static String checksum;
    private static final Set<NetworkManager> ready=Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<EntityPlayerMP,Long> pending=new IdentityHashMap<>();

    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_balance");
        channel.registerMessage(SegmentHandler.class,Segment.class,0,Side.CLIENT);
        channel.registerMessage(AcknowledgementHandler.class,Acknowledgement.class,1,Side.SERVER);
    }

    static void start(BalanceCatalog catalog)throws IOException{
        byte[] encoded=BalanceWire.encode(catalog);
        stop();
        payload=encoded;checksum=catalog.data.checksum;
    }
    static void stop(){payload=null;checksum=null;ready.clear();pending.clear();}
    static boolean canOpen(EntityPlayer player){
        return payload==null||!(player instanceof EntityPlayerMP)||ready.contains(((EntityPlayerMP)player).connection.netManager);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(payload==null||!(event.player instanceof EntityPlayerMP))return;
        EntityPlayerMP player=(EntityPlayerMP)event.player;
        // A local channel is in the same JVM and BalanceCatalog.current()
        // already resolves the validated server snapshot on both sides.
        // Do not use isDedicatedServer(): remote guests of a LAN world still
        // need the full transfer and checksum acknowledgement.
        NetworkManager manager=player.connection.netManager;
        if(!BalanceSyncPolicy.requiresTransfer(manager.isLocalChannel())){
            ready.add(manager);
            return;
        }
        pending.put(player,System.nanoTime());
        int count=BalanceWire.count(payload);
        for(int i=0;i<count;i++)channel.sendTo(new Segment(checksum,count,i,BalanceWire.chunk(payload,i)),player);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(!(event.player instanceof EntityPlayerMP))return;
        EntityPlayerMP player=(EntityPlayerMP)event.player;
        ready.remove(player.connection.netManager);pending.remove(player);
    }

    @SubscribeEvent public static void timeout(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||pending.isEmpty())return;
        long now=System.nanoTime();
        Iterator<Map.Entry<EntityPlayerMP,Long>> iterator=pending.entrySet().iterator();
        while(iterator.hasNext()){
            Map.Entry<EntityPlayerMP,Long> waiting=iterator.next();
            if(!BalanceSyncPolicy.expired(now,waiting.getValue(),ODC.balanceSyncTimeoutSeconds))continue;
            EntityPlayerMP player=waiting.getKey();iterator.remove();
            player.connection.disconnect(new TextComponentString("OpenDataCenter balance synchronization timed out"));
        }
    }

    public static final class Segment implements IMessage {
        int protocol,schema,count,index;
        String checksum;
        byte[] bytes;
        public Segment(){}
        Segment(String checksum,int count,int index,byte[] bytes){
            protocol=BalanceWire.PROTOCOL;schema=BalanceData.SCHEMA_VERSION;
            this.checksum=checksum;this.count=count;this.index=index;this.bytes=bytes;
        }
        @Override public void toBytes(ByteBuf out){
            out.writeByte(protocol).writeByte(schema).writeByte(count).writeByte(index);
            out.writeBytes(checksum.getBytes(StandardCharsets.US_ASCII));out.writeBytes(bytes);
        }
        @Override public void fromBytes(ByteBuf in){
            if(in.readableBytes()<69||in.readableBytes()>68+BalanceWire.CHUNK){in.skipBytes(in.readableBytes());return;}
            protocol=in.readUnsignedByte();schema=in.readUnsignedByte();count=in.readUnsignedByte();index=in.readUnsignedByte();
            byte[] hash=new byte[64];in.readBytes(hash);checksum=new String(hash,StandardCharsets.US_ASCII);
            bytes=new byte[in.readableBytes()];in.readBytes(bytes);
        }
    }
    public static final class Acknowledgement implements IMessage {
        String checksum;
        public Acknowledgement(){}
        Acknowledgement(String checksum){this.checksum=checksum;}
        @Override public void toBytes(ByteBuf out){out.writeBytes(checksum.getBytes(StandardCharsets.US_ASCII));}
        @Override public void fromBytes(ByteBuf in){
            if(in.readableBytes()!=64){in.skipBytes(in.readableBytes());return;}
            byte[] bytes=new byte[64];in.readBytes(bytes);checksum=new String(bytes,StandardCharsets.US_ASCII);
        }
    }
    public static final class AcknowledgementHandler implements IMessageHandler<Acknowledgement,IMessage> {
        @Override public IMessage onMessage(Acknowledgement message,MessageContext context){
            EntityPlayerMP player=context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(()->{
                if(checksum!=null&&checksum.equals(message.checksum)&&pending.remove(player)!=null)
                    ready.add(player.connection.netManager);
            });
            return null;
        }
    }
    public static final class SegmentHandler implements IMessageHandler<Segment,IMessage> {
        @Override public IMessage onMessage(Segment message,MessageContext context){
            FMLCommonHandler.instance().getWorldThread(context.netHandler).addScheduledTask(()->ClientSession.receive(context,message));
            return null;
        }
    }

    @SideOnly(Side.CLIENT)
    @Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
    public static final class ClientSession {
        private static NetworkManager connection;
        private static BalanceWire.Assembly assembly;
        private static volatile boolean waiting;

        @SubscribeEvent public static synchronized void connect(FMLNetworkEvent.ClientConnectedToServerEvent event){
            connection=event.getManager();
            assembly=null;BalanceCatalog.activateRemote(null);
            waiting=BalanceSyncPolicy.requiresTransfer(event.isLocal());
        }
        @SubscribeEvent public static synchronized void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event){
            if(connection!=event.getManager())return;
            connection=null;assembly=null;waiting=false;BalanceCatalog.activateRemote(null);
        }
        static boolean waiting(){return waiting;}

        static synchronized void receive(MessageContext context,Segment message){
            NetworkManager manager=context.getClientHandler().getNetworkManager();
            if(manager!=connection||!waiting)return;
            try{
                if(message.protocol!=BalanceWire.PROTOCOL||message.schema!=BalanceData.SCHEMA_VERSION||message.bytes==null)
                    throw new IOException("incompatible catalog protocol or schema");
                if(assembly==null)assembly=new BalanceWire.Assembly(message.checksum,message.count);
                byte[] complete=assembly.receive(message.checksum,message.count,message.index,message.bytes);
                if(complete==null)return;
                BalanceCatalog catalog=BalanceWire.decode(complete,message.checksum);
                BalanceCatalog.activateRemote(catalog);
                assembly=null;waiting=false;
                channel.sendToServer(new Acknowledgement(message.checksum));
            }catch(IOException|IllegalArgumentException ex){
                assembly=null;waiting=false;BalanceCatalog.activateRemote(null);
                manager.closeChannel(new TextComponentString("OpenDataCenter balance rejected: "+ex.getMessage()));
            }
        }
    }
}
