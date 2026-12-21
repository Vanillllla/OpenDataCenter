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
    final ComponentView components;
    private final OdnsView odns;
    private final ExchangeView exchange;
    private final ManualView manual=new ManualView();
    private long clockTick=Long.MIN_VALUE;
    private String clock="06:00";
    private static final int INK=0xff263343, WHITE=0xffffffff, ORANGE=0xffff8b10;
    LaptopScreen(LaptopMenu menu){
        super(menu);this.menu=menu;
        omazon=new OmazonView(menu);components=new ComponentView(menu);
        odns=new OdnsView(menu);exchange=new ExchangeView(menu);
        xSize=0;ySize=0;
    }
    static String delivery(LaptopMenu menu){
        return menu.hasLocker()?I18n.format("gui.odc.locker.address",menu.lockerDetails()):I18n.format("gui.odc.locker.no_locker");
    }
    static String marketStatus(String market,String status){
        String prefix="locker_full".equals(status)||"no_locker".equals(status)?"locker":market;
        return I18n.format("gui.odc."+prefix+"."+status);
    }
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
        if(shell.current()==LaptopShell.App.COMPONENTS)components.tick();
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
        if(welcome.ready()){
            exchange.tick(shell.current()==null);
            if(shell.current()==LaptopShell.App.EXCHANGE&&!exchange.opened())shell.home();
        }
        LaptopShell.View view=new LaptopShell.View(width,height);
        double mx=view.x(mouseX),my=view.y(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.translate(view.left,view.top,0);
        GlStateManager.scale(view.scale,view.scale,1);
        try{
            rect(0,0,LaptopShell.WIDTH,LaptopShell.HEIGHT,0xff172333);
            if(!welcome.ready())welcomeScreen(mx,my);
            else{
                if(shell.current()==LaptopShell.App.COMPONENTS)components.draw((int)mx,(int)my);
                else if(shell.current()==LaptopShell.App.OMAZON)omazon.draw((int)mx,(int)my);
                else if(shell.current()==LaptopShell.App.MARKET)odns.draw((int)mx,(int)my);
                else if(shell.current()==LaptopShell.App.EXCHANGE)exchange.draw((int)mx,(int)my);
                else if(shell.current()==LaptopShell.App.MANUAL)manual.draw((int)mx,(int)my,view,width,height);
                else desktop(mx,my);
                taskbar(mx,my);
            }
            LaptopShell.Rect close=LaptopShell.CLOSE;
            round(close.x,close.y,close.w,close.h,close.hit(mx,my)?0xffb94747:0xff334458);
            center("x",close.x,close.y+(close.h-fontRenderer.FONT_HEIGHT)/2,close.w,WHITE);
        }finally{GlStateManager.popMatrix();GlStateManager.color(1,1,1,1);}
        if(shell.current()==LaptopShell.App.OMAZON&&!omazon.hover.isEmpty())renderToolTip(omazon.hover,mouseX,mouseY);
        if(shell.current()==LaptopShell.App.COMPONENTS&&!components.hover.isEmpty())renderToolTip(components.hover,mouseX,mouseY);
    }
    private void desktop(double mx,double my){
        drawGradientRect(0,0,LaptopShell.WIDTH,LaptopShell.APP_BOTTOM,0xff213850,0xff15263a);
        label("ODC / PORTABLE",9,9,175,0xffb7c9dd);
        int size=LaptopShell.DesktopLayout.ICON;
        for(LaptopShell.App app:LaptopShell.App.values()){
            LaptopShell.Rect r=LaptopShell.DesktopLayout.app(app);
            boolean enabled=LaptopShell.available(app,exchange.available());
            if(r.hit(mx,my))round(r.x,r.y,r.w,r.h,enabled?0x6640698d:0x44354a60);
            int x=r.x+(r.w-size)/2,y=r.y+2;
            round(x,y,size,size,enabled?app.color:0xff536172);
            icon(app,x,y);
            center(app.title,r.x+2,y+size+4,r.w-4,enabled?WHITE:0xffbac9da);
        }
    }
    private void icon(LaptopShell.App app,int x,int y){
        int pale=0xfff6f8fc;
        switch(app){
            case DATA:
                for(int i=0;i<3;i++){
                    int row=y+4+i*4;
                    rect(x+4,row,12,3,pale);
                    rect(x+5,row+1,2,1,0xff4385c9);
                    rect(x+13,row+1,2,1,0xff4385c9);
                }
                break;
            case NET:
                rect(x+8,y+3,4,4,pale);
                rect(x+9,y+7,2,7,pale);
                rect(x+4,y+10,12,2,pale);
                for(int i=0;i<3;i++)rect(x+3+i*5,y+13,4,4,pale);
                rect(x+4,y+12,1,1,pale);
                rect(x+15,y+12,1,1,pale);
                break;
            case MARKET:
                rect(x+5,y+8,10,9,pale);
                rect(x+7,y+4,6,5,pale);
                rect(x+8,y+5,4,3,ORANGE);
                rect(x+7,y+11,6,1,ORANGE);
                rect(x+9,y+13,2,1,ORANGE);
                break;
            case OMAZON:
                rect(x+4,y+5,12,10,0xffffbf4b);
                rect(x+9,y+5,2,4,pale);
                rect(x+6,y+12,6,1,INK);
                rect(x+12,y+11,2,1,INK);
                break;
            case COMPONENTS:
                ComponentView.chip(x,y,pale,app.color);
                break;
            case MANUAL:
                rect(x+4,y+5,5,11,pale);
                rect(x+11,y+5,5,11,pale);
                rect(x+9,y+6,2,10,0xff324d69);
                for(int i=0;i<3;i++){
                    rect(x+5,y+7+i*3,3,1,0xff557da8);
                    rect(x+12,y+7+i*3,3,1,0xff557da8);
                }
                break;
            case EXCHANGE:
                rect(x+4,y+8,2,8,pale);
                rect(x+7,y+4,3,12,pale);
                rect(x+11,y+9,2,7,INK);
                rect(x+14,y+6,2,10,INK);
                break;
        }
    }
    private void taskbar(double mx,double my){
        int top=LaptopShell.APP_BOTTOM;
        rect(0,top,LaptopShell.WIDTH,LaptopShell.TASKBAR_HEIGHT,0xff142236);
        rect(0,top,LaptopShell.WIDTH,1,0xff38536c);
        LaptopShell.Rect h=LaptopShell.HOME;
        int buttonColor=h.hit(mx,my)?0xff405d79:0xff2a4058;
        round(h.x,h.y,h.w,h.h,buttonColor);
        // Pixel house: stepped roof, walls and a dark doorway.
        rect(h.x+6,h.y+2,1,1,WHITE);rect(h.x+5,h.y+3,3,1,WHITE);
        rect(h.x+4,h.y+4,5,1,WHITE);rect(h.x+3,h.y+5,7,1,WHITE);
        rect(h.x+4,h.y+6,5,5,WHITE);rect(h.x+6,h.y+8,2,3,buttonColor);
        int statusWidth=LaptopShell.WIDTH-76;
        if(shell.current()!=null)label(shell.current().title,27,top+5,statusWidth,0xffc8d6e5);
        else if(!exchange.desktopMessage().isEmpty())label(exchange.desktopMessage(),27,top+5,statusWidth,0xffffbd48);
        else{
            LaptopShell.App hovered=LaptopShell.DesktopLayout.appAt(mx,my);
            String hint=LaptopShell.disabledHint(hovered,exchange.available(),menu.hasUsb());
            if(!hint.isEmpty())label(tr(hint),27,top+5,statusWidth,0xffc8d6e5);
        }
        long tick=mc.world==null?0:mc.world.getWorldTime();
        if(clockTick!=tick){clockTick=tick;clock=LaptopShell.clock(tick);}
        label(clock,LaptopShell.WIDTH-44,top+5,40,WHITE);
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
        if(shell.current()==null){
            LaptopShell.App app=LaptopShell.DesktopLayout.appAt(x,y);
            if(shell.open(app,exchange.available())){
                if(app==LaptopShell.App.EXCHANGE){exchange.open();return;}
                exchange.close();
                if(app==LaptopShell.App.COMPONENTS)components.open();
                else if(app==LaptopShell.App.OMAZON)omazon.open();
                else if(app==LaptopShell.App.MARKET)odns.open();
                else if(app==LaptopShell.App.MANUAL)manual.open();
            }
        }
        else if(shell.current()==LaptopShell.App.COMPONENTS)components.click((int)x,(int)y);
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
        if(shell.current()==LaptopShell.App.COMPONENTS&&components.key(ch,key))return;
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
        if(wheel!=0&&shell.current()==LaptopShell.App.COMPONENTS)components.wheel(Integer.signum(wheel));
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
