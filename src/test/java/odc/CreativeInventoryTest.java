package odc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import static odc.Hardware.*;

/** Exercise the real registry, tab contents and recipe-viewer lookup without a graphics context. */
public final class CreativeInventoryTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}

    public static void main(String[] args)throws Exception{
        Bootstrap.register();
        ODC.blocks(new RegistryEvent.Register<>(new ResourceLocation("blocks"),ForgeRegistries.BLOCKS));
        ODC.items(new RegistryEvent.Register<>(new ResourceLocation("items"),ForgeRegistries.ITEMS));
        for(CreativeTabs tab:CreativeTabs.CREATIVE_TAB_ARRAY)
            check(tab==null||!"odc_test".equals(tab.getTabLabel()),"obsolete testing tab");

        List<StoreOffers.Offer> offers=new ArrayList<>();
        OdnsMarket.collectStoreOffers(offers);
        for(ComponentCatalog.Product product:ComponentCatalog.PRODUCTS.values())
            offers.add(new StoreOffers.Offer(StoreOffers.Shop.ODIGIKEY,product.stack(),false));
        StoreOffers viewer=new StoreOffers(offers);
        Set<Item> seen=new HashSet<>();
        List<Item> main=new ArrayList<>();
        for(CreativeTabs tab:new CreativeTabs[]{TAB,HARDWARE_TAB,SPARES_TAB}){
            NonNullList<ItemStack> contents=NonNullList.create();
            tab.displayAllRelevantItems(contents);
            check(!tab.createIcon().isEmpty(),"empty tab icon");
            Part previous=null;
            RepairCatalog.Spare last=null;
            for(ItemStack stack:contents){
                Item item=stack.getItem();
                check(!stack.isEmpty()&&seen.add(item),"duplicate or empty creative item "+item.getRegistryName());
                check(!stack.hasTagCompound(),"unexpected creative preset "+item.getRegistryName());
                Part model=part(item);
                RepairCatalog.Spare spare=variant(stack);
                check(tab==(model!=null?HARDWARE_TAB:spare!=null?SPARES_TAB:TAB),"wrong tab "+item.getRegistryName());
                if(tab==TAB)main.add(item);
                if(model!=null){
                    check(previous==null||previous.kind.compareTo(model.kind)<=0,"hardware grouping");
                    previous=model;
                }
                if(spare!=null){
                    if(last==null)check(spare.element==RepairCatalog.Element.CAPACITOR,"capacitors first");
                    else if(last.element==spare.element&&last.family.equals(spare.family))
                        check(last.mib<=spare.mib,"memory capacity order");
                    last=spare;
                }
                if(model!=null||spare!=null){
                    NonNullList<ItemStack> search=NonNullList.create();
                    item.getSubItems(CreativeTabs.SEARCH,search);
                    check(search.size()==1&&ItemStack.areItemStacksEqual(search.get(0),stack),"search variant");
                    if(model!=null||spare.sale)check(viewer.sources(stack).stream().anyMatch(offer->
                        offer.shop==(model!=null?StoreOffers.Shop.ODNS:StoreOffers.Shop.ODIGIKEY)),"missing store source");
                }
            }
        }
        check(seen.containsAll(ITEMS),"missing registered item");
        for(Block block:BLOCKS)check(main.contains(Item.getItemFromBlock(block)),"missing infrastructure "+block);
        int rack=main.indexOf(Item.getItemFromBlock(RACK));
        check(main.get(rack+1)==Item.getItemFromBlock(RACK_GLASS)&&main.get(rack+2)==Item.getItemFromBlock(TEST_RACK),
            "self-powered rack next to normal racks");
        check(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("odc:test_rack"))==TEST_RACK
            &&TEST_RACK.createTileEntity(null,TEST_RACK.getDefaultState()) instanceof Tiles.Rack,"existing test rack");
        check(new PowerGrid.TestSupply(BlockPos.ORIGIN).outputWatts()==Infrastructure.current().testRackWatts,
            "self-powered rack supply");
        System.out.println("PASS CreativeInventory: "+seen.size()+" distinct items in three tabs");
    }
}
