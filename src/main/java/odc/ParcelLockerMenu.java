package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class ParcelLockerMenu extends Container {
    private final IInventory locker;
    static ParcelLockerMenu open(EntityPlayer player,World world,BlockPos pos){
        if(world.isRemote)return new ParcelLockerMenu(player,new InventoryBasic("tile.odc.parcel_locker.name",false,ParcelDelivery.SIZE));
        TileEntity tile=world.getTileEntity(pos);
        if(!(tile instanceof ParcelLockerTile)||!((ParcelLockerTile)tile).isUsableByPlayer(player))return null;
        return new ParcelLockerMenu(player,(ParcelLockerTile)tile);
    }
    private ParcelLockerMenu(EntityPlayer player,IInventory locker){
        this.locker=locker;
        for(int i=0;i<ParcelDelivery.SIZE;i++)
            addSlotToContainer(new Slot(locker,i,8+i%9*18,18+i/9*18){
                @Override public boolean isItemValid(ItemStack stack){return false;}
            });
        for(int i=0;i<27;i++)addSlotToContainer(new Slot(player.inventory,9+i,8+i%9*18,139+i/9*18));
        for(int i=0;i<9;i++)addSlotToContainer(new Slot(player.inventory,i,8+i*18,197));
    }
    @Override public boolean canInteractWith(EntityPlayer player){return locker.isUsableByPlayer(player);}
    @Override public boolean canDragIntoSlot(Slot slot){return slot.inventory!=locker;}
    @Override public ItemStack transferStackInSlot(EntityPlayer player,int index){
        if(index<0||index>=ParcelDelivery.SIZE||!canInteractWith(player))return ItemStack.EMPTY;
        Slot slot=getSlot(index);
        ItemStack stack=slot.getStack(),original=stack.copy();
        if(stack.isEmpty()||!mergeItemStack(stack,ParcelDelivery.SIZE,inventorySlots.size(),true))return ItemStack.EMPTY;
        if(stack.isEmpty())slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();
        slot.onTake(player,stack);
        return original;
    }
}
