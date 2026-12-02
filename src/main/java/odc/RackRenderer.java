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
    private GraphicsOptions graphics;
    private int lod;
    private static final java.util.WeakHashMap<Tiles.Rack,Integer> LEVELS=new java.util.WeakHashMap<>();
    private TextureMap atlas;
    private static final java.util.Map<String,TextureAtlasSprite> SPRITE_CACHE=new java.util.HashMap<>();
    private static final java.util.WeakHashMap<Tiles.Rack,RackVisualSnapshot.Entry> SNAPSHOTS=new java.util.WeakHashMap<>();
    private static final RackMeshCache<Object> MESHES=new RackMeshCache<>(512,32L*1024*1024);
    static void clearWorld(){SNAPSHOTS.clear();LEVELS.clear();MESHES.clear();RenderStats.cacheSize(0,0);}
    static void clearSprites(){SPRITE_CACHE.clear();clearWorld();}
    private static final int STATIC_MASK=(1<<RenderStats.Layer.SERVERS.ordinal())|(1<<RenderStats.Layer.SWITCHES.ordinal())|(1<<RenderStats.Layer.LAN.ordinal())|(1<<RenderStats.Layer.POWER.ordinal())|(1<<RenderStats.Layer.PDU.ordinal())|(1<<RenderStats.Layer.HOSES.ordinal())|(1<<RenderStats.Layer.MANIFOLD.ordinal());
    private static final class Key {
        final RackVisualSnapshot.Geometry geometry;final int mask,kind,lights,errors,power,run,lod;final boolean online;final int hash;
        Key(RackVisualSnapshot.Geometry g,int mask,int kind,int lights,int errors,int power,int run,boolean online,int lod){
            geometry=g;this.mask=mask;this.kind=kind;this.lights=lights;this.errors=errors;this.power=power;this.run=run;this.online=online;this.lod=lod;
            int h=g.hashCode();h=31*h+mask;h=31*h+kind;h=31*h+lights;h=31*h+errors;h=31*h+power;h=31*h+run;hash=31*(31*h+(online?1:0))+lod;
        }
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object o){if(!(o instanceof Key))return false;Key k=(Key)o;return hash==k.hash&&mask==k.mask&&lod==k.lod&&kind==k.kind&&lights==k.lights&&errors==k.errors&&power==k.power&&run==k.run&&online==k.online&&geometry.equals(k.geometry);}
    }
    private final BufferBuilder scratch=new BufferBuilder(65536);
    private RackMeshCache.Mesh finishMesh(){
        int stride=DefaultVertexFormats.POSITION_TEX_LMAP_COLOR.getIntegerSize();
        int offset=DefaultVertexFormats.POSITION_TEX_LMAP_COLOR.getUvOffsetById(1)/4;
        // The builder performs the actual MC 1.12 vertex packing; preserve its native byte order.
        int[] data=buffer.getVertexState().getRawBuffer();
        buffer.finishDrawing();buffer.reset();
        return new RackMeshCache.Mesh(data,stride,offset,RackMeshCache.Mesh.packedLight(0x00010001),RackMeshCache.Mesh.packedLight(0x00f000f0));
    }
    private void startMesh(){buffer=scratch;buffer.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);}
    private RackMeshCache.Mesh mesh(Object key,RackVisualSnapshot.Geometry g,Key state,int doorHeight,boolean glass){
        RackMeshCache.Mesh result=MESHES.get(key);RenderStats.lodCache(lod,result!=null);if(result!=null)return result;
        long start=RenderStats.begin();int lo=lightLow,hi=lightHigh;
        lightLow=0;lightHigh=0x00010001;
        try{
            startMesh();
            if(g==null){doorGeometry(doorHeight,glass);RenderStats.add(RenderStats.Metric.DOOR_MESH_BUILDS,1);}
            else if(state.kind==0){staticGeometry(g);RenderStats.add(RenderStats.Metric.STATIC_MESH_BUILDS,1);}
            else {indicatorGeometry(g,state);RenderStats.add(RenderStats.Metric.INDICATOR_MESH_BUILDS,1);}
            result=finishMesh();MESHES.put(key,result);RenderStats.cacheSize(MESHES.size(),MESHES.bytes());return result;
        }finally{lightLow=lo;lightHigh=hi;RenderStats.end(RenderStats.Metric.MESH_BUILD_NS,start);}
    }
    private void append(RackMeshCache.Mesh mesh){if(mesh.vertices()>0)buffer.addVertexData(mesh.lit(lightLow,lightHigh));}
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
        boolean glow=graphics.on(GraphicsOptions.Option.GLOW)&&IndicatorVisual.lit(tex);
        vertex(ax,ay,az,s.getMinU(),s.getMaxV(),shade,glow);vertex(bx,by,bz,s.getMaxU(),s.getMaxV(),shade,glow);
        vertex(cx,cy,cz,s.getMaxU(),s.getMinV(),shade,glow);vertex(dx,dy,dz,s.getMinU(),s.getMinV(),shade,glow);
    }
    private void front(String tex,double l,double b,double r,double t,double z){quad(tex,255,l,b,z,r,b,z,r,t,z,l,t,z);}
    /** Raised lens and dark bezel, independent of the power/animation state. */
    private void lamp(String tex,double l,double b,double r,double t,double panel){
        double z=panel-.009;
        if(lod==0&&graphics.on(GraphicsOptions.Option.VOLUME_LEDS))body(l,b,r,t,z,panel);else{z=panel-.001;RenderStats.add(RenderStats.Metric.SIMPLIFIED_QUADS,4);}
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
        if(lod>=2){front(tex,l,b,r,t,z);RenderStats.add(RenderStats.Metric.SIMPLIFIED_QUADS,14);return;}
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
    private void doorGeometry(int height,boolean glass){
        double l=RackLayout.Door.LEFT,r=RackLayout.Door.RIGHT,b=RackLayout.Door.BOTTOM,t=height-b,z=RackLayout.Door.Z,th=RackLayout.Door.THICK/2,edge=.026;
        if(glass){front("rack_window",l+edge,b+edge,r-edge,t-edge,z);return;}
        solidBox(l,b,z-th,l+edge,t,z+th);solidBox(r-edge,b,z-th,r,t,z+th);
        solidBox(l+edge,b,z-th,r-edge,b+edge,z+th);solidBox(l+edge,t-edge,z-th,r-edge,t,z+th);
        double hy=height==2?.88:.40,hx=r-.075;
        if(lod>=3){front("rack_frame",hx,hy,hx+.027,hy+.18,z-th-.001);RenderStats.add(RenderStats.Metric.SIMPLIFIED_QUADS,17);return;}
        solidBox(hx,hy,z-.047,hx+.027,hy+.035,z-th);
        solidBox(hx,hy+.145,z-.047,hx+.027,hy+.18,z-th);
        solidBox(hx,hy,z-.060,hx+.027,hy+.18,z-.043);
    }
    private void renderDoor(Tiles.Rack rack,int height,float partial){
        RackMeshCache.Mesh frame=mesh(Integer.valueOf(100+height*10+lod),null,null,height,false);
        RackMeshCache.Mesh glass=mesh(Integer.valueOf(200+height*10+lod),null,null,height,true);
        double l=RackLayout.Door.LEFT,z=RackLayout.Door.Z;
        GlStateManager.pushMatrix();
        try{
            GlStateManager.translate(l,0,z);GlStateManager.rotate((float)RackLayout.Door.angle(show(RenderStats.Layer.DOOR_ANIMATION)&&graphics.on(GraphicsOptions.Option.DOOR_ANIMATION)?rack.doorProgress(partial):rack.doorOpen?1:0),0,1,0);GlStateManager.translate(-l,0,-z);
            begin();append(frame);end();
            GlStateManager.enableBlend();GlStateManager.tryBlendFuncSeparate(770,771,1,0);GlStateManager.depthMask(false);GlStateManager.disableAlpha();
            try{begin();append(glass);end();}
            finally{GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.disableBlend();}
        }finally{GlStateManager.popMatrix();}
    }
    private void savedQuads(int count){if(count>0)RenderStats.add(RenderStats.Metric.SIMPLIFIED_QUADS,count);}
    private void powerLane(int cap,int bay,boolean plugged){
        RackPowerMesh.Face[] faces=RackPowerMesh.lane(cap,bay,plugged);
        int quality=graphics.quality(GraphicsOptions.Option.POWER,lod),connector=graphics.quality(GraphicsOptions.Option.CONNECTORS,lod);
        if(quality==0&&connector==0){powerFaces(faces);return;}
        double y=RackPowerMesh.center(cap,bay);
        int emitted=0;
        for(RackPowerMesh.Face face:faces){
            if(face.material==RackPowerMesh.PLUG&&connector>0||face.material==RackPowerMesh.CABLE&&quality>0)continue;
            double[][] q=face.vertices;quad(RackPowerMesh.TEXTURES[face.material],face.shade,q[0],q[1],q[2],q[3]);emitted++;
        }
        if(plugged&&quality>0&&lod<3){
            rear("power_lead",.627,y-.008,.805,y+.008,.967);emitted++;
            if(quality==1){quad("power_lead",195,.627,y-.008,.924,.627,y-.008,.967,.627,y+.008,.967,.627,y+.008,.924);emitted++;}
        }
        if(plugged&&connector>0&&lod<4){
            rear("power_plug",.609,y-.018,.646,y+.018,.925);emitted++;
            if(connector==1){rear("power_plug",.779,y-.017,.805,y+.017,.968);emitted++;}
        }
        savedQuads(faces.length-emitted);
    }
    private void patch(int cap,int bay,int ports,int p,boolean up,String tex,double bottom,double top){
        int quality=graphics.quality(GraphicsOptions.Option.LAN,lod),connector=graphics.quality(GraphicsOptions.Option.CONNECTORS,lod);
        PatchCordMesh.Face[] faces=PatchCordMesh.get(cap,bay,ports,p,up);
        if(quality==0&&connector==0){for(PatchCordMesh.Face face:faces){double[][] q=face.vertices;quad(face.material==PatchCordMesh.CABLE?tex:"patch_plug_mesh",face.shade,q[0],q[1],q[2],q[3]);}return;}
        double cx=PatchCordMesh.portX(p,ports),y=(bottom+top)*.5,edge=up?top:bottom;
        int emitted=0;
        for(PatchCordMesh.Face face:faces){
            if(face.material==PatchCordMesh.PLUG&&connector>0||face.material==PatchCordMesh.CABLE&&quality>0)continue;
            double[][] q=face.vertices;quad(face.material==PatchCordMesh.CABLE?tex:"patch_plug_mesh",face.shade,q[0],q[1],q[2],q[3]);emitted++;
        }
        if(connector>0&&lod<4){
            front("patch_plug_mesh",cx-.022,y-.018,cx+.022,y+.018,.114);emitted++;
            if(connector==1){quad("patch_plug_mesh",180,cx-.022,y-.018,.15,cx-.022,y-.018,.114,cx-.022,y+.018,.114,cx-.022,y+.018,.15);emitted++;}
        }
        if(quality>0&&lod<3){
            front(tex,cx-.009,Math.min(y,edge),cx+.009,Math.max(y,edge),.075);emitted++;
            if(quality==1){
                quad(tex,190,cx-.009,edge,.075,cx+.009,edge,.075,cx+.009,edge,.225,cx-.009,edge,.225);emitted++;
                quad(tex,190,cx-.009,y,.115,cx+.009,y,.115,cx+.009,y,.075,cx-.009,y,.075);emitted++;
            }
        }
        savedQuads(faces.length-emitted);
        if(emitted==0)RenderStats.add(RenderStats.Metric.OMITTED_DETAILS,1);
    }
    private void hoses(int cap,int bay,int units){
        RackPowerMesh.Face[] faces=RackCoolingMesh.hoses(cap,bay,units);
        int quality=graphics.quality(GraphicsOptions.Option.HOSES,lod);
        if(quality==0){coolingFaces(faces);return;}
        double mid=RackPowerMesh.center(cap,bay)+(units-1)*RackPowerMesh.pitch(cap)/2;
        int emitted=0;
        if(lod<3){
            rear("coolant_supply",.136,mid-.033,.335,mid-.021,.9375);rear("coolant_return",.136,mid+.021,.335,mid+.033,.9715);emitted=2;
            if(quality==1){
                quad("coolant_supply",190,.335,mid-.033,.913,.335,mid-.033,.9375,.335,mid-.021,.9375,.335,mid-.021,.913);
                quad("coolant_return",190,.335,mid+.021,.913,.335,mid+.021,.9715,.335,mid+.033,.9715,.335,mid+.033,.913);emitted+=2;
            }
        }else RenderStats.add(RenderStats.Metric.OMITTED_DETAILS,2);
        savedQuads(faces.length-emitted);
    }
    private void staticGeometry(RackVisualSnapshot.Geometry g){
        int capacity=g.capacity;
        if(show(RenderStats.Layer.PDU)){
            if(graphics.quality(GraphicsOptions.Option.POWER,lod)==0)powerFaces(RackPowerMesh.rail(capacity));
            else {rear("pdu_rail",RackPowerMesh.PDU_LEFT,.065,RackPowerMesh.PDU_RIGHT,g.height-.065,RackPowerMesh.PDU_BACK);savedQuads(RackPowerMesh.rail(capacity).length-1);}
        }
        if(g.manifold&&show(RenderStats.Layer.MANIFOLD)){
            if(graphics.quality(GraphicsOptions.Option.HOSES,lod)==0)coolingFaces(RackCoolingMesh.rail(capacity));
            else {rear("coolant_supply",.105,.065,.136,g.height-.065,.95);rear("coolant_return",.105,.065,.136,g.height-.065,.984);savedQuads(10);}
        }
        for(int i=0;i<capacity;i++){
            RackVisualSnapshot.Module m=g.module(i);if(m==null)continue;
            double bottom=RackLayout.Front.bottom(capacity,i),top=RackLayout.Front.top(capacity,i,m.units);
            boolean module=show(m.tier>0?RenderStats.Layer.SWITCHES:RenderStats.Layer.SERVERS);
            if(module)body(RackLayout.Front.LEFT,bottom,RackLayout.Front.RIGHT,top,RackLayout.Front.BODY,.90);
            if(m.tier>0){
                if(module){rear("switch_rear",.125,bottom,.875,top,RackPowerMesh.BACK);front(m.panel,.125,bottom,.875,top,.15);}
                if(show(RenderStats.Layer.POWER))powerLane(capacity,i,true);
                if(show(RenderStats.Layer.LAN))for(int p=0;p<m.ports;p++)if(g.connected(p)){
                    int tier=g.tier(p);
                    String tex=tier==1?"patch_cable_mesh_t1":tier==3?"patch_cable_mesh_t3":"patch_cable_mesh";
                    patch(capacity,i,m.ports,p,g.bay(p)>i,tex,bottom,top);
                }
            }else{
                if(module){rear("server_rear",.125,bottom,.875,top,RackPowerMesh.BACK);serverPanel(m.panel,bottom,top);}
                if(g.manifold&&m.liquid&&show(RenderStats.Layer.HOSES))hoses(capacity,i,m.units);
                if(show(RenderStats.Layer.POWER))for(int slot=0;slot<m.psuSlots&&i+slot<capacity;slot++)powerLane(capacity,i+slot,(m.psuMask&(1<<slot))!=0);
            }
        }
    }
    private void indicatorGeometry(RackVisualSnapshot.Geometry g,Key state){
        int height=g.height,capacity=g.capacity;
        String lamp=state.lights==GridProtection.LAMP_RED?"power_lamp_red":state.lights==GridProtection.LAMP_GREEN?"power_lamp_green":"power_lamp_off";
        if(lod==0&&graphics.on(GraphicsOptions.Option.VOLUME_LEDS))body(.845,height-.123,.875,height-.093,.986,.994);else savedQuads(4);rear(lamp,.845,height-.123,.875,height-.093,.9945);
        for(int i=0;i<capacity;i++){
            RackVisualSnapshot.Module m=g.module(i);if(m==null)continue;
            double bottom=RackLayout.Front.bottom(capacity,i),top=RackLayout.Front.top(capacity,i,m.units),h=top-bottom;
            if(m.tier>0){
                for(int p=0;p<m.ports;p++){
                    double cx=PatchCordMesh.portX(p,m.ports);boolean lit=g.connected(p)&&state.online&&(state.power&(1<<g.bay(p)))!=0;
                    lamp(lit?"led_on":"led_off",cx-.012,top-h*.20,cx+.012,top-h*.10,.15);
                }
            }else{
                boolean on=(state.power&(1<<i))!=0,run=(state.run&(1<<i))!=0,error=(state.errors&(1<<i))!=0;
                lamp(error?"power_lamp_red":on?"led_on":"led_off",.794,top-h*.27,.827,top-h*.10,RackLayout.Front.PANEL);
                lamp(run?(lod>=3||!graphics.on(GraphicsOptions.Option.LED_ANIMATION)?"led_on":"led_activity"):"led_off",.750,top-h*.27,.786,top-h*.10,RackLayout.Front.PANEL);
            }
        }
    }
    @Override public void render(Tiles.Rack rack,double x,double y,double z,float partial,int destroyStage,float alpha){
        if(!show(RenderStats.Layer.RACK)||rack.role==-1||rack.getWorld()==null)return;
        net.minecraft.block.state.IBlockState state=rack.getWorld().getBlockState(rack.getPos());
        if(!(state.getBlock() instanceof Blocks.Rack))return;
        long rackStart=RenderStats.begin();
        RenderStats.add(RenderStats.Metric.RACKS,1);
        RackVisualSnapshot.Entry entry=SNAPSHOTS.get(rack);
        if(entry==null){entry=new RackVisualSnapshot.Entry();SNAPSHOTS.put(rack,entry);}
        RackVisualSnapshot snapshot=entry.get(rack);
        RackVisualSnapshot.Geometry g=snapshot.geometry;
        graphics=ClientGraphics.get();
        net.minecraft.util.math.Vec3d camera=net.minecraft.client.renderer.ActiveRenderInfo.getCameraPosition();
        double dx=x+.5-camera.x,dy=y+g.height*.5-camera.y,dz=z+.5-camera.z;
        Integer old=LEVELS.get(rack);lod=graphics.lod(dx*dx+dy*dy+dz*dz,old==null?-1:old);
        if(old==null||old!=lod)LEVELS.put(rack,lod);
        RenderStats.lod(lod,old!=null&&old!=lod);
        net.minecraft.util.EnumFacing facing=state.getValue(Blocks.FACING);
        net.minecraft.util.math.BlockPos frontPos=rack.getPos().offset(facing);
        lightLow=rack.getWorld().getCombinedLight(frontPos,0);lightHigh=g.height==2?rack.getWorld().getCombinedLight(frontPos.up(),0):lightLow;
        atlas=Minecraft.getMinecraft().getTextureMapBlocks();
        long geometryStart=RenderStats.begin();
        Key main=new Key(g,RenderStats.layerMask()&STATIC_MASK,0,0,0,0,0,false,lod);
        RackMeshCache.Mesh modules=mesh(main,g,main,0,false);
        RackMeshCache.Mesh leds=null;
        if(show(RenderStats.Layer.LEDS)){
            Key indicators=new Key(g,0,1,rack.powerLamp,snapshot.errors,rack.poweredMask,rack.runningMask,rack.switchOnline,lod);
            leds=mesh(indicators,g,indicators,0,false);
        }
        if(RenderStats.active&&show(RenderStats.Layer.SERVERS))for(int i=0;i<g.capacity;i++)if(g.module(i)!=null&&g.module(i).tier==0)RenderStats.add(RenderStats.Metric.SERVERS,1);
        GlStateManager.pushMatrix();GlStateManager.translate(x+.5,y,z+.5);GlStateManager.rotate(180-facing.getHorizontalIndex()*90,0,1,0);GlStateManager.translate(-.5,0,-.5);
        GlStateManager.disableLighting();GlStateManager.disableCull();GlStateManager.enableAlpha();GlStateManager.color(1,1,1,1);
        bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        try{
            if(modules.vertices()>0||leds!=null&&leds.vertices()>0){
                begin();append(modules);if(leds!=null)append(leds);end();RenderStats.add(RenderStats.Metric.BATCHED_SUBMISSIONS,1);
            }
            RenderStats.end(RenderStats.Metric.GEOMETRY_NS,geometryStart);
            if(state.getBlock()==Hardware.RACK_GLASS&&show(RenderStats.Layer.DOOR)){long door=RenderStats.begin();renderDoor(rack,g.height,partial);RenderStats.end(RenderStats.Metric.DOOR_NS,door);}
        }finally{GlStateManager.color(1,1,1,1);GlStateManager.enableCull();GlStateManager.enableLighting();GlStateManager.popMatrix();RenderStats.end(RenderStats.Metric.RACK_NS,rackStart);}
    }
}
