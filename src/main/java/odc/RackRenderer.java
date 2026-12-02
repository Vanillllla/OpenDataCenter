package odc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/** Atlas-batched module mesh: one opaque draw, plus one glass draw if needed. */
final class RackRenderer extends TileEntitySpecialRenderer<Tiles.Rack> {
    static final String[] SPRITES={"switch_panel_1","switch_panel_2","switch_panel_2port","led_on","led_off","led_activity","rack_window","rack_frame","module_side","patch_cable_mesh","patch_cable_mesh_t1","patch_cable_mesh_t3","patch_plug_mesh","pdu_rail","pdu_socket","power_plug","power_lead","psu_rear","psu_blank","server_rear","switch_rear","power_lamp_off","power_lamp_green","power_lamp_red","coolant_supply","coolant_return"};
    private BufferBuilder buffer;
    private TextureMap atlas;
    private static final java.util.Map<String,TextureAtlasSprite> SPRITE_CACHE=new java.util.HashMap<>();
    static void clearSprites(){SPRITE_CACHE.clear();}
    private TextureAtlasSprite sprite(String name){TextureAtlasSprite s=SPRITE_CACHE.get(name);if(s==null){s=atlas.getAtlasSprite(ODC.ID+":blocks/"+name);SPRITE_CACHE.put(name,s);}return s;}
    private static boolean show(RenderStats.Layer layer){return RenderStats.visible(layer);}
    private int lightLow,lightHigh;
    private void begin(){buffer=Tessellator.getInstance().getBuffer();buffer.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);}
    private void end(){if(RenderStats.active){RenderStats.add(RenderStats.Metric.DRAWS,1);RenderStats.add(RenderStats.Metric.VERTICES,buffer.getVertexCount());}Tessellator.getInstance().draw();}
    private void vertex(double x,double y,double z,float u,float v,int shade,boolean glow){
        int light=y>=1?lightHigh:lightLow;
        int sky=glow?IndicatorVisual.FULL_LIGHT:(light>>>16)&65535;
        int block=glow?IndicatorVisual.FULL_LIGHT:light&65535;
        buffer.pos(x,y,z).tex(u,v).lightmap(sky,block).color(shade,shade,shade,255).endVertex();
    }
    private void quad(String tex,int shade,double[] a,double[] b,double[] c,double[] d){
        quad(tex,shade,a[0],a[1],a[2],b[0],b[1],b[2],c[0],c[1],c[2],d[0],d[1],d[2]);
    }
    private void quad(String tex,int shade,double ax,double ay,double az,double bx,double by,double bz,double cx,double cy,double cz,double dx,double dy,double dz){
        TextureAtlasSprite s=sprite(tex);
        boolean glow=IndicatorVisual.lit(tex);
        vertex(ax,ay,az,s.getMinU(),s.getMaxV(),shade,glow);vertex(bx,by,bz,s.getMaxU(),s.getMaxV(),shade,glow);
        vertex(cx,cy,cz,s.getMaxU(),s.getMinV(),shade,glow);vertex(dx,dy,dz,s.getMinU(),s.getMinV(),shade,glow);
    }
    private void front(String tex,double l,double b,double r,double t,double z){quad(tex,255,l,b,z,r,b,z,r,t,z,l,t,z);}
    /** Raised lens and dark bezel, independent of the power/animation state. */
    private void lamp(String tex,double l,double b,double r,double t,double panel){
        double z=panel-.009;
        body(l,b,r,t,z,panel);
        front(tex,l,b,r,t,z-.0005);
    }
    private void frontSlice(String tex,double l,double b,double r,double t,double z,double u0,double u1){
        TextureAtlasSprite sprite=sprite(tex);
        float min=sprite.getMinU(),range=sprite.getMaxU()-min;
        float a=min+(float)u0*range,c=min+(float)u1*range;
        vertex(l,b,z,a,sprite.getMaxV(),255,false);vertex(r,b,z,c,sprite.getMaxV(),255,false);
        vertex(r,t,z,c,sprite.getMinV(),255,false);vertex(l,t,z,a,sprite.getMinV(),255,false);
    }
    /** A shallow faceplate with raised mounting ears. Each section samples
     * its own portion of the original art, not a duplicate stretched image. */
    private void serverPanel(String tex,double b,double t){
        double l=RackLayout.Front.LEFT,r=RackLayout.Front.RIGHT,w=RackLayout.Front.EAR_WIDTH;
        double z=RackLayout.Front.PANEL,ear=RackLayout.Front.EAR,back=RackLayout.Front.BODY;
        double u=w/(r-l);
        frontSlice(tex,l,b,l+w,t,ear,0,u);
        frontSlice(tex,l+w,b,r-w,t,z,u,1-u);
        frontSlice(tex,r-w,b,r,t,ear,1-u,1);
        // Outer rim, top and underside of the raised sections.
        body(l,b,l+w,t,ear,z);
        body(r-w,b,r,t,ear,z);
        body(l,b,r,t,z,back);
    }
    private void body(double l,double b,double r,double t,double z,double back){
        quad("module_side",170,l,b,z,l,b,back,l,t,back,l,t,z);
        quad("module_side",195,r,b,back,r,b,z,r,t,z,r,t,back);
        quad("module_side",220,l,t,z,r,t,z,r,t,back,l,t,back);
        quad("module_side",150,l,b,back,r,b,back,r,b,z,l,b,z);
    }
    private void solidBox(double l,double b,double z,double r,double t,double back){
        String tex="rack_frame";
        quad(tex,225,l,b,z,r,b,z,r,t,z,l,t,z);
        quad(tex,175,r,b,back,l,b,back,l,t,back,r,t,back);
        quad(tex,185,l,b,back,l,b,z,l,t,z,l,t,back);
        quad(tex,205,r,b,z,r,b,back,r,t,back,r,t,z);
        quad(tex,235,l,t,z,r,t,z,r,t,back,l,t,back);
        quad(tex,155,l,b,back,r,b,back,r,b,z,l,b,z);
    }
    private void rear(String tex,double l,double b,double r,double t,double z){quad(tex,230,r,b,z,l,b,z,l,t,z,r,t,z);}
    private void powerFaces(RackPowerMesh.Face[] faces){
        for(RackPowerMesh.Face face:faces){double[][] q=face.vertices;quad(RackPowerMesh.TEXTURES[face.material],face.shade,q[0],q[1],q[2],q[3]);}
    }
    private void coolingFaces(RackPowerMesh.Face[] faces){for(RackPowerMesh.Face face:faces){double[][] q=face.vertices;quad(face.material==0?"coolant_supply":"coolant_return",face.shade,q[0],q[1],q[2],q[3]);}}
    private void renderDoor(Tiles.Rack rack,double height,float partial){
        double l=RackLayout.Door.LEFT,r=RackLayout.Door.RIGHT,b=RackLayout.Door.BOTTOM,t=height-b,z=RackLayout.Door.Z,th=RackLayout.Door.THICK/2,edge=.026;
        GlStateManager.pushMatrix();
        try{
            GlStateManager.translate(l,0,z);GlStateManager.rotate((float)RackLayout.Door.angle(show(RenderStats.Layer.DOOR_ANIMATION)?rack.doorProgress(partial):rack.doorOpen?1:0),0,1,0);GlStateManager.translate(-l,0,-z);
            begin();
            solidBox(l,b,z-th,l+edge,t,z+th);solidBox(r-edge,b,z-th,r,t,z+th);
            solidBox(l+edge,b,z-th,r-edge,b+edge,z+th);solidBox(l+edge,t-edge,z-th,r-edge,t,z+th);
            // A single raised handle travels with the door, at a convenient height in both rack sizes.
            double hy=height==2?.88:.40,hx=r-.075;
            solidBox(hx,hy,z-.047,hx+.027,hy+.035,z-th);
            solidBox(hx,hy+.145,z-.047,hx+.027,hy+.18,z-th);
            solidBox(hx,hy,z-.060,hx+.027,hy+.18,z-.043);
            end();
            GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.depthMask(false);GlStateManager.disableAlpha();
            try{begin();front("rack_window",l+edge,b+edge,r-edge,t-edge,z);end();}
            finally{GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.disableBlend();}
        }finally{GlStateManager.popMatrix();}
    }
    @Override public void render(Tiles.Rack rack,double x,double y,double z,float partial,int destroyStage,float alpha){
        if(!show(RenderStats.Layer.RACK)||rack.role==-1||rack.getWorld()==null)return;
        net.minecraft.block.state.IBlockState state=rack.getWorld().getBlockState(rack.getPos());
        if(!(state.getBlock() instanceof Blocks.Rack))return;
        long rackStart=RenderStats.begin(),hardwareTime=0;
        RenderStats.add(RenderStats.Metric.RACKS,1);
        final int capacity=rack.capacity();
        net.minecraft.util.EnumFacing facing=state.getValue(Blocks.FACING);
        net.minecraft.util.math.BlockPos frontPos=rack.getPos().offset(facing);
        lightLow=rack.getWorld().getCombinedLight(frontPos,0);
        lightHigh=rack.role==1?rack.getWorld().getCombinedLight(frontPos.up(),0):lightLow;
        GlStateManager.pushMatrix();GlStateManager.translate(x+.5,y,z+.5);GlStateManager.rotate(180-facing.getHorizontalIndex()*90,0,1,0);GlStateManager.translate(-.5,0,-.5);
        GlStateManager.disableLighting();GlStateManager.disableCull();GlStateManager.enableAlpha();GlStateManager.color(1,1,1,1);
        atlas=Minecraft.getMinecraft().getTextureMapBlocks();bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        try{
            double height=rack.role==1?2:1;
            long geometryStart=RenderStats.begin();
            begin();
            if(show(RenderStats.Layer.PDU))powerFaces(RackPowerMesh.rail(capacity));
            // Temporary rear 0U rail; final paired hoses/materials in 0.6.3.8.
            if(rack.manifold&&show(RenderStats.Layer.MANIFOLD))coolingFaces(RackCoolingMesh.rail(capacity));
            String lamp=rack.powerLamp==GridProtection.LAMP_RED?"power_lamp_red":rack.powerLamp==GridProtection.LAMP_GREEN?"power_lamp_green":"power_lamp_off";
            if(show(RenderStats.Layer.LEDS)){body(.845,height-.123,.875,height-.093,.986,.994);rear(lamp,.845,height-.123,.875,height-.093,.9945);}
            for(int i=0;i<capacity;i++){
                ItemStack item=rack.slots.get(i);int st=Hardware.switchTier(item),units=st>0?1:Hardware.units(item);if(units==0)continue;
                double bottom=RackLayout.Front.bottom(capacity,i),top=RackLayout.Front.top(capacity,i,units),h=top-bottom;
                boolean module=show(st>0?RenderStats.Layer.SWITCHES:RenderStats.Layer.SERVERS);
                if(module)body(RackLayout.Front.LEFT,bottom,RackLayout.Front.RIGHT,top,RackLayout.Front.BODY,.90);
                if(st>0){
                    if(module){rear("switch_rear",.125,bottom,.875,top,RackPowerMesh.BACK);front(SwitchLimits.panel(st),.125,bottom,.875,top,.15);}
                    if(show(RenderStats.Layer.POWER))powerFaces(RackPowerMesh.lane(capacity,i,true));
                    int n=Hardware.ports(st);
                    for(int p=0;p<n;p++){
                        double cx=PatchCordMesh.portX(p,n);int bay=rack.ports[p]-1;
                        boolean connected=bay>=0&&bay<capacity&&rack.isServer(bay);
                        boolean lit=connected&&rack.switchOnline&&(rack.poweredMask&(1<<bay))!=0;
                        if(show(RenderStats.Layer.LEDS))lamp(lit?"led_on":"led_off",cx-.012,top-h*.20,cx+.012,top-h*.10,.15);
                        if(connected&&show(RenderStats.Layer.LAN)){
                            int cableTier=rack.cableTier(p);
                            String cableTexture=cableTier==1?"patch_cable_mesh_t1":cableTier==3?"patch_cable_mesh_t3":"patch_cable_mesh";
                            for(PatchCordMesh.Face face:PatchCordMesh.get(capacity,i,n,p,bay>i)){
                                double[][] q=face.vertices;
                                quad(face.material==PatchCordMesh.CABLE?cableTexture:"patch_plug_mesh",face.shade,q[0],q[1],q[2],q[3]);
                            }
                        }
                    }
                }else{
                    long prep=RenderStats.begin();
                    net.minecraft.util.NonNullList<ItemStack> parts=Hardware.parts(item);
                    int[] spec=Hardware.tiers(parts);ChassisSpec chassis=Hardware.chassis(item);
                    int serverState=HardwareDamage.mask(parts)!=0?ServerSpec.BROKEN:ServerSpec.state(chassis,spec);
                    int psu=RackPowerMesh.psuMask(chassis,spec);
                    boolean liquid=rack.manifold&&show(RenderStats.Layer.HOSES)&&RackCoolingMesh.connected(chassis,spec);
                    boolean error=HardwareDamage.fault(item)!=0||serverState==ServerSpec.BROKEN;
                    hardwareTime+=RenderStats.elapsed(prep);
                    if(module){RenderStats.add(RenderStats.Metric.SERVERS,1);rear("server_rear",.125,bottom,.875,top,RackPowerMesh.BACK);
                        serverPanel(chassis.frontPanel(serverState==ServerSpec.READY),bottom,top);}
                    if(liquid)coolingFaces(RackCoolingMesh.hoses(capacity,i,units));
                    if(show(RenderStats.Layer.POWER))for(int slot=0;slot<chassis.psuSlots()&&i+slot<capacity;slot++)powerFaces(RackPowerMesh.lane(capacity,i+slot,(psu&(1<<slot))!=0));
                    boolean on=(rack.poweredMask&(1<<i))!=0,run=(rack.runningMask&(1<<i))!=0;
                    if(show(RenderStats.Layer.LEDS)){
                        lamp(error?"power_lamp_red":on?"led_on":"led_off",.794,top-h*.27,.827,top-h*.10,RackLayout.Front.PANEL);
                        lamp(run?"led_activity":"led_off",.750,top-h*.27,.786,top-h*.10,RackLayout.Front.PANEL);
                    }
                }
            }
            end();
            if(geometryStart!=0){RenderStats.add(RenderStats.Metric.HARDWARE_NS,hardwareTime);RenderStats.add(RenderStats.Metric.GEOMETRY_NS,Math.max(0,RenderStats.elapsed(geometryStart)-hardwareTime));}
            if(rack.glassRack()&&show(RenderStats.Layer.DOOR)){long door=RenderStats.begin();renderDoor(rack,height,partial);RenderStats.end(RenderStats.Metric.DOOR_NS,door);}
        }finally{GlStateManager.color(1,1,1,1);GlStateManager.enableCull();GlStateManager.enableLighting();GlStateManager.popMatrix();RenderStats.end(RenderStats.Metric.RACK_NS,rackStart);}
    }
}
