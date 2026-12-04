package odc;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.IResource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Offline, client-only manual. Article content lives in resources, not in this renderer. */
final class ManualView extends Gui {
    private static final int PAPER=0xffeef2f6, INK=0xff23364a, MUTED=0xff52667b,
        WHITE=0xfff6f8fc, BLUE=0xff326a9c, SIDEBAR=0xff253a50, LINE=0xffc7d3df;
    private static final int LEFT=140, TOP=32, BOTTOM=211, RIGHT=434, CONTENT_X=150, CONTENT_W=272;
    private static final LaptopShell.Rect BACK=new LaptopShell.Rect(144,6,20,20),
        FORWARD=new LaptopShell.Rect(168,6,20,20), CLEAR=new LaptopShell.Rect(383,7,18,18);
    private final Minecraft mc=Minecraft.getMinecraft();
    private final LaptopShell.ManualHistory history=new LaptopShell.ManualHistory();
    private final List<Hit> sidebarHits=new ArrayList<>(), links=new ArrayList<>();
    private List<Article> articles=Collections.emptyList();
    private GuiTextField search;
    private int scroll,navScroll,contentHeight,navHeight;
    private boolean error;

    private static final class Catalogue { Article[] articles; }
    private static final class Article { String id,category,title; Block[] blocks; }
    private static final class Block {
        String type,text,target,result;
        String[] items;
        String[][] rows;
    }
    private static final class Hit {
        final LaptopShell.Rect rect;final String id;
        Hit(int x,int y,int w,int h,String id){rect=new LaptopShell.Rect(x,y,w,h);this.id=id;}
    }
    private static String tr(String key){return I18n.format("gui.odc.manual."+key);}
    private static void box(int x,int y,int w,int h,int color){if(w>0&&h>0)drawRect(x,y,x+w,y+h,color);}
    private void label(String text,int x,int y,int width,int color){
        mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(text,width),x,y,color);
    }
    private void center(String text,int x,int y,int width,int color){
        String line=mc.fontRenderer.trimStringToWidth(text,width);
        mc.fontRenderer.drawString(line,x+(width-mc.fontRenderer.getStringWidth(line))/2,y,color);
    }

    void open(){
        search=new GuiTextField(0,mc.fontRenderer,212,7,166,19);
        search.setMaxStringLength(80);
        search.setCanLoseFocus(true);
        error=false;
        try(IResource resource=mc.getResourceManager().getResource(new ResourceLocation(ODC.ID,"guide/index.json"));
            Reader reader=new InputStreamReader(resource.getInputStream(),StandardCharsets.UTF_8)){
            Catalogue catalogue=new Gson().fromJson(reader,Catalogue.class);
            if(catalogue==null||catalogue.articles==null||catalogue.articles.length==0)throw new IllegalArgumentException("Empty manual");
            List<Article> next=new ArrayList<>();
            for(Article article:catalogue.articles){
                if(article==null||article.id==null||article.category==null||article.title==null||article.blocks==null)throw new IllegalArgumentException("Invalid article");
                for(Block block:article.blocks)if(block==null||block.type==null)throw new IllegalArgumentException("Invalid block");
                next.add(article);
            }
            articles=next;
            if(find(history.current())==null)history.visit(articles.get(0).id);
        }catch(Exception ex){articles=Collections.emptyList();error=true;}
        scroll=navScroll=0;
    }
    void close(){if(search!=null)search.setFocused(false);}
    private Article find(String id){for(Article a:articles)if(a.id.equals(id))return a;return null;}
    private void visit(String id){if(find(id)!=null){history.visit(id);scroll=0;}}
    private String itemName(String id){
        ItemStack stack=stack(id);return stack.isEmpty()?id:stack.getDisplayName();
    }
    private ItemStack stack(String id){
        if(id==null||id.isEmpty())return ItemStack.EMPTY;
        try{
            Item item=Item.REGISTRY.getObject(new ResourceLocation(id));
            return item==null||item==net.minecraft.init.Items.AIR?ItemStack.EMPTY:new ItemStack(item);
        }catch(RuntimeException ex){return ItemStack.EMPTY;}
    }
    private void icon(String id,int x,int y){
        ItemStack stack=stack(id);
        if(stack.isEmpty())return;
        GlStateManager.pushMatrix();
        try{
            RenderHelper.enableGUIStandardItemLighting();
            mc.getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);
        }finally{
            RenderHelper.disableStandardItemLighting();
            GlStateManager.popMatrix();
            GlStateManager.disableLighting();GlStateManager.disableDepth();GlStateManager.color(1,1,1,1);
        }
    }
    private boolean matches(Article article,String q){
        if(q.isEmpty())return true;
        StringBuilder hay=new StringBuilder(article.id).append(' ').append(tr(article.title)).append(' ').append(tr(article.category));
        for(Block block:article.blocks){
            if(block.text!=null)hay.append(' ').append(tr(block.text));
            if(block.items!=null)for(String id:block.items)hay.append(' ').append(itemName(id));
            if(block.result!=null)hay.append(' ').append(itemName(block.result));
            if(block.rows!=null)for(String[] row:block.rows)for(String cell:row)hay.append(' ').append(tr(cell));
        }
        return hay.toString().toLowerCase(Locale.ROOT).contains(q);
    }

    void draw(int mx,int my,LaptopShell.View view,int width,int height){
        if(search==null)open();
        box(0,0,440,LaptopShell.APP_BOTTOM,PAPER);
        box(0,0,440,TOP,0xff20344a);
        box(0,TOP,LEFT,LaptopShell.APP_BOTTOM-TOP,SIDEBAR);
        box(0,TOP,440,1,0xff526d86);
        label("ODC Manual",10,12,124,WHITE);
        button(BACK,"<",history.backAvailable(),mx,my);
        button(FORWARD,">",history.forwardAvailable(),mx,my);
        search.drawTextBox();
        if(search.getText().isEmpty()&&!search.isFocused())label(tr("search"),216,13,157,0xffa4afbf);
        button(CLEAR,"x",!search.getText().isEmpty(),mx,my);
        label(tr("contents"),9,39,126,0xffa7bed3);
        sidebarHits.clear();links.clear();
        try{
            clip(view,width,height,4,53,LEFT-8,BOTTOM-53);
            drawSidebar(mx,my);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            clip(view,width,height,LEFT+4,TOP+4,RIGHT-LEFT-4,BOTTOM-TOP-4);
            Article article=find(history.current());
            if(error||article==null)label(tr("unavailable"),CONTENT_X,TOP+13,CONTENT_W,INK);
            else drawArticle(article,mx,my);
        }finally{GL11.glDisable(GL11.GL_SCISSOR_TEST);}
        box(LEFT,BOTTOM,440-LEFT,LaptopShell.APP_BOTTOM-BOTTOM,0xffdce5ee);
        box(LEFT,BOTTOM,440-LEFT,1,LINE);
        Article article=find(history.current());
        if(article!=null)label(tr(article.category)+" / "+tr(article.title),CONTENT_X,BOTTOM+7,280,MUTED);
        scrollbar(LEFT-5,53,BOTTOM-53,navScroll,navHeight,0xff7392af);
        scrollbar(430,TOP+4,BOTTOM-TOP-4,scroll,contentHeight,0xff7c98b2);
        label(tr("preview"),9,BOTTOM+7,124,0xffb7cadb);
    }
    private void button(LaptopShell.Rect r,String title,boolean enabled,int mx,int my){
        box(r.x,r.y,r.w,r.h,enabled?(r.hit(mx,my)?0xff54748e:0xff38536d):0xff293c50);
        center(title,r.x,r.y+6,r.w,enabled?WHITE:0xff718599);
    }
    private void clip(LaptopShell.View view,int width,int height,int x,int y,int w,int h){
        double sx=mc.displayWidth/(double)width,sy=mc.displayHeight/(double)height;
        int x1=(int)Math.floor((view.left+x*view.scale)*sx),x2=(int)Math.ceil((view.left+(x+w)*view.scale)*sx);
        int y1=(int)Math.floor((view.top+y*view.scale)*sy),y2=(int)Math.ceil((view.top+(y+h)*view.scale)*sy);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x1,mc.displayHeight-y2,Math.max(0,x2-x1),Math.max(0,y2-y1));
    }
    private void scrollbar(int x,int y,int visible,int offset,int total,int color){
        if(total<=visible)return;
        int thumb=Math.max(12,visible*visible/total);
        int pos=(visible-thumb)*offset/(total-visible);
        box(x,y+pos,3,thumb,color);
    }
    private void drawSidebar(int mx,int my){
        String query=search.getText().trim().toLowerCase(Locale.ROOT),group="";
        int y=53-navScroll;boolean found=false;
        for(Article a:articles){
            if(!matches(a,query))continue;
            found=true;
            if(!group.equals(a.category)){
                group=a.category;
                List<String> categoryLines=mc.fontRenderer.listFormattedStringToWidth(tr(group),122);
                for(String line:categoryLines){mc.fontRenderer.drawString(line,10,y+3,0xffa7bed3);y+=12;}
                y+=5;
            }
            boolean active=a.id.equals(history.current());
            List<String> titleLines=mc.fontRenderer.listFormattedStringToWidth(tr(a.title),116);
            int rowHeight=Math.max(22,titleLines.size()*12+10);
            LaptopShell.Rect r=new LaptopShell.Rect(5,y,128,rowHeight);
            if(active||r.hit(mx,my))box(r.x,r.y,r.w,r.h,active?0xff416686:0xff304b65);
            if(active)box(5,y,2,rowHeight,0xff9bc5e9);
            int ty=y+(rowHeight-titleLines.size()*12)/2+1;
            for(String line:titleLines){mc.fontRenderer.drawString(line,12,ty,WHITE);ty+=12;}
            sidebarHits.add(new Hit(5,y,128,rowHeight,a.id));y+=rowHeight+1;
        }
        if(!found){label(tr("no_results"),10,y+3,122,WHITE);y+=18;}
        navHeight=y+navScroll-53;
        navScroll=LaptopShell.manualScroll(navScroll,0,navHeight,BOTTOM-53);
    }
    private int paragraph(String text,int x,int y,int width,int color){
        List<String> lines=mc.fontRenderer.listFormattedStringToWidth(text,width);
        for(String line:lines){if(y+10>TOP&&y<BOTTOM)mc.fontRenderer.drawString(line,x,y,color);y+=12;}
        return y;
    }
    private boolean visible(int y,int h){return y+h>TOP+4&&y<BOTTOM;}
    private void drawArticle(Article article,int mx,int my){
        int y=TOP+10-scroll;
        y=paragraph(tr(article.title),CONTENT_X,y,CONTENT_W,INK)+4;
        box(CONTENT_X,y,CONTENT_W,1,LINE);y+=9;
        for(Block block:article.blocks){
            switch(block.type){
                case "text": y=paragraph(tr(block.text),CONTENT_X,y,CONTENT_W,INK)+8;break;
                case "heading": y=paragraph(tr(block.text),CONTENT_X,y,CONTENT_W,BLUE)+4;break;
                case "note":
                    box(CONTENT_X,y,3,12,BLUE);
                    y=paragraph(tr(block.text),CONTENT_X+8,y,CONTENT_W-8,MUTED)+8;break;
                case "link":
                    List<String> lines=mc.fontRenderer.listFormattedStringToWidth("> "+tr(block.text),CONTENT_W-12);
                    int lh=lines.size()*12+8;
                    LaptopShell.Rect link=new LaptopShell.Rect(CONTENT_X,y,CONTENT_W,lh);
                    box(link.x,link.y,link.w,link.h,link.hit(mx,my)?0xffc5d9eb:0xffdbe7f1);
                    paragraph("> "+tr(block.text),CONTENT_X+6,y+4,CONTENT_W-12,BLUE);
                    links.add(new Hit(link.x,link.y,link.w,link.h,block.target));y+=lh+6;break;
                case "recipe":y=recipe(block,y)+8;break;
                case "table":y=table(block,y)+8;break;
                case "diagram":y=diagram(block,y)+8;break;
                default:break;
            }
        }
        contentHeight=y+scroll-(TOP+4)+4;
        scroll=LaptopShell.manualScroll(scroll,0,contentHeight,BOTTOM-TOP-4);
    }
    private int recipe(Block b,int y){
        if(b.items==null||b.items.length!=9||b.result==null)return y;
        box(CONTENT_X,y,CONTENT_W,76,0xffdce5ee);
        if(visible(y,76)){
            for(int i=0;i<9;i++){
                int x=CONTENT_X+12+i%3*20,yy=y+8+i/3*20;
                box(x,yy,19,19,0xffa5b7c9);box(x+1,yy+1,17,17,0xfff5f7fa);
                icon(b.items[i],x+1,yy+1);
            }
            label("->",CONTENT_X+82,y+32,20,BLUE);
            box(CONTENT_X+104,y+26,22,22,0xffa5b7c9);
            box(CONTENT_X+105,y+27,20,20,0xfff5f7fa);
            icon(b.result,CONTENT_X+107,y+29);
            paragraph(itemName(b.result),CONTENT_X+134,y+30,CONTENT_W-140,INK);
        }
        return y+76;
    }
    private int table(Block b,int y){
        if(b.rows==null)return y;
        int left=110;
        for(int i=0;i<b.rows.length;i++){
            String[] row=b.rows[i];if(row==null||row.length!=2)continue;
            int lines=Math.max(mc.fontRenderer.listFormattedStringToWidth(tr(row[0]),left-10).size(),
                mc.fontRenderer.listFormattedStringToWidth(tr(row[1]),CONTENT_W-left-10).size());
            int h=lines*12+8;
            box(CONTENT_X,y,CONTENT_W,h,i==0?0xffc6d8e8:i%2==0?0xffe1e9f1:0xfff7f9fb);
            box(CONTENT_X+left,y,1,h,LINE);
            paragraph(tr(row[0]),CONTENT_X+5,y+4,left-10,INK);
            paragraph(tr(row[1]),CONTENT_X+left+5,y+4,CONTENT_W-left-10,INK);
            y+=h;
        }
        return y;
    }
    private int diagram(Block b,int y){
        if(b.items==null||b.items.length<2||b.items.length>4)return y;
        int cell=CONTENT_W/b.items.length;
        int h=70;
        for(String id:b.items)h=Math.max(h,42+12*mc.fontRenderer.listFormattedStringToWidth(itemName(id),cell-12).size());
        box(CONTENT_X,y,CONTENT_W,h,0xffdce5ee);
        if(visible(y,h))for(int i=0;i<b.items.length;i++){
            int x=CONTENT_X+i*cell;
            box(x+cell/2-12,y+8,24,24,0xffb9ccdd);
            icon(b.items[i],x+cell/2-8,y+12);
            if(i+1<b.items.length)center("->",x+cell-10,y+15,20,BLUE);
            paragraph(itemName(b.items[i]),x+6,y+38,cell-12,INK);
        }
        return y+h;
    }
    void click(int x,int y){
        if(search==null)return;
        search.mouseClicked(x,y,0);
        if(CLEAR.hit(x,y)){search.setText("");navScroll=0;return;}
        if(BACK.hit(x,y)){if(history.back())scroll=0;return;}
        if(FORWARD.hit(x,y)){if(history.forward())scroll=0;return;}
        if(x<LEFT&&y>=53&&y<BOTTOM){
            for(Hit hit:sidebarHits)if(hit.rect.hit(x,y)){visit(hit.id);return;}
        }
        if(x>=LEFT&&x<RIGHT&&y>=TOP+4&&y<BOTTOM)
            for(Hit hit:links)if(hit.rect.hit(x,y)){visit(hit.id);return;}
    }
    boolean key(char ch,int key){
        if(search==null)return false;
        if(key==Keyboard.KEY_ESCAPE&&search.isFocused()){search.setFocused(false);return true;}
        if(search.isFocused()){
            String old=search.getText();
            if(key==Keyboard.KEY_RETURN){search.setFocused(false);return true;}
            search.textboxKeyTyped(ch,key);
            if(!old.equals(search.getText()))navScroll=0;
            return true;
        }
        if(key==Keyboard.KEY_UP||key==Keyboard.KEY_DOWN){
            scroll=LaptopShell.manualScroll(scroll,key==Keyboard.KEY_UP?-24:24,contentHeight,BOTTOM-TOP-4);return true;
        }
        if(key==Keyboard.KEY_PRIOR||key==Keyboard.KEY_NEXT){
            scroll=LaptopShell.manualScroll(scroll,key==Keyboard.KEY_PRIOR?-150:150,contentHeight,BOTTOM-TOP-4);return true;
        }
        return false;
    }
    void wheel(int x,int y,int direction){
        if(y<TOP||y>=BOTTOM||x<0||x>=440)return;
        if(x<LEFT)navScroll=LaptopShell.manualScroll(navScroll,-direction*34,navHeight,BOTTOM-53);
        else scroll=LaptopShell.manualScroll(scroll,-direction*34,contentHeight,BOTTOM-TOP-4);
    }
}
