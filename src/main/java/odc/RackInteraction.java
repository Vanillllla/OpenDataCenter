package odc;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** Rack operations use the vanilla right-click packet and the server's sneak state.
 * Only the door outside its block needs a custom ray-traced interaction. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid=ODC.ID)
public final class RackInteraction {
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public static void rackSneakClick(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){
        // Forge/vanilla normally bypass block activation when sneaking with an item.
        // Keep the normal packet, but force the front rack interaction instead of
        // predicting item placement. Runs on both sides; only the server mutates.
        if(e.getHand()!=EnumHand.MAIN_HAND||!e.getEntityPlayer().isSneaking()||e.getEntityPlayer().isSpectator())return;
        net.minecraft.block.state.IBlockState state=e.getWorld().getBlockState(e.getPos());
        if(!(state.getBlock() instanceof Blocks.Rack)||e.getFace()!=state.getValue(Blocks.FACING))return;
        if(e.getUseBlock()==net.minecraftforge.fml.common.eventhandler.Event.Result.DENY)return;
        e.setUseBlock(net.minecraftforge.fml.common.eventhandler.Event.Result.ALLOW);
        e.setUseItem(net.minecraftforge.fml.common.eventhandler.Event.Result.DENY);
    }
    static SimpleNetworkWrapper channel;
    static void init(){channel=NetworkRegistry.INSTANCE.newSimpleChannel("odc_rack");channel.registerMessage(RemoveHandler.class,Remove.class,0,Side.SERVER);channel.registerMessage(RenameHandler.class,Rename.class,1,Side.SERVER);channel.registerMessage(DoorHandler.class,DoorClick.class,8,Side.SERVER);BatteryCommand.register(channel);DataOSPackets.register(channel);NetworkMapPackets.register(channel);channel.registerMessage(NetworkEditCommand.Handler.class,NetworkEditCommand.class,7,Side.SERVER);channel.registerMessage(UplinkCommand.Handler.class,UplinkCommand.class,5,Side.SERVER);}
    public static final class DoorClick implements IMessage {
        long pos;public DoorClick(){}DoorClick(BlockPos p){pos=p.toLong();}
        public void fromBytes(ByteBuf b){pos=b.readLong();}public void toBytes(ByteBuf b){b.writeLong(pos);}
    }
    static double doorHit(Tiles.Rack r,Vec3d eye,Vec3d end,RayTraceResult obstruction){
        if(r==null||r.role==-1||!r.glassRack())return -1;
        BlockPos p=r.getPos();EnumFacing front=r.getWorld().getBlockState(p).getValue(Blocks.FACING);
        int facing=front.getHorizontalIndex();
        double[] a=RackLayout.Door.local(eye.x-p.getX(),eye.y-p.getY(),eye.z-p.getZ(),facing);
        double[] b=RackLayout.Door.local(end.x-p.getX(),end.y-p.getY(),end.z-p.getZ(),facing);
        double t=RackLayout.Door.hit(a,b,RackLayout.Door.angle(r.doorProgress(0)),r.role==1?2:1);
        if(t<0)return -1;
        if(obstruction!=null&&obstruction.typeOfHit==RayTraceResult.Type.BLOCK){
            double distance=eye.distanceTo(end)*t,wall=eye.distanceTo(obstruction.hitVec);
            BlockPos q=obstruction.getBlockPos();
            boolean ownFront=(q.equals(p)||r.role==1&&q.equals(p.up()))&&obstruction.sideHit==front;
            if(wall+.015<distance&&!(ownFront&&wall+.16>=distance))return -1;
        }
        return t;
    }
    public static final class DoorHandler implements IMessageHandler<DoorClick,IMessage>{
        public IMessage onMessage(DoorClick m,MessageContext ctx){
            EntityPlayerMP p=ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(()->{
                World w=p.world;BlockPos pos=BlockPos.fromLong(m.pos);Tiles.Rack r=RackMultiblock.at(w,pos);
                if(r==null||r.role==-1||!r.glassRack()||!r.allows(p)||p.isSpectator()||p.isSneaking())return;
                double reach=Math.min(6,p.getEntityAttribute(EntityPlayer.REACH_DISTANCE).getAttributeValue());
                Vec3d eye=p.getPositionEyes(1),look=p.getLook(1),end=new Vec3d(eye.x+look.x*reach,eye.y+look.y*reach,eye.z+look.z*reach);
                if(doorHit(r,eye,end,w.rayTraceBlocks(eye,end,false,false,false))>=0)r.toggleDoor();
            });return null;
        }
    }
    public static final class Remove implements IMessage {long pos;public Remove(){}Remove(BlockPos p){pos=p.toLong();}public void fromBytes(ByteBuf b){pos=b.readLong();}public void toBytes(ByteBuf b){b.writeLong(pos);}}
    /** Reserved discriminator 0: legacy clients must not trigger a second removal path. */
    public static final class RemoveHandler implements IMessageHandler<Remove,IMessage>{
        public IMessage onMessage(Remove m,MessageContext ctx){return null;}
    }
    public static final class Rename implements IMessage {int window,expected;String name;public Rename(){}Rename(int w,int e,String n){window=w;expected=e;name=n;}public void fromBytes(ByteBuf b){window=b.readInt();expected=b.readInt();name=net.minecraftforge.fml.common.network.ByteBufUtils.readUTF8String(b);}public void toBytes(ByteBuf b){b.writeInt(window);b.writeInt(expected);net.minecraftforge.fml.common.network.ByteBufUtils.writeUTF8String(b,name);}}
    public static final class RenameHandler implements IMessageHandler<Rename,IMessage>{public IMessage onMessage(Rename m,MessageContext ctx){EntityPlayerMP p=ctx.getServerHandler().player;p.getServerWorld().addScheduledTask(()->{if(p.openContainer instanceof PanelMenu&&p.openContainer.windowId==m.window)((PanelMenu)p.openContainer).rename(p,m.expected,m.name);});return null;}}
    static int bay(Tiles.Rack rack,EntityPlayer player,BlockPos clicked,float x,float y,float z){
        BlockPos p=rack.getPos();
        int facing=rack.getWorld().getBlockState(p).getValue(Blocks.FACING).getHorizontalIndex();
        Vec3d eye=player.getPositionEyes(1),hit=new Vec3d(clicked.getX()+x,clicked.getY()+y,clicked.getZ()+z);
        Vec3d delta=hit.subtract(eye);
        double distance=eye.distanceTo(hit);
        double reach=Math.min(6,player.getEntityAttribute(EntityPlayer.REACH_DISTANCE).getAttributeValue());
        if(!Double.isFinite(distance)||distance<1e-6||distance>reach+.1)return -1;
        Vec3d end=eye.add(delta.scale((reach+.1)/distance));
        double[] a=RackLayout.Door.local(eye.x-p.getX(),eye.y-p.getY(),eye.z-p.getZ(),facing);
        double[] b=RackLayout.Door.local(end.x-p.getX(),end.y-p.getY(),end.z-p.getZ(),facing);
        return RackLayout.Front.target(rack.layout(),rack.switchBay(),a,b);
    }
    static boolean interact(World w,BlockPos pos,EntityPlayer p,EnumFacing side,float x,float y,float z){if(w.isRemote||p.isSpectator())return true;boolean poolTool=PoolConfiguratorItem.isTool(p.getHeldItemMainhand());boolean remove=p.isSneaking()&&!poolTool;Tiles.Rack local=RackMultiblock.at(w,pos),r=local==null?null:local.master();if(r==null||!r.allows(p)||side!=w.getBlockState(pos).getValue(Blocks.FACING))return true;if(r.glassRack()){if(!remove&&!r.doorOpen){r.toggleDoor();return true;}if(!r.doorAllowsAccess())return true;}int slot=bay(r,p,pos,x,y,z);if(slot<0)return true;int start=r.startAt(slot);ItemStack hand=p.getHeldItem(EnumHand.MAIN_HAND);
        if(poolTool){
            if(start>=0&&r.isServer(start)&&BalancePackets.canOpen(p)){
                String name=PoolConfiguratorItem.pool(hand);
                boolean ok=TaskData.get(w).setPool(r,start,name);
                p.sendStatusMessage(ok?new net.minecraft.util.text.TextComponentTranslation("gui.odc.pool_tool.applied",name):new net.minecraft.util.text.TextComponentTranslation("gui.odc.pool_tool.blocked"),true);
            }
            return true;
        }
        if(remove){
            if(start<0)return true;
            // Server thread: detach tasks/cables and remove the actual stack first.
            // Never copy the rack's contents into the player inventory.
            ItemStack item=r.removeStackFromSlot(start);
            if(item.isEmpty()||!r.getStackInSlot(start).isEmpty())return true;
            ItemStack[] before=new ItemStack[p.inventory.mainInventory.size()];
            for(int i=0;i<before.length;i++)before[i]=p.inventory.mainInventory.get(i).copy();
            // Creative inventory insertion can silently discard leftovers when full.
            if(!p.capabilities.isCreativeMode||p.inventory.getFirstEmptyStack()>=0)p.inventory.addItemStackToInventory(item);
            if(!item.isEmpty())p.dropItem(item,false);
            p.inventory.markDirty();
            if(p instanceof EntityPlayerMP){
                EntityPlayerMP mp=(EntityPlayerMP)p;
                for(int i=0;i<before.length;i++)if(!ItemStack.areItemStacksEqual(before[i],p.inventory.mainInventory.get(i)))
                    mp.connection.sendPacket(new net.minecraft.network.play.server.SPacketSetSlot(-2,i,p.inventory.mainInventory.get(i).copy()));
                mp.inventoryContainer.detectAndSendChanges();
            }
            return true;
        }
        if(start<0){if(Hardware.rackUnits(hand)>0&&r.isItemValidForSlot(slot,hand)){ItemStack one=hand.copy();one.setCount(1);if(p.capabilities.isCreativeMode&&Hardware.units(one)>0&&one.hasTagCompound())one.getTagCompound().removeTag("ServerIdMost");if(p.capabilities.isCreativeMode&&Hardware.units(one)>0&&one.hasTagCompound())one.getTagCompound().removeTag("ServerIdLeast");if(p.capabilities.isCreativeMode&&Hardware.switchTier(one)>0&&one.hasTagCompound()){one.getTagCompound().removeTag("SwitchIdMost");one.getTagCompound().removeTag("SwitchIdLeast");}r.setInventorySlotContents(slot,one);if(!p.capabilities.isCreativeMode)hand.shrink(1);p.inventory.markDirty();}return true;}
        // No general rack GUI. The physical module determines the screen.
        BlockPos q=r.getPos();p.openGui(ODC.instance,(Hardware.switchTier(r.slots.get(start))>0?40:20)+start,w,q.getX(),q.getY(),q.getZ());return true;
    }
}
