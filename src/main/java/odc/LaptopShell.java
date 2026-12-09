package odc;

import java.util.*;

/** Side-independent desktop state, app registry and virtual canvas geometry. */
final class LaptopShell {
    static final int WIDTH=440, HEIGHT=250, TASKBAR_HEIGHT=17, APP_BOTTOM=HEIGHT-TASKBAR_HEIGHT;
    enum App {
        DATA("dataos","DataOS",false,0xff4385c9),
        NET("netos","NetOS",false,0xff288f86),
        MARKET("odns","ODNS Market",true,0xffff8b10),
        EXCHANGE("exchange","Open by Biit",false,0xffe6a531),
        MANUAL("manual","ODC Manual",true,0xff557da8),
        OMAZON("omazon","OMazon",true,0xff232f3e);
        final String id,title;
        final boolean available;
        final int color;
        App(String id,String title,boolean available,int color){this.id=id;this.title=title;this.available=available;this.color=color;}
    }
    /** Client gate is fail-closed until a server reply confirms delivery. */
    static final class StarterWelcome {
        private boolean ready,pending;
        private UUID nonce;
        private int remaining;
        private String status="";
        boolean ready(){return ready;}
        boolean pending(){return pending;}
        boolean canClaim(){return !ready&&!pending&&nonce!=null;}
        boolean canRetry(){return !ready&&!pending&&nonce==null;}
        String status(){return status;}
        UUID begin(boolean claim){
            if(ready||pending||claim&&nonce==null)return null;
            UUID token=claim?nonce:new UUID(0,0);
            nonce=null;pending=true;remaining=200;status="";
            return token;
        }
        void tick(){
            if(pending&&--remaining<=0){pending=false;nonce=null;status="TIMEOUT";}
        }
        void reply(boolean claimed,UUID token,String result){
            if(ready)return;
            pending=false;ready=claimed;nonce=claimed?null:token;status=result;
        }
    }
    static final Rect STARTER_BUTTON=new Rect(93,169,254,32);
    private App current;
    App current(){return current;}
    boolean open(App app){return open(app,false);}
    static boolean available(App app,boolean authorized){return app!=null&&(app.available||app==App.EXCHANGE&&authorized);}
    /** Localized hint prefix; the exchange is implemented, not a future app. */
    static String disabledHint(App app,boolean authorized,boolean hasUsb){
        if(app==null||available(app,authorized&&hasUsb))return "";
        return app==App.EXCHANGE?(hasUsb?"insert_key":"place_laptop"):"inactive";
    }
    boolean open(App app,boolean authorized){if(!available(app,authorized))return false;current=app;return true;}
    void home(){current=null;}
    static boolean sessionValid(boolean closed,boolean alive,boolean spectator,boolean held,boolean slotMatches){
        return !closed&&alive&&!spectator&&held&&slotMatches;
    }
    static boolean placedSessionValid(boolean closed,boolean alive,boolean spectator,boolean present,double distanceSq){
        return !closed&&alive&&!spectator&&present&&distanceSq>=0&&distanceSq<=64;
    }
    static String clock(long worldTime){
        long t=Math.floorMod(worldTime,24000L);
        long minutes=(t*1440/24000+360)%1440;
        return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    static final class Rect {
        final int x,y,w,h;
        Rect(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;}
        boolean hit(double mx,double my){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    }
    static final Rect HOME=new Rect(8,APP_BOTTOM+2,13,13), CLOSE=new Rect(408,5,25,21);
    // ODNS header shares the shell's coordinates; CLOSE remains reserved for the shell.
    static final Rect MARKET_HOME=new Rect(8,8,40,18), MARKET_CATALOG=new Rect(52,8,57,18),
        MARKET_CONFIG=new Rect(113,8,86,18), MARKET_SEARCH=new Rect(203,9,113,16),
        MARKET_BALANCE=new Rect(320,12,48,9), MARKET_CART=new Rect(372,8,30,18);
    // Three-column configurator. All controls stay above the shared taskbar.
    static final class ConfigLayout {
        static final Rect STATS=new Rect(6,37,145,APP_BOTTOM-40),
            BUILD=new Rect(155,37,133,APP_BOTTOM-40),
            PARTS=new Rect(292,37,142,APP_BOTTOM-40);
        static final int LIST_TOP=51,SLOT_STEP=18,PART_STEP=19,
            CLEAR_Y=216,ORDER_Y=215,FOOTER=166;
        static final int SLOTS=(CLEAR_Y-LIST_TOP)/SLOT_STEP,
            CANDIDATES=(FOOTER-LIST_TOP)/PART_STEP;
        static int scrollColumn(int x,int y){
            if(BUILD.hit(x,y)&&y>=LIST_TOP&&y<CLEAR_Y)return 1;
            if(PARTS.hit(x,y)&&y>=LIST_TOP&&y<FOOTER)return 2;
            return 0;
        }
    }
    static final class DesktopLayout {
        static final int WIDTH=284, HEIGHT=130, ICON=20;
        static final Rect HOME=new Rect(8,HEIGHT-TASKBAR_HEIGHT+2,13,13),
            CLOSE=new Rect(WIDTH-23,5,17,17);

        static Rect app(App app){
            int index=app.ordinal();
            return new Rect(14+index%3*86,25+index/3*42,78,37);
        }

        static App appAt(double x,double y){
            for(App app:App.values())if(app(app).hit(x,y))return app;
            return null;
        }
    }
    /** Page history is independent of the renderer and never includes duplicate visits. */
    static final class ManualHistory {
        private final List<String> pages=new ArrayList<>();
        private int index=-1;
        String current(){return index<0?null:pages.get(index);}
        boolean backAvailable(){return index>0;}
        boolean forwardAvailable(){return index+1<pages.size();}
        void visit(String id){
            if(id==null||id.equals(current()))return;
            while(pages.size()>index+1)pages.remove(pages.size()-1);
            pages.add(id);index++;
        }
        boolean back(){if(!backAvailable())return false;index--;return true;}
        boolean forward(){if(!forwardAvailable())return false;index++;return true;}
    }
    static int manualScroll(int offset,int delta,int total,int visible){
        long next=(long)offset+delta;
        return (int)Math.max(0,Math.min(next,Math.max(0,total-visible)));
    }
    static final class View {
        final double scale,left,top;
        final int canvasWidth,canvasHeight,bottom;
        final Rect close,home;
        View(int width,int height){this(width,height,false);}
        View(int width,int height,boolean desktop){
            scale=Math.min(2.0,Math.min(Math.max(1,width-8)/(double)WIDTH,Math.max(1,height-8)/(double)HEIGHT));
            canvasWidth=desktop?DesktopLayout.WIDTH:WIDTH;
            canvasHeight=desktop?DesktopLayout.HEIGHT:HEIGHT;
            bottom=canvasHeight-TASKBAR_HEIGHT;
            close=desktop?DesktopLayout.CLOSE:CLOSE;
            home=desktop?DesktopLayout.HOME:HOME;
            left=(width-canvasWidth*scale)/2;
            top=(height-canvasHeight*scale)/2;
        }
        double x(double screenX){return (screenX-left)/scale;}
        double y(double screenY){return (screenY-top)/scale;}
    }
}
