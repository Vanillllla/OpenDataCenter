package odc;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;

final class ParcelLockerScreen extends GuiContainer {
    private static final ResourceLocation CHEST=new ResourceLocation("textures/gui/container/generic_54.png");
    ParcelLockerScreen(ParcelLockerMenu menu){super(menu);ySize=222;}
    @Override public void drawScreen(int x,int y,float partial){
        drawDefaultBackground();
        super.drawScreen(x,y,partial);
        renderHoveredToolTip(x,y);
    }
    @Override protected void drawGuiContainerForegroundLayer(int x,int y){
        fontRenderer.drawString(I18n.format("tile.odc.parcel_locker.name"),8,6,0x404040);
        fontRenderer.drawString(I18n.format("container.inventory"),8,128,0x404040);
    }
    @Override protected void drawGuiContainerBackgroundLayer(float partial,int x,int y){
        GlStateManager.color(1,1,1,1);
        mc.getTextureManager().bindTexture(CHEST);
        drawTexturedModalRect(guiLeft,guiTop,0,0,xSize,125);
        drawTexturedModalRect(guiLeft,guiTop+125,0,126,xSize,96);
    }
}
