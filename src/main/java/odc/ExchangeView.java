package odc;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/** Client-only Open by Biit application; all authoritative offers are issued by the server. */
final class ExchangeView {
    private static final int BG=0xff11151b,PANEL=0xff1d242e,EDGE=0xff38414d,INK=0xffe6edf5,MUTED=0xff9caab9,GOLD=0xffffbd48,UP=0xff42cf98,DOWN=0xfff06a77;
    private static final int LEFT=58,TOP=78,W=357,H=108;
    private final Minecraft mc=Minecraft.getMinecraft();private final LaptopMenu menu;
    private final List<ExchangeChart.Point> points=new ArrayList<>();
    private ExchangeChart.Scale scale=new ExchangeChart.Scale(points);
    private NBTTagList trades=new NBTTagList();
    private boolean available,opened,opening,history,morePoints,moreTrades,focus,buy;
    private int serial,pending,pendingAction=-1,tradeOffset;
    private long lastSend=Long.MIN_VALUE,lastPoll=Long.MIN_VALUE,lastReply=Long.MIN_VALUE,period=-1,rate,bank,wallet,step,graphPeriod=-1,graphFirst=-1;
    private boolean dialog,tradeDirty;
    private UUID quote;private long quoteNC,quoteGross,quoteFee,quotePeriod;
    private int feePercent;
    private String amount="",result="";
    ExchangeView(LaptopMenu m){menu=m;}
    private String tr(String s){return I18n.format("gui.odc.exchange."+s);}
    private long now(){return mc.world==null?0:mc.world.getTotalWorldTime();}
    boolean available(){return menu.hasUsb()&&available;}
    boolean opened(){return opened||opening;}
    private void send(int action,int offset,long kc,long p,boolean b,UUID token){
        int seq=++serial;ExchangePackets.channel.sendToServer(new ExchangePackets.Request(menu.windowId,action,seq,offset,kc,p,b,token));
        lastSend=now();if(action!=ExchangePackets.CLOSE&&action!=ExchangePackets.CANCEL){pending=seq;pendingAction=action;}
    }
    void open(){if(!available()||opened())return;resetTrade();opening=true;opened=false;history=false;tradeOffset=0;points.clear();scale=new ExchangeChart.Scale(points);graphPeriod=-1;period=-1;trades=new NBTTagList();result="";send(ExchangePackets.OPEN,0,0,0,false,null);}
    void close(){if(opened())send(ExchangePackets.CLOSE,0,0,0,false,null);clear();}
    private void clear(){opened=false;opening=false;available=false;pending=0;pendingAction=-1;bank=wallet=rate=0;period=-1;graphPeriod=-1;points.clear();scale=new ExchangeChart.Scale(points);trades=new NBTTagList();history=false;morePoints=false;moreTrades=false;tradeDirty=false;tradeOffset=0;resetTrade();lastPoll=Long.MIN_VALUE;result="";}
    private void resetTrade(){dialog=false;focus=false;quote=null;amount="";}
    void cancelTrade(){if(!dialog)return;if(pendingAction==ExchangePackets.CONFIRM)return;send(ExchangePackets.CANCEL,0,0,0,false,null);pending=0;pendingAction=-1;resetTrade();}
    void usbChanged(NBTTagCompound tag){if(!tag.getBoolean("Valid")){if(opened())close();available=false;lastPoll=Long.MIN_VALUE;}else if(!opened()){available=menu.hasUsb();lastPoll=Long.MIN_VALUE;}}
    void tick(boolean desktop){
        if(!menu.hasUsb())return;long n=now();
        if(opened&&lastReply!=Long.MIN_VALUE&&n-lastReply>80){boolean uncertain=pendingAction==ExchangePackets.CONFIRM;close();result=uncertain?"UNCERTAIN":"UNAVAILABLE";return;}
        if(pending!=0&&n-lastSend>60){
            if(pendingAction==ExchangePackets.STATUS||pendingAction==ExchangePackets.GRAPH||pendingAction==ExchangePackets.TRADES){if(pendingAction==ExchangePackets.TRADES)tradeDirty=true;pending=0;pendingAction=-1;lastPoll=Long.MIN_VALUE;return;}
            boolean uncertain=pendingAction==ExchangePackets.CONFIRM;clear();
            result=uncertain?"UNCERTAIN":"UNAVAILABLE";send(ExchangePackets.CLOSE,0,0,0,false,null);return;
        }
        if(pending!=0||lastSend==n)return;
        if(!opened&&!opening&&!desktop)return;
        if(!opened&&!opening){if(lastPoll==Long.MIN_VALUE||n-lastPoll>=10){lastPoll=n;send(ExchangePackets.STATUS,0,0,0,false,null);}return;}
        if(!opened)return;
        if(history&&!dialog&&n%40==0)tradeDirty=true;
        if(lastPoll==Long.MIN_VALUE||n-lastPoll>=10){lastPoll=n;send(ExchangePackets.STATUS,0,0,period,false,null);return;}
        if(!history&&morePoints){send(ExchangePackets.GRAPH,points.size(),graphFirst,period,false,null);return;}
        if(history&&tradeDirty){tradeDirty=false;send(ExchangePackets.TRADES,tradeOffset,0,period,false,null);}
    }
    void update(ExchangePackets.View m){
        if(m.serial!=pending||m.action!=pendingAction)return;
        pending=0;pendingAction=-1;lastReply=now();NBTTagCompound t=m.tag;
        boolean wasOpen=opened||opening;available=t.getBoolean("Available")&&menu.hasUsb();
        String status=t.getString("Result");
        if(!t.getBoolean("Open")){
            if(wasOpen){clear();available=t.getBoolean("Available")&&menu.hasUsb();result=status.isEmpty()?"KEY_CHANGED":status;}
            return;
        }
        if(!wasOpen)return;
        opening=false;opened=true;
        if(t.hasKey("Rate")){
            long old=period;rate=t.getLong("Rate");period=t.getLong("Period");bank=t.getLong("Bank");wallet=t.getLong("Wallet");step=t.getLong("Step");feePercent=t.getInteger("FeePercent");
            if(old!=period||graphFirst!=t.getLong("First")){points.clear();scale=new ExchangeChart.Scale(points);graphPeriod=period;graphFirst=t.getLong("First");morePoints=true;if(old>=0&&old!=period&&dialog){quote=null;result="PRICE_CHANGED";}}
        }
        if(t.hasKey("Points",9)&&t.getLong("Period")==graphPeriod){
            NBTTagList list=t.getTagList("Points",10);List<ExchangeChart.Point> page=new ArrayList<>();
            for(int i=0;i<list.tagCount();i++){NBTTagCompound p=list.getCompoundTagAt(i);page.add(new ExchangeChart.Point(p.getLong("Time"),p.getLong("Rate")));}
            if(ExchangeChart.append(points,page,t.getInteger("Offset"))){morePoints=t.getBoolean("MorePoints");scale=new ExchangeChart.Scale(points);}
            else{points.clear();scale=new ExchangeChart.Scale(points);morePoints=false;result="UNAVAILABLE";}
        }
        if(t.hasKey("Trades",9)&&t.getInteger("TradeOffset")==tradeOffset){trades=t.getTagList("Trades",10);moreTrades=t.getBoolean("MoreTrades");}
        if(m.action==ExchangePackets.QUOTE&&dialog&&t.hasUniqueId("Quote")&&t.getLong("QuotePeriod")==period){
            quote=t.getUniqueId("Quote");quoteNC=t.getLong("QuoteNC");quoteGross=t.getLong("QuoteGross");quoteFee=t.getLong("QuoteFee");quotePeriod=t.getLong("QuotePeriod");focus=false;result="";
        }
        if(m.action==ExchangePackets.CONFIRM){quote=null;if("OK".equals(status)){resetTrade();tradeOffset=0;tradeDirty=true;}}
        if(!status.isEmpty())result=status;
    }
    private void rect(int x,int y,int w,int h,int c){Gui.drawRect(x,y,x+w,y+h,c);}
    private void text(String s,int x,int y,int w,int c){mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(s,Math.max(0,w)),x,y,c);}
    private void right(String s,int x,int y,int w,int c){String t=mc.fontRenderer.trimStringToWidth(s,w);text(t,x+w-mc.fontRenderer.getStringWidth(t),y,w,c);}
    private void button(String s,int x,int y,int w,int h,int color,boolean enabled){rect(x,y,w,h,enabled?color:EDGE);String t=mc.fontRenderer.trimStringToWidth(s,w-6);text(t,x+(w-mc.fontRenderer.getStringWidth(t))/2,y+(h-8)/2,w-6,enabled?0xff11151b:MUTED);}
    private static boolean hit(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    private String fmt(long value){return EconomyStore.format(value);}
    private String nc(long value){return EconomyStore.formatNC(value);}
    void draw(int mx,int my){
        rect(0,0,440,LaptopShell.APP_BOTTOM,BG);rect(0,0,440,32,PANEL);
        // Original paired rising/falling mark, no external brand artwork.
        rect(12,9,5,14,GOLD);rect(19,5,5,18,GOLD);rect(26,12,5,11,INK);rect(33,8,5,15,INK);
        text("Open by Biit",44,10,170,INK);text("KC / NC",226,10,150,GOLD);
        if(!opened){text(tr("loading"),15,45,410,MUTED);return;}
        text(tr("rate")+": "+nc(rate)+" NC/KC",12,39,416,GOLD);
        text(tr("bank")+": "+nc(bank)+" NC",12,53,206,INK);
        text(tr("wallet")+": "+fmt(wallet)+" KC",225,53,203,INK);
        if(history)drawHistory();else drawChart(mx,my);
        button(tr("buy"),12,204,115,22,UP,!dialog&&pendingAction!=ExchangePackets.CONFIRM);
        button(tr("sell"),133,204,115,22,DOWN,!dialog&&pendingAction!=ExchangePackets.CONFIRM);
        button(tr(history?"chart":"history"),254,204,174,22,GOLD,!dialog);
        if(!result.isEmpty())text(tr("result."+result),12,191,416,"OK".equals(result)?UP:GOLD);
        if(dialog)drawTrade();
    }
    private void drawChart(int mx,int my){
        rect(12,67,416,121,PANEL);
        for(int i=0;i<=3;i++){
            int y=(int)Math.round(scale.y(scale.axisRate(i,3),TOP,H));rect(LEFT,y,W,1,EDGE);right(nc(scale.axisRate(i,3)),14,y-4,40,MUTED);
        }
        if(points.isEmpty()){text(tr("loading"),LEFT+8,TOP+35,W-16,MUTED);return;}
        // One batched line draw even with thousands of observations.
        GlStateManager.disableTexture2D();GlStateManager.enableBlend();
        BufferBuilder b=Tessellator.getInstance().getBuffer();b.begin(GL11.GL_LINES,DefaultVertexFormats.POSITION_COLOR);
        for(int i=1;i<points.size();i++){
            ExchangeChart.Point a=points.get(i-1),p=points.get(i);int color=p.rate>=a.rate?UP:DOWN;
            vertex(b,a,color);vertex(b,p,color);
        }
        Tessellator.getInstance().draw();GlStateManager.enableTexture2D();GlStateManager.disableBlend();GlStateManager.color(1,1,1,1);
        ExchangeChart.Point last=points.get(points.size()-1);rect((int)scale.x(last.time,LEFT,W)-1,(int)scale.y(last.rate,TOP,H)-1,3,3,GOLD);
        if(hit(mx,my,LEFT,TOP,W+1,H+1)&&!dialog){
            int index=ExchangeChart.nearest(points,scale,mx,LEFT,W);ExchangeChart.Point p=points.get(index);
            int x=(int)scale.x(p.time,LEFT,W),y=(int)scale.y(p.rate,TOP,H);rect(x,TOP,1,H,EDGE);rect(x-2,y-2,5,5,GOLD);
            String tip=tr("day")+" "+ExchangeChart.time(p.time)+" | "+nc(p.rate)+" NC";
            int tw=Math.min(300,mc.fontRenderer.getStringWidth(tip)+8),tx=Math.max(LEFT,Math.min(x+5,LEFT+W-tw));
            rect(tx,TOP+3,tw,15,BG);text(tip,tx+4,TOP+7,tw-8,INK);
        }else{
            text(tr("day")+" "+ExchangeChart.time(points.get(0).time),LEFT,68,170,MUTED);
            right(tr("day")+" "+ExchangeChart.time(last.time),LEFT+180,68,W-180,MUTED);
        }
    }
    private void vertex(BufferBuilder b,ExchangeChart.Point p,int color){b.pos(scale.x(p.time,LEFT,W),scale.y(p.rate,TOP,H),0).color((color>>16)&255,(color>>8)&255,color&255,255).endVertex();}
    private void drawHistory(){
        rect(12,67,416,121,PANEL);
        text(tr("side"),16,70,44,MUTED);text("KC",61,70,72,MUTED);text("NC",135,70,75,MUTED);text(tr("rate"),212,70,65,MUTED);text(tr("day"),279,70,76,MUTED);text(tr("status"),356,70,68,MUTED);
        for(int i=0;i<Math.min(6,trades.tagCount());i++){
            NBTTagCompound t=trades.getCompoundTagAt(i);int y=83+i*13;if(i%2==0)rect(14,y-1,412,13,BG);
            boolean b=t.getBoolean("Buy");text(tr(b?"buy":"sell"),16,y,44,b?UP:DOWN);text(fmt(t.getLong("KC")),61,y,72,INK);text(nc(t.getLong("NC")),135,y,75,INK);text(nc(t.getLong("Rate")),212,y,65,INK);text(ExchangeChart.time(t.getLong("Time")),279,y,76,MUTED);text(tr("result."+t.getString("Status")),356,y,68,INK);
        }
        if(trades.tagCount()==0)text(tr("empty_history"),16,93,412,MUTED);
        button("<",16,169,29,15,GOLD,tradeOffset>0);text(Integer.toString(tradeOffset/6+1),52,173,40,INK);button(">",96,169,29,15,GOLD,moreTrades);
    }
    private long quantity(){try{return EconomyStore.amount(amount);}catch(IllegalArgumentException|ArithmeticException e){return 0;}}
    private long estimated(){try{return ExchangeMarket.tradeCost(quantity(),rate);}catch(IllegalArgumentException|ArithmeticException e){return -1;}}
    private boolean canQuote(){return ExchangeMarket.canTrade(buy,bank,wallet,quantity(),rate,feePercent);}
    private static final int[] PERCENTAGES={25,50,75,100};
    private long quickQuantity(int percent){
        try{return ExchangeMarket.percentageQuantity(buy,bank,wallet,rate,percent,feePercent);}
        catch(IllegalArgumentException|ArithmeticException e){return 0;}
    }
    private void invalidateAmount(){
        if(quote!=null||pendingAction==ExchangePackets.QUOTE){
            send(ExchangePackets.CANCEL,0,0,0,false,null);
            // Do not discard an unrelated STATUS/GRAPH request.
            if(pendingAction==ExchangePackets.QUOTE){pending=0;pendingAction=-1;}
        }
        quote=null;result="";
    }
    private void choosePercent(int percent){
        if(pendingAction==ExchangePackets.CONFIRM)return;
        long kc=quickQuantity(percent);
        if(kc==0){invalidateAmount();amount="";focus=true;result="BELOW_MINIMUM";return;}
        invalidateAmount();amount=fmt(kc);focus=true;
    }
    private void drawTrade(){
        rect(0,30,440,LaptopShell.APP_BOTTOM-30,0xb0000000);rect(66,36,308,189,PANEL);rect(66,36,308,2,GOLD);
        text(tr(buy?"buy":"sell")+" KriptoCoin",78,45,280,GOLD);
        text(tr("rate")+": "+nc(rate)+" NC/KC",78,59,284,INK);
        text(tr("available")+": "+(buy?nc(bank)+" NC":fmt(wallet)+" KC"),78,72,284,INK);
        text(tr("quantity")+" (KC)",78,87,284,MUTED);
        rect(78,98,284,19,focus?EDGE:BG);text(amount+(focus?"_":""),83,104,274,INK);
        for(int i=0;i<PERCENTAGES.length;i++){
            int percent=PERCENTAGES[i];long quick=quickQuantity(percent);
            button(percent+"%",78+i*72,120,68,14,GOLD,pendingAction!=ExchangePackets.CONFIRM&&quick>0);
        }
        text(tr("minimum")+": "+fmt(ExchangeMarket.MIN_TRADE_KC)+" KC  |  "+tr("step")+": "+fmt(step)+" KC",78,137,284,MUTED);
        long value=quote!=null?quoteGross:estimated();
        long fee=quote!=null?quoteFee:value<0?0:ExchangeMarket.fee(value,feePercent);
        long total=quote!=null?quoteNC:value<0||buy&&value>Long.MAX_VALUE-fee?-1:ExchangeMarket.net(buy,value,feePercent);
        if(value>=0)text(tr("gross")+" "+nc(value)+" NC  ·  "+tr("fee")+" "+nc(fee)+" NC",78,149,284,INK);
        if(total>=0)text(tr(buy?"pay":"receive")+" "+nc(total)+" NC",78,161,284,quote!=null?GOLD:INK);
        if(!result.isEmpty())text(tr("result."+result),78,172,284,GOLD);
        else if(!amount.isEmpty()&&quantity()<ExchangeMarket.MIN_TRADE_KC||quickQuantity(100)==0)text(tr("result.BELOW_MINIMUM"),78,172,284,DOWN);
        else if(value>0&&!canQuote())text(tr("result.INSUFFICIENT"),78,172,284,DOWN);
        button(tr(quote==null?"quote":"confirm"),78,184,174,22,UP,pending==0&&(quote!=null||canQuote()));
        button(tr("cancel"),258,184,104,22,GOLD,pendingAction!=ExchangePackets.CONFIRM);
    }
    private void start(boolean b){buy=b;dialog=true;focus=true;quote=null;amount="";result="";}
    void click(int x,int y){
        if(!opened)return;
        if(dialog){
            if(hit(x,y,258,184,104,22)){cancelTrade();return;}
            if(pendingAction==ExchangePackets.CONFIRM)return;
            if(hit(x,y,78,98,284,19)){focus=true;return;}
            for(int i=0;i<PERCENTAGES.length;i++)if(hit(x,y,78+i*72,120,68,14)){choosePercent(PERCENTAGES[i]);return;}
            if(hit(x,y,78,184,174,22)&&pending==0){
                focus=false;
                if(quote!=null&&quotePeriod==period){UUID token=quote;quote=null;send(ExchangePackets.CONFIRM,0,0,0,false,token);}
                else if(canQuote()){result="";send(ExchangePackets.QUOTE,0,quantity(),period,buy,null);}
            }return;
        }
        if(hit(x,y,12,204,115,22)){start(true);return;}
        if(hit(x,y,133,204,115,22)){start(false);return;}
        if(hit(x,y,254,204,174,22)){history=!history;tradeOffset=0;tradeDirty=history;trades=new NBTTagList();moreTrades=false;return;}
        if(history&&hit(x,y,16,169,29,15)&&tradeOffset>0)page(-1);
        if(history&&hit(x,y,96,169,29,15)&&moreTrades)page(1);
    }
    private void page(int direction){if(pending!=0)return;tradeOffset=Math.max(0,tradeOffset+direction*6);tradeDirty=true;trades=new NBTTagList();moreTrades=false;}
    void wheel(int direction){if(history&&!dialog){if(direction>0&&tradeOffset>0)page(-1);else if(direction<0&&moreTrades)page(1);}}
    boolean key(char ch,int key){
        if(!dialog)return false;
        if(key==Keyboard.KEY_ESCAPE){cancelTrade();return true;}
        if(pendingAction==ExchangePackets.CONFIRM)return true;
        if(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER){click(80,185);return true;}
        if(focus&&(key==Keyboard.KEY_BACK||key==Keyboard.KEY_DELETE||ch>='0'&&ch<='9'||ch=='.')){
            invalidateAmount();amount=DataOSUiState.edit(amount,ch,key==Keyboard.KEY_BACK,key==Keyboard.KEY_DELETE,22);
        }return true;
    }
    String desktopMessage(){return result.isEmpty()?"":tr("result."+result);}
}
