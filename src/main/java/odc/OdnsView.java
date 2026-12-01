package odc;

import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import org.lwjgl.input.Keyboard;
import static odc.OdnsRules.*;

/** Client-only ODNS website. Coordinates are in the laptop's existing virtual canvas. */
final class OdnsView {
    private static final int BG=0xfff4f4f4, WHITE=0xffffffff, INK=0xff303030, MUTED=0xff747474, ORANGE=0xffff8910, BLUE=0xff127fc5, BORDER=0xffe4e4e4;
    private final Minecraft mc=Minecraft.getMinecraft();
    private final LaptopMenu menu;
    private final Map<String,Product> products=new LinkedHashMap<>();
    private final Map<String,String> names=new HashMap<>(),labels=new HashMap<>();
    private final Map<String,ItemStack> icons=new HashMap<>();
    private final List<String> featured=new ArrayList<>();
    private final Filter filter=new Filter();
    private final List<FilterRow> filterRows=new ArrayList<>();
    private final Map<String,NumericFacet> numericFacets=new LinkedHashMap<>();
    private static final int LIST_TOP=65, CARD_STEP=27, CARD_HEIGHT=25, CARD_X=143, FILTER_TOP=87, FILTER_BOTTOM=LaptopShell.APP_BOTTOM-9, TRACK_X=19, TRACK_WIDTH=105;
    private NumericFacet dragFacet;
    private int dragHandle,clickX;
    private final List<Hit> hits=new ArrayList<>();
    private final Properties english=new Properties(),russian=new Properties();
    private List<Product> results=Collections.emptyList();
    private String page="home",previous="home",group="",category="",search="",quantity="1",focus="",result="READY";
    private Product selected;
    private UUID nonce;
    private long balance;
    private String priceMultiplier="1",promoCategory="",promoItem="";
    private int promoCategoryPercent,promoItemPercent;
    private long nextRefresh=Long.MAX_VALUE,itemExpires;
    private long clock(){return mc.world==null?0:mc.world.getTotalWorldTime();}
    private static final int DEAL=0xff19834b;
    private static final int CATALOG_ROWS=6,CATALOG_PAGE=2*CATALOG_ROWS,CART_ROWS=6,CONFIG_SLOTS=LaptopShell.ConfigLayout.SLOTS,CONFIG_CANDIDATES=LaptopShell.ConfigLayout.CANDIDATES,DETAIL_ROWS=6;
    private int sort=PRICE_ASC,scroll,filterScroll,detailScroll,catalogScroll;
    private boolean pending;
    private boolean starterClaimed;
    private long pendingUntil;
    private final List<CartLine> cart=new ArrayList<>();
    private int cartScroll;
    private UUID checkoutToken;
    private UUID cartRevision=OdnsCart.EMPTY_REVISION;
    private boolean cartLoaded,cartLocked;
    private String cartBack="home";
    private boolean cartEditable(){return cartLoaded&&!cartLocked&&checkoutToken==null&&!pending;}
    private void saveCart(){
        pending=true;pendingUntil=clock()+200;
        OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,cartRevision,cart));
    }
    private void showCart(){
        if(!page.equals("cart"))cartBack=page;
        release();focus="";page="cart";
    }
    private void addCart(CartLine item){
        if(!cartEditable())return;
        List<CartLine> next=new ArrayList<>(cart);
        int left=item.quantity;
        for(int i=0;i<next.size()&&left>0;i++){
            CartLine old=next.get(i);
            if(!old.same(item))continue;
            int add=Math.min(left,MAX_QUANTITY-old.quantity);
            if(add>0){next.set(i,old.quantity(old.quantity+add));left-=add;}
        }
        if(left>0)next.add(item.quantity(left));
        if(next.size()>CART_LINES){result="CART_LIMIT";return;}
        try{cartTotal(next,products,assemblyFee);}catch(IllegalArgumentException|ArithmeticException ex){result="CART_INVALID";return;}
        cart.clear();cart.addAll(next);result="CART_ADDED";saveCart();
    }
    private void changeCart(int index,int delta){
        if(!cartEditable()||index<0||index>=cart.size())return;
        CartLine line=cart.get(index);int n=line.quantity+delta;
        if(n<1||n>MAX_QUANTITY)return;
        cart.set(index,line.quantity(n));saveCart();
    }
    private void removeCart(int index){
        if(cartEditable()&&index>=0&&index<cart.size()){cart.remove(index);saveCart();}
    }
    private long cartPrice(){
        try{return cartTotal(cart,products,assemblyFee);}
        catch(IllegalArgumentException|ArithmeticException ex){return -1;}
    }
    private long linePrice(CartLine line){
        try{return line.price(products,assemblyFee);}catch(IllegalArgumentException|ArithmeticException ex){return -1;}
    }
    private void checkout(){
        if(!cartEditable()||nonce==null)return;
        long total=cartPrice();if(total<=0||total>balance)return;
        long[] quotes=new long[cart.size()];for(int i=0;i<cart.size();i++)quotes[i]=linePrice(cart.get(i));
        checkoutToken=nonce;nonce=null;pending=true;pendingUntil=clock()+200;focus="";
        OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,checkoutToken,cartRevision,cart,quotes,total));
    }
    private void claimStarter(){
        if(pending||starterClaimed||nonce==null)return;
        pending=true;pendingUntil=clock()+200;
        OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,6,nonce,"",0,0));
        nonce=null;
    }
    private void cartIcon(){
        LaptopShell.Rect r=LaptopShell.MARKET_CART;int x=r.x,y=r.y;
        round(x,y,r.w,r.h,ORANGE);
        // The entire icon and its hitbox end before the laptop close button.
        rect(x+3,y+3,4,2,WHITE);rect(x+6,y+4,2,8,WHITE);rect(x+8,y+5,9,6,WHITE);
        rect(x+9,y+12,2,2,WHITE);rect(x+15,y+12,2,2,WHITE);
        label(Integer.toString(cart.size()),x+18,y+5,12,WHITE);
        hit(x,y,r.w,r.h,this::showCart);
    }
    private void drawCart(){
        label(tr("cart.title")+" ("+cart.size()+")",10,40,230,INK);
        label(money(balance),244,40,148,INK);
        cartScroll=clamp(cartScroll,cart.size()-CART_ROWS);
        boolean editable=cartEditable();
        for(int i=cartScroll;i<Math.min(cart.size(),cartScroll+CART_ROWS);i++){
            final int index=i;CartLine line=cart.get(i);Product product=products.get(line.id);
            int y=55+(i-cartScroll)*25;round(8,y,423,23,WHITE);
            if(product!=null)icon(product,11,y+3,16);
            String title=product==null?line.id:name(product),subtitle="";
            if(line.configured()){
                title=tr("cart.custom")+" / "+title;
                subtitle=tr(line.assembled?"cart.assembled":"cart.loose");
                try{
                    int[] p=new Configuration(line.id,line.components()).parts;
                    subtitle+="  | CPU "+ServerSpec.cpuCores(p)+" / GPU "+ServerSpec.gpuTotal(p)+" / RAM "+ServerSpec.ramGB(p)+" GB";
                }catch(IllegalArgumentException ignored){}
            }else if(product!=null&&product.prebuilt())subtitle=tr("cart.assembled");
            label(title,31,y+2,208,INK);
            if(!subtitle.isEmpty())label(subtitle,31,y+13,208,MUTED);
            long price=linePrice(line);label(price<0?tr("cart.unavailable"):money(price),242,y+7,88,price<0?0xffae7200:INK);
            button("-",331,y+4,17,15,BG,INK,editable&&line.quantity>1?()->changeCart(index,-1):null);
            centered(Integer.toString(line.quantity),349,y+7,22,INK);
            button("+",372,y+4,17,15,BG,INK,editable&&line.quantity<MAX_QUANTITY?()->changeCart(index,1):null);
            button("X",405,y+4,20,15,0xffffe1df,0xffa32f26,editable?()->removeCart(index):null);
        }
        if(cart.isEmpty())label(tr("cart.empty"),12,72,416,MUTED);
        if(cart.size()>CART_ROWS){
            rect(433,55,2,148,BORDER);rect(433,55+cartScroll*130/Math.max(1,cart.size()-CART_ROWS),2,18,ORANGE);
        }
        long total=cartPrice();
        label(tr("cart.total")+": "+(total<0?(cart.isEmpty()?money(0):"—"):money(total)),9,205,250,INK);
        String message=!cart.isEmpty()&&total<0?tr("CART_INVALID"):total>balance?tr("INSUFFICIENT"):status();
        label(message,9,221,246,MUTED);
        boolean can=editable&&nonce!=null&&total>0&&total<=balance;
        button(tr("cart.checkout"),265,205,165,25,can?ORANGE:0xffcccccc,WHITE,can?this::checkout:null);
    }
    private String configChassis="";
    private final String[] configParts=new String[ServerSpec.COUNT];
    private int configSlot=-1,configLeft,configRight,configCount=1;
    private boolean configAssembly;
    private long assemblyFee;
    private void configurator(){
        release();page="configurator";focus="";
        for(int i=0;i<configParts.length;i++)if(configParts[i]==null)configParts[i]="none";
    }
    private void resetConfiguration(String chassis){
        configChassis=chassis;Arrays.fill(configParts,"none");configSlot=chassis.isEmpty()?-1:ServerSpec.BOARD;configLeft=configRight=0;
    }
    private OdnsRules.Configuration configuration(){
        try{return new OdnsRules.Configuration(configChassis,configParts);}catch(IllegalArgumentException ex){return null;}
    }
    private List<Integer> configSlots(OdnsRules.Configuration c){
        List<Integer> slots=new ArrayList<>();slots.add(-1);
        if(c==null)return slots;
        slots.add(ServerSpec.BOARD);
        if(c.parts[ServerSpec.BOARD]==0)return slots;
        int[] order=new int[ServerSpec.COUNT-1];int at=0;order[at++]=ServerSpec.CPU;order[at++]=ServerSpec.CPU2;
        for(int i=ServerSpec.RAM;i<ServerSpec.CPU2;i++)order[at++]=i;
        for(int i=ServerSpec.CPU_COOLER;i<ServerSpec.COUNT;i++)order[at++]=i;
        for(int slot:order)if(c.parts[slot]!=0||ServerSpec.slotAvailable(c.chassis,c.parts,slot))slots.add(slot);
        return slots;
    }
    private String configSlotName(int slot){
        if(slot<0)return tr("config.chassis");
        if(slot==ServerSpec.BOARD)return tr("config.board");
        if(slot==ServerSpec.CPU||slot==ServerSpec.CPU2)return "CPU "+(slot==ServerSpec.CPU?1:2);
        int start=ServerSpec.first(slot);
        String group=start==ServerSpec.RAM?"ram":start==ServerSpec.SATA?"sata":start==ServerSpec.NVME?"nvme":start==ServerSpec.PCIE?"pcie":start==ServerSpec.PSU?"psu":start==ServerSpec.CPU_COOLER?"cpu_cooler":start==ServerSpec.GPU_COOLER?"gpu_cooler":"fan";
        return tr("config."+group)+" "+(slot-start+1);
    }
    private List<Product> configCandidates(OdnsRules.Configuration c){
        List<Product> out=new ArrayList<>();
        for(Product p:products.values()){
            if(configSlot<0){if("chassis".equals(p.category))out.add(p);continue;}
            if(c==null||!"parts".equals(p.group))continue;
            Part part=Part.byId(p.id);
            int[] current=c.parts;
            if(configSlot==ServerSpec.BOARD)current=new int[ServerSpec.COUNT];
            if(OdnsRules.Configuration.canSelect(c.chassis,current,configSlot,part))out.add(p);
        }
        out.sort(Comparator.comparingLong(p->p.price));return out;
    }
    private void selectConfig(Product p){
        if(configSlot<0){if(!configChassis.equals(p.id))resetConfiguration(p.id);return;}
        if(configSlot==ServerSpec.BOARD&&!p.id.equals(configParts[configSlot]))Arrays.fill(configParts,"none");
        // Replacing a CPU/GPU may invalidate a dedicated cooler; remove its old attachment.
        int linked=ServerSpec.linkedCoolingSlot(configSlot);
        if(linked>=0&&!p.id.equals(configParts[configSlot]))configParts[linked]="none";
        configParts[configSlot]=p.id;
        if(configSlot==ServerSpec.BOARD)configSlot=ServerSpec.CPU;
        configRight=0;
    }
    private void clearConfigSlot(){
        if(configSlot<0){resetConfiguration("");return;}
        if(configSlot==ServerSpec.BOARD){Arrays.fill(configParts,"none");return;}
        configParts[configSlot]="none";int linked=ServerSpec.linkedCoolingSlot(configSlot);
        if(linked>=0)configParts[linked]="none";
    }
    private long configCost(boolean assembled,int count){
        try{return OdnsRules.Configuration.cost(products,configChassis,configParts,assemblyFee,assembled,count);}
        catch(IllegalArgumentException|ArithmeticException ex){return -1;}
    }
    private void addConfiguration(){
        addCart(new CartLine(configChassis,configCount,configAssembly,configParts));
    }
    private void configStat(String key,String value,int y,int color){
        label(tr("config.stat."+key),10,y,74,MUTED);
        String v=mc.fontRenderer.trimStringToWidth(value,62);
        label(v,147-mc.fontRenderer.getStringWidth(v),y,62,color);
    }
    private void drawConfigStats(OdnsRules.Configuration c){
        label(tr("config.stats"),10,40,137,INK);
        if(c==null){
            label(tr("config.choose_chassis"),10,54,137,0xffae7200);
            return;
        }
        int[] p=c.parts,storage=ServerSpec.storageGB(p);
        int network=ServerSpec.nic(p),max=ServerSpec.maxInputWatts(p),idle=ServerSpec.idleInputWatts(p);
        ThermalProfile thermal=ServerSpec.thermalProfile(c.chassis,p);
        int board=p[ServerSpec.BOARD],fans=0,cpus=0;
        if(p[ServerSpec.CPU]!=0)cpus++;if(p[ServerSpec.CPU2]!=0)cpus++;
        for(int i=ServerSpec.FAN;i<ServerSpec.COUNT;i++)if(p[i]!=0)fans++;
        configStat("size",c.chassis.units+"U",51,INK);
        configStat("cpu",cpus+" / "+c.chassis.maxSockets(),61,INK);
        configStat("cores",Integer.toString(ServerSpec.cpuCores(p)),71,INK);
        configStat("gpu",Integer.toString(ServerSpec.gpuTotal(p)),81,INK);
        configStat("vram",ServerSpec.vram(p)+" GB",91,INK);
        configStat("ram",ServerSpec.ramGB(p)+" GB",101,INK);
        configStat("ram_clock",ServerSpec.ramClock(p)+" MHz",111,INK);
        configStat("nvme",storage[0]+" GB",121,INK);
        configStat("ssd",storage[1]+" GB",131,INK);
        configStat("hdd",storage[2]+" GB",141,INK);
        configStat("lan",network+" Mb/s",151,network>0?INK:0xffae7200);
        configStat("psu",ServerSpec.psu(p)+" W",161,INK);
        configStat("load",ServerSpec.drawWatts(p)+" W",171,INK);
        configStat("input",(idle<0?"—":Integer.toString(idle))+"/"+(max<0?"—":Integer.toString(max))+" W",181,max<0?0xffae7200:INK);
        configStat("fans",fans+"/"+c.chassis.fanSlots(),191,INK);
        // Keep the remaining two thermal figures visible in the selected chassis/cooling summary.
        // The cooling values are nominal, not a promise of safe temperature in a rack.
        String thermalText=String.format(Locale.ROOT,"%.1f W/K | %d W",thermal.airConductance,thermal.liquidRatedWatts);
        label(thermalText,10,201,137,MUTED);
        int warningColor=0xffae7200;
        String warning=c.compatible()?tr("config.state"+c.state()):tr("config.state"+ServerSpec.INVALID);
        if(c.compatible()&&c.state()==ServerSpec.READY&&!c.hasNetwork())warning=tr("config.no_nic");
        else if(c.ready()&&max<0)warning=tr("config.psu_limit");
        label(warning,10,211,137,c.ready()&&max>=0?DEAL:warningColor);
        if(!c.hasNetwork()&&c.state()!=ServerSpec.READY)label(tr("config.no_nic"),10,221,137,warningColor);
        else if(c.ready()&&max<0)label(tr("config.state0"),10,221,137,MUTED);
        else label(status(),10,221,137,MUTED);
    }
    private void drawConfigurator(){
        OdnsRules.Configuration c=configuration();
        List<Integer> slots=configSlots(c);
        if(!slots.contains(configSlot)){configSlot=slots.get(slots.size()-1);configRight=0;}
        List<Product> candidates=configCandidates(c);
        configLeft=clamp(configLeft,slots.size()-CONFIG_SLOTS);configRight=clamp(configRight,candidates.size()-CONFIG_CANDIDATES);
        LaptopShell.Rect stats=LaptopShell.ConfigLayout.STATS,build=LaptopShell.ConfigLayout.BUILD,parts=LaptopShell.ConfigLayout.PARTS;
        int top=LaptopShell.ConfigLayout.LIST_TOP,step=LaptopShell.ConfigLayout.SLOT_STEP,partStep=LaptopShell.ConfigLayout.PART_STEP;
        for(LaptopShell.Rect r:new LaptopShell.Rect[]{stats,build,parts})round(r.x,r.y,r.w,r.h,WHITE);
        drawConfigStats(c);
        label(tr("config.build"),159,40,125,INK);
        label(tr("config.pick"),296,40,134,INK);
        for(int i=configLeft;i<Math.min(slots.size(),configLeft+CONFIG_SLOTS);i++){
            int slot=slots.get(i),y=top+(i-configLeft)*step;String id=slot<0?configChassis:configParts[slot];
            Product chosen=products.get(id);
            round(158,y,125,step-1,slot==configSlot?0xffffe6cb:BG);
            if(chosen!=null)icon(chosen,160,y+1,14);
            label(configSlotName(slot),176,y+1,105,INK);
            label(chosen==null?"—":name(chosen),176,y+9,105,MUTED);
            hit(158,y,125,step-1,()->{configSlot=slot;configRight=0;});
        }
        for(int i=configRight;i<Math.min(candidates.size(),configRight+CONFIG_CANDIDATES);i++){
            Product p=candidates.get(i);int y=top+(i-configRight)*partStep;
            boolean selected=p.id.equals(configSlot<0?configChassis:configParts[configSlot]);
            round(295,y,134,partStep-1,selected?0xffffe6cb:BG);icon(p,297,y+1,16);
            label(name(p),315,y+1,112,INK);label(money(p.price),315,y+10,112,p.discounted()?DEAL:MUTED);
            hit(295,y,134,partStep-1,()->selectConfig(p));
        }
        if(candidates.isEmpty())label(tr("config.no_parts"),296,62,134,MUTED);
        if(slots.size()>CONFIG_SLOTS){int h=CONFIG_SLOTS*step;rect(284,top,2,h,BORDER);rect(284,top+configLeft*(h-16)/Math.max(1,slots.size()-CONFIG_SLOTS),2,16,ORANGE);}
        if(candidates.size()>CONFIG_CANDIDATES){int h=CONFIG_CANDIDATES*partStep;rect(430,top,2,h,BORDER);rect(430,top+configRight*(h-16)/Math.max(1,candidates.size()-CONFIG_CANDIDATES),2,16,ORANGE);}
        int clearY=LaptopShell.ConfigLayout.CLEAR_Y;
        button(tr("config.clear_short"),158,clearY,61,13,BG,INK,this::clearConfigSlot);
        button(tr("config.reset_short"),222,clearY,62,13,BG,INK,()->resetConfiguration(""));
        long total=configCost(configAssembly,configCount),unit=configCost(false,1);
        label(tr("config.parts_price")+": "+(unit<0?"—":EconomyStore.formatNC(unit)),296,167,134,INK);
        button((configAssembly?"[x] ":"[ ] ")+tr("config.assemble_short")+" +"+EconomyStore.formatNC(assemblyFee),295,178,134,13,BG,INK,()->configAssembly=!configAssembly);
        button("-",296,193,15,12,BG,INK,()->configCount=Math.max(1,configCount-1));
        centered("x"+configCount,312,195,37,INK);
        button("+",350,193,15,12,BG,INK,()->configCount=Math.min(MAX_QUANTITY,configCount+1));
        label(tr("cart.total")+": "+(total<0?"—":money(total)),296,206,134,INK);
        boolean can=c!=null&&c.compatible()&&(!configAssembly||c.ready())&&total>0&&cartEditable();
        button(tr("cart.add"),295,LaptopShell.ConfigLayout.ORDER_Y,134,14,can?ORANGE:0xffcccccc,WHITE,can?this::addConfiguration:null);
    }
    OdnsView(LaptopMenu menu){this.menu=menu;loadNames("en_us",english);loadNames("ru_ru",russian);}
    private void loadNames(String lang,Properties p){
        try(InputStream in=OdnsView.class.getResourceAsStream("/assets/odc/lang/"+lang+".lang")){
            if(in!=null)p.load(new InputStreamReader(in,"UTF-8"));
        }catch(IOException ignored){}
    }
    private static String tr(String key){return I18n.format("gui.odc.odns."+key);}
    private static String money(long amount){return EconomyStore.formatNC(amount)+" NC";}
    private static void rect(int x,int y,int w,int h,int color){if(w>0&&h>0)Gui.drawRect(x,y,x+w,y+h,color);}
    private static void round(int x,int y,int w,int h,int c){rect(x+2,y,w-4,h,c);rect(x,y+2,w,h-4,c);rect(x+1,y+1,w-2,h-2,c);}
    private void label(String text,int x,int y,int w,int c){if(w>0)mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(text,w),x,y,c);}
    private void centered(String text,int x,int y,int w,int c){String s=mc.fontRenderer.trimStringToWidth(text,w-4);label(s,x+(w-mc.fontRenderer.getStringWidth(s))/2,y,w,c);}
    private static final class Hit {
        final int x,y,w,h;final Runnable action;
        Hit(int x,int y,int w,int h,Runnable a){this.x=x;this.y=y;this.w=w;this.h=h;action=a;}
        boolean hit(int a,int b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    private void hit(int x,int y,int w,int h,Runnable a){hits.add(new Hit(x,y,w,h,a));}
    private void button(String text,int x,int y,int w,int h,int bg,int fg,Runnable a){
        round(x,y,w,h,bg);centered(text,x,y+(h-8)/2,w,fg);if(a!=null)hit(x,y,w,h,a);
    }
    private void headerButton(String text,LaptopShell.Rect r,Runnable action){
        button(text,r.x,r.y,r.w,r.h,ORANGE,WHITE,action);
    }
    private void field(String value,String hint,String key,int x,int y,int w){
        round(x,y,w,16,focus.equals(key)?0xffffe1bb:BORDER);round(x+1,y+1,w-2,14,WHITE);
        label(value.isEmpty()?hint:value,x+4,y+4,w-8,value.isEmpty()?MUTED:INK);
        hit(x,y,w,16,()->focus=key);
    }
    void open(){pending=true;pendingUntil=clock()+200;nonce=null;nextRefresh=Long.MAX_VALUE;send(0,checkoutToken,"",0,0);}
    void close(){release();send(2,null,"",0,0);nonce=null;focus="";pending=false;nextRefresh=Long.MAX_VALUE;}
    private void send(int action,UUID token,String item,int qty,long quote){OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,action,token,item,qty,quote));}
    void update(NBTTagCompound tag){
        pending=false;nonce=tag.hasUniqueId("Nonce")?tag.getUniqueId("Nonce"):null;
        if(tag.hasKey("CartState",10)){
            NBTTagCompound state=tag.getCompoundTag("CartState");
            try{
                List<CartLine> saved=OdnsCart.readLines(state);
                if(!state.hasUniqueId("Revision"))throw new IllegalArgumentException("Missing revision");
                cart.clear();cart.addAll(saved);cartRevision=state.getUniqueId("Revision");cartLoaded=true;cartLocked=state.getBoolean("Locked");
                if(!cartLocked)checkoutToken=null;
                cartScroll=clamp(cartScroll,cart.size()-CART_ROWS);
            }catch(IllegalArgumentException ex){cartLoaded=false;}
        }
        if(tag.getBoolean("CartOnly")){
            result=tag.getString("Result");
            nextRefresh=Math.min(nextRefresh,clock()+200);
            return;
        }
        if(tag.hasKey("Balance"))balance=tag.getLong("Balance");if(tag.hasKey("PriceMultiplier"))priceMultiplier=tag.getString("PriceMultiplier");result=tag.getString("Result");
        if(tag.hasKey("StarterClaimed"))starterClaimed=tag.getBoolean("StarterClaimed");
        if(tag.hasKey("AssemblyFee"))assemblyFee=tag.getLong("AssemblyFee");
        if(tag.hasKey("PromoRefresh")){
            long until=tag.getLong("PromoRefresh");nextRefresh=clock()+Math.min(600L,Math.max(1L,until));
            promoCategory=tag.getString("PromoCategory");promoCategoryPercent=tag.getInteger("PromoCategoryPercent");
            promoItem=tag.getString("PromoItem");promoItemPercent=tag.getInteger("PromoItemPercent");
            itemExpires=clock()+tag.getLong("PromoItemRemaining");
        }else nextRefresh=clock()+200;
        if(checkoutToken!=null||cartLocked||!cartLoaded)nextRefresh=Math.min(nextRefresh,clock()+200);
        if(tag.hasKey("Products")){
            products.clear();names.clear();labels.clear();icons.clear();
            NBTTagList list=tag.getTagList("Products",10);
            for(int i=0;i<Math.min(1024,list.tagCount());i++){
                Product p=OdnsMarket.decode(list.getCompoundTagAt(i));products.put(p.id,p);
                ItemStack stack=OdnsMarket.stack(p.itemId(),p.metadata,1);icons.put(p.id,stack);
                String key=stack.getTranslationKey()+".name",display=p.prebuilt()?p.name:stack.getDisplayName();
                labels.put(p.id,display);names.put(p.id,display+" "+english.getProperty(key,"")+" "+russian.getProperty(key,""));
            }
            featured.clear();
            List<Product> highlights=new ArrayList<>(products.values());
            highlights.sort(Comparator.comparingInt((Product p)->p.id.equals(promoItem)?0:p.categoryDiscount>0?1:2).thenComparing(p->p.id));
            for(int i=0;i<Math.min(6,highlights.size());i++)featured.add(highlights.get(i).id);
            if(selected!=null)selected=products.get(selected.id);
            if(selected==null&&page.equals("product"))page=previous;
            rebuildFacets();refresh();
        }
    }
    private String name(Product p){return labels.getOrDefault(p.id,p.name);}
    private void icon(Product p,int x,int y,int size){
        ItemStack stack=icons.get(p.id);if(stack==null)return;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x,y,0);GlStateManager.scale(size/16f,size/16f,1);
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack,0,0);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();GlStateManager.disableLighting();GlStateManager.color(1,1,1,1);
    }
    private Set<String> groups(){return catalogGroups(products.values());}
    private Set<String> categories(String g){return catalogCategories(products.values(),g);}
    private void home(){release();page="home";focus="";}
    private void catalogue(){release();page="catalog";focus="";catalogScroll=0;if(!groups().contains(group))group=groups().iterator().next();}
    private void category(String c){category=c;page="list";filter.clear();search="";sort=PRICE_ASC;scroll=filterScroll=0;focus="";rebuildFacets();refresh();}
    private void search(){category="";page="list";filter.clear();scroll=filterScroll=0;rebuildFacets();refresh();}
    private void product(Product p){selected=p;previous=page;page="product";quantity="1";detailScroll=0;focus="";}
    private void back(){release();focus="";if(page.equals("product"))page=previous;else if(page.equals("list"))catalogue();else if(page.equals("cart"))page=cartBack.equals("cart")?"home":cartBack;else home();}
    private void refresh(){results=OdnsRules.query(products.values(),category,search,names,filter,sort);scroll=productOffset(scroll,results.size());}
    private void rebuildFacets(){
        release();numericFacets.clear();filterRows.clear();
        Map<String,SortedSet<String>> facets=new LinkedHashMap<>();
        for(String key:filterKeys(category))facets.put(key,new TreeSet<>());
        for(Product p:products.values())if(category.isEmpty()||category.equals(p.category)){
            for(Map.Entry<String,SortedSet<String>> e:facets.entrySet()){
                String value=p.value(e.getKey());if(value!=null&&!value.isEmpty())e.getValue().add(value);
            }
        }
        Set<String> choices=new HashSet<>();
        for(Map.Entry<String,SortedSet<String>> e:facets.entrySet()){
            String key=e.getKey();SortedSet<String> values=e.getValue();
            if(values.size()<2)continue; // a constant does not help narrow the catalogue
            if(values.stream().allMatch(v->number(v)!=null)){
                NumericFacet facet=new NumericFacet(key,values);numericFacets.put(key,facet);
                if(filter.ranges.containsKey(key)){int[] b=facet.bounds(filter);facet.set(filter,b[0],b[1]);}
                filterRows.add(new FilterRow(key,"",1));
            }else{
                choices.add(key);filterRows.add(new FilterRow(key,"",0));
                for(String value:values)filterRows.add(new FilterRow(key,value,2));
                Set<String> active=filter.choices.get(key);if(active!=null){active.retainAll(values);if(active.isEmpty())filter.choices.remove(key);}
            }
        }
        filter.ranges.keySet().retainAll(numericFacets.keySet());filter.choices.keySet().retainAll(choices);
        filterScroll=clamp(filterScroll,maxFilterScroll());
        if(focus.startsWith("range:")&&!numericFacets.containsKey(focus.split(":")[1]))focus="";
    }
    private static final class FilterRow{
        final String key,value;final int type;FilterRow(String k,String v,int t){key=k;value=v;type=t;}
        int height(){return type==1?30:13;}
    }
    private int maxFilterScroll(){
        int h=0,i=filterRows.size();while(i>0&&h+filterRows.get(i-1).height()<=FILTER_BOTTOM-FILTER_TOP)h+=filterRows.get(--i).height();
        return i;
    }
    private String shortSpec(String key){
        String shortKey="gui.odc.odns.filter."+key;return I18n.hasKey(shortKey)?I18n.format(shortKey):tr("spec."+key);
    }
    private String displayValue(String key,String value){
        if(key.equals("chassisItem")||key.matches("slot[0-9]+"))return OdnsMarket.stack(value,0,1).getDisplayName();
        if("liquid".equals(key))return tr("value."+value);
        if("socket".equals(key))return Part.socketName(value);
        if("ddr".equals(key))return Part.memoryName(value);
        return value;
    }
    private String specLabel(String k){return k.matches("slot[0-9]+")?tr("spec.component")+" "+(Integer.parseInt(k.substring(4))+1):tr("spec."+k);}
    private String spec(String k,String v){return specLabel(k)+": "+displayValue(k,v);}
    private String status(){if(pending)return tr("loading");if(checkoutToken!=null||cartLocked)return tr("CHECKOUT_VERIFY");if(result.startsWith("DROPPED:"))return tr("DROPPED")+" "+result.substring(8);return tr(result.isEmpty()?"READY":result);}
    private String sale(Product p){
        if(p.itemDiscount>0&&p.categoryDiscount>0)return "-"+p.categoryDiscount+"% / -"+p.itemDiscount+"%";
        return "-"+Math.max(p.categoryDiscount,p.itemDiscount)+"%";
    }
    void draw(int mx,int my){
        if(pending&&clock()>=pendingUntil)open();
        else if(!pending&&clock()>=nextRefresh)open();
        hits.clear();rect(0,0,440,LaptopShell.APP_BOTTOM,BG);rect(0,0,440,33,WHITE);
        headerButton("\u00a7lODNS",LaptopShell.MARKET_HOME,this::home);
        headerButton(tr("catalog"),LaptopShell.MARKET_CATALOG,this::catalogue);
        headerButton(tr("config.tab"),LaptopShell.MARKET_CONFIG,this::configurator);
        LaptopShell.Rect searchBox=LaptopShell.MARKET_SEARCH,bankBox=LaptopShell.MARKET_BALANCE;
        field(search,tr("search"),"search",searchBox.x,searchBox.y,searchBox.w);
        label(EconomyStore.formatNC(balance),bankBox.x,bankBox.y,bankBox.w,INK);
        cartIcon();
        if(products.isEmpty()){
            label(status(),12,46,410,INK);button(tr("refresh"),12,66,90,20,ORANGE,WHITE,this::open);return;
        }
        if(page.equals("home"))drawHome();
        else if(page.equals("catalog"))drawCatalog();
        else if(page.equals("list"))drawList();
        else if(page.equals("configurator"))drawConfigurator();
        else if(page.equals("cart"))drawCart();
        else if(selected!=null)drawProduct();
    }
    private void drawHome(){
        round(9,40,422,32,0xffffedda);
        label("\u00a7lODNS Market",17,47,180,0xffa25100);label("×"+priceMultiplier,225,47,196,0xffa25100);label(promoCategoryPercent>0?tr("daily_deal")+": "+tr("cat."+promoCategory)+" -"+promoCategoryPercent+"%":tr("tagline"),17,59,398,promoCategoryPercent>0?DEAL:MUTED);
        if(promoCategoryPercent>0)hit(9,53,422,19,()->category(promoCategory));
        int x=10;
        for(String g:groups()){
            final String v=g;button(tr("group."+g),x,79,65,16,WHITE,INK,()->{group=v;catalogue();});x+=70;
        }
        label(promoItemPercent>0?tr("flash_deal")+" -"+promoItemPercent+"%  ·  "+tr("remaining")+" "+Math.max(0,(itemExpires-clock()+999)/1000)+" h":tr("featured"),10,104,420,promoItemPercent>0?DEAL:INK);
        int i=0;for(String id:featured){Product p=products.get(id);if(p==null)continue;
            int xx=10+(i%3)*140,yy=118+(i/3)*44;round(xx,yy,136,41,WHITE);icon(p,xx+4,yy+4,31);
            label(name(p),xx+39,yy+5,93,INK);label(money(p.price),xx+39,yy+22,93,p.discounted()?DEAL:INK);if(p.discounted())label(sale(p),xx+39,yy+31,93,DEAL);
            hit(xx,yy,136,41,()->product(p));i++;
        }
    }
    private void drawCatalog(){
        label(tr("catalog"),10,39,420,INK);
        int y=53;
        for(String g:groups()){
            final String v=g;button(tr("group."+g),10,y,112,17,g.equals(group)?0xffffe6cb:WHITE,INK,()->{
                group=v;catalogScroll=0;
                if(PREBUILT_GROUP.equals(v))category(PREBUILT_GROUP);
            });y+=21;
        }
        round(130,53,301,LaptopShell.APP_BOTTOM-62,WHITE);label(tr("group."+group),139,61,287,INK);
        List<String> cats=new ArrayList<>(categories(group));
        catalogScroll=clamp(catalogScroll,cats.size()-CATALOG_PAGE);
        int end=Math.min(cats.size(),catalogScroll+CATALOG_PAGE);
        for(int i=catalogScroll;i<end;i++){
            String cat=cats.get(i);int yy=76+((i-catalogScroll)%CATALOG_ROWS)*21,xx=139+((i-catalogScroll)/CATALOG_ROWS)*143;
            long count=products.values().stream().filter(p->cat.equals(p.category)).count();
            String title=tr("cat."+cat);
            boolean sale=cat.equals(promoCategory)&&promoCategoryPercent>0;
            String suffix=sale?" -"+promoCategoryPercent+"%":" ("+count+")";
            // Keep the full category name when a long translated label leaves no room for a count.
            String caption=mc.fontRenderer.getStringWidth(title+suffix)<=133?title+suffix:title;
            button(caption,xx,yy,137,16,BG,sale?DEAL:INK,()->category(cat));
        }
    }
    private void drawList(){
        label(tr("catalog")+" > "+(category.isEmpty()?tr("all"):tr("cat."+category)),10,36,420,MUTED);
        if(PREBUILT_GROUP.equals(category)){
            String caption=result.startsWith("STARTER_")?tr(result):tr(starterClaimed?"STARTER_CLAIMED":"starter");
            button(caption,10,44,246,16,starterClaimed?WHITE:0xffffe6cb,INK,
                !pending&&!starterClaimed&&nonce!=null?this::claimStarter:null);
        }else label((category.isEmpty()?tr("all"):tr("cat."+category))+"  ("+results.size()+")",10,48,236,INK);
        button(tr("sort."+sort),265,44,164,16,WHITE,BLUE,()->{sort=sort==PRICE_ASC?PRICE_DESC:PRICE_ASC;scroll=0;refresh();});
        round(9,LIST_TOP,130,LaptopShell.APP_BOTTOM-LIST_TOP-5,WHITE);
        button(tr("reset"),14,69,120,15,BG,BLUE,()->{filter.clear();focus="";scroll=0;refresh();});
        int yy=FILTER_TOP;
        for(int i=filterScroll;i<filterRows.size();i++){
            FilterRow r=filterRows.get(i);if(yy+r.height()>FILTER_BOTTOM)break;
            if(r.type==0)label(shortSpec(r.key),15,yy+2,112,INK);
            else if(r.type==1)drawRange(numericFacets.get(r.key),yy);
            else{
                boolean checked=filter.choices.getOrDefault(r.key,Collections.emptySet()).contains(r.value);
                label((checked?"[x] ":"[ ] ")+displayValue(r.key,r.value),15,yy+2,112,checked?ORANGE:INK);
                hit(14,yy,115,r.height(),()->{filter.toggle(r.key,r.value);scroll=0;refresh();});
            }
            yy+=r.height();
        }
        if(maxFilterScroll()>0){
            int h=FILTER_BOTTOM-FILTER_TOP,thumb=Math.max(9,h/(maxFilterScroll()+1));
            rect(133,FILTER_TOP,3,h,BORDER);rect(133,FILTER_TOP+(h-thumb)*filterScroll/maxFilterScroll(),3,thumb,0xffa4b8c5);
        }
        for(int i=scroll;i<Math.min(results.size(),scroll+VISIBLE_PRODUCTS);i++){
            Product p=results.get(i);int y=LIST_TOP+(i-scroll)*CARD_STEP;
            round(CARD_X,y,288,CARD_HEIGHT,WHITE);icon(p,CARD_X+3,y+2,23);
            label(name(p),CARD_X+29,y+3,165,INK);
            label(money(p.price),337,y+3,91,p.discounted()?DEAL:INK);
            String summary=cardSummary(p);label(p.discounted()?sale(p)+"  "+summary:summary,CARD_X+29,y+15,250,p.discounted()?DEAL:MUTED);
            hit(CARD_X,y,288,CARD_HEIGHT,()->product(p));
        }
        if(results.isEmpty())label(tr("empty"),153,82,260,MUTED);
        if(results.size()>VISIBLE_PRODUCTS){
            int h=VISIBLE_PRODUCTS*CARD_STEP-2,thumb=Math.max(8,h*VISIBLE_PRODUCTS/results.size());
            rect(434,LIST_TOP,3,h,BORDER);rect(434,LIST_TOP+(h-thumb)*scroll/(results.size()-VISIBLE_PRODUCTS),3,thumb,0xffa4b8c5);
        }
    }
    private String cardSummary(Product p){
        List<String> parts=new ArrayList<>();
        for(String key:filterKeys(p.category)){
            if("price".equals(key))continue;String value=p.value(key);if(value==null)continue;
            parts.add(shortSpec(key)+" "+displayValue(key,value));if(parts.size()==3)break;
        }
        return parts.isEmpty()?tr("details")+" >":String.join(" · ",parts);
    }
    private void drawRange(NumericFacet facet,int y){
        int[] b=facet.bounds(filter);int a=facet.position(b[0],TRACK_X,TRACK_WIDTH),z=facet.position(b[1],TRACK_X,TRACK_WIDTH);
        label(shortSpec(facet.key),15,y+1,113,INK);
        String low=facet.text(b[0]),high=facet.text(b[1]);
        label(low,15,y+11,54,MUTED);label(high,128-Math.min(54,mc.fontRenderer.getStringWidth(high)),y+11,54,MUTED);
        rect(TRACK_X,y+23,TRACK_WIDTH+1,2,BORDER);rect(a,y+23,z-a+1,2,ORANGE);
        boolean active=focus.startsWith("range:"+facet.key+":");
        round(a-3,y+20,7,8,active&&focus.endsWith(":0")?BLUE:0xff9d5900);
        round(z-3,y+20,7,8,active&&focus.endsWith(":1")?BLUE:0xff9d5900);
        hit(14,y+19,115,11,()->{
            int[] current=facet.bounds(filter);dragFacet=facet;dragHandle=facet.handle(clickX,TRACK_X,TRACK_WIDTH,current[0],current[1]);
            focus="range:"+facet.key+":"+dragHandle;drag(clickX);
        });
    }
    void drag(int x){
        if(dragFacet==null||!page.equals("list"))return;
        int index=dragFacet.indexAt(x,TRACK_X,TRACK_WIDTH);
        int[] old=dragFacet.bounds(filter);dragFacet.move(filter,dragHandle,index);
        if(!Arrays.equals(old,dragFacet.bounds(filter))){scroll=0;refresh();}
    }
    void release(){dragFacet=null;}
    private void drawProduct(){
        Product p=selected;
        button("<",10,36,19,15,WHITE,BLUE,this::back);label(tr("catalog")+" > "+tr("cat."+p.category),34,39,390,MUTED);
        round(9,54,422,88,WHITE);icon(p,18,62,64);
        label(name(p),93,60,230,INK);
        int i=0;for(Map.Entry<String,String> s:p.specs.entrySet()){if(i>=4)break;label(spec(s.getKey(),s.getValue()),93,74+i*11,213,MUTED);i++;}
        label(money(p.price),315,59,110,p.discounted()?DEAL:INK);
        if(p.discounted())label(sale(p)+"  "+money(p.regularPrice),93,119,215,DEAL);
        button("-",315,72,18,16,BG,INK,()->quantity=Integer.toString(Math.max(1,qty()-1)));
        field(quantity,"1","quantity",335,72,56);
        button("+",394,72,18,16,BG,INK,()->quantity=Integer.toString(Math.min(MAX_QUANTITY,qty()+1)));
        int count=qty();String total="--";try{total=money(OdnsRules.total(p.price,count));}catch(RuntimeException ignored){}
        label(total,315,91,110,INK);
        boolean can=cartEditable()&&count>=1&&count<=MAX_QUANTITY;
        button(tr("cart.add"),315,103,106,22,can?ORANGE:0xffcccccc,WHITE,can?()->addCart(new CartLine(p.id,count,false,new String[0])):null);
        label(status(),14,130,408,result.equals("OK")?0xff258447:MUTED);
        label(tr("specs"),10,148,420,INK);
        List<Map.Entry<String,String>> specs=new ArrayList<>(p.specs.entrySet());
        round(9,160,422,LaptopShell.APP_BOTTOM-164,WHITE);
        for(int j=detailScroll;j<Math.min(specs.size(),detailScroll+DETAIL_ROWS);j++){
            Map.Entry<String,String> e=specs.get(j);int y=164+(j-detailScroll)*11;
            label(specLabel(e.getKey()),16,y,190,MUTED);label(displayValue(e.getKey(),e.getValue()),215,y,205,INK);
        }
        if(specs.isEmpty())label(tr("no_specs"),16,167,400,MUTED);
    }
    private int qty(){try{return Integer.parseInt(quantity);}catch(NumberFormatException e){return 0;}}
    void click(int x,int y){
        release();focus="";clickX=x;if(y<0||y>=LaptopShell.APP_BOTTOM)return;
        for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).hit(x,y)){hits.get(i).action.run();return;}
    }
    void wheel(int x,int y,int sign){
        if(y<36||y>=LaptopShell.APP_BOTTOM||dragFacet!=null)return;
        if(page.equals("cart"))cartScroll=clamp(cartScroll-sign,cart.size()-CART_ROWS);
        else if(page.equals("configurator")){
            int column=LaptopShell.ConfigLayout.scrollColumn(x,y);
            if(column==1)configLeft=clamp(configLeft-sign,configSlots(configuration()).size()-CONFIG_SLOTS);
            else if(column==2)configRight=clamp(configRight-sign,configCandidates(configuration()).size()-CONFIG_CANDIDATES);
        }else if(page.equals("list")){
            if(x<CARD_X)filterScroll=clamp(filterScroll-sign,maxFilterScroll());else scroll=productOffset(scroll-sign,results.size());
        }else if(page.equals("catalog"))catalogScroll=clamp(catalogScroll-sign*CATALOG_ROWS,categories(group).size()-CATALOG_PAGE);
        else if(page.equals("product")&&selected!=null)detailScroll=clamp(detailScroll-sign,selected.specs.size()-DETAIL_ROWS);
    }
    private static int clamp(int value,int max){return Math.max(0,Math.min(Math.max(0,max),value));}
    private static String edit(String s,char c,int k,int max,boolean numeric){
        if(k==Keyboard.KEY_BACK)return s.isEmpty()?s:s.substring(0,s.length()-1);
        if(k==Keyboard.KEY_DELETE)return "";
        if(s.length()<max&&!Character.isISOControl(c)&&(!numeric||c>='0'&&c<='9'||c=='.'))return s+c;
        return s;
    }
    boolean key(char ch,int key){
        if(key==Keyboard.KEY_ESCAPE){if(!focus.isEmpty()){focus="";return true;}if(!page.equals("home")){back();return true;}return false;}
        if(focus.isEmpty())return false;
        if(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER){if(focus.equals("search"))search();focus="";return true;}
        if(focus.equals("search")){search=edit(search,ch,key,64,false);search();}
        else if(focus.equals("quantity"))quantity=edit(quantity,ch,key,2,true).replace(".","");
        else if(focus.startsWith("range:")){
            String[] parts=focus.split(":");int bound=Integer.parseInt(parts[2]);
            NumericFacet facet=numericFacets.get(parts[1]);if(facet!=null){
                int n=facet.bounds(filter)[bound];
                if(key==Keyboard.KEY_LEFT)n--;else if(key==Keyboard.KEY_RIGHT)n++;else if(key==Keyboard.KEY_HOME)n=0;else if(key==Keyboard.KEY_END)n=facet.last();else return true;
                facet.move(filter,bound,n);scroll=0;refresh();
            }
        }
        return true;
    }
}
