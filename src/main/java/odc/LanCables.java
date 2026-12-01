package odc;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.inventory.InventoryHelper;
final class LanCables {
 static int count(EntityPlayer p,int tier){int n=0;for(ItemStack s:p.inventory.mainInventory)if(!s.isEmpty()&&s.getItem()==Hardware.lan(tier))n+=s.getCount();return n;}
 static boolean take(EntityPlayer p,int tier){if(LogicalLinks.speed(tier)==0)return false;for(ItemStack s:p.inventory.mainInventory)if(!s.isEmpty()&&s.getItem()==Hardware.lan(tier)){s.shrink(1);p.inventory.markDirty();return true;}return false;}
 static void refund(World w,BlockPos pos,EntityPlayer p,int tier){if(LogicalLinks.speed(tier)==0||w==null||w.isRemote)return;ItemStack s=new ItemStack(Hardware.lan(tier));if(p!=null){p.inventory.addItemStackToInventory(s);p.inventory.markDirty();}if(!s.isEmpty())drop(w,pos,s);}
 // Spawn outside the front face (including the item's collision radius).
 // InventoryHelper adds random offsets and motion, so use an explicit entity for racks.
 static Vec3d rackDropPosition(BlockPos pos,EnumFacing front){
     return new Vec3d(pos.getX()+.5+front.getXOffset()*.75,pos.getY()+.5,pos.getZ()+.5+front.getZOffset()*.75);
 }
 static void drop(World w,BlockPos pos,ItemStack stack){
     IBlockState state=w.getBlockState(pos);
     if(state.getBlock() instanceof Blocks.Rack){
         EnumFacing front=state.getValue(Blocks.FACING);
         Vec3d at=rackDropPosition(pos,front);
         EntityItem item=new EntityItem(w,at.x,at.y,at.z,stack);
         item.motionX=front.getXOffset()*.06;
         item.motionY=.10;
         item.motionZ=front.getZOffset()*.06;
         item.setDefaultPickupDelay();
         w.spawnEntity(item);
     }else InventoryHelper.spawnItemStack(w,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,stack);
 }
}
