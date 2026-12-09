package odc;
import static odc.EventJournal.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Window-local draft. Only the authoritative scheduler and wallet can commit work. */
final class TaskConsole {
    static final UUID NONE=new UUID(0,0);
    int revision,section,type=-1,physicalOffset;
    UUID selected=NONE,draftPool=NONE,expanded=NONE;
    boolean assigning;
    final EnumMap<PoolResources.Kind,Integer> hardwareOffsets=new EnumMap<>(PoolResources.Kind.class);
    static UUID hardwarePage(PoolResources.Kind kind){return rowId("hardware-page:"+kind.name());}
    final List<PoolResources.Binding> draft=new ArrayList<>();
    static final int PHYSICAL_WINDOW=128;
    String commitError="",contractError="";
    static final class Domain {
        final List<TaskEngine.Node> nodes;final int[] caps;final int wan;final Set<Integer> excluded;final long tick;final net.minecraft.world.World world;TaskEngine.Plan plan;
        Domain(List<TaskEngine.Node> n,int[] c,int w,Set<Integer> e,long t,net.minecraft.world.World world){nodes=n;caps=c;wan=w;excluded=e;tick=t;this.world=world;}
    }
    static TaskData.Job find(List<TaskData.Job> jobs,UUID id){
        for(TaskData.Job j:jobs)if(j.terms.getUniqueId("Key").equals(id))return j;
        return null;
    }
    static UUID rowId(String key){return UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    Domain live(PanelMenu m,TaskData d,UUID anchor){
        Domain domain=d.domains.get(anchor);
        if(domain==null||m.player.world.getTotalWorldTime()-domain.tick>20)return null;
        // The scheduler snapshot can be up to one second old. Filter against current LAN membership.
        Set<UUID> connected=new HashSet<>();for(Menus.Target t:DataOSView.servers(m.tile))connected.add(ClusterScheduler.serverId(t.item));
        List<TaskEngine.Node> nodes=new ArrayList<>();Set<Integer> excluded=new HashSet<>();
        for(int i=0;i<domain.nodes.size();i++){TaskEngine.Node n=domain.nodes.get(i);if(!connected.contains(n.id))continue;if(domain.excluded.contains(i))excluded.add(nodes.size());nodes.add(n);}
        if(nodes.size()==domain.nodes.size())return domain;
        return new Domain(nodes,domain.caps,domain.wan,excluded,domain.tick,domain.world);
    }
    void reset(int next){section=next;assigning=false;type=-1;selected=NONE;draftPool=NONE;expanded=NONE;physicalOffset=0;hardwareOffsets.clear();draft.clear();commitError="";contractError="";}
    void openDraft(UUID pool,TaskData.Job j){draftPool=pool;assigning=true;expanded=NONE;physicalOffset=0;hardwareOffsets.clear();draft.clear();if(j!=null)draft.addAll(j.bindings);commitError="";}
    void openAcceptedContract(TaskData.Job job){
        section=0;selected=job.terms.getUniqueId("Key");type=job.type;
        contractError="";openDraft(job.pool,job);
    }
    FixedResources.Ledger ledger(TaskData d,Domain domain,TaskData.Job current){FixedResources.Ledger l=new FixedResources.Ledger(domain.nodes,domain.caps,domain.wan,domain.excluded,d.reservingJobs(),current);NetworkAdmission.Quote q=PhysicalNetwork.quote(domain.world,current);l.networkRoom=(server,draft)->{Map<UUID,Integer> requested=new TreeMap<>();for(PoolResources.Device dev:l.links){int amount=draft.getOrDefault(dev.key(),0);if(amount>0)requested.merge(dev.server,amount,Integer::sum);}return q.additional(server,requested);};l.networkFit=bs->q.failure(NetworkAdmission.amounts(bs)).isEmpty();return l;}
    TaskEngine.Task candidate(TaskData d,TaskData.Job current){TaskEngine.Task t=new TaskEngine.Task(current==null?d.next:current.id,type);t.pool=draftPool;t.enabled=true;t.auto=false;if(current!=null)t.base=current.base;t.bindings.addAll(locked(current)?current.bindings:draft);return t;}
    boolean draftEditable(Domain domain,TaskData.Job j,long now){return TaskActions.draftEditable(domain!=null,canEdit(j,now),locked(j));}
    boolean locked(TaskData.Job j){return j!=null&&!j.allocationReset()&&j.terms.hasKey("Start")&&j.terms.getBoolean("Fixed");}
    Map<String,List<PoolResources.Device>> families(FixedResources.Ledger l){Map<String,List<PoolResources.Device>> result=new TreeMap<>();for(PoolResources.Device device:l.devices.values())if(!PoolResources.groupedHardware(device.kind)&&draftPool.equals(l.nodes.get(l.index.get(device.server)).pool))result.computeIfAbsent(device.family(),k->new ArrayList<>()).add(device);return result;}
    Map<String,List<PoolResources.Device>> hardware(FixedResources.Ledger l,PoolResources.Kind kind){
        List<PoolResources.Device> devices=new ArrayList<>();
        for(PoolResources.Device device:l.devices.values())
            if(device.kind==kind&&draftPool.equals(l.nodes.get(l.index.get(device.server)).pool))devices.add(device);
        return PoolResources.hardwareGroups(devices,kind);
    }
    String restrictions(TaskData.Job j){
        if(j==null)return "";
        Map<String,Integer> old=FixedResources.amounts(j.bindings),next=FixedResources.amounts(draft);
        if(j.terms.getBoolean("Single")&&FixedResources.hosts(draft).size()!=1)return "single";
        if(j.terms.hasKey("Start")&&!j.allocationReset()){
            if(j.terms.getBoolean("Fixed")&&!old.equals(next))return "fixed";
            if(j.terms.getBoolean("Pinned")&&!FixedResources.hosts(draft).equals(FixedResources.hosts(j.bindings)))return "pinned";
            for(PoolResources.Binding b:j.bindings)if(b.storage()&&next.getOrDefault(FixedResources.key(b),0)<old.get(FixedResources.key(b)))return "retained";
        }
        return "";
    }
    boolean canEdit(TaskData.Job j,long now){return j==null||!j.enabled||Workload.contract(j.type)&&!locked(j)||j.periodic()&&j.notice>0&&now>=j.notice;}
    boolean physicalCurrent(PanelMenu m,TaskData d,Domain domain){
        Network.Domain topology=Network.scan(m.tile.getWorld(),m.tile.getPos());if(topology==null)return false;boolean online=false;
        for(Tiles.Owned device:topology.devices)if(Objects.equals(device.owner,m.tile.owner)){if(device instanceof Tiles.Computer){Tiles.Computer c=(Tiles.Computer)device;if(c.online&&c.energy.fed())online=true;}}
        if(!online)return false;
        Map<UUID,Menus.Target> live=new HashMap<>();for(Menus.Target target:DataOSView.servers(m.tile))live.put(ClusterScheduler.serverId(target.item),target);
        for(PoolResources.Binding b:draft){Menus.Target t=live.get(b.server);Integer i=null;for(int k=0;k<domain.nodes.size();k++)if(domain.nodes.get(k).id.equals(b.server)){i=k;break;}
            if(t==null||i==null||!t.rack.allows(m.player)||!t.rack.energy.fed()||(t.rack.enabledMask&(1<<t.bay))==0||!Arrays.equals(Hardware.operationalSpec(t.item),domain.nodes.get(i).parts)||!draftPool.equals(d.poolId(m.tile.owner,b.server)))return false;
            if(b.kind==PoolResources.Kind.NETWORK&&(!t.rack.switchOnline||t.rack.portOf(t.bay)<0||t.rack.patchLimit(t.bay)!=domain.nodes.get(i).net||Hardware.switchMbps(t.rack.switchTier())!=domain.caps[domain.nodes.get(i).rack]))return false;
        }return true;
    }
    NBTTagCompound marketRow(TaskData d,UUID owner,int sec,UUID key){
        if(owner==null||sec!=2&&sec!=5||NONE.equals(key))return null;
        NBTTagList rows=ContractMarket.list(d.market.owner(owner),sec==2?"Offers":"History");
        for(int i=0;i<rows.tagCount();i++){NBTTagCompound r=rows.getCompoundTagAt(i);if(key.equals(r.getUniqueId("Key")))return r;}return null;
    }
    boolean visibleJob(TaskData.Job j){return j!=null&&(section==0||section==3&&Workload.contract(j.type)||section==4&&j.periodic());}
    boolean catalog(int t){return selected.equals(NONE)&&((section==1&&t>=0&&t<9)||(section==4&&t>=21&&t<Workload.count()));}
    boolean selectionExists(TaskData d,UUID owner,List<TaskData.Job> jobs,long now){
        if(type<0||type>=Workload.count())return false;
        if(catalog(type))return true;
        TaskData.Job j=find(jobs,selected);
        if(visibleJob(j))return j.type==type&&!j.terms.hasKey("End")&&!j.terms.getBoolean("Finished")&&(j.terms.getLong("Deadline")==0||now<j.terms.getLong("Deadline"));
        NBTTagCompound r=marketRow(d,owner,section,selected);
        return r!=null&&r.getInteger("Type")==type&&(section!=2||now<r.getLong("Expires"));
    }
    int actionMask(PanelMenu m,TaskData d,List<TaskData.Job> jobs,long now){
        if(assigning)return 0;
        UUID center=d.financialCenter((Tiles.Computer)m.tile);
        if(center==null)return 0;
        TaskData.Job j=find(jobs,selected);boolean live=visibleJob(j);
        if(live&&!center.equals(d.finance().store.binding(EconomyStore.member("task",j.terms.getUniqueId("Key")))))return 0;
        NBTTagCompound offer=marketRow(d,d.marketScope((Tiles.Computer)m.tile),2,selected);
        boolean affordable=jobs.size()<256&&offer!=null&&offer.getLong("Fee")<=d.wallet(ClusterScheduler.key((Tiles.Computer)m.tile))[0];
        int mask=TaskActions.mask(((Tiles.Computer)m.tile).online&&m.tile.allows(m.player),section,selectionExists(d,d.marketScope((Tiles.Computer)m.tile),jobs,now),live,live&&j.enabled,live&&j.periodic(),live&&Workload.contract(j.type)&&ContractMarket.continuous(j.terms),live?j.notice:0,now,affordable);
        return live&&!canEdit(j,now)?mask&~(1<<3):mask;
    }
    String validate(TaskData d,Domain domain,List<TaskData.Job> jobs,TaskData.Job j,long now){
        if(!assigning||type<0||domain==null||!canEdit(j,now))return "offline";
        if(j==null&&(!selected.equals(NONE)||Workload.contract(type)||jobs.size()>=256))return "selection";
        String restricted=restrictions(j);if(!restricted.isEmpty())return restricted;
        if(!networkFailure(domain,j).isEmpty())return "bandwidth";
        FixedResources.Evaluation e=FixedResources.evaluate(candidate(d,j),ledger(d,domain,j),!locked(j));
        return e.error;
    }
    String networkFailure(Domain domain,TaskData.Job j){if(domain==null)return "";return PhysicalNetwork.quote(domain.world,j).failure(NetworkAdmission.amounts(locked(j)?j.bindings:draft));}
    /** Non-mutating admission of the exact committed plan. Pools isolate host
     * resources but are not independent electrical or WAN capacity domains. */
    private String admission(PanelMenu menu,TaskData data,Domain domain,List<TaskData.Job> localJobs,TaskData.Job current,TaskEngine.Task proposed,UUID key,FixedResources.Evaluation accepted){
        if(!accepted.error.isEmpty())return accepted.error;
        proposed.bindings.clear();proposed.bindings.addAll(accepted.committed);
        NetworkAdmission.Quote quote=PhysicalNetwork.quote(domain.world,current);
        BandwidthEngine.Result nextNetwork=quote.committed(key,proposed.bindings);
        if(!quote.preserves(nextNetwork)||!NetworkAdmission.served(nextNetwork,key,proposed.bindings))return "bandwidth";
        List<TaskEngine.Task> before=new ArrayList<>(data.reservingJobs()),after=new ArrayList<>(before);
        after.remove(current);after.add(proposed);
        Set<Integer> local=new HashSet<>(),oldBlocked=new HashSet<>(),newBlocked=new HashSet<>();
        for(TaskData.Job j:localJobs){
            if(j==current||j.terms.hasKey("End")||j.terms.getBoolean("Finished"))continue;
            local.add(j.id);
            UUID id=j.terms.getUniqueId("Key");
            if(j.failoverPending()||!NetworkAdmission.served(quote.baseline,id,j.bindings))oldBlocked.add(j.id);
            if(j.failoverPending()||!NetworkAdmission.served(nextNetwork,id,j.bindings))newBlocked.add(j.id);
        }
        // Exclude the edited job from the baseline comparison; its existing
        // physical reservations still occupy capacity for every other task.
        TaskEngine.Plan oldPlan=FixedResources.plan(domain.nodes,before,local,domain.caps,domain.wan,domain.excluded,oldBlocked);
        local.add(proposed.id);
        TaskEngine.Plan newPlan=FixedResources.plan(domain.nodes,after,local,domain.caps,domain.wan,domain.excluded,newBlocked);
        TaskEngine.Result candidate=newPlan.tasks.get(proposed.id);
        if(candidate==null||!candidate.full||candidate.units<accepted.result.units)return "unavailable";
        for(TaskData.Job j:localJobs)if(j!=current&&j.enabled){
            TaskEngine.Result result=newPlan.tasks.get(j.id);
            if(!FixedResources.preserves(oldPlan.tasks.get(j.id),result))return "existing_service";
            if(j.periodic()&&j.promised>0&&!j.failoverPending()&&
                (result==null||!result.full||result.units<j.promised||!result.machines.containsAll(j.machines)))return "existing_service";
        }
        for(int i:newPlan.overload)if(!oldPlan.overload.contains(i)||candidate.machines.contains(domain.nodes.get(i).id))return "power_capacity";
        if(!ODC.requireEnergy)return "";
        Map<UUID,Menus.Target> targets=new HashMap<>();
        for(Menus.Target t:DataOSView.servers(menu.tile))targets.put(ClusterScheduler.serverId(t.item),t);
        Map<PowerGrid.Domain,Long> changes=new IdentityHashMap<>();
        for(int i=0;i<domain.nodes.size();i++){
            if(domain.excluded.contains(i))continue;
            Menus.Target target=targets.get(domain.nodes.get(i).id);
            if(target==null){if(candidate.machines.contains(domain.nodes.get(i).id))return "unavailable";continue;}
            PowerGrid.Domain grid=target.rack.energy.domain();
            if(grid==null||grid.state!=GridProtection.ON){if(candidate.machines.contains(domain.nodes.get(i).id))return "power_capacity";continue;}
            // The current budget already includes idle devices and other LANs.
            // Replace this LAN's measured server loads with the prospective plan.
            long delta=(long)newPlan.power[i]-target.rack.powerUsed[target.bay];
            changes.merge(grid,delta,Long::sum);
        }
        for(Map.Entry<PowerGrid.Domain,Long> e:changes.entrySet())if(e.getValue()>0){
            PowerEngine.Budget budget=e.getKey().budget;
            long total=budget.nominalWatts()+e.getValue();
            int peak=PowerEngine.ONE+100*Infrastructure.current().power.fluctuationPercent;
            if(PowerEngine.scale(total,peak)>budget.capacityWatts)return "power_capacity";
        }
        return "";
    }
    void command(PanelMenu m,TaskData d,TaskCommand cmd){
        UUID wallet=ClusterScheduler.key((Tiles.Computer)m.tile);
        if(!m.tile.allows(m.player))return;
        UUID center=d.financialCenter((Tiles.Computer)m.tile),owner=center==null?wallet:center;
        List<TaskData.Job> jobs=DataOSView.jobs(m.tile,d);TaskData.Job j=find(jobs,cmd.key),current=find(jobs,selected);
        Domain domain=live(m,d,wallet);long now=d.now();commitError="";contractError="";
        if(cmd.op==11){
            boolean poolValid=DataOSView.hasPool(m.tile,d,cmd.key);
            if(cmd.value==2){
                NBTTagCompound offer=marketRow(d,owner,section,selected);
                boolean valid=section==2&&!assigning&&offer!=null&&type==offer.getInteger("Type")&&now<offer.getLong("Expires");
                boolean duplicate=!NONE.equals(selected)&&d.accepted(selected);
                contractError=TaskActions.contractError(((Tiles.Computer)m.tile).online,poolValid,valid,center!=null,
                    jobs.size()<256,offer!=null&&offer.getLong("Fee")>=0&&offer.getLong("Fee")<=d.wallet(wallet)[0],duplicate);
                if(!contractError.isEmpty())return;
                if(!TaskActions.has(actionMask(m,d,jobs,now),2)){contractError="rejected";return;}
                TaskData.Job accepted=d.market.acceptJob(d,owner,wallet,selected,now,cmd.key,DataOSView.poolName(m.tile,d,cmd.key),center);
                if(accepted!=null)openAcceptedContract(accepted);
                else contractError="rejected";
                return;
            }
            if(!poolValid||cmd.value!=3||!TaskActions.has(actionMask(m,d,jobs,now),3))return;
            if(Workload.contract(type)||!selected.equals(NONE))return;openDraft(cmd.key,null);return;
        }
        if(cmd.op==16){
            if(!assigning||domain==null||!selected.equals(cmd.key)||!selectionExists(d,owner,jobs,now)||!draftEditable(domain,current,now))return;
            PhysicalNetwork.refreshRouting(m.player.world);
            boolean started=current!=null&&!current.allocationReset()&&current.terms.hasKey("Start");
            Set<UUID> pinned=started&&current.terms.getBoolean("Pinned")?FixedResources.hosts(current.bindings):null;
            List<PoolResources.Binding> retained=new ArrayList<>();
            if(started)for(PoolResources.Binding b:current.bindings)if(b.storage())retained.add(b);
            List<PoolResources.Binding> proposed=MaxResourceAllocator.allocate(candidate(d,current),ledger(d,domain,current),current!=null&&current.terms.getBoolean("Single"),pinned,retained);
            if(proposed.isEmpty()){commitError="local requirements";return;}
            List<PoolResources.Binding> previous=new ArrayList<>(draft);
            draft.clear();draft.addAll(proposed);
            String error=validate(d,domain,jobs,current,now);
            if(error.isEmpty()&&!physicalCurrent(m,d,domain))error="unavailable";
            if(!error.isEmpty()){draft.clear();draft.addAll(previous);commitError=error;}
            return;
        }
        if(cmd.op>=12&&cmd.op<=15){
            if(!assigning||domain==null||!selectionExists(d,owner,jobs,now)||!canEdit(current,now))return;
            FixedResources.Ledger l=ledger(d,domain,current);Map<String,List<PoolResources.Device>> fs=families(l);
            if(cmd.op==13){expanded=NONE;physicalOffset=0;for(String family:fs.keySet())if(rowId(family).equals(cmd.key)){expanded=cmd.key;break;}return;}
            if(cmd.op==14){
                for(PoolResources.Kind kind:new PoolResources.Kind[]{PoolResources.Kind.CPU,PoolResources.Kind.GPU})
                    if(hardwarePage(kind).equals(cmd.key)){hardwareOffsets.put(kind,Math.max(0,cmd.value));return;}
                if(expanded.equals(cmd.key))physicalOffset=Math.max(0,cmd.value);return;
            }
            if(locked(current))return;
            if(cmd.op==15){boolean retain=current!=null&&current.terms.hasKey("Start");draft.removeIf(b->!retain||!b.storage());return;}
            if(cmd.value<0)return;
            for(PoolResources.Kind kind:new PoolResources.Kind[]{PoolResources.Kind.CPU,PoolResources.Kind.GPU})
                for(Map.Entry<String,List<PoolResources.Device>> entry:hardware(l,kind).entrySet())
                    if(rowId(entry.getKey()).equals(cmd.key)){
                        if(!l.adjust(draftPool,entry.getValue(),draft,cmd.value))commitError="unavailable";
                        return;
                    }
            for(Map.Entry<String,List<PoolResources.Device>> entry:fs.entrySet()){
                if(rowId(entry.getKey()).equals(cmd.key)){if(!l.adjust(draftPool,entry.getValue(),draft,cmd.value))commitError="unavailable";return;}
                if(expanded.equals(rowId(entry.getKey())))for(PoolResources.Device device:entry.getValue())if(rowId(device.key()).equals(cmd.key)){if(!l.adjust(draftPool,Collections.singletonList(device),draft,cmd.value))commitError="unavailable";return;}
            }return;
        }
        if(cmd.op==6){
            if(center==null){commitError="finance";return;}
            if(!selected.equals(cmd.key)||!selectionExists(d,owner,jobs,now))return;
            if(current!=null){d.settle(current,now);if(current.terms.hasKey("End"))return;}
            PhysicalNetwork.refreshRouting(m.player.world);String error=validate(d,domain,jobs,current,now);if(!error.isEmpty()){commitError=error;if(current!=null)d.jobEvent(current,Level.WARNING,error.equals("bandwidth")?Category.NETWORK:Category.RESOURCE,"allocation_rejected","Resource allocation rejected: "+error);else if(error.equals("bandwidth"))d.record(owner,wallet,wallet,Level.WARNING,Category.NETWORK,Target.NONE,"allocation_rejected","Network bandwidth insufficient",-1,0);return;}
            if(center==null){commitError="finance";return;}
            if(!physicalCurrent(m,d,domain)){commitError="topology";return;}
            TaskEngine.Task proposed=candidate(d,current);
            FixedResources.Evaluation accepted=FixedResources.evaluate(proposed,ledger(d,domain,current),!locked(current));
            UUID taskKey=current==null?UUID.randomUUID():current.terms.getUniqueId("Key");
            String admissionError=admission(m,d,domain,jobs,current,proposed,taskKey,accepted);
            if(!admissionError.isEmpty()){commitError=admissionError;return;}
            if(current==null){current=new TaskData.Job(d.next,type,wallet,owner);current.terms.setUniqueId("Key",taskKey);current.pool=draftPool;current.poolLabel=DataOSView.poolName(m.tile,d,draftPool);if(!d.financialJob(current,center)){commitError="finance";return;}d.next++;d.jobs.add(current);}
            else if(!d.financialJob(current,center)){commitError="finance";return;}
            current.bindings.clear();current.bindings.addAll(accepted.committed);current.auto=false;current.strict=false;current.manual.clear();current.retained.clear();current.unitLimit=Integer.MAX_VALUE;current.terms.removeTag("AllocationReset");TaskData.clearFailover(current);current.allocationVersion=ODC.VERSION;current.balanceChecksum=BalanceCatalog.current().data.checksum;
            d.jobEvent(current,Level.SUCCESS,Category.RESOURCE,"resources_assigned","Physical reservations committed");d.jobEvent(current,Level.SUCCESS,Category.TASK,current.enabled?"task_reconfigured":"task_started",current.enabled?"Task resources updated":"Task started");if(current.notice>0)d.jobEvent(current,Level.INFO,Category.TASK,"maintenance_finished","Maintenance ended");current.enabled=true;current.notice=0;current.cachedRate=0;current.lastAccounting=now;current.promised=0;current.machines=Collections.emptySet();current.terms.setBoolean("Fault",false);
            d.checkpoint(current);selected=current.terms.getUniqueId("Key");assigning=false;section=0;draft.clear();d.markDirty();return;
        }
        if(cmd.op<0||cmd.op>10||cmd.op==2||cmd.op==4||cmd.op==5)return;
        if(cmd.op==3||cmd.op>=7){
            if(center==null)return;
            if(j!=null&&!center.equals(d.finance().store.binding(EconomyStore.member("task",j.terms.getUniqueId("Key")))))return;
            if(!TaskActions.authorized(selected,cmd.key,actionMask(m,d,jobs,now),cmd.op))return;
            if(j!=null){d.settle(j,now);if(!TaskActions.has(actionMask(m,d,jobs,now),cmd.op))return;}
        }
        switch(cmd.op){
        case 0: if(cmd.value>=0&&cmd.value<6)reset(cmd.value);break;
        case 1: reset(section);if(visibleJob(j)&&j.type==cmd.value){selected=cmd.key;type=j.type;}
            else if(cmd.key.equals(NONE)&&catalog(cmd.value))type=cmd.value;
            else {NBTTagCompound r=marketRow(d,owner,section,cmd.key);if(r!=null&&r.getInteger("Type")==cmd.value){selected=cmd.key;type=cmd.value;}}
            if(!selectionExists(d,owner,jobs,now))reset(section);break;
        case 3: if(j!=null&&canEdit(j,now)&&j.pool!=null)openDraft(j.pool,j);break;
        case 8: if(j!=null&&j.enabled&&j.periodic()&&j.notice==0){j.notice=Math.max(1,now+BalanceEconomy.current().serviceNotice);d.jobEvent(j,Level.INFO,Category.TASK,"maintenance_started","Maintenance notice announced");}break;
        case 9: if(j!=null&&now<j.notice){j.notice=0;d.jobEvent(j,Level.INFO,Category.TASK,"maintenance_cancelled","Maintenance notice cancelled");}break;
        case 10: if(j!=null){d.market.end(d,j,"cancelled",j.terms.getLong("FailurePenalty")/2);reset(section);}break;
        case 7: if(j!=null&&j.enabled&&(!j.periodic()||j.notice>0&&now>=j.notice)&&(!Workload.contract(j.type)||!ContractMarket.continuous(j.terms))){d.jobEvent(j,Level.INFO,Category.TASK,"task_paused","Task paused");d.jobEvent(j,Level.INFO,Category.RESOURCE,"compute_released","Compute reservations released; storage retained");if(j.notice>0)d.jobEvent(j,Level.INFO,Category.TASK,"maintenance_finished","Maintenance stop completed");j.enabled=false;j.cachedRate=0;j.machines=Collections.emptySet();j.notice=0;TaskData.clearPendingFailover(j);}break;
        }
        if(j!=null&&(cmd.op==7||cmd.op==8||cmd.op==9))d.checkpoint(j);
        d.markDirty();
    }
    static NBTTagCompound deviceRow(PoolResources.Device d,UUID id,int amount,int max){NBTTagCompound r=new NBTTagCompound();r.setUniqueId("Key",id);r.setString("Kind",d.kind.name());r.setInteger("Model",d.model);r.setInteger("Speed",d.speed);r.setInteger("VRAM",d.vram);r.setInteger("Amount",amount);r.setInteger("Max",max);return r;}
    void hardwareView(NBTTagCompound out,FixedResources.Ledger l,Map<String,Integer> chosen,Map<UUID,String> names,Map<UUID,Integer> serverOrder,PoolResources.Kind kind){
        List<Map.Entry<String,List<PoolResources.Device>>> groups=new ArrayList<>(hardware(l,kind).entrySet());
        groups.sort(Comparator.comparingInt((Map.Entry<String,List<PoolResources.Device>> e)->serverOrder.getOrDefault(e.getValue().get(0).server,Integer.MAX_VALUE))
            .thenComparing(e->e.getValue().get(0).server.toString()).thenComparingInt(e->e.getValue().get(0).slot));
        String prefix=kind.name()+"Hardware";
        int start=Math.min(hardwareOffsets.getOrDefault(kind,0),Math.max(0,groups.size()-1));
        NBTTagList page=new NBTTagList();out.setTag(prefix,page);out.setInteger(prefix+"Count",groups.size());out.setInteger(prefix+"Start",start);
        for(int i=start;i<Math.min(groups.size(),start+PHYSICAL_WINDOW);i++){
            Map.Entry<String,List<PoolResources.Device>> group=groups.get(i);
            List<PoolResources.Device> devices=group.getValue();PoolResources.Device dev=devices.get(0);
            int amount=0;for(PoolResources.Device unit:devices)amount+=chosen.getOrDefault(unit.key(),0);
            NBTTagCompound row=deviceRow(dev,rowId(group.getKey()),amount,l.max(draftPool,devices,draft));
            row.setString("Host",names.getOrDefault(dev.server,dev.server.toString().substring(0,8)));
            row.setInteger("Slot",dev.slot);row.setInteger("Capacity",devices.size());page.appendTag(row);
        }
    }
    void draftView(NBTTagCompound out,PanelMenu m,TaskData d,Domain domain,List<TaskData.Job> jobs,TaskData.Job current,long now){
        NBTTagList rows=new NBTTagList(),physical=new NBTTagList();out.setTag("Rows",rows);out.setTag("Physical",physical);out.setUniqueId("Expanded",expanded);
        if(current!=null)out.setTag("Contract",current.terms.copy());
        int[] total=new int[PoolResources.Kind.values().length];for(PoolResources.Binding b:draft)total[b.kind.ordinal()]+=b.amount;out.setIntArray("Totals",total);
        if(domain==null){out.setString("Error","offline");return;}
        FixedResources.Ledger l=ledger(d,domain,current);Map<String,Integer> chosen=FixedResources.amounts(draft);Map<String,List<PoolResources.Device>> fs=families(l);
        Map<UUID,String> names=new HashMap<>();Map<UUID,Integer> serverOrder=new HashMap<>();
        List<Menus.Target> targets=DataOSView.servers(m.tile);for(int i=0;i<targets.size();i++){Menus.Target t=targets.get(i);UUID id=ClusterScheduler.serverId(t.item);names.put(id,"#"+i+" "+t.item.getDisplayName());serverOrder.put(id,i);}
        for(PoolResources.Kind kind:new PoolResources.Kind[]{PoolResources.Kind.CPU,PoolResources.Kind.GPU})hardwareView(out,l,chosen,names,serverOrder,kind);
        for(Map.Entry<String,List<PoolResources.Device>> entry:fs.entrySet()){
            List<PoolResources.Device> devices=entry.getValue();PoolResources.Device example=devices.get(0);UUID key=rowId(entry.getKey());int amount=0;for(PoolResources.Device device:devices)amount+=chosen.getOrDefault(device.key(),0);
            rows.appendTag(deviceRow(example,key,amount,l.max(draftPool,devices,draft)));
            if(!expanded.equals(key))continue;
            devices.sort(Comparator.comparing((PoolResources.Device x)->names.getOrDefault(x.server,x.server.toString())).thenComparingInt(x->x.slot).thenComparingInt(x->x.unit));
            int start=Math.min(Math.max(0,physicalOffset),Math.max(0,devices.size()-1));out.setInteger("PhysicalCount",devices.size());out.setInteger("PhysicalStart",start);
            for(int i=start;i<Math.min(devices.size(),start+PHYSICAL_WINDOW);i++){PoolResources.Device dev=devices.get(i);int n=chosen.getOrDefault(dev.key(),0);NBTTagCompound r=deviceRow(dev,rowId(dev.key()),n,n+l.free(dev,draftPool,chosen));r.setString("Host",names.getOrDefault(dev.server,dev.server.toString().substring(0,8)));r.setInteger("Slot",dev.slot);r.setInteger("Unit",dev.unit);if(dev.kind==PoolResources.Kind.NETWORK){r.setInteger("NIC",dev.capacity);r.setInteger("Held",l.held.getOrDefault(dev.key(),0));r.setInteger("Available",l.free(dev,draftPool,chosen));}physical.appendTag(r);}
        }
        FixedResources.Evaluation e=FixedResources.evaluate(candidate(d,current),l,!locked(current));TaskEngine.Result p=e.result;
        out.setInteger("CountUnits",p.units);out.setLong("Rate",p.rate);out.setInteger("CPU",p.cpu);out.setInteger("GPU",p.gpus);out.setInteger("RAM",p.ram);out.setInteger("Disk",p.disk);out.setInteger("Net",p.net);
        String error=validate(d,domain,jobs,current,now);out.setString("Error",commitError.isEmpty()?error:commitError);String networkError=networkFailure(domain,current);if(networkError.isEmpty()&&e.error.equals("local requirements")){Map<UUID,Integer> requested=NetworkAdmission.amounts(draft);int minimum=(candidate(d,current).net+9)/10;NetworkAdmission.Quote quote=PhysicalNetwork.quote(domain.world,current);for(UUID host:FixedResources.hosts(draft))if(requested.getOrDefault(host,0)<minimum){int have=requested.getOrDefault(host,0);int free=quote.additional(host,requested);if(have+free<minimum){Map<UUID,Integer> probe=new TreeMap<>(requested);probe.put(host,minimum);networkError=quote.failure(probe);if(!networkError.isEmpty())break;}else{networkError=host.toString().substring(0,8)+": NET "+have+" / "+minimum+" Mb/s (selected / required)";break;}}}if(!networkError.isEmpty())for(Map.Entry<UUID,String> host:names.entrySet())networkError=networkError.replace(host.getKey().toString().substring(0,8),host.getValue());out.setString("Diagnostic",networkError.isEmpty()?e.detail:networkError);out.setBoolean("DraftAvailable",draftEditable(domain,current,now));out.setBoolean("CanCommit",error.isEmpty());
    }
    NBTTagCompound snapshot(PanelMenu m,TaskData d){
        d.financialCenter((Tiles.Computer)m.tile);
        List<TaskData.Job> jobs=DataOSView.jobs(m.tile,d);long now=d.now();
        if(type>=0&&!selectionExists(d,d.marketScope((Tiles.Computer)m.tile),jobs,now)){
            String error=contractError;reset(section);contractError=error;revision++;
        }
        NBTTagCompound out=new NBTTagCompound();out.setInteger("Tab",2);out.setTag("Pools",DataOSView.poolRows(m.tile,d));out.setUniqueId("DraftPool",draftPool);out.setString("DraftPoolName",DataOSView.poolName(m.tile,d,draftPool));out.setInteger("Actions",actionMask(m,d,jobs,now));out.setInteger("Revision",revision);out.setLong("Balance",d.wallet(ClusterScheduler.key((Tiles.Computer)m.tile))[0]);out.setInteger("Section",section);out.setInteger("SelectedType",type);out.setUniqueId("Selected",selected);out.setBoolean("Assign",assigning);out.setString("ContractError",contractError);
        out.setBoolean("Online",((Tiles.Computer)m.tile).online);out.setLong("Now",d.now()/1000*1000);
        NBTTagList rows=new NBTTagList();
        UUID anchor=ClusterScheduler.key((Tiles.Computer)m.tile);Domain domain=live(m,d,anchor);
        if(assigning){draftView(out,m,d,domain,jobs,find(jobs,selected),now);out.setDouble("Factor",ContractMarket.factor(type));return out;}
        else if(section==2||section==5)rows=ContractMarket.list(d.market.owner(d.marketScope((Tiles.Computer)m.tile)),section==2?"Offers":"History").copy();
        else{
            if(section==1||section==4)for(int i=section==1?0:21;i<(section==1?9:38);i++){NBTTagCompound r=new NBTTagCompound();r.setInteger("Type",i);r.setUniqueId("Key",NONE);rows.appendTag(r);}
            for(TaskData.Job j:jobs)if(!j.terms.hasKey("End")&&!j.terms.getBoolean("Finished")&&visibleJob(j)){
                NBTTagCompound r=j.terms.copy();r.setInteger("Type",j.type);r.setInteger("Job",j.id);if(j.pool!=null){r.setUniqueId("Pool",j.pool);r.setString("PoolName",j.poolLabel);}r.setLong("Progress",j.progress);r.setBoolean("Enabled",j.enabled);r.setLong("Notice",j.notice);r.setLong("Rate",j.cachedRate);r.setLong("Elapsed",j.elapsed);r.setLong("PaymentInterval",j.paymentInterval);r.setInteger("CountUnits",j.promised);r.setInteger("CPU",j.usedCPU);r.setInteger("RAM",j.usedRAM);r.setInteger("GPU",j.usedGPU);r.setInteger("Disk",j.usedDisk);r.setInteger("Net",j.usedNet);r.setInteger("Hosts",FixedResources.hosts(j.bindings).size());if(selected.equals(j.terms.getUniqueId("Key"))){NBTTagList binds=TaskData.writeBindings(j.bindings);Map<UUID,String> labels=new HashMap<>();List<Menus.Target> hosts=DataOSView.servers(m.tile);for(int i=0;i<hosts.size();i++)labels.put(ClusterScheduler.serverId(hosts.get(i).item),"#"+i+" "+hosts.get(i).item.getDisplayName());for(int i=0;i<binds.tagCount();i++){NBTTagCompound b=binds.getCompoundTagAt(i);UUID host=b.getUniqueId("Server");b.setString("Host",labels.getOrDefault(host,host.toString().substring(0,8)));}r.setTag("Bindings",binds);}
                StringBuilder names=new StringBuilder();for(UUID id:FixedResources.hosts(j.bindings))names.append(id.toString().substring(0,8)).append(" ");r.setString("Machines",names.toString());StringBuilder hostKeys=new StringBuilder();for(UUID id:FixedResources.hosts(j.bindings))hostKeys.append(id.toString()).append(" ");r.setString("HostKeys",hostKeys.toString());
                for(int k=0;k<4;k++)r.setLong("Paid"+k,j.payments[k]);
                r.setLong("Penalty",TaskData.servicePenalty(j));rows.appendTag(r);}
        }
        out.setDouble("Factor",type<0?0:ContractMarket.factor(type));
        out.setTag("Rows",rows);return out;
    }
}
