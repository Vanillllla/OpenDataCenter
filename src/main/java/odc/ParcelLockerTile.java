package odc;

import javax.annotation.Nullable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;

/** All four full cubes expose the same output inventory, including unsided queries. */
public final class ParcelLockerTile extends TileEntity implements ISidedInventory {
    private static final int[] SLOTS=java.util.stream.IntStream.range(0,ParcelDelivery.SIZE).toArray();
    private final IItemHandler output=new IItemHandler(){
        @Override public int getSlots(){return getSizeInventory();}
        @Override public ItemStack getStackInSlot(int slot){return ParcelLockerTile.this.getStackInSlot(slot).copy();}
        @Override public int getSlotLimit(int slot){return 64;}
        @Override public boolean isItemValid(int slot,ItemStack stack){return false;}
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return stack;}
        @Override public ItemStack extractItem(int slot,int amount,boolean simulate){
            if(amount<=0)return ItemStack.EMPTY;
            if(!simulate)return decrStackSize(slot,amount);
            ItemStack stack=getStackInSlot(slot);
            if(!stack.isEmpty())stack.setCount(Math.min(stack.getCount(),amount));
            return stack;
        }
    };
    @Override public boolean hasCapability(Capability<?> capability,@Nullable EnumFacing side){
        return capability==CapabilityItemHandler.ITEM_HANDLER_CAPABILITY||super.hasCapability(capability,side);
    }
    @Override public <T> T getCapability(Capability<T> capability,@Nullable EnumFacing side){
        return capability==CapabilityItemHandler.ITEM_HANDLER_CAPABILITY?
            CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(output):super.getCapability(capability,side);
    }
    @Override public void onLoad(){
        super.onLoad();
        if(world.isRemote)return;
        IBlockState state=world.getBlockState(pos);
        if(state.getBlock()==Hardware.LOCKER&&ParcelLockerBlock.base(pos,state).equals(pos))
            ParcelDelivery.get(world).placed(pos);
    }
    private NonNullList<ItemStack> contents(){
        if(world==null||world.isRemote||isInvalid()||!world.isBlockLoaded(pos))return null;
        IBlockState state=world.getBlockState(pos);
        if(state.getBlock()!=Hardware.LOCKER)return null;
        return ParcelDelivery.get(world).items(ParcelLockerBlock.base(pos,state));
    }
    @Override public void markDirty(){
        if(world!=null&&!world.isRemote)ParcelDelivery.get(world).changed();
        super.markDirty();
    }
    @Override public int getSizeInventory(){return ParcelDelivery.SIZE;}
    @Override public int getInventoryStackLimit(){return 64;}
    @Override public int[] getSlotsForFace(EnumFacing side){return SLOTS;}
    @Override public boolean canInsertItem(int i,ItemStack stack,EnumFacing side){return false;}
    @Override public boolean canExtractItem(int i,ItemStack stack,EnumFacing side){return true;}
    @Override public boolean isItemValidForSlot(int i,ItemStack stack){return false;}
    @Override public boolean isEmpty(){
        NonNullList<ItemStack> items=contents();
        if(items!=null)for(ItemStack stack:items)if(!stack.isEmpty())return false;
        return true;
    }
    @Override public ItemStack getStackInSlot(int i){
        NonNullList<ItemStack> items=contents();
        return items==null||i<0||i>=items.size()?ItemStack.EMPTY:items.get(i);
    }
    @Override public ItemStack decrStackSize(int i,int amount){
        NonNullList<ItemStack> items=contents();
        if(items==null||amount<=0)return ItemStack.EMPTY;
        ItemStack taken=ItemStackHelper.getAndSplit(items,i,amount);
        if(!taken.isEmpty())markDirty();
        return taken;
    }
    @Override public ItemStack removeStackFromSlot(int i){return decrStackSize(i,64);}
    @Override public void setInventorySlotContents(int i,ItemStack stack){
        if(stack.isEmpty())removeStackFromSlot(i);
    }
    @Override public boolean isUsableByPlayer(EntityPlayer p){
        return p.world==world&&!p.isSpectator()&&p.getDistanceSq(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=64
            &&world.getTileEntity(pos)==this&&contents()!=null;
    }
    @Override public String getName(){return "tile.odc.parcel_locker.name";}
    @Override public boolean hasCustomName(){return false;}
    @Override public ITextComponent getDisplayName(){return new TextComponentTranslation(getName());}
    @Override public void openInventory(EntityPlayer player){}
    @Override public void closeInventory(EntityPlayer player){}
    @Override public int getFieldCount(){return 0;}
    @Override public int getField(int id){return 0;}
    @Override public void setField(int id,int value){}
    @Override public void clear(){
        NonNullList<ItemStack> items=contents();
        if(items!=null){items.clear();markDirty();}
    }
}
