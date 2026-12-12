package odc;

import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import static odc.RepairCatalog.*;

/** Vanilla slots own the actual stacks. Only the six-bit model mask is broadcast. */
public final class RepairTile extends Tiles.InventoryTile {
    static final int SPARES=7, SIZE=15;
    RepairMenu editor;
    private int visual;

    public RepairTile(){super(SIZE);}

    @Override public void readFromNBT(NBTTagCompound tag){
        super.readFromNBT(tag);
        visual=modules();
    }
    @Override public void setInventorySlotContents(int i,ItemStack stack){
        if(i<SPARES && stack.getCount()>1)return;
        super.setInventorySlotContents(i,stack);
    }
    @Override public int getInventoryStackLimit(){return 64;}
    @Override public boolean isItemValidForSlot(int i,ItemStack stack){
        if(stack.isEmpty())return false;
        if(i==0)return Hardware.part(stack.getItem())!=null;
        if(i<SPARES)return stack.getItem()==Hardware.REPAIR_ITEMS.get(Tool.values()[i-1].id());
        return Hardware.spare(stack)!=null;
    }
    boolean has(Tool tool){
        int i=tool.ordinal()+1;
        return isItemValidForSlot(i,slots.get(i));
    }
    int modules(){
        if(world!=null&&world.isRemote)return visual;
        int mask=0;
        for(Tool tool:Tool.values())if(has(tool))mask|=1<<tool.ordinal();
        return mask;
    }
    ItemStack spare(Position p){
        for(int i=SPARES;i<SIZE;i++)if(p.accepts(Hardware.spare(slots.get(i))))return slots.get(i);
        return ItemStack.EMPTY;
    }
    @Override void changed(){
        if(world==null || world.isRemote)return;
        markDirty();
        if(visual==modules())return;
        visual=modules();
        IBlockState state=world.getBlockState(pos);
        world.notifyBlockUpdate(pos,state,state,2);
    }
    @Override public NBTTagCompound getUpdateTag(){
        NBTTagCompound tag=new NBTTagCompound();
        tag.setInteger("x",pos.getX());tag.setInteger("y",pos.getY());tag.setInteger("z",pos.getZ());
        tag.setString("id","odc:repair_bench");
        tag.setInteger("Modules",modules());
        return tag;
    }
    @Override public void handleUpdateTag(NBTTagCompound tag){
        visual=tag.getInteger("Modules");
        if(world!=null)Tiles.renderUpdate(world,pos.add(-1,0,-1),pos.add(1,0,1));
    }
    @Override public void onDataPacket(NetworkManager network,SPacketUpdateTileEntity packet){
        handleUpdateTag(packet.getNbtCompound());
    }
    @Override public void onChunkUnload(){
        editor=null;
        super.onChunkUnload();
    }
}
