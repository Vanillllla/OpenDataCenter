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
        return balance.multiplier.multiply(inflation(store.totalScore(),balance.inflationScoreStep,balance.inflationPercent));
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
            SwitchLimits.Model p=SwitchLimits.model(i);put(map,Hardware.SWITCHES[i],"network","switch",p.id,stats("ports",p.ports,"mbps",p.total,"portMbps",p.port,"watts",p.power),"mbps");
        }
        for(Block b:Hardware.BLOCKS){
            if(b==Hardware.TEST_RACK||b==Hardware.BATTERY||b==Hardware.LAPTOP_BLOCK)continue; // laptop already sold by its original item ID
            String id=b.getRegistryName().getPath();Item item=Item.getItemFromBlock(b);
            NetworkEquipment net=NetworkEquipment.byId(id);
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
        for(Item item:new Item[]{Hardware.CHIP,Hardware.PATCH,Hardware.PATCH2,Hardware.PATCH3,Hardware.MANIFOLD,Hardware.LAPTOP,Hardware.CRYPTO_KEY}){
            boolean patch=item==Hardware.PATCH||item==Hardware.PATCH2||item==Hardware.PATCH3;
            put(map,item,patch?"network":item==Hardware.MANIFOLD?"cooling":"other",patch?"patch":item==Hardware.MANIFOLD?"pipe":"misc",item.getRegistryName().getPath(),
                patch?stats("mbps",LogicalLinks.speed(item==Hardware.PATCH?1:item==Hardware.PATCH2?2:3)):stats(),patch?"mbps":"");
        }
        if(!BalanceEconomy.current().prices.keySet().equals(map.keySet()))throw new IllegalStateException("ODNS prices do not match registered products");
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
        if(o.stage==OdnsJournal.Stage.DELIVERING)return "RECOVERY";
        EconomyStore.Receipt receipt=store.receipt(o.key());
        if(receipt==null||!receipt.ok()){j.transition(o,OdnsJournal.Stage.REJECTED);return "READY";}
        return deliver(p,j,o);
    }
    static String buy(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,UUID nonce,String id,int quantity,long quoted)throws IOException{
        Product product=catalogue(store,p.world).get(id);
        if(product==null)return "INVALID";
        if(product.price!=quoted)return "PRICE_CHANGED";
        long total;
        try{total=OdnsRules.total(product.price,quantity);}catch(ArithmeticException|IllegalArgumentException e){return "INVALID";}
        if(store.receipt("odns:"+bank.id+":"+nonce)!=null)return "STALE";
        if(bank.nc<total)return "INSUFFICIENT";
        OdnsJournal journal=journal(p);
        if(journal.pending(bank.id)!=null)return "RECOVERY";
        int count=Math.multiplyExact(quantity,product.pack);
        String[] components=new String[0];
        if(product.prebuilt()){
            BalanceEconomy.ServerOffer offer=BalanceEconomy.current().serverOffers.get(id);
            if(offer==null||!offer.enabled||!offer.ready())return "INVALID";
            components=offer.components();
        }
        OdnsJournal.Order o=new OdnsJournal.Order(bank.id,nonce,product.itemId(),product.metadata,count,total,OdnsJournal.Stage.PREPARED,components);
        return purchase(p,store,bank,journal,o,id);
    }
    static String buyConfiguration(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,UUID nonce,String chassis,String[] components,boolean assembled,int count,long quoted)throws IOException{
        long total;
        try{
            Configuration configuration=new Configuration(chassis,components);
            if(!configuration.compatible()||assembled&&!configuration.ready())return "INVALID_CONFIGURATION";
            total=Configuration.cost(catalogue(store,p.world),chassis,components,BalanceEconomy.current().assemblyFee,assembled,count);
        }catch(IllegalArgumentException|ArithmeticException e){return "INVALID_CONFIGURATION";}
        if(total!=quoted)return "PRICE_CHANGED";
        if(store.receipt("odns:"+bank.id+":"+nonce)!=null)return "STALE";
        if(bank.nc<total)return "INSUFFICIENT";
        OdnsJournal journal=journal(p);if(journal.pending(bank.id)!=null)return "RECOVERY";
        OdnsJournal.Order o=new OdnsJournal.Order(bank.id,nonce,chassis,0,count,total,OdnsJournal.Stage.PREPARED,components,!assembled);
        return purchase(p,store,bank,journal,o,assembled?"configured_assembled":"configured_parts");
    }
    private static String purchase(EntityPlayerMP p,EconomyStore store,EconomyStore.Account bank,OdnsJournal journal,OdnsJournal.Order o,String id)throws IOException{
        // Validate the entire immutable delivery before debiting, not one component at a time.
        delivery(o);
        journal.prepare(o);
        EconomyStore.Receipt result=store.postSystem(EconomyStore.Operation.debit(o.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,o.total,bank.id,"ODNS:"+id+" x"+o.count,p.getServerWorld().getTotalWorldTime(),null));
        if(!result.ok()){journal.transition(o,OdnsJournal.Stage.REJECTED);return result.status.name();}
        return deliver(p,journal,o);
    }
    static ItemStack orderStack(OdnsJournal.Order o){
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
        if(o.loose){
            if(Hardware.chassis(stack(o.item,0,1))==null)throw new IllegalArgumentException("Invalid chassis");
            for(Map.Entry<String,Integer> line:Configuration.looseItems(o.item,o.components(),o.count).entrySet()){
                ItemStack item=stack(line.getKey(),0,1);
                if(!line.getKey().equals(o.item)&&Hardware.part(item.getItem())==null)throw new IllegalArgumentException("Invalid component");
                lines.add(new Delivery(item,line.getValue(),false));
            }
        }else lines.add(new Delivery(orderStack(o),o.count,o.components().length!=0));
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
            // Explicit slot insertion avoids creative-mode addItemStackToInventory discarding overflow.
            for(int pass=0;pass<2&&!s.isEmpty();pass++)for(int i=0;i<p.inventory.mainInventory.size()&&!s.isEmpty();i++){
                ItemStack old=p.inventory.mainInventory.get(i);
                if(pass==0&&!old.isEmpty()&&ItemStack.areItemsEqual(old,s)&&ItemStack.areItemStackTagsEqual(old,s)){
                    int add=Math.min(s.getCount(),Math.max(0,Math.min(old.getMaxStackSize(),p.inventory.getInventoryStackLimit())-old.getCount()));old.grow(add);s.shrink(add);
                }else if(pass==1&&old.isEmpty()){
                    int add=Math.min(s.getCount(),Math.min(s.getMaxStackSize(),p.inventory.getInventoryStackLimit()));ItemStack part=s.copy();part.setCount(add);p.inventory.mainInventory.set(i,part);s.shrink(add);
                }
            }
            if(!s.isEmpty()){
                int rest=s.getCount();EntityItem entity=new EntityItem(p.world,p.posX,p.posY+.5,p.posZ,s);entity.setPickupDelay(10);
                if(!p.world.spawnEntity(entity))throw new IOException("Drop cancelled; order requires reconciliation");
                dropped+=rest;
            }left-=n;
        }
        }
        p.inventory.markDirty();p.inventoryContainer.detectAndSendChanges();
        // Save player inventory before marking done. Dropped entities are still independently saved by Minecraft.
        p.getServerWorld().getSaveHandler().getPlayerNBTManager().writePlayerData(p);
        journal.transition(o.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);
        return dropped==0?"OK":"DROPPED:"+dropped;
    }
}
