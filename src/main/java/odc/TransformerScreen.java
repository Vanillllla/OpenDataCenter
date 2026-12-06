package odc;

import java.io.IOException;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class TransformerScreen extends GuiContainer {
    private static final int DARK=0xff34424e, STEEL=0xff8193a2, GREEN=0xff27834f, RED=0xffad3e36, AMBER=0xff987029;
    private final TransformerMenu menu;
    TransformerScreen(TransformerMenu menu){
        super(menu);this.menu=menu;xSize=TransformerUiState.WIDTH;ySize=TransformerUiState.HEIGHT;
    }
    private String tr(String key,Object... args){return I18n.format("gui.odc.transformer."+key,args);}
    private static void rect(int x,int y,int w,int h,int color){DataOSWidgets.rect(x,y,w,h,color);}
    private static void panel(int x,int y,int w,int h){
        rect(x,y,w,h,DataOSWidgets.EDGE);
        rect(x+1,y+1,w-2,h-2,DataOSWidgets.ALT);
        rect(x+1,y+1,w-2,1,0xffffffff);
    }
    private void valueCard(DataOSWidgets w,int x,int y,String label,int watts){
        panel(x,y,202,29);
        w.text(label,x+8,y+5,186,DataOSWidgets.MUTED);
        w.text(tr("watts",watts),x+8,y+16,186,DataOSWidgets.FG);
    }
    private void breaker(DataOSWidgets w,int x,int y,int[] d){
        panel(x+8,y+27,76,137);
        boolean down=TransformerUiState.down(d[0],d[4]);
        boolean enabled=TransformerUiState.canToggle(d[0],d[4],d[9]==1);
        boolean hover=enabled&&TransformerUiState.hitSwitch(w.mx-x,w.my-y);
        int active=d[0]<1?DataOSWidgets.MUTED:down?GREEN:d[4]==GridProtection.TRIPPED?RED:AMBER;
        w.center(tr("lever_off"),x+8,y+35,76,down?DataOSWidgets.MUTED:active);
        w.center(tr("lever_on"),x+8,y+151,76,down?active:DataOSWidgets.MUTED);
        int bx=x+TransformerUiState.SWITCH_X,by=y+TransformerUiState.SWITCH_Y;
        int bw=TransformerUiState.SWITCH_W,bh=TransformerUiState.SWITCH_H;
        rect(bx,by,bw,bh,hover?DataOSWidgets.BLUE:DataOSWidgets.EDGE);
        rect(bx+1,by+1,bw-2,bh-2,enabled?0xffd2dce4:0xffd9dce0);
        rect(bx+3,by+3,bw-6,1,0xfff5f8fa);
        int cx=x+46,cy=y+96;
        // Recessed track, terminal stops and fixed central hinge.
        rect(cx-9,by+8,18,bh-16,DARK);
        rect(cx-6,by+11,12,bh-22,0xff53636f);
        rect(cx-4,by+13,8,3,down?STEEL:active);
        rect(cx-4,by+bh-16,8,3,down?active:STEEL);
        rect(cx-12,cy-9,24,18,0xff28353f);
        rect(cx-10,cy-7,20,14,STEEL);
        rect(cx-8,cy-5,16,10,0xffb9c8d3);
        // Raised = open, lowered = closed. Only the confirmed server state moves the grip.
        int direction=down?1:-1;
        for(int i=0;i<28;i++){
            int yy=cy+direction*i,xx=cx-3+i/7;
            rect(xx-1,yy,8,1,DARK);
            rect(xx,yy,5,1,0xffc0cbd2);
        }
        int gripY=cy+direction*27-6;
        rect(cx-16,gripY,36,13,DARK);
        rect(cx-15,gripY+1,34,11,enabled?(down?0xff446d57:0xffa9543f):0xff939ba1);
        rect(cx-14,gripY+2,32,2,enabled?(down?0xff709780:0xffd1856b):0xffbec4c8);
        rect(cx-14,gripY+10,32,2,0xff35434d);
        for(int i=0;i<5;i++)rect(cx-10+i*5,gripY+5,1,4,DARK);
    }
    private static void arrow(int x,int y,int color){
        rect(x,y,11,2,color);
        for(int i=0;i<5;i++)rect(x+10-i,y-i,1,2+i*2,color);
    }
    private void transformerIcon(DataOSWidgets w,int x,int y,int tier,boolean live){
        // Compact industrial cabinet silhouette with cooling fins, terminals and tier badge.
        rect(x+3,y+2,36,31,0xffa3b1bc);
        rect(x+1,y,36,31,DARK);
        rect(x+2,y+1,34,29,STEEL);
        rect(x+3,y+2,32,3,0xffb8c6d0);
        rect(x+4,y+7,30,17,0xff536572);
        for(int i=0;i<5;i++){rect(x+6+i*4,y+8,2,14,0xffa6b6c2);}
        rect(x+26,y+8,6,14,DARK);
        rect(x+27,y+10,4,3,live?GREEN:0xff65717e);
        rect(x+4,y+25,30,4,0xff354550);
        rect(x-2,y+12,4,7,0xffad8251);
        rect(x+36,y+12,4,7,0xffad8251);
        w.center(tier>=1?"T"+tier:"--",x+1,y+35,36,DataOSWidgets.MUTED);
    }
    private void battery(DataOSWidgets w,int x,int y,int[] d){
        panel(x+298,y+27,76,137);
        w.center(tr("buffer"),x+300,y+35,72,DataOSWidgets.FG);
        int bx=x+319,by=y+57,bw=34,bh=84;
        rect(bx+11,by-5,12,5,DARK);
        rect(bx,by,bw,bh,DARK);
        rect(bx+2,by+2,bw-4,bh-4,STEEL);
        rect(bx+4,by+4,bw-8,bh-8,0xff293a46);
        int percent=TransformerUiState.fill(d[12],d[13],100);
        int fill=TransformerUiState.fill(d[12],d[13],bh-8);
        int color=percent<=20?RED:percent<=50?AMBER:GREEN;
        if(fill>0){
            rect(bx+4,by+bh-4-fill,bw-8,fill,color);
            rect(bx+4,by+bh-4-fill,3,fill,0xffa4b7a9);
        }
        for(int i=1;i<5;i++)rect(bx+4,by+4+(bh-8)*i/5,bw-8,1,0xff53636f);
        w.center(d[13]>0?percent+"%":"--",x+300,y+150,72,DataOSWidgets.FG);
    }
    @Override protected void drawGuiContainerBackgroundLayer(float partial,int mx,int my){
        int x=guiLeft,y=guiTop;int[] d=menu.data;
        DataOSWidgets w=new DataOSWidgets(fontRenderer,mx,my);
        rect(x,y,xSize,ySize,DataOSWidgets.EDGE);
        rect(x+2,y+2,xSize-4,ySize-4,DataOSWidgets.WHITE);
        rect(x+3,y+3,xSize-6,18,DataOSWidgets.BLUE);
        w.text(tr("title",d[0]),x+8,y+8,xSize-16,0xffffffff);
        breaker(w,x,y,d);
        battery(w,x,y,d);
        valueCard(w,x+90,y+27,tr("rating_label"),d[1]);
        valueCard(w,x+90,y+60,tr("grid_rating_label"),d[6]);
        panel(x+90,y+95,202,69);
        int input=TransformerUiState.inputMask(d[3],d[10]);
        String kind=input==3?"HE / FE":input==1?"HE":input==2?"FE":"--";
        boolean live=d[2]>0&&TransformerUiState.down(d[0],d[4]);
        w.center(kind,x+94,y+123,48,input!=0?DataOSWidgets.FG:DataOSWidgets.MUTED);
        arrow(x+143,y+126,input!=0?DataOSWidgets.BLUE:STEEL);
        transformerIcon(w,x+158,y+111,d[0],live);
        arrow(x+201,y+126,live?GREEN:STEEL);
        w.center(tr("watts",d[2]),x+213,y+123,76,live?GREEN:DataOSWidgets.MUTED);
        // Keep protection / funding feedback, but separate it from the flow diagram.
        String status=d[0]<1?"--":tr(d[4]==GridProtection.TRIPPED?"tripped":d[4]==GridProtection.OFF?"off":d[11]==1?"funded":"pending");
        w.text(status,x+9,y+170,xSize-18,d[4]==GridProtection.TRIPPED&&d[0]>=1?RED:DataOSWidgets.MUTED);
        if(d[0]>=1&&d[4]!=GridProtection.ON&&d[9]!=1)
            w.text(tr("incomplete"),x+9,y+181,xSize-18,DataOSWidgets.MUTED);
        else if(d[0]>=1&&d[4]==GridProtection.TRIPPED)
            w.text(tr("recharge_tripped"),x+9,y+181,xSize-18,DataOSWidgets.MUTED);
    }
    @Override public void drawScreen(int mx,int my,float partial){
        drawDefaultBackground();super.drawScreen(mx,my,partial);
        if(mx>=guiLeft+298&&mx<guiLeft+374&&my>=guiTop+27&&my<guiTop+164&&menu.data[13]>0)
            drawHoveringText(java.util.Arrays.asList(tr("buffer_energy",menu.data[12],menu.data[13]),tr("buffer_duration",TransformerBuffer.SECONDS)),mx,my);
    }
    @Override protected void mouseClicked(int mx,int my,int button)throws IOException{
        if(button==0&&TransformerUiState.canToggle(menu.data[0],menu.data[4],menu.data[9]==1)
            &&TransformerUiState.hitSwitch(mx-guiLeft,my-guiTop)){
            mc.playerController.sendEnchantPacket(menu.windowId,TransformerMenu.TOGGLE);return;
        }
        super.mouseClicked(mx,my,button);
    }
}
