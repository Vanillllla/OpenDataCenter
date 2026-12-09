package odc;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.ChatAllowedCharacters;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.input.Keyboard;

/** Laptop-local presentation. Checkout sends quoted lines, never item stacks or account identifiers. */
final class OmazonView {
    enum Page { HOME,CATALOG,DETAIL,CART,CONFIRM,HISTORY,FAVORITES,CATEGORIES }
    final LaptopMenu menu;
    final Minecraft mc=Minecraft.getMinecraft();
    final Map<String,Entry> entries=new LinkedHashMap<>();
    final Map<String,JsonObject> categories=new LinkedHashMap<>();
    final Map<String,Integer> cart=new LinkedHashMap<>();
    Map<String,OmazonPackets.Line> confirmed=new LinkedHashMap<>();
    final List<Entry> filtered=new ArrayList<>();
    final Set<String> mods=new TreeSet<>(),visible=new LinkedHashSet<>();
    final List<Runnable> actions=new ArrayList<>();
    final List<LaptopShell.Rect> bounds=new ArrayList<>();
    NBTTagCompound favorites=new NBTTagCompound(),order=new NBTTagCompound();
    Page page=Page.HOME;
    String category="",mod="",query="",selected="",status="";
    int offset,sort,filter,ticks,historyPage,historyPages,mx,my;
    long balance;UUID nonce,generation,completeGeneration;
    UUID cartRevision=OmazonCart.EMPTY_REVISION;
    int nextPage=-1;
    boolean grid;
    final Map<String,ItemStack> icons=new HashMap<>();
    final Map<String,List<JsonObject>> groups=new HashMap<>();
    boolean focus,dirty=true,loading,buying;
    private static final int QUANTITY_X=323,QUANTITY_WIDTH=42,QUANTITY_HEIGHT=16;
    private String editedItem;
    private GuiTextField quantityField;
    ItemStack hover=ItemStack.EMPTY;
    static final int NAV=0xff232f3e,INK=0xff18222b,WHITE=0xffffffff,GOLD=0xffffd814,PAPER=0xffe9eded;
    OmazonView(LaptopMenu menu){this.menu=menu;}
    static String tr(String key){return I18n.format("gui.odc.omazon."+key);}
    static String money(long milli){return BigDecimal.valueOf(milli,3).stripTrailingZeros().toPlainString();}
    static BigDecimal lineTotal(long unitPrice,int quantity){
        return BigDecimal.valueOf(unitPrice,3).multiply(BigDecimal.valueOf(quantity));
    }
    static int boundedQuantity(int quantity){
        return Math.max(1,Math.min(OmazonCart.MAX_QUANTITY,quantity));
    }
    static String name(JsonObject o,String fallback){
        return name(o,fallback,Minecraft.getMinecraft().getLanguageManager().getCurrentLanguage().getLanguageCode());
    }
    static String name(JsonObject o,String fallback,String lang){
        JsonObject translations=o.getAsJsonObject("translations");
        return translations!=null&&translations.has(lang)?translations.get(lang).getAsString():OmazonCatalog.str(o,"name",fallback);
    }
    static String fold(String s){return s.toLowerCase(Locale.ROOT);}
    static String searchTerm(String query){
        String term=fold(query.trim());
        // A material noun can label an adjective in the game's Russian translation
        // (железо → железный). Keep identifiers, phrases and short words literal.
        if(term.endsWith("о")&&term.length()>=5&&term.matches("[а-яё]+"))return term.substring(0,term.length()-1);
        return term;
    }
    static final class Entry {
        final String id,title,search;final JsonObject json;final Set<String> mods=new LinkedHashSet<>(),paths=new HashSet<>();
        final List<ItemStack> stacks=new ArrayList<>();final List<Integer> counts=new ArrayList<>();NBTTagCompound state;
        Entry(JsonObject o,NBTTagCompound state,Map<String,JsonObject> categories){
            this(o,state,categories,Minecraft.getMinecraft().getLanguageManager().getCurrentLanguage().getLanguageCode(),
                ItemStack::getDisplayName,domain->Loader.instance().getIndexedModList().containsKey(domain)?Loader.instance().getIndexedModList().get(domain).getName():domain);
        }
        Entry(JsonObject o,NBTTagCompound state,Map<String,JsonObject> categories,String lang,
              java.util.function.Function<ItemStack,String> display,java.util.function.Function<String,String> modLabel){
            this.json=o;this.state=state;id=OmazonCatalog.id(o);
            JsonArray parts=o.getAsJsonArray("items");if(parts==null){parts=new JsonArray();parts.add(o);}
            StringBuilder words=new StringBuilder(id);
            for(JsonElement part:parts){
                JsonObject spec=part.getAsJsonObject();ItemStack stack=OmazonCatalog.registry(null).stack(spec);
                stacks.add(stack);counts.add(OmazonCatalog.integer(spec,"count",1,1,65536));
                String item=spec.get("item").getAsString(),domain=item.split(":")[0];
                String modName=modLabel.apply(domain);
                mods.add(modName);words.append(' ').append(display.apply(stack)).append(' ').append(item).append(' ').append(modName);
            }
            title=name(o,display.apply(stacks.get(0)),lang);
            for(String c:OmazonCatalog.strings(o,"categories",64)){
                while(categories.containsKey(c)&&paths.add(c)){
                    JsonObject cat=categories.get(c);words.append(' ').append(name(cat,c,lang));c=OmazonCatalog.str(cat,"parent","");
                }
            }
            search=fold(words+" "+title+" "+OmazonCatalog.str(o,"name",""));
        }
        boolean matches(String q,String category,String mod,int filter){
            return (category.isEmpty()||paths.contains(category))&&(mod.isEmpty()||mods.contains(mod))
                &&(filter==0||filter==1&&stock()!=0||filter==2&&available())&&search.contains(q);
        }
        static Comparator<Entry> ordering(int sort){
            Comparator<Entry> cmp=sort==0?Comparator.comparing(e->fold(e.title)):Comparator.comparingLong(Entry::price);
            return (sort==2?cmp.reversed():cmp).thenComparing(e->e.id);
        }
        long price(){return state.getLong("price");}
        int stock(){return state.getInteger("stock");}
        boolean available(){return stock()!=0&&state.getBoolean("unlocked");}
    }
    void open(){cancelQuantityEdit();page=Page.HOME;offset=0;focus=false;loading=true;nextPage=-1;category="";query="";mod="";buying=false;nonce=null;send(OmazonPackets.OPEN);}
    OmazonPackets.Request request(int action){OmazonPackets.Request r=new OmazonPackets.Request(menu.windowId,action,nonce);
        if(completeGeneration!=null&&(action==OmazonPackets.OPEN||action==OmazonPackets.BUY))r.id=completeGeneration.toString();return r;}
    void send(int action){OmazonPackets.channel.sendToServer(request(action));}
    void update(NBTTagCompound tag){
        if(tag.hasKey("cart",10)){
            cancelQuantityEdit();
            OmazonCart saved=OmazonCart.readState(tag.getCompoundTag("cart"));
            cart.clear();cart.putAll(saved.lines);cartRevision=saved.revision;
        }
        if(tag.getBoolean("cartConflict")){
            status="stale";dirty=true;
            if(page==Page.CONFIRM&&!buying)go(Page.CART);
            return;
        }
        if(tag.hasKey("balance"))balance=tag.getLong("balance");
        if(tag.hasKey("status")){
            status=tag.getString("status");
            if(buying)go(Page.CART);
            buying=false;
            if(status.equals("error"))loading=false;
        }
        if(tag.hasUniqueId("nonce"))nonce=tag.getUniqueId("nonce");
        if(tag.hasUniqueId("generation"))generation=tag.getUniqueId("generation");
        if(tag.getBoolean("reset")){completeGeneration=null;entries.clear();categories.clear();mods.clear();icons.clear();groups.clear();loading=true;}
        if(tag.hasKey("favorites"))favorites=tag.getCompoundTag("favorites");
        if(tag.hasKey("pages")){order=tag.getCompoundTag("order");historyPage=tag.getInteger("page");historyPages=tag.getInteger("pages");}
        NBTTagList rows=tag.getTagList("rows",10);
        for(int i=0;i<rows.tagCount();i++){
            NBTTagCompound row=rows.getCompoundTagAt(i);
            if(!row.hasKey("json")){
                Entry existing=entries.get(row.getString("id"));if(existing!=null)existing.state=row;continue;
            }
            JsonObject json=new JsonParser().parse(row.getString("json")).getAsJsonObject();
            if(row.getBoolean("category")){
                String id=OmazonCatalog.id(json);categories.put(id,json);
                groups.computeIfAbsent(OmazonCatalog.str(json,"parent",""),k->new ArrayList<>()).add(json);
                if(json.has("icon")){
                    JsonObject spec=new JsonObject();if(json.get("icon").isJsonPrimitive())spec.addProperty("item",json.get("icon").getAsString());else spec=json.getAsJsonObject("icon");
                    icons.put(id,OmazonCatalog.registry(null).stack(spec));
                }
            }
            else{Entry e=new Entry(json,row,categories);entries.put(e.id,e);mods.addAll(e.mods);}
        }
        if(tag.hasKey("next")){
            int next=tag.getInteger("next");loading=next>=0;
            nextPage=next;
            if(!loading){
                completeGeneration=generation;
                for(List<JsonObject> group:groups.values())group.sort(Comparator.comparingInt(c->OmazonCatalog.integer(c,"order",0,Integer.MIN_VALUE,Integer.MAX_VALUE)));
            }
        }
        NBTTagList states=tag.getTagList("states",10);
        for(int i=0;i<states.tagCount();i++){
            NBTTagCompound s=states.getCompoundTagAt(i);Entry e=entries.get(s.getString("id"));if(e!=null)e.state=s;
        }
        dirty=true;
    }
    void tick(){
        if(quantityField!=null)quantityField.updateCursorCounter();
        if(nextPage>=0){
            OmazonPackets.Request r=request(OmazonPackets.PAGE);r.index=nextPage;nextPage=-1;OmazonPackets.channel.sendToServer(r);return;
        }
        if(++ticks%60!=0||loading||buying||page==Page.CONFIRM||nonce==null||visible.isEmpty())return;
        OmazonPackets.Request r=request(OmazonPackets.REFRESH);
        for(String id:visible)r.cart.put(id,new OmazonPackets.Line(0,0,0));
        OmazonPackets.channel.sendToServer(r);
    }
    void go(Page next){page=next;offset=0;focus=false;dirty=true;}
    void showCategory(String id){
        category=id;
        query="";
        mod="";
        filter=0;
        go(Page.CATALOG);
    }
    void browseCategories(String parent){
        category=parent;
        go(Page.CATEGORIES);
    }
    void history(int i){go(Page.HISTORY);OmazonPackets.Request r=request(OmazonPackets.HISTORY);r.index=Math.max(i,0);OmazonPackets.channel.sendToServer(r);}
    void favorite(String id){OmazonPackets.Request r=request(OmazonPackets.FAVORITE);r.id=id;OmazonPackets.channel.sendToServer(r);}
    boolean change(String id,int amount){
        if(nonce==null||loading)return false;
        if(!cart.containsKey(id)&&cart.size()>=OmazonCart.MAX_LINES){status="limit";return false;}
        setQuantity(id,cart.getOrDefault(id,0)+amount);
        return true;
    }
    private void setQuantity(String id,int quantity){
        int next=boundedQuantity(quantity);
        if(!Objects.equals(cart.put(id,next),next))saveCart();
    }
    private void editQuantity(String id,int y){
        editedItem=id;
        quantityField=new GuiTextField(0,mc.fontRenderer,QUANTITY_X,y,QUANTITY_WIDTH,QUANTITY_HEIGHT);
        quantityField.setMaxStringLength(Integer.toString(OmazonCart.MAX_QUANTITY).length());
        quantityField.setValidator(value->value.matches("[0-9]*"));
        quantityField.setText(Integer.toString(cart.get(id)));
        quantityField.setFocused(true);
        quantityField.setCursorPositionEnd();
        quantityField.setSelectionPos(0);
    }
    private int cartQuantity(String id){
        if(id.equals(editedItem)&&!quantityField.getText().isEmpty())
            return boundedQuantity(Integer.parseInt(quantityField.getText()));
        return cart.get(id);
    }
    private void cancelQuantityEdit(){
        editedItem=null;
        quantityField=null;
    }
    void finishQuantityEdit(){
        if(quantityField==null)return;
        String id=editedItem;
        int quantity=cartQuantity(id);
        cancelQuantityEdit();
        setQuantity(id,quantity);
    }
    void saveCart(){
        if(nonce==null||loading)return;
        OmazonPackets.Request r=request(OmazonPackets.SAVE_CART);
        r.cartRevision=cartRevision;
        cartRevision=UUID.randomUUID();
        r.id=cartRevision.toString();
        cart.forEach((id,quantity)->r.cart.put(id,new OmazonPackets.Line(quantity,0,0)));
        OmazonPackets.channel.sendToServer(r);
        dirty=true;
    }
    void confirm(){
        if(loading||cart.isEmpty()||nonce==null)return;
        confirmed=new LinkedHashMap<>();for(String id:cart.keySet()){
            Entry e=entries.get(id);if(e==null)return;
            confirmed.put(id,new OmazonPackets.Line(cart.get(id),e.price(),e.stock()));
        }
        go(Page.CONFIRM);
    }
    void buy(){
        if(buying||confirmed.isEmpty())return;
        OmazonPackets.Request r=request(OmazonPackets.BUY);r.cartRevision=cartRevision;r.cart.putAll(confirmed);buying=true;OmazonPackets.channel.sendToServer(r);
    }
    void box(int x,int y,int w,int h,int color){Gui.drawRect(x,y,x+w,y+h,color);}
    void text(String s,int x,int y,int w,int color){mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(s,w),x,y,color);}
    void hit(int x,int y,int w,int h,Runnable fn){bounds.add(new LaptopShell.Rect(x,y,w,h));actions.add(fn);}
    void button(String s,int x,int y,int w,int color,Runnable fn){
        box(x,y,w,16,color);text(s,x+3,y+4,w-6,color==NAV?WHITE:INK);hit(x,y,w,16,fn);
    }
    void item(ItemStack stack,int x,int y){
        RenderHelper.enableGUIStandardItemLighting();mc.getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);RenderHelper.disableStandardItemLighting();
        if(mx>=x&&mx<x+17&&my>=y&&my<y+17)hover=stack;
    }
    void draw(int x,int y){
        mx=x;my=y;hover=ItemStack.EMPTY;actions.clear();bounds.clear();visible.clear();
        box(0,0,440,233,PAPER);box(0,0,440,32,0xff131921);box(0,32,440,21,NAV);
        text("OMazon",8,8,57,WHITE);box(10,20,28,2,GOLD);box(35,18,5,2,GOLD);hit(0,0,64,32,()->go(Page.HOME));
        button(query.isEmpty()?tr("search"):query+(focus?"_":""),66,7,143,WHITE,()->{go(Page.CATALOG);focus=true;});
        text(money(balance)+" NC",215,11,101,WHITE);
        int count=0;for(int n:cart.values())count+=n;
        button(tr("cart")+" "+count,318,7,84,GOLD,()->go(Page.CART));
        button(tr("catalog"),5,34,72,NAV,()->{category="";go(Page.CATALOG);});
        button(tr("categories"),80,34,84,NAV,()->browseCategories(""));
        button(tr("favorites"),166,34,87,NAV,()->go(Page.FAVORITES));
        button(tr("history"),255,34,95,NAV,()->history(0));
        button(tr("refresh"),352,34,82,NAV,this::open);
        if(loading){text(tr("loading")+" "+entries.size(),12,70,410,INK);return;}
        switch(page){
            case DETAIL: detail();break;
            case HISTORY: historyView();break;
            case CATEGORIES: categoryView();break;
            case CART: case CONFIRM: cartView();break;
            default:catalog();
        }
        if(!status.isEmpty()&&!status.equals("ready"))text(tr(status),8,222,422,INK);
    }
    void filterCatalog(){
        if(!dirty)return;
        filtered.clear();
        String q=searchTerm(query);
        for(Entry entry:entries.values()){
            if((page!=Page.FAVORITES||favorites.hasKey(entry.id))&&entry.matches(q,category,mod,filter))filtered.add(entry);
        }
        filtered.sort(Entry.ordering(sort));
        dirty=false;
    }
    void catalog(){
        if(page==Page.CATALOG&&!category.isEmpty()){
            JsonObject current=categories.get(category);
            button("<",6,55,18,WHITE,()->browseCategories(OmazonCatalog.str(current,"parent","")));
            String title=name(current,category);
            if(groups.containsKey(category)){
                button(title,27,55,90,WHITE,()->browseCategories(category));
                button(">",118,55,20,WHITE,()->browseCategories(category));
            }else text(title,27,59,110,INK);
        }else{
            String title=page==Page.HOME?"home":page==Page.FAVORITES?"favorites":"catalog";
            text(tr(title),8,59,130,INK);
        }
        button(tr("sort"+sort),168,55,80,WHITE,()->{sort=(sort+1)%3;dirty=true;offset=0;});
        button(tr("filter"+filter),250,55,86,WHITE,()->{filter=(filter+1)%3;dirty=true;offset=0;});
        button(mod.isEmpty()?tr("mods"):mod,338,55,96,WHITE,()->{List<String> all=new ArrayList<>(mods);all.add("");mod=all.get((all.indexOf(mod)+1)%all.size());dirty=true;offset=0;});
        filterCatalog();
        box(140,55,26,16,WHITE);
        for(int y=59;y<=65;y+=3){
            box(147,y,grid?12:5,2,INK);
            if(!grid)box(154,y,5,2,INK);
        }
        hit(140,55,26,16,()->{grid=!grid;offset=0;});
        clamp(filtered.size(),grid?6:5);
        if(grid&&!filtered.isEmpty()){
            for(int i=offset;i<Math.min(filtered.size(),offset+6);i++){
                Entry e=filtered.get(i);int x=6+(i-offset)%2*216,y=76+(i-offset)/2*46;visible.add(e.id);
                box(x,y,212,43,WHITE);item(e.stacks.get(0),x+4,y+4);text(e.title,x+24,y+4,184,INK);
                text(money(e.price())+" NC",x+5,y+24,86,INK);
                text(!e.state.getBoolean("unlocked")?tr("unavailable"):e.stock()<0?"∞":String.valueOf(e.stock()),x+93,y+24,53,INK);
                hit(x,y,212,18,()->{selected=e.id;go(Page.DETAIL);});
                if(e.available())button("+ "+tr("cart"),x+146,y+21,62,GOLD,()->change(e.id,1));
            }
            return;
        }
        if(filtered.isEmpty())text(tr("empty"),12,92,400,INK);
        for(int i=offset;i<Math.min(filtered.size(),offset+5);i++){
            Entry e=filtered.get(i);int y=75+(i-offset)*28;visible.add(e.id);
            box(6,y,428,26,WHITE);item(e.stacks.get(0),11,y+4);
            text(e.title,34,y+3,171,INK);text(String.join(", ",e.mods),34,y+14,171,0xff626d72);
            text(money(e.price())+" NC",207,y+9,83,INK);
            text(!e.state.getBoolean("unlocked")?tr("unavailable"):e.stock()<0?"∞":String.valueOf(e.stock()),292,y+9,65,INK);
            hit(6,y,354,26,()->{selected=e.id;go(Page.DETAIL);});
            if(e.available())button("+ "+tr("cart"),359,y+5,70,GOLD,()->change(e.id,1));
        }
    }
    void categoryView(){
        button("< "+(category.isEmpty()?tr("home"):name(categories.get(category),category)),7,56,208,WHITE,()->{
            if(category.isEmpty())go(Page.HOME);else{category=OmazonCatalog.str(categories.get(category),"parent","");offset=0;}
        });
        button(tr("show"),220,56,211,GOLD,()->go(Page.CATALOG));
        List<JsonObject> children=groups.getOrDefault(category,Collections.emptyList());
        clamp(children.size(),7);
        for(int i=offset;i<Math.min(children.size(),offset+7);i++){
            JsonObject c=children.get(i);int y=76+(i-offset)*20;
            String id=OmazonCatalog.id(c);
            ItemStack icon=icons.get(id);
            if(icon!=null)item(icon,8,y);
            hit(6,y,22,17,()->showCategory(id));
            button(name(c,id)+"  >",30,y,401,WHITE,()->showCategory(id));
        }
    }
    void detail(){
        Entry e=entries.get(selected);if(e==null)return;visible.add(e.id);
        box(6,56,428,141,WHITE);item(e.stacks.get(0),12,61);text(e.title,35,62,240,INK);text(money(e.price())+" NC",281,62,148,INK);
        List<String> info=new ArrayList<>();info.add(String.join(", ",e.mods));
        String desc=OmazonCatalog.str(e.json,"description","");if(!desc.isEmpty())info.add(desc);
        if(e.state.getLong("pricePeriod")>0){
            long base=e.state.getLong("base");info.add(tr("base")+" "+money(base)+" NC  ("+String.format(Locale.ROOT,"%+.1f",100.0*(e.price()/(double)base-1))+"%)");
            if(OmazonCatalog.number(e.json.getAsJsonObject("dynamicPricing"),"decreasePercent","5").signum()>0)info.add(tr("decay")+" "+remaining(e,"price")+" s");
        }
        if(e.stock()>=0)info.add(tr("supply")+" "+e.stock()+"/"+OmazonCatalog.integer(e.json.getAsJsonObject("stock"),"max",64,1,Integer.MAX_VALUE)+(OmazonCatalog.integer(e.json.getAsJsonObject("stock"),"restockAmount",1,0,Integer.MAX_VALUE)>0?"   "+tr("restock")+" "+remaining(e,"stock")+" s":""));
        if(!e.state.getBoolean("unlocked")){
            JsonObject req=e.json.getAsJsonObject("requirements");
            info.add(tr("locked")+" ("+OmazonCatalog.str(req,"mode","all")+")");info.addAll(OmazonCatalog.strings(req,"advancements",32));
        }
        for(int i=0;i<e.stacks.size();i++)info.add(e.counts.get(i)+" × "+e.stacks.get(i).getDisplayName());
        clamp(info.size(),9);for(int i=offset;i<Math.min(offset+9,info.size());i++)text(info.get(i),12,85+(i-offset)*12,414,INK);
        button("<",7,200,30,WHITE,()->go(Page.CATALOG));
        if(e.available()){
            button(tr("buy"),40,200,102,GOLD,()->{if(change(e.id,1))confirm();});
            button("+ "+tr("cart"),146,200,139,GOLD,()->change(e.id,1));
        }
        button((favorites.hasKey(e.id)?"− ":"+ ")+tr("favorites"),289,200,143,WHITE,()->favorite(e.id));
    }
    long remaining(Entry e,String key){return (e.state.getLong(key+"At")+e.state.getLong(key+"Period")-e.state.getLong("now")+19)/20;}
    void cartView(){
        boolean review=page==Page.CONFIRM;
        text(tr(review?"confirm":"cart"),8,59,300,INK);
        List<String> ids=new ArrayList<>(review?confirmed.keySet():cart.keySet());clamp(ids.size(),5);
        BigDecimal total=BigDecimal.ZERO;
        for(String id:ids){
            Entry e=entries.get(id);if(e==null)continue;
            int quantity=review?confirmed.get(id).quantity:cartQuantity(id);
            total=total.add(lineTotal(review?confirmed.get(id).price:e.price(),quantity));
        }
        for(int i=offset;i<Math.min(offset+5,ids.size());i++){
            String id=ids.get(i);Entry e=entries.get(id);if(e==null)continue;visible.add(id);
            int y=76+(i-offset)*22;
            int quantity=review?confirmed.get(id).quantity:cartQuantity(id);
            long unitPrice=review?confirmed.get(id).price:e.price();
            String subtotal=lineTotal(unitPrice,quantity).stripTrailingZeros().toPlainString()+" NC";
            box(6,y,428,21,WHITE);
            item(e.stacks.get(0),9,y+2);
            text(e.title,31,y+6,117,INK);
            text(subtotal,151,y+6,119,INK);
            if(review)text(tr("quantity")+" "+quantity,275,y+6,150,INK);
            else{
                int fieldY=y+2;
                button("-64",272,fieldY,27,PAPER,()->change(id,-64));
                button("-1",301,fieldY,20,PAPER,()->change(id,-1));
                if(id.equals(editedItem)){
                    quantityField.y=fieldY;
                    quantityField.drawTextBox();
                }else button(Integer.toString(quantity),QUANTITY_X,fieldY,QUANTITY_WIDTH,PAPER,()->editQuantity(id,fieldY));
                button("+1",367,fieldY,20,PAPER,()->change(id,1));
                button("+64",389,fieldY,27,PAPER,()->change(id,64));
                button("×",418,fieldY,14,PAPER,()->{cart.remove(id);saveCart();});
            }
        }
        text(tr("total")+" "+total.stripTrailingZeros().toPlainString()+" NC",8,193,420,INK);
        button(review?tr("back"):tr("clear"),7,204,110,WHITE,()->{if(review)go(Page.CART);else{cart.clear();saveCart();}});
        if(!ids.isEmpty())button(tr(review?"pay":"confirm"),230,204,201,GOLD,()->{if(review)buy();else confirm();});
    }
    void historyView(){
        button("<",7,57,30,WHITE,()->history(historyPage-1));button(">",40,57,30,WHITE,()->history(historyPage+1));
        text(tr("history")+" "+(historyPages==0?0:historyPage+1)+"/"+historyPages,80,61,340,INK);
        if(historyPages==0){text(tr("empty"),12,90,400,INK);return;}
        text("#"+order.getString("number"),10,83,420,INK);
        text(tr("paid")+" "+money(order.getLong("total"))+" NC     "+tr("tick")+" "+order.getLong("tick"),10,98,420,INK);
        NBTTagList lines=order.getTagList("lines",10);clamp(lines.tagCount(),7);
        for(int i=offset;i<Math.min(offset+7,lines.tagCount());i++){
            NBTTagCompound l=lines.getCompoundTagAt(i);
            text(l.getString("name")+"   "+l.getInteger("quantity")+" × "+money(l.getLong("price"))+" NC",12,116+(i-offset)*14,410,INK);
        }
    }
    void clamp(int size,int visible){offset=Math.max(0,Math.min(offset,size-visible));}
    void click(int x,int y){
        if(buying)return;
        if(quantityField!=null&&new LaptopShell.Rect(QUANTITY_X,quantityField.y,QUANTITY_WIDTH,QUANTITY_HEIGHT).hit(x,y)){
            quantityField.mouseClicked(x,y,0);
            return;
        }
        finishQuantityEdit();
        focus=false;
        for(int i=0;i<bounds.size();i++)if(bounds.get(i).hit(x,y)){actions.get(i).run();return;}
    }
    void wheel(int direction){finishQuantityEdit();offset=Math.max(0,offset-direction);}
    boolean key(char ch,int key){
        if(quantityField!=null){
            if(key==Keyboard.KEY_ESCAPE)cancelQuantityEdit();
            else if(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER)finishQuantityEdit();
            else quantityField.textboxKeyTyped(ch,key);
            return true;
        }
        if(!focus)return false;
        if(key==1||key==28)focus=false;
        else if(key==14&&!query.isEmpty())query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
        else if(ChatAllowedCharacters.isAllowedCharacter(ch)&&query.length()<80)query+=ch;
        dirty=true;offset=0;return true;
    }
}
