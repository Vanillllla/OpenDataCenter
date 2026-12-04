package odc;

import java.util.*;

/** Shared, renderer-independent DataOS table/filter and scrolling primitives. */
final class DataOSUiState {
    // Preserve wire IDs so task, event and pool navigation need no renumbering.
    private static final int[] TABS={0,1,2,3,5,4,6,7};
    static final int TAB_LEFT=5,TAB_STEP=58;
    static int tabId(int index){return index>=0&&index<TABS.length?TABS[index]:-1;}
    static boolean validTab(int tab){return tab>=0&&tab<8;}
    static int tabAt(int x,int y){
        int dx=x-TAB_LEFT;
        return y>=27&&y<44&&dx>=0&&dx%TAB_STEP<TAB_STEP-1?tabId(dx/TAB_STEP):-1;
    }
    static int clamp(int value,int min,int max){return Math.max(min,Math.min(max,value));}
    static boolean hit(int x,int y,int left,int top,int width,int height){return x>=left&&x<left+width&&y>=top&&y<top+height;}
    static boolean matches(String query,String... fields){String q=query.trim().toLowerCase(Locale.ROOT);if(q.isEmpty())return true;for(String s:fields)if(s!=null&&s.toLowerCase(Locale.ROOT).contains(q))return true;return false;}
    static String edit(String value,char c,boolean back,boolean clear,int limit){if(clear)return "";if(back)return value.isEmpty()?value:value.substring(0,value.length()-1);return !Character.isISOControl(c)&&c!=167&&value.length()<limit?value+c:value;}
    /** One window geometry for every tab, detail view and the powered-off shell.
     * The midpoint of the two previous scales preserves readability while
     * retaining extra vertical space on short/wide screens. */
    static final class WindowLayout {
        static final int OLD_HEIGHT=264,TASK_HEIGHT=384,MAX_HEIGHT=540;
        final float scale;
        final int height,originX,originY;
        WindowLayout(int width,int screenHeight,int windowWidth){
            int availableWidth=Math.max(1,width-12),availableHeight=Math.max(1,screenHeight-12);
            float widthLimit=Math.min(1f,availableWidth/(float)windowWidth);
            float oldScale=Math.min(widthLimit,availableHeight/(float)OLD_HEIGHT);
            float taskScale=Math.min(widthLimit,availableHeight/(float)TASK_HEIGHT);
            scale=(oldScale+taskScale)*.5f;
            height=Math.min(MAX_HEIGHT,(int)Math.floor(availableHeight/(double)scale));
            originX=(int)((width-windowWidth*scale)/2);
            originY=(int)((screenHeight-height*scale)/2);
        }
    }
    /** Integer, screen-space enclosure for Forge's GuiContainer bounds and overlay mods.
     * Round outward so no fractional rendered edge is exposed as free overlay space.
     * Logical render dimensions and inverse mouse transforms remain independent. */
    static final class OverlayBounds {
        final int left,top,width,height;
        OverlayBounds(int originX,int originY,int logicalWidth,int logicalHeight,float scale){
            left=originX;top=originY;
            width=Math.max(1,(int)Math.ceil(logicalWidth*(double)scale));
            height=Math.max(1,(int)Math.ceil(logicalHeight*(double)scale));
        }
    }
    /** Preserve the network editor's existing scale and height policy. */
    static final class NetworkWindowLayout {
        final float scale;
        final int height,originX,originY;
        NetworkWindowLayout(int width,int screenHeight,int logicalWidth){
            scale=Math.max(.1f,Math.min(1f,Math.min((width-8f)/logicalWidth,(screenHeight-8f)/320f)));
            height=Math.max(320,Math.min(480,(int)((screenHeight-8)/scale)));
            originX=(int)((width-logicalWidth*scale)/2);
            originY=(int)((screenHeight-height*scale)/2);
        }
    }
    /** One admission policy for drawing and clicking the NCoin transfer controls.
     * Server flags and one-use authorization are still required; client input grants no rights. */
    static final class WalletControls {
        static final int WITHDRAW=0,WITHDRAW_ALL=1,DEPOSIT=2;
        final boolean available,owner,withdraw,deposit;
        final long dc,personal;
        final UUID nonce;
        final boolean awaiting;
        WalletControls(boolean available,boolean owner,boolean withdraw,boolean deposit,
                       long dc,long personal,UUID nonce,UUID sent){
            this.available=available;this.owner=owner;this.withdraw=withdraw;this.deposit=deposit;
            this.dc=dc;this.personal=personal;this.nonce=nonce;
            awaiting=nonce!=null&&nonce.equals(sent);
        }
        boolean authorized(){return available&&owner&&nonce!=null&&!awaiting;}
        boolean canWithdraw(){return authorized()&&withdraw&&dc>0;}
        boolean canDeposit(){return authorized()&&deposit&&personal>0;}
        boolean canEdit(){return canWithdraw()||canDeposit();}
        static long amount(String text){
            return EconomyStore.amount(text==null?null:text.replace(',','.'));
        }
        static String editAmount(String value,char c,boolean back,boolean clear){
            if(back||clear)return edit(value,c,back,clear,22);
            if(c==',')c='.';
            if(c=='.'&&value.indexOf('.')>=0)return value;
            if(c!='.'&&(c<'0'||c>'9'))return value;
            return edit(value,c,false,false,22);
        }
        boolean enabled(int mode,String text){
            if(mode==WITHDRAW_ALL)return canWithdraw();
            if(mode!=WITHDRAW&&mode!=DEPOSIT)return false;
            if(mode==DEPOSIT?!canDeposit():!canWithdraw())return false;
            try{long n=amount(text);return n>0&&n<=(mode==DEPOSIT?personal:dc);}
            catch(IllegalArgumentException|ArithmeticException invalid){return false;}
        }
        String blockReason(){
            if(!available)return "UNAVAILABLE";
            if(!owner)return "DENIED";
            if(!withdraw&&!deposit||dc<=0&&personal<=0)return "NO_FUNDS";
            if(nonce==null||awaiting)return "WAIT_AUTH";
            return "";
        }
    }
    /** Wallet account/transfer layout; two balanced columns keep the native Minecraft font readable. */
    static final class WalletLayout {
        static final int ACCOUNTS_TITLE=5,CARD_TOP=25,CARD_HEIGHT=74,CARD_WIDTH=216;
        static final int LEFT_CARD=11,RIGHT_CARD=235,FORECAST=102;
        static final int TRANSFER_TITLE=118,TRANSFER_ROW=138,STATUS=158;
        static final int ACTIVITY_TITLE=175,NC_ACTIVITY=195,KC_ACTIVITY=208,PENALTIES=221;
        static final int CRYPTO_TOP=242;
        static final int AMOUNT_X=12,AMOUNT_W=105,WITHDRAW_X=121,WITHDRAW_W=90;
        static final int ALL_X=215,ALL_W=100,DEPOSIT_X=319,DEPOSIT_W=132;
        static final int CURRENCY_FILTER_X=12,CURRENCY_FILTER_W=150,TYPE_FILTER_X=166,TYPE_FILTER_W=150;
    }
    /** Wallet panel geometry shared by drawing, hit testing and scrolling. */
    static final class CryptoLayout {
        static final int PANEL_TOP=WalletLayout.CRYPTO_TOP, HINT_SPACE=44, ORIGINAL_HEIGHT=181;
        final boolean terminal;
        final int height,transferY,resultY,historyY,pagerY,rowsY;
        CryptoLayout(boolean terminal){
            this.terminal=terminal;
            int shift=terminal?HINT_SPACE:0;
            height=ORIGINAL_HEIGHT-shift;
            transferY=98-shift;resultY=117-shift;historyY=130-shift;pagerY=126-shift;rowsY=141-shift;
        }
        static final CryptoLayout TERMINAL=new CryptoLayout(true);
        static final CryptoLayout LAPTOP=new CryptoLayout(false);
        static final int FILTER_TOP=PANEL_TOP+TERMINAL.height+10;
        static final int HISTORY_TITLE=FILTER_TOP+19, HISTORY_TOP=HISTORY_TITLE+17;
    }
    /** Fixed planning panel below the independently scrollable task details. */
    static final class TaskPreviewLayout {
        static final int LEFT=8, WIDTH=449, SLIDER_X=125, SLIDER_WIDTH=282, HEIGHT=120;
        static int top(int windowHeight){return windowHeight-154;}
        static boolean available(int section,boolean hasType,boolean hasJob,boolean archived){return (section==1||section==2||section==4)&&hasType&&!hasJob&&!archived;}
        static int detailRows(int windowHeight,boolean preview){return Math.max(1,preview?(top(windowHeight)-53-4)/13:(windowHeight-91)/13);}
        static int unitsAt(int x,int maxUnits){
            int travel=SLIDER_WIDTH-8;
            return 1+(int)Math.round(clamp(x-SLIDER_X-4,0,travel)*(double)(maxUnits-1)/travel);
        }
    }
    static final class TaskLayout {
        static final int ROW_TOP=84,ROW_HEIGHT=22,FOOTER=52;
        static final int LEFT=7,RIGHT=456,COLUMNS=6,PADDING=3;
        static final int ID=0,NAME=1,RULE=2,SCORE=3,PAY=4,STATE=5;
        private static final int[] EDGES={LEFT,36,174,250,300,394,RIGHT};
        static int left(int column){return EDGES[column];}
        static int width(int column){return EDGES[column+1]-EDGES[column];}
        static int textWidth(int column){return width(column)-2*PADDING;}
        static int columnAt(int x){
            for(int i=0;i<COLUMNS;i++)if(x>=left(i)&&x<left(i)+width(i))return i;
            return -1;
        }
        static int rowAt(int height,int count,int scroll,int x,int y){
            if(columnAt(x)<0||y<ROW_TOP||y>=ROW_TOP+rows(height)*ROW_HEIGHT)return -1;
            int index=clampScroll(height,count,scroll)+(y-ROW_TOP)/ROW_HEIGHT;
            return index<count?index:-1;
        }
        static int scrollPixels(int scroll){return scroll*ROW_HEIGHT;}
        static int scrollRows(int pixels){return (pixels+ROW_HEIGHT/2)/ROW_HEIGHT;}
        static int bottom(int height){return height-FOOTER;}
        static int listHeight(int height){return Math.max(ROW_HEIGHT,bottom(height)-ROW_TOP);}
        static int rows(int height){return Math.max(1,listHeight(height)/ROW_HEIGHT);}
        static int maxScroll(int height,int count){return Math.max(0,count-rows(height));}
        static int clampScroll(int height,int count,int scroll){return clamp(scroll,0,maxScroll(height,count));}
        // Match row-based scrolling to the full-height track including the
        // partial-row remainder, so the last row reaches the exact bottom.
        static int contentHeight(int height,int count){return listHeight(height)+maxScroll(height,count)*ROW_HEIGHT;}
        static boolean catalogSection(int section){return section>=1&&section<=4;}
    }
    static final class Scroll {
        final int view,content,max,thumb,room;
        Scroll(int view,int content){this.view=Math.max(1,view);this.content=Math.max(0,content);max=Math.max(0,this.content-this.view);thumb=Math.min(this.view,Math.max(10,(int)((long)this.view*this.view/Math.max(this.view,this.content))));room=this.view-thumb;}
        int position(int value){return max==0?0:(int)((long)room*clamp(value,0,max)/max);}
        int value(int position){return room==0?0:clamp((int)((long)position*max/room),0,max);}
    }
    static final class Query {
        final String search,pool;final int power,column;final boolean descending;
        Query(String search,String pool,int power,int column,boolean descending){this.search=search==null?"":search.replace('\n',' ').replace('\r',' ');this.pool=pool==null?"":pool.replace('\n',' ').replace('\r',' ');this.power=clamp(power,0,3);this.column=clamp(column,0,8);this.descending=descending;}
        String encode(){return search+"\n"+pool+"\n"+power+"\n"+column+"\n"+(descending?1:0);}
        static Query decode(String raw){if(raw==null||raw.length()>150)return defaults();String[] p=raw.split("\n",-1);if(p.length!=5||p[0].length()>64||p[1].length()>32)return defaults();try{return new Query(p[0],p[1],Integer.parseInt(p[2]),Integer.parseInt(p[3]),"1".equals(p[4]));}catch(NumberFormatException e){return defaults();}}
        static Query defaults(){return new Query("","",0,1,false);}
        boolean accepts(String name,int id,String pool,boolean enabled,boolean powered){return matches(search,name,Integer.toString(id),"#"+id)&&(this.pool.isEmpty()||this.pool.equals(pool))&&(power==0||power==1&&powered||power==2&&!enabled||power==3&&enabled&&!powered);}
    }
    static <T> Comparator<T> ordered(Comparator<T> main,Comparator<T> tie,boolean reverse){return (reverse?main.reversed():main).thenComparing(tie);}
    static final class History<T> {
        private final Deque<T> entries=new ArrayDeque<>();
        void push(T state){if(entries.size()>=32)entries.removeFirst();entries.addLast(state);}
        T pop(){return entries.pollLast();}boolean available(){return !entries.isEmpty();}
    }
}
