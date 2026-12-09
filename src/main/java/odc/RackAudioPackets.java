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
