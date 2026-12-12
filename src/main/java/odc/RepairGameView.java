package odc;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.LWJGLException;
import org.lwjgl.input.Cursor;
import org.lwjgl.input.Mouse;
import static odc.RepairCatalog.*;
import static odc.RepairGame.*;

/** A magnified workpiece in the same logical coordinates as the server's input geometry. */
final class RepairGameView {
    private static final int INK=0xff0a171e, DARK=0xff102630, PANEL=0xff223e4b, RIM=0xff4b707b,
        GREEN=0xff6ce9bc, BLUE=0xff7bdcff, RED=0xffff8166, GOLD=0xffffcd68, TEXT=0xffe6f5f2,
        PCB=0xff174136, TRACK=0xff265749, METAL=0xff9fb7bf;
    private static final ResourceLocation TOOLS=new ResourceLocation(ODC.ID,"textures/gui/repair_cursors.png");
    private static final Stage[] STAGES=Stage.values();
    private static Cursor blank,previous;
    private static boolean hidden,unavailable;

    private static String tr(String key){return I18n.format("gui.odc.repair.game."+key);}
    private static Stage stage(int[] d,int o){
        int n=d[o+PHASE];
        return n>=0&&n<STAGES.length?STAGES[n]:Stage.DONE;
    }
    private static String key(Stage stage,boolean install){
        if(stage==Stage.TURN)return install?"tighten":"loosen";
        if(stage==Stage.PRESS)return install?"fit":"free";
        if(stage==Stage.SOLDER&&!install)return "desolder";
        return stage.name().toLowerCase(Locale.ROOT);
    }
    static int progress(int[] d,int o){return d[o+PROGRESS];}
    static String hint(int[] d,int o){
        Stage stage=stage(d,o);
        if((d[o+FLAGS]&RELEASE)!=0)return tr("release");
        if(stage==Stage.PLACE&&d[o+CONTROL]!=0)return tr("rotate");
        if(stage==Stage.REGULATE&&d[o+ZONES]>HIGH)return tr("cool");
        if((d[o+FLAGS]&MISS)!=0){
            if(stage==Stage.TURN)return tr((d[o+FLAGS]&INSTALLING)!=0?"miss_cw":"miss_ccw");
            if(stage==Stage.PROBE||stage==Stage.SOLDER)return tr("miss_pad");
            if(stage==Stage.REFLOW)return tr("miss_heat");
        }
        return tr("hint_"+key(stage,(d[o+FLAGS]&INSTALLING)!=0));
    }
    private static void box(int x,int y,int w,int h,int color){
        if(w>0&&h>0)Gui.drawRect(x,y,x+w,y+h,color);
    }
    private static void panel(int x,int y,int w,int h,int edge,int middle){
        box(x,y,w,h,edge);box(x+1,y+1,w-2,h-2,middle);
    }
    private static void label(String s,int x,int y,int w,int color){
        FontRenderer f=Minecraft.getMinecraft().fontRenderer;
        s=f.trimStringToWidth(s,w);
        f.drawString(s,x+(w-f.getStringWidth(s))/2,y,color);
    }
    private static void bar(int x,int y,int width,int value,int color){
        box(x,y,width,4,INK);
        box(x,y,width*value/100,4,color);
    }
    private static void round(int x,int y,int r,int color){
        box(x-r,y-r/2,2*r+1,2*(r/2)+1,color);
        box(x-r/2,y-r,2*(r/2)+1,2*r+1,color);
        box(x-r+2,y-r+2,2*r-3,2*r-3,color);
    }
    private static void pcb(int width){
        panel(7,22,width,109,0xff357864,PCB);
        for(int i=0;i<5;i++){
            int y=32+21*i;
            box(9,y,width-4,2,TRACK);
            box(17,y+2,19,1,TRACK);
            box(width-30,y-3,22,1,TRACK);
            box(25+7*i,29,1,93,TRACK);
            box(width-17-7*i,29,1,93,TRACK);
        }
        for(int i=0;i<4;i++){
            int x=(i&1)==0?16:width-3,y=i<2?31:121;
            panel(x-3,y-3,7,7,METAL,DARK);
        }
    }

    private static void detail(Element e,int cx,int cy,boolean vacant){
        boolean wide=e==Element.FUSE||e==Element.SOCKET||e==Element.CONTACTS||e==Element.BASE||
            e==Element.PIPE||e==null;
        int w=wide?86:64,h=wide?52:64;
        RepairBoard.detail(e,cx-w/2,cy-h/2,w,h,vacant);
    }

    private static void indicators(int[] d,int o,int n){
        panel(177,22,56,109,RIM,PANEL);
        for(int i=0;i<n;i++){
            int value=d[o+ZONES+i],y=76+(2*i+1-n)*12;
            int color=value==100?GREEN:value>0?GOLD:METAL;
            label(value+"%",180,y-8,50,color);
            bar(184,y+3,42,value,color);
        }
    }

    private static void probe(Element e,int[] d,int o,int mx,int my){
        pcb(226);
        for(int i=0;i<2;i++){
            int x=probeX(i),v=d[o+ZONES+i],c=i==0?INK:0xffae4640;
            box(Math.min(x,120),27,Math.abs(120-x),3,c);
            box(x-1,27,3,44,c);
            box(Math.min(x,120-(i==0?32:-32)),CY-2,45,5,0xff9b7941);
            round(x,CY,13,v==100?GREEN:near(mx,my,x,CY,10)?TEXT:INK);
            round(x,CY,10,GOLD);round(x,CY,6,v==100?GREEN:DARK);
            label(i==0?"A":"B",x-10,CY+18,20,TEXT);
            bar(x-17,CY+30,34,v,GREEN);
        }
        detail(e,120,CY,false);
        panel(72,20,96,19,GOLD,INK);
        int q=(d[o+ZONES]+d[o+ZONES+1])/2;
        label(q==0?"--.--":"0."+(q<10?"0":"")+q,74,26,92,GREEN);
    }

    private static void solder(Element e,int[] d,int o,int mx,int my){
        int n=pads(e);
        for(int i=0;i<n;i++){
            int x=padX(n,i),y=padY(n);
            if(n==2)box(Math.min(x,CX),y-2,44,5,METAL);
            else box(x-2,CY,5,y-CY,METAL);
        }
        detail(e,CX,CY,false);
        for(int i=0;i<n;i++){
            int x=padX(n,i),y=padY(n),v=d[o+ZONES+i];
            boolean over=near(mx,my,x,y,10);
            round(x,y,10,v==100?GREEN:over?TEXT:INK);
            round(x,y,8,0xffc39955);
            round(x,y,6,v==100?TEXT:v>60?0xffffa450:v>0?RED:METAL);
            box(x-3,y-4,4,2,TEXT);
            if(v<100)bar(x-9,y+10,18,v,GOLD);
            if(v>0&&v<100&&over&&Mouse.isButtonDown(0)){
                int p=(int)(Minecraft.getSystemTime()/70%6);
                box(x-4-p,y-10-p,2,2,GOLD);
                box(x+3,y-15+p,1,2,TEXT);
                box(x+7+p,y-7-p,2,1,RED);
            }
        }
        indicators(d,o,n);
    }

    private static void heatMap(Element e,int[] d,int o,int mx,int my){
        RepairBoard.detail(e,CX-49,CY-35,98,70,false);
        for(int i=0;i<4;i++){
            int x=CX-48+(i%2)*48,y=CY-34+(i/2)*34,v=d[o+ZONES+i];
            int tint=v==100?0x7b45dd9a:((35+v)<<24)|(v>60?0xff822c:0xed4e24);
            box(x+1,y+1,46,32,tint);
            bar(x+7,y+24,34,v,v==100?GREEN:GOLD);
            if(i==quadrant(mx,my))box(x+8,y+5,32,1,TEXT);
        }
        box(CX-46,CY-32,5,5,GOLD);
        indicators(d,o,4);
    }

    private static void screws(Element e,int[] d,int o,int mx,int my,boolean install){
        panel(20,40,144,72,RIM,DARK);
        detail(e,CX,CY,false);
        for(int i=0;i<2;i++){
            int x=screwX(i),v=d[o+ZONES+i];
            boolean over=near(mx,my,x,CY,25)&&!near(mx,my,x,CY,4);
            round(x,CY,17,over?BLUE:INK);
            round(x,CY,14,v==100?GREEN:METAL);
            round(x,CY,11,v==100?0xff3d9876:RIM);
            for(int j=0;j<12;j++){
                double a=(install?1:-1)*j*Math.PI/6;
                box(x-1+(int)Math.round(20*Math.sin(a)),CY-1-(int)Math.round(20*Math.cos(a)),3,3,
                    j*100<12*v?GREEN:METAL);
            }
            GlStateManager.pushMatrix();
            GlStateManager.translate(x,CY,0);
            GlStateManager.rotate((install?1:-1)*v*3.6f,0,0,1);
            box(-9,-2,18,4,INK);box(-2,-9,4,18,INK);
            GlStateManager.popMatrix();
            int dir=install?1:-1;
            box(x-10,CY-29,21,2,GOLD);
            for(int j=1;j<=4;j++){
                box(x+dir*(10-j),CY-29-j,2,2,GOLD);
                box(x+dir*(10-j),CY-29+j,2,2,GOLD);
            }
        }
        indicators(d,o,2);
    }

    private static void press(Element e,int[] d,int o,int mx,int my,boolean install){
        int v=d[o+ZONES];
        int offset=15*(install?v:100-v)/100;
        box(CX-7,25,14,100,METAL);
        for(int i=0;i<3;i++)box(CX-37-4*i,CY-22+22*i,82,2,RIM);
        detail(e,CX,CY,false);
        box(CX-24,24+offset,48,5,METAL);
        box(CX-24,123-offset,48,5,METAL);
        round(CX,CY,17,near(mx,my,CX,CY,23)?TEXT:GOLD);
        round(CX,CY,14,DARK);
        label(v+"%",CX-15,CY-4,30,GREEN);
        indicators(d,o,1);
    }

    private static void clean(int[] d,int o,int mx,int my){
        pcb(226);
        RepairBoard.detail(Element.CONTACTS,STRIP-7,EDGE-10,194,81,false);
        for(int i=0;i<6;i++){
            int x=STRIP+i*PITCH,v=d[o+ZONES+i];
            panel(x+2,EDGE-2,PITCH-4,BOTTOM-EDGE+5,contact(mx,my)==i?TEXT:INK,GOLD);
            box(x+5,EDGE+1,3,BOTTOM-EDGE-2,0xffffeca0);
            int dirt=(BOTTOM-EDGE)*(100-v)/100;
            box(x+3,EDGE,PITCH-6,dirt,0xff725e43);
            for(int k=0;k<dirt-4;k+=6)box(x+4+(k*7+i*5)%14,EDGE+k,7,4,0xff4a433a);
            bar(x+3,BOTTOM+8,PITCH-6,v,GREEN);
        }
    }

    private static void heater(Element e,int[] d,int o,int mx,int my){
        int t=d[o+ZONES],power=d[o+CONTROL];
        int tone=t<LOW?BLUE:t>HIGH?RED:GREEN;
        panel(8,21,99,81,RIM,DARK);
        for(int i=0;i<8;i++)box(13,25+i*9,89,6,((40+2*t)<<24)|0x00ff622d);
        detail(e,57,61,false);
        panel(112,21,120,81,RIM,PANEL);
        label(t+"°",116,29,112,tone);
        box(122,42,100,6,INK);
        box(122+LOW,42,HIGH-LOW+1,6,GREEN);
        box(121+t,40,3,10,TEXT);
        label(tr("target")+" "+LOW+"–"+HIGH+"°",114,56,116,GREEN);
        label(tr("power")+" "+power+"%",114,82,116,TEXT);
        panel(10,110,220,24,Math.abs(my-SLIDER)<=12?BLUE:RIM,PANEL);
        box(20,SLIDER-2,200,4,INK);
        box(20,SLIDER-2,2*power,4,GOLD);
        int x=20+power*2;
        panel(x-5,SLIDER-8,11,16,INK,METAL);
        box(x,SLIDER-5,1,10,TEXT);
        label("-",11,SLIDER-4,8,TEXT);
        label("+",221,SLIDER-4,8,TEXT);
    }

    private static void transfer(Element e,boolean air,boolean lift,int[] d,int o,int mx,int my){
        boolean dragging=(d[o+FLAGS]&DRAGGING)!=0;
        int angle=d[o+CONTROL];
        int to=angle!=0?RED:GREEN;
        panel(CX-46,CY-36,93,73,lift?GOLD:to,0xff1a3731);
        detail(e,CX,CY,!lift||dragging);
        panel(TRAY-26,CY-32,53,65,lift?to:GOLD,DARK);
        for(int k=0;k<4;k++){
            int h=k*8;
            box(146+h,74,4,4,angle==0?GREEN:RIM);
            int x=146+h+(lift?0:3);
            box(x,71,2,3,angle==0?GREEN:RIM);
            box(x,78,2,3,angle==0?GREEN:RIM);
        }
        if(air&&!lift){
            box(CX-43,CY-33,6,6,GOLD);
            label((angle*90)+"°",TRAY-25,CY+40,51,angle==0?GREEN:GOLD);
        }
        if(!lift||dragging){
            int x=dragging?Math.max(17,Math.min(W-17,mx)):TRAY;
            int y=dragging?Math.max(18,Math.min(H-18,my)):CY;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x,y,0);
            GlStateManager.rotate(90*angle,0,0,1);
            RepairBoard.detail(e,-16,-16,32,32,false);
            if(air&&!lift)box(-16,-16,5,5,GOLD);
            GlStateManager.popMatrix();
        }
    }

    static void draw(Tool tool,Element element,Action action,int[] d,int o,int mx,int my){
        Stage stage=stage(d,o);
        boolean install=(d[o+FLAGS]&INSTALLING)!=0;
        if((action==Action.OPEN||action==Action.CLOSE)&&element==Element.BASE)element=null;
        box(0,0,W,H,INK);
        box(0,0,W,18,PANEL);
        label(tr(key(stage,install)),3,5,194,(d[o+FLAGS]&MISS)!=0?GOLD:TEXT);
        label(progress(d,o)+"%",197,5,40,GREEN);
        bar(7,137,W-14,progress(d,o),GREEN);
        if(stage!=Stage.REGULATE&&stage!=Stage.PROBE&&stage!=Stage.POLISH)pcb(163);
        int cursor=-1;
        switch(stage){
            case PROBE:probe(element,d,o,mx,my);cursor=0;break;
            case SOLDER:solder(element,d,o,mx,my);cursor=1;break;
            case REFLOW:heatMap(element,d,o,mx,my);cursor=2;break;
            case TURN:screws(element,d,o,mx,my,install);cursor=3;break;
            case PRESS:press(element,d,o,mx,my,install);cursor=5;break;
            case POLISH:clean(d,o,mx,my);cursor=4;break;
            case REGULATE:heater(element,d,o,mx,my);break;
            case LIFT:case PLACE:transfer(element,tool==Tool.AIR,stage==Stage.LIFT,d,o,mx,my);cursor=5;break;
            default:break;
        }
        if(cursor<0||mx<0||my<0||mx>=W||my>=H)restoreCursor();
        else cursor(cursor,mx,my);
    }

    // Sprite tips are at (3,28) in all six 32px cells. Drawing in GUI space makes
    // both the hotspot and the size follow GUI Scale. Hosts without native cursor
    // support retain their standard pointer underneath the sprite.
    private static void cursor(int index,int x,int y){
        if(!hidden&&!unavailable){
            try{
                if((Cursor.getCapabilities()&Cursor.CURSOR_ONE_BIT_TRANSPARENCY)==0)unavailable=true;
                else{
                    if(blank==null){
                        int size=Math.max(1,Cursor.getMinCursorSize());
                        blank=new Cursor(size,size,0,0,1,BufferUtils.createIntBuffer(size*size),null);
                    }
                    previous=Mouse.setNativeCursor(blank);
                    hidden=true;
                }
            }catch(LWJGLException|RuntimeException ex){unavailable=true;}
        }
        int left=x-3,top=y-28,dx=Math.max(0,-left),dy=Math.max(0,-top);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TOOLS);
        GlStateManager.color(1,1,1,1);
        GlStateManager.enableBlend();
        Gui.drawModalRectWithCustomSizedTexture(left+dx,top+dy,32*index+dx,dy,
            Math.min(32,W-left)-dx,Math.min(32,H-top)-dy,192,32);
        GlStateManager.disableBlend();
    }

    static void restoreCursor(){
        if(!hidden)return;
        try{
            if(Mouse.isCreated()&&Mouse.getNativeCursor()==blank)Mouse.setNativeCursor(previous);
            hidden=false;
            previous=null;
        }catch(LWJGLException|RuntimeException ex){unavailable=true;}
    }
}
