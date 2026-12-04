package odc;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import java.util.Locale;

@Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
public final class Client {
    @SubscribeEvent public static void models(ModelRegistryEvent e){for(Block b:Hardware.BLOCKS)model(Item.getItemFromBlock(b));for(Item i:Hardware.ITEMS)model(i);ClientRegistry.bindTileEntitySpecialRenderer(Tiles.Rack.class,new RackRenderer());RenderDiagnostics.register();}
    @SubscribeEvent public static void bakeIndicators(net.minecraftforge.client.event.ModelBakeEvent e){EmissiveModels.bake(e);}
    @SubscribeEvent public static void balanceTooltip(net.minecraftforge.event.entity.player.ItemTooltipEvent e){
        ResourceLocation id=e.getItemStack().getItem().getRegistryName();
        if(!BalancePackets.ClientSession.waiting()||id==null||!ODC.ID.equals(id.getNamespace()))return;
        java.util.List<String> lines=e.getToolTip();
        if(lines.size()>1)lines.subList(1,lines.size()).clear();
        lines.add(net.minecraft.client.resources.I18n.format("gui.odc.balance.sync"));
    }
    @SubscribeEvent public static void stitch(net.minecraftforge.client.event.TextureStitchEvent.Pre e) {
        RackRenderer.clearSprites();
        ClientGraphics.get();ClientGraphics.registerAnimations(e.getMap());
        for (String name : RackRenderer.SPRITES) e.getMap().registerSprite(new ResourceLocation(ODC.ID, "blocks/" + name));
        for (ChassisSpec chassis : ChassisSpec.values()) {
            e.getMap().registerSprite(new ResourceLocation(ODC.ID, "blocks/" + chassis.frontPanel(false)));
            e.getMap().registerSprite(new ResourceLocation(ODC.ID, "blocks/" + chassis.frontPanel(true)));
        }
    }
    @SubscribeEvent public static void stitched(net.minecraftforge.client.event.TextureStitchEvent.Post e){RackRenderer.clearSprites();}
    /** An open door extends outside its block, so vanilla block ray tracing alone cannot select it. */
    @SubscribeEvent public static void glassDoorClick(net.minecraftforge.client.event.MouseEvent e){
        net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
        if(mc.currentScreen!=null||mc.player==null||mc.world==null||mc.playerController==null||mc.player.isSpectator()||!e.isButtonstate()||e.getButton()<0||e.getButton()-100!=mc.gameSettings.keyBindUseItem.getKeyCode()||mc.player.isSneaking())return;
        net.minecraft.util.math.Vec3d eye=mc.player.getPositionEyes(1),look=mc.player.getLook(1);
        double reach=Math.min(6,mc.playerController.getBlockReachDistance());
        net.minecraft.util.math.Vec3d end=new net.minecraft.util.math.Vec3d(eye.x+look.x*reach,eye.y+look.y*reach,eye.z+look.z*reach);
        net.minecraft.util.math.RayTraceResult obstruction=mc.world.rayTraceBlocks(eye,end,false,false,false);
        Tiles.Rack nearest=null;double best=Double.POSITIVE_INFINITY;
        // Only inspect racks in the small interaction volume, not the entire loaded world.
        net.minecraft.util.math.BlockPos start=new net.minecraft.util.math.BlockPos(eye),finish=new net.minecraft.util.math.BlockPos(end);
        for(int x=Math.min(start.getX(),finish.getX())-1;x<=Math.max(start.getX(),finish.getX())+1;x++)
        for(int y=Math.min(start.getY(),finish.getY())-2;y<=Math.max(start.getY(),finish.getY())+1;y++)
        for(int z=Math.min(start.getZ(),finish.getZ())-1;z<=Math.max(start.getZ(),finish.getZ())+1;z++){
            Tiles.Rack r=RackMultiblock.at(mc.world,new net.minecraft.util.math.BlockPos(x,y,z));
            if(r==null||r.role==-1||!r.glassRack()||(!r.doorOpen&&r.doorProgress(0)<=0))continue;
            double hit=RackInteraction.doorHit(r,eye,end,obstruction);
            if(hit>=0&&hit<best){nearest=r;best=hit;}
        }
        if(nearest!=null){e.setCanceled(true);RackInteraction.channel.sendToServer(new RackInteraction.DoorClick(nearest.getPos()));}
    }
    static void openStarterGuide(net.minecraft.entity.player.EntityPlayer player){
        ItemStack book=new ItemStack(net.minecraft.init.Items.WRITTEN_BOOK);
        net.minecraft.nbt.NBTTagCompound tag=new net.minecraft.nbt.NBTTagCompound();
        tag.setString("title",I18n.format("item.odc.starter_guide.name"));
        tag.setString("author","OpenDataCenter");
        net.minecraft.nbt.NBTTagList pages=new net.minecraft.nbt.NBTTagList();
        for(int i=1;i<=StarterGuideItem.PAGE_COUNT;i++){
            String page=I18n.format("gui.odc.starter_guide.page."+i).replace("\\n","\n");
            pages.appendTag(new net.minecraft.nbt.NBTTagString(net.minecraft.util.text.ITextComponent.Serializer.componentToJson(new net.minecraft.util.text.TextComponentString(page))));
        }
        tag.setTag("pages",pages);tag.setBoolean("resolved",true);book.setTagCompound(tag);
        Minecraft.getMinecraft().displayGuiScreen(new net.minecraft.client.gui.GuiScreenBook(player,book,false));
    }
    static GuiContainer poolConfigurator(PoolConfiguratorMenu menu){return new PoolConfiguratorScreen(menu);}
    static GuiContainer laptop(LaptopMenu menu){return new LaptopScreen(menu);}
    private static void model(Item i){ModelLoader.setCustomModelResourceLocation(i,0,new ModelResourceLocation(i.getRegistryName(),"inventory"));}
    static String amount(int milli){return String.format(Locale.ROOT,"%.3f",milli/1000.0);}
    static String tr(String key,Object... args){return I18n.format("gui.odc."+key,args);}
    public static final class Screen extends GuiContainer {
        final Menus.Menu menu;final int TEXT=0xffe2e5e5,MUTED=0xffa5adb0,GREEN=0xff8cdda4,AMBER=0xffe5bf76,RED=0xffeb9888;
        private static final ResourceLocation VANILLA_CHEST=new ResourceLocation("textures/gui/container/generic_54.png");
        private int actualWidth,actualHeight;
        Screen(Menus.Menu m){super(m);menu=m;xSize=Menus.W;ySize=m.type==Menus.WORKBENCH?AssemblyGuiLayout.HEIGHT:Menus.H;}
        @Override public void setWorldAndResolution(Minecraft mc,int w,int h){
            actualWidth=w;actualHeight=h;
            if(menu.type==Menus.WORKBENCH){AssemblyGuiLayout layout=new AssemblyGuiLayout(w,h);super.setWorldAndResolution(mc,layout.width,layout.height);}
            else super.setWorldAndResolution(mc,w,h);
        }
        @Override public void initGui(){super.initGui();int type=menu.type;
            if(type==Menus.RACK){for(int i=0;i<9;i++){int x=Menus.Menu.rackX(i),y=Menus.Menu.rackY(i);button(10+i,x+49,y-1,32,18,"On");button(30+i,x+83,y-1,43,18,"Link");}for(int i=0;i<8;i++)button(50+i,12+i*34,138,32,17,"P"+(i+1));}
            if(type==Menus.CONTROL){button(102,184,6,48,18,tr("refresh"));button(2,234,6,57,18,tr("market"));button(1,10,128,56,18,tr("start_all"));button(3,68,128,56,18,tr("stop_all"));button(100,192,128,23,18,"<");button(101,268,128,23,18,">");for(int i=0;i<5;i++){button(20+i,205,47+i*16,42,15,"Mine");button(30+i,249,47+i*16,41,15,"On");}}
            if(type==Menus.MARKET){button(2,234,6,57,18,tr("back"));for(int i=0;i<4;i++)button(10+i,10+i*68,99,64,18,tr("buy"));}
        }
        void button(int id,int x,int y,int w,int h,String label){buttonList.add(new GuiButton(id,guiLeft+x,guiTop+y,w,h,label));}
        @Override protected void actionPerformed(GuiButton b){if(b.enabled&&mc.playerController!=null)mc.playerController.sendEnchantPacket(menu.windowId,b.id);}
        @Override public void updateScreen(){super.updateScreen();int[] d=menu.data;for(GuiButton b:buttonList){int id=b.id;
            if(menu.type==Menus.RACK){if(id>=50){int i=id-50;b.visible=i<Hardware.ports(d[3]);b.enabled=b.visible;b.displayString=(d[5]==i?">":"")+(i+1)+":"+(d[40+i]>0?d[40+i]:"-");}else {int i=id>=30?id-30:id-10;ItemStack s=menu.getSlot(i).getStack();b.visible=i<d[0]&&Hardware.units(s)>0;b.enabled=b.visible;if(id>=30){b.displayString=d[20+i]>0?"P"+d[20+i]+" -":"+ P"+(d[5]+1);b.enabled=b.visible&&Hardware.nic(s)>0&&(d[20+i]>0||d[3]>0&&d[40+d[5]]==0);}else{b.displayString=(d[6]&(1<<i))!=0?tr("off_short"):tr("on_short");b.enabled=b.visible&&((d[6]&(1<<i))!=0||Hardware.state(s)==ServerSpec.READY);}}}
            if(menu.type==Menus.CONTROL){if(id>=20&&id<35){int i=id>=30?id-30:id-20,k=20+i*8;b.visible=d[k]==1;b.enabled=b.visible&&d[1]==1;b.displayString=id>=30?((d[k+5]&1)!=0?tr("off_short"):tr("on_short")):((d[k+5]&2)!=0?tr("stop_short"):tr("mine_short"));}else if(id==100)b.enabled=d[10]>0;else if(id==101)b.enabled=d[10]+1<d[11];else if(id==1||id==3)b.enabled=d[1]==1;}
            if(menu.type==Menus.MARKET&&id>=10&&id<=13){int price=d[3+id-10];b.enabled=d[1]==1&&price>0&&d[0]>=price;b.displayString=price>0?amount(price):"--";}}
        }
        void panel(int x,int y,int w,int h,int c){Gui.drawRect(guiLeft+x,guiTop+y,guiLeft+x+w,guiTop+y+h,c);}
        void slot(int x,int y){panel(x-1,y-1,18,18,0xff687174);panel(x,y,16,16,0xff171c1e);}
        /** Subtle bevels and recessed sockets distinguish the PCB from the case. */
        private void assemblySection(int x,int y,int w,int h,int edge,int fill,int highlight){
            panel(x,y,w,h,edge);panel(x+1,y+1,w-2,h-2,fill);
            panel(x+1,y+1,w-2,1,highlight);panel(x+1,y+2,1,h-3,highlight);
        }
        private void assemblySocket(int x,int y,boolean active,boolean covered){
            panel(x-1,y-1,18,18,active?0xff17292d:0xff46575a);
            panel(x,y,16,16,active?0xff172126:0xff405357);
            panel(x,y,16,1,active?0xff819b98:0xff617477);
            panel(x,y+1,1,15,active?0xff607a77:0xff536569);
            if(!active){
                if(covered){panel(x+3,y+3,10,1,0xff8d9d9c);panel(x+3,y+12,10,1,0xff8d9d9c);}
                else panel(x+5,y+7,6,2,0xff718383);
            }
        }
        void assemblyBackground(){
            panel(0,0,xSize,AssemblyGuiLayout.MACHINE_HEIGHT,0xff25343d);
            panel(2,2,xSize-4,AssemblyGuiLayout.MACHINE_HEIGHT-4,0xffaebcc0);
            assemblySection(4,4,xSize-8,18,0xff273c48,0xff344e5d,0xff6f8b98);

            assemblySection(AssemblyGuiLayout.BOARD_X,AssemblyGuiLayout.BOARD_Y,AssemblyGuiLayout.BOARD_W,AssemblyGuiLayout.BOARD_H,0xff203d35,0xff30584a,0xff517d69);
            // Etched PCB traces, deliberately outside the labels and socket hitboxes.
            for(int i=0;i<3;i++){
                panel(12+i*3,61+i*3,32-i*3,1,0xff426d59);
                panel(43-i,61+i*3,1,5,0xff426d59);
            }
            for(int x:new int[]{8,162})for(int y:new int[]{26,173}){
                panel(x,y,4,4,0xff1d372f);panel(x+1,y+1,2,2,0xffb4a477);
            }
            for(int y:new int[]{81,111,142})panel(9,y,155,1,0xff476d5b);
            for(int i=0;i<7;i++)panel(13+i*18,141,12,1,0xff9e986d);

            assemblySection(AssemblyGuiLayout.DRIVE_X,AssemblyGuiLayout.DRIVE_Y,AssemblyGuiLayout.DRIVE_W,AssemblyGuiLayout.DRIVE_H,0xff3e5059,0xff586b75,0xff84969e);
            for(int y:new int[]{51,101})panel(176,y,116,1,0xff85959c);
            for(int i=0;i<5;i++)panel(258+i*5,33,2,12,0xff3b5059);
            assemblySection(AssemblyGuiLayout.FAN_X,AssemblyGuiLayout.FAN_Y,AssemblyGuiLayout.FAN_W,AssemblyGuiLayout.FAN_H,0xff3e5059,0xff526770,0xff84969e);
            // Case ventilation grille, beside rather than behind the fan sockets.
            for(int i=0;i<5;i++)panel(263,146+i*6,25,2,0xff354a53);
            assemblySection(AssemblyGuiLayout.STATUS_X,AssemblyGuiLayout.STATUS_Y,AssemblyGuiLayout.STATUS_W,AssemblyGuiLayout.STATUS_H,0xff1d3039,0xff2d424d,0xff57717c);

            int[] spec=Hardware.spec(menu.getSlot(0).getStack());
            Part held=Hardware.part(mc.player.inventory.getItemStack().getItem());
            assemblySocket(AssemblyGuiLayout.CHASSIS_X,AssemblyGuiLayout.CHASSIS_Y,true,false);
            for(int i=0;i<ServerSpec.COUNT;i++){
                int x=Menus.Menu.partX(i),y=Menus.Menu.partY(i);
                boolean available=ServerSpec.slotAvailable(menu.chassisModel(),spec,i);
                boolean occupied=menu.getSlot(i+1).getHasStack();
                assemblySocket(x,y,available||occupied,ServerSpec.coveredPcie(spec,i));
                if(held!=null&&available&&!ServerSpec.accepts(menu.chassisModel(),spec,i,held))panel(x+1,y+1,14,14,0x667f3131);
            }
            // Preserve the exact vanilla player-inventory texture and coordinates.
            GlStateManager.color(1,1,1,1);
            mc.getTextureManager().bindTexture(VANILLA_CHEST);
            drawTexturedModalRect(guiLeft+AssemblyGuiLayout.INVENTORY_X,guiTop+AssemblyGuiLayout.INVENTORY_Y,0,126,AssemblyGuiLayout.INVENTORY_WIDTH,AssemblyGuiLayout.INVENTORY_HEIGHT);
        }
        @Override protected void drawGuiContainerBackgroundLayer(float f,int mx,int my){if(menu.type==Menus.WORKBENCH){assemblyBackground();return;}panel(0,0,xSize,ySize,0xff111719);panel(1,1,xSize-2,ySize-2,0xff717a7e);panel(3,3,xSize-6,ySize-6,0xff2c353a);panel(4,4,xSize-8,21,0xff1d282e);panel(5,27,xSize-10,129,0xff222c31);panel(5,158,xSize-10,78,0xff354047);
            for(net.minecraft.inventory.Slot s:menu.inventorySlots)if(s.isEnabled())slot(s.xPos,s.yPos);
            if(menu.type==Menus.RACK){for(int i=0;i<9;i++)if(i<menu.data[0]){int start=menu.data[10+i]-1;if(start>=0&&start!=i)panel(Menus.Menu.rackX(i),Menus.Menu.rackY(i),16,16,0xff526067);}}
            if(menu.type==Menus.CONTROL)for(int i=0;i<5;i++)panel(9,47+i*16,282,15,i%2==0?0xff303d44:0xff28353c);
        }
        void label(String s,int x,int y,int c){fontRenderer.drawString(s,x,y,c);}
        void clipped(String s,int x,int y,int width,int c){label(fontRenderer.trimStringToWidth(s,width),x,y,c);}
        @Override protected void drawGuiContainerForegroundLayer(int mx,int my){int[] d=menu.data;String name=menu.type==Menus.RACK?tr("rack")+" "+d[0]+"U":menu.type==Menus.WORKBENCH?tr("assembly"):menu.type==Menus.CONTROL?tr("control"):menu.type==Menus.MARKET?tr("market"):tr("station");label(name,10,11,TEXT);
            if(menu.type==Menus.RACK){label(d[2]+" / "+d[1]+" W | "+tr("switch")+": "+(d[4]==1?"ON":"OFF"),12,27,MUTED);for(int i=0;i<d[0]&&i<9;i++){int x=Menus.Menu.rackX(i),y=Menus.Menu.rackY(i),start=d[10+i]-1;ItemStack s=menu.getSlot(i).getStack();label((i+1)+"U",x+19,y+3,MUTED);if(Hardware.units(s)>0)label((d[7]&(1<<i))!=0?"●":"·",x+39,y+3,(d[8]&(1<<i))!=0?GREEN:MUTED);else if(Hardware.switchTier(s)>0)clipped("SW "+SwitchLimits.label(Hardware.switchTier(s)),x+43,y+3,76,d[4]==1?GREEN:MUTED);else if(start>=0)clipped("↑ "+(start+1)+"U",x+45,y+3,70,MUTED);}if(d[3]==0)label(tr("no_switch"),12,141,AMBER);else clipped(tr("port_hint"),156,122,133,MUTED);}
            else if(menu.type==Menus.WORKBENCH){
                label(mc.player.inventory.getDisplayName().getUnformattedText(),AssemblyGuiLayout.INVENTORY_X+8,AssemblyGuiLayout.INVENTORY_Y+3,0x404040);
                clipped(tr("chassis"),11,30,41,TEXT);
                clipped(tr("board"),53,30,45,TEXT);
                label("CPU 1 / 2",103,30,TEXT);
                clipped(tr("cpu_cooling"),51,67,50,TEXT);
                label("DIMM",12,84,TEXT);
                label("PCI Express",12,114,TEXT);
                clipped(tr("gpu_cooling"),12,145,150,TEXT);
                label("M.2",220,36,TEXT);
                label("SATA",180,53,TEXT);
                label("PSU",258,113,TEXT);
                clipped(tr("fans"),180,135,110,TEXT);

                ItemStack chassis=menu.getSlot(0).getStack();
                int[] spec=Hardware.spec(chassis);
                int state=Hardware.state(chassis);
                int statusY=AssemblyGuiLayout.STATUS_Y;
                clipped(menu.chassis()==0?tr("choose_chassis"):chassis.getDisplayName()+" | "+tr("boot."+state),11,statusY+4,278,state==0?GREEN:AMBER);
                clipped(ServerSpec.ramGB(spec)+" GB RAM   "+ServerSpec.occupiedPcie(spec)+"/"+ServerSpec.capacity(menu.chassisModel(),spec[0],ServerSpec.PCIE)+" PCIe   "+ServerSpec.drawWatts(spec)+"/"+ServerSpec.psu(spec)+" W",11,statusY+14,278,TEXT);
                ChassisSpec c=menu.chassisModel();
                if(c!=null)clipped("PSU: "+c.psuSlots()+" | FAN: "+c.fanSlots()+" | "+(c.liquid()?tr("liquid_yes"):tr("liquid_no")),11,statusY+24,278,MUTED);
                for(int i=0;i<ServerSpec.COUNT;i++)if(HardwareDamage.broken(menu.getSlot(i+1).getStack()))label("!",Menus.Menu.partX(i)+11,Menus.Menu.partY(i),0xffff4444);
            }
            else if(menu.type==Menus.CONTROL){clipped((d[1]==1?"ONLINE":"OFFLINE")+" | "+amount(d[0])+" NTC | "+d[8]+" H/s | "+d[2]+" W",12,27,276,d[1]==1?GREEN:RED);clipped("WAN "+d[5]+" | LAN "+d[6]+" | "+d[7]+" Mb/s | "+d[4]+" SRV",12,37,276,MUTED);for(int i=0;i<5;i++){int k=20+i*8;if(d[k]==0)continue;clipped(d[k+1]+","+d[k+2]+","+d[k+3]+" / U"+d[k+4],12,51+i*16,112,TEXT);clipped(tr("status."+d[k+6])+" "+d[k+7],125,51+i*16,77,MUTED);}label((d[10]+1)+"/"+Math.max(1,d[11]),219,133,TEXT);clipped(amount(d[9])+" NTC/s",130,133,61,GREEN);}
            else if(menu.type==Menus.MARKET){label(tr("wallet",amount(d[0])),12,35,GREEN);label(d[1]==1?tr("market_hint"):tr("offline"),12,49,MUTED);}
            else {label(d[0]==1?tr("online"):tr("offline"),12,35,d[0]==1?GREEN:RED);label(d[1]+" Mb/s WAN | "+d[3]+" W",12,51,TEXT);label("Grid: "+d[2]+" W",12,66,MUTED);}
        }
        @Override public void drawScreen(int x,int y,float f){
            if(menu.type!=Menus.WORKBENCH||actualWidth==width&&actualHeight==height){drawContents(x,y,f);return;}
            // GuiScreen.handleMouseInput uses the virtual width/height set above.
            // Use the same raw mouse conversion for hovering, held stacks and tooltips.
            int vx=Mouse.getX()*width/mc.displayWidth,vy=height-Mouse.getY()*height/mc.displayHeight-1;
            GlStateManager.pushMatrix();
            try{GlStateManager.scale(actualWidth/(double)width,actualHeight/(double)height,1);drawContents(vx,vy,f);}finally{GlStateManager.popMatrix();}
        }
        private void drawContents(int x,int y,float f){drawDefaultBackground();super.drawScreen(x,y,f);renderHoveredToolTip(x,y);if(menu.type==Menus.WORKBENCH&&mc.player.inventory.getItemStack().isEmpty())for(int i=0;i<ServerSpec.COUNT;i++){int xx=guiLeft+Menus.Menu.partX(i),yy=guiTop+Menus.Menu.partY(i);if(x>=xx&&x<xx+16&&y>=yy&&y<yy+16&&!menu.getSlot(i+1).getHasStack()&&!menu.fits(i)){int[] p=Hardware.spec(menu.getSlot(0).getStack());String key=ServerSpec.coveredPcie(p,i)?"slot_covered":ServerSpec.coolingTarget(i)>=0?"slot_cooling_unavailable":"slot_unavailable";drawHoveringText(java.util.Collections.singletonList(tr(key)),x,y);break;}}}
    }
}
