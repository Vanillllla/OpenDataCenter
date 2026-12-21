package odc;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import odc.ComponentCatalog.Product;
import odc.ComponentPackets.Line;
import odc.EconomyStore.Stock;

/** Server-thread checkout. A quote never holds a reservation on inventory or world stock. */
final class ComponentMarket {
    static final String PENDING="ODigiKeyPending";
    private final ComponentCatalog catalog;
    private final EconomyStore store;
    private final long now;
    private final BigDecimal multiplier;

    ComponentMarket(ComponentCatalog catalog,EconomyStore store,long tick){
        this.catalog=catalog;this.store=store;now=tick;
        multiplier=OdnsMarket.worldMultiplier(store);
    }
    NBTTagCompound quote(Product p){
        NBTTagCompound row=new NBTTagCompound();
        row.setLong("price",catalog.price(p,multiplier));
        row.setLong("sell",catalog.payout(p));
        row.setInteger("stock",p.live(store.stock(p.id),now).units);
        return row;
    }

    interface Checkpoint {void save()throws IOException;}
    static final class Inventory {
        final List<ItemStack> slots;
        final int limit;
        final NBTTagCompound data;
        final Checkpoint checkpoint;
        private EntityPlayerMP player;
        Inventory(EntityPlayerMP player){
            this(player.inventory.mainInventory,player.inventory.getInventoryStackLimit(),
                 player.getEntityData(),()->StarterKit.savePlayer(player));
            this.player=player;
        }
        Inventory(List<ItemStack> slots,int limit,NBTTagCompound data,Checkpoint checkpoint){
            this.slots=slots;this.limit=limit;this.data=data;this.checkpoint=checkpoint;
        }

        /** Write the old inventory and the exact slot changes to the same player snapshot
         * before posting money. The next vanilla save contains the new slots and no intent.
         * A restart between those saves resolves the intent from the durable receipt. */
        void prepare(String key,List<ItemStack> staged)throws IOException{
            NBTTagCompound intent=new NBTTagCompound();
            NBTTagList changes=new NBTTagList();
            for(int i=0;i<slots.size();i++)if(!ItemStack.areItemStacksEqual(slots.get(i),staged.get(i))){
                NBTTagCompound row=new NBTTagCompound();
                row.setInteger("slot",i);
                ItemStack after=staged.get(i);
                if(!after.isEmpty())row.setTag("item",after.writeToNBT(new NBTTagCompound()));
                changes.appendTag(row);
            }
            if(changes.isEmpty())throw new IllegalStateException("Empty inventory change");
            intent.setString("key",key);intent.setTag("changes",changes);
            data.setTag(PENDING,intent);
            try{checkpoint.save();}
            catch(IOException|RuntimeException ex){data.removeTag(PENDING);throw ex;}
        }

        boolean recover(EconomyStore store){
            if(!data.hasKey(PENDING,10))return false;
            NBTTagCompound intent=data.getCompoundTag(PENDING);
            EconomyStore.Receipt receipt=store.receipt(intent.getString("key"));
            if(receipt!=null&&receipt.ok()){
                List<ItemStack> staged=new ArrayList<>(slots);
                NBTTagList changes=intent.getTagList("changes",10);
                for(int i=0;i<changes.tagCount();i++){
                    NBTTagCompound row=changes.getCompoundTagAt(i);
                    staged.set(row.getInteger("slot"),row.hasKey("item",10)?
                        new ItemStack(row.getCompoundTag("item")):ItemStack.EMPTY);
                }
                OdnsDeliveryInventory.applyStaged(slots,staged);
            }
            data.removeTag(PENDING);
            return receipt!=null&&receipt.ok();
        }
    }

    String trade(Inventory inventory,EconomyStore.Account bank,UUID nonce,boolean selling,
                 Map<String,Line> lines)throws IOException{
        if(inventory.data.hasKey(PENDING))return "recovery";
        if(nonce==null)return "stale";
        String key="odigikey:"+bank.id+":"+nonce;
        if(store.receipt(key)!=null)return "stale";
        if(lines.isEmpty()||lines.size()>ComponentPackets.MAX_LINES)return "invalid";
        boolean locker=!selling&&inventory.player!=null;
        List<ItemStack> staged=locker?ParcelDelivery.empty():new ArrayList<>();
        if(!locker)for(ItemStack item:inventory.slots)staged.add(item.copy());
        Map<String,Stock> changes=new LinkedHashMap<>();
        long total=0;
        for(Map.Entry<String,Line> entry:lines.entrySet()){
            Line line=entry.getValue();
            Product product=ComponentCatalog.PRODUCTS.get(line.id);
            int quantity=line.quantity;
            if(product==null||quantity<1||quantity>OdnsRules.MAX_QUANTITY)return "invalid";
            Stock row=changes.get(product.id);
            if(row==null)row=product.live(store.stock(product.id),now);
            long price=selling?catalog.payout(product):catalog.price(product,multiplier);
            if(price<=0)return "invalid";
            if(line.price!=price)return "stale";
            if(selling){
                int slot;
                try{slot=Integer.parseInt(entry.getKey());}catch(NumberFormatException ex){return "invalid";}
                if(slot<0||slot>=staged.size()||!Integer.toString(slot).equals(entry.getKey()))return "invalid";
                ItemStack actual=staged.get(slot);
                if(product.spare==null||Hardware.variant(actual)!=product.spare||actual.getCount()<quantity)return "stale";
                if(RepairState.damage(actual)!=0)return "damaged";
                if(!ComponentCatalog.sellable(actual))return "invalid";
                actual.shrink(quantity);
                if(actual.isEmpty())staged.set(slot,ItemStack.EMPTY);
                changes.put(product.id,new Stock(Math.min(product.max,row.units+quantity),row.at));
            }else{
                if(!entry.getKey().equals(product.id))return "invalid";
                if(row.units<quantity)return "stock";
                ItemStack delivery=product.stack();delivery.setCount(quantity);
                OdnsDeliveryInventory.insert(staged,locker?64:inventory.limit,delivery);
                if(!delivery.isEmpty())return locker?"locker_full":"space";
                changes.put(product.id,new Stock(row.units-quantity,row.at));
            }
            try{total=Math.addExact(total,OdnsRules.total(price,quantity));}
            catch(ArithmeticException ex){return "invalid";}
        }
        if(!selling&&total>bank.nc)return "funds";
        EconomyStore.Operation operation=selling?
            EconomyStore.Operation.credit(key,EconomyStore.Kind.MARKET_SALE,EconomyStore.Currency.NCOIN,total,bank.id,"ODigiKey "+nonce,now,null):
            EconomyStore.Operation.debit(key,EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,total,bank.id,"ODigiKey "+nonce,now,null);
        if(locker){
            String error=ParcelDelivery.reserve(inventory.player,store,key,staged);
            if(error!=null)return error;
        }else inventory.prepare(key,staged);
        EconomyStore.Receipt receipt=store.postMarket(operation,changes);
        if(!locker&&receipt.ok())OdnsDeliveryInventory.applyStaged(inventory.slots,staged);
        inventory.data.removeTag(PENDING);
        return receipt.ok()?"ok":receipt.status==EconomyStore.Status.INSUFFICIENT?"funds":"error";
    }
}
