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
    final java.util.function.LongSupplier clock;
    NBTTagCompound data;
    OmazonMarket(WorldServer world)throws IOException{
        this(world.getSaveHandler().getWorldDirectory().toPath().resolve("data/odc-economy/omazon.dat"),world::getTotalWorldTime);
    }
    OmazonMarket(Path file,java.util.function.LongSupplier clock)throws IOException{
        this.file=file;this.clock=clock;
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
            child(data,"deliveries").setTag(order.getString("owner"),order);
        }
        data.removeTag("prepared");save();
    }
    void initialize(EconomyStore store)throws IOException{
        reconcile(store);
        NBTTagCompound rows=child(data,"products");long now=clock.getAsLong();
        for(OmazonCatalog.Product p:ODC.omazon.products.values())rows.setTag(p.id,state(p,rows.getCompoundTag(p.id),now));
        save();
    }
    NBTTagCompound live(OmazonCatalog.Product product){
        return state(product,data.getCompoundTag("products").getCompoundTag(product.id),clock.getAsLong());
    }
    static List<ItemStack> stage(List<ItemStack> inventory,int limit,NBTTagList delivery){
        List<ItemStack> slots=new ArrayList<>();
        for(ItemStack item:inventory)slots.add(item.copy());
        for(int i=0;i<delivery.tagCount();i++){
            NBTTagCompound line=delivery.getCompoundTagAt(i);ItemStack stack=new ItemStack(line.getCompoundTag("stack"));
            if(stack.isEmpty())return null;
            stack.setCount(line.getInteger("count"));
            OdnsDeliveryInventory.insert(slots,limit,stack);
            if(!stack.isEmpty())return null;
        }
        return slots;
    }
    interface Buyer {
        default EntityPlayerMP player(){return null;}
        UUID profile();
        List<ItemStack> inventory();
        int limit();
        boolean unlocked(OmazonCatalog.Product product);
        boolean received(String key);
        void receive(String key,List<ItemStack> slots)throws IOException;
    }
    static Buyer buyer(EntityPlayerMP p){
        return new Buyer(){
            public EntityPlayerMP player(){return p;}
            public UUID profile(){return p.getUniqueID();}
            public List<ItemStack> inventory(){return p.inventory.mainInventory;}
            public int limit(){return p.inventory.getInventoryStackLimit();}
            public boolean unlocked(OmazonCatalog.Product product){return product.unlocked(p);}
            private NBTTagCompound receipts(){return child(p.getEntityData(),net.minecraft.entity.player.EntityPlayer.PERSISTED_NBT_TAG);}
            public boolean received(String key){return key.equals(receipts().getString("OmazonDelivery"));}
            public void receive(String key,List<ItemStack> slots)throws IOException{
                List<ItemStack> old=new ArrayList<>(inventory());
                String previous=receipts().getString("OmazonDelivery");
                OdnsDeliveryInventory.applyStaged(inventory(),slots);
                receipts().setString("OmazonDelivery",key);
                try{
                    WorldServer world=p.getServerWorld().getMinecraftServer().getWorld(0);
                    MinecraftServer server=world.getMinecraftServer();
                    boolean host=server.isSinglePlayer()&&p.getName().equals(server.getServerOwner());
                    Path root=world.getSaveHandler().getWorldDirectory().toPath();
                    StarterKit.commitPlayerData(host?root.resolve("level.dat"):root.resolve("playerdata/"+p.getCachedUniqueIdString()+".dat"),
                        p.writeToNBT(new NBTTagCompound()),host);
                }catch(IOException|RuntimeException ex){
                    for(int i=0;i<old.size();i++)inventory().set(i,old.get(i));
                    receipts().setString("OmazonDelivery",previous);throw ex;
                }
                p.inventory.markDirty();OdnsDeliveryInventory.sync(inventory(),p.connection::sendPacket);
            }
        };
    }
    String deliver(Buyer buyer)throws IOException{
        String owner=buyer.profile().toString();
        NBTTagCompound deliveries=data.getCompoundTag("deliveries");
        if(!deliveries.hasKey(owner))return "ready";
        NBTTagCompound order=deliveries.getCompoundTag(owner);String key=order.getString("key");
        if(!order.getBoolean("locker")&&!buyer.received(key)){
            List<ItemStack> slots=stage(buyer.inventory(),buyer.limit(),order.getTagList("delivery",10));
            if(slots==null)return "recovery";
            buyer.receive(key,slots);
        }
        order.removeTag("delivery");
        NBTTagCompound histories=child(data,"history");
        NBTTagList history=histories.getTagList(owner,10);
        history.appendTag(order);while(history.tagCount()>64)history.removeTag(0);
        histories.setTag(owner,history);deliveries.removeTag(owner);save();return "ok";
    }
    static String receiptKey(UUID account,UUID token){return "omazon:"+account+":"+token;}

    String checkout(Buyer buyer,EconomyStore store,EconomyStore.Account bank,UUID token,
                    Map<String,OmazonPackets.Line> cart)throws IOException{
        String account=bank.id.toString(),key=receiptKey(bank.id,token);
        if(cart.isEmpty()||store.receipt(key)!=null)return "stale";
        boolean locker=buyer.player()!=null;
        List<ItemStack> destination=locker?ParcelDelivery.empty():buyer.inventory();
        int limit=locker?64:buyer.limit();
        NBTTagCompound order=new NBTTagCompound(),after=new NBTTagCompound();
        NBTTagList delivery=new NBTTagList(),lines=new NBTTagList();
        long total=0;
        for(Map.Entry<String,OmazonPackets.Line> entry:cart.entrySet()){
            OmazonCatalog.Product product=ODC.omazon.products.get(entry.getKey());
            int quantity=entry.getValue().quantity;
            if(product==null||quantity<1||quantity>OmazonCart.MAX_QUANTITY)return "stale";
            if(!buyer.unlocked(product))return "locked";
            NBTTagCompound row=live(product);
            long price=row.getLong("price");int stock=row.getInteger("stock");
            if(price!=entry.getValue().price||stock!=entry.getValue().stock)return "stale";
            if(stock>=0&&quantity>stock)return "stock";
            total=Math.addExact(total,Math.multiplyExact(price,quantity));
            row.setLong("price",product.rules.adjust(price,quantity,true));
            if(stock>=0)row.setInteger("stock",stock-quantity);
            after.setTag(product.id,row);
            NBTTagCompound line=new NBTTagCompound();line.setString("id",product.id);
            String label=OmazonCatalog.str(product.json,"name",product.stacks.get(0).getDisplayName());
            line.setString("name",label.substring(0,Math.min(96,label.length())));
            line.setInteger("quantity",quantity);line.setLong("price",price);lines.appendTag(line);
            for(int i=0;i<product.stacks.size();i++){
                NBTTagCompound part=new NBTTagCompound();
                long count=(long)quantity*product.counts.get(i);
                if(count>(long)destination.size()*limit)return locker?"locker_full":"space";
                part.setInteger("count",(int)count);part.setTag("stack",product.stacks.get(i).writeToNBT(new NBTTagCompound()));
                delivery.appendTag(part);
            }
        }
        if(total>bank.nc)return "funds";
        List<ItemStack> goods=stage(destination,limit,delivery);
        if(goods==null)return locker?"locker_full":"space";
        if(locker){
            String error=ParcelDelivery.reserve(buyer.player(),store,key,goods);
            if(error!=null)return error;
            order.setBoolean("locker",true);
        }else order.setTag("delivery",delivery);
        long tick=clock.getAsLong();
        order.setString("key",key);order.setString("bank",account);order.setString("owner",buyer.profile().toString());order.setString("number",token.toString());order.setLong("tick",tick);
        order.setTag("lines",lines);order.setTag("after",after);order.setLong("total",total);
        data.setTag("prepared",order);save();
        EconomyStore.Receipt result=store.postSystem(EconomyStore.Operation.debit(key,EconomyStore.Kind.MARKET_PURCHASE,
            EconomyStore.Currency.NCOIN,total,bank.id,"OMazon "+token,tick,null));
        reconcile(store);return result.ok()?deliver(buyer):"funds";
    }
}
