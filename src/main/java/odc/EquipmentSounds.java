package odc;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Common-side sound identifiers; the client only owns playback. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class EquipmentSounds {
    private static final Map<String,SoundEvent> EVENTS=new LinkedHashMap<>();
    static {
        for(String event:new String[]{"rack.loop","rack.start","rack.stop","rack.insert","rack.remove","transformer.loop","transformer.start","transformer.stop","grid.overload","chiller.loop","rack.manifold"}){
            ResourceLocation key=new ResourceLocation(ODC.ID,event);
            SoundEvent sound=new SoundEvent(key);
            sound.setRegistryName(key);
            EVENTS.put(event,sound);
        }
    }
    private EquipmentSounds(){}
    @SubscribeEvent public static void register(RegistryEvent.Register<SoundEvent> event){
        for(SoundEvent sound:EVENTS.values())event.getRegistry().register(sound);
    }
    static SoundEvent event(String name){
        SoundEvent sound=EVENTS.get(name);
        if(sound==null)throw new IllegalArgumentException("Unknown equipment sound "+name);
        return sound;
    }
}
