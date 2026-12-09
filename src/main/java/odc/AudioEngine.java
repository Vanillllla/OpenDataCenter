package odc;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.audio.SoundEventAccessor;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/** Client-only loop lifecycle shared by equipment families. No audio streams on the server. */
@Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
public final class AudioEngine {
    static final int MAX_LOOPS=24, SCAN_TICKS=10;
    static final double RADIUS=16, RADIUS_SQ=RADIUS*RADIUS;
    private static final String[] RACK_EVENTS={"rack.loop","rack.start","rack.stop","rack.insert","rack.remove"};
    private static final String[] POWER_EVENTS={"transformer.loop","transformer.start","transformer.stop","grid.overload"};
    private static final Map<BlockPos, DeviceLoop> loops=new HashMap<>();
    private static final Set<String> recentPowerEvents=new LinkedHashSet<>();
    private static WorldClient world;
    private static int ticks;

    private AudioEngine() {}

    private static ResourceLocation key(String event){return new ResourceLocation(ODC.ID,event);}
    private static SoundEvent sound(String event){return new SoundEvent(key(event));}
    private static boolean available(Minecraft mc,String event){
        SoundEventAccessor a=mc.getSoundHandler().getAccessor(key(event));
        return a!=null&&a.getWeight()>0;
    }
    private static Entity listener(Minecraft mc){
        return mc.getRenderViewEntity()!=null?mc.getRenderViewEntity():mc.player;
    }
    private static boolean audible(Minecraft mc){
        return mc.gameSettings.getSoundLevel(SoundCategory.MASTER)>0&&
               mc.gameSettings.getSoundLevel(SoundCategory.BLOCKS)>0;
    }
    private static Vec3d center(TileEntity tile){
        if(tile instanceof Tiles.Rack){
            Tiles.Rack r=(Tiles.Rack)tile;BlockPos p=r.getPos();
            return new Vec3d(p.getX()+.5,p.getY()+(r.role==1?1:.5),p.getZ()+.5);
        }
        return PowerAudioEvents.center(tile);
    }
    private static double distance(Entity player,TileEntity tile){
        Vec3d c=center(tile);return player.getDistanceSq(c.x,c.y,c.z);
    }
    private static String loopEvent(TileEntity tile){
        return tile instanceof Tiles.Rack?RACK_EVENTS[0]:tile instanceof Tiles.Transformer?POWER_EVENTS[0]:null;
    }
    private static boolean valid(TileEntity tile){
        if(tile.isInvalid()||world==null||tile.getWorld()!=world||
           !world.isBlockLoaded(tile.getPos())||world.getTileEntity(tile.getPos())!=tile)return false;
        if(tile instanceof Tiles.Rack)return ((Tiles.Rack)tile).role!=-1;
        return tile instanceof Tiles.Transformer&&Blocks.Transformer.complete(world,tile.getPos());
    }
    private static float target(TileEntity tile){
        if(tile instanceof Tiles.Rack){
            Tiles.Rack r=(Tiles.Rack)tile;return RackAudioMix.volume(r.audioMix,r.glassRack()&&!r.doorOpen);
        }
        if(tile instanceof Tiles.Transformer){
            Tiles.Transformer t=(Tiles.Transformer)tile;
            return PowerAudioState.working(t.enabled,t.powerLamp,true)?PowerAudioState.LOOP_GAIN:0;
        }
        return 0;
    }
    private static float targetPitch(TileEntity tile){
        return tile instanceof Tiles.Rack?RackAudioMix.pitch(((Tiles.Rack)tile).audioMix):1f;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();
        syncWorld(mc);
        if(world==null||listener(mc)==null){clear(mc);return;}
        if(++ticks%SCAN_TICKS!=0||mc.isGamePaused())return;
        if(!audible(mc)){clear(mc);return;}
        scan(mc,listener(mc));
    }

    private static void syncWorld(Minecraft mc){
        if(world!=mc.world){clear(mc);recentPowerEvents.clear();world=mc.world;ticks=0;}
    }
    private static void clear(Minecraft mc){
        for(DeviceLoop loop:loops.values())mc.getSoundHandler().stopSound(loop);
        loops.clear();
    }

    private static void scan(Minecraft mc,Entity player){
        boolean rackAvailable=available(mc,RACK_EVENTS[0]),powerAvailable=available(mc,POWER_EVENTS[0]);
        if(!rackAvailable&&!powerAvailable){clear(mc);return;}
        List<TileEntity> candidates=new ArrayList<>();
        int x=(int)Math.floor(player.posX),z=(int)Math.floor(player.posZ);
        // Include controller cells at the edge when a multiblock center is inside the radius.
        int minX=(x-17)>>4,maxX=(x+17)>>4,minZ=(z-17)>>4,maxZ=(z+17)>>4;
        for(int cx=minX;cx<=maxX;cx++)for(int cz=minZ;cz<=maxZ;cz++){
            Chunk c=world.getChunkProvider().getLoadedChunk(cx,cz);
            if(c==null)continue;
            for(TileEntity tile:c.getTileEntityMap().values()){
                boolean supported=tile instanceof Tiles.Rack?rackAvailable:tile instanceof Tiles.Transformer&&powerAvailable;
                if(supported&&valid(tile)&&target(tile)>0&&distance(player,tile)<RADIUS_SQ)candidates.add(tile);
            }
        }
        candidates.sort(Comparator.comparingDouble(t->distance(player,t)));
        Set<BlockPos> selected=new HashSet<>();
        for(int i=0;i<Math.min(MAX_LOOPS,candidates.size());i++)selected.add(candidates.get(i).getPos());
        Iterator<Map.Entry<BlockPos,DeviceLoop>> it=loops.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<BlockPos,DeviceLoop> entry=it.next();DeviceLoop loop=entry.getValue();
            if(loop.isDonePlaying()||!mc.getSoundHandler().isSoundPlaying(loop)||
               !valid(loop.tile)||distance(player,loop.tile)>=RADIUS_SQ||
               !(loop.tile instanceof Tiles.Rack?rackAvailable:powerAvailable)){
                mc.getSoundHandler().stopSound(loop);it.remove();
            }else loop.wanted=selected.contains(entry.getKey());
        }
        for(int i=0;i<Math.min(MAX_LOOPS,candidates.size())&&loops.size()<MAX_LOOPS;i++){
            TileEntity tile=candidates.get(i);
            if(loops.containsKey(tile.getPos()))continue;
            DeviceLoop loop=new DeviceLoop(tile);
            loops.put(tile.getPos(),loop);mc.getSoundHandler().playSound(loop);
        }
    }

    static void rackEvent(Tiles.Rack r,int event){
        Minecraft mc=Minecraft.getMinecraft();Entity player=listener(mc);
        if(event<1||event>=RACK_EVENTS.length||mc.world!=r.getWorld()||player==null||
           !audible(mc)||!available(mc,RACK_EVENTS[event])||distance(player,r)>=RADIUS_SQ)return;
        float gain=(event==RackAudioPackets.INSERT||event==RackAudioPackets.REMOVE)?.65f:.50f;
        if(r.glassRack()&&!r.doorOpen)gain*=RackAudioMix.GLASS_FACTOR;
        Vec3d c=center(r);playOne(mc,c.x,c.y,c.z,RACK_EVENTS[event],gain);
    }

    static void powerEvent(RackAudioPackets.PowerMessage m){
        Minecraft mc=Minecraft.getMinecraft();syncWorld(mc);Entity player=listener(mc);
        if(world==null||player==null||m.event<1||m.event>=POWER_EVENTS.length||
           !Double.isFinite(m.x)||!Double.isFinite(m.y)||!Double.isFinite(m.z)||
           !audible(mc)||!available(mc,POWER_EVENTS[m.event])||
           player.getDistanceSq(m.x,m.y,m.z)>=RADIUS_SQ)return;
        String id=m.dim+":"+m.pos.toLong()+":"+m.tick+":"+m.event;
        if(!recentPowerEvents.add(id))return;
        if(recentPowerEvents.size()>128){
            Iterator<String> it=recentPowerEvents.iterator();it.next();it.remove();
        }
        playOne(mc,m.x,m.y,m.z,POWER_EVENTS[m.event],
            m.event==PowerAudioState.TRIP?PowerAudioState.TRIP_GAIN:PowerAudioState.SWITCH_GAIN);
    }
    private static void playOne(Minecraft mc,double x,double y,double z,String event,float gain){
        mc.world.playSound(x,y,z,sound(event),SoundCategory.BLOCKS,gain,1f,false);
    }

    private static final class DeviceLoop extends MovingSound {
        final TileEntity tile;
        boolean wanted=true;
        DeviceLoop(TileEntity tile){
            super(sound(loopEvent(tile)),SoundCategory.BLOCKS);
            this.tile=tile;repeat=true;repeatDelay=0;volume=.001f;
            pitch=tile instanceof Tiles.Rack?.94f:1f;position();
        }
        private void position(){
            Vec3d c=center(tile);xPosF=(float)c.x;yPosF=(float)c.y;zPosF=(float)c.z;
        }
        @Override public void update(){
            Minecraft mc=Minecraft.getMinecraft();Entity player=listener(mc);
            if(mc.world!=tile.getWorld()||player==null||!valid(tile)||distance(player,tile)>=RADIUS_SQ){
                donePlaying=true;repeat=false;return;
            }
            position();
            float desired=wanted?target(tile):0;
            volume+=(desired-volume)*.20f;
            pitch+=(targetPitch(tile)-pitch)*.15f;
            if(desired==0&&volume<.003f){donePlaying=true;repeat=false;}
        }
    }
}
