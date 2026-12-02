package odc;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
@SideOnly(Side.CLIENT)
final class ClientGraphics {
    private static volatile GraphicsOptions current;
    private static Vec3d camera;
    private static Path file(){return Minecraft.getMinecraft().gameDir.toPath().resolve("config").resolve("odc-graphics.properties");}
    static GraphicsOptions get(){
        GraphicsOptions g=current;if(g==null){
            try{g=GraphicsOptions.load(file());}catch(IOException|IllegalArgumentException ex){System.err.println("[ODC] Graphics settings: "+ex);g=GraphicsOptions.preset(GraphicsOptions.Profile.HIGH);}
            current=g;publish(g);
        }return g;
    }
    static void apply(GraphicsOptions g)throws IOException{
        GraphicsOptions old=get();g.save(file());current=g;publish(g);
        RackRenderer.clearWorld();
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.world!=null&&mc.renderGlobal!=null&&(old.on(GraphicsOptions.Option.GLOW)!=g.on(GraphicsOptions.Option.GLOW)||old.on(GraphicsOptions.Option.STATIC_GLOW_DETAIL)!=g.on(GraphicsOptions.Option.STATIC_GLOW_DETAIL)||old.on(GraphicsOptions.Option.STATIC_MODEL_DETAIL)!=g.on(GraphicsOptions.Option.STATIC_MODEL_DETAIL)))mc.renderGlobal.loadRenderers();
    }
    private static void publish(GraphicsOptions g){RenderStats.graphicsProfile=g.profile.name();RenderStats.graphicsSettings=g.reportJson();}
    static double rackRenderDistanceSquared(){
        // The visible chunk/frustum set still limits dispatch. Avoid the inherited
        // 64-block cut-off which would otherwise make LOD4 unreachable on High.
        double r=16.0*(Minecraft.getMinecraft().gameSettings.renderDistanceChunks+1);
        return Math.max(4096,2*r*r+256*256);
    }
    static void camera(float partial){Entity e=Minecraft.getMinecraft().getRenderViewEntity();camera=e==null?null:ActiveRenderInfo.projectViewFromEntity(e,partial);}
    static void clearCamera(){camera=null;}
    static boolean particle(BlockPos pos,java.util.Random random){
        GraphicsOptions g=get();int distance=g.get(GraphicsOptions.Option.PARTICLE_DISTANCE),rate=g.get(GraphicsOptions.Option.PARTICLES);
        Vec3d c=camera;double dx=c==null?0:pos.getX()+.5-c.x,dy=c==null?0:pos.getY()+.5-c.y,dz=c==null?0:pos.getZ()+.5-c.z;
        boolean yes=dx*dx+dy*dy+dz*dz<=distance*distance&&(rate==100||rate>0&&random.nextInt(100)<rate)&&RenderStats.particles(random);
        if(!yes)RenderStats.add(RenderStats.Metric.PARTICLES_SKIPPED,1);return yes;
    }
    static void registerAnimations(TextureMap map){
        register(map,"led_activity",GraphicsOptions.Option.LED_ANIMATION);
        register(map,"chiller_fan_spin",GraphicsOptions.Option.FAN_ANIMATION);
        register(map,"terminal_screen_on",GraphicsOptions.Option.SCREEN_ANIMATION);
        register(map,"cpu_face_on",GraphicsOptions.Option.SCREEN_ANIMATION);
        register(map,"gpu_face_on",GraphicsOptions.Option.SCREEN_ANIMATION);
    }
    private static void register(TextureMap map,String name,GraphicsOptions.Option setting){map.setTextureEntry(new ControlledSprite(ODC.ID+":blocks/"+name,setting));}
    private static final class ControlledSprite extends TextureAtlasSprite {
        private final GraphicsOptions.Option setting;
        ControlledSprite(String name,GraphicsOptions.Option setting){super(name);this.setting=setting;}
        @Override public void updateAnimation(){if(get().on(setting))super.updateAnimation();}
    }
}
