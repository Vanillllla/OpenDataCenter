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
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/** Client-only loop lifecycle; the server provides presentation snapshots, never audio streams. */
@Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
public final class AudioEngine {
    static final int MAX_LOOPS=24, SCAN_TICKS=10;
    static final double RADIUS=16, RADIUS_SQ=RADIUS*RADIUS;
    private static final String[] EVENTS={"rack.loop","rack.start","rack.stop","rack.insert","rack.remove"};
    private static final Map<BlockPos, RackLoop> loops=new HashMap<>();
    private static WorldClient world;
    private static int ticks;

    private AudioEngine() {}

    private static ResourceLocation key(int event) { return new ResourceLocation(ODC.ID,EVENTS[event]); }
    private static SoundEvent sound(int event) { return new SoundEvent(key(event)); }
    private static boolean available(Minecraft mc,int event) {
        SoundEventAccessor a=mc.getSoundHandler().getAccessor(key(event));
        return a!=null && a.getWeight()>0;
    }
    private static Entity listener(Minecraft mc) {
        return mc.getRenderViewEntity()!=null ? mc.getRenderViewEntity() : mc.player;
    }
    private static boolean audible(Minecraft mc) {
        return mc.gameSettings.getSoundLevel(SoundCategory.MASTER)>0 &&
               mc.gameSettings.getSoundLevel(SoundCategory.BLOCKS)>0;
    }
    private static double distance(Entity player,Tiles.Rack r) {
        BlockPos p=r.getPos();
        return player.getDistanceSq(p.getX()+.5,p.getY()+(r.role==1?1:.5),p.getZ()+.5);
    }
    private static float target(Tiles.Rack r) { return RackAudioMix.volume(r.audioMix,r.glassRack()&&!r.doorOpen); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();
        if(world!=mc.world){clear(mc);world=mc.world;ticks=0;}
        if(world==null||listener(mc)==null){clear(mc);return;}
        if(++ticks%SCAN_TICKS!=0||mc.isGamePaused())return;
        if(!audible(mc)||!available(mc,0)){clear(mc);return;}
        scan(mc,listener(mc));
    }

    private static void clear(Minecraft mc) {
        for(RackLoop loop:loops.values())mc.getSoundHandler().stopSound(loop);
        loops.clear();
    }

    private static void scan(Minecraft mc,Entity player) {
        List<Tiles.Rack> candidates=new ArrayList<>();
        int x=(int)Math.floor(player.posX), z=(int)Math.floor(player.posZ);
        int minX=(x-16)>>4,maxX=(x+16)>>4,minZ=(z-16)>>4,maxZ=(z+16)>>4;
        for(int cx=minX;cx<=maxX;cx++)for(int cz=minZ;cz<=maxZ;cz++){
            Chunk c=world.getChunkProvider().getLoadedChunk(cx,cz);
            if(c==null)continue;
            for(TileEntity tile:c.getTileEntityMap().values())if(tile instanceof Tiles.Rack){
                Tiles.Rack r=(Tiles.Rack)tile;
                if(r.role!=-1&&!r.isInvalid()&&target(r)>0&&distance(player,r)<RADIUS_SQ)candidates.add(r);
            }
        }
        candidates.sort(Comparator.comparingDouble(r -> distance(player,r)));
        Set<BlockPos> selected=new HashSet<>();
        for(int i=0;i<Math.min(MAX_LOOPS,candidates.size());i++)selected.add(candidates.get(i).getPos());
        Iterator<Map.Entry<BlockPos,RackLoop>> it=loops.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<BlockPos,RackLoop> entry=it.next();
            RackLoop loop=entry.getValue();
            if(loop.isDonePlaying()||!mc.getSoundHandler().isSoundPlaying(loop)||
               !world.isBlockLoaded(entry.getKey())||world.getTileEntity(entry.getKey())!=loop.rack){
                mc.getSoundHandler().stopSound(loop);it.remove();
            }else if(!selected.contains(entry.getKey())&&distance(player,loop.rack)>=RADIUS_SQ){
                mc.getSoundHandler().stopSound(loop);it.remove();
            }else if(!selected.contains(entry.getKey())){
                loop.wanted=false;
            }else loop.wanted=true;
        }
        for(int i=0;i<Math.min(MAX_LOOPS,candidates.size())&&loops.size()<MAX_LOOPS;i++){
            Tiles.Rack r=candidates.get(i);
            if(loops.containsKey(r.getPos()))continue;
            RackLoop loop=new RackLoop(r);
            loops.put(r.getPos(),loop);mc.getSoundHandler().playSound(loop);
        }
    }

    static void rackEvent(Tiles.Rack r,int event) {
        Minecraft mc=Minecraft.getMinecraft();
        Entity player=listener(mc);
        if(event<1||event>=EVENTS.length||mc.world!=r.getWorld()||player==null||
           !audible(mc)||!available(mc,event)||distance(player,r)>=RADIUS_SQ)return;
        BlockPos p=r.getPos();
        float gain=(event==RackAudioPackets.INSERT||event==RackAudioPackets.REMOVE)?.65f:.50f;
        if(r.glassRack()&&!r.doorOpen)gain*=RackAudioMix.GLASS_FACTOR;
        mc.world.playSound(p.getX()+.5,p.getY()+(r.role==1?1:.5),p.getZ()+.5,
            sound(event),SoundCategory.BLOCKS,gain,1f,false);
    }

    private static final class RackLoop extends MovingSound {
        final Tiles.Rack rack;
        boolean wanted=true;
        RackLoop(Tiles.Rack rack){
            super(sound(0),SoundCategory.BLOCKS);
            this.rack=rack;repeat=true;repeatDelay=0;volume=.001f;pitch=.94f;
            BlockPos p=rack.getPos();xPosF=p.getX()+.5f;yPosF=p.getY()+(rack.role==1?1f:.5f);zPosF=p.getZ()+.5f;
        }
        @Override public void update(){
            Minecraft mc=Minecraft.getMinecraft();Entity player=listener(mc);
            if(mc.world!=rack.getWorld()||player==null||rack.isInvalid()||rack.role==-1||
               !mc.world.isBlockLoaded(rack.getPos())||mc.world.getTileEntity(rack.getPos())!=rack||
               distance(player,rack)>=RADIUS_SQ){donePlaying=true;repeat=false;return;}
            float desired=wanted?target(rack):0;
            volume+=(desired-volume)*.20f;
            pitch+=(RackAudioMix.pitch(rack.audioMix)-pitch)*.15f;
            if(desired==0&&volume<.003f){donePlaying=true;repeat=false;}
        }
    }
}
