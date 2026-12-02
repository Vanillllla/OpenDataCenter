package odc;
import java.io.IOException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
final class GraphicsScreen extends GuiScreen {
    private final GuiScreen parent;
    private GraphicsOptions draft;
    private int page,perPage;
    private String error="";
    GraphicsScreen(GuiScreen parent){this.parent=parent;draft=ClientGraphics.get();}
    private static String tr(String key){return I18n.format("gui.odc.graphics."+key);}
    private static String value(GraphicsOptions.Option o,int v){
        if(o.max==1)return tr(v==0?"off":"on");
        if(o==GraphicsOptions.Option.PARTICLES)return v+"%";
        if(o==GraphicsOptions.Option.DETAIL)return "LOD "+v;
        if(o==GraphicsOptions.Option.LAN||o==GraphicsOptions.Option.POWER||o==GraphicsOptions.Option.HOSES||o==GraphicsOptions.Option.CONNECTORS)return tr("quality"+v);
        return Integer.toString(v);
    }
    @Override public void initGui(){
        buttonList.clear();perPage=Math.max(1,(height-104)/24);
        int count=GraphicsOptions.Option.values().length,pages=(count+perPage-1)/perPage;page=Math.min(page,pages-1);
        int w=Math.min(340,width-16),x=(width-w)/2;
        addButton(new GuiButton(1,x,24,w,20,tr("profile")+": "+tr("profile."+draft.profile.name().toLowerCase(java.util.Locale.ROOT))));
        for(int i=page*perPage;i<Math.min(count,(page+1)*perPage);i++){
            GraphicsOptions.Option o=GraphicsOptions.Option.values()[i];
            addButton(new GuiButton(100+i,x,49+(i-page*perPage)*24,w,20,tr(o.name().toLowerCase(java.util.Locale.ROOT))+": "+value(o,draft.get(o))));
        }
        int bw=(w-8)/3;
        addButton(new GuiButton(2,x,height-52,bw,20,"<")).enabled=page>0;
        addButton(new GuiButton(3,x+bw+4,height-52,bw,20,(page+1)+" / "+pages)).enabled=false;
        addButton(new GuiButton(4,x+2*(bw+4),height-52,bw,20,">")).enabled=page+1<pages;
        addButton(new GuiButton(5,x,height-27,bw,20,tr("defaults")));
        addButton(new GuiButton(6,x+bw+4,height-27,bw,20,tr("apply")));
        addButton(new GuiButton(7,x+2*(bw+4),height-27,bw,20,I18n.format("gui.cancel")));
    }
    @Override protected void actionPerformed(GuiButton b){
        if(b.id==7){mc.displayGuiScreen(parent);return;}
        if(b.id==6){try{ClientGraphics.apply(draft);mc.displayGuiScreen(parent);}catch(IOException ex){error=tr("save_error");}return;}
        if(b.id==1)draft=GraphicsOptions.preset(GraphicsOptions.Profile.values()[(draft.profile.ordinal()+1)%4]);
        else if(b.id==2)page--;else if(b.id==4)page++;
        else if(b.id==5){draft=GraphicsOptions.preset(GraphicsOptions.Profile.HIGH);page=0;}
        else if(b.id>=100)draft=draft.cycle(GraphicsOptions.Option.values()[b.id-100],isShiftKeyDown());
        initGui();
    }
    @Override protected void keyTyped(char c,int k)throws IOException{if(k==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(parent);return;}super.keyTyped(c,k);}
    @Override public void drawScreen(int mx,int my,float partial){
        drawDefaultBackground();drawCenteredString(fontRenderer,tr("title"),width/2,9,0xffffff);super.drawScreen(mx,my,partial);
        if(!error.isEmpty())drawCenteredString(fontRenderer,error,width/2,height-65,0xff6666);
        for(GuiButton b:buttonList)if(b.id>=100&&b.isMouseOver()){
            String key=GraphicsOptions.Option.values()[b.id-100].name().toLowerCase(java.util.Locale.ROOT);
            drawHoveringText(fontRenderer.listFormattedStringToWidth(tr(key+".tip"),Math.max(100,Math.min(250,width-30))),mx,my);break;
        }
    }
}
