package odc;
import static odc.EventJournal.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import java.util.*;

/** One authoritative simulation per connected physical LAN, each second. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ClusterScheduler {
    static UUID serverId(ItemStack s){Hardware.ensureId(s);return s.getTagCompound().getUniqueId("ServerId");}
    static UUID key(List<Tiles.Computer> cs){return cs.stream().map(c->c.id).min(Comparator.comparing(UUID::toString)).orElse(null);}
    static UUID key(Tiles.Computer c){Network.Domain d=Network.scan(c.getWorld(),c.getPos());List<Tiles.Computer> cs=new ArrayList<>();if(d!=null)for(Tiles.Owned t:d.devices)if(t instanceof Tiles.Computer)cs.add((Tiles.Computer)t);return cs.isEmpty()?c.id:key(cs);}
    static final class Ref {final Tiles.Rack rack;final int bay;Ref(Tiles.Rack r,int b){rack=r;bay=b;}}
    static int add(int a,int b){return (int)Math.min(Integer.MAX_VALUE,(long)a+b);}
    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent e){World w=e.world;if(e.phase!=TickEvent.Phase.END||w.isRemote||w.getTotalWorldTime()%20!=0)return;
        TaskData d=TaskData.get(w);OfflineState offline=OfflineState.get(w);PowerTickets.sync(w,offline,d);offline.beginTransitions(w,d);PowerGrid.begin(w);d.clock();offline.protectTransitionTasks(w,d);for(TaskData.Job j:d.jobs){j.work=j.usedCPU=j.usedGPU=j.usedRAM=j.usedDisk=j.usedNet=0;j.full=false;}
        Set<net.minecraft.util.math.BlockPos> paused=offline.paused(w,d);
        List<TileEntity> powerOrder=new ArrayList<>(w.loadedTileEntityList);powerOrder.sort(Network.ORDER);
        for(TileEntity t:powerOrder)if(t instanceof Tiles.Rack&&Network.live(w,t))PersistentThermal.reconcile(offline,(Tiles.Rack)t);
        for(TileEntity t:powerOrder)if(paused.contains(t.getPos())&&Network.live(w,t)){pause(t);if(t instanceof Tiles.Rack&&((Tiles.Rack)t).role!=-1){Tiles.Rack r=(Tiles.Rack)t;ThermalRuntime.prepare(r,w.getTotalWorldTime(),null);ThermalRuntime.finish(r,null);ThermalRuntime.savePeriodic(r);}}
        powerOrder.removeIf(t->paused.contains(t.getPos()));for(TileEntity t:powerOrder)if(t instanceof Tiles.Powered&&Network.live(w,t))((Tiles.Powered)t).refreshPower();
        List<TileEntity> loaded=new ArrayList<>();List<Tiles.Rack> racks=new ArrayList<>();Map<Tiles.Rack,Integer> old=new IdentityHashMap<>();
        for(TileEntity t:powerOrder)if(Network.isDataDevice(t)&&Network.live(w,t)){
            loaded.add(t);if(t instanceof Tiles.Computer)((Tiles.Computer)t).resetCycle();
            if(t instanceof Tiles.Rack&&((Tiles.Rack)t).role!=-1){Tiles.Rack r=(Tiles.Rack)t;racks.add(r);old.put(r,r.poweredMask|(r.runningMask<<9)|(r.switchOnline?1<<18:0));r.poweredMask=r.runningMask=r.lastPower=0;r.switchOnline=false;Arrays.fill(r.work,0);Arrays.fill(r.status,0);Arrays.fill(r.cpuUsed,0);Arrays.fill(r.diskUsed,0);r.activeJobs.clear();Arrays.fill(r.gpuUsed,0);Arrays.fill(r.ramUsed,0);Arrays.fill(r.netUsed,0);Arrays.fill(r.powerUsed,0);int st=r.switchTier();if(st>0&&r.energy.useWatts(Hardware.switchPower(st))){r.switchOnline=true;r.lastPower=Hardware.switchPower(st);}for(int b=0;b<r.capacity();b++)if(r.isServer(b)){int thermalFault=HardwareDamage.fault(r.slots.get(b));if(thermalFault!=0){if((r.enabledMask&(1<<b))!=0)d.serverStopped(serverId(r.slots.get(b)),false);r.enabledMask&=~(1<<b);r.fault[b]=r.status[b]=thermalFault;}Integer f=offline.faults.remove(serverId(r.slots.get(b)));if(f!=null){trip(r,b,f,d,false);offline.markDirty();}else if((r.enabledMask&(1<<b))!=0&&!r.energy.fed()){r.energy.tripGrid();if((r.enabledMask&(1<<b))!=0)trip(r,b,6,d);}}}}
        PhysicalNetwork.refreshRouting(w);BandwidthEngine.Result network=PhysicalNetwork.bandwidth(w);
        List<Runnable> settlement=new ArrayList<>();List<EventSystem.Topology> observed=new ArrayList<>();loaded.sort(Network.ORDER);for(Network.Domain domain:Network.domains(w,loaded)){List<Tiles.Owned> devices=new ArrayList<>();Set<UUID> ids=new HashSet<>();for(Tiles.Owned t:domain.devices)if(!paused.contains(t.getPos())){devices.add(t);UUID scope=EventSystem.scope(t);if(scope!=null)ids.add(scope);}if(!ids.isEmpty())observed.add(new EventSystem.Topology(EventJournal.SHARED_SCOPE,ids,domain.positions));if(!devices.isEmpty())run(w,d,offline,domain.positions,EventJournal.SHARED_SCOPE,devices,network,settlement);}EventSystem.observe(w,d,observed);
        // Disconnected racks still consume idle energy; no job can run without controller.
        for(Tiles.Rack r:racks){for(int b=0;b<r.capacity();b++)if(r.isServer(b)&&(r.enabledMask&(1<<b))!=0&&(r.poweredMask&(1<<b))==0&&r.status[b]==0){powerIdle(r,b,d,r.networkConnected(b)?ComputeEngine.NO_CONTROLLER:ComputeEngine.NO_NETWORK);}}offline.plan(w,d,settlement);PowerGrid.finish(w);LiquidNetwork.step(w,racks,w.getTotalWorldTime());for(Tiles.Rack r:racks)ThermalSafety.check(r,d);for(Tiles.Rack r:racks)RackWear.cycle(r);PhysicalNetwork.refreshRouting(w);for(Runnable commit:settlement)commit.run();offline.passiveThermal(w,d);for(Tiles.Rack r:racks)ThermalRuntime.savePeriodic(r);for(Tiles.Rack r:racks){int now=r.poweredMask|(r.runningMask<<9)|(r.switchOnline?1<<18:0);RackAudioState.refresh(r);if(now!=old.get(r))r.changed();}PowerMonitor.record(w);PowerTickets.sync(w,offline,d);d.finishCycle();
    }
    private static void pause(TileEntity tile){
        if(tile instanceof Tiles.Rack||tile instanceof Tiles.Chiller)((Tiles.Owned)tile).setCoolingAudio(false);
        if(tile instanceof Tiles.Powered)((Tiles.Powered)tile).pauseForSnapshot();
        if(tile instanceof Tiles.Rack){Tiles.Rack r=(Tiles.Rack)tile;for(int b=0;b<r.capacity();b++)RackWear.stop(r,b);boolean changed=r.poweredMask!=0||r.runningMask!=0||r.switchOnline||r.lastPower!=0;
            r.poweredMask=r.runningMask=r.lastPower=0;r.switchOnline=false;Arrays.fill(r.powerUsed,0);Arrays.fill(r.work,0);Arrays.fill(r.cpuUsed,0);Arrays.fill(r.gpuUsed,0);Arrays.fill(r.ramUsed,0);Arrays.fill(r.diskUsed,0);Arrays.fill(r.netUsed,0);r.activeJobs.clear();RackAudioState.refresh(r);if(changed)r.changed();}
    }
    private static void powerIdle(Tiles.Rack r,int b,TaskData d,int status){
        ItemStack stack=r.slots.get(b);
        if(Hardware.state(stack)!=ServerSpec.READY){r.status[b]=ComputeEngine.INCOMPLETE;return;}
        int idle=ThermalRuntime.idleWatts(r,b);
        if(idle<0){trip(r,b,ComputeEngine.PSU_OVERLOAD,d);return;}
        if(!ThermalRuntime.reserve(r,b,idle,null)){trip(r,b,ComputeEngine.NO_POWER,d);return;}
        r.poweredMask|=1<<b;r.lastPower+=idle;r.powerUsed[b]=idle;r.status[b]=status;
    }
    static void trip(Tiles.Rack r,int b,int reason,TaskData d){trip(r,b,reason,d,true);}
    static void trip(Tiles.Rack r,int b,int reason,TaskData d,boolean journal){RackWear.stop(r,b);d.serverStopped(serverId(r.slots.get(b)),false);r.enabledMask&=~(1<<b);r.poweredMask&=~(1<<b);r.runningMask&=~(1<<b);r.lastPower=Math.max(0,r.lastPower-r.powerUsed[b]);r.powerUsed[b]=0;r.status[b]=reason;r.fault[b]=reason;OfflineState.invalidateAt(r.getWorld(),r.getPos());r.changed();if(journal)EventSystem.rack(r,b,Level.CRITICAL,Category.POWER,reason==11?"psu_overload":"power_loss",reason==11?"PSU output capacity exceeded":"External supply unavailable or insufficient");}
    static void run(World w,TaskData d,OfflineState offline,Set<net.minecraft.util.math.BlockPos> positions,UUID owner,List<Tiles.Owned> devices,BandwidthEngine.Result network,List<Runnable> settlement){List<Tiles.Rack> racks=new ArrayList<>();List<Tiles.Computer> cs=new ArrayList<>();int wan=0,lan=0,servers=0,power=0;boolean online=false;
        for(Tiles.Owned t:devices){if(t instanceof Tiles.NetworkTerminal){Tiles.NetworkTerminal s=(Tiles.NetworkTerminal)t;if(s.operational())power=add(power,s.idlePower());}else if(t instanceof Tiles.Computer){Tiles.Computer c=(Tiles.Computer)t;cs.add(c);if(c.operational()){online=true;power=add(power,c.idlePower());}}else if(t instanceof Tiles.Rack){Tiles.Rack r=(Tiles.Rack)t;racks.add(r);servers+=r.serverCount();if(r.switchOnline)lan=add(lan,Hardware.switchMbps(r.switchTier()));}}
        UUID anchor=key(cs);List<TaskData.Job> jobs=new ArrayList<>();if(anchor!=null){
            Set<UUID> ids=new HashSet<>();for(Tiles.Computer c:cs)ids.add(c.id);
            UUID financial=d.financialCenter(cs.get(0));
            if(financial!=null)d.market.supply(financial,d.now(),()->d.finance().store.totalScore());
            List<String> serverMembers=new ArrayList<>();
            for(Tiles.Rack rack:racks)for(int b=0;b<rack.capacity();b++)if(rack.isServer(b)){
                ItemStack stack=rack.slots.get(b);boolean had=stack.hasTagCompound()&&stack.getTagCompound().hasUniqueId("ServerId");
                serverMembers.add(EconomyStore.member("server",serverId(stack)));if(!had)rack.markDirty();
            }
            for(TaskData.Job j:d.jobs)if(ids.contains(j.anchor)||d.canReattach(j,financial,serverMembers)){
                if(d.financialJob(j,financial)){
                    if(!anchor.equals(j.anchor)){j.anchor=anchor;d.markDirty();}
                    jobs.add(j);
                }else d.resourceState(j,true);
            }
        }
        BalanceReservations.revalidate(d,jobs,racks);
        if(!cs.isEmpty())d.observeNetwork(cs.get(0),anchor);
        List<TaskEngine.Node> nodes=new ArrayList<>();List<Ref> refs=new ArrayList<>();Set<UUID> seen=new HashSet<>();int[] caps=new int[racks.size()];
        for(int ri=0;ri<racks.size();ri++){Tiles.Rack r=racks.get(ri);int st=r.switchTier();caps[ri]=r.switchOnline?Hardware.switchMbps(st):0;
            for(int b=0;b<r.capacity();b++)if(r.isServer(b)){if((r.enabledMask&(1<<b))==0){r.status[b]=r.fault[b];continue;}ItemStack s=r.slots.get(b);if(Hardware.state(s)!=ServerSpec.READY){r.status[b]=ComputeEngine.INCOMPLETE;continue;}UUID id=serverId(s);if(!seen.add(id)){r.status[b]=ComputeEngine.INCOMPATIBLE;continue;}if(!r.networkConnected(b)){d.networkState(r,b,false);continue;}int[] p=ThermalRuntime.entry(r,b).functional;int net=online&&r.switchOnline?r.patchLimit(b):0;
                d.networkState(r,b,net>0&&PhysicalNetwork.hasWanRoute(w,id));nodes.add(new TaskEngine.Node(id,ri,net,p,d.poolId(owner,id),Hardware.chassis(s)));refs.add(new Ref(r,b));}}
        Set<Integer> excluded=new HashSet<>();TaskEngine.Plan plan;
        if(jobs.stream().anyMatch(TaskData.Job::failoverPending)){
            Set<Integer> unavailable=new HashSet<>();
            for(int i=0;i<nodes.size();i++)if(!refs.get(i).rack.energy.closed()||!refs.get(i).rack.switchOnline)unavailable.add(i);
            d.recoverFailover(w,jobs,nodes,caps,online?Integer.MAX_VALUE:0,unavailable);
        }
        BandwidthEngine.Result admitted=PhysicalNetwork.bandwidth(w);
        Set<Integer> networkBlocked=new HashSet<>();for(TaskData.Job j:jobs)if(j.enabled){
            boolean ok=NetworkAdmission.served(admitted,j.terms.getUniqueId("Key"),j.bindings);
            if(!ok||j.failoverPending())networkBlocked.add(j.id);d.routeState(j,ok);
        }
        while(true){plan=d.plan(anchor,nodes,jobs,caps,online?Integer.MAX_VALUE:0,excluded,networkBlocked);boolean repeat=false;for(int i:plan.overload)if(excluded.add(i)){Ref f=refs.get(i);trip(f.rack,f.bay,11,d);repeat=true;}if(repeat)continue;
            PowerEngine.Preview budget=new PowerEngine.Preview();
            for(int i=0;i<nodes.size();i++)if(!excluded.contains(i)){
                Ref f=refs.get(i);if((f.rack.enabledMask&(1<<f.bay))==0||!f.rack.energy.closed()){excluded.add(i);repeat=true;continue;}
                if(ODC.requireEnergy&&!budget.use(f.rack.energy.budget(),plan.power[i])){
                    f.rack.energy.tripGrid();if((f.rack.enabledMask&(1<<f.bay))!=0)trip(f.rack,f.bay,6,d);
                    excluded.add(i);repeat=true;
                }
            }
            if(repeat){online=cs.stream().anyMatch(Tiles.Computer::operational);for(int ri=0;ri<racks.size();ri++)caps[ri]=racks.get(ri).switchOnline?Hardware.switchMbps(racks.get(ri).switchTier()):0;}
            if(!repeat)break;}
        // All allocations committed only after power reservation was validated.
        boolean paid=true;for(int i=0;i<nodes.size();i++)if(!excluded.contains(i)){Ref f=refs.get(i);Tiles.Rack r=f.rack;int b=f.bay;if((r.enabledMask&(1<<b))==0||!ThermalRuntime.reserve(r,b,plan.power[i],plan.dcWatts[i])){if((r.enabledMask&(1<<b))!=0)trip(r,b,6,d);paid=false;continue;}r.poweredMask|=1<<b;r.lastPower+=plan.power[i];r.cpuUsed[b]=plan.cpu[i];r.diskUsed[b]=plan.disk[i];r.gpuUsed[b]=plan.gpu[i];r.thermal[b].audioLoad=r.thermal[b].audioProfile.load(plan.usedCores[i],plan.gpu[i]);r.ramUsed[b]=plan.ram[i];BandwidthEngine.Usage nu=admitted.devices.get(nodes.get(i).id);r.netUsed[b]=nu==null?0:NetworkAdmission.floor(nu.served);r.powerUsed[b]=plan.power[i];r.status[b]=!online?ComputeEngine.NO_CONTROLLER:!r.switchOnline||r.portOf(b)<0||!PhysicalNetwork.hasWanRoute(w,nodes.get(i).id)?ComputeEngine.NO_NETWORK:ComputeEngine.IDLE;}
        // A disconnected server may remain powered, but must never enter a compute pool.
        for(Tiles.Rack r:racks)for(int b=0;b<r.capacity();b++)if(r.isServer(b)&&!r.networkConnected(b)&&(r.enabledMask&(1<<b))!=0&&(r.poweredMask&(1<<b))==0&&r.status[b]==0){
            powerIdle(r,b,d,ComputeEngine.NO_NETWORK);
        }
        final TaskEngine.Plan finalPlan=plan;final boolean initialPaid=paid;
        final UUID finalAnchor=anchor;final int serverCount=servers;
        settlement.add(()->{
            boolean controller=cs.stream().anyMatch(Tiles.Computer::operational);
            boolean complete=initialPaid;
            for(int i=0;i<refs.size();i++){Ref f=refs.get(i);if(!excluded.contains(i)&&(f.rack.poweredMask&(1<<f.bay))==0){excluded.add(i);complete=false;}}
            int switching=0;Map<PowerGrid.Domain,Long> displayLoads=new IdentityHashMap<>();
            for(int ri=0;ri<racks.size();ri++){Tiles.Rack rack=racks.get(ri);caps[ri]=rack.switchOnline?Hardware.switchMbps(rack.switchTier()):0;switching=add(switching,caps[ri]);PowerGrid.addDisplayLoad(displayLoads,rack,rack.lastPower);}
            for(Tiles.Owned tile:devices)if(tile instanceof Tiles.Powered&&((Tiles.Powered)tile).operational())PowerGrid.addDisplayLoad(displayLoads,tile,((Tiles.Powered)tile).idlePower());
            int actualPower=(int)Math.min(Integer.MAX_VALUE,PowerGrid.displayTotal(displayLoads));
            if(finalAnchor!=null){
                TaskConsole.Domain live=new TaskConsole.Domain(nodes,caps,controller?Integer.MAX_VALUE:0,excluded,w.getTotalWorldTime(),w);
                if(complete&&controller)live.plan=finalPlan;
                d.domains.put(finalAnchor,live);
            }
            int active=0,hash=0,used=0;
            BandwidthEngine.Result current=PhysicalNetwork.bandwidth(w);
            for(TaskData.Job j:jobs){
                TaskEngine.Result result=finalPlan.tasks.get(j.id);if(result==null||j.failoverPending())continue;
                // A failed reservation on an unrelated host must not invalidate this job.
                boolean funded=controller&&j.enabled&&NetworkAdmission.served(current,j.terms.getUniqueId("Key"),j.bindings);
                for(TaskEngine.Slice slice:result.slices){Ref host=refs.get(slice.node);if(excluded.contains(slice.node)||!host.rack.thermal[host.bay].wearPaid||!host.rack.switchOnline||(host.rack.poweredMask&(1<<host.bay))==0||ODC.requireEnergy&&!host.rack.energy.funded())funded=false;}
                if(j.enabled)d.resourceState(j,!funded||result.work<=0||!result.full);
                if(!funded)continue;
                j.work=result.work;j.usedCPU=result.cpu;j.usedGPU=result.gpus;j.usedRAM=result.ram;j.usedDisk=result.disk;j.usedNet=result.net;j.full=result.full;
                if(result.work<=0)continue;
                d.account(j,result);if(j.type<9)hash=add(hash,result.work);used=add(used,(result.net+9)/10);
                for(TaskEngine.Slice slice:result.slices){Ref f=refs.get(slice.node);f.rack.activeJobs.computeIfAbsent(f.bay,k->new ArrayList<>()).add(j.id);f.rack.runningMask|=1<<f.bay;f.rack.work[f.bay]+=slice.work;f.rack.status[f.bay]=result.full?ComputeEngine.RUNNING:ComputeEngine.THROTTLED;active++;}
            }
            for(Tiles.Computer c:cs){NetworkMonitor mon=PhysicalNetwork.monitor(w,c.getPos());c.racks=racks.size();c.servers=serverCount;c.uplink=NetworkAdmission.floor(mon.wan+mon.ingressFree);c.switching=switching;c.networkUsed=NetworkAdmission.floor(mon.wan);c.clusterPower=actualPower;c.miningStats=new int[]{jobs.size(),active,hash,used,0,0};}
            d.markDirty();if(controller&&complete)offline.capture(w,finalAnchor,owner,positions,devices,racks,nodes,refs,excluded,caps,0);
        });
    }
}
