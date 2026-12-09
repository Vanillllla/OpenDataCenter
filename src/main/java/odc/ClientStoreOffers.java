package odc;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.handshake.NetworkDispatcher;
import net.minecraftforge.fml.common.versioning.DefaultArtifactVersion;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Optional client snapshot, scoped to the current play connection. */
@SideOnly(Side.CLIENT)
@Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
public final class ClientStoreOffers {
    private static final DefaultArtifactVersion FIRST_PROTOCOL=new DefaultArtifactVersion("0.8.3.11-alpha");
    private static final StoreOffers EMPTY=new StoreOffers(Collections.emptyList());
    private static NetHandlerPlayClient connection;
    private static StoreOffers snapshot=EMPTY;
    private static List<StoreOffers.Offer> received;
    private static Runnable onChange;

    private ClientStoreOffers(){}
    static void enable(Runnable listener){onChange=listener;}

    private static void publish(StoreOffers offers){
        if(snapshot==offers)return;
        snapshot=offers;
        onChange.run();
    }

    static StoreOffers current(){
        return Minecraft.getMinecraft().getConnection()==connection?snapshot:EMPTY;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(onChange==null||event.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();
        NetHandlerPlayClient active=mc.getConnection();
        if(active==connection||active!=null&&mc.player==null)return;
        connection=active;
        publish(EMPTY);
        received=null;
        if(active==null||!supportsOffers(active))return;
        received=new ArrayList<>();
        StoreOfferPackets.request();
    }

    private static boolean supportsOffers(NetHandlerPlayClient active){
        if(active.getNetworkManager().isLocalChannel())return true;
        NetworkDispatcher dispatcher=NetworkDispatcher.get(active.getNetworkManager());
        String version=dispatcher==null?null:dispatcher.getModList().get(ODC.ID);
        return version!=null&&new DefaultArtifactVersion(version).compareTo(FIRST_PROTOCOL)>=0;
    }

    static void receive(NetHandlerPlayClient source,StoreOfferPackets.Page page){
        if(source!=connection||source!=Minecraft.getMinecraft().getConnection()||received==null)return;
        try{
            if(page.bytes==null)throw new IllegalArgumentException("Invalid offer page size");
            StoreOfferPackets.decode(page.bytes,received);
            if(page.last){
                StoreOffers complete=new StoreOffers(received);
                received=null;
                publish(complete);
            }
        }catch(RuntimeException ex){
            received=null;
            publish(EMPTY);
            System.err.println("[ODC] Recipe viewer offer sync failed: "+ex);
        }
    }
}
