package odc;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.*;
import org.lwjgl.input.Keyboard;

/** Wallet display and transfers; physical USB manipulation is exclusively in-world. */
final class CryptoPanel {
    static final int WIDTH=420;
    private final DataOSUiState.CryptoLayout layout;
    private static final int FG=0xff26323d,MUTED=0xff65717e,BG=0xfff0f4f8,WHITE=0xfffafbfc,EDGE=0xff9faebb,BLUE=0xff245790;
    private final Minecraft mc=Minecraft.getMinecraft();private final net.minecraft.inventory.Container menu;private final boolean terminal;
    private NBTTagCompound view=new NBTTagCompound();private int page,confirm=-1;private UUID confirmToken;private String amount="",result="";
    private boolean focus,visible,waiting;private long lastPoll=Long.MIN_VALUE,lastReply=Long.MIN_VALUE;
    CryptoPanel(net.minecraft.inventory.Container menu,boolean terminal){this.menu=menu;this.terminal=terminal;this.layout=terminal?DataOSUiState.CryptoLayout.TERMINAL:DataOSUiState.CryptoLayout.LAPTOP;}
    private String tr(String key){return I18n.format("gui.odc.crypto."+key);}
    void hide(){visible=false;view=new NBTTagCompound();page=0;focus=false;confirm=-1;waiting=false;lastPoll=Long.MIN_VALUE;lastReply=Long.MIN_VALUE;result="";}
    void update(NBTTagCompound tag){
        if(!visible)return;
        UUID old=token();view=tag;lastReply=mc.world==null?0:mc.world.getTotalWorldTime();waiting=false;
        if(!java.util.Objects.equals(old,token())||!tag.getBoolean("CanDeposit"))confirm=-1;
        if(!tag.getBoolean("CanDeposit"))focus=false;
        if(!tag.getString("Result").isEmpty())result=tag.getString("Result");
        if(!tag.getBoolean("Valid"))page=0;
    }
    private boolean canAmount(){try{long n=EconomyStore.amount(amount);return n>0&&n<=view.getLong("SourceKC");}catch(IllegalArgumentException|ArithmeticException e){return false;}}
    private UUID token(){return view.hasUniqueId("Token")?view.getUniqueId("Token"):null;}
    void tick(){
        visible=true;if(mc.world==null)return;long now=mc.world.getTotalWorldTime();
        if(lastReply!=Long.MIN_VALUE&&now-lastReply>40){view=new NBTTagCompound();confirm=-1;waiting=false;}
        if(lastPoll==Long.MIN_VALUE||now-lastPoll>=10||now<lastPoll){lastPoll=now;send(0,0,null);}
    }
    private void send(int action,int slot,UUID t){CryptoPackets.channel.sendToServer(new CryptoPackets.Request(menu.windowId,action,slot,page,t,amount));}
    private void act(int action,int slot){UUID t=token();if(t==null||waiting)return;waiting=true;confirm=-1;send(action,slot,t);}
    private static boolean hit(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    private void rect(int x,int y,int w,int h,int color){Gui.drawRect(x,y,x+w,y+h,color);}
    private void text(String s,int x,int y,int w,int c){mc.fontRenderer.drawString(mc.fontRenderer.trimStringToWidth(s,w),x,y,c);}
    private void button(String s,int x,int y,int w,int h,boolean enabled){
        rect(x,y,w,h,enabled?BLUE:EDGE);text(s,x+4,y+(h-8)/2,w-8,WHITE);
    }
    void draw(int x,int y){
        tick();boolean valid=view.getBoolean("Valid"),present=view.getBoolean("Present"),usable=token()!=null&&!waiting;
        rect(x,y,WIDTH,layout.height,BG);
        text(tr("title"),x+5,y+4,250,FG);
        text(present?(valid?tr("active"):tr("invalid")):tr("empty"),x+5,y+17,410,MUTED);
        if(valid){text(view.getString("Address"),x+5,y+29,406,FG);text(EconomyStore.format(view.getLong("Balance"))+" KriptoCoin",x+5,y+40,195,BLUE);}
        if(terminal&&view.hasKey("SourceKC"))text(tr("source")+": "+EconomyStore.format(view.getLong("SourceKC"))+" KC",x+205,y+40,209,FG);
        if(!terminal){
            rect(x+5,y+54,409,36,WHITE);
            text(tr("physical_insert"),x+10,y+60,399,MUTED);
            text(tr("physical_extract"),x+10,y+73,399,MUTED);
        }
        if(terminal){
            boolean enabled=usable&&view.getBoolean("CanDeposit");
            rect(x+5,y+layout.transferY,130,16,focus?EDGE:WHITE);text(amount.isEmpty()?tr("amount"):amount,x+8,y+layout.transferY+4,124,FG);
            button(confirm==3?tr("confirm"):tr("transfer"),x+139,y+layout.transferY,132,16,enabled&&canAmount());
            button(confirm==4?tr("confirm"):tr("all"),x+275,y+layout.transferY,139,16,enabled);
        }
        text(result.isEmpty()?"":tr("result."+result),x+5,y+layout.resultY,405,MUTED);
        text(tr("history")+" "+(page+1),x+5,y+layout.historyY,230,FG);
        button("<",x+365,y+layout.pagerY,22,14,page>0);button(">",x+391,y+layout.pagerY,22,14,view.getBoolean("More"));
        NBTTagList rows=view.getTagList("Rows",10);
        if(valid)for(int i=0;i<Math.min(4,rows.tagCount());i++){
            NBTTagCompound row=rows.getCompoundTagAt(i);long n=row.getLong("Amount");
            text((n>0?"+":"")+EconomyStore.format(n)+" KC  "+row.getString("Kind")+" / "+row.getString("Status")+"  "+row.getLong("Time")+"  "+row.getString("Other"),x+5,y+layout.rowsY+i*9,410,FG);
        }
    }
    boolean click(int x,int y){
        if(!hit(x,y,0,0,WIDTH,layout.height))return false;
        focus=false;UUID t=token();boolean usable=t!=null&&!waiting;
        if(terminal&&usable&&view.getBoolean("CanDeposit")&&hit(x,y,5,layout.transferY,130,16)){focus=true;confirm=-1;}
        else if(terminal&&usable&&view.getBoolean("CanDeposit")&&(hit(x,y,139,layout.transferY,132,16)&&canAmount()||hit(x,y,275,layout.transferY,139,16))){
            int a=x<273?3:4;if(confirm==a&&t.equals(confirmToken))act(a,0);else{confirm=a;confirmToken=t;}
        }else if(hit(x,y,365,layout.pagerY,22,14)&&page>0){page--;lastPoll=Long.MIN_VALUE;view.removeTag("Rows");}
        else if(hit(x,y,391,layout.pagerY,22,14)&&view.getBoolean("More")){page++;lastPoll=Long.MIN_VALUE;view.removeTag("Rows");}
        return true;
    }
    void blur(){focus=false;confirm=-1;}
    boolean key(char c,int k){
        if(!focus)return false;
        if(k==Keyboard.KEY_ESCAPE||k==Keyboard.KEY_RETURN||k==Keyboard.KEY_NUMPADENTER){focus=false;return true;}
        confirm=-1;if(k==Keyboard.KEY_BACK||k==Keyboard.KEY_DELETE||c>='0'&&c<='9'||c=='.')amount=DataOSUiState.edit(amount,c,k==Keyboard.KEY_BACK,k==Keyboard.KEY_DELETE,22);return true;
    }
}
