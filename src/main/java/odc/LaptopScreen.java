package odc;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import java.io.IOException;

/** Client-only portable desktop; applications can render in their own visual style. */
final class LaptopScreen extends GuiContainer {
    private final LaptopMenu menu;
    private final LaptopShell shell=new LaptopShell();
    private final LaptopShell.StarterWelcome welcome=new LaptopShell.StarterWelcome();
    private boolean welcomeRequested;
    final OmazonView omazon;
    private final OdnsView odns;
    private final ExchangeView exchange;
    private final ManualView manual=new ManualView();
    private long clockTick=Long.MIN_VALUE;
    private String clock="06:00";
    private static final int INK=0xff263343, WHITE=0xffffffff, ORANGE=0xffff8b10;
    LaptopScreen(LaptopMenu menu){super(menu);this.menu=menu;omazon=new OmazonView(menu);odns=new OdnsView(menu);exchange=new ExchangeView(menu);xSize=0;ySize=0;}
    private static String tr(String key){return I18n.format("gui.odc.laptop."+key);}
    private void rect(int x,int y,int w,int h,int color){drawRect(x,y,x+w,y+h,color);}
    private void round(int x,int y,int w,int h,int c){
        rect(x+3,y,w-6,h,c);rect(x,y+3,w,h-6,c);rect(x+1,y+1,2,h-2,c);rect(x+w-3,y+1,2,h-2,c);
    }
    private void label(String s,int x,int y,int w,int c){fontRenderer.drawString(fontRenderer.trimStringToWidth(s,w),x,y,c);}
    private void center(String s,int x,int y,int w,int c){String t=fontRenderer.trimStringToWidth(s,w);fontRenderer.drawString(t,x+(w-fontRenderer.getStringWidth(t))/2,y,c);}
    private void requestWelcome(boolean claim){
        java.util.UUID token=welcome.begin(claim);
        if(token!=null)OdnsPackets.channel.sendToServer(new OdnsPackets.Request(menu.windowId,
            claim?OdnsPackets.STARTER_CLAIM:OdnsPackets.STARTER_STATUS,token,"",0,0));
    }
    @Override public void updateScreen(){
        super.updateScreen();
        if(!welcomeRequested){welcomeRequested=true;requestWelcome(false);}
        welcome.tick();
        if(shell.current()==LaptopShell.App.OMAZON)omazon.tick();
    }
    private void welcomeScreen(double mx,double my){
        drawGradientRect(0,0,440,250,0xff213850,0xff101d30);
        round(22,27,396,207,0xff263a51);
        rect(25,27,390,2,ORANGE);
        // Gift crate pictogram, matching the desktop's pixel style.
        round(192,42,56,46,0xff364e65);
        rect(204,56,32,23,0xffdca25c);
        rect(202,51,36,8,0xfff0be78);
        rect(218,51,5,28,ORANGE);
        rect(210,47,10,5,ORANGE);rect(221,47,10,5,ORANGE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(220,100,0);GlStateManager.scale(1.4,1.4,1);
        center(tr("welcome_title"),-135,0,270,WHITE);
        GlStateManager.popMatrix();
        center(tr("welcome_line1"),35,122,370,0xffd5e0eb);
        center(tr("welcome_line2"),35,135,370,0xffd5e0eb);
        center(tr("welcome_once"),35,149,370,0xffaebfd1);
        LaptopShell.Rect b=LaptopShell.STARTER_BUTTON;
        boolean enabled=welcome.canClaim()||welcome.canRetry();
        round(b.x,b.y,b.w,b.h,enabled?(b.hit(mx,my)?0xffffb34a:ORANGE):0xff536172);
        center(tr(welcome.pending()||!welcomeRequested?"welcome_wait":welcome.canClaim()?"welcome_claim":"welcome_retry"),
            b.x+4,b.y+12,b.w-8,enabled?INK:WHITE);
        String status=welcome.status();
        if("STARTER_SPACE".equals(status))center(tr("welcome_space"),30,213,380,0xffffbd48);
        else if("RECOVERY".equals(status))center(tr("welcome_recovery"),30,213,380,0xffffbd48);
        else if("ERROR".equals(status)||"TIMEOUT".equals(status)||"STALE".equals(status))center(tr("welcome_error"),30,213,380,0xffffbd48);
    }
    @Override public void drawScreen(int mouseX,int mouseY,float partialTicks){
        drawDefaultBackground();
        LaptopShell.View view=new LaptopShell.View(width,height);
        double mx=view.x(mouseX),my=view.y(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.translate(view.left,view.top,0);
        GlStateManager.scale(view.scale,view.scale,1);
        try{
            rect(0,0,440,250,0xff172333);
            if(!welcome.ready())welcomeScreen(mx,my);
            else{
                exchange.tick(shell.current()==null);
                if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();
                if(shell.current()==LaptopShell.App.OMAZON)omazon.draw((int)mx,(int)my);else if(shell.current()==LaptopShell.App.MARKET)odns.draw((int)mx,(int)my);else if(shell.current()==LaptopShell.App.EXCHANGE)exchange.draw((int)mx,(int)my);else if(shell.current()==LaptopShell.App.MANUAL)manual.draw((int)mx,(int)my,view,width,height);else desktop(mx,my);
                taskbar(mx,my);
            }
            LaptopShell.Rect close=LaptopShell.CLOSE;
            round(close.x,close.y,close.w,close.h,close.hit(mx,my)?0xffb94747:0xff334458);
            center("x",close.x,close.y+6,close.w,WHITE);
        }finally{GlStateManager.popMatrix();GlStateManager.color(1,1,1,1);}
        if(shell.current()==LaptopShell.App.OMAZON&&!omazon.hover.isEmpty())renderToolTip(omazon.hover,mouseX,mouseY);
    }
    private void desktop(double mx,double my){
        drawGradientRect(0,0,440,LaptopShell.APP_BOTTOM,0xff20364f,0xff101d30);
        // Subtle geometric wallpaper, drawn without texture allocations.
        rect(0,0,440,31,0xff142236);
        rect(0,31,440,1,0xff38536c);
        rect(0,185,440,LaptopShell.APP_BOTTOM-185,0xff1b3047);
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
            case OMAZON:
                rect(x+7,y+10,24,18,0xffffbf4b);rect(x+17,y+10,4,8,pale);
                rect(x+11,y+23,12,2,0xff232f3e);rect(x+23,y+21,3,2,0xff232f3e);break;
            case MANUAL:
                rect(x+7,y+9,11,21,pale);rect(x+20,y+9,11,21,pale);rect(x+18,y+11,2,20,0xff324d69);
                for(int i=0;i<3;i++){rect(x+9,y+13+i*5,7,1,0xff557da8);rect(x+22,y+13+i*5,7,1,0xff557da8);}break;
            case EXCHANGE:
                rect(x+7,y+13,5,16,pale);rect(x+14,y+7,5,22,pale);rect(x+21,y+16,5,13,0xff263343);rect(x+28,y+10,5,19,0xff263343);break;
        }
    }
    private void taskbar(double mx,double my){
        int top=LaptopShell.APP_BOTTOM;
        rect(0,top,LaptopShell.WIDTH,LaptopShell.TASKBAR_HEIGHT,0xff142236);rect(0,top,LaptopShell.WIDTH,1,0xff38536c);
        LaptopShell.Rect h=LaptopShell.HOME;
        int buttonColor=h.hit(mx,my)?0xff405d79:0xff2a4058;
        round(h.x,h.y,h.w,h.h,buttonColor);
        // Pixel house: stepped roof, walls and a dark doorway.
        rect(h.x+6,h.y+2,1,1,WHITE);rect(h.x+5,h.y+3,3,1,WHITE);
        rect(h.x+4,h.y+4,5,1,WHITE);rect(h.x+3,h.y+5,7,1,WHITE);
        rect(h.x+4,h.y+6,5,5,WHITE);rect(h.x+6,h.y+8,2,3,buttonColor);
        if(shell.current()!=null)label(shell.current().title,27,top+5,300,0xffc8d6e5);
        long tick=mc.world==null?0:mc.world.getWorldTime();
        if(clockTick!=tick){clockTick=tick;clock=LaptopShell.clock(tick);}
        label(clock,396,top+5,40,WHITE);
    }
    @Override protected void mouseClicked(int mouseX,int mouseY,int button)throws IOException{
        if(button!=0)return;
        LaptopShell.View v=new LaptopShell.View(width,height);double x=v.x(mouseX),y=v.y(mouseY);
        if(LaptopShell.CLOSE.hit(x,y)){if(shell.current()==LaptopShell.App.OMAZON)omazon.finishQuantityEdit();if(mc.player!=null)mc.player.closeScreen();return;}
        if(!welcome.ready()){
            if(LaptopShell.STARTER_BUTTON.hit(x,y)&&!welcome.pending())requestWelcome(welcome.canClaim());
            return;
        }
        if(LaptopShell.HOME.hit(x,y)){home();return;}
        if(y<0||y>=LaptopShell.APP_BOTTOM||x<0||x>=LaptopShell.WIDTH)return;
        if(shell.current()==null){LaptopShell.App app=LaptopShell.appAt(x,y);if(shell.open(app,exchange.available())){if(app==LaptopShell.App.OMAZON){exchange.close();omazon.open();}else if(app==LaptopShell.App.MARKET){exchange.close();odns.open();}else if(app==LaptopShell.App.EXCHANGE)exchange.open();else if(app==LaptopShell.App.MANUAL){exchange.close();manual.open();}}}
        else if(shell.current()==LaptopShell.App.OMAZON)omazon.click((int)x,(int)y);
        else if(shell.current()==LaptopShell.App.MARKET)odns.click((int)x,(int)y);
        else if(shell.current()==LaptopShell.App.EXCHANGE)exchange.click((int)x,(int)y);
        else if(shell.current()==LaptopShell.App.MANUAL)manual.click((int)x,(int)y);
    }
    @Override protected void mouseClickMove(int x,int y,int button,long time){
        if(button==0&&shell.current()==LaptopShell.App.MARKET){LaptopShell.View v=new LaptopShell.View(width,height);odns.drag((int)v.x(x));}
    }
    @Override protected void mouseReleased(int x,int y,int state){
        if(state==0&&shell.current()==LaptopShell.App.MARKET){odns.release();return;}super.mouseReleased(x,y,state);
    }
    private void home(){if(shell.current()==LaptopShell.App.OMAZON)omazon.finishQuantityEdit();if(shell.current()==LaptopShell.App.MARKET)odns.close();if(shell.current()==LaptopShell.App.MANUAL)manual.close();exchange.close();shell.home();}
    void exchangeUpdate(ExchangePackets.View view){exchange.update(view);if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();}
    void cryptoUpdate(net.minecraft.nbt.NBTTagCompound tag){exchange.usbChanged(tag);if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();}
    void marketUpdate(net.minecraft.nbt.NBTTagCompound tag){
        if(tag.getBoolean("StarterWelcome")){
            welcome.reply(tag.getBoolean("StarterClaimed"),tag.hasUniqueId("Nonce")?tag.getUniqueId("Nonce"):null,tag.getString("Result"));
            return;
        }
        if(welcome.ready())odns.update(tag);
    }
    @Override protected void keyTyped(char ch,int key)throws IOException{
        if(shell.current()==LaptopShell.App.OMAZON&&omazon.key(ch,key))return;
        if(shell.current()==LaptopShell.App.MARKET&&odns.key(ch,key))return;
        if(shell.current()==LaptopShell.App.EXCHANGE&&exchange.key(ch,key))return;
        if(shell.current()==LaptopShell.App.MANUAL&&manual.key(ch,key))return;
        if(shell.current()!=null&&key==org.lwjgl.input.Keyboard.KEY_ESCAPE){home();return;}
        super.keyTyped(ch,key);
    }
    @Override public void handleMouseInput()throws IOException{
        super.handleMouseInput();int wheel=org.lwjgl.input.Mouse.getEventDWheel();
        if(wheel!=0&&shell.current()==LaptopShell.App.OMAZON)omazon.wheel(Integer.signum(wheel));
        if(wheel!=0&&shell.current()==LaptopShell.App.EXCHANGE){
            LaptopShell.View v=new LaptopShell.View(width,height);
            double y=v.y(height-org.lwjgl.input.Mouse.getEventY()*height/mc.displayHeight-1);
            if(y>=0&&y<LaptopShell.APP_BOTTOM)exchange.wheel(Integer.signum(wheel));
        }
        if(wheel!=0&&shell.current()==LaptopShell.App.MANUAL){
            LaptopShell.View v=new LaptopShell.View(width,height);
            int x=(int)v.x(org.lwjgl.input.Mouse.getEventX()*width/mc.displayWidth);
            int y=(int)v.y(height-org.lwjgl.input.Mouse.getEventY()*height/mc.displayHeight-1);
            manual.wheel(x,y,Integer.signum(wheel));
        }
        if(wheel!=0&&shell.current()==LaptopShell.App.MARKET){
            LaptopShell.View v=new LaptopShell.View(width,height);
            int x=(int)v.x(org.lwjgl.input.Mouse.getX()*width/mc.displayWidth);
            int y=(int)v.y(height-org.lwjgl.input.Mouse.getY()*height/mc.displayHeight-1);
            odns.wheel(x,y,Integer.signum(wheel));
        }
    }
    @Override public void onGuiClosed(){if(shell.current()==LaptopShell.App.MARKET)odns.close();manual.close();exchange.close();super.onGuiClosed();}
    @Override protected void drawGuiContainerBackgroundLayer(float partialTicks,int x,int y){}
    @Override public boolean doesGuiPauseGame(){return false;}
}
