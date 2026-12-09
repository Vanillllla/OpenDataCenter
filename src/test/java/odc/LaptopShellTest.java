package odc;
import java.util.*;

public final class LaptopShellTest {
    private static int checks;
    private static void check(boolean yes){checks++;if(!yes)throw new AssertionError("Laptop shell check "+checks);}
    private static void welcome(){
        LaptopShell.StarterWelcome w=new LaptopShell.StarterWelcome();
        UUID first=UUID.randomUUID(),retry=UUID.randomUUID();
        check(!w.ready()&&w.canRetry()&&!w.canClaim());
        check(w.begin(true)==null);
        check(w.begin(false).equals(new UUID(0,0))&&w.pending());
        check(w.begin(false)==null&&w.begin(true)==null);
        w.reply(false,first,"READY");
        check(w.canClaim()&&!w.ready()&&!w.pending());
        check(w.begin(true).equals(first)&&w.pending()&&w.begin(true)==null);
        w.reply(false,retry,"STARTER_SPACE");
        check(!w.ready()&&w.canClaim()&&w.status().equals("STARTER_SPACE"));
        check(w.begin(true).equals(retry));
        for(int i=0;i<200;i++)w.tick();
        check(w.canRetry()&&!w.ready()&&w.status().equals("TIMEOUT"));
        check(w.begin(false)!=null);
        w.reply(true,null,"STARTER_CLAIMED");
        check(w.ready()&&!w.canClaim()&&!w.canRetry()&&w.begin(true)==null);
        w.reply(false,first,"STALE");
        check(w.ready()); // A stale reply cannot lock an unlocked desktop.
        LaptopShell.StarterWelcome returning=new LaptopShell.StarterWelcome();
        returning.begin(false);returning.reply(true,null,"STARTER_CLAIMED");
        check(returning.ready());
        LaptopShell.StarterWelcome error=new LaptopShell.StarterWelcome();
        error.begin(false);error.reply(false,null,"ERROR");
        check(error.canRetry()&&!error.ready());
        LaptopShell.Rect b=LaptopShell.STARTER_BUTTON;
        check(b.x>=0&&b.y>=0&&b.x+b.w<=LaptopShell.WIDTH&&b.y+b.h<=LaptopShell.APP_BOTTOM);
        check(!LaptopShell.CLOSE.hit(b.x,b.y)&&!LaptopShell.HOME.hit(b.x,b.y));
    }
    public static void main(String[] args){
        welcome();
        LaptopShell shell=new LaptopShell();
        check(shell.current()==null);
        Set<String> ids=new HashSet<>();
        for(LaptopShell.App app:LaptopShell.App.values()){
            check(ids.add(app.id));
            check(app.available==(app==LaptopShell.App.MARKET||app==LaptopShell.App.MANUAL||app==LaptopShell.App.OMAZON));
            check(shell.open(app)==app.available);
            check(shell.current()==(app.available?app:null));
            shell.home();
        }
        check(ids.size()==6);
        for(LaptopShell.App a:LaptopShell.App.values())for(LaptopShell.App b:LaptopShell.App.values())if(a!=b){LaptopShell.Rect r=LaptopShell.DesktopLayout.app(a),s=LaptopShell.DesktopLayout.app(b);check(r.x+r.w<=s.x||s.x+s.w<=r.x||r.y+r.h<=s.y||s.y+s.h<=r.y);}
        check(LaptopShell.available(LaptopShell.App.MANUAL,false));check(shell.open(LaptopShell.App.MANUAL));shell.home();
        LaptopShell.ManualHistory history=new LaptopShell.ManualHistory();
        check(history.current()==null&&!history.backAvailable()&&!history.forwardAvailable());
        history.visit("intro");history.visit("intro");check(!history.backAvailable());
        history.visit("recipe");check(history.back()&&history.current().equals("intro")&&history.forwardAvailable());
        check(history.forward()&&history.current().equals("recipe"));history.back();history.visit("network");
        check(!history.forwardAvailable()&&history.current().equals("network"));
        check(LaptopShell.manualScroll(0,-20,500,180)==0&&LaptopShell.manualScroll(310,20,500,180)==320);
        check(LaptopShell.manualScroll(100,20,80,180)==0);
        for(boolean usb:new boolean[]{false,true})for(boolean key:new boolean[]{false,true}){
            check(LaptopShell.disabledHint(LaptopShell.App.DATA,key,usb).equals("inactive"));
            check(LaptopShell.disabledHint(LaptopShell.App.NET,key,usb).equals("inactive"));
            check(LaptopShell.disabledHint(LaptopShell.App.MARKET,key,usb).isEmpty());
            check(LaptopShell.disabledHint(LaptopShell.App.MANUAL,key,usb).isEmpty());
            check(LaptopShell.disabledHint(LaptopShell.App.EXCHANGE,key,usb).equals(!usb?"place_laptop":key?"":"insert_key"));
        }
        check(LaptopShell.App.EXCHANGE.title.equals("Open by Biit"));
        check(!LaptopShell.available(LaptopShell.App.EXCHANGE,false));check(LaptopShell.available(LaptopShell.App.EXCHANGE,true));
        check(shell.open(LaptopShell.App.EXCHANGE,true));shell.home();check(!shell.open(LaptopShell.App.EXCHANGE,false));
        check(!shell.open(LaptopShell.App.DATA,true));check(!shell.open(LaptopShell.App.NET,true));
        check(shell.open(LaptopShell.App.MARKET,false));shell.home();
        check(shell.open(LaptopShell.App.MARKET));check(!shell.open(LaptopShell.App.DATA));
        check(shell.current()==LaptopShell.App.MARKET);shell.home();check(!shell.open(null));
        check(LaptopShell.clock(0).equals("06:00"));
        check(LaptopShell.clock(6000).equals("12:00"));
        check(LaptopShell.clock(12000).equals("18:00"));
        check(LaptopShell.clock(18000).equals("00:00"));
        check(LaptopShell.clock(24000).equals("06:00"));
        check(LaptopShell.clock(-6000).equals("00:00"));
        check(LaptopShell.TASKBAR_HEIGHT==17&&LaptopShell.APP_BOTTOM==233);
        LaptopShell.Rect home=LaptopShell.HOME;
        check(home.w==home.h&&home.y>=LaptopShell.APP_BOTTOM&&home.y+home.h<=LaptopShell.HEIGHT);
        check(!home.hit(home.x,LaptopShell.APP_BOTTOM-1));
        LaptopShell.Rect[] columns={LaptopShell.ConfigLayout.STATS,LaptopShell.ConfigLayout.BUILD,LaptopShell.ConfigLayout.PARTS};
        for(int i=0;i<columns.length;i++){
            LaptopShell.Rect col=columns[i];check(col.y>=33&&col.y+col.h<=LaptopShell.APP_BOTTOM&&col.x+col.w<=LaptopShell.WIDTH);
            if(i>0)check(columns[i-1].x+columns[i-1].w<col.x);
        }
        check(LaptopShell.ConfigLayout.SLOTS==9&&LaptopShell.ConfigLayout.CANDIDATES==6);
        check(LaptopShell.ConfigLayout.LIST_TOP+LaptopShell.ConfigLayout.SLOTS*LaptopShell.ConfigLayout.SLOT_STEP<=LaptopShell.ConfigLayout.CLEAR_Y);
        check(LaptopShell.ConfigLayout.LIST_TOP+LaptopShell.ConfigLayout.CANDIDATES*LaptopShell.ConfigLayout.PART_STEP<=LaptopShell.ConfigLayout.FOOTER);
        check(LaptopShell.ConfigLayout.ORDER_Y+14<=LaptopShell.APP_BOTTOM);
        check(LaptopShell.ConfigLayout.scrollColumn(20,80)==0&&LaptopShell.ConfigLayout.scrollColumn(170,80)==1&&LaptopShell.ConfigLayout.scrollColumn(310,80)==2);
        check(LaptopShell.ConfigLayout.scrollColumn(310,220)==0&&LaptopShell.ConfigLayout.scrollColumn(170,232)==0);
        LaptopShell.Rect[] header={LaptopShell.MARKET_HOME,LaptopShell.MARKET_CATALOG,LaptopShell.MARKET_CONFIG,
            LaptopShell.MARKET_SEARCH,LaptopShell.MARKET_BALANCE,LaptopShell.MARKET_CART,LaptopShell.CLOSE};
        for(int i=0;i<header.length;i++){
            LaptopShell.Rect a=header[i];check(a.x>=0&&a.y>=0&&a.x+a.w<=LaptopShell.WIDTH&&a.y+a.h<=33);
            for(int j=i+1;j<header.length;j++){
                LaptopShell.Rect b=header[j];check(a.x+a.w<=b.x||b.x+b.w<=a.x||a.y+a.h<=b.y||b.y+b.h<=a.y);
            }
        }
        check(LaptopShell.MARKET_SEARCH.w>=100&&LaptopShell.MARKET_CART.x+LaptopShell.MARKET_CART.w<LaptopShell.CLOSE.x);
        for(int w:new int[]{160,240,320,427,640,854,1920})for(int h:new int[]{100,180,240,480,1080}){
            LaptopShell.View v=new LaptopShell.View(w,h);
            check(v.scale>0&&v.left>=0&&v.top>=0);
            check(v.left+LaptopShell.WIDTH*v.scale<=w&&v.top+LaptopShell.HEIGHT*v.scale<=h);
            check(v.canvasWidth==440&&v.canvasHeight==250);
            LaptopShell.View desktop=new LaptopShell.View(w,h,true);
            check(desktop.scale==v.scale&&desktop.left>v.left&&desktop.top>v.top);
            check(desktop.canvasWidth==284&&desktop.canvasHeight==130);
            check(desktop.left+desktop.canvasWidth*desktop.scale<=w&&desktop.top+desktop.canvasHeight*desktop.scale<=h);
            for(LaptopShell.App app:LaptopShell.App.values()){
                LaptopShell.Rect r=LaptopShell.DesktopLayout.app(app);
                check(r.x>=0&&r.y>=0&&r.x+r.w<=desktop.canvasWidth&&r.y+r.h<=desktop.bottom);
                double x=desktop.left+(r.x+r.w/2.0)*desktop.scale,y=desktop.top+(r.y+r.h/2.0)*desktop.scale;
                check(LaptopShell.DesktopLayout.appAt(desktop.x(x),desktop.y(y))==app);
                check(!r.hit(r.x+r.w,r.y));
                check(!desktop.home.hit(r.x,r.y)&&!desktop.close.hit(r.x,r.y));
            }
            check(desktop.home.hit(desktop.x(desktop.left+14*desktop.scale),desktop.y(desktop.top+(desktop.bottom+7)*desktop.scale)));
            check(desktop.close.hit(desktop.x(desktop.left+(desktop.canvasWidth-12)*desktop.scale),desktop.y(desktop.top+12*desktop.scale)));
            check(LaptopShell.HOME.hit(v.x(v.left+(home.x+home.w/2.0)*v.scale),v.y(v.top+(home.y+home.h/2.0)*v.scale)));
            check(LaptopShell.CLOSE.hit(v.x(v.left+420*v.scale),v.y(v.top+15*v.scale)));
            check(LaptopShell.DesktopLayout.appAt(0,0)==null);
        }
        for(int mask=0;mask<32;mask++){
            boolean closed=(mask&1)!=0,alive=(mask&2)!=0,spectator=(mask&4)!=0,held=(mask&8)!=0,slot=(mask&16)!=0;
            check(LaptopShell.sessionValid(closed,alive,spectator,held,slot)==(mask==26));
        }
        check(LaptopShell.placedSessionValid(false,true,false,true,0));
        check(LaptopShell.placedSessionValid(false,true,false,true,64));
        check(!LaptopShell.placedSessionValid(false,true,false,true,64.01));
        check(!LaptopShell.placedSessionValid(false,true,false,false,0));
        check(!LaptopShell.placedSessionValid(true,true,false,true,0));
        check(!LaptopShell.placedSessionValid(false,false,false,true,0));
        check(!LaptopShell.placedSessionValid(false,true,true,true,0));
        check(!LaptopShell.placedSessionValid(false,true,false,true,Double.NaN));
        System.out.println("PASS LaptopShell: "+checks+" desktop, layout, clock and session checks");
    }
}
