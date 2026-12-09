package odc;

import java.util.UUID;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

@Mod.EventBusSubscriber(modid = ODC.ID)
public final class ReliabilityRuntime {
    private static ReliabilityEngine<UUID> engine = new ReliabilityEngine<>();
    private static long tick;

    static ReliabilityEngine<UUID> engine() { return engine; }
    static long tick() { return tick; }

    static void reset() {
        tick = 0;
        engine = new ReliabilityEngine<>();
        HardwareReliability.reset();
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && ODC.naturalWear) engine.tick(tick++, System.nanoTime());
    }

    private ReliabilityRuntime() {}
}
