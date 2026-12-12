package odc;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.fml.common.registry.GameRegistry;
import odc.ComponentCatalog.Product;
import odc.ComponentMarket.Inventory;
import odc.ComponentPackets.Line;
import odc.EconomyStore.*;

/** Real registered stacks, server-side repair container, durable NCoin and world stock. */
public final class ComponentMarketTest {
    private static int checks;
    private static ComponentCatalog catalog;
    private static final String CHIP="repair_vram_gddr6_8192",OLD="repair_vram_gddr6_4096";
    private static final String CARD="odc:gpu_novideo_teslo_t4";

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static Product product(String id){return ComponentCatalog.PRODUCTS.get(id);}
    private static long price(String id){return catalog.price(product(id),BigDecimal.ONE);}
    private static long payout(String id){return catalog.payout(product(id));}
    private static List<ItemStack> slots(){return new ArrayList<>(Collections.nCopies(36,ItemStack.EMPTY));}
    private static Inventory inventory(){return new Inventory(slots(),64,new NBTTagCompound(),()->{});}
    private static Map<String,Line> buy(String id,int count){
        return Collections.singletonMap(id,new Line(id,count,price(id)));
    }
    private static Map<String,Line> sell(int slot,String id,int count){
        return Collections.singletonMap(String.valueOf(slot),new Line(id,count,payout(id)));
    }
    private static Account fund(EconomyStore store,String name,long amount)throws Exception{
        Account a=store.bank(name,UUID.randomUUID());
        check(store.postSystem(Operation.credit("seed:"+name,Kind.CREDIT,EconomyStore.Currency.NCOIN,
            amount,a.id,"test",0,null)).ok(),"credit");
        return store.account(a.id);
    }

    private static void balance(){
        BalanceEconomy economy=BalanceEconomy.current();
        OdnsRules.PromotionConfig promos=economy.promotions;
        Map<String,Long> values=new HashMap<>();
        long worst=0;
        for(Product p:ComponentCatalog.PRODUCTS.values()){
            check(Part.models().stream().anyMatch(p::fits),"usable product "+p.id);
            check(p.stack().getItem()==Hardware.REPAIR_ITEMS.get(p.id),"real registry "+p.id);
            check(ComponentCatalog.sellable(p.stack())==(p.spare!=null),"only spares "+p.id);
            check((payout(p.id)>0)==(p.spare!=null)&&payout(p.id)<price(p.id),"unprofitable resale "+p.id);
            check(catalog.price(p,economy.priceMultiplier(Long.MAX_VALUE))>price(p.id),"inflation "+p.id);
        }
        check(ComponentCatalog.PRODUCTS.size()==105,"99 parts plus 6 tools");
        check(product(CHIP).fits(Part.byId(CARD))&&!product(CHIP).fits(Part.byId("gpu_novideo_gtx_750")),"GPU filter");
        for(Part part:Part.models())if(part.index>0){
            String id="odc:"+part.id;
            long salvage=0;
            for(RepairCatalog.Position pos:RepairCatalog.current().layout(part)){
                if(pos.element!=RepairCatalog.Element.BASE&&pos.factory.sale)salvage+=payout(pos.factory.id);
                if(pos.factory.sale)check(price(pos.factory.id)<economy.prices.get(id),"factory repair cost "+id);
            }
            values.put(id,salvage);
            long minimum=OdnsRules.discountedPrice(economy.prices.get(id),economy.multiplier,promos.dailyMax,promos.randomMax);
            check(salvage*4<=minimum*3,"discounted teardown "+id);
            worst=Math.max(worst,salvage*10000/minimum);
        }
        for(BalanceEconomy.ServerOffer offer:economy.serverOffers.values())if(offer.enabled){
            long salvage=0;
            for(String id:offer.components())salvage+=values.getOrDefault(id,0L);
            long minimum=OdnsRules.discountedPrice(offer.price,economy.multiplier,promos.dailyMax,promos.randomMax);
            check(salvage*4<=minimum*3,"discounted prebuilt "+offer.id);
        }
        System.out.println("Factory models: "+values.size()+", maximum salvage / lowest ODNS price: "+worst/100.0+"%");
    }

    private static void lifecycle(EconomyStore store)throws Exception{
        Account bank=fund(store,"Technician",100000000);
        long gpuPrice=BalanceEconomy.current().prices.get(CARD);
        OdnsJournal.Order order=new OdnsJournal.Order(bank.id,UUID.randomUUID(),CARD,0,1,gpuPrice,OdnsJournal.Stage.PREPARED);
        check(store.postSystem(Operation.debit(order.key(),Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,
            order.total,bank.id,"ODNS",1,null)).ok(),"purchase GPU");
        ItemStack gpu=OdnsMarket.orderStack(order);
        Map<String,Line> cart=new LinkedHashMap<>();
        for(String id:new String[]{"repair_meter","repair_air","repair_mechanic","repair_iron","repair_capacitor_power",CHIP})
            cart.putAll(buy(id,id.equals(CHIP)?4:1));
        long cost=cart.values().stream().mapToLong(line->line.price*line.quantity).sum();
        ComponentMarket market=new ComponentMarket(catalog,store,10);
        Inventory player=inventory();
        check(market.trade(player,store.account(bank.id),UUID.randomUUID(),false,cart).equals("ok"),"supply repair bench");
        ItemStack upgraded=HardwareRepairTest.lifecycle(gpu,player.slots);
        check(Hardware.model(upgraded)!=Part.byId(CARD).index&&Part.at(Hardware.model(upgraded)).gb==32,"32 GB after use");
        int slot=0;
        while(slot<36&&Hardware.variant(player.slots.get(slot))!=product(OLD).spare)slot++;
        check(slot<36&&player.slots.get(slot).getCount()==4,"all salvaged chips arrive");
        check(market.trade(player,store.account(bank.id),UUID.randomUUID(),true,sell(slot,OLD,4)).equals("ok"),"sell salvage");
        check(player.slots.get(slot).isEmpty()&&store.account(bank.id).nc==bank.nc-gpuPrice-cost+4*payout(OLD),"lifecycle net cost");
        check(store.stock(OLD).units==product(OLD).max,"buyback cannot overfill stock");
        System.out.println("PASS ODNS T4 -> failure -> repair -> stand -> re-use -> 16 to 32 GB -> salvage sale");
    }

    private static void reject(EconomyStore store)throws Exception{
        Account bank=fund(store,"Seller",100000000);
        ComponentMarket m=new ComponentMarket(catalog,store,10);
        Inventory player=inventory();
        player.slots.set(0,product(OLD).stack());
        Map<String,Line> sale=new LinkedHashMap<>(sell(0,OLD,1));sale.putAll(sell(1,OLD,1));
        for(String key:new String[]{HardwareDamage.BROKEN,"Destroyed","grade","ODCDefects"}){
            ItemStack bad=product(OLD).stack();
            NBTTagCompound tag=new NBTTagCompound();tag.setBoolean(key,true);bad.setTagCompound(tag);
            player.slots.set(1,bad);
            check(!m.trade(player,bank,UUID.randomUUID(),true,sale).equals("ok"),"reject "+key);
            check(player.slots.get(1)==bad&&!player.slots.get(0).isEmpty()&&store.account(bank.id).nc==bank.nc,"atomic rejection");
        }
        for(ItemStack item:new ItemStack[]{new ItemStack(Hardware.component(Part.byId(CARD).index)),
            new ItemStack(Hardware.REPAIR_ITEMS.get("repair_gpu_die")),product("repair_iron").stack(),product(CHIP).stack()}){
            player.slots.set(1,item);
            check(!m.trade(player,bank,UUID.randomUUID(),true,sale).equals("ok")&&player.slots.get(1)==item,"wrong variant");
        }
        check(m.trade(player,bank,UUID.randomUUID(),true,sell(0,OLD,2)).equals("stale"),"wrong count");
        check(m.trade(player,bank,UUID.randomUUID(),true,Collections.singletonMap("0",new Line(OLD,1,price(OLD)))).equals("stale"),"forged payout");
        check(m.trade(player,bank,UUID.randomUUID(),false,Collections.singletonMap(CHIP,new Line(CHIP,1,1))).equals("stale"),"forged price");
        check(m.trade(player,bank,UUID.randomUUID(),false,buy(CHIP,-1)).equals("invalid"),"negative order");
        check(m.trade(player,store.bank("Empty",UUID.randomUUID()),UUID.randomUUID(),false,buy(CHIP,1)).equals("funds"),"no funds");
        Inventory full=inventory();
        for(int i=1;i<36;i++)full.slots.set(i,new ItemStack(Items.DIAMOND));
        Map<String,Line> cart=new LinkedHashMap<>(buy(CHIP,1));cart.putAll(buy(OLD,1));
        check(m.trade(full,bank,UUID.randomUUID(),false,cart).equals("space")&&full.slots.get(0).isEmpty(),"no partial delivery");
        check(store.account(bank.id).nc==bank.nc&&store.stock(CHIP)==null,"no charge or stock loss");
        Inventory failed=new Inventory(player.slots,64,new NBTTagCompound(),()->{throw new IOException("fixture");});
        try{m.trade(failed,bank,UUID.randomUUID(),true,sell(0,OLD,1));throw new AssertionError("save failure");}
        catch(IOException expected){check(!player.slots.get(0).isEmpty()&&failed.data.isEmpty(),"checkpoint failure");}
        Account overflow=fund(store,"Overflow",Long.MAX_VALUE);
        check(m.trade(player,overflow,UUID.randomUUID(),true,sell(0,OLD,1)).equals("error"),"financial rejection");
        check(!player.slots.get(0).isEmpty()&&store.stock(OLD)==null&&store.account(overflow.id).nc==Long.MAX_VALUE,"no item loss on rejected credit");

        ByteBuf buffer=Unpooled.buffer();
        try{
            new ComponentPackets.Request(1,ComponentPackets.SELL,UUID.randomUUID(),sale).toBytes(buffer);
            buffer.setByte(buffer.writerIndex()-OLD.length()-11,0); // second slot aliases slot zero
            try{new ComponentPackets.Request().fromBytes(buffer);throw new AssertionError("duplicate slot");}
            catch(IllegalArgumentException expected){checks++;}
        }finally{buffer.release();}
    }

    private static void restart(Path path)throws Exception{
        UUID token=UUID.randomUUID(),seller=UUID.randomUUID();
        Product chip=product(CHIP);
        NBTTagCompound data=new NBTTagCompound(),snapshot=new NBTTagCompound();
        List<ItemStack> list=slots();
        Inventory player=new Inventory(list,64,data,()->snapshot.merge(data.copy()));
        Account a,b;
        try(EconomyStore store=EconomyStore.open(path)){
            a=fund(store,"First",100000000);b=fund(store,"Second",100000000);
            ComponentMarket m=new ComponentMarket(catalog,store,10);
            check(m.trade(player,a,token,false,buy(CHIP,chip.max-1)).equals("ok"),"bulk purchase");
            check(m.trade(player,a,token,false,buy(CHIP,1)).equals("stale"),"replayed debit");
            check(m.quote(chip).getInteger("stock")==1,"one unit for both players");
            check(m.trade(inventory(),b,UUID.randomUUID(),false,buy(CHIP,1)).equals("ok"),"last unit");
            check(m.trade(player,a,UUID.randomUUID(),false,buy(CHIP,1)).equals("stock"),"same tick second request");
        }
        try(EconomyStore store=EconomyStore.open(path)){
            player=new Inventory(slots(),64,snapshot.copy(),()->{});
            check(player.recover(store)&&!player.recover(store)&&player.slots.get(0).getCount()==chip.max-1,"recover once after debit");
            check(store.stock(CHIP).units==0&&store.account(b.id).nc==b.nc-price(CHIP),"stock and debit replay together");
            check(chip.live(store.stock(CHIP),9+chip.period).units==0,"no early restock");
            check(chip.live(store.stock(CHIP),10+chip.period).units==1,"elapsed tick period");
            check(chip.live(store.stock(CHIP),Long.MAX_VALUE).units==chip.max,"long absence capped");
            ComponentMarket m=new ComponentMarket(catalog,store,10+chip.period/2);
            check(m.trade(player,a,token,false,buy(CHIP,1)).equals("stale"),"durable request id");
            data.removeTag(ComponentMarket.PENDING);snapshot.removeTag(ComponentMarket.PENDING);
            Inventory sale=new Inventory(player.slots,64,data,()->snapshot.merge(data.copy()));
            check(m.trade(sale,a,seller,true,sell(0,CHIP,2)).equals("ok"),"sell two");
            check(m.trade(sale,a,seller,true,sell(0,CHIP,2)).equals("stale"),"replayed credit");
            check(chip.live(store.stock(CHIP),10+chip.period).units==3,"replenishment remainder preserved");
            store.checkpoint();
        }
        try(EconomyStore store=EconomyStore.open(path)){
            Inventory recovered=new Inventory(list,64,snapshot.copy(),()->{});
            check(recovered.recover(store)&&!recovered.recover(store)&&list.get(0).getCount()==chip.max-3,"recover once after credit");
            check(store.stock(CHIP).units==2&&store.account(a.id).nc==a.nc-price(CHIP)*(chip.max-1)+2*payout(CHIP),"snapshot money and stock");
            recovered.prepare("unpaid",slots());
            check(!recovered.recover(store)&&list.get(0).getCount()==chip.max-3,"crash before payment keeps inventory");
            store.postTaskBatch(Collections.emptyList(),Collections.singletonList(new TaskMark(UUID.randomUUID(),1,new byte[0])),Long.MAX_VALUE);
            ComponentMarket m=new ComponentMarket(catalog,store,11);
            check(m.quote(chip).getLong("price")==OdnsRules.inflatedPrice(price(CHIP),OdnsMarket.worldMultiplier(store)),"ODNS multiplier");
            check(m.quote(chip).getLong("sell")==payout(CHIP)&&payout(CHIP)<price(CHIP),"no cross-period profit");
            check(m.trade(recovered,a,UUID.randomUUID(),false,buy(CHIP,1)).equals("stale"),"old quote invalidated");
        }
    }

    public static void main(String[] args)throws Exception{
        Bootstrap.register();
        for(Item item:Hardware.ITEMS)ForgeRegistries.ITEMS.register(item);
        GameRegistry.registerTileEntity(RepairTile.class,new ResourceLocation("odc:repair_bench"));
        catalog=new ComponentCatalog(BalanceCatalog.current());
        Path root=Files.createTempDirectory("odigikey-test");
        try{
            balance();
            try(EconomyStore store=EconomyStore.open(root.resolve("validation"))){reject(store);}
            restart(root.resolve("world"));
            try(EconomyStore store=EconomyStore.open(root.resolve("lifecycle"))){lifecycle(store);}
        }finally{
            try(Stream<Path> entries=Files.walk(root)){
                for(Path entry:(Iterable<Path>)entries.sorted(Comparator.reverseOrder())::iterator)Files.delete(entry);
            }
        }
        System.out.println("PASS ODigiKey: "+checks+" checks");
    }
}
