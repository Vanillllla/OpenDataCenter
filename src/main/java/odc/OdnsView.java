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
    private final Map<String,SortedSet<String>> facets=new TreeMap<>();
    private final List<Hit> hits=new ArrayList<>();
    private final Properties english=new Properties(),russian=new Properties();
    private List<Product> results=Collections.emptyList();
    private String page="home",previous="home",group="",category="",search="",quantity="1",focus="",result="READY";
    private Product selected;
    private UUID nonce;
    private long balance;
    private int sort,scroll,filterScroll,detailScroll,catalogScroll;
    private boolean pending;
    OdnsView(LaptopMenu menu){this.menu=menu;loadNames("en_us",english);loadNames("ru_ru",russian);}
    private void loadNames(String lang,Properties p){
        try(InputStream in=OdnsView.class.getResourceAsStream("/assets/odc/lang/"+lang+".lang")){
            if(in!=null)p.load(new InputStreamReader(in,"UTF-8"));
        }catch(IOException ignored){}
    }
    private static String tr(String key){return I18n.format("gui.odc.odns."+key);}
    private static String money(long amount){return EconomyStore.format(amount)+" NCoin";}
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
    private void field(String value,String hint,String key,int x,int y,int w){
        round(x,y,w,16,focus.equals(key)?0xffffe1bb:BORDER);round(x+1,y+1,w-2,14,WHITE);
        label(value.isEmpty()?hint:value,x+4,y+4,w-8,value.isEmpty()?MUTED:INK);
        hit(x,y,w,16,()->focus=key);
    }
    void open(){pending=true;nonce=null;send(0,null,"",0,0);}
    void close(){send(2,null,"",0,0);nonce=null;focus="";pending=false;}
    private void send(int action,UUID token,String item,int qty,long quote){OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,action,token,item,qty,quote));}
    void update(NBTTagCompound tag){
        pending=false;nonce=tag.hasUniqueId("Nonce")?tag.getUniqueId("Nonce"):null;
        if(tag.hasKey("Balance"))balance=tag.getLong("Balance");result=tag.getString("Result");
        if(tag.hasKey("Products")){
            products.clear();names.clear();labels.clear();icons.clear();
            NBTTagList list=tag.getTagList("Products",10);
            for(int i=0;i<Math.min(1024,list.tagCount());i++){
                Product p=OdnsMarket.decode(list.getCompoundTagAt(i));products.put(p.id,p);
                ItemStack stack=OdnsMarket.stack(p.id,p.metadata,1);icons.put(p.id,stack);
                String key=stack.getTranslationKey()+".name",display=stack.getDisplayName();
                labels.put(p.id,display);names.put(p.id,display+" "+english.getProperty(key,"")+" "+russian.getProperty(key,""));
            }
            if(featured.isEmpty()){featured.addAll(products.keySet());Collections.shuffle(featured);if(featured.size()>6)featured.subList(6,featured.size()).clear();}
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
    private Set<String> groups(){Set<String> g=new TreeSet<>();for(Product p:products.values())g.add(p.group);return g;}
    private Set<String> categories(String g){Set<String> c=new TreeSet<>();for(Product p:products.values())if(g.isEmpty()||g.equals(p.group))c.add(p.category);return c;}
    private void home(){page="home";focus="";}
    private void catalogue(){page="catalog";focus="";catalogScroll=0;if(group.isEmpty()&&!groups().isEmpty())group=groups().iterator().next();}
    private void category(String c){category=c;page="list";filter.clear();search="";sort=0;scroll=filterScroll=0;focus="";rebuildFacets();refresh();}
    private void search(){category="";page="list";filter.clear();scroll=filterScroll=0;rebuildFacets();refresh();}
    private void product(Product p){selected=p;previous=page;page="product";quantity="1";detailScroll=0;focus="";}
    private void back(){focus="";if(page.equals("product"))page=previous;else if(page.equals("list"))catalogue();else home();}
    private void refresh(){results=OdnsRules.query(products.values(),category,search,names,filter,sort);scroll=Math.max(0,Math.min(scroll,Math.max(0,results.size()-3)));}
    private void rebuildFacets(){
        facets.clear();filterRows.clear();
        if(category.isEmpty()){facets.put("price",new TreeSet<>());}
        for(Product p:products.values())if(category.isEmpty()||category.equals(p.category)){
            facets.computeIfAbsent("price",k->new TreeSet<>()).add(p.value("price"));
            if(!category.isEmpty())for(Map.Entry<String,String> s:p.specs.entrySet())facets.computeIfAbsent(s.getKey(),k->new TreeSet<>()).add(s.getValue());
        }
        for(Map.Entry<String,SortedSet<String>> e:facets.entrySet()){
            filterRows.add(new FilterRow(e.getKey(),"",0));
            if(!e.getValue().isEmpty()&&e.getValue().stream().allMatch(v->number(v)!=null))filterRows.add(new FilterRow(e.getKey(),"",1));
            if(!e.getKey().equals("price"))for(String value:e.getValue())filterRows.add(new FilterRow(e.getKey(),value,2));
        }
        filterScroll=Math.min(filterScroll,Math.max(0,filterRows.size()-8));
    }
    private static final class FilterRow{
        final String key,value;final int type;FilterRow(String k,String v,int t){key=k;value=v;type=t;}
    }
    private String spec(String k,String v){return tr("spec."+k)+": "+v;}
    private String status(){if(pending)return tr("loading");if(result.startsWith("DROPPED:"))return tr("DROPPED")+" "+result.substring(8);return tr(result.isEmpty()?"READY":result);}
    void draw(int mx,int my){
        hits.clear();rect(0,0,440,216,BG);rect(0,0,440,33,WHITE);
        button("\u00a7lODNS",8,6,45,22,ORANGE,WHITE,this::home);
        button(tr("catalog"),57,6,65,22,ORANGE,WHITE,this::catalogue);
        field(search,tr("search"),"search",126,9,131);
        button(">",259,9,18,16,BORDER,INK,()->{focus="";search();});
        label(money(balance),282,12,122,INK);
        if(products.isEmpty()){
            label(status(),12,46,410,INK);button(tr("refresh"),12,66,90,20,ORANGE,WHITE,this::open);return;
        }
        if(page.equals("home"))drawHome();
        else if(page.equals("catalog"))drawCatalog();
        else if(page.equals("list"))drawList();
        else if(selected!=null)drawProduct();
    }
    private void drawHome(){
        round(9,40,422,32,0xffffedda);
        label("\u00a7lODNS Market",17,47,180,0xffa25100);label(tr("tagline"),17,59,398,MUTED);
        int x=10;
        for(String g:groups()){
            final String v=g;button(tr("group."+g),x,78,68,19,WHITE,INK,()->{group=v;catalogue();});x+=70;if(x>430)break;
        }
        label(tr("featured"),10,104,420,INK);
        int i=0;for(String id:featured){Product p=products.get(id);if(p==null)continue;
            int xx=10+(i%3)*140,yy=118+(i/3)*44;round(xx,yy,136,41,WHITE);icon(p,xx+4,yy+4,31);
            label(name(p),xx+39,yy+5,93,INK);label(money(p.price),xx+39,yy+24,93,INK);
            hit(xx,yy,136,41,()->product(p));i++;
        }
    }
    private void drawCatalog(){
        label(tr("catalog"),10,39,420,INK);
        int y=53;
        for(String g:groups()){
            final String v=g;button(tr("group."+g),10,y,118,21,g.equals(group)?0xffffe6cb:WHITE,INK,()->{group=v;catalogScroll=0;});y+=24;
        }
        round(136,53,295,154,WHITE);label(tr("group."+group),145,61,277,INK);
        List<String> cats=new ArrayList<>(categories(group));int end=Math.min(cats.size(),catalogScroll+10);
        for(int i=catalogScroll;i<end;i++){
            String cat=cats.get(i);int yy=76+((i-catalogScroll)%5)*24,xx=145+((i-catalogScroll)/5)*140;
            long count=products.values().stream().filter(p->cat.equals(p.category)).count();
            button(tr("cat."+cat)+" ("+count+")",xx,yy,136,20,BG,INK,()->category(cat));
        }
    }
    private void drawList(){
        label(tr("catalog")+" > "+(category.isEmpty()?tr("all"):tr("cat."+category)),10,37,420,MUTED);
        label((category.isEmpty()?tr("all"):tr("cat."+category))+"  ("+results.size()+")",10,50,232,INK);
        button(tr("sort."+sort),250,46,179,17,WHITE,BLUE,()->{sort=(sort+1)%4;scroll=0;refresh();});
        round(9,68,138,140,WHITE);
        button(tr("reset"),15,72,126,16,BG,BLUE,()->{filter.clear();focus="";scroll=0;refresh();});
        for(int i=filterScroll;i<Math.min(filterRows.size(),filterScroll+8);i++){
            FilterRow r=filterRows.get(i);int yy=90+(i-filterScroll)*14;
            if(r.type==0)label(tr("spec."+r.key),15,yy+2,124,INK);
            else if(r.type==1){
                String[] range=filter.ranges.getOrDefault(r.key,new String[]{"",""});
                rangeField(r.key,0,range[0],15,yy,59);rangeField(r.key,1,range[1],79,yy,59);
            }else{
                boolean checked=filter.choices.getOrDefault(r.key,Collections.emptySet()).contains(r.value);
                label((checked?"[x] ":"[ ] ")+r.value,15,yy+2,124,checked?ORANGE:INK);
                hit(15,yy,125,14,()->{filter.toggle(r.key,r.value);scroll=0;refresh();});
            }
        }
        for(int i=scroll;i<Math.min(results.size(),scroll+3);i++){
            Product p=results.get(i);int y=68+(i-scroll)*47;round(153,y,278,44,WHITE);icon(p,158,y+5,32);
            label(name(p),195,y+5,153,INK);
            int line=0;for(Map.Entry<String,String> s:p.specs.entrySet()){
                if(line>=3)break;label(spec(s.getKey(),s.getValue()),195,y+16+line*9,153,MUTED);line++;
            }
            label(money(p.price),349,y+7,78,INK);label(tr("details")+">",349,y+26,78,BLUE);
            hit(153,y,278,44,()->product(p));
        }
        if(results.isEmpty())label(tr("empty"),161,82,260,MUTED);
    }
    private void rangeField(String key,int bound,String value,int x,int y,int w){
        String f="range:"+key+":"+bound;
        round(x,y,w,13,focus.equals(f)?0xffffe1bb:BG);label(value.isEmpty()?tr(bound==0?"min":"max"):value,x+3,y+2,w-6,INK);hit(x,y,w,13,()->focus=f);
    }
    private void drawProduct(){
        Product p=selected;
        button("<",10,36,19,15,WHITE,BLUE,this::back);label(tr("catalog")+" > "+tr("cat."+p.category),34,39,390,MUTED);
        round(9,54,422,88,WHITE);icon(p,18,62,64);
        label(name(p),93,60,230,INK);
        int i=0;for(Map.Entry<String,String> s:p.specs.entrySet()){if(i>=4)break;label(spec(s.getKey(),s.getValue()),93,74+i*11,213,MUTED);i++;}
        label(money(p.price),315,59,110,INK);
        button("-",315,72,18,16,BG,INK,()->quantity=Integer.toString(Math.max(1,qty()-1)));
        field(quantity,"1","quantity",335,72,56);
        button("+",394,72,18,16,BG,INK,()->quantity=Integer.toString(Math.min(MAX_QUANTITY,qty()+1)));
        int count=qty();String total="--";try{total=money(OdnsRules.total(p.price,count));}catch(RuntimeException ignored){}
        label(total,315,91,110,INK);
        boolean can=nonce!=null&&!pending&&count>=1&&count<=MAX_QUANTITY;
        button(tr("buy"),315,103,106,22,can?ORANGE:0xffcccccc,WHITE,can?()->buy(p):null);
        label(status(),14,130,408,result.equals("OK")?0xff258447:MUTED);
        label(tr("specs"),10,148,420,INK);
        List<Map.Entry<String,String>> specs=new ArrayList<>(p.specs.entrySet());
        round(9,160,422,51,WHITE);
        for(int j=detailScroll;j<Math.min(specs.size(),detailScroll+4);j++){
            Map.Entry<String,String> e=specs.get(j);int y=164+(j-detailScroll)*11;
            label(tr("spec."+e.getKey()),16,y,190,MUTED);label(e.getValue(),215,y,205,INK);
        }
        if(specs.isEmpty())label(tr("no_specs"),16,167,400,MUTED);
    }
    private int qty(){try{return Integer.parseInt(quantity);}catch(NumberFormatException e){return 0;}}
    private void buy(Product p){int q=qty();if(nonce==null||pending||q<1||q>MAX_QUANTITY)return;UUID token=nonce;nonce=null;pending=true;focus="";send(1,token,p.id,q,p.price);}
    void click(int x,int y){
        if(y<0||y>=216)return;
        for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).hit(x,y)){hits.get(i).action.run();return;}focus="";
    }
    void wheel(int x,int y,int sign){
        if(y<36||y>=216)return;
        if(page.equals("list")){
            if(x<150)filterScroll=clamp(filterScroll-sign*2,filterRows.size()-8);else scroll=clamp(scroll-sign,results.size()-3);
        }else if(page.equals("catalog"))catalogScroll=clamp(catalogScroll-sign*5,categories(group).size()-10);
        else if(page.equals("product")&&selected!=null)detailScroll=clamp(detailScroll-sign,selected.specs.size()-4);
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
            String[] range=filter.ranges.computeIfAbsent(parts[1],k->new String[]{"",""});
            range[bound]=edit(range[bound],ch,key,18,true);scroll=0;refresh();
        }
        return true;
    }
}
