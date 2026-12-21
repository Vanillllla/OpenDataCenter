package odc;

import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import static odc.OdnsRules.*;

final class OdnsMarket {
    private static BigDecimal cachedMultiplier;
    private static String cachedPromotionKey="";
    private static Map<String,Product> pricedCatalogue,catalogue;
    private OdnsMarket(){}
    static void reset(){catalogue=null;pricedCatalogue=null;cachedMultiplier=null;cachedPromotionKey="";}
    static BigDecimal worldMultiplier(EconomyStore store){
        BalanceEconomy balance=BalanceEconomy.current();
        return balance.priceMultiplier(store.totalScore());
    }
    private static Map<String,String> stats(Object... pairs){
        Map<String,String> m=new LinkedHashMap<>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],String.valueOf(pairs[i+1]));return m;
    }
    private static void put(Map<String,Product> map,Item item,String group,String category,String name,Map<String,String> specs,String perf){
        String id=item.getRegistryName().toString();
        if(!id.startsWith("odc:")||item==net.minecraft.init.Items.AIR)throw new IllegalStateException("Invalid ODNS registered item");
        Long p=BalanceEconomy.current().prices.get(id);
        if(p==null)throw new IllegalStateException("Missing ODNS price for "+id);
        Product product=new Product(id,group,category,name,p,0,1,specs,perf);
        if(map.put(id,product)!=null)throw new IllegalStateException("Duplicate product "+id);
    }
    private static String perf(Part p){
        switch(p.kind){case CPU:return "cores";case GPU:return "gb";case RAM:return "gb";case HDD:case SSD:case NVME:case PCIE:return "speed";case NIC:return "mbps";case PSU:return "watts";case CPU_COOLER:case GPU_COOLER:return "coolingWatts";case FAN:return "conductance";default:return "tier";}
    }
    private static Map<String,String> partStats(Part p){
        Map<String,String> m=stats("tier",p.tier);
        switch(p.kind){
            case BOARD:m.putAll(stats("socket",p.socket,"ddr",p.memoryType,"pci",p.pci,"sockets",p.sockets,"ramSlots",p.ramSlots,"pciSlots",p.pciSlots,"m2Slots",p.m2Slots,"sataSlots",p.sataSlots,"onboard",p.onboardNicMbps()));break;
            case CPU:m.putAll(stats("socket",p.socket,"ddr",p.memoryType,"cores",p.cores,"mhz",p.mhz));break;
            case RAM:m.putAll(stats("ddr",p.memoryType,"gb",p.gb,"mhz",p.mhz));break;
            case GPU:m.putAll(stats("chips",p.chips,"gb",p.gb,"mhz",p.mhz,"pci",p.pci,"width",p.width));break;
            case NIC:m.putAll(stats("mbps",p.mbps,"pci",p.pci));break;
            case PSU:m.putAll(stats("efficiency",p.efficiency));break;
            case FAN:m.putAll(stats("conductance",p.conductance));break;
            case CPU_COOLER:case GPU_COOLER:m.putAll(stats("cooling",p.cooling.name(),"coolingWatts",p.coolingWatts,"resistance",p.resistance));break;
            default:m.putAll(stats("interface",p.storageInterfaceName,"gb",p.gb,"speed",p.speed));break;
        }
        m.put("watts",Integer.toString(p.watts));
        if(p.electronic())m.putAll(stats("criticalC",p.criticalC,"heatCapacity",p.heatCapacity));
        return m;
    }
    private static Map<String,Product> baseCatalogue()throws IOException{
        if(catalogue!=null)return catalogue;
        Map<String,Product> map=new TreeMap<>();
        for(Part p:Part.models())if(p.index>0){
            put(map,Hardware.component(p.index),"parts",p.kind.name(),p.name,partStats(p),perf(p));
        }
        for(Map.Entry<ChassisSpec,Item> e:Hardware.CHASSIS.entrySet()){
            ChassisSpec p=e.getKey();put(map,e.getValue(),"server","chassis",p.id,
                stats("units",p.units,"pciSlots",p.pcieSlots(),"psuSlots",p.psuSlots(),"fanSlots",p.fanSlots(),"sockets",p.maxSockets(),"liquid",p.liquid()),"units");
        }
        for(int i=1;i<=SwitchLimits.count();i++){
            SwitchLimits.Model p=SwitchLimits.model(i);put(map,Hardware.SWITCHES[i],"network","switch",p.id,stats("ports",p.ports,"mbps",p.total,"watts",p.power),"mbps");
        }
        for(Block b:Hardware.BLOCKS){
            if(b==Hardware.TEST_RACK||b==Hardware.BATTERY||b==Hardware.LAPTOP_BLOCK||b==Hardware.LOCKER)continue;
            String id=b.getRegistryName().getPath();Item item=Item.getItemFromBlock(b);
            NetworkEquipment net=NetworkEquipment.byId(id);
            if(b==Hardware.REPAIR){put(map,item,"other","repair",id,stats(),"");continue;}
            if(net!=null){put(map,item,"network",net.terminal()?"terminal":"radio",id,stats("mbps",net.mbps(),"watts",net.watts()),"mbps");continue;}
            if(id.startsWith("transformer_t")){
                int tier=Integer.parseInt(id.substring(id.length()-1));put(map,item,"power","transformer",id,stats("tier",tier,"watts",ODC.transformerWatts(tier)),"watts");continue;
            }
            if(id.startsWith("liquid_chiller_t")){
                int tier=Integer.parseInt(id.substring(id.length()-1));put(map,item,"cooling","chiller",id,stats("tier",tier,"coolingWatts",LiquidCore.rated(tier),"watts",LiquidCore.electric(tier)),"coolingWatts");continue;
            }
            String group=b==Hardware.POWER_CABLE||b==Hardware.RELAY?"power":b==Hardware.DATA_CABLE||b==Hardware.FIBER_CABLE?"network":b==Hardware.LIQUID_PIPE?"cooling":b==Hardware.RACK||b==Hardware.RACK_GLASS||b==Hardware.COMPUTER||b==Hardware.WORKBENCH?"server":"other";
            String cat=b==Hardware.RACK||b==Hardware.RACK_GLASS?"rack":b==Hardware.COMPUTER?"control":b==Hardware.WORKBENCH?"assembly":b==Hardware.LIQUID_PIPE?"pipe":group.equals("power")?"power_cable":group.equals("network")?"network_cable":"decor";
            put(map,item,group,cat,id,b==Hardware.COMPUTER?stats("watts",NetworkEquipment.dataosWatts()):stats(),"");
        }
        for(Item item:new Item[]{Hardware.CHIP,Hardware.PATCH,Hardware.PATCH2,Hardware.PATCH3,Hardware.MANIFOLD,Hardware.LAPTOP,Hardware.CRYPTO_KEY,Hardware.POOL_CONFIGURATOR}){
            boolean patch=item==Hardware.PATCH||item==Hardware.PATCH2||item==Hardware.PATCH3;
            put(map,item,patch?"network":item==Hardware.MANIFOLD?"cooling":"other",patch?"patch":item==Hardware.MANIFOLD?"pipe":"misc",item.getRegistryName().getPath(),
                patch?stats("mbps",LogicalLinks.speed(item==Hardware.PATCH?1:item==Hardware.PATCH2?2:3)):stats(),patch?"mbps":"");
        }
        Set<String> priced=new HashSet<>(map.keySet());
        for(String id:ComponentCatalog.PRODUCTS.keySet())
            if(!priced.add("odc:"+id))throw new IllegalStateException("Duplicate store product "+id);
        if(!BalanceEconomy.current().prices.keySet().equals(priced))throw new IllegalStateException("Shop prices do not match registered products");
        for(BalanceEconomy.ServerOffer offer:BalanceEconomy.current().serverOffers.values())if(offer.enabled){
            if(!offer.ready()){System.err.println("[ODC] ODNS disabled incompatible server offer: "+offer.id);continue;}
            int[] p=offer.parts();
            Map<String,String> specs=stats("units",offer.chassis().units,"cores",ServerSpec.cpuCores(p),"ramGB",ServerSpec.ramGB(p),
                "gpuCount",ServerSpec.gpuTotal(p),"storageGB",ServerSpec.diskGB(p),"mbps",ServerSpec.nic(p),"watts",ServerSpec.drawWatts(p),
                "chassisItem",offer.chassis);
            String[] components=offer.components();for(int i=0;i<components.length;i++)if(!"none".equals(components[i]))specs.put("slot"+i,components[i]);
            map.put(offer.id,new Product(offer.id,"prebuilt","prebuilt",offer.name,offer.price,0,1,specs,"cores"));
        }
        catalogue=Collections.unmodifiableMap(map);return catalogue;
    }
    static void collectStoreOffers(List<StoreOffers.Offer> offers)throws IOException{
        for(Product product:baseCatalogue().values()){
            ItemStack item;
            if(product.prebuilt()){
                BalanceEconomy.ServerOffer offer=BalanceEconomy.current().serverOffers.get(product.id);
                item=orderStack(new OdnsJournal.Line(offer.chassis,0,1,offer.components(),false));
            }else item=stack(product.itemId(),product.metadata,1);
            offers.add(new StoreOffers.Offer(StoreOffers.Shop.ODNS,item,false));
        }
    }

    static Promotions promotions(net.minecraft.world.World world)throws IOException{return OdnsPromotions.get(world,baseCatalogue());}
    static Map<String,Product> catalogue(EconomyStore store,net.minecraft.world.World world)throws IOException{
        BigDecimal effective=worldMultiplier(store);Promotions promo=promotions(world);
        String key=promo.priceKey();
        if(pricedCatalogue!=null&&effective.compareTo(cachedMultiplier)==0&&key.equals(cachedPromotionKey))return pricedCatalogue;
        Map<String,Product> map=new TreeMap<>();
        for(Product p:baseCatalogue().values()){
            int category=promo.categoryDiscount(p),item=promo.itemDiscount(p);
            long regular=inflatedPrice(p.price,effective),price=discountedPrice(p.price,effective,category,item);
            map.put(p.id,new Product(p.id,p.group,p.category,p.name,price,regular,category,item,p.metadata,p.pack,p.specs,p.performance));
        }
        cachedMultiplier=effective;cachedPromotionKey=key;pricedCatalogue=Collections.unmodifiableMap(map);return pricedCatalogue;
    }
    static NBTTagList wireCatalogue(EconomyStore store,net.minecraft.world.World world)throws IOException{
        NBTTagList rows=new NBTTagList();
        for(Product p:catalogue(store,world).values()){
            NBTTagCompound row=new NBTTagCompound();row.setString("Id",p.id);row.setString("Name",p.name);row.setString("Group",p.group);row.setString("Category",p.category);row.setLong("Price",p.price);row.setLong("RegularPrice",p.regularPrice);row.setInteger("CategoryDiscount",p.categoryDiscount);row.setInteger("ItemDiscount",p.itemDiscount);row.setInteger("Meta",p.metadata);row.setInteger("Pack",p.pack);row.setString("Performance",p.performance);
            NBTTagList fields=new NBTTagList();for(Map.Entry<String,String> e:p.specs.entrySet()){NBTTagCompound f=new NBTTagCompound();f.setString("Key",e.getKey());f.setString("Value",e.getValue());fields.appendTag(f);}row.setTag("Specs",fields);rows.appendTag(row);
        }return rows;
    }
    static Product decode(NBTTagCompound row){
        Map<String,String> fields=new LinkedHashMap<>();NBTTagList list=row.getTagList("Specs",10);
        for(int i=0;i<list.tagCount();i++){NBTTagCompound f=list.getCompoundTagAt(i);fields.put(f.getString("Key"),f.getString("Value"));}
        return new Product(row.getString("Id"),row.getString("Group"),row.getString("Category"),row.getString("Name"),row.getLong("Price"),row.hasKey("RegularPrice")?row.getLong("RegularPrice"):row.getLong("Price"),row.getInteger("CategoryDiscount"),row.getInteger("ItemDiscount"),row.getInteger("Meta"),row.getInteger("Pack"),fields,row.getString("Performance"));
    }
    static ItemStack stack(String id,int meta,int count){
        Item item=Item.REGISTRY.getObject(new ResourceLocation(id));
        if(item==null||item==net.minecraft.init.Items.AIR||!id.equals(item.getRegistryName().toString()))throw new IllegalArgumentException("Unavailable item");
        return new ItemStack(item,count,meta);
    }
    private static OdnsJournal journal(EntityPlayerMP p)throws IOException{
        return new OdnsJournal(p.getServerWorld().getMinecraftServer().getWorld(0).getSaveHandler().getWorldDirectory().toPath().resolve("data").resolve("odc-economy").resolve("odns-orders"));
    }
    static String recover(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank)throws IOException{
        OdnsJournal j=journal(p);OdnsJournal.Order o=j.pending(bank.id);if(o==null)return "READY";
        if(o.stage==OdnsJournal.Stage.DONE||o.stage==OdnsJournal.Stage.REJECTED){j.finish(o);return "READY";}
        if(o.starter())return deliverStarter(p,j,o);
        if(o.stage==OdnsJournal.Stage.DELIVERING)return "RECOVERY";
        EconomyStore.Receipt receipt=store.receipt(o.key());
        if(receipt==null||!receipt.ok()){j.transition(o,OdnsJournal.Stage.REJECTED);return "READY";}
        return deliver(p,j,o);
    }
    static String checkout(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,UUID nonce,List<CartLine> cart,long[] quotes,long quoted)throws IOException{
        if(OdnsJournal.STARTER_NONCE.equals(nonce))return "STALE";
        Map<String,Product> catalogue=catalogue(store,p.world);
        long total;List<OdnsJournal.Line> lines=new ArrayList<>();
        try{
            total=cartTotal(cart,catalogue,BalanceEconomy.current().assemblyFee);
            if(quotes.length!=cart.size())return "INVALID";
            if(total!=quoted)return "PRICE_CHANGED";
            for(int i=0;i<cart.size();i++){
                CartLine line=cart.get(i);
                if(line.price(catalogue,BalanceEconomy.current().assemblyFee)!=quotes[i])return "PRICE_CHANGED";
                if(line.configured()){
                    lines.add(new OdnsJournal.Line(line.id,0,line.quantity,line.components(),!line.assembled));
                }else{
                    Product product=catalogue.get(line.id);
                    String[] components=new String[0];
                    if(product.prebuilt()){
                        BalanceEconomy.ServerOffer offer=BalanceEconomy.current().serverOffers.get(line.id);
                        if(offer==null||!offer.enabled||!offer.ready())return "INVALID_CONFIGURATION";
                        components=offer.components();
                    }
                    lines.add(new OdnsJournal.Line(product.itemId(),product.metadata,Math.multiplyExact(line.quantity,product.pack),components,false));
                }
            }
        }catch(IllegalArgumentException|ArithmeticException e){return "CART_INVALID";}
        if(store.receipt("odns:"+bank.id+":"+nonce)!=null)return "STALE";
        if(bank.nc<total)return "INSUFFICIENT";
        OdnsJournal journal=journal(p);if(journal.pending(bank.id)!=null)return "RECOVERY";
        OdnsJournal.Order o=new OdnsJournal.Order(bank.id,nonce,total,OdnsJournal.Stage.PREPARED,lines);
        return purchase(p,store,bank,o);
    }
    static boolean starterClaimed(EntityPlayerMP p,UUID bank)throws IOException{
        return journal(p).starterClaimed(bank);
    }
    static String claimStarter(EntityPlayerMP p,UUID bank)throws IOException{
        OdnsJournal journal=journal(p);
        if(journal.starterClaimed(bank))return "STARTER_CLAIMED";
        OdnsJournal.Order order=journal.pending(bank);
        if(order!=null&&!order.starter())return "RECOVERY";
        if(order==null){
            order=new OdnsJournal.Order(bank,OdnsJournal.STARTER_NONCE,0,OdnsJournal.Stage.PREPARED,StarterKit.contents());
            delivery(order);
            journal.prepare(order);
        }
        return deliverStarter(p,journal,order);
    }
    private static String deliverStarter(EntityPlayerMP p,OdnsJournal journal,OdnsJournal.Order order)throws IOException{
        if(order.stage==OdnsJournal.Stage.DONE){journal.finish(order);return "STARTER_CLAIMED";}
        List<ItemStack> original=new ArrayList<>(p.inventory.mainInventory);
        if(!StarterKit.delivered(p)){
            List<ItemStack> staged=new ArrayList<>();
            for(ItemStack item:original)staged.add(item.copy());
            for(Delivery line:delivery(order)){
                ItemStack remaining=line.stack.copy();
                remaining.setCount(line.count);
                OdnsDeliveryInventory.insert(staged,p.inventory.getInventoryStackLimit(),remaining);
                if(!remaining.isEmpty())return "STARTER_SPACE";
            }
            if(order.stage==OdnsJournal.Stage.PREPARED)journal.transition(order,OdnsJournal.Stage.DELIVERING);
            OdnsDeliveryInventory.applyStaged(p.inventory.mainInventory,staged);
            try{StarterKit.saveDelivery(p);}
            catch(IOException|RuntimeException ex){
                for(int i=0;i<original.size();i++)p.inventory.mainInventory.set(i,original.get(i));
                throw ex;
            }
            p.inventory.markDirty();
            p.inventoryContainer.detectAndSendChanges();
            OdnsDeliveryInventory.sync(p.inventory.mainInventory,packet->p.connection.sendPacket(packet));
        }
        journal.transition(order.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);
        return "STARTER_OK";
    }
    private static String purchase(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,OdnsJournal.Order o)throws IOException{
        List<ItemStack> goods=ParcelDelivery.empty();
        for(Delivery line:delivery(o)){
            int left=line.count;
            while(left>0){
                ItemStack stack=line.stack.copy();
                int count=line.assembled?1:left;
                stack.setCount(count);
                if(line.assembled)Hardware.ensureId(stack);
                OdnsDeliveryInventory.insert(goods,64,stack);
                if(!stack.isEmpty())return "locker_full";
                left-=count;
            }
        }
        // New orders are journalled by the locker. Legacy orders and the starter
        // kit still recover through OdnsJournal without creating a second delivery.
        String error=ParcelDelivery.reserve(p,store,o.key(),goods);
        if(error!=null)return error;
        EconomyStore.Receipt result=store.postSystem(EconomyStore.Operation.debit(o.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,o.total,bank.id,"ODNS:cart "+o.lines.size()+" lines",p.getServerWorld().getTotalWorldTime(),null));
        return result.ok()?"OK":result.status.name();
    }
    static ItemStack orderStack(OdnsJournal.Order o){return orderStack(o.lines.get(0));}
    private static ItemStack orderStack(OdnsJournal.Line o){
        ItemStack template=stack(o.item,o.metadata,1);
        String[] components=o.components();
        if(components.length!=0){
            if(Hardware.chassis(template)==null)throw new IllegalArgumentException("Invalid server chassis");
            net.minecraft.util.NonNullList<ItemStack> parts=Hardware.emptyParts();
            for(int i=0;i<components.length;i++)if(!"none".equals(components[i])){
                ItemStack part=stack(components[i],0,1);
                if(Hardware.part(part.getItem())==null)throw new IllegalArgumentException("Invalid server component");
                parts.set(i,part);
            }
            Hardware.writeParts(template,parts);
        }
        return template;
    }
    private static final class Delivery {
        final ItemStack stack;final int count;final boolean assembled;
        Delivery(ItemStack stack,int count,boolean assembled){this.stack=stack;this.count=count;this.assembled=assembled;}
    }
    private static List<Delivery> delivery(OdnsJournal.Order o){
        List<Delivery> lines=new ArrayList<>();
        for(OdnsJournal.Line lineItem:o.lines){
        if(lineItem.loose){
            if(Hardware.chassis(stack(lineItem.item,0,1))==null)throw new IllegalArgumentException("Invalid chassis");
            for(Map.Entry<String,Integer> line:Configuration.looseItems(lineItem.item,lineItem.components(),lineItem.count).entrySet()){
                ItemStack item=stack(line.getKey(),0,1);
                if(!line.getKey().equals(lineItem.item)&&Hardware.part(item.getItem())==null)throw new IllegalArgumentException("Invalid component");
                lines.add(new Delivery(item,line.getValue(),false));
            }
        }else lines.add(new Delivery(orderStack(lineItem),lineItem.count,lineItem.components().length!=0));
        }
        return lines;
    }
    private static String deliver(EntityPlayerMP p,OdnsJournal journal,OdnsJournal.Order o)throws IOException{
        List<Delivery> lines=delivery(o);
        journal.transition(o,OdnsJournal.Stage.DELIVERING);
        int dropped=0;
        for(Delivery line:lines){
        ItemStack template=line.stack;int left=line.count;
        while(left>0){
            int n=Math.min(left,template.getMaxStackSize());ItemStack s=template.copy();s.setCount(n);
            if(line.assembled){n=1;s.setCount(1);Hardware.ensureId(s);}
            // The main inventory contains both hotbar and backpack; preserve any real overflow.
            OdnsDeliveryInventory.insert(p.inventory.mainInventory,p.inventory.getInventoryStackLimit(),s);
            if(!s.isEmpty()){
                int rest=s.getCount();EntityItem entity=new EntityItem(p.world,p.posX,p.posY+.5,p.posZ,s);entity.setPickupDelay(10);
                if(!p.world.spawnEntity(entity))throw new IOException("Drop cancelled; order requires reconciliation");
                dropped+=rest;
            }left-=n;
        }
        }
        p.inventory.markDirty();p.inventoryContainer.detectAndSendChanges();
        OdnsDeliveryInventory.sync(p.inventory.mainInventory,packet->p.connection.sendPacket(packet));
        // Save player inventory before marking done. Dropped entities are still independently saved by Minecraft.
        p.getServerWorld().getSaveHandler().getPlayerNBTManager().writePlayerData(p);
        journal.transition(o.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);
        return dropped==0?"OK":"DROPPED:"+dropped;
    }
}
