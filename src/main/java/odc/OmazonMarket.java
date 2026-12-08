package odc;

import java.io.*;
import java.math.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

/** All entry points run on the server thread. One prepared debit at a time per world. */
final class OmazonMarket {
    final Path file;
    final WorldServer world;
    NBTTagCompound data;
    OmazonMarket(WorldServer world)throws IOException{
        this.world=world;
        file=world.getSaveHandler().getWorldDirectory().toPath().resolve("data/odc-economy/omazon.dat");
        reload();
    }
    void reload()throws IOException{
        if(Files.notExists(file)){data=new NBTTagCompound();return;}
        try(InputStream in=Files.newInputStream(file)){data=CompressedStreamTools.readCompressed(in);}
    }
    void save()throws IOException{
        try{StarterKit.commitPlayerData(file,data,false);}
        catch(IOException|RuntimeException ex){reload();throw ex;}
    }
    static NBTTagCompound child(NBTTagCompound parent,String key){
        if(!parent.hasKey(key,10))parent.setTag(key,new NBTTagCompound());
        return parent.getCompoundTag(key);
    }
    static NBTTagCompound state(OmazonCatalog.Product product,NBTTagCompound saved,long now){
        NBTTagCompound row=saved.copy();
        OmazonRules r=product.rules;
        long base=row.getLong("base"),price=product.base;
        if(r.priceTicks>0&&base>0&&row.getLong("pricePeriod")>0){
            BigDecimal scaled=BigDecimal.valueOf(row.getLong("price")).multiply(BigDecimal.valueOf(product.base))
                .divide(BigDecimal.valueOf(base),MathContext.DECIMAL128);
            price=OmazonRules.money(scaled.max(BigDecimal.valueOf(r.low)).min(BigDecimal.valueOf(r.high)));
        }
        long pt=anchor(row,"price",r.priceTicks,now),st=anchor(row,"stock",r.stockTicks,now);
        int stock=r.initial;
        if(r.stockTicks>0&&row.getLong("stockPeriod")>0)stock=Math.min(r.max,row.getInteger("stock"));
        if(r.priceTicks>0)price=r.adjust(price,(now-pt)/r.priceTicks,false);
        if(r.stockTicks>0)stock=r.replenish(stock,(now-st)/r.stockTicks);
        row.setLong("base",product.base);row.setLong("price",price);row.setInteger("stock",stock);
        clock(row,"price",r.priceTicks,pt,now);clock(row,"stock",r.stockTicks,st,now);
        return row;
    }
    private static long anchor(NBTTagCompound row,String key,long period,long now){
        return row.getLong(key+"Period")==period?Math.min(now,Math.max(0,row.getLong(key+"At"))):now;
    }
    private static void clock(NBTTagCompound row,String key,long period,long from,long now){
        row.setLong(key+"Period",period);row.setLong(key+"At",period==0?now:now-(now-from)%period);
    }
    void reconcile(EconomyStore store)throws IOException{
        if(!data.hasKey("prepared",10))return;
        NBTTagCompound order=data.getCompoundTag("prepared");
        EconomyStore.Receipt receipt=store.receipt(order.getString("key"));
        if(receipt!=null&&receipt.ok()){
            NBTTagCompound after=order.getCompoundTag("after"),rows=child(data,"products");
            for(String id:after.getKeySet())rows.setTag(id,after.getTag(id));
            order.removeTag("after");
            child(data,"deliveries").setTag(order.getString("bank"),order);
        }
        data.removeTag("prepared");save();
    }
    void initialize(EconomyStore store)throws IOException{
        reconcile(store);
        NBTTagCompound rows=child(data,"products");long now=world.getTotalWorldTime();
        for(OmazonCatalog.Product p:ODC.omazon.products.values())rows.setTag(p.id,state(p,rows.getCompoundTag(p.id),now));
        save();
    }
    NBTTagCompound live(OmazonCatalog.Product product){
        return state(product,data.getCompoundTag("products").getCompoundTag(product.id),world.getTotalWorldTime());
    }
    static List<ItemStack> stage(EntityPlayerMP p,NBTTagList delivery){
        List<ItemStack> slots=new ArrayList<>();
        for(ItemStack item:p.inventory.mainInventory)slots.add(item.copy());
        for(int i=0;i<delivery.tagCount();i++){
            NBTTagCompound line=delivery.getCompoundTagAt(i);ItemStack stack=new ItemStack(line.getCompoundTag("stack"));
            if(stack.isEmpty())return null;
            stack.setCount(line.getInteger("count"));
            OdnsDeliveryInventory.insert(slots,p.inventory.getInventoryStackLimit(),stack);
            if(!stack.isEmpty())return null;
        }
        return slots;
    }
    String deliver(EntityPlayerMP p,String bank)throws IOException{
        NBTTagCompound deliveries=data.getCompoundTag("deliveries");
        if(!deliveries.hasKey(bank))return "ready";
        NBTTagCompound order=deliveries.getCompoundTag(bank);String key=order.getString("key");
        if(!key.equals(p.getEntityData().getString("OmazonDelivery"))){
            List<ItemStack> slots=stage(p,order.getTagList("delivery",10));if(slots==null)return "recovery";
            List<ItemStack> old=new ArrayList<>(p.inventory.mainInventory);
            String previous=p.getEntityData().getString("OmazonDelivery");
            OdnsDeliveryInventory.applyStaged(p.inventory.mainInventory,slots);
            p.getEntityData().setString("OmazonDelivery",key);
            try{
                MinecraftServer server=world.getMinecraftServer();
                boolean host=server.isSinglePlayer()&&p.getName().equals(server.getServerOwner());
                Path root=world.getSaveHandler().getWorldDirectory().toPath();
                StarterKit.commitPlayerData(host?root.resolve("level.dat"):root.resolve("playerdata/"+p.getCachedUniqueIdString()+".dat"),
                    p.writeToNBT(new NBTTagCompound()),host);
            }catch(IOException|RuntimeException ex){
                for(int i=0;i<old.size();i++)p.inventory.mainInventory.set(i,old.get(i));
                p.getEntityData().setString("OmazonDelivery",previous);throw ex;
            }
        }
        p.inventory.markDirty();OdnsDeliveryInventory.sync(p.inventory.mainInventory,p.connection::sendPacket);
        order.removeTag("delivery");
        NBTTagCompound histories=child(data,"history");
        NBTTagList history=histories.getTagList(bank,10);
        history.appendTag(order);while(history.tagCount()>64)history.removeTag(0);
        histories.setTag(bank,history);deliveries.removeTag(bank);save();return "ok";
    }
    String checkout(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,UUID token,
                    Map<String,OmazonPackets.Line> cart)throws IOException{
        String account=bank.id.toString(),key="omazon:"+account+":"+token;
        if(cart.isEmpty()||store.receipt(key)!=null)return "stale";
        NBTTagCompound order=new NBTTagCompound(),after=new NBTTagCompound();
        NBTTagList delivery=new NBTTagList(),lines=new NBTTagList();
        long total=0;
        for(Map.Entry<String,OmazonPackets.Line> entry:cart.entrySet()){
            OmazonCatalog.Product product=ODC.omazon.products.get(entry.getKey());
            int quantity=entry.getValue().quantity;
            if(product==null||quantity<1||quantity>65536)return "stale";
            if(!product.unlocked(p))return "locked";
            NBTTagCompound row=live(product);
            long price=row.getLong("price");int stock=row.getInteger("stock");
            if(price!=entry.getValue().price||stock!=entry.getValue().stock)return "stale";
            if(stock>=0&&quantity>stock)return "stock";
            total=Math.addExact(total,Math.multiplyExact(price,quantity));
            row.setLong("price",product.rules.adjust(price,quantity,true));
            if(stock>=0)row.setInteger("stock",stock-quantity);
            after.setTag(product.id,row);
            NBTTagCompound line=new NBTTagCompound();line.setString("id",product.id);
            line.setString("name",OmazonCatalog.str(product.json,"name",product.stacks.get(0).getDisplayName()));
            line.setInteger("quantity",quantity);line.setLong("price",price);lines.appendTag(line);
            for(int i=0;i<product.stacks.size();i++){
                NBTTagCompound part=new NBTTagCompound();
                long count=(long)quantity*product.counts.get(i);
                if(count>36L*p.inventory.getInventoryStackLimit())return "space";
                part.setInteger("count",(int)count);part.setTag("stack",product.stacks.get(i).writeToNBT(new NBTTagCompound()));
                delivery.appendTag(part);
            }
        }
        if(total>bank.nc)return "funds";
        if(stage(p,delivery)==null)return "space";
        long tick=world.getTotalWorldTime();
        order.setString("key",key);order.setString("bank",account);order.setString("number",token.toString());order.setLong("tick",tick);
        order.setTag("lines",lines);order.setTag("delivery",delivery);order.setTag("after",after);order.setLong("total",total);
        data.setTag("prepared",order);save();
        EconomyStore.Receipt result=store.postSystem(EconomyStore.Operation.debit(key,EconomyStore.Kind.MARKET_PURCHASE,
            EconomyStore.Currency.NCOIN,total,bank.id,"OMazon "+token,tick,null));
        reconcile(store);return result.ok()?deliver(p,account):"funds";
    }
}
