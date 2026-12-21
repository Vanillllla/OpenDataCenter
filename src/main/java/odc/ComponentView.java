package odc;

import java.math.BigDecimal;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.lwjgl.input.Keyboard;

/** The cart and sale list only reference products and player slots. Items never leave the inventory here. */
final class ComponentView {
    private enum Page { CATALOG, PICKER, DETAIL, CART, SELL }
    private static final String[] FILTERS={"category","type","family","capacity","model"};
    private static final int MODEL=4;
    private static final int WHITE=0xffffffff,INK=0xff252a30,MUTED=0xff506173,RED=0xffb82237,
        GREEN=0xff126451,PAPER=0xfff0f3f5,LINE=0xffdae1e7,TINT=0xffffe6e9;
    private final LaptopMenu menu;
    private final Minecraft mc=Minecraft.getMinecraft();
    private final Map<String,Entry> catalog=new LinkedHashMap<>();
    private final Map<String,Pick> cart=new LinkedHashMap<>(),sale=new LinkedHashMap<>();
    private final Map<LaptopShell.Rect,Runnable> hits=new LinkedHashMap<>();
    private final Map<String,String> choices=new LinkedHashMap<>();
    private final List<Entry> results=new ArrayList<>();
    private final String[] filters={"","","",""};
    private final GuiTextField search;
    private GuiTextField editor;
    private Pick editing,detail;
    private Page page=Page.CATALOG;
    private Part model;
    private String status="",query="",balance="";
    private int sort,filter,offset,bookmark,maxOffset,step,mx,my,waitTicks;
    private boolean stocked,pro,review,dirty=true;
    private UUID nonce;
    ItemStack hover=ItemStack.EMPTY;

    ComponentView(LaptopMenu menu){
        this.menu=menu;
        search=new GuiTextField(0,mc.fontRenderer,80,7,143,17);
        search.setMaxStringLength(80);
    }
    private static String tr(String key,Object... values){return I18n.format("gui.odc.components."+key,values);}
    private static String fold(String s){return s.toLowerCase(Locale.ROOT).trim();}
    private static String money(long price){return BigDecimal.valueOf(price,3).stripTrailingZeros().toPlainString();}
    private static String family(String id){
        String key="gui.odc.components.family."+id;
        return I18n.hasKey(key)?I18n.format(key):id;
    }
    private static final class Entry {
        final ComponentCatalog.Product product;
        final ItemStack stack;
        final String name,words;
        final String[] facets;
        final List<Part> models=new ArrayList<>();
        long price,sell;
        int stock;
        Entry(ComponentCatalog.Product product){
            this.product=product;
            stack=product.stack();name=stack.getDisplayName();
            RepairCatalog.Spare spare=product.spare;
            String type=spare==null?name:tr("type."+spare.element.id());
            String capacity=spare==null||spare.mib==0?"":tr("gb",BigDecimal.valueOf(spare.mib)
                .divide(BigDecimal.valueOf(1024)).stripTrailingZeros().toPlainString());
            facets=new String[]{tr(product.category),type,spare==null?"":family(spare.family),capacity};
            words=fold(name+" odc:"+product.id+" "+String.join(" ",facets));
            for(Part part:Part.models())if(part.index>0&&product.fits(part))models.add(part);
        }
    }
    private static final class Pick {
        final Entry entry;
        final int slot;
        int count;
        Pick(Entry entry,int slot,int count){this.entry=entry;this.slot=slot;this.count=count;}
        long unit(){return slot<0?entry.price:entry.sell;}
        BigDecimal subtotal(){return BigDecimal.valueOf(unit(),3).multiply(BigDecimal.valueOf(count));}
    }

    void open(){
        if(waitTicks>0)return;
        if(catalog.isEmpty())for(ComponentCatalog.Product product:ComponentCatalog.PRODUCTS.values())
            catalog.put(product.id,new Entry(product));
        sale.clear();reset();refresh();
    }
    private void refresh(){
        review=false;nonce=null;waitTicks=200;
        ComponentPackets.send(menu.windowId,ComponentPackets.OPEN,null,Collections.emptyMap());
    }
    void update(NBTTagCompound tag){
        waitTicks=0;hits.clear();review=false;
        nonce=tag.hasUniqueId("nonce")?tag.getUniqueId("nonce"):null;
        status=tag.getString("status");
        if("ok".equals(status)||"recovery".equals(status)){
            if(page==Page.SELL)sale.clear();
            else cart.clear();
        }
        if("ok".equals(status)&&page==Page.CART)status="ordered";
        if("ready".equals(status))status="";
        if(tag.hasKey("balance"))balance=money(tag.getLong("balance"))+" NC";
        NBTTagCompound quotes=tag.getCompoundTag("quotes");
        for(String id:quotes.getKeySet()){
            Entry entry=catalog.get(id);
            if(entry==null)continue;
            NBTTagCompound row=quotes.getCompoundTag(id);
            entry.price=row.getLong("price");entry.sell=row.getLong("sell");entry.stock=row.getInteger("stock");
        }
        dirty=true;
    }
    void tick(){
        search.updateCursorCounter();
        if(editor!=null)editor.updateCursorCounter();
        if(waitTicks>0&&--waitTicks==0){nonce=null;status="error";review=false;}
    }
    private void go(Page target){
        if(page==Page.PICKER)search.setText(query);
        page=target;offset=0;review=false;dirty=true;status="";
        search.setFocused(false);editor=null;editing=null;
    }
    private void reset(){
        go(Page.CATALOG);Arrays.fill(filters,"");search.setText("");
        model=null;stocked=false;pro=false;sort=0;
    }
    private boolean matches(Entry entry,int until){
        if(model!=null&&!entry.models.contains(model))return false;
        for(int i=0;i<until;i++)if(!filters[i].isEmpty()&&!filters[i].equals(entry.facets[i]))return false;
        return true;
    }
    private void filterCatalog(){
        if(!dirty)return;
        String term=fold(search.getText());
        results.clear();
        for(Entry entry:catalog.values()){
            if(!matches(entry,MODEL)||stocked&&entry.stock==0)continue;
            if(pro&&(entry.product.spare==null||entry.product.spare.grade==0))continue;
            if(entry.words.contains(term))results.add(entry);
        }
        Comparator<Entry> order=Comparator.comparing(e->fold(e.name));
        if(sort!=0)order=Comparator.comparingLong(e->e.price);
        if(sort==2)order=order.reversed();
        if(sort==0&&!term.isEmpty())order=Comparator.comparing((Entry e)->
            !term.equals(e.product.id)&&!term.equals("odc:"+e.product.id)).thenComparing(order);
        results.sort(order.thenComparing(e->e.product.id));
        dirty=false;
    }
    private void choose(int index){
        go(Page.PICKER);filter=index;query=search.getText();search.setText("");choices.clear();
        if(index==MODEL){
            for(Part p:Part.models())if(p.index>0)choices.put(p.id,p.name);
        }else for(Entry entry:catalog.values()){
            String value=entry.facets[index];
            if(!value.isEmpty()&&matches(entry,index))choices.put(value,value);
        }
        search.setFocused(true);
    }
    private void select(String id){
        if(filter==MODEL){
            reset();model=id.isEmpty()?null:Part.byId(id);
        }else{
            go(Page.CATALOG);
            filters[filter]=id;
            Arrays.fill(filters,filter+1,MODEL,"");
        }
    }
    private void add(Pick pick){
        String id=pick.entry.product.id;
        Pick line=cart.get(id);
        if(line==null&&cart.size()>=ComponentPackets.MAX_LINES){status="limit";return;}
        int total=pick.count+(line==null?0:line.count);
        if(total>OdnsRules.MAX_QUANTITY||total>pick.entry.stock){status="stock";return;}
        cart.put(id,new Pick(pick.entry,-1,total));status="added";
    }
    private ItemStack inventory(int slot){return mc.player.inventory.mainInventory.get(slot);}
    private boolean valid(Pick pick){
        if(pick.slot<0)return pick.count<=pick.entry.stock;
        ItemStack stack=inventory(pick.slot);
        return stack.getCount()>=pick.count&&ComponentCatalog.sellable(stack)
            &&Hardware.variant(stack)==pick.entry.product.spare;
    }
    private void toggle(int slot){
        String key=String.valueOf(slot);
        if(sale.remove(key)!=null)return;
        ItemStack stack=inventory(slot);
        if(!ComponentCatalog.sellable(stack)){
            status=Hardware.variant(stack)!=null&&RepairState.damage(stack)!=0?"damaged":"invalid";return;
        }
        Entry entry=catalog.get(Hardware.variant(stack).id);
        if(entry==null||entry.sell<=0){status="invalid";return;}
        sale.put(key,new Pick(entry,slot,stack.getCount()));offset=Math.max(0,sale.size()-4);
    }
    private void confirm(){
        if(nonce==null){status="error";return;}
        boolean selling=page==Page.SELL;
        Map<String,Pick> order=selling?sale:cart;
        if(order.isEmpty()||!selling&&!menu.hasLocker())return;
        Map<String,ComponentPackets.Line> lines=new LinkedHashMap<>();
        for(Map.Entry<String,Pick> row:order.entrySet()){
            Pick pick=row.getValue();
            if(!valid(pick)){status=selling?"stale":"stock";review=false;return;}
            lines.put(row.getKey(),new ComponentPackets.Line(pick.entry.product.id,pick.count,pick.unit()));
        }
        if(!review){review=true;offset=0;hits.clear();return;}
        ComponentPackets.send(menu.windowId,selling?ComponentPackets.SELL:ComponentPackets.BUY,nonce,lines);
        nonce=null;waitTicks=200;
    }

    private static void box(int x,int y,int w,int h,int color){Gui.drawRect(x,y,x+w,y+h,color);}
    static void chip(int x,int y,int body,int core){
        for(int i=6;i<=14;i+=4){
            box(x+i-1,y+2,2,16,body);box(x+2,y+i-1,16,2,body);
        }
        box(x+4,y+4,12,12,body);box(x+6,y+6,8,8,core);
        box(x+8,y+8,4,4,body);box(x+5,y+5,2,2,core);
    }
    private void text(String label,int x,int y,int width,int color){
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(label,width),x,y,color);
    }
    private void center(String label,int x,int y,int width,int color){
        String clipped=mc.fontRenderer.trimStringToWidth(label,width-4);
        text(clipped,x+(width-mc.fontRenderer.getStringWidth(clipped))/2,y,width,color);
    }
    private boolean over(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void hit(int x,int y,int w,int h,Runnable fn){
        if(fn!=null)hits.put(new LaptopShell.Rect(x,y,w,h),fn);
    }
    private void button(String label,int x,int y,int width,int color,Runnable fn){
        boolean dark=color==RED||color==INK;
        int bg=fn==null?LINE:over(x,y,width,16)?(dark?0xffdc3647:TINT):color;
        box(x,y,width,16,bg);
        center(label,x,y+4,width,fn==null?MUTED:dark?WHITE:INK);
        hit(x,y,width,16,fn);
    }
    private void icon(ItemStack stack,int x,int y,boolean counts){
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);
        if(counts)mc.getRenderItem().renderItemOverlayIntoGUI(mc.fontRenderer,stack,x,y,null);
        RenderHelper.disableStandardItemLighting();
        if(over(x,y,16,16))hover=stack;
    }
    void draw(int x,int y){
        mx=x;my=y;hover=ItemStack.EMPTY;hits.clear();maxOffset=0;
        box(0,0,440,233,PAPER);box(0,0,440,30,WHITE);box(0,0,440,2,RED);
        chip(4,5,RED,WHITE);text("ODigiKey",26,11,52,RED);hit(0,0,78,30,this::reset);
        search.drawTextBox();
        if(!search.isFocused()&&search.getText().isEmpty())
            text(tr(page==Page.PICKER?"find":"search"),84,11,136,LINE);
        button("x",224,7,15,PAPER,()->{search.setText("");dirty=true;offset=0;});
        center(balance,240,11,90,INK);
        int count=0;for(Pick pick:cart.values())count+=pick.count;
        button(tr("cart")+" "+count,330,7,73,RED,()->go(Page.CART));
        box(0,30,440,21,INK);
        button(tr("catalog"),5,32,72,page==Page.CATALOG?RED:INK,()->go(Page.CATALOG));
        button(tr("sell"),79,32,74,page==Page.SELL?RED:INK,()->go(Page.SELL));
        button(model==null?tr("model"):model.name,155,32,195,model==null?INK:WHITE,()->choose(MODEL));
        button(tr("refresh"),352,32,84,INK,this::refresh);
        switch(page){
            case CATALOG: catalog();break;
            case PICKER: picker();break;
            case DETAIL: detail();break;
            case SELL: case CART: order();break;
        }
        if(waitTicks>0)text(tr("waiting"),7,220,425,MUTED);
        else if(!status.isEmpty())text(LaptopScreen.marketStatus("components",status),7,220,426,"added".equals(status)||"ok".equals(status)||"ordered".equals(status)?GREEN:RED);
        else if(page==Page.CATALOG||page==Page.DETAIL)text(tr("stockHint"),7,220,426,MUTED);
    }
    private void paginate(int size,int visible,int left){
        step=visible;maxOffset=Math.max(0,size-visible);
        offset=Math.max(0,Math.min(offset,maxOffset));
        if(size<=visible)return;
        button("<",left,195,17,LINE,offset>0?()->offset-=step:null);
        center((offset+1)+"-"+Math.min(size,offset+step)+"/"+size,left+17,199,67,INK);
        button(">",left+84,195,17,LINE,offset<maxOffset?()->offset+=step:null);
    }
    private void catalog(){
        filterCatalog();
        box(5,55,121,158,WHITE);
        text(tr("filters"),10,60,61,INK);
        button(tr("reset"),71,56,51,PAPER,this::reset);
        for(int i=0;i<MODEL;i++){
            int index=i;
            String value=filters[i];
            button((value.isEmpty()?tr(FILTERS[i]):value)+" >",9,77+i*23,113,value.isEmpty()?PAPER:TINT,()->choose(index));
        }
        button((pro?"[x] ":"[ ] ")+tr("pro"),9,171,113,pro?TINT:PAPER,()->{pro=!pro;dirty=true;offset=0;});
        button((stocked?"[x] ":"[ ] ")+tr("stocked"),9,192,113,stocked?TINT:PAPER,()->{stocked=!stocked;dirty=true;offset=0;});
        box(130,55,305,17,LINE);
        text(tr("results",results.size()),136,60,166,INK);
        center(tr("stockCount"),303,60,42,INK);
        center(tr("price"),345,60,68,INK);
        paginate(results.size(),6,334);
        if(results.isEmpty())text(tr("empty"),138,86,286,MUTED);
        for(int i=offset;i<Math.min(offset+6,results.size());i++){
            int y=73+(i-offset)*20;
            Entry entry=results.get(i);
            box(130,y,305,19,over(130,y,305,19)?TINT:WHITE);
            icon(entry.stack,133,y+1,false);
            text(entry.name,153,y+5,150,INK);
            center(String.valueOf(entry.stock),303,y+5,42,entry.stock>0?GREEN:RED);
            center(money(entry.price),345,y+5,68,INK);
            hit(130,y,282,19,()->{
                bookmark=offset;go(Page.DETAIL);detail=new Pick(entry,-1,1);
            });
            button("+",413,y+1,19,RED,entry.stock>0?()->add(new Pick(entry,-1,1)):null);
        }
        button(tr("sort"+sort),130,195,123,WHITE,()->{sort=(sort+1)%3;dirty=true;offset=0;});
    }
    private void picker(){
        text(tr(FILTERS[filter]),9,61,208,INK);
        button(tr("any"),222,55,105,WHITE,()->select(""));
        button(tr("back"),330,55,105,WHITE,()->go(Page.CATALOG));
        List<String> options=new ArrayList<>();
        String term=fold(search.getText());
        choices.forEach((id,name)->{if(fold(name+" "+id).contains(term))options.add(id);});
        paginate(options.size(),12,334);
        if(options.isEmpty())text(tr("empty"),10,84,414,MUTED);
        for(int i=offset;i<Math.min(offset+12,options.size());i++){
            String id=options.get(i);
            int x=5+(i-offset)%2*217,y=75+(i-offset)/2*20;
            if(filter==MODEL){
                Part p=Part.byId(id);
                icon(new ItemStack(Hardware.component(p.index)),x,y,false);
                x+=20;
            }
            button(choices.get(id),x,y,filter==MODEL?193:213,WHITE,()->select(id));
        }
    }
    private void detail(){
        Entry entry=detail.entry;
        ComponentCatalog.Product p=entry.product;
        RepairCatalog.Spare spare=p.spare;
        box(5,55,430,31,WHITE);box(5,55,3,31,RED);
        icon(entry.stack,14,62,false);
        text(entry.name,38,61,320,INK);text("odc:"+p.id,38,73,320,MUTED);
        button(tr("back"),361,62,69,PAPER,()->{go(Page.CATALOG);offset=bookmark;});
        box(5,90,270,123,WHITE);
        text(entry.facets[0]+"  /  "+entry.facets[1],11,97,258,INK);
        int y=112;
        if(spare!=null){
            text(tr(spare.mib>0?"generation":"compat",entry.facets[2])
                +(spare.mib>0?"  /  "+entry.facets[3]:""),11,y,258,MUTED);
            RepairCatalog.Tool tool=spare.element==RepairCatalog.Element.CONTACTS?RepairCatalog.Tool.IRON:spare.element.tool;
            text(tr("tool",I18n.format("item.odc."+tool.id()+".name")),11,y+13,258,MUTED);
            y+=28;
        }
        String info=tr("use."+(spare==null?p.tool.id():spare.element.id()));
        if(spare!=null&&spare.grade>0)info=I18n.format(spare.upgradeKey());
        for(String line:mc.fontRenderer.listFormattedStringToWidth(info,255)){
            text(line,11,y,255,INK);y+=11;
        }
        if(spare!=null){
            text(tr("models",entry.models.size()),11,173,256,MUTED);
            if(!entry.models.isEmpty()){
                text(entry.models.get(0).name,11,186,256,INK);
                if(entry.models.size()>1)text(entry.models.get(1).name+(entry.models.size()>2?" ...":""),11,198,256,INK);
            }
        }
        box(279,90,156,123,WHITE);
        text(tr("supply",entry.stock,p.max),285,97,146,entry.stock>0?GREEN:RED);
        text(tr("each",money(entry.price)),285,111,146,INK);
        if(entry.sell>0)text(tr("payout",money(entry.sell)),285,124,146,MUTED);
        text(tr("qty"),285,145,62,INK);
        quantity(detail,349,141);
        text(tr("total",detail.subtotal().stripTrailingZeros().toPlainString()),285,164,145,INK);
        button(tr("add"),285,189,144,RED,entry.stock>0?()->add(detail):null);
    }

    private void saleInventory(){
        box(5,55,189,136,WHITE);
        text(tr("inventory"),10,60,177,INK);
        for(int i=0;i<36;i++){
            int slot=(i+9)%36,x=10+i%9*20,y=75+i/9*20+(i>=27?4:0);
            ItemStack stack=inventory(slot);
            boolean selected=sale.containsKey(String.valueOf(slot));
            box(x,y,19,19,selected?GREEN:over(x,y,19,19)?TINT:LINE);
            if(stack.isEmpty())continue;
            icon(stack,x+1,y+1,true);
            if(!ComponentCatalog.sellable(stack)||catalog.get(Hardware.variant(stack).id).sell<=0)box(x+1,y+16,16,2,RED);
            hit(x,y,19,19,()->toggle(slot));
        }
        text(tr("choose"),10,165,180,INK);text(tr("rejected"),10,178,180,RED);
    }
    private void order(){
        boolean selling=page==Page.SELL,compact=selling&&!review;
        Map<String,Pick> order=selling?sale:cart;
        int left=compact?199:5,rows=compact?4:5;
        if(compact)saleInventory();
        box(left,55,435-left,17,LINE);
        text(tr(review?(selling?"reviewSale":"reviewCart"):(selling?"selling":"cart")),left+5,60,158,INK);
        if(!compact){
            text(tr("unit"),182,60,69,MUTED);
            text(tr("qty"),257,60,78,MUTED);
            text(tr("sum"),345,60,80,MUTED);
        }
        if(order.isEmpty())text(tr("nothing"),left+6,86,416-left,MUTED);
        paginate(order.size(),rows,334);
        BigDecimal total=BigDecimal.ZERO;
        int i=0;
        for(Map.Entry<String,Pick> row:order.entrySet()){
            Pick pick=row.getValue();
            total=total.add(pick.subtotal());
            int n=i++-offset;
            if(n<0||n>=rows)continue;
            int y=74+n*(compact?29:21);
            box(left,y,435-left,compact?28:20,valid(pick)?WHITE:TINT);
            icon(pick.entry.stack,left+3,y+3,false);
            text(pick.entry.name,left+22,y+(compact?2:7),compact?210:152,INK);
            if(compact)text(money(pick.unit())+" NC × "+pick.count,left+22,y+16,110,MUTED);
            else{
                text(money(pick.unit()),182,y+7,70,INK);
                text(pick.subtotal().stripTrailingZeros().toPlainString(),345,y+7,review?85:67,INK);
            }
            if(review)text(String.valueOf(pick.count),260,y+7,70,INK);
            else{
                int controls=y+(compact?12:3);
                quantity(pick,compact?334:256,controls);
                button("x",416,controls,17,LINE,()->order.remove(row.getKey()));
            }
        }
        if(!selling)text(LaptopScreen.delivery(menu),8,182,424,menu.hasLocker()?INK:RED);
        text(tr("total",total.stripTrailingZeros().toPlainString()),8,199,147,INK);
        button(tr(review?"back":"clear"),156,195,61,WHITE,()->{if(review)review=false;else order.clear();offset=0;});
        button(tr(review?(selling?"confirmSale":"pay"):"review"),220,195,111,RED,order.isEmpty()||!selling&&!menu.hasLocker()?null:this::confirm);
    }
    private void setQuantity(Pick pick,int count){
        int limit=pick.slot<0?pick.entry.stock:inventory(pick.slot).getCount();
        pick.count=Math.max(1,Math.min(count,Math.min(limit,OdnsRules.MAX_QUANTITY)));
    }
    private void quantity(Pick pick,int x,int y){
        button("-",x,y,18,PAPER,()->setQuantity(pick,pick.count-1));
        if(editing==pick)editor.drawTextBox();
        else button(String.valueOf(pick.count),x+20,y,36,LINE,()->{
            editing=pick;
            editor=new GuiTextField(1,mc.fontRenderer,x+20,y,36,16);
            editor.setMaxStringLength(2);editor.setValidator(s->s.matches("[0-9]*"));
            editor.setText(String.valueOf(pick.count));editor.setFocused(true);
            editor.setCursorPositionEnd();editor.setSelectionPos(0);
        });
        button("+",x+58,y,18,PAPER,()->setQuantity(pick,pick.count+1));
    }
    private void finishEdit(){
        if(editor!=null&&!editor.getText().isEmpty())setQuantity(editing,Integer.parseInt(editor.getText()));
        editor=null;editing=null;
    }
    void click(int x,int y){
        if(waitTicks>0)return;
        status="";
        if(editor!=null&&editor.mouseClicked(x,y,0))return;
        finishEdit();
        if(search.mouseClicked(x,y,0)){
            if(page!=Page.PICKER&&page!=Page.CATALOG){go(Page.CATALOG);search.setFocused(true);}
            return;
        }
        for(Map.Entry<LaptopShell.Rect,Runnable> hit:hits.entrySet())if(hit.getKey().hit(x,y)){
            hit.getValue().run();return;
        }
    }
    void wheel(int direction){
        if(waitTicks>0)return;
        finishEdit();
        offset=Math.max(0,Math.min(maxOffset,offset-direction*(page==Page.PICKER?2:1)));
    }
    boolean key(char ch,int key){
        if(waitTicks>0)return false;
        if(editor!=null){
            if(key==Keyboard.KEY_ESCAPE){editor=null;editing=null;}
            else if(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER)finishEdit();
            else editor.textboxKeyTyped(ch,key);
            return true;
        }
        if(search.isFocused()){
            if(key==Keyboard.KEY_ESCAPE||key==Keyboard.KEY_RETURN)search.setFocused(false);
            else if(search.textboxKeyTyped(ch,key)){offset=0;dirty=true;}
            return true;
        }
        if(key==Keyboard.KEY_ESCAPE){
            if(review){review=false;offset=0;return true;}
            if(page!=Page.CATALOG){go(Page.CATALOG);return true;}
        }
        return false;
    }
}
