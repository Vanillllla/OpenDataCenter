package odc;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketSetSlot;

/** Player main inventory (hotbar plus backpack), not a GUI container's slot indices. */
final class OdnsDeliveryInventory {
    private OdnsDeliveryInventory(){}
    static void insert(List<ItemStack> slots,int limit,ItemStack remaining){
        for(int pass=0;pass<2&&!remaining.isEmpty();pass++){
            for(int i=0;i<slots.size()&&!remaining.isEmpty();i++){
                ItemStack old=slots.get(i);
                if(pass==0&&!old.isEmpty()&&old.isStackable()&&remaining.isStackable()
                    &&ItemStack.areItemsEqual(old,remaining)&&ItemStack.areItemStackTagsEqual(old,remaining)){
                    int add=Math.min(remaining.getCount(),Math.max(0,Math.min(old.getMaxStackSize(),limit)-old.getCount()));
                    if(add>0){old.grow(add);remaining.shrink(add);}
                }else if(pass==1&&old.isEmpty()){
                    int add=Math.min(remaining.getCount(),Math.min(remaining.getMaxStackSize(),limit));
                    if(add>0){ItemStack part=remaining.copy();part.setCount(add);slots.set(i,part);remaining.shrink(add);}
                }
            }
        }
    }
    /** Commit a fully staged delivery while preserving unchanged stack identities.
     * Held laptop containers validate the original server-side stack object. */
    static void applyStaged(List<ItemStack> slots,List<ItemStack> staged){
        if(slots.size()!=staged.size())throw new IllegalArgumentException("Inventory size changed");
        for(int i=0;i<slots.size();i++)if(!ItemStack.areItemStacksEqual(slots.get(i),staged.get(i)))slots.set(i,staged.get(i));
    }
    static void sync(List<ItemStack> slots,Consumer<SPacketSetSlot> send){
        // Vanilla window -2 updates InventoryPlayer directly, even with a slotless laptop open.
        // Window 0 updates are ignored for non-hotbar slots while another container is open.
        for(int i=0;i<slots.size();i++)send.accept(new SPacketSetSlot(-2,i,slots.get(i).copy()));
    }
}
