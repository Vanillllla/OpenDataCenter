package odc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public final class DifficultyGuiFactory implements IModGuiFactory {
    @Override public void initialize(Minecraft minecraft){}
    @Override public boolean hasConfigGui(){return true;}
    @Override public GuiScreen createConfigGui(GuiScreen parent){return new Screen(parent);}
    @Override public Set<RuntimeOptionCategoryElement> runtimeGuiCategories(){return Collections.emptySet();}

    private static String text(String key,Object... values){return I18n.format("gui.odc.difficulty."+key,values);}
    private static String label(String id){return BalanceProfiles.builtIn(id)?text(BalanceProfiles.canonicalId(id)):id;}

    private static final class Screen extends GuiScreen {
        private final GuiScreen parent;
        private final List<String> profiles=new ArrayList<>();
        private Path worldSelection;
        private GuiButton save;
        private ProfileList list;
        private boolean remote;
        private int selected=-1;
        private String active="",saved="",description="",error="";

        Screen(GuiScreen parent){this.parent=parent;}

        @Override public void initGui(){
            NetHandlerPlayClient connection=mc.getConnection();
            remote=connection!=null&&!connection.getNetworkManager().isLocalChannel();
            worldSelection=!remote&&mc.world!=null&&mc.getIntegratedServer()!=null?
                ODC.worldBalanceSelection(mc.getIntegratedServer()):null;
            addButton(new GuiButton(2,width-92,5,86,20,I18n.format("gui.odc.graphics.title")));
            save=addButton(new GuiButton(0,width/2-104,height-28,100,20,text("save")));
            addButton(new GuiButton(1,width/2+4,height-28,100,20,I18n.format("gui.cancel")));
            profiles.clear();
            error="";
            description="";
            selected=-1;
            list=null;
            if(!remote){
                Path root=ODC.balanceRoot();
                try{
                    active=worldSelection==null?BalanceProfiles.singleplayerDefault(root):BalanceCatalog.current().data.profileId;
                    saved=worldSelection==null?active:BalanceProfiles.selectedWorld(worldSelection,active);
                    profiles.addAll(BalanceProfiles.choices(root));
                    list=new ProfileList(mc);
                    select(profiles.indexOf(saved));
                }catch(IOException|IllegalArgumentException ex){
                    error=text("invalid",ex.getMessage());
                }
            }
            updateSave();
        }

        private void select(int index){
            selected=index;
            description="";
            error="";
            if(index>=0){
                String id=profiles.get(index);
                try{
                    description=BalanceProfiles.builtIn(id)?text(id+".description"):BalanceProfiles.description(ODC.balanceRoot(),id);
                }catch(IllegalArgumentException ex){error=text("invalid",ex.getMessage());}
            }else error=text("missing",saved);
            updateSave();
        }

        private void updateSave(){
            save.enabled=!remote&&selected>=0&&error.isEmpty()&&!profiles.get(selected).equals(saved);
        }

        @Override protected void actionPerformed(GuiButton button){
            if(button.id==2){mc.displayGuiScreen(new GraphicsScreen(this));return;}
            if(button.id==1){mc.displayGuiScreen(parent);return;}
            if(button!=save||!save.enabled)return;
            String id=profiles.get(selected);
            try{
                if(worldSelection==null)BalanceProfiles.selectSingleplayerDefault(ODC.balanceRoot(),id);
                else BalanceProfiles.selectWorld(ODC.balanceRoot(),worldSelection,id);
                mc.displayGuiScreen(parent);
            }catch(IOException|IllegalArgumentException ex){
                error=text("invalid",ex.getMessage());
                updateSave();
            }
        }

        @Override protected void keyTyped(char character,int key)throws IOException{
            if(key==Keyboard.KEY_ESCAPE){mc.displayGuiScreen(parent);return;}
            if(list!=null&&!profiles.isEmpty()&&(key==Keyboard.KEY_UP||key==Keyboard.KEY_DOWN)){
                int next=Math.max(0,Math.min(profiles.size()-1,selected+(key==Keyboard.KEY_UP?-1:1)));
                select(next);
                list.reveal(next);
                return;
            }
            if(key==Keyboard.KEY_RETURN&&save.enabled){actionPerformed(save);return;}
            super.keyTyped(character,key);
        }

        @Override public void handleMouseInput()throws IOException{
            super.handleMouseInput();
            if(list!=null)list.handleMouseInput();
        }

        @Override public void drawScreen(int mouseX,int mouseY,float partialTicks){
            drawDefaultBackground();
            if(list!=null)list.drawScreen(mouseX,mouseY,partialTicks);
            drawCenteredString(fontRenderer,text("title"),width/2,11,0xffffff);
            if(remote){
                boolean waiting=BalancePackets.ClientSession.waiting();
                drawCenteredString(fontRenderer,waiting?text("sync"):text("active",label(BalanceCatalog.current().data.profileId)),
                    width/2,29,0xffffff);
                drawCenteredString(fontRenderer,text("remote"),width/2,49,0xffd685);
            }else{
                drawCenteredString(fontRenderer,text(worldSelection==null?"default":"active",label(active)),width/2,29,0xffffff);
                if(worldSelection!=null&&!saved.equals(active))
                    drawCenteredString(fontRenderer,text("pending",label(saved)),width/2,42,0xffd685);
                String explanation=error.isEmpty()?description:error;
                int available=width-24;
                List<String> lines=fontRenderer.listFormattedStringToWidth(explanation,available);
                for(int i=0;i<Math.min(lines.size(),3);i++)
                    drawCenteredString(fontRenderer,lines.get(i),width/2,height-79+i*fontRenderer.FONT_HEIGHT,
                        error.isEmpty()?0xeeeeee:0xff9a91);
                drawCenteredString(fontRenderer,text(worldSelection==null?"new_worlds":"reload"),width/2,height-43,0xffd685);
            }
            super.drawScreen(mouseX,mouseY,partialTicks);
        }

        private final class ProfileList extends GuiSlot {
            private static final int ROW=20, TOP=56;

            ProfileList(Minecraft minecraft){super(minecraft,Screen.this.width,Screen.this.height,TOP,
                Math.max(TOP+ROW,Screen.this.height-85),ROW);}
            @Override protected int getSize(){return profiles.size();}
            @Override protected void elementClicked(int index,boolean doubleClick,int mouseX,int mouseY){select(index);}
            @Override protected boolean isSelected(int index){return selected==index;}
            @Override protected void drawBackground(){}
            @Override public int getListWidth(){return Math.min(290,Screen.this.width-38);}
            @Override protected void drawSlot(int index,int x,int y,int slotHeight,int mouseX,int mouseY,float partialTicks){
                drawCenteredString(fontRenderer,label(profiles.get(index)),Screen.this.width/2,y+4,0xffffff);
            }
            void reveal(int index){
                int offset=getAmountScrolled();
                int bottom=Math.max(TOP+ROW,Screen.this.height-85);
                int visible=bottom-TOP-8,start=index*ROW;
                if(start<offset)scrollBy(start-offset);
                else if(start+ROW>offset+visible)scrollBy(start+ROW-offset-visible);
            }
        }
    }
}
