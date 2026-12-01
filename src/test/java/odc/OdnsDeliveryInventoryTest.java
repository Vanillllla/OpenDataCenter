package odc;

import java.util.*;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.NonNullList;

public final class OdnsDeliveryInventoryTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        Bootstrap.register();
        List<ItemStack> slots=NonNullList.withSize(36,ItemStack.EMPTY);
        for(int i=0;i<9;i++)slots.set(i,new ItemStack(Items.DIAMOND,64));
        ItemStack order=new ItemStack(Items.IRON_INGOT,64);
        OdnsDeliveryInventory.insert(slots,64,order);
        check(order.isEmpty()&&slots.get(9).getCount()==64&&slots.get(9).getItem()==Items.IRON_INGOT,"full hotbar, empty backpack");
        slots.set(9,new ItemStack(Items.IRON_INGOT,60));
        order=new ItemStack(Items.IRON_INGOT,10);
        OdnsDeliveryInventory.insert(slots,64,order);
        check(order.isEmpty()&&slots.get(9).getCount()==64&&slots.get(10).getCount()==6,"merge and spill into next slot");
        for(int i=0;i<35;i++)slots.set(i,new ItemStack(Items.DIAMOND,64));
        order=new ItemStack(Items.IRON_INGOT,3);
        OdnsDeliveryInventory.insert(slots,64,order);
        check(order.isEmpty()&&slots.get(35).getCount()==3,"last backpack slot");
        slots.set(35,new ItemStack(Items.IRON_INGOT,63));
        order=new ItemStack(Items.IRON_INGOT,4);
        OdnsDeliveryInventory.insert(slots,64,order);
        check(order.getCount()==3&&slots.get(35).getCount()==64,"only true overflow remains");
        slots.set(9,ItemStack.EMPTY);slots.set(10,ItemStack.EMPTY);
        ItemStack tagged=new ItemStack(Items.IRON_INGOT,1);tagged.setTagCompound(new NBTTagCompound());tagged.getTagCompound().setString("server","one");
        slots.set(9,tagged);
        ItemStack other=tagged.copy();other.getTagCompound().setString("server","two");
        OdnsDeliveryInventory.insert(slots,64,other);
        check(other.isEmpty()&&slots.get(9).getCount()==1&&slots.get(10).getTagCompound().getString("server").equals("two"),"distinct NBT not merged");
        List<SPacketSetSlot> packets=new ArrayList<>();
        OdnsDeliveryInventory.sync(slots,packets::add);
        check(packets.size()==36,"sync every main slot");
        for(int i=0;i<36;i++){
            SPacketSetSlot packet=packets.get(i);
            check(packet.getWindowId()==-2&&packet.getSlot()==i,"direct inventory index "+i);
            check(ItemStack.areItemStacksEqual(packet.getStack(),slots.get(i)),"authoritative stack "+i);
        }
        System.out.println("PASS ODNS delivery inventory and direct slot packets");
    }
}
