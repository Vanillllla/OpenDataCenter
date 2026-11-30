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
import net.minecraftforge.common.config.Configuration;
import static odc.OdnsRules.*;

final class OdnsMarket {
    private static BigDecimal multiplier=BigDecimal.ONE,inflationPercent=new BigDecimal("5");
    private static int inflationScoreStep=4000;
    private static BigDecimal cachedMultiplier;
    private static Map<String,Product> pricedCatalogue;
    private static File pricesFile;
    private static Map<String,Product> catalogue;
    private OdnsMarket(){}
    static void configure(Configuration c,File dir){
        String raw=c.getString("worldPriceMultiplier","odns","1.0","Global ODNS price multiplier, positive decimal, 0.000001 to 1000; restart to apply.");
        multiplier=OdnsRules.multiplier(raw);
        inflationScoreStep=c.getInt("inflationScoreStep","odns",4000,1,Integer.MAX_VALUE,"Confirmed global score per inflation step; restart to apply.");
        inflationPercent=new BigDecimal(Float.toString(c.getFloat("inflationPercent","odns",5f,0f,100f,"Additive percent of base price per score step; 0 disables inflation; restart to apply.")));
        pricesFile=new File(dir,"odns-prices.properties");reset();
    }
    static void reset(){catalogue=null;pricedCatalogue=null;cachedMultiplier=null;}
    static BigDecimal worldMultiplier(EconomyStore store){return multiplier.multiply(inflation(store.totalScore(),inflationScoreStep,inflationPercent));}
    private static Map<String,String> stats(Object... pairs){
        Map<String,String> m=new LinkedHashMap<>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],String.valueOf(pairs[i+1]));return m;
    }
    private static void put(Map<String,Product> map,Properties prices,Item item,String group,String category,String name,long base,Map<String,String> specs,String perf){
        String id=item.getRegistryName().toString();
        if(!id.startsWith("odc:")||item==net.minecraft.init.Items.AIR)throw new IllegalStateException("Invalid ODNS registered item");
        String raw=prices.getProperty(id);
        if(raw==null){raw=EconomyStore.format(base);prices.setProperty(id,raw);}
        long p=EconomyStore.amount(raw);OdnsRules.price(p,multiplier); // validate configured base price
        Product product=new Product(id,group,category,name,p,0,1,specs,perf);
        if(map.put(id,product)!=null)throw new IllegalStateException("Duplicate product "+id);
    }
    private static long base(Part p){
        long value=30+30L*p.tier*p.tier;
        switch(p.kind){
            case CPU:value+=p.cores*3L+p.mhz/100;break;
            case GPU:value+=p.chips*30L+p.gb*3L+p.mhz/100;break;
            case RAM:value+=p.gb*2L;break;
            case HDD:case SSD:case NVME:case PCIE:value+=p.gb/32L+p.speed/100L;break;
            case BOARD:value+=p.sockets*25L+p.ramSlots*5L;break;
            case PSU:value+=p.watts/10L;break;
            case NIC:value+=p.mbps/500L;break;
            default:value+=p.coolingWatts/20L;break;
        }return value*1000;
    }
    private static String perf(Part p){
        switch(p.kind){case CPU:return "cores";case GPU:return "gb";case RAM:return "gb";case HDD:case SSD:case NVME:case PCIE:return "speed";case NIC:return "mbps";case PSU:return "watts";case CPU_COOLER:case GPU_COOLER:return "coolingWatts";case FAN:return "conductance";default:return "tier";}
    }
    private static Map<String,String> partStats(Part p){
        Map<String,String> m=stats("tier",p.tier);
        switch(p.kind){
            case BOARD:m.putAll(stats("socket",p.socketName(),"ddr","DDR"+p.ddr,"pci",p.pci,"sockets",p.sockets,"ramSlots",p.ramSlots,"pciSlots",p.pciSlots,"m2Slots",p.m2Slots,"sataSlots",p.sataSlots,"onboard",p.onboardNicMbps()));break;
            case CPU:m.putAll(stats("socket",p.socketName(),"ddr","DDR"+p.ddr,"cores",p.cores,"mhz",p.mhz));break;
            case RAM:m.putAll(stats("ddr","DDR"+p.ddr,"gb",p.gb,"mhz",p.mhz));break;
            case GPU:m.putAll(stats("chips",p.chips,"gb",p.gb,"mhz",p.mhz,"pci",p.pci,"width",p.width));break;
            case NIC:m.putAll(stats("mbps",p.mbps,"pci",p.pci));break;
            case PSU:m.putAll(stats("efficiency",p.efficiency));break;
            case FAN:m.putAll(stats("conductance",p.conductance));break;
            case CPU_COOLER:case GPU_COOLER:m.putAll(stats("cooling",p.cooling.name(),"coolingWatts",p.coolingWatts,"resistance",p.resistance));break;
            default:m.putAll(stats("interface",p.kind==Part.Kind.PCIE?"PCIe NVMe":p.kind==Part.Kind.NVME?"M.2 NVMe":"SATA","gb",p.gb,"speed",p.speed));break;
        }
        m.put("watts",Integer.toString(p.watts));
        if(p.electronic())m.putAll(stats("criticalC",p.criticalC,"heatCapacity",p.heatCapacity));
        return m;
    }
    private static Map<String,Product> baseCatalogue()throws IOException{
        if(catalogue!=null)return catalogue;
        Properties prices=new Properties();
        if(pricesFile.isFile())try(InputStream in=new FileInputStream(pricesFile)){prices.load(in);}
        int oldSize=prices.size();Map<String,Product> map=new TreeMap<>();
        for(Map.Entry<Item,Part> e:Hardware.MODELS.entrySet()){
            Part p=e.getValue();put(map,prices,e.getKey(),"parts",p.kind.name(),p.name,base(p),partStats(p),perf(p));
        }
        for(Map.Entry<ChassisSpec,Item> e:Hardware.CHASSIS.entrySet()){
            ChassisSpec p=e.getKey();put(map,prices,e.getValue(),"server","chassis",p.id,(80+40L*p.units+10L*p.pcieSlots)*1000,
                stats("units",p.units,"pciSlots",p.pcieSlots,"psuSlots",p.psuSlots,"fanSlots",p.fanSlots,"sockets",p.maxSockets,"liquid",p.liquid),"units");
        }
        for(int i=1;i<=SwitchLimits.count();i++){
            SwitchLimits.Model p=SwitchLimits.model(i);put(map,prices,Hardware.SWITCHES[i],"network","switch",p.id,(40+p.ports*10L+p.total/100L)*1000,stats("ports",p.ports,"mbps",p.total,"portMbps",p.port,"watts",p.power),"mbps");
        }
        for(Block b:Hardware.BLOCKS){
            if(b==Hardware.TEST_RACK||b==Hardware.BATTERY||b==Hardware.LAPTOP_BLOCK)continue; // laptop already sold by its original item ID
            String id=b.getRegistryName().getPath();Item item=Item.getItemFromBlock(b);
            NetworkEquipment net=NetworkEquipment.byId(id);
            if(net!=null){put(map,prices,item,"network",net.terminal()?"terminal":"radio",id,(100+net.mbps/50L)*1000,stats("mbps",net.mbps,"watts",net.watts),"mbps");continue;}
            if(id.startsWith("transformer_t")){
                int tier=Integer.parseInt(id.substring(id.length()-1));put(map,prices,item,"power","transformer",id,200000L*tier*tier,stats("tier",tier,"watts",ODC.transformerWatts(tier)),"watts");continue;
            }
            if(id.startsWith("liquid_chiller_t")){
                int tier=Integer.parseInt(id.substring(id.length()-1));put(map,prices,item,"cooling","chiller",id,250000L*tier*tier,stats("tier",tier,"coolingWatts",LiquidCore.rated(tier),"watts",LiquidCore.electric(tier)),"coolingWatts");continue;
            }
            String group=b==Hardware.POWER_CABLE||b==Hardware.RELAY?"power":b==Hardware.DATA_CABLE||b==Hardware.FIBER_CABLE?"network":b==Hardware.LIQUID_PIPE?"cooling":b==Hardware.RACK||b==Hardware.RACK_GLASS||b==Hardware.COMPUTER||b==Hardware.WORKBENCH?"server":"other";
            String cat=b==Hardware.RACK||b==Hardware.RACK_GLASS?"rack":b==Hardware.COMPUTER?"control":b==Hardware.WORKBENCH?"assembly":b==Hardware.LIQUID_PIPE?"pipe":group.equals("power")?"power_cable":group.equals("network")?"network_cable":"decor";
            long base=cat.endsWith("_cable")||cat.equals("pipe")?5000:group.equals("server")?120000:10000;
            put(map,prices,item,group,cat,id,base,b==Hardware.COMPUTER?stats("watts",NetworkEquipment.DATAOS_WATTS):stats(),"");
        }
        for(Item item:new Item[]{Hardware.CHIP,Hardware.PATCH,Hardware.PATCH2,Hardware.PATCH3,Hardware.MANIFOLD,Hardware.LAPTOP,Hardware.CRYPTO_KEY}){
            boolean patch=item==Hardware.PATCH||item==Hardware.PATCH2||item==Hardware.PATCH3;
            put(map,prices,item,patch?"network":item==Hardware.MANIFOLD?"cooling":"other",patch?"patch":item==Hardware.MANIFOLD?"pipe":"misc",item.getRegistryName().getPath(),patch?5000:item==Hardware.LAPTOP?80000:item==Hardware.CRYPTO_KEY?20000:30000,
                patch?stats("mbps",item==Hardware.PATCH?100:item==Hardware.PATCH2?1000:100000):stats(),patch?"mbps":"");
        }
        if(prices.size()!=oldSize)try(OutputStream out=new FileOutputStream(pricesFile)){prices.store(out,"ODNS provisional BASE prices in NCoin; restart server after editing. Dynamic inflation is applied at runtime; these values stay unchanged.");}
        catalogue=Collections.unmodifiableMap(map);return catalogue;
    }
    static Map<String,Product> catalogue(EconomyStore store)throws IOException{
        BigDecimal effective=worldMultiplier(store);
        if(pricedCatalogue!=null&&effective.compareTo(cachedMultiplier)==0)return pricedCatalogue;
        Map<String,Product> map=new TreeMap<>();
        for(Product p:baseCatalogue().values())map.put(p.id,new Product(p.id,p.group,p.category,p.name,inflatedPrice(p.price,effective),p.metadata,p.pack,p.specs,p.performance));
        cachedMultiplier=effective;pricedCatalogue=Collections.unmodifiableMap(map);return pricedCatalogue;
    }
    static NBTTagList wireCatalogue(EconomyStore store)throws IOException{
        NBTTagList rows=new NBTTagList();
        for(Product p:catalogue(store).values()){
            NBTTagCompound row=new NBTTagCompound();row.setString("Id",p.id);row.setString("Name",p.name);row.setString("Group",p.group);row.setString("Category",p.category);row.setLong("Price",p.price);row.setInteger("Meta",p.metadata);row.setInteger("Pack",p.pack);row.setString("Performance",p.performance);
            NBTTagList fields=new NBTTagList();for(Map.Entry<String,String> e:p.specs.entrySet()){NBTTagCompound f=new NBTTagCompound();f.setString("Key",e.getKey());f.setString("Value",e.getValue());fields.appendTag(f);}row.setTag("Specs",fields);rows.appendTag(row);
        }return rows;
    }
    static Product decode(NBTTagCompound row){
        Map<String,String> fields=new LinkedHashMap<>();NBTTagList list=row.getTagList("Specs",10);
        for(int i=0;i<list.tagCount();i++){NBTTagCompound f=list.getCompoundTagAt(i);fields.put(f.getString("Key"),f.getString("Value"));}
        return new Product(row.getString("Id"),row.getString("Group"),row.getString("Category"),row.getString("Name"),row.getLong("Price"),row.getInteger("Meta"),row.getInteger("Pack"),fields,row.getString("Performance"));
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
        Product product=catalogue(store).get(id);
        if(product==null)return "INVALID";
        if(product.price!=quoted)return "PRICE_CHANGED";
        long total;
        try{total=OdnsRules.total(product.price,quantity);}catch(ArithmeticException|IllegalArgumentException e){return "INVALID";}
        if(store.receipt("odns:"+bank.id+":"+nonce)!=null)return "STALE";
        if(bank.nc<total)return "INSUFFICIENT";
        OdnsJournal journal=journal(p);
        if(journal.pending(bank.id)!=null)return "RECOVERY";
        int count=Math.multiplyExact(quantity,product.pack);
        stack(id,product.metadata,1); // validate registry before debit
        OdnsJournal.Order o=new OdnsJournal.Order(bank.id,nonce,id,product.metadata,count,total,OdnsJournal.Stage.PREPARED);
        journal.prepare(o);
        EconomyStore.Receipt result=store.postSystem(EconomyStore.Operation.debit(o.key(),EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,total,bank.id,"ODNS:"+id+" x"+count,p.getServerWorld().getTotalWorldTime(),null));
        if(!result.ok()){journal.transition(o,OdnsJournal.Stage.REJECTED);return result.status.name();}
        return deliver(p,journal,o);
    }
    private static String deliver(EntityPlayerMP p,OdnsJournal journal,OdnsJournal.Order o)throws IOException{
        ItemStack template=stack(o.item,o.metadata,1);
        journal.transition(o,OdnsJournal.Stage.DELIVERING);
        int left=o.count,dropped=0;
        while(left>0){
            int n=Math.min(left,template.getMaxStackSize());ItemStack s=template.copy();s.setCount(n);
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
        p.inventory.markDirty();p.inventoryContainer.detectAndSendChanges();
        // Save player inventory before marking done. Dropped entities are still independently saved by Minecraft.
        p.getServerWorld().getSaveHandler().getPlayerNBTManager().writePlayerData(p);
        journal.transition(o.stage(OdnsJournal.Stage.DELIVERING),OdnsJournal.Stage.DONE);
        return dropped==0?"OK":"DROPPED:"+dropped;
    }
}
