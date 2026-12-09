package odc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

/** World-scoped server adapter; only the dedicated server thread may access the store. */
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
            store=EconomyStore.open(folder);
            try{FinanceRuntime.resetStoredAllocations(store);}
            catch(IOException|RuntimeException ex){try{store.close();}catch(IOException close){ex.addSuppressed(close);}throw ex;}
            STORES.put(server,store);
        }
        return store;
    }
    static EconomyStore.Account bank(EntityPlayerMP player)throws IOException{
        if(player==null||player.getGameProfile().getId()==null)throw new IllegalArgumentException("Missing server profile");
        EconomyStore store=get(player.world);
        EconomyStore.Account a=store.bank(player.getGameProfile().getName(),player.getGameProfile().getId());
        // The legacy wallet data is global, not per dimension. Only import an authenticated
        // matching UUID; unknown/offline historical profiles remain frozen in the old file.
        UUID profile=player.getGameProfile().getId();
        long amount=LegacyBankData.get(player.getServerWorld().getMinecraftServer().getWorld(0)).legacyRaw(profile);
        String key="legacy:v1:global:market:"+profile+":NCOIN:balance";
        if(amount>0&&store.receipt(key)==null){
            EconomyStore.Receipt receipt=store.importLegacy(Collections.singletonList(EconomyStore.Operation.credit(key,EconomyStore.Kind.IMPORT_CREDIT,EconomyStore.Currency.NCOIN,amount,a.id,"migration:v1",0,null))).get(0);
            if(!receipt.ok())throw new IOException("Legacy bank import rejected: "+receipt.status);
        }
        return store.account(a.id);
    }
    /**
     * Resolve a complete, verified single-owner LAN. Do not use a partial domain for financial
     * enrollment; existing task bindings remain authoritative for offline settlement.
     * Legacy source amounts are never used as live balances.
     */
    private static boolean verifiedLan(PhysicalTopology.View view,Network.Domain live){
        if(view==null||view.domain==null||!view.complete||!view.ambiguousIds.isEmpty()||!view.verifiedLanPositions.containsAll(view.domain.positions))return false;
        for(net.minecraft.util.math.BlockPos p:live.positions)if(!view.verifiedLanPositions.contains(PhysicalNetwork.pos(p)))return false;
        return true;
    }
    static UUID resolve(Tiles.Computer terminal)throws IOException{
        World w=terminal.getWorld();
        if(w==null||w.isRemote||!Network.live(w,terminal))return null;
        EconomyStore store=get(w);
        Network.Domain d=Network.scan(w,terminal.getPos());
        if(d==null||!d.devices.contains(terminal))return null;
        PhysicalTopology.View view=PhysicalNetwork.view(w,terminal.getPos());
        // Compare the physical index's entire LAN (including unloaded cells) against the
        // currently verified positions, not the optical/WAN footprint.
        if(!verifiedLan(view,d))view=PhysicalNetwork.refreshFinanceLan(w,terminal.getPos(),d.positions);
        if(!verifiedLan(view,d))return null;
        for(net.minecraft.util.math.BlockPos p:d.positions){
            if(!view.verifiedLanPositions.contains(PhysicalNetwork.pos(p)))return null;
            // An unloaded neighboring cell might contain a previously unobserved branch.
            for(net.minecraft.util.EnumFacing face:net.minecraft.util.EnumFacing.values()){
                net.minecraft.util.math.BlockPos neighbor=p.offset(face);
                // Beyond the vertical build limits there can be no LAN branch.
                if(neighbor.getY()>=0&&neighbor.getY()<w.getHeight()&&!w.isBlockLoaded(neighbor))return null;
            }
        }
        List<String> members=new ArrayList<>();
        for(Tiles.Owned t:d.devices){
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
        // Do not create a financial center for a newly placed, still-isolated controller.
        // Its first rack/server (or an already-bound network member) establishes identity.
        UUID center=DataCenterIdentity.resolveShared(store,members,true);
        // If a former LAN is split into multiple controller networks, freeze shared
        // access until topology is reunited; never duplicate or arbitrarily split money.
        return center!=null&&!PhysicalNetwork.splitFinancialCenter(w,terminal.getPos(),store,center)?center:null;
    }
    static synchronized void closeAll(){
        for(EconomyStore store:STORES.values()){
            try{if(store.journalBytes()>16L*1024*1024&&!store.checkpoint())System.err.println("[ODC] Economy checkpoint unavailable on this filesystem; retaining WAL.");}
            catch(IOException|IllegalStateException ex){System.err.println("[ODC] Economy checkpoint skipped: "+ex);}
            try{store.close();}catch(IOException ex){System.err.println("[ODC] Economy close failed: "+ex);}
        }
        STORES.clear();
    }
}
