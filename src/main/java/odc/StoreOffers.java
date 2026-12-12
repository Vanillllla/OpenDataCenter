package odc;

import java.util.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Public catalogue data for recipe viewers. Prices, stock and purchase state stay in the stores. */
final class StoreOffers {
    enum Shop {
        ODNS("ODNS"), OMAZON("OMazon"), ODIGIKEY("ODigiKey");
        final String title;
        Shop(String title){this.title=title;}
    }

    static final class Offer {
        final Shop shop;
        final ItemStack stack;
        final boolean bundle;

        Offer(Shop shop,ItemStack stack,boolean bundle){
            this.shop=shop;
            this.stack=stack.copy();
            this.stack.setCount(1);
            this.bundle=bundle;
        }

        NBTTagCompound write(){
            NBTTagCompound tag=new NBTTagCompound();
            tag.setTag("Item",stack.writeToNBT(new NBTTagCompound()));
            tag.setBoolean("OMazon",shop==Shop.OMAZON);
            if(shop==Shop.ODIGIKEY)tag.setBoolean("ODigiKey",true);
            tag.setBoolean("Bundle",bundle);
            return tag;
        }

        static Offer read(NBTTagCompound tag){
            ItemStack stack=new ItemStack(tag.getCompoundTag("Item"));
            Shop shop=tag.getBoolean("ODigiKey")?Shop.ODIGIKEY:tag.getBoolean("OMazon")?Shop.OMAZON:Shop.ODNS;
            return stack.isEmpty()?null:new Offer(shop,stack,tag.getBoolean("Bundle"));
        }

        boolean matchesTag(ItemStack focus){
            if(!focus.hasTagCompound())return true;
            if(shop==Shop.ODNS&&stack.hasTagCompound()&&Hardware.units(stack)>0){
                NBTTagCompound item=focus.getTagCompound().copy();
                // Each delivered server gets a unique ID, unrelated to its configuration.
                item.removeTag("ServerIdMost");
                item.removeTag("ServerIdLeast");
                return item.equals(stack.getTagCompound());
            }
            return ItemStack.areItemStackTagsEqual(focus,stack);
        }
    }

    final List<Offer> all;
    private final Map<Item,Map<Integer,List<Offer>>> byItem=new IdentityHashMap<>();

    StoreOffers(List<Offer> offers){
        all=Collections.unmodifiableList(new ArrayList<>(offers));
        for(Offer offer:all){
            byItem.computeIfAbsent(offer.stack.getItem(),item->new HashMap<>())
                .computeIfAbsent(offer.stack.getMetadata(),meta->new ArrayList<>()).add(offer);
        }
    }

    List<Offer> sources(ItemStack focus){
        if(focus.isEmpty())return Collections.emptyList();
        Map<Integer,List<Offer>> variants=byItem.get(focus.getItem());
        if(variants==null)return Collections.emptyList();
        List<Offer> offers=variants.getOrDefault(focus.getMetadata(),Collections.emptyList());
        if(!focus.hasTagCompound())return offers;
        List<Offer> matching=new ArrayList<>();
        for(Offer offer:offers)if(offer.matchesTag(focus))matching.add(offer);
        return matching;
    }

    static void collectOMazon(OmazonCatalog catalog,List<Offer> offers){
        for(OmazonCatalog.Product product:catalog.products.values()){
            boolean bundle=product.json.has("items");
            for(ItemStack item:product.stacks)offers.add(new Offer(Shop.OMAZON,item,bundle));
        }
    }
}
