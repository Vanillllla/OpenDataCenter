package odc;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Mouse;
import static odc.RepairCatalog.*;
import static odc.RepairMenu.*;
import static odc.RepairStand.*;

final class RepairScreen extends GuiContainer {
    private static final int TEXT=0xffeef6f4, SUB=0xffa4c2c9, GOLD=0xffffc456, GREEN=0xff68efc1,
        RED=0xffff8180, DARK=0xff13232b, PANEL=0xff283e48;
    private static final int X=10,Y=31,W=174,H=109;
    private final RepairMenu menu;
    private int realWidth,realHeight,selected=-1,dragged=-1;
    private ItemStack previous=ItemStack.EMPTY;
    private boolean sweeping;

    RepairScreen(RepairMenu menu){
        super(menu);
        this.menu=menu;
        xSize=360;ySize=274;
    }
    private static String tr(String key,Object... values){return I18n.format("gui.odc.repair."+key,values);}
    private static String element(Position p){
        return name(p.factory)+" #"+p.number;
    }
    private static String name(Spare spare){
        return spare==null?tr("vacant"):I18n.format("item.odc."+spare.id+".name");
    }
    static String fault(Position p,int damage){
        return tr(damage==RepairState.DEAD?"destroyed":"damaged",element(p));
    }
    private static String tool(Tool t){return I18n.format("item.odc."+t.id()+".name");}
    @Override public void setWorldAndResolution(Minecraft mc,int w,int h){
        realWidth=w;realHeight=h;
        double scale=Math.max(1,Math.max((xSize+10.0)/w,(ySize+10.0)/h));
        super.setWorldAndResolution(mc,(int)Math.ceil(w*scale),(int)Math.ceil(h*scale));
    }
    private void box(int x,int y,int w,int h,int color){drawRect(x,y,x+w,y+h,color);}
    private void text(String s,int x,int y,int width,int color){
        fontRenderer.drawString(fontRenderer.trimStringToWidth(s,width),x,y,color);
    }
    private void center(String s,int x,int y,int width,int color){
        s=fontRenderer.trimStringToWidth(s,width);
        text(s,x+(width-fontRenderer.getStringWidth(s))/2,y,width,color);
    }
    private boolean in(int x,int y,int left,int top,int w,int h){
        return x>=left&&x<left+w&&y>=top&&y<top+h;
    }
    private int count(){return menu.mode()!=null&&menu.mode()!=Tool.METER?9:menu.layout().size();}
    private int cols(int n){return n<=3?n:n<=9?3:n<=12?4:n<=20?5:n<=30?6:8;}
    private int cell(int x,int y){
        int n=count();
        if(n==0||!in(x,y,X,Y,W,H))return -1;
        int c=cols(n),w=W/c,h=H/((n+c-1)/c);
        int i=(y-Y)/h*c+(x-X)/w;
        return (x-X)/w<c&&i<n&&in(x,y,X+i%c*w+1,Y+i/c*h+1,w-2,h-2)?i:-1;
    }
    private void button(String label,int y,int xMouse,int yMouse,boolean enabled){
        boolean over=enabled&&in(xMouse,yMouse,196,y,155,17);
        box(196,y,155,17,!enabled?0xff344851:over?0xff358572:0xff236353);
        box(196,y,3,17,enabled?GREEN:SUB);
        center(label,200,y+5,147,enabled?TEXT:SUB);
    }
    private void board(int x,int y,ItemStack stack){
        int n=count();
        if(n==0){
            center(tr("insert"),X,71,W,TEXT);
            center(tr("insert_hint"),X,87,W,SUB);
            return;
        }
        Tool mode=menu.mode();
        int c=cols(n),w=W/c,h=H/((n+c-1)/c),hover=cell(x,y);
        List<Position> layout=menu.layout();
        for(int i=0;i<n;i++){
            int left=X+i%c*w, top=Y+i/c*h;
            boolean target=mode!=null&&i==menu.data[TARGET], focus=mode==null&&selected==i;
            boolean schematic=mode==null||mode==Tool.METER;
            int fault=schematic?RepairState.visible(stack,layout.get(i)):0;
            int edge=target?GOLD:focus?GREEN:hover==i?TEXT:fault!=0?RED:0xff477567;
            box(left+1,top+1,w-2,h-2,edge);
            box(left+2,top+2,w-4,h-4,target?0xff68552a:0xff244d42);
            int cx=left+w/2,cy=top+h/2;
            if(schematic){
                Position p=layout.get(i);
                Spare actual=RepairState.installed(stack,p);
                if(actual==null){
                    box(left+2,top+2,w-4,h-4,DARK);
                    center("–",left,cy-4,w,target?GOLD:SUB);
                    continue;
                }
                int rw=Math.min(24,w/2-5),rh=Math.min(11,h/2-4);
                for(int k=-rw+2;k<rw;k+=5)box(cx+k,cy-rh-2,2,2*rh+4,0xffd0ad68);
                box(cx-rw,cy-rh,2*rw,2*rh,DARK);
                String label=p.element.name().replace("_DIE","").replace("_IC","").replace("CAPACITOR","CAP")
                        .replace("REGULATOR","VRM").replace("CONTACTS","PIN").replace("BEARING","BRG");
                if(fontRenderer.getStringWidth(label+p.number)>2*rw-1)label=label.substring(0,1);
                center(label+p.number,cx-rw,cy-4,2*rw,fault!=0?RED:target?GOLD:actual!=p.factory?0xff77cfff:TEXT);
            }else{
                int pad=target?GOLD:0xff89a8ac;
                switch(mode){
                    case MECHANIC:
                        if(i%2==0&&i!=4){
                            box(cx-8,cy-10,16,20,DARK);box(cx-11,cy-7,22,14,DARK);
                            box(cx-6,cy-8,12,16,pad);box(cx-9,cy-5,18,10,pad);
                            box(cx-6,cy-1,12,2,DARK);box(cx-1,cy-5,2,10,DARK);
                        }else for(int dx=-12;dx<=12;dx+=4)box(cx+dx,cy-9,2,18,DARK);
                        break;
                    case CLEANER:
                        for(int dx=-12;dx<=12;dx+=6){
                            box(cx+dx-1,cy-12,5,24,DARK);
                            box(cx+dx,cy-11,3,22,target?GOLD:0xffb38255);
                        }
                        break;
                    case HEATER:
                        for(int dy=-10;dy<=10;dy+=5)
                            box(cx-18,cy+dy,36,3,target?GOLD:0xff71372b+menu.data[STEP]*0x000c0400);
                        break;
                    case AIR:
                        for(int dx=-15;dx<=15;dx+=5)box(cx+dx,cy-12,2,24,pad);
                        box(cx-18,cy-9,37,18,DARK);
                        box(cx-14,cy-6,29,12,target?0xffff8035:0xff385161);
                        break;
                    case IRON:
                        box(cx-24,cy-1,48,3,0xffa07c4a);
                        box(cx-10,cy-9,20,18,DARK);
                        box(cx-8,cy-7,16,14,pad);
                        box(cx-5,cy-4,10,8,target?0xffff8035:0xff49626c);
                        break;
                    default:break;
                }
            }
            if(target){
                int pulse=(int)(Minecraft.getSystemTime()/75%5);
                box(left+3,top+3,4+pulse,2,GOLD);box(left+w-7-pulse,top+h-5,4+pulse,2,GOLD);
            }
        }
    }

    @Override protected void drawGuiContainerBackgroundLayer(float f,int mx,int my){
        GlStateManager.pushMatrix();
        GlStateManager.translate(guiLeft,guiTop,0);
        box(0,0,xSize,ySize,0xff93a7aa);
        box(2,2,xSize-4,ySize-4,DARK);
        box(4,4,352,19,PANEL);
        box(5,26,184,119,0xff315f51);
        box(192,26,163,119,PANEL);
        box(5,148,350,19,0xff0c191f);
        box(5,170,176,99,PANEL);box(184,170,171,99,PANEL);
        if(menu.stand())box(5,26,184,141,PANEL);
        for(Slot slot:menu.inventorySlots){
            if(!slot.isEnabled())continue;
            box(slot.xPos-1,slot.yPos-1,18,18,0xff627b83);
            box(slot.xPos,slot.yPos,16,16,DARK);
        }
        if(!menu.stand())for(Tool t:Tool.values())if(!menu.tile.has(t)){
            Slot slot=menu.getSlot(1+t.ordinal());
            center(Integer.toString(t.ordinal()+1),slot.xPos,slot.yPos+4,16,SUB);
        }
        GlStateManager.popMatrix();
    }
    private void stand(int x,int y){
        int[] r=menu.report;
        int state=r[STATE];
        text(tr("frame"),171,10,177,SUB);
        for(int i=0;i<RepairStand.SLOTS.length;i++){
            Slot slot=menu.getSlot(RepairTile.STAND+i);
            text(tr("slot_"+i),slot.xPos+20,slot.yPos+4,62,slot.getHasStack()?GREEN:SUB);
        }
        String info=state<0?tr("stand_hint"):state==RepairStand.OVERLOAD?tr("overload"):I18n.format("gui.odc.boot."+state);
        int color=state==ServerSpec.READY?GREEN:state<0?SUB:RED;
        int yLine=34;
        for(String line:fontRenderer.listFormattedStringToWidth(info,149)){
            text(line,198,yLine,149,color);
            yLine+=11;
        }
        button(tr("test"),122,x,y,true);
        if(state==ServerSpec.READY){
            text(tr("cpu_ram",r[CORES],r[MEMORY]),198,57,151,TEXT);
            text(tr("graphics",r[GRAPHICS],r[VRAM]),198,72,151,TEXT);
            text(tr("storage",r[DISK],r[IO]),198,87,151,TEXT);
            text(tr("net",r[NETWORK]),198,102,151,TEXT);
            text(tr("power"),193,179,156,GREEN);
            text(tr("load",r[LOAD],r[SUPPLY]),193,197,156,TEXT);
            text(tr("input",r[INPUT]),193,213,156,TEXT);
            text(tr("cooling",r[COOLING]),193,229,156,TEXT);
            text(tr("airflow",r[AIR]/10.0),193,245,156,TEXT);
        }
    }

    @Override protected void drawGuiContainerForegroundLayer(int mx,int my){
        int x=mx-guiLeft,y=my-guiTop;
        text(tr("inventory"),12,177,160,SUB);
        for(int i=0;i<2;i++){
            int left=6+i*80;
            boolean active=menu.data[PAGE]==i;
            box(left,5,78,17,active?0xff236353:in(x,y,left,5,78,17)?0xff46616c:PANEL);
            center(tr(i==0?"bench":"stand"),left,10,78,active?GREEN:TEXT);
        }
        if(menu.stand()){stand(x,y);return;}
        ItemStack stack=menu.tile.slots.get(0);
        if(previous!=stack){previous=stack;selected=-1;}
        List<Position> layout=menu.layout();
        if(selected>=layout.size())selected=-1;
        Tool mode=menu.mode();
        boolean broken=HardwareDamage.broken(stack);
        text(stack.isEmpty()?tr("equipment"):stack.getDisplayName(),170,10,161,broken?RED:RepairState.incomplete(stack)?GOLD:GREEN);
        board(x,y,stack);
        text(tr("modules"),193,177,159,SUB);
        text(tr("spares"),193,222,159,SUB);
        for(Tool t:Tool.values()){
            Slot slot=menu.getSlot(1+t.ordinal());
            box(slot.xPos,slot.yPos+17,16,2,menu.tile.has(t)?GREEN:0xff65767b);
        }
        int status=menu.data[STATUS];
        if(mode==null){
            boolean known=RepairState.known(stack);
            Position choice=selected<0?null:layout.get(selected);
            boolean valid=broken&&choice!=null&&choice.element.tool!=null&&!RepairState.vacant(stack,choice)
                &&(!known||RepairState.visible(stack,choice)==RepairState.DAMAGED);
            if(choice==null){
                text(known?tr("faults"):tr("select"),198,31,151,SUB);
                int line=44, extra=0;
                if(known)for(Position p:layout){
                    int damage=RepairState.visible(stack,p);
                    if(damage!=0){
                        if(line>66){extra++;continue;}
                        text((damage==RepairState.DEAD?"X ":"! ")+element(p),198,line,151,RED);
                        line+=11;
                    }
                }
                if(extra>0)text("+"+extra,331,31,20,RED);
            }else{
                Spare actual=RepairState.installed(stack,choice);
                text(name(actual),198,31,151,actual==null?GOLD:TEXT);
                text(tool(choice.removalTool()),198,44,151,SUB);
                ItemStack input=menu.spare(choice);
                text(input.isEmpty()?tr("needs",name(choice.factory)):"> "+input.getDisplayName(),198,57,151,input.isEmpty()?SUB:GREEN);
                for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++){
                    Slot slot=menu.getSlot(i);
                    if(RepairState.fits(choice,slot.getStack()))box(slot.xPos,257,16,2,GREEN);
                }
            }
            if(menu.data[SOURCE]!=0)box(menu.getSlot(menu.data[SOURCE]).xPos,235,16,2,GOLD);
            button(tr(choice!=null&&RepairState.vacant(stack,choice)?"mount":"salvage"),84,x,y,choice!=null&&choice.element!=Element.BASE);
            button(tr("scan"),104,x,y,broken);
            button(valid?tr("op_"+choice.element.tool.name().toLowerCase(Locale.ROOT)):tr("operate"),124,x,y,valid);
        }else{
            int step=menu.data[STEP],total=Math.max(1,menu.data[TOTAL]);
            text(tool(mode),198,32,151,GREEN);
            int index=menu.data[SELECTED]-1;
            text(index>=0&&index<layout.size()?element(layout.get(index)):tr("scan"),198,47,151,TEXT);
            boolean two=mode==Tool.IRON||mode==Tool.AIR||mode==Tool.MECHANIC;
            text(menu.data[ACTION]!=0?tr(menu.data[ACTION]==RepairGame.Action.REMOVE.ordinal()?"salvage":"mount"):
                two?tr(step*2<total?"remove":"install"):tr("op_"+mode.name().toLowerCase(Locale.ROOT)),198,64,151,GOLD);
            text(tr("progress",step,total),198,82,151,SUB);
            box(198,95,151,6,DARK);box(198,95,151*step/total,6,GREEN);
            button(tr("cancel"),121,x,y,true);
            if(in(x,y,X,Y,W,H)){
                RenderHelper.enableGUIStandardItemLighting();
                itemRender.renderItemIntoGUI(new ItemStack(Hardware.REPAIR_ITEMS.get(mode.id())),x+4,y-15);
                RenderHelper.disableStandardItemLighting();
            }
        }
        String info=status!=0?tr("result_"+RepairState.Result.values()[status].name().toLowerCase(Locale.ROOT)):
            mode!=null?tr(sweep(mode)?"sweep":"click"):tr("hint");
        if(mode==null&&selected>=0&&status==0&&in(x,y,196,124,155,17)){
            Position p=layout.get(selected);
            if(p.element.tool!=null)info=tool(p.element.tool)+(p.element.replaceable()?" • "+name(p.factory):"");
        }
        text(info,10,154,340,status==RepairState.Result.READY.ordinal()?GREEN:status==0?TEXT:GOLD);
    }

    @Override public void drawScreen(int mx,int my,float f){
        int x=Mouse.getX()*width/mc.displayWidth,y=height-Mouse.getY()*height/mc.displayHeight-1;
        GlStateManager.pushMatrix();
        try{
            GlStateManager.scale(realWidth/(double)width,realHeight/(double)height,1);
            drawDefaultBackground();
            super.drawScreen(x,y,f);
            renderHoveredToolTip(x,y);
            if(!menu.stand()&&menu.mode()==null&&mc.player.inventory.getItemStack().isEmpty()){
                int i=cell(x-guiLeft,y-guiTop);
                if(i>=0){
                    Position p=menu.layout().get(i);
                    int damage=RepairState.visible(menu.tile.slots.get(0),p);
                    List<String> lines=new java.util.ArrayList<>();
                    lines.add(damage==0?element(p):"§c"+fault(p,damage));
                    lines.add(tr("installed",name(RepairState.installed(menu.tile.slots.get(0),p))));
                    lines.add("§7"+tool(p.removalTool()));
                    lines.add("§b"+tr("compatible"));
                    for(Spare part:p.choices)lines.add(name(part)+(part.sale?"":" • "+tr("donor")));
                    drawHoveringText(lines,x,y);
                }
                for(Tool t:Tool.values()){
                    Slot slot=menu.getSlot(1+t.ordinal());
                    if(!slot.getHasStack()&&in(x-guiLeft,y-guiTop,slot.xPos,slot.yPos,16,16))drawHoveringText(tool(t),x,y);
                }
            }
        }finally{GlStateManager.popMatrix();}
    }

    private boolean sweep(Tool tool){return tool==Tool.CLEANER||tool==Tool.AIR||tool==Tool.HEATER;}
    private void send(int action){mc.playerController.sendEnchantPacket(menu.windowId,action);}
    @Override protected void mouseClicked(int mx,int my,int button)throws IOException{
        int x=mx-guiLeft,y=my-guiTop;
        if(menu.mode()==null&&mc.player.inventory.getItemStack().isEmpty()){
            if(button==0&&in(x,y,menu.stand()?6:86,5,78,17)){send(TAB);selected=-1;return;}
            if(menu.stand()&&button==0&&in(x,y,196,122,155,17)){send(TEST);return;}
            if(!menu.stand()&&button==1&&in(x,y,195,239,156,16)){
                send(TRAY+(x-195)/20);
                return;
            }
        }
        if(!menu.stand()&&button==0&&mc.player.inventory.getItemStack().isEmpty()){
            int i=cell(x,y);
            if(menu.mode()!=null){
                if(in(x,y,196,121,155,17))send(CANCEL);
                else if(i>=0){
                    sweeping=sweep(menu.mode());
                    dragged=i;
                    send(HIT+i);
                }
                return;
            }
            if(i>=0){selected=i;menu.data[STATUS]=0;return;}
            if(in(x,y,196,84,155,17)&&selected>=0){send(CHANGE+selected);return;}
            if(HardwareDamage.broken(menu.tile.slots.get(0))){
                if(in(x,y,196,104,155,17)){send(SCAN);return;}
                if(in(x,y,196,124,155,17)&&selected>=0){send(START+selected);return;}
            }
        }
        if(menu.mode()==null)super.mouseClicked(mx,my,button);
    }
    @Override protected void mouseClickMove(int x,int y,int button,long time){
        if(menu.mode()==null){super.mouseClickMove(x,y,button,time);return;}
        int i=cell(x-guiLeft,y-guiTop);
        if(sweeping&&button==0&&i!=dragged&&i==menu.data[TARGET]){
            dragged=i;
            send(HIT+i);
        }
    }
    @Override protected void mouseReleased(int x,int y,int button){
        sweeping=false;
        dragged=-1;
        super.mouseReleased(x,y,button);
    }
}
