package odc;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import java.io.IOException;

/** Client-only portable desktop; applications can render in their own visual style. */
final class LaptopScreen extends GuiContainer {
    private final LaptopMenu menu;private final CryptoPanel crypto;private boolean usbOpen;
    private final LaptopShell shell=new LaptopShell();
    private final OdnsView odns;
    private final ExchangeView exchange;
    private long clockTick=Long.MIN_VALUE;
    private String clock="06:00";
    private static final int INK=0xff263343, WHITE=0xffffffff, ORANGE=0xffff8b10;
    LaptopScreen(LaptopMenu menu){super(menu);this.menu=menu;crypto=new CryptoPanel(menu,false);odns=new OdnsView(menu);exchange=new ExchangeView(menu);xSize=0;ySize=0;}
    private static String tr(String key){return I18n.format("gui.odc.laptop."+key);}
    private void rect(int x,int y,int w,int h,int color){drawRect(x,y,x+w,y+h,color);}
    private void round(int x,int y,int w,int h,int c){
        rect(x+3,y,w-6,h,c);rect(x,y+3,w,h-6,c);rect(x+1,y+1,2,h-2,c);rect(x+w-3,y+1,2,h-2,c);
    }
    private void label(String s,int x,int y,int w,int c){fontRenderer.drawString(fontRenderer.trimStringToWidth(s,w),x,y,c);}
    private void center(String s,int x,int y,int w,int c){String t=fontRenderer.trimStringToWidth(s,w);fontRenderer.drawString(t,x+(w-fontRenderer.getStringWidth(t))/2,y,c);}
    @Override public void drawScreen(int mouseX,int mouseY,float partialTicks){
        drawDefaultBackground();
        LaptopShell.View view=new LaptopShell.View(width,height);
        double mx=view.x(mouseX),my=view.y(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.translate(view.left,view.top,0);
        GlStateManager.scale(view.scale,view.scale,1);
        try{
            rect(0,0,440,250,0xff172333);
            exchange.tick(shell.current()==null);
            if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();
            if(shell.current()==LaptopShell.App.MARKET)odns.draw((int)mx,(int)my);else if(shell.current()==LaptopShell.App.EXCHANGE)exchange.draw((int)mx,(int)my);else desktop(mx,my);
            if(usbOpen&&menu.hasUsb())crypto.draw(10,32);
            taskbar(mx,my);
            LaptopShell.Rect close=LaptopShell.CLOSE;
            round(close.x,close.y,close.w,close.h,close.hit(mx,my)?0xffb94747:0xff334458);
            center("x",close.x,close.y+6,close.w,WHITE);
        }finally{GlStateManager.popMatrix();GlStateManager.color(1,1,1,1);}
    }
    private void desktop(double mx,double my){
        drawGradientRect(0,0,440,216,0xff20364f,0xff101d30);
        // Subtle geometric wallpaper, drawn without texture allocations.
        rect(0,0,440,31,0xff142236);
        rect(0,31,440,1,0xff38536c);
        rect(0,185,440,31,0xff1b3047);
        rect(267,185,173,3,0xff38536c);rect(302,191,138,2,0xff2b425d);
        rect(355,199,85,2,0xff38536c);
        label("ODC / PORTABLE",12,11,175,0xffb7c9dd);
        label(tr("desktop"),18,47,400,WHITE);
        for(LaptopShell.App app:LaptopShell.App.values()){
            LaptopShell.Rect r=LaptopShell.app(app);
            boolean enabled=LaptopShell.available(app,exchange.available());
            boolean hover=enabled&&r.hit(mx,my);
            round(r.x,r.y,r.w,r.h,hover?0xff395773:0xff263a51);
            int x=r.x+(r.w-38)/2,y=r.y+8;
            round(x,y,38,38,enabled?app.color:0xff536172);
            icon(app,x,y);
            center(app.title,r.x+3,r.y+54,r.w-6,WHITE);
            String hint=LaptopShell.disabledHint(app,exchange.available(),menu.hasUsb());
            if("inactive".equals(hint))center(tr(hint),r.x+3,r.y+69,r.w-6,0xffaebccd);
            else if(!hint.isEmpty()){
                // Two short localized lines fit the existing 95x83 desktop card.
                center(tr(hint+"_1"),r.x+3,r.y+65,r.w-6,0xffaebccd);
                center(tr(hint+"_2"),r.x+3,r.y+74,r.w-6,0xffaebccd);
            }
        }
        label(tr("select_app"),18,169,400,0xffbacbdd);
        if(!exchange.desktopMessage().isEmpty())label(exchange.desktopMessage(),18,181,400,0xffffbd48);
    }
    private void icon(LaptopShell.App a,int x,int y){
        int pale=0xfff6f8fc;
        switch(a){
            case DATA:
                for(int i=0;i<3;i++){rect(x+8,y+8+i*8,22,6,pale);rect(x+10,y+10+i*8,3,2,0xff4385c9);rect(x+23,y+10+i*8,4,2,0xff4385c9);}break;
            case NET:
                rect(x+17,y+8,4,20,pale);rect(x+8,y+18,22,3,pale);
                for(int k=0;k<3;k++)round(x+5+k*11,y+25,8,8,pale);round(x+14,y+5,10,9,pale);break;
            case MARKET:
                rect(x+9,y+14,20,17,pale);rect(x+14,y+8,2,8,pale);rect(x+22,y+8,2,8,pale);rect(x+14,y+8,10,2,pale);
                rect(x+14,y+20,10,2,ORANGE);rect(x+17,y+23,4,2,ORANGE);break;
            case EXCHANGE:
                rect(x+7,y+13,5,16,pale);rect(x+14,y+7,5,22,pale);rect(x+21,y+16,5,13,0xff263343);rect(x+28,y+10,5,19,0xff263343);break;
        }
    }
    private void taskbar(double mx,double my){
        rect(0,216,440,34,0xff142236);rect(0,216,440,1,0xff38536c);
        LaptopShell.Rect h=LaptopShell.HOME;
        round(h.x,h.y,h.w,h.h,h.hit(mx,my)?0xff405d79:0xff2a4058);
        center(tr("home"),h.x,h.y+7,h.w,WHITE);
        if(shell.current()!=null)label(shell.current().title,100,228,155,0xffc8d6e5);
        if(menu.hasUsb()){round(263,220,125,23,usbOpen?0xff405d79:0xff2a4058);center("USB / Crypto Key",263,227,125,WHITE);}
        long tick=mc.world==null?0:mc.world.getWorldTime();
        if(clockTick!=tick){clockTick=tick;clock=LaptopShell.clock(tick);}
        label(clock,396,228,40,WHITE);
    }
    @Override protected void mouseClicked(int mouseX,int mouseY,int button)throws IOException{
        if(button!=0)return;
        LaptopShell.View v=new LaptopShell.View(width,height);double x=v.x(mouseX),y=v.y(mouseY);
        if(LaptopShell.CLOSE.hit(x,y)){if(mc.player!=null)mc.player.closeScreen();return;}
        if(menu.hasUsb()&&x>=263&&x<388&&y>=220&&y<243){usbOpen=!usbOpen;if(usbOpen){exchange.cancelTrade();odns.release();}else crypto.hide();return;}
        if(usbOpen){if(crypto.click((int)x-10,(int)y-32))return;if(!LaptopShell.HOME.hit(x,y))return;}
        if(LaptopShell.HOME.hit(x,y)){home();return;}
        if(shell.current()==null){LaptopShell.App app=LaptopShell.appAt(x,y);if(shell.open(app,exchange.available())){if(app==LaptopShell.App.MARKET){exchange.close();odns.open();}else if(app==LaptopShell.App.EXCHANGE)exchange.open();}}
        else if(shell.current()==LaptopShell.App.MARKET)odns.click((int)x,(int)y);
        else if(shell.current()==LaptopShell.App.EXCHANGE)exchange.click((int)x,(int)y);
    }
    @Override protected void mouseClickMove(int x,int y,int button,long time){
        if(button==0&&!usbOpen&&shell.current()==LaptopShell.App.MARKET){LaptopShell.View v=new LaptopShell.View(width,height);odns.drag((int)v.x(x));}
    }
    @Override protected void mouseReleased(int x,int y,int state){
        if(state==0&&shell.current()==LaptopShell.App.MARKET){odns.release();return;}super.mouseReleased(x,y,state);
    }
    private void home(){if(shell.current()==LaptopShell.App.MARKET)odns.close();exchange.close();shell.home();usbOpen=false;crypto.hide();}
    void exchangeUpdate(ExchangePackets.View view){exchange.update(view);if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();}
    void cryptoUpdate(net.minecraft.nbt.NBTTagCompound tag){if(usbOpen){crypto.update(tag);exchange.usbChanged(tag);if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();}}
    void marketUpdate(net.minecraft.nbt.NBTTagCompound tag){odns.update(tag);}
    @Override protected void keyTyped(char ch,int key)throws IOException{
        if(usbOpen&&crypto.key(ch,key))return;
        if(usbOpen&&key==org.lwjgl.input.Keyboard.KEY_ESCAPE){usbOpen=false;crypto.hide();return;}
        if(usbOpen)return;
        if(shell.current()==LaptopShell.App.MARKET&&odns.key(ch,key))return;
        if(shell.current()==LaptopShell.App.EXCHANGE&&exchange.key(ch,key))return;
        if(shell.current()!=null&&key==org.lwjgl.input.Keyboard.KEY_ESCAPE){home();return;}
        super.keyTyped(ch,key);
    }
    @Override public void handleMouseInput()throws IOException{
        super.handleMouseInput();int wheel=org.lwjgl.input.Mouse.getEventDWheel();
        if(wheel!=0&&!usbOpen&&shell.current()==LaptopShell.App.EXCHANGE)exchange.wheel(Integer.signum(wheel));
        if(wheel!=0&&!usbOpen&&shell.current()==LaptopShell.App.MARKET){
            LaptopShell.View v=new LaptopShell.View(width,height);
            int x=(int)v.x(org.lwjgl.input.Mouse.getX()*width/mc.displayWidth);
            int y=(int)v.y(height-org.lwjgl.input.Mouse.getY()*height/mc.displayHeight-1);
            odns.wheel(x,y,Integer.signum(wheel));
        }
    }
    @Override public void onGuiClosed(){if(shell.current()==LaptopShell.App.MARKET)odns.close();exchange.close();crypto.hide();super.onGuiClosed();}
    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks,int x,int y){}
    @Override public boolean doesGuiPauseGame(){return false;}
}
