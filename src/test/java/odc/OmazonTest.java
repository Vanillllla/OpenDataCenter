package odc;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.init.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.NonNullList;

/** Exercises the actual catalog, quote arithmetic, disk journal, economy store and inventory staging. */
public final class OmazonTest {
    static int checks;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static JsonObject json(String value){return new JsonParser().parse(value.replace('\'','"')).getAsJsonObject();}
    static void write(Path path,String value)throws IOException{Files.write(path,value.getBytes(StandardCharsets.UTF_8));}
    static final OmazonCatalog.Registry registry=new OmazonCatalog.Registry(){
        public ItemStack stack(JsonObject spec){return OmazonCatalog.registry(null).stack(spec);}
        public boolean advancement(String id){return id.equals("minecraft:story/mine_diamond")||id.equals("minecraft:story/root");}
    };
    static OmazonCatalog.Product product(String fields){
        JsonObject o=json("{'id':'p','item':'minecraft:iron_ingot','price':150,'categories':['metals']}");
        for(Map.Entry<String,JsonElement> f:json("{"+fields+"}").entrySet())o.add(f.getKey(),f.getValue());
        return new OmazonCatalog.Product(o,registry,Collections.singleton("metals"));
    }
    static void config(Path root)throws Exception{
        OmazonCatalog c=OmazonCatalog.load(root,registry);
        check(c.warnings.isEmpty()&&c.products.size()==3&&c.categories.size()==3,"fresh config "+c.warnings);
        Path extra=root.resolve("catalog/extra.json");
        write(extra,"[{\"id\":\"plain\",\"item\":\"minecraft:stone\",\"price\":0.001,\"categories\":[\"wood\",\"metals\"]}]");
        c=OmazonCatalog.load(root,registry);OmazonCatalog.Product plain=c.products.get("plain");
        check(c.products.size()==4&&plain.base==1&&plain.rules.max==-1&&plain.rules.priceTicks==0,"multiple files and categories");
        for(String bad:new String[]{"'price':0","'price':-1","'price':0.0001","'price':1e99","'price':'5'","'count':0","'count':1.5",
            "'meta':-1","'meta':32768","'nbt':'{broken'","'item':'bad ID'","'item':'absentmod:part'","'categories':['missing']",
            "'stock':{'max':0}","'stock':{'max':1,'initial':2}","'stock':{'restockIntervalSeconds':0}","'dynamicPricing':{'minMultiplier':3}",
            "'dynamicPricing':{'increasePercent':-1}","'requirements':{'advancements':['missing:one']}","'items':[]"}){
            try{product(bad);throw new AssertionError(bad);}catch(RuntimeException expected){checks++;}
        }
        check(product("'meta':2,'nbt':'{demo:1b}'").stacks.get(0).getTagCompound().getBoolean("demo"),"SNBT");
        write(root.resolve("categories.json"),"[{\"id\":\"a\",\"name\":\"A\"},{\"id\":\"a\",\"name\":\"duplicate\"},{\"id\":\"b\",\"name\":\"B\",\"parent\":\"a\"},{\"id\":\"c\",\"name\":\"C\",\"parent\":\"b\"},{\"id\":\"x\",\"name\":\"X\",\"parent\":\"y\"},{\"id\":\"y\",\"name\":\"Y\",\"parent\":\"x\"}]");
        String one="{\"id\":\"dup\",\"item\":\"minecraft:stone\",\"categories\":[\"c\"],\"price\":1}";
        write(extra,"["+one+","+one+"]");c=OmazonCatalog.load(root,registry);
        check(c.categories.size()==3&&c.products.size()==1&&c.warnings.size()>=4,"duplicates and cycles");
        Files.delete(root.resolve("catalog/vanilla.json"));write(extra,"[invalid");c=OmazonCatalog.load(root,registry);
        check(c.products.isEmpty()&&!c.warnings.isEmpty()&&!Files.exists(root.resolve("catalog/vanilla.json")),"invalid JSON and deleted demo");
    }
    static void scale(Path root)throws Exception{
        Files.createDirectories(root.resolve("catalog"));
        write(root.resolve("settings.json"),"{}");
        write(root.resolve("categories.json"),"[{\"id\":\"large\",\"name\":\"Large\"}]");
        JsonArray rows=new JsonArray();
        for(int i=0;i<2048;i++)rows.add(json("{'id':'p"+i+"','item':'minecraft:stone','categories':['large'],'price':1}"));
        write(root.resolve("catalog/items.json"),rows.toString());
        OmazonCatalog c=OmazonCatalog.load(root,registry);
        check(c.products.size()==2048&&c.products.containsKey("p2047"),"large catalog loaded in order");
        write(root.resolve("settings.json"),"{\"enabled\":false}");
        check(OmazonCatalog.load(root,registry).products.isEmpty(),"disabled catalog");
    }
    static void pricing(){
        OmazonCatalog.Product p=product("'dynamicPricing':{},'stock':{'max':8,'initial':2,'restockIntervalSeconds':1}");
        NBTTagCompound row=OmazonMarket.state(p,new NBTTagCompound(),100);
        check(row.getInteger("stock")==2&&row.getLong("price")==150000,"initial values");
        check(p.rules.adjust(150000,1,true)==153000,"single sale");
        check(p.rules.adjust(150000,10,true)==182849,"ten-unit growth");
        check(p.rules.adjust(150000,Long.MAX_VALUE,true)==750000,"price ceiling");
        check(p.rules.adjust(750000,Long.MAX_VALUE,false)==150000,"price floor");
        row.setLong("price",300000);
        check(OmazonMarket.state(p,row,1300).getLong("price")==285000,"periodic price decay");
        check(OmazonMarket.state(p,row,Long.MAX_VALUE).getInteger("stock")==8,"large restock interval");
        OmazonCatalog.Product changed=product("'price':75,'dynamicPricing':{},'stock':{'max':1}");
        NBTTagCompound adjusted=OmazonMarket.state(changed,row,100);
        check(adjusted.getLong("price")==150000&&adjusted.getInteger("stock")==1,"config rebase and stock clamp");
        for(boolean any:new boolean[]{false,true}){
            OmazonCatalog.Product rule=product("'requirements':{'mode':'"+(any?"any":"all")+"','advancements':['minecraft:story/root','minecraft:story/mine_diamond']}");
            check(rule.unlocked(id->true)&&!rule.unlocked(id->false)&&rule.unlocked(id->id.endsWith("root"))==any,"achievement mode");
        }
        check(product("").unlocked(id->false),"no advancement requirement");
    }
    static final class Buyer implements OmazonMarket.Buyer{
        final UUID id=UUID.randomUUID();final List<ItemStack> slots=NonNullList.withSize(36,ItemStack.EMPTY);
        String marker="";boolean crash,progress;int grants;
        public UUID profile(){return id;}
        public List<ItemStack> inventory(){return slots;}
        public int limit(){return 64;}
        public boolean unlocked(OmazonCatalog.Product p){return p.unlocked(id->progress);}
        public boolean received(String key){return marker.equals(key);}
        public void receive(String key,List<ItemStack> staged)throws IOException{
            OdnsDeliveryInventory.applyStaged(slots,staged);marker=key;grants++;
            if(crash)throw new IOException("injected crash after saving player");
        }
    }
    static Map<String,OmazonPackets.Line> cart(String id,int n,long price,int stock){
        return Collections.singletonMap(id,new OmazonPackets.Line(n,price,stock));
    }
    static void settlement(Path dir)throws Exception{
        ODC.omazon=OmazonCatalog.load(dir.resolve("catalog-config"),registry);
        Buyer a=new Buyer(),b=new Buyer();long[] tick={100};
        Path file=dir.resolve("shop.dat");
        try(EconomyStore store=EconomyStore.open(dir.resolve("bank"))){
            EconomyStore.Account bank=store.bank("Alice",a.id),other=store.bank("Bob",b.id);
            OmazonMarket market=new OmazonMarket(file,()->tick[0]);market.initialize(store);
            Map<String,OmazonPackets.Line> iron=cart("iron_ingot",10,150000,-1);
            check(market.checkout(a,store,bank,UUID.randomUUID(),iron).equals("funds"),"insufficient funds");
            store.postSystem(EconomyStore.Operation.credit("seed",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,9000000,bank.id,"test",100,null));
            bank=store.account(bank.id);
            UUID token=UUID.randomUUID();
            check(market.checkout(a,store,bank,token,cart("iron_ingot",10,1,-1)).equals("stale"),"client price");
            for(int i=0;i<36;i++)a.slots.set(i,new ItemStack(Items.BOOK,64));
            check(market.checkout(a,store,bank,token,iron).equals("space")&&store.account(bank.id).nc==9000000,"full inventory");
            for(int i=0;i<36;i++)a.slots.set(i,ItemStack.EMPTY);
            check(market.checkout(a,store,bank,token,iron).equals("ok"),"bulk sale");
            check(a.slots.get(0).getCount()==10&&store.account(bank.id).nc==7500000,"one quote for all units");
            check(market.checkout(a,store,bank,token,iron).equals("stale")&&market.checkout(b,store,other,UUID.randomUUID(),iron).equals("stale"),"replay and concurrent stale price");
            check(market.checkout(a,store,bank,UUID.randomUUID(),cart("diamond",1,1000000,-1)).equals("locked"),"individual progression");
            b.progress=true;check(market.checkout(b,store,other,UUID.randomUUID(),cart("diamond",1,1000000,-1)).equals("funds"),"other player unlocked");
            Map<String,OmazonPackets.Line> logs=cart("oak_log",64,10000,64);
            a.crash=true;try{market.checkout(a,store,bank,UUID.randomUUID(),logs);throw new AssertionError();}catch(IOException expected){checks++;}
            OmazonMarket reopened=new OmazonMarket(file,()->tick[0]);reopened.initialize(store);
            check(reopened.live(ODC.omazon.products.get("oak_log")).getInteger("stock")==0,"restart retains last unit sale");
            check(reopened.deliver(a).equals("ok")&&reopened.deliver(a).equals("ready")&&a.grants==2,"idempotent inventory receipt");
            check(store.account(bank.id).nc==6860000,"no second debit");
            check(reopened.checkout(b,store,other,UUID.randomUUID(),logs).equals("stale"),"other shopper cannot buy same stock");
            check(reopened.checkout(b,store,other,UUID.randomUUID(),cart("oak_log",1,10000,0)).equals("stock"),"out of stock");
            tick[0]+=400;check(reopened.live(ODC.omazon.products.get("oak_log")).getInteger("stock")==1,"online ticks only");
            JsonObject bundle=json("{'id':'kit','items':[{'item':'minecraft:stone','count':128},{'item':'minecraft:glass','count':2}],'price':1,'categories':['wood']}");
            ODC.omazon.products.put("kit",new OmazonCatalog.Product(bundle,registry,ODC.omazon.categories.keySet()));a.crash=false;
            check(reopened.checkout(a,store,store.account(bank.id),UUID.randomUUID(),cart("kit",1,1000,-1)).equals("ok"),"bundle checkout");
            check(a.slots.get(2).getCount()==64&&a.slots.get(3).getCount()==64&&a.slots.get(4).getCount()==2,"bundle stack splitting");
            // Simulate process loss on either side of the financial commit.
            for(boolean paid:new boolean[]{false,true}){
                String key="omazon:test:"+UUID.randomUUID();
                NBTTagCompound prepared=new NBTTagCompound(),after=new NBTTagCompound();
                NBTTagCompound projection=reopened.live(ODC.omazon.products.get("oak_log"));projection.setInteger("stock",0);
                after.setTag("oak_log",projection);prepared.setTag("after",after);prepared.setString("key",key);
                prepared.setString("owner",b.id.toString());reopened.data.setTag("prepared",prepared);reopened.save();
                if(paid)store.postSystem(EconomyStore.Operation.debit(key,EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,1000,bank.id,"OMazon",500,null));
                reopened=new OmazonMarket(file,()->tick[0]);reopened.reconcile(store);reopened.reconcile(store);
                check(reopened.live(ODC.omazon.products.get("oak_log")).getInteger("stock")==(paid?0:1),"prepared order stock "+paid);
                check(reopened.data.getCompoundTag("deliveries").hasKey(b.id.toString())==paid,"prepared delivery "+paid);
            }
            OmazonCatalog.Product expensive=product("'price':9223372036854775.807");
            ODC.omazon.products.put("p",expensive);long before=store.account(bank.id).nc;
            try{reopened.checkout(a,store,bank,UUID.randomUUID(),cart("p",2,Long.MAX_VALUE,-1));throw new AssertionError();}
            catch(ArithmeticException expected){check(store.account(bank.id).nc==before&&!reopened.data.hasKey("prepared"),"overflow before debit");}
            NBTTagList history=reopened.data.getCompoundTag("history").getTagList(a.id.toString(),10);
            check(history.tagCount()==3&&history.getCompoundTagAt(0).getLong("total")==1500000,"history snapshots");
        }
    }
    static void search(){
        JsonObject o=json("{'id':'iron','item':'minecraft:iron_ingot','price':1,'categories':['metals']}");
        Map<String,JsonObject> cats=new HashMap<>();cats.put("metals",json("{'id':'metals','name':'Metals','parent':'root'}"));cats.put("root",json("{'id':'root','name':'Resources'}"));
        NBTTagCompound row=new NBTTagCompound();row.setInteger("stock",0);
        OmazonView.Entry e=new OmazonView.Entry(o,row,cats,"ru_ru",s->"Железный слиток",s->"Minecraft");
        for(String q:new String[]{"ЖЕЛЕЗНЫЙ","ЖЕЛЕЗО","minecraft:iron_ingot","minecraft","resources","metals"})check(e.matches(OmazonView.searchTerm(q),"root","Minecraft",0),"search "+q);
        check(!e.matches("","root","Minecraft",1),"zero stock filter");row.setInteger("stock",1);
        check(!e.matches("","","",2),"locked filter");row.setBoolean("unlocked",true);check(e.matches("","","",2),"unlocked filter");
        NBTTagCompound expensive=row.copy();expensive.setLong("price",2000);
        OmazonView.Entry second=new OmazonView.Entry(o,expensive,cats,"en_us",s->"Iron ingot",s->"Minecraft");
        check(OmazonView.Entry.ordering(1).compare(e,second)<0&&OmazonView.Entry.ordering(2).compare(e,second)>0,"price sorting");
    }
    static void categoryNavigation(Path root)throws Exception{
        OmazonCatalog catalog=OmazonCatalog.load(root,registry);
        OmazonView view=new OmazonView(null);
        for(OmazonCatalog.Product product:catalog.products.values()){
            NBTTagCompound state=new NBTTagCompound();
            view.entries.put(product.id,new OmazonView.Entry(product.json,state,catalog.categories,
                "en_us",ItemStack::getDisplayName,mod->mod));
        }
        Map<String,String> demo=new LinkedHashMap<>();
        demo.put("metals","iron_ingot");demo.put("wood","oak_log");demo.put("gems","diamond");
        for(Map.Entry<String,String> category:demo.entrySet()){
            view.browseCategories("");
            view.query="old search";view.mod="old mod";view.filter=2;view.offset=10;
            view.showCategory(category.getKey());
            view.filterCatalog();
            check(view.page==OmazonView.Page.CATALOG&&view.offset==0&&view.filtered.size()==1
                &&view.filtered.get(0).id.equals(category.getValue()),"demo category opens with its product: "+category.getKey());
        }
        catalog.categories.get("wood").addProperty("parent","metals");
        OmazonCatalog.Product log=catalog.products.get("oak_log");
        view.entries.put(log.id,new OmazonView.Entry(log.json,new NBTTagCompound(),catalog.categories,
            "en_us",ItemStack::getDisplayName,mod->mod));
        view.showCategory("metals");view.filterCatalog();
        check(view.filtered.size()==2,"parent category includes subcategory products");
        view.browseCategories("metals");view.showCategory("wood");view.filterCatalog();
        check(view.filtered.size()==1&&view.filtered.get(0).id.equals(log.id),"subcategory still opens with only its own products");
    }

    static void cartLineDisplay(){
        check(OmazonView.lineTotal(12345,64).toPlainString().equals("790.080"),"cart line total in NCoin");
        check(OmazonView.lineTotal(Long.MAX_VALUE,65536).toPlainString().equals("604462909807314587287.552"),"large cart subtotal stays exact");
        check(OmazonView.boundedQuantity(-63)==1&&OmazonView.boundedQuantity(1-1)==1,"decrement stops at one");
        check(OmazonView.boundedQuantity(65536+64)==65536&&OmazonView.boundedQuantity(120)==120,"quantity field and steps use supported limits");
    }

    static void cartPersistence(Path path)throws Exception{
        ItemStack laptop=new ItemStack(Items.BOOK);
        OmazonCart empty=OmazonCart.readItem(laptop);
        UUID first=UUID.randomUUID(),second=UUID.randomUUID();
        Map<String,Integer> lines=new LinkedHashMap<>();
        lines.put("oak_log",70);lines.put("iron_ingot",2);
        OmazonCart saved=empty.replace(empty.revision,first,lines);
        OdnsCart.writeItem(laptop,OdnsCart.empty());
        OmazonCart.writeItem(laptop,saved);
        OmazonCart reopened=OmazonCart.readItem(laptop.copy());
        check(reopened.lines.equals(lines)&&reopened.revision.equals(first),"portable cart survives reopening");
        check(laptop.getTagCompound().hasKey(OdnsCart.KEY),"OMazon preserves ODNS data");
        NBTTagCompound tile=new NBTTagCompound();OmazonCart.store(tile,reopened);
        OmazonCart placed=OmazonCart.read(tile.copy());
        check(placed.lines.equals(lines)&&placed.revision.equals(first),"placed cart survives serialization");
        check(placed.replace(empty.revision,second,Collections.emptyMap())==placed,"stale edits on a shared laptop");
        OmazonCart cleared=placed.replace(first,second,Collections.emptyMap());
        OmazonCart.store(tile,cleared);
        check(OmazonCart.read(tile).lines.isEmpty()&&OmazonCart.read(tile).revision.equals(second),"clearing the final line persists");
        OmazonCart filtered=placed.retain(Collections.singleton("iron_ingot"));
        check(filtered.lines.equals(Collections.singletonMap("iron_ingot",2))&&!filtered.revision.equals(first),"removed catalog entry invalidates old revision");
        Map<String,OmazonPackets.Line> quote=new LinkedHashMap<>();
        quote.put("oak_log",new OmazonPackets.Line(70,10000,70));
        quote.put("iron_ingot",new OmazonPackets.Line(2,150000,-1));
        check(placed.matches(first,quote)&&!placed.matches(second,quote),"checkout requires current revision");
        check(!placed.matches(first,Collections.singletonMap("oak_log",quote.get("oak_log"))),"checkout requires saved quantities");

        for(int action:new int[]{OmazonPackets.SAVE_CART,OmazonPackets.BUY}){
            io.netty.buffer.ByteBuf bytes=io.netty.buffer.Unpooled.buffer();
            try{
                OmazonPackets.Request sent=new OmazonPackets.Request(1,action,UUID.randomUUID());
                sent.cartRevision=first;sent.cart.putAll(quote);sent.toBytes(bytes);
                OmazonPackets.Request decoded=new OmazonPackets.Request();decoded.fromBytes(bytes);
                check(decoded.action==action&&placed.matches(decoded.cartRevision,decoded.cart)&&!bytes.isReadable(),"cart packet revision round trip");
            }finally{bytes.release();}
        }
        try(EconomyStore store=EconomyStore.open(path)){
            EconomyStore.Account bank=store.bank("CartBuyer",UUID.randomUUID());
            store.postSystem(EconomyStore.Operation.credit("cart-test-credit",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,1000,bank.id,"test",0,null));
            String key=OmazonMarket.receiptKey(bank.id,UUID.randomUUID());
            OmazonCart pending=placed.begin(key);
            OmazonCart.store(tile,pending);
            OmazonCart afterSave=OmazonCart.read(tile.copy());
            check(afterSave.locked()&&!afterSave.view().hasKey("Receipt"),"pending checkout survives reload without publishing receipt key");
            check(afterSave.reconcile(store).lines.equals(lines),"unpaid checkout keeps cart");
            store.postSystem(EconomyStore.Operation.debit(key,EconomyStore.Kind.MARKET_PURCHASE,EconomyStore.Currency.NCOIN,1000,bank.id,"test",0,null));
            check(afterSave.reconcile(store).lines.isEmpty()&&!afterSave.reconcile(store).locked(),"paid checkout clears persisted cart");
        }
    }

    static void recipeViewerOffers(Path root)throws Exception{
        OmazonCatalog catalog=OmazonCatalog.load(root,registry);
        JsonObject bundle=json("{'id':'jei_bundle','price':2,'categories':['wood'],'items':[{'item':'minecraft:log','meta':1,'count':4},{'item':'minecraft:glass','count':3}]}");
        catalog.products.put("jei_bundle",new OmazonCatalog.Product(bundle,registry,catalog.categories.keySet()));
        List<StoreOffers.Offer> offers=new ArrayList<>();
        StoreOffers.collectOMazon(catalog,offers);
        StoreOffers.Offer secondShop=new StoreOffers.Offer(StoreOffers.Shop.ODNS,new ItemStack(Items.IRON_INGOT),false);
        offers.add(secondShop);
        offers.add(secondShop);
        NBTTagCompound tag=new NBTTagCompound();
        tag.setString("note","tagged");
        ItemStack tagged=new ItemStack(Items.BOOK);
        tagged.setTagCompound(tag);
        offers.add(new StoreOffers.Offer(StoreOffers.Shop.OMAZON,tagged,false));
        for(int i=0;i<80;i++){
            ItemStack log=new ItemStack(net.minecraft.init.Blocks.LOG);
            NBTTagCompound extra=new NBTTagCompound();
            extra.setInteger("variant",i);
            extra.setByteArray("data",new byte[750]);
            log.setTagCompound(extra);
            offers.add(new StoreOffers.Offer(StoreOffers.Shop.OMAZON,log,false));
        }
        List<byte[]> pages=StoreOfferPackets.encode(offers);
        check(pages.size()>1,"large offer catalogue is split into pages");
        List<StoreOffers.Offer> decoded=new ArrayList<>();
        for(byte[] page:pages){
            check(page.length<=StoreOfferPackets.PAGE_BYTES,"bounded recipe viewer packet");
            StoreOfferPackets.decode(page,decoded);
        }
        StoreOffers index=new StoreOffers(decoded);
        List<StoreOffers.Offer> iron=index.sources(new ItemStack(Items.IRON_INGOT));
        check(iron.size()==2&&iron.get(0).shop!=iron.get(1).shop,"both stores are visible without duplicate offers");
        List<StoreOffers.Offer> spruce=index.sources(new ItemStack(net.minecraft.init.Blocks.LOG,1,1));
        check(spruce.size()==1&&spruce.get(0).bundle,"bundle entry keeps metadata and its bundle indication");
        check(index.sources(new ItemStack(net.minecraft.init.Blocks.LOG,1,3)).isEmpty(),"unsold metadata variant");
        check(index.sources(tagged).size()==1&&index.sources(new ItemStack(Items.BOOK)).size()==1,"tagged offer survives sync");
        ItemStack other=tagged.copy();other.getTagCompound().setString("note","different");
        check(index.sources(other).isEmpty()&&index.sources(new ItemStack(Items.STICK)).isEmpty(),"unsold item and different exact tag");
        check(new StoreOffers(Collections.emptyList()).sources(new ItemStack(Items.IRON_INGOT)).isEmpty(),"empty connection catalogue");
    }

    public static void main(String[] args)throws Exception{
        Bootstrap.register();Path temp=Files.createTempDirectory("odc-omazon-");
        try{config(temp.resolve("config"));scale(temp.resolve("large"));pricing();settlement(temp);cartPersistence(temp.resolve("cart-bank"));cartLineDisplay();categoryNavigation(temp.resolve("category-config"));recipeViewerOffers(temp.resolve("recipe-config"));search();System.out.println("PASS OMazon: "+checks+" checks");}
        finally{EconomyStoreTest.cleanup(temp);}
    }
}
