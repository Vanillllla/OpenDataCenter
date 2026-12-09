package odc;

import java.util.UUID;
import io.netty.buffer.ByteBuf;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Compact, server-to-client audio snapshots; no item stacks or geometry updates. */
public final class RackAudioPackets {
    static final int STATE=0, START=1, STOP=2, INSERT=3, REMOVE=4;
    private static SimpleNetworkWrapper channel;

    static void register() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("odc_audio");
        channel.registerMessage(Client.class, Message.class, 0, Side.CLIENT);
        channel.registerMessage(PowerClient.class, PowerMessage.class, 1, Side.CLIENT);
        channel.registerMessage(CoolingClient.class, CoolingMessage.class, 2, Side.CLIENT);
    }

    static void publish(Tiles.Rack rack, int event) {
        if (channel == null || rack.getWorld() == null || rack.getWorld().isRemote) return;
        BlockPos p = rack.getPos();
        int dim = rack.getWorld().provider.getDimension();
        Message m = new Message(dim, p, rack.id, rack.audioMix, event);
        NetworkRegistry.TargetPoint point = new NetworkRegistry.TargetPoint(dim, p.getX()+.5, p.getY()+.5, p.getZ()+.5, 16);
        if (event == STATE) channel.sendToAllTracking(m, point);
        else channel.sendToAllAround(m, point);
    }

    static void publishCooling(Tiles.Owned tile){
        if(channel==null||tile.getWorld()==null||tile.getWorld().isRemote)return;
        if(!(tile instanceof Tiles.Chiller)&&!(tile instanceof Tiles.Rack))return;
        if(tile instanceof Tiles.Rack&&((Tiles.Rack)tile).role==-1)return;
        BlockPos p=tile.getPos();int dim=tile.getWorld().provider.getDimension();
        UUID rack=tile instanceof Tiles.Rack?((Tiles.Rack)tile).id:null;
        CoolingMessage m=new CoolingMessage(dim,p,rack,tile.coolingAudio);
        channel.sendToAllTracking(m,new NetworkRegistry.TargetPoint(dim,p.getX()+.5,p.getY()+.5,p.getZ()+.5,16));
    }

    public static final class CoolingMessage implements IMessage{
        int dim;BlockPos pos;UUID rack;boolean active;
        public CoolingMessage(){}
        CoolingMessage(int dim,BlockPos pos,UUID rack,boolean active){
            this.dim=dim;this.pos=pos;this.rack=rack;this.active=active;
        }
        @Override public void toBytes(ByteBuf b){
            b.writeInt(dim);b.writeLong(pos.toLong());b.writeBoolean(rack!=null);
            if(rack!=null){b.writeLong(rack.getMostSignificantBits());b.writeLong(rack.getLeastSignificantBits());}
            b.writeBoolean(active);
        }
        @Override public void fromBytes(ByteBuf b){
            dim=b.readInt();pos=BlockPos.fromLong(b.readLong());
            rack=b.readBoolean()?new UUID(b.readLong(),b.readLong()):null;active=b.readBoolean();
        }
    }

    public static final class CoolingClient implements IMessageHandler<CoolingMessage,IMessage>{
        @Override public IMessage onMessage(CoolingMessage m,MessageContext ctx){
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->accept(m));
            return null;
        }
        @SideOnly(Side.CLIENT)
        private static void accept(CoolingMessage m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.world==null||mc.world.provider.getDimension()!=m.dim||!mc.world.isBlockLoaded(m.pos))return;
            net.minecraft.tileentity.TileEntity tile=mc.world.getTileEntity(m.pos);
            if(m.rack!=null){
                if(!(tile instanceof Tiles.Rack))return;
                Tiles.Rack r=(Tiles.Rack)tile;
                if(r.role==-1||!m.rack.equals(r.id))return;
                r.coolingAudio=m.active;
            }else if(tile instanceof Tiles.Chiller)((Tiles.Chiller)tile).coolingAudio=m.active;
        }
    }

    static void publishPower(Tiles.Owned tile,int event) {
        if(channel==null||tile.getWorld()==null||tile.getWorld().isRemote)return;
        net.minecraft.util.math.Vec3d c=PowerAudioEvents.center(tile);
        int dim=tile.getWorld().provider.getDimension();
        PowerMessage m=new PowerMessage(dim,tile.getPos(),tile.getWorld().getTotalWorldTime(),event,c.x,c.y,c.z);
        channel.sendToAllAround(m,new NetworkRegistry.TargetPoint(dim,c.x,c.y,c.z,16));
    }

    public static final class PowerMessage implements IMessage {
        int dim,event;
        BlockPos pos;
        long tick;
        double x,y,z;
        public PowerMessage(){}
        PowerMessage(int dim,BlockPos pos,long tick,int event,double x,double y,double z){
            this.dim=dim;this.pos=pos;this.tick=tick;this.event=event;this.x=x;this.y=y;this.z=z;
        }
        @Override public void toBytes(ByteBuf b){
            b.writeInt(dim);b.writeLong(pos.toLong());b.writeLong(tick);b.writeByte(event);
            b.writeDouble(x);b.writeDouble(y);b.writeDouble(z);
        }
        @Override public void fromBytes(ByteBuf b){
            dim=b.readInt();pos=BlockPos.fromLong(b.readLong());tick=b.readLong();event=b.readUnsignedByte();
            x=b.readDouble();y=b.readDouble();z=b.readDouble();
        }
    }

    public static final class PowerClient implements IMessageHandler<PowerMessage,IMessage>{
        @Override public IMessage onMessage(PowerMessage m,MessageContext ctx){
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(()->accept(m));
            return null;
        }
        @SideOnly(Side.CLIENT)
        private static void accept(PowerMessage m){
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.world==null||mc.world.provider.getDimension()!=m.dim||!mc.world.isBlockLoaded(m.pos))return;
            net.minecraft.tileentity.TileEntity tile=mc.world.getTileEntity(m.pos);
            if(m.event==PowerAudioState.TRIP){
                if(!(tile instanceof Tiles.Transformer)&&!(tile instanceof Tiles.Battery))return;
            }else if(m.event==PowerAudioState.START||m.event==PowerAudioState.STOP){
                if(!(tile instanceof Tiles.Transformer))return;
            }else return;
            AudioEngine.powerEvent(m);
        }
    }

    public static final class Message implements IMessage {
        int dim, mix, event;
        BlockPos pos;
        UUID rack;
        public Message() {}
        Message(int dim, BlockPos pos, UUID rack, int mix, int event) {
            this.dim=dim; this.pos=pos; this.rack=rack; this.mix=mix; this.event=event;
        }
        @Override public void toBytes(ByteBuf b) {
            b.writeInt(dim); b.writeLong(pos.toLong()); b.writeLong(rack.getMostSignificantBits());
            b.writeLong(rack.getLeastSignificantBits()); b.writeInt(mix); b.writeByte(event);
        }
        @Override public void fromBytes(ByteBuf b) {
            dim=b.readInt(); pos=BlockPos.fromLong(b.readLong()); rack=new UUID(b.readLong(),b.readLong());
            mix=b.readInt(); event=b.readUnsignedByte();
        }
    }

    public static final class Client implements IMessageHandler<Message,IMessage> {
        @Override public IMessage onMessage(Message m, MessageContext ctx) {
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(() -> accept(m));
            return null;
        }
        @SideOnly(Side.CLIENT)
        private static void accept(Message m) {
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            if(mc.world==null || mc.world.provider.getDimension()!=m.dim || !mc.world.isBlockLoaded(m.pos)) return;
            net.minecraft.tileentity.TileEntity tile=mc.world.getTileEntity(m.pos);
            if(!(tile instanceof Tiles.Rack)) return;
            Tiles.Rack r=(Tiles.Rack)tile;
            if(r.role==-1 || !r.id.equals(m.rack)) return;
            if(m.event==STATE) r.audioMix=m.mix;
            else if(m.event>=START && m.event<=REMOVE) AudioEngine.rackEvent(r,m.event);
        }
    }
}
