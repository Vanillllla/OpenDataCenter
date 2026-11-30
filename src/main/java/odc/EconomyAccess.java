package odc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

/** World-scoped server adapter. Deliberately not wired to legacy payouts or packets in stage 1. */
final class EconomyAccess {
    private static final Map<MinecraftServer,EconomyStore> STORES=new IdentityHashMap<>();
    private EconomyAccess(){}
    static synchronized EconomyStore get(World world)throws IOException{
        if(world==null||world.isRemote||world.getMinecraftServer()==null)throw new IllegalStateException("Server economy only");
        MinecraftServer server=world.getMinecraftServer();
        if(!server.isCallingFromMinecraftThread())throw new IllegalStateException("Economy access must run on server thread");
        EconomyStore store=STORES.get(server);
        if(store==null){
            World root=server.getWorld(0);
            if(root==null)throw new IllegalStateException("Overworld unavailable");
            Path folder=root.getSaveHandler().getWorldDirectory().toPath().resolve("data").resolve("odc-economy");
            store=EconomyStore.open(folder);STORES.put(server,store);
        }
        return store;
    }
    static EconomyStore.Account bank(EntityPlayerMP player)throws IOException{
        if(player==null||player.getGameProfile().getId()==null)throw new IllegalArgumentException("Missing server profile");
        return get(player.world).bank(player.getGameProfile().getName(),player.getGameProfile().getId());
    }
    /**
     * Resolve a complete, verified single-owner LAN. Do not use a partial domain for financial
     * enrollment; existing task bindings remain authoritative for offline settlement.
     * No financial writes or membership changes on the legacy scheduler's behalf in stage 1.
     */
    static UUID resolve(Tiles.Computer terminal)throws IOException{
        World w=terminal.getWorld();
        if(w==null||w.isRemote||terminal.owner==null||!Network.live(w,terminal))return null;
        EconomyStore store=get(w);
        Network.Domain d=Network.scan(w,terminal.getPos());
        if(d==null||!d.devices.contains(terminal))return null;
        PhysicalTopology.View view=PhysicalNetwork.view(w,terminal.getPos());
        // Compare the physical index's entire LAN (including unloaded cells) against the
        // currently verified positions, not the optical/WAN footprint.
        if(view==null||view.domain==null||!view.complete||!view.ambiguousIds.isEmpty()||!view.verifiedLanPositions.containsAll(view.domain.positions))return null;
        for(net.minecraft.util.math.BlockPos p:d.positions){
            if(!view.verifiedLanPositions.contains(PhysicalNetwork.pos(p)))return null;
            // An unloaded neighboring cell might contain a previously unobserved branch.
            for(net.minecraft.util.EnumFacing face:net.minecraft.util.EnumFacing.values())
                if(!w.isBlockLoaded(p.offset(face)))return null;
        }
        List<String> members=new ArrayList<>();
        for(Tiles.Owned t:d.devices){
            if(!terminal.owner.equals(t.owner))return null;
            if(t instanceof Tiles.Computer)members.add(EconomyStore.member("controller",((Tiles.Computer)t).id));
            else if(t instanceof Tiles.Rack){
                Tiles.Rack rack=(Tiles.Rack)t;
                members.add(EconomyStore.member("rack",rack.id));
                for(int bay=0;bay<rack.capacity();bay++)if(rack.isServer(bay)){
                    net.minecraft.item.ItemStack stack=rack.slots.get(bay);
                    boolean had=stack.hasTagCompound()&&stack.getTagCompound().hasUniqueId("ServerId");
                    members.add(EconomyStore.member("server",ClusterScheduler.serverId(stack)));
                    if(!had)rack.markDirty();
                }
            }
            else if(t instanceof Tiles.NetworkTerminal)members.add(EconomyStore.member("network",((Tiles.NetworkTerminal)t).networkId));
        }
        // A repeated identity inside a live domain is ambiguous (copied tile/NBT).
        if(new HashSet<>(members).size()!=members.size())return null;
        return store.resolveCenter(terminal.owner,members,true);
    }
    static synchronized void closeAll(){
        for(EconomyStore store:STORES.values())try{store.close();}catch(IOException ex){System.err.println("[ODC] Economy close failed: "+ex);}
        STORES.clear();
    }
}
