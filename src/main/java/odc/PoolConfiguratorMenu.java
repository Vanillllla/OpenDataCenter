package odc;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

/** The server binds edits to the exact held tool and its current Forge window. */
final class PoolConfiguratorMenu extends Container {
    static SimpleNetworkWrapper channel;
    private final EntityPlayer player;
    private final ItemStack tool;
    private final int slot;
    private boolean closed;
    private PoolConfiguratorMenu(EntityPlayer p){player=p;tool=p.getHeldItemMainhand();slot=p.inventory.currentItem;}
    static PoolConfiguratorMenu open(EntityPlayer p){
        if(p==null||p.isSpectator()||!PoolConfiguratorItem.isTool(p.getHeldItemMainhand()))return null;
        return new PoolConfiguratorMenu(p);
    }
    String pool(){return PoolConfiguratorItem.pool(tool);}
    @Override public boolean canInteractWith(EntityPlayer p){
        return p==player&&!closed&&p.isEntityAlive()&&!p.isSpectator()&&p.inventory.currentItem==slot&&
            PoolConfiguratorItem.isTool(p.getHeldItemMainhand())&&(p.world.isRemote||p.getHeldItemMainhand()==tool);
    }
    @Override public ItemStack transferStackInSlot(EntityPlayer p,int index){return ItemStack.EMPTY;}
    @Override public void onContainerClosed(EntityPlayer p){closed=true;super.onContainerClosed(p);}
    static void register(){
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_pool_tool");
        channel.registerMessage(SaveHandler.class,Save.class,0,Side.SERVER);
    }
    public static final class Save implements IMessage {
        int window;String name;
        public Save(){}
        Save(int window,String name){this.window=window;this.name=name;}
        public void toBytes(ByteBuf b){b.writeInt(window);ByteBufUtils.writeUTF8String(b,name);}
        public void fromBytes(ByteBuf b){
            if(b.readableBytes()>140)throw new IllegalArgumentException("Pool name packet too large");
            window=b.readInt();name=ByteBufUtils.readUTF8String(b);
            if(b.isReadable()||PoolResources.name(name)==null)throw new IllegalArgumentException("Invalid pool name");
        }
    }
    public static final class SaveHandler implements IMessageHandler<Save,IMessage>{
        public IMessage onMessage(Save m,MessageContext ctx){
            EntityPlayerMP p=ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(()->{
                if(!(p.openContainer instanceof PoolConfiguratorMenu)||p.openContainer.windowId!=m.window)return;
                PoolConfiguratorMenu menu=(PoolConfiguratorMenu)p.openContainer;
                if(!menu.canInteractWith(p)||!PoolConfiguratorItem.setPool(menu.tool,m.name))return;
                p.inventory.markDirty();p.connection.sendPacket(new SPacketSetSlot(-2,menu.slot,menu.tool.copy()));
                p.inventoryContainer.detectAndSendChanges();
                p.sendStatusMessage(new TextComponentTranslation("gui.odc.pool_tool.saved",menu.pool()),true);
                p.closeScreen();
            });return null;
        }
    }
}
