package odc;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

/** Client -> server pointer samples only. No duration, progress or outcome fields. */
public final class RepairPackets {
    private static SimpleNetworkWrapper channel;
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_repair");
        channel.registerMessage(Server.class,Sample.class,0,Side.SERVER);
    }
    static void send(RepairMenu menu,int x,int y,int buttons){
        Sample s=new Sample();
        s.window=menu.windowId;
        s.session=menu.data[RepairMenu.SESSION];
        s.x=x;s.y=y;s.buttons=buttons;
        channel.sendToServer(s);
    }
    public static final class Sample implements IMessage {
        int window,session,x,y,buttons;
        @Override public void toBytes(ByteBuf b){
            b.writeByte(window).writeShort(session).writeByte(x+1).writeByte(y+1).writeByte(buttons);
        }
        @Override public void fromBytes(ByteBuf b){
            if(b.readableBytes()!=6)throw new IllegalArgumentException("Invalid repair input");
            window=b.readUnsignedByte();session=b.readUnsignedShort();
            x=b.readUnsignedByte()-1;y=b.readUnsignedByte()-1;buttons=b.readUnsignedByte();
        }
    }
    public static final class Server implements IMessageHandler<Sample,IMessage> {
        @Override public IMessage onMessage(Sample s,MessageContext ctx){
            EntityPlayerMP player=ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(()->{
                if(player.connection.netManager.isChannelOpen()&&player.openContainer instanceof RepairMenu
                        &&player.openContainer.windowId==s.window)
                    ((RepairMenu)player.openContainer).input(player,s.session,s.x,s.y,s.buttons);
            });
            return null;
        }
    }
    private RepairPackets(){}
}
