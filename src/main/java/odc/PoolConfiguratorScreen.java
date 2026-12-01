package odc;

import java.io.IOException;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

final class PoolConfiguratorScreen extends GuiContainer {
    private final PoolConfiguratorMenu menu;
    private GuiTextField field;
    private GuiButton save;
    private boolean submitted;
    PoolConfiguratorScreen(PoolConfiguratorMenu menu){super(menu);this.menu=menu;xSize=220;ySize=86;}
    private String tr(String key){return I18n.format("gui.odc.pool_tool."+key);}
    @Override public void initGui(){
        super.initGui();Keyboard.enableRepeatEvents(true);
        field=new GuiTextField(0,fontRenderer,guiLeft+10,guiTop+34,200,18);
        field.setMaxStringLength(32);field.setText(menu.pool());field.setFocused(true);
        save=new GuiButton(0,guiLeft+10,guiTop+60,200,18,tr("save"));buttonList.add(save);
    }
    @Override public void updateScreen(){super.updateScreen();field.updateCursorCounter();save.enabled=!submitted&&PoolResources.name(field.getText())!=null;}
    @Override protected void drawGuiContainerBackgroundLayer(float f,int x,int y){
        drawRect(guiLeft,guiTop,guiLeft+xSize,guiTop+ySize,0xff252b35);
        drawRect(guiLeft,guiTop,guiLeft+xSize,guiTop+3,0xffc8333d);
        fontRenderer.drawString(tr("title"),guiLeft+10,guiTop+10,0xffffffff);
        fontRenderer.drawString(tr("label"),guiLeft+10,guiTop+23,0xffc4cbd5);
    }
    @Override public void drawScreen(int x,int y,float f){drawDefaultBackground();super.drawScreen(x,y,f);field.drawTextBox();}
    @Override protected void mouseClicked(int x,int y,int button)throws IOException{field.mouseClicked(x,y,button);super.mouseClicked(x,y,button);}
    @Override protected void actionPerformed(GuiButton b){if(b.id==0)submit();}
    private void submit(){
        if(submitted||PoolResources.name(field.getText())==null)return;
        submitted=true;save.enabled=false;
        PoolConfiguratorMenu.channel.sendToServer(new PoolConfiguratorMenu.Save(menu.windowId,field.getText()));
    }
    @Override protected void keyTyped(char c,int key)throws IOException{
        if(key==Keyboard.KEY_RETURN||key==Keyboard.KEY_NUMPADENTER){submit();return;}
        if(key!=Keyboard.KEY_ESCAPE&&field.textboxKeyTyped(c,key))return;
        super.keyTyped(c,key);
    }
    @Override public void onGuiClosed(){Keyboard.enableRepeatEvents(false);super.onGuiClosed();}
    @Override public boolean doesGuiPauseGame(){return false;}
}
