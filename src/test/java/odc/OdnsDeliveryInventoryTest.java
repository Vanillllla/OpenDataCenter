package odc;

import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.NonNullList;

public final class OdnsDeliveryInventoryTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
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
        // The staged starter delivery must keep the actual held stack object
        // or the active laptop session becomes invalid before its welcome reply.
        List<ItemStack> live=NonNullList.withSize(36,ItemStack.EMPTY);
        ItemStack held=new ItemStack(Items.BOOK,1);live.set(0,held);
        List<ItemStack> staged=new ArrayList<>();for(ItemStack stack:live)staged.add(stack.copy());
        OdnsDeliveryInventory.insert(staged,64,new ItemStack(Items.IRON_INGOT,32));
        check(live.get(1).isEmpty(),"staging does not change inventory");
        OdnsDeliveryInventory.applyStaged(live,staged);
        check(live.get(0)==held&&live.get(1).getCount()==32,"delivery preserves held laptop identity");
        Map<String,Integer> kit=new HashMap<>();
        for(OdnsJournal.Line line:StarterKit.contents()){
            if(line.loose)kit.putAll(OdnsRules.Configuration.looseItems(line.item,line.components(),1));
            else kit.put(line.item,line.count);
        }
        check(kit.get("odc:ethernet_patch")==2&&kit.get("odc:switch_basic")==1&&kit.get("odc:computer")==1,"starter LAN equipment");
        for(String cable:Arrays.asList("data_cable","fiber_cable","power_cable"))
            check(kit.get("odc:"+cable)==32,"starter cable quantity");
        check(!kit.containsKey("odc:creative_battery")&&!kit.containsKey("odc:crypto_key"),"starter depends on external power");

        Path directory=Files.createTempDirectory("odc-starter-data");
        try{
            NBTTagCompound player=new NBTTagCompound(),forgeData=new NBTTagCompound();
            forgeData.setBoolean("odcStarterDelivered",true);player.setTag("ForgeData",forgeData);
            player.setInteger("TestInventoryCount",kit.size());
            Path dedicated=directory.resolve("playerdata").resolve("player.dat");
            StarterKit.commitPlayerData(dedicated,player,false);
            check(CompressedStreamTools.readCompressed(Files.newInputStream(dedicated)).equals(player),"dedicated inventory and marker persist together");
            NBTTagCompound level=new NBTTagCompound(),data=new NBTTagCompound();
            data.setLong("Time",824);level.setTag("Data",data);
            Path integrated=directory.resolve("level.dat");
            CompressedStreamTools.writeCompressed(level,Files.newOutputStream(integrated));
            StarterKit.commitPlayerData(integrated,player,true);
            NBTTagCompound saved=CompressedStreamTools.readCompressed(Files.newInputStream(integrated)).getCompoundTag("Data");
            check(saved.getLong("Time")==824&&saved.getCompoundTag("Player").equals(player),"singleplayer writes authoritative player data");
        }finally{EconomyStoreTest.cleanup(directory);}
        System.out.println("PASS ODNS delivery inventory and direct slot packets");
    }
}
