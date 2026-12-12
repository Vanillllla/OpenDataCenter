package odc;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import static odc.RepairCatalog.*;
import static odc.RepairGame.Action;
import static odc.RepairMenu.*;
import static odc.RepairStand.*;
import static odc.RepairState.Result;

final class RepairScreen extends GuiContainer {
    private static final int TEXT=0xffeef6f4,SUB=0xffa4c2c9,GOLD=0xffffc456,GREEN=0xff68efc1,
        RED=0xffff8180,DARK=0xff13232b,PANEL=0xff253b46,EDGE=0xff44636e,INK=0xff0c191f;
    private static final int X=9,Y=46,W=RepairBoard.W,H=RepairBoard.H,R=256,RW=168;
    private final RepairMenu menu;
    private final List<String> tip=new ArrayList<>();
    private int realWidth,realHeight,selected=-1,layer,mx,my,panX,panY,lastX,lastY;
    private int zoom=1,sampleTick,lastButtons,session,pin,clicked;
    private int clickX,clickY;
    private boolean dragging,hiddenStatus,release;
    private ItemStack previous=ItemStack.EMPTY;
    private RepairBoard board;
    private RepairMetrics stats;

    RepairScreen(RepairMenu menu){
        super(menu);
        this.menu=menu;
        xSize=430;ySize=314;
    }
    private static String tr(String key,Object... values){return I18n.format("gui.odc.repair."+key,values);}
    private static String element(Position p){return name(p.factory)+" #"+p.number;}
    private static String name(Spare spare){return spare==null?tr("vacant"):I18n.format("item.odc."+spare.id+".name");}
    static String fault(ItemStack stack,Position p,int damage){
        return tr(damage==RepairState.DEAD?"destroyed":"damaged",name(RepairState.installed(stack,p))+" #"+p.number);
    }
    private static String tool(Tool t){return I18n.format("item.odc."+t.id()+".name");}
    private String result(Result r){return tr("result_"+r.name().toLowerCase(Locale.ROOT));}
    private String condition(Position p){
        if(RepairState.vacant(previous,p))return "§6"+tr("vacant");
        if(!RepairState.checked(previous,p))return "§7"+tr("unknown");
        int d=RepairState.visible(previous,p);
        return (d==0?"§a":"§c")+tr("condition_"+d);
    }
    @Override public void setWorldAndResolution(Minecraft mc,int w,int h){
        realWidth=w;realHeight=h;
        double scale=Math.max(1,Math.max((xSize+8.0)/w,(ySize+8.0)/h));
        super.setWorldAndResolution(mc,(int)Math.ceil(w*scale),(int)Math.ceil(h*scale));
    }
    private void box(int x,int y,int w,int h,int color){drawRect(x,y,x+w,y+h,color);}
    private boolean in(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void text(String s,int x,int y,int w,int color){
        if(fontRenderer.getStringWidth(s)>w){
            if(in(x,y-1,w,11))tip.add(s);
            s=fontRenderer.trimStringToWidth(s,w-9)+"...";
        }
        fontRenderer.drawString(s,x,y,color);
    }
    private void center(String s,int x,int y,int w,int color){
        int shift=Math.max(0,(w-fontRenderer.getStringWidth(s))/2);
        text(s,x+shift,y,w-shift,color);
    }
    private void button(String label,int x,int y,int w,boolean enabled){
        box(x,y,w,16,!enabled?0xff30454e:in(x,y,w,16)?0xff358572:0xff20574f);
        box(x,y,2,16,enabled?GREEN:EDGE);
        center(label,x+3,y+4,w-6,enabled?TEXT:SUB);
    }

    private void resetView(){zoom=1;panX=panY=0;dragging=false;}
    private void layer(int number){
        layer=(number+board.layers())%board.layers();
        selected=-1;
        resetView();
    }
    private void refresh(){
        ItemStack stack=menu.tile.slots.get(0);
        // Vanilla replaces changed slot stacks. Never discard the selection just
        // because a meter reading or one installed part arrived in a slot update.
        if(stack!=previous||board!=null&&board.part!=Hardware.part(stack.getItem())){
            Part model=Hardware.part(stack.getItem());
            boolean changed=board==null||board.part!=model;
            boolean opened=stats!=null&&stats.open;
            previous=stack;
            stats=model==null?null:new RepairMetrics(stack);
            board=model==null?null:RepairBoard.of(model);
            if(changed)pin=0;
            if(board==null){selected=-1;resetView();}
            else if(changed||opened!=stats.open)layer(stats.open?board.openLayer():0);
        }
        if(pin!=menu.data[SOURCE]){
            pin=menu.data[SOURCE];
            if(pin!=0&&board!=null){
                int first=-1;
                for(int i=0;i<board.positions.size();i++)if(RepairState.fits(board.positions.get(i),menu.pinned())){
                    if(board.visible(layer,board.spots[i]))return;
                    if(first<0)first=i;
                }
                if(first>=0)layer(board.indexOf(first));
            }
        }
    }
    private int hit(){
        return board==null||!in(X,Y,W,H)?-1:board.hit(layer,(mx-X+panX)/zoom,(my-Y+panY)/zoom);
    }
    private void drawWork(){
        if(board==null){
            center(tr("insert"),X,102,W,TEXT);
            center(tr("insert_hint"),X,116,W,SUB);
            return;
        }
        if(menu.mode()==null){
            button("<",X,27,17,board.layers()>1);
            center((layer+1)+"/"+board.layers()+" "+tr(board.layer(layer)),X+17,31,96,TEXT);
            button(">",X+113,27,17,board.layers()>1);
            if(RepairState.covered(stats.base))action(stats.open?Action.CLOSE:Action.OPEN,null,X+134,27,106);
            else center(tr("zoom",zoom),X+134,31,106,SUB);
        }else text(tool(menu.mode()),X+3,31,W-6,GREEN);
        GlStateManager.pushMatrix();
        try{
            GlStateManager.translate(X,Y,0);
            if(menu.mode()!=null){
                boolean over=in(X,Y,W,H);
                RepairGameView.draw(menu.mode(),gameElement(),gameAction(),menu.data,GAME,over?mx-X:-1,over?my-Y:-1);
            }else{
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
                int sx=(guiLeft+X)*mc.displayWidth/width,sy=(height-guiTop-Y-H)*mc.displayHeight/height;
                GL11.glScissor(sx,sy,(guiLeft+X+W)*mc.displayWidth/width-sx,(height-guiTop-Y)*mc.displayHeight/height-sy);
                GlStateManager.translate(-panX,-panY,0);
                GlStateManager.scale(zoom,zoom,1);
                board.draw(layer,previous,menu.pinned(),selected,hit());
            }
        }finally{
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GlStateManager.popMatrix();
            GlStateManager.color(1,1,1,1);
        }
    }

    private static String delta(int change,String unit){
        return change==0?"":(change>0?" §b(+":" §c(")+change+unit+")§r";
    }
    private static String number(double value){return String.valueOf(Math.round(value*100)/100.0);}
    private String value(int v,int stock,String unit,boolean lost){
        return lost?"§c0"+unit+delta(-v,unit):v+unit+delta(v-stock,unit);
    }
    private void metrics(){
        Part p=stats.model,b=stats.base;
        int x=R+6,w=RW-12;
        String state=stats.broken?tr("offline"):stats.incomplete?tr("disassembled"):tr("condition_0");
        text(state,x,30,w-49,stats.broken?RED:stats.incomplete?GOLD:GREEN);
        text(stats.checked+"/"+stats.count,R+RW-44,30,40,SUB);
        if(in(R+RW-46,27,46,13))tip.add(tr("checks",stats.checked,stats.count));
        String memory=stats.memory+" "+stats.installedGB+" GB"+delta(stats.installedGB-b.gb*Math.max(1,b.chips)," GB");
        if(stats.installedGB!=stats.availableGB)
            memory=stats.memory+" "+stats.availableGB+" GB"+delta(stats.availableGB-stats.installedGB," GB");
        String watts=value(p.watts,b.watts," W",false);
        String first,second,third=watts,fourth="";
        switch(p.kind){
            case BOARD:
                first=p.socketName()+"  "+p.memoryName();
                second=p.sockets+" CPU   "+p.ramSlots+" DIMM   "+p.pciSlots+" PCIe";
                third=p.m2Slots+" M.2   "+p.sataSlots+" SATA   "+watts;
                break;
            case CPU:
                first=p.socketName()+"  "+p.memoryName();
                second=value(p.cores,b.cores,"",stats.lost(Element.CPU_DIE))+" × "+p.mhz+" MHz";
                break;
            case GPU:
                first=memory;
                second=(p.chips-stats.lostDies)+" GPU"+delta(-stats.lostDies,"")+" × "+p.mhz+" MHz";
                third=watts+"  "+number(p.heatCapacity)+" J/K";
                break;
            case RAM:first=memory;second=p.mhz+" MHz";break;
            case NIC:first=p.pcieName();second=value(p.mbps,b.mbps," Mb/s",stats.lost(Element.NIC_IC));break;
            case PSU:first=value(p.watts,b.watts," W",stats.lost(Element.FUSE,Element.MOSFET));second=tr("efficiency",p.efficiency);third="";break;
            case FAN:
                first=stats.lost(Element.MOTOR,Element.BEARING)?"§c0 W/K":number(p.conductance)+" W/K"+
                    (p.conductance>b.conductance?" §b(+"+number(p.conductance-b.conductance)+")":"");
                second=watts;third="";break;
            case CPU_COOLER:case GPU_COOLER:
                first=tr("cooling",value(p.coolingWatts,b.coolingWatts,"",!stats.unavailable.isEmpty()));
                second=Math.round(p.resistance*10000)/10000.0+" K/W";break;
            default:
                first=p.storageInterfaceName+" "+memory;
                second=value(p.speed,b.speed," MB/s",stats.lost(Element.DISK_IC,Element.PLATTER,Element.MOTOR));
        }
        if(stats.installedGB!=stats.availableGB)fourth=tr("fitted",stats.installedGB);
        else if(!stats.unavailable.isEmpty())fourth="§c"+tr("unavailable",tr("loss_"+loss(stats.unavailable.iterator().next())));
        else if(p.criticalC>0)fourth=tr("limit",p.criticalC);
        text(first,x,43,w,TEXT);text(second,x,54,w,TEXT);text(third,x,65,w,TEXT);text(fourth,x,76,w,SUB);
        if(in(R,41,RW,47)){
            for(String line:p.details())tip.add(line);
            for(Position pos:board.positions)if(RepairState.visible(previous,pos)>0)tip.add("§c"+fault(previous,pos,RepairState.visible(previous,pos)));
        }
    }
    private String loss(Element element){
        switch(element){
            case DRAM:case VRAM:case NAND:return "memory";
            case MOTOR:return stats.base.kind==Part.Kind.FAN?"cooling":"io";
            case FAN:case PIPE:case SEAL:case MOUNT:case BEARING:return "cooling";
            case CPU_DIE:case GPU_DIE:return "compute";
            case DISK_IC:case PLATTER:case CONTACTS:case SOCKET:case NIC_IC:return "io";
            case CHIPSET:case BASE:return "board";
            default:return "power";
        }
    }
    private Action gameAction(){return Action.values()[menu.data[ACTION]];}
    private Position gamePosition(){
        int index=menu.data[SELECTED]-1;
        return index<0||index>=menu.layout().size()?null:menu.layout().get(index);
    }
    private Element gameElement(){Position p=gamePosition();return p==null?menu.coverElement():p.element;}
    private String label(Action op,Position pos){
        switch(op){
            case SCAN:return tr("probe");
            case OPEN:return tr(stats.base.kind==Part.Kind.GPU?"lift":"open");
            case CLOSE:return tr(stats.base.kind==Part.Kind.GPU?"refit":"close");
            case REMOVE:return tr(pos.removalTool()==Tool.IRON?"unsolder":pos.removalTool()==Tool.AIR?"desolder":"salvage");
            case INSTALL:return tr("mount");
            default:return tr("op_"+pos.element.tool.name().toLowerCase(Locale.ROOT));
        }
    }
    private void action(Action op,Position pos,int x,int y,int w){
        Result why=menu.reason(op,pos);
        button(label(op,pos),x,y,w,why==Result.IDLE);
        if(!in(x,y,w,16))return;
        Tool module=required(op,pos);
        if(why==Result.TOOL)tip.add("§6"+tr("needs_tool",tool(module)));
        else if(why!=Result.IDLE)tip.add("§6"+result(why));
        else tip.add("§b"+tool(module));
        if(consumes(op,pos)){
            if(op==Action.SERVICE)tip.add(tr("discard"));
            ItemStack input=menu.spare(pos);
            tip.add(input.isEmpty()?tr("needs",name(pos.factory)):input.getDisplayName());
        }
    }
    private int actionCode(Action op){
        switch(op){
            case OPEN:return OPEN;
            case CLOSE:return CLOSE;
            case SCAN:return SCAN+selected;
            case SERVICE:return START+selected;
            default:return CHANGE+selected;
        }
    }
    private Action[] actions(Position pos){
        if(menu.data[PAGE]==1)return new Action[]{Action.SCAN};
        if(RepairState.vacant(previous,pos))return new Action[]{Action.INSTALL};
        if(pos.element==Element.BASE)return new Action[]{Action.SERVICE,Action.SCAN};
        if(pos.element.tool==null||!stats.broken||RepairState.visible(previous,pos)==RepairState.DEAD)
            return new Action[]{Action.REMOVE,Action.SCAN};
        return new Action[]{Action.SERVICE,Action.REMOVE,Action.SCAN};
    }
    private void detail(){
        if(board==null){
            center(tr("select"),R,56,RW,SUB);
            return;
        }
        metrics();
        if(menu.mode()!=null){
            int progress=RepairGameView.progress(menu.data,GAME);
            text(label(gameAction(),gamePosition()),R+6,98,RW-12,GREEN);
            text(gamePosition()==null?tr("layer_cover"):element(gamePosition()),R+6,110,RW-12,TEXT);
            text(tr("work",progress),R+6,132,RW-12,SUB);
            box(R+6,146,RW-12,5,INK);box(R+6,146,(RW-12)*progress/100,5,GREEN);
            button(tr("cancel"),R,174,RW,true);
            return;
        }
        if(selected<0){
            String hint=menu.data[PAGE]==1?(!stats.broken?result(Result.BROKEN_ONLY):!menu.tile.has(Tool.METER)?
                tr("needs_tool",tool(Tool.METER)):tr("probe_hint")):tr("select");
            int y=99;
            for(String line:fontRenderer.listFormattedStringToWidth(hint,RW-12)){
                text(line,R+6,y,RW-12,SUB);y+=10;
            }
            y=137;
            for(Position p:board.positions)if(RepairState.visible(previous,p)>0){
                text((RepairState.visible(previous,p)==RepairState.DEAD?"X ":"! ")+name(RepairState.installed(previous,p))+" #"+p.number,R+5,y,RW-10,RED);y+=13;
            }
            return;
        }
        Position p=board.positions.get(selected);
        Spare actual=RepairState.installed(previous,p);
        text((actual==null?element(p):name(actual)+" #"+p.number),R+5,97,RW-10,TEXT);
        text(condition(p),R+5,109,RW-10,SUB);
        ItemStack spare=menu.spare(p);
        text(spare.isEmpty()?tool(menu.data[PAGE]==1?Tool.METER:p.removalTool()):"> "+spare.getDisplayName(),
            R+5,121,RW-10,spare.isEmpty()?SUB:GREEN);
        int y=136;
        for(Action op:actions(p)){action(op,p,R,y,RW);y+=19;}
    }

    @Override protected void drawGuiContainerBackgroundLayer(float f,int mouseX,int mouseY){
        GlStateManager.pushMatrix();
        GlStateManager.translate(guiLeft,guiTop,0);
        box(0,0,xSize,ySize,EDGE);box(2,2,xSize-4,ySize-4,DARK);
        box(5,5,420,18,PANEL);
        box(5,26,248,166,INK);
        box(R,26,RW,62,PANEL);box(R,91,RW,41,PANEL);
        if(menu.stand()){box(5,26,248,166,PANEL);box(R,26,RW,145,PANEL);}
        box(5,195,420,18,INK);
        box(5,216,176,93,PANEL);box(184,216,241,93,PANEL);
        for(Slot slot:menu.inventorySlots){
            if(!slot.isEnabled())continue;
            box(slot.xPos-1,slot.yPos-1,18,18,slot.slotNumber==0?GREEN:EDGE);
            box(slot.xPos,slot.yPos,16,16,INK);
        }
        if(!menu.stand())for(Tool t:Tool.values())if(!menu.tile.has(t)){
            Slot slot=menu.getSlot(1+t.ordinal());
            center(Integer.toString(t.ordinal()+1),slot.xPos,slot.yPos+4,16,SUB);
        }
        GlStateManager.popMatrix();
    }
    private void stand(){
        int[] r=menu.report;
        int state=r[STATE];
        text(tr("frame"),218,10,199,SUB);
        for(int i=0;i<RepairStand.SLOTS.length;i++){
            Slot slot=menu.getSlot(RepairTile.STAND+i);
            text(tr("slot_"+i),slot.xPos+21,slot.yPos+4,91,slot.getHasStack()?GREEN:SUB);
        }
        String info=state<0?tr("stand_hint"):state==RepairStand.OVERLOAD?tr("overload"):I18n.format("gui.odc.boot."+state);
        int color=state==ServerSpec.READY?GREEN:state<0?SUB:RED;
        int row=36;
        for(String line:fontRenderer.listFormattedStringToWidth(info,RW-14)){
            text(line,R+7,row,RW-14,color);row+=11;
        }
        button(tr("test"),R,174,RW,true);
        text(tr("power"),194,221,222,SUB);
        if(state==ServerSpec.READY){
            text(tr("cpu_ram",r[CORES],r[MEMORY]),R+7,80,RW-14,TEXT);
            text(tr("graphics",r[GRAPHICS],r[VRAM]),R+7,98,RW-14,TEXT);
            text(tr("storage",r[DISK],r[IO]),R+7,116,RW-14,TEXT);
            text(tr("net",r[NETWORK]),R+7,134,RW-14,TEXT);
            text(tr("load",r[LOAD],r[SUPPLY]),194,237,222,TEXT);
            text(tr("input",r[INPUT]),194,253,222,TEXT);
            text(tr("cooling",r[COOLING]),194,269,222,TEXT);
            text(tr("airflow",r[AIR]/10.0),194,285,222,TEXT);
        }
        text(tr("stand_hint"),11,200,408,SUB);
    }
    private void tools(){
        text(tr("modules"),194,221,222,SUB);
        text(tr("spares"),194,266,222,SUB);
        for(Tool t:Tool.values()){
            Slot slot=menu.getSlot(1+t.ordinal());
            box(slot.xPos,253,16,2,menu.tile.has(t)?GREEN:EDGE);
            if(!slot.getHasStack()&&in(slot.xPos,slot.yPos,16,16))tip.add(tool(t));
        }
        for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++){
            Slot slot=menu.getSlot(i);
            if(i==menu.data[SOURCE])box(slot.xPos-1,278,18,2,GOLD);
            if(selected<0||!slot.getHasStack()||menu.mode()!=null)continue;
            Position p=board.positions.get(selected);
            boolean fits=RepairState.fits(p,slot.getStack());
            if(fits)box(slot.xPos-1,298,18,2,GREEN);
            if(!in(slot.xPos,slot.yPos,16,16))continue;
            tip.addAll(getItemToolTip(slot.getStack()));
            Spare s=Hardware.variant(slot.getStack());
            if(fits){
                tip.add("§a"+tr("fits",element(p)));
                if(s.mib>0){
                    Spare current=RepairState.installed(previous,p);
                    int diff=s.mib-(current==null?0:current.mib);
                    tip.add(s.family+"  "+s.mib+" MiB"+delta(diff," MiB"));
                }
            }else if(RepairState.damage(slot.getStack())!=0)tip.add("§c"+tr("damaged_spare"));
            else if(s==null||s.element!=p.element)tip.add("§c"+tr("wrong_type",name(p.factory)));
            else if(!s.family.equals(p.factory.family))tip.add("§c"+tr("family",p.factory.family));
            else tip.add("§c"+(s.sale?tr("range",p.factory.mib,p.factory.mib*2):tr("donor")));
        }
    }
    private void hover(Position p){
        tip.add(element(p));
        tip.add(condition(p));
        tip.add(tr("installed",name(RepairState.installed(previous,p))));
        if(stats.broken)tip.add("§7"+tool(Tool.METER));
        tip.add("§7"+tool(p.removalTool()));
        if(p.element.tool!=null&&p.element.tool!=p.removalTool())tip.add("§7"+tool(p.element.tool));
        if(RepairState.covered(stats.base)&&!stats.open&&p.element!=Element.FAN)tip.add("§6"+result(Result.COVERED));
        if(p.element==Element.BASE&&!RepairState.emptyBase(previous))tip.add("§6"+result(Result.STRIP));
        tip.add("§b"+tr("compatible"));
        for(Spare s:p.choices){
            tip.add(name(s)+(s.sale?"":" • "+tr("donor")));
            if(s.sale)tip.add("§7ODigiKey • "+s.id);
        }
    }
    private void status(){
        Result r=hiddenStatus?Result.IDLE:Result.values()[menu.data[STATUS]];
        String info;
        if(menu.mode()!=null)info=RepairGameView.hint(menu.data,GAME);
        else if(r!=Result.IDLE)info=result(r);
        else if(menu.data[PAGE]==1)info=tr("probe_hint");
        else info=tr("navigation");
        int color=r==Result.READY||r==Result.GOOD?GREEN:r==Result.FAULT||r==Result.FAILED||r==Result.DESTROYED?RED:r==Result.IDLE?TEXT:GOLD;
        text(info,11,200,408,color);
    }

    @Override protected void drawGuiContainerForegroundLayer(int x,int y){
        GlStateManager.disableLighting();
        mx=x-guiLeft;my=y-guiTop;
        tip.clear();
        text(tr("inventory"),12,221,160,SUB);
        for(int i=0;i<3;i++){
            int left=6+i*69;
            boolean active=menu.data[PAGE]==i;
            box(left,5,67,17,active?0xff236353:in(left,5,67,17)?EDGE:PANEL);
            center(tr(i==0?"bench":i==1?"scan":"stand"),left,10,67,active?GREEN:TEXT);
        }
        if(menu.stand()){stand();return;}
        refresh();
        text(previous.isEmpty()?tr("equipment"):previous.getDisplayName(),218,10,180,stats!=null&&stats.broken?RED:GREEN);
        drawWork();detail();tools();status();
        if(menu.mode()==null&&!dragging&&hit()>=0)hover(board.positions.get(hit()));
    }
    @Override public void drawScreen(int mouseX,int mouseY,float f){
        int x=Mouse.getX()*width/mc.displayWidth,y=height-Mouse.getY()*height/mc.displayHeight-1;
        if(menu.mode()==null)RepairGameView.restoreCursor();
        GlStateManager.pushMatrix();
        try{
            GlStateManager.scale(realWidth/(double)width,realHeight/(double)height,1);
            drawDefaultBackground();
            super.drawScreen(x,y,f);
            if(mc.player.inventory.getItemStack().isEmpty()){
                if(!tip.isEmpty())drawHoveringText(tip,x,y);
                else if(menu.mode()==null)renderHoveredToolTip(x,y);
            }
        }finally{GlStateManager.popMatrix();}
    }

    @Override public void updateScreen(){
        super.updateScreen();
        if(menu.mode()==null){lastButtons=clicked=0;release=false;return;}
        if(session!=menu.data[SESSION]){
            session=menu.data[SESSION];sampleTick=lastButtons=0;hiddenStatus=false;
        }
        if(++sampleTick%2!=0)return;
        int x=Mouse.getX()*width/mc.displayWidth-guiLeft-X,y=height-Mouse.getY()*height/mc.displayHeight-1-guiTop-Y;
        int buttons=Mouse.isButtonDown(0)?1:Mouse.isButtonDown(1)?2:0;
        if(release&&lastButtons!=0){
            buttons=0;release=false;
        }else if(clicked!=0){
            buttons=clicked;x=clickX;y=clickY;clicked=0;
        }
        if(x<0||x>=W||y<0||y>=H){x=y=-1;buttons=0;}
        if(buttons!=0||lastButtons!=0||menu.mode()==Tool.HEATER)RepairPackets.send(menu,x,y,buttons);
        lastButtons=buttons;
    }
    @Override public void onGuiClosed(){
        RepairGameView.restoreCursor();
        super.onGuiClosed();
    }
    private void send(int action){hiddenStatus=false;mc.playerController.sendEnchantPacket(menu.windowId,action);}
    private void start(Action op,Position pos){
        if(menu.reason(op,pos)==Result.IDLE)send(actionCode(op));
    }
    @Override protected void mouseClicked(int x,int y,int button)throws IOException{
        mx=x-guiLeft;my=y-guiTop;
        if(menu.mode()!=null){
            if(button==0&&in(R,174,RW,16))send(CANCEL);
            else if(button<2&&in(X,Y,W,H)){clicked=button+1;clickX=mx-X;clickY=my-Y;}
            return;
        }
        if(mc.player.inventory.getItemStack().isEmpty()){
            if(button==0&&in(6,5,207,17)){
                int tab=(mx-6)/69;
                if(tab!=menu.data[PAGE])send(tab==0?BENCH:tab==1?DIAGNOSTICS:TAB);
                return;
            }
            if(menu.stand()){
                if(button==0&&in(R,174,RW,16)){send(TEST);return;}
            }else{
                refresh();
                if(button==1)for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++){
                    Slot slot=menu.getSlot(i);
                    if(in(slot.xPos,slot.yPos,16,16)){send(TRAY+i-RepairTile.SPARES);return;}
                }
                if(board!=null){
                    if(in(X,Y,W,H)){
                        if(button==0){selected=hit();hiddenStatus=true;}
                        if(button==1||button==2){dragging=true;lastX=mx;lastY=my;}
                        return;
                    }
                    if(button==0){
                        if(in(X,27,17,16)||in(X+113,27,17,16)){layer(layer+(mx<X+17?-1:1));return;}
                        if(RepairState.covered(stats.base)&&in(X+134,27,106,16)){
                            start(stats.open?Action.CLOSE:Action.OPEN,null);return;
                        }
                        if(selected>=0){
                            Position pos=board.positions.get(selected);
                            int row=136;
                            for(Action op:actions(pos)){
                                if(in(R,row,RW,16)){start(op,pos);return;}
                                row+=19;
                            }
                        }
                    }
                }
            }
        }
        super.mouseClicked(x,y,button);
    }
    private void clamp(){
        panX=Math.max(0,Math.min(panX,W*(zoom-1)));
        panY=Math.max(0,Math.min(panY,H*(zoom-1)));
    }
    @Override public void handleMouseInput()throws IOException{
        super.handleMouseInput();
        int wheel=Mouse.getEventDWheel();
        if(menu.mode()!=null||menu.stand()||wheel==0||board==null)return;
        mx=Mouse.getEventX()*width/mc.displayWidth-guiLeft;
        my=height-Mouse.getEventY()*height/mc.displayHeight-1-guiTop;
        if(!in(X,Y,W,H))return;
        int next=Math.max(1,Math.min(4,zoom+Integer.signum(wheel)));
        panX=(panX+mx-X)*next/zoom-(mx-X);
        panY=(panY+my-Y)*next/zoom-(my-Y);
        zoom=next;clamp();
    }
    @Override protected void mouseClickMove(int x,int y,int button,long time){
        if(menu.mode()!=null)return;
        if(dragging){
            panX+=lastX-(x-guiLeft);panY+=lastY-(y-guiTop);
            lastX=x-guiLeft;lastY=y-guiTop;clamp();
        }else super.mouseClickMove(x,y,button,time);
    }
    @Override protected void mouseReleased(int x,int y,int button){
        if(dragging){dragging=false;return;}
        if(menu.mode()==null)super.mouseReleased(x,y,button);
        else if(button<2&&(lastButtons!=0||clicked!=0))release=true;
    }
}
