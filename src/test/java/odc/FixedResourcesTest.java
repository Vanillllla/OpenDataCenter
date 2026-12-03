package odc;
import java.util.*;

/** Tests the production reservation engine, not the obsolete automatic allocator. */
public final class FixedResourcesTest {
    static int checks;static final UUID POOL=new UUID(0,9),OTHER=new UUID(0,10);
    static final int[] CAPS={1000,1000};static final Set<Integer> NONE=Collections.emptySet();
    static void check(boolean ok,String reason){checks++;if(!ok)throw new AssertionError(reason);}
    static TaskEngine.Node node(int id,int rack,UUID pool){int[] p=ServerSpecTest.minimal();p[ServerSpec.BOARD]=ServerSpecTest.model("SuperMacro X79");p[ServerSpec.CPU]=ServerSpecTest.model("InTroll Zeon 2670 v2");p[ServerSpec.PCIE]=ServerSpecTest.model("NoVideo Teslo M10");p[ServerSpec.PCIE+1]=ServerSpecTest.model("FakeTek G1000");return new TaskEngine.Node(new UUID(0,id),rack,1000,p,pool);}
    static PoolResources.Device device(TaskEngine.Node n,PoolResources.Kind kind,int unit){return PoolResources.catalog(n.id,n.parts).stream().filter(d->d.kind==kind&&d.unit==unit).findFirst().get();}
    static void add(TaskEngine.Task j,TaskEngine.Node n,PoolResources.Kind k,int unit,int amount){j.bindings.add(FixedResources.binding(device(n,k,unit),amount));}
    static TaskEngine.Task mining(int id,TaskEngine.Node n,int core,int gpu){TaskEngine.Task j=new TaskEngine.Task(id,1);j.pool=n.pool;j.enabled=true;add(j,n,PoolResources.Kind.CPU,core,1);add(j,n,PoolResources.Kind.GPU,gpu,1);add(j,n,PoolResources.Kind.RAM,0,1);add(j,n,PoolResources.Kind.NETWORK,0,8);return j;}
    static TaskEngine.Task storage(int id,TaskEngine.Node n,int core,int gb){TaskEngine.Task j=new TaskEngine.Task(id,9);j.pool=n.pool;j.enabled=true;add(j,n,PoolResources.Kind.CPU,core,1);add(j,n,PoolResources.Kind.CPU,core+1,1);add(j,n,PoolResources.Kind.RAM,0,2);add(j,n,PoolResources.Kind.HDD,0,gb);add(j,n,PoolResources.Kind.NETWORK,0,40);return j;}
    static FixedResources.Ledger ledger(List<TaskEngine.Node> ns,List<TaskEngine.Task> jobs,TaskEngine.Task ignore){return new FixedResources.Ledger(ns,CAPS,1000,NONE,jobs,ignore);}
    static TaskEngine.Plan run(List<TaskEngine.Node> ns,List<TaskEngine.Task> jobs,Integer... ids){return FixedResources.plan(ns,jobs,new HashSet<>(Arrays.asList(ids)),CAPS,1000,NONE);}
    static void commit(TaskEngine.Task j,List<TaskEngine.Node> ns,List<TaskEngine.Task> jobs){FixedResources.Evaluation e=FixedResources.evaluate(j,ledger(ns,jobs,j),true);check(e.error.isEmpty(),"preview valid: "+e.error+" "+e.detail);j.bindings.clear();j.bindings.addAll(e.committed);}
    static TaskEngine.Task mail(int id,TaskEngine.Node host){
        TaskEngine.Task j=new TaskEngine.Task(id,24);j.pool=host.pool;j.enabled=true;
        add(j,host,PoolResources.Kind.CPU,0,1);add(j,host,PoolResources.Kind.RAM,0,2);
        add(j,host,PoolResources.Kind.HDD,0,8);add(j,host,PoolResources.Kind.NETWORK,0,12);
        return j;
    }
    static void concurrentServices(){
        TaskEngine.Node a=node(501,0,POOL),b=node(502,1,OTHER);
        List<TaskEngine.Node> nodes=Arrays.asList(a,b);
        TaskEngine.Task one=mail(501,a),two=mail(502,b);
        commit(one,nodes,Collections.singletonList(one));
        TaskEngine.Result original=run(nodes,Collections.singletonList(one),one.id).tasks.get(one.id);
        check(original.full&&original.units==1,"first mail service fully active");
        List<TaskEngine.Task> both=Arrays.asList(one,two);commit(two,nodes,both);
        TaskEngine.Plan plan=run(nodes,both,one.id,two.id);
        check(FixedResources.preserves(original,plan.tasks.get(one.id)),"second mail service preserves first");
        TaskEngine.Result second=plan.tasks.get(two.id);
        check(second.full&&second.units==1&&second.machines.equals(Collections.singleton(b.id)),"second mail service uses its own pool");
        check(plan.tasks.get(one.id).machines.equals(Collections.singleton(a.id)),"first service keeps its host");
        one.enabled=false;
        check(FixedResources.preserves(second,run(nodes,both,one.id,two.id).tasks.get(two.id)),"first paused without disturbing second");
        one.enabled=true;
        check(FixedResources.preserves(second,run(nodes,both,one.id,two.id).tasks.get(two.id)),"first restarted without evicting second");
        TaskEngine.Plan lost=FixedResources.plan(nodes,both,new HashSet<>(Arrays.asList(one.id,two.id)),CAPS,1000,Collections.singleton(0));
        check(!FixedResources.preserves(original,lost.tasks.get(one.id)),"real first host loss detected");
        check(FixedResources.preserves(second,lost.tasks.get(two.id)),"unrelated healthy pool remains available");
    }
    public static void main(String[] args){
        concurrentServices();
        TaskEngine.Node a=node(1,0,POOL),b=node(2,1,POOL),c=node(3,1,OTHER);List<TaskEngine.Node> ns=Arrays.asList(a,b,c);
        TaskEngine.Task one=mining(1,a,0,0),two=mining(2,a,1,1);List<TaskEngine.Task> jobs=new ArrayList<>(Arrays.asList(one,two));commit(one,ns,Collections.singletonList(one));commit(two,ns,jobs);
        TaskEngine.Plan p=run(ns,jobs,1,2);check(p.tasks.get(1).units==1&&p.tasks.get(2).units==1,"two chips of same card independent");check(p.gpu[0]==3&&p.cpu[0]==2,"exact mask");check(p.tasks.get(1).rate==Math.round(1.5*(TaskEngine.SCALE+2500+1333+8000+20*1033)),"preserved score formula");
        TaskEngine.Task collision=mining(3,a,0,2);check(!FixedResources.evaluate(collision,ledger(ns,jobs,null),true).error.isEmpty(),"same core rejected");
        collision=mining(3,a,2,1);check(!FixedResources.evaluate(collision,ledger(ns,jobs,null),true).error.isEmpty(),"same GPU chip rejected");
        collision=mining(3,c,0,0);collision.pool=POOL;check(!FixedResources.evaluate(collision,ledger(ns,jobs,null),true).error.isEmpty(),"foreign pool rejected");
        List<PoolResources.Binding> draft=new ArrayList<>();FixedResources.Ledger l=ledger(ns,jobs,null);List<PoolResources.Device> family=l.family(POOL,device(a,PoolResources.Kind.GPU,0).family());check(l.max(POOL,family,draft)==6,"available matching GPUs in pool");check(l.adjust(POOL,family,draft,3)&&FixedResources.hosts(draft).equals(Collections.singleton(b.id)),"concentrated on host with most free chips");check(l.adjust(POOL,family,draft,1)&&draft.size()==1,"slider decrease");check(!l.adjust(POOL,family,draft,7)&&draft.size()==1,"invalid slider atomic");
        // Presentation groups do not combine different sockets, cards or servers.
        int[] dual=a.parts.clone();dual[ServerSpec.CPU2]=dual[ServerSpec.CPU];
        dual[ServerSpec.PCIE+2]=ServerSpecTest.model("NoVideo GTX 1060");
        TaskEngine.Node host=new TaskEngine.Node(a.id,0,1000,dual,POOL);
        List<TaskEngine.Node> groupedNodes=Arrays.asList(host,b);
        FixedResources.Ledger grouped=ledger(groupedNodes,jobs,null);
        Map<String,List<PoolResources.Device>> cpus=PoolResources.hardwareGroups(grouped.devices.values(),PoolResources.Kind.CPU);
        Map<String,List<PoolResources.Device>> gpus=PoolResources.hardwareGroups(grouped.devices.values(),PoolResources.Kind.GPU);
        check(cpus.size()==3,"one row per socket across two servers");
        check(gpus.size()==3,"one row per PCIe GPU card, not model or chip");
        List<PoolResources.Device> cpu1=cpus.values().stream().filter(x->x.get(0).server.equals(a.id)&&x.get(0).slot==ServerSpec.CPU).findFirst().get();
        List<PoolResources.Device> cpu2=cpus.values().stream().filter(x->x.get(0).server.equals(a.id)&&x.get(0).slot==ServerSpec.CPU2).findFirst().get();
        List<PoolResources.Device> multi=gpus.values().stream().filter(x->x.get(0).server.equals(a.id)&&x.size()==4).findFirst().get();
        List<PoolResources.Device> single=gpus.values().stream().filter(x->x.size()==1).findFirst().get();
        List<PoolResources.Binding> selection=new ArrayList<>();
        check(grouped.max(POOL,cpu1,selection)==cpu1.size()-2,"CPU slider excludes reserved cores");
        check(grouped.adjust(POOL,cpu2,selection,3)&&selection.stream().allMatch(x->x.server.equals(a.id)&&x.slot==ServerSpec.CPU2),"CPU slider stays on selected socket");
        check(grouped.max(POOL,multi,selection)==2&&grouped.adjust(POOL,multi,selection,2),"multi-chip card slider respects occupied chips");
        check(grouped.max(POOL,single,selection)==1&&grouped.adjust(POOL,single,selection,1),"single-chip card is 0 or 1");
        check(!grouped.adjust(POOL,single,selection,2),"single-card oversubscription rejected");
        Map<String,Integer> before=FixedResources.amounts(selection);
        check(grouped.adjust(POOL,cpu2,selection,3)&&FixedResources.amounts(selection).equals(before),"unchanged slider preserves exact bindings");
        check(grouped.adjust(POOL,multi,selection,0)&&selection.stream().noneMatch(x->x.kind==PoolResources.Kind.GPU&&x.slot==ServerSpec.PCIE),"clear only selected card");
        check(selection.size()==4&&grouped.valid(POOL,selection),"other socket/card reservations retained");
        // Foreign reservation after a network split does not run here but still occupies actual hardware.
        p=run(Arrays.asList(a,b),jobs,2);check(!p.tasks.containsKey(1)&&p.tasks.get(2).units==1&&p.cpu[0]==2,"split reserves without duplicate compute");
        p=run(Arrays.asList(b,c),jobs,1,2);check(p.tasks.get(1).units==0&&p.gpu[0]==0,"no replacement when host lost");
        p=FixedResources.plan(ns,jobs,new HashSet<>(Arrays.asList(1,2)),CAPS,10,NONE);check(p.tasks.get(1).units==0&&p.tasks.get(2).units==0,"WAN shrink does not steal allocations");
        one.enabled=false;p=run(ns,jobs,1,2);check(p.cpu[0]==1&&p.gpu[0]==2,"pause releases CPU GPU");check(FixedResources.evaluate(mining(3,a,0,0),ledger(ns,jobs,null),true).error.isEmpty(),"released chips selectable");
        // Separate storage and I/O reservation, same drive may serve multiple jobs.
        TaskEngine.Task disk=storage(4,b,0,64);commit(disk,ns,Collections.singletonList(disk));check(disk.bindings.stream().filter(PoolResources.Binding::storage).mapToInt(x->x.io).sum()==50,"exact I/O reserved independent of GB");
        p=run(ns,Collections.singletonList(disk),4);check(p.tasks.get(4).units==1&&p.freeSpace[1][ServerSpec.SATA]==192&&p.freeIO[1][ServerSpec.SATA]==50,"disk and I/O accounted");
        disk.enabled=false;p=run(ns,Collections.singletonList(disk),4);check(p.disk[1]==64&&p.cpu[1]==0&&p.ram[1]==0&&p.net[1]==0&&p.freeIO[1][ServerSpec.SATA]==100,"pause retains data only");
        TaskEngine.Task tooBig=storage(5,b,0,200);check(!FixedResources.evaluate(tooBig,ledger(ns,Collections.singletonList(disk),null),true).error.isEmpty(),"retained disk unavailable");
        TaskEngine.Task next=storage(5,b,0,64);commit(next,ns,Arrays.asList(disk,next));p=run(ns,Arrays.asList(disk,next),4,5);check(p.tasks.get(5).units==1&&p.disk[1]==128,"reuse released throughput");
        // Same selection produces identical committed result independent of node enumeration.
        List<TaskEngine.Node> reverse=Arrays.asList(c,b,a);check(run(reverse,jobs,2).tasks.get(2).rate==run(ns,jobs,2).tasks.get(2).rate,"fixed bindings independent of order");
        TaskEngine.Task partial=mining(6,a,0,0);partial.bindings.removeIf(x->x.kind==PoolResources.Kind.RAM);add(partial,b,PoolResources.Kind.RAM,0,1);check(!FixedResources.evaluate(partial,ledger(ns,Collections.emptyList(),null),true).error.isEmpty(),"resources cannot mix across hosts for one unit");
        // Randomized exclusive core/chip reservations: a second candidate cannot commit over an existing one.
        Random random=new Random(53);for(int i=0;i<1000;i++){int core=random.nextInt(4),gpu=random.nextInt(4);TaskEngine.Task x=mining(7,a,core,gpu),y=mining(8,a,random.nextInt(4),random.nextInt(4));boolean expect=!FixedResources.key(x.bindings.get(0)).equals(FixedResources.key(y.bindings.get(0)))&&!FixedResources.key(x.bindings.get(1)).equals(FixedResources.key(y.bindings.get(1)));check(FixedResources.evaluate(y,ledger(ns,Collections.singletonList(x),null),true).error.isEmpty()==expect,"random exclusivity");}
        // Disconnect a host from a pool, preserve its UUID and retained storage, then reconnect.
        int[] ports=new int[8];ports[0]=1;ports[1]=2;
        Map<UUID,UUID> assignments=new HashMap<>();assignments.put(a.id,POOL);assignments.put(b.id,POOL);
        List<TaskEngine.Node> connected=new ArrayList<>();for(int i=0;i<2;i++)if(PortMap.connected(ports,2,i))connected.add(ns.get(i));
        check(connected.size()==2,"two LAN pool members");
        PortMap.detach(ports,1);connected.clear();for(int i=0;i<2;i++)if(PortMap.connected(ports,2,i))connected.add(ns.get(i));
        check(connected.size()==1&&!ledger(connected,Collections.singletonList(disk),null).index.containsKey(b.id),"disconnected host not allocatable");
        check(assignments.get(b.id).equals(POOL)&&!disk.bindings.isEmpty(),"pool assignment and reserves retained");
        p=run(connected,Collections.singletonList(next),5);check(p.tasks.get(5).units==0,"disconnected host cannot run");
        ports[1]=2;connected.add(b);check(PortMap.connected(ports,2,1)&&b.pool.equals(assignments.get(b.id)),"original pool restored");
        p=run(connected,Arrays.asList(disk,next),4,5);check(p.tasks.get(5).units==1&&p.disk[1]==128,"reconnected host resumes with retained data");
        // Automatic drafts maximize local units rather than summing incompatible resources.
        TaskEngine.Task auto=new TaskEngine.Task(20,1);auto.pool=POOL;
        FixedResources.Ledger limited=new FixedResources.Ledger(ns,CAPS,16,NONE,Collections.emptyList(),null);
        auto.bindings.addAll(MaxResourceAllocator.allocate(auto,limited,false));
        FixedResources.Evaluation automatic=FixedResources.evaluate(auto,limited,true);
        check(automatic.error.isEmpty()&&automatic.result.units==2&&automatic.result.machines.size()==2,"automatic GPU units balanced across hosts");
        for(UUID id:automatic.result.machines){
            check(auto.bindings.stream().filter(x->x.server.equals(id)&&x.kind==PoolResources.Kind.CPU).count()==1,"local CPU for GPU");
            check(auto.bindings.stream().filter(x->x.server.equals(id)&&x.kind==PoolResources.Kind.GPU).count()==1,"local GPU");
        }
        auto.bindings.clear();auto.bindings.addAll(MaxResourceAllocator.allocate(auto,limited,true));
        check(FixedResources.evaluate(auto,limited,true).result.units==2&&FixedResources.hosts(auto.bindings).size()==1,"single host contract");
        FixedResources.Ledger unavailable=new FixedResources.Ledger(ns,CAPS,1000,Collections.singleton(0),Collections.singletonList(two),null);
        auto.bindings.clear();auto.bindings.addAll(MaxResourceAllocator.allocate(auto,unavailable,false));
        check(FixedResources.hosts(auto.bindings).equals(Collections.singleton(b.id)),"automatic allocation ignores excluded and foreign pool hosts");
        int[] more=a.parts.clone();more[ServerSpec.RAM+1]=more[ServerSpec.RAM];
        more[ServerSpec.SATA+1]=ServerSpecTest.model("KingStoned A400");
        more[ServerSpec.NVME]=ServerSpecTest.model("KingStoned NV1000");
        TaskEngine.Node bigger=new TaskEngine.Node(a.id,0,1000,more,POOL);
        List<TaskEngine.Node> pair=Arrays.asList(bigger,b);
        TaskEngine.Task fractional=new TaskEngine.Task(21,0);fractional.pool=POOL;
        FixedResources.Ledger smallWan=new FixedResources.Ledger(pair,CAPS,4,NONE,Collections.emptyList(),null);
        fractional.bindings.addAll(MaxResourceAllocator.allocate(fractional,smallWan,false));
        check(FixedResources.evaluate(fractional,smallWan,true).result.units==5,"maximum accounts for integral Mb/s rounding");
        TaskEngine.Task diskAuto=new TaskEngine.Task(22,9);diskAuto.pool=POOL;
        FixedResources.Ledger oneHost=new FixedResources.Ledger(Collections.singletonList(bigger),CAPS,80,NONE,Collections.emptyList(),null);
        diskAuto.bindings.addAll(MaxResourceAllocator.allocate(diskAuto,oneHost,false));
        check(FixedResources.evaluate(diskAuto,oneHost,true).result.units==2&&diskAuto.bindings.stream().filter(PoolResources.Binding::storage).allMatch(x->x.kind==PoolResources.Kind.HDD),"HDD chosen instead of sufficient faster disk");
        TaskEngine.Task ioAuto=new TaskEngine.Task(23,11);ioAuto.pool=POOL;
        ioAuto.bindings.addAll(MaxResourceAllocator.allocate(ioAuto,oneHost,false));
        FixedResources.Evaluation ioPlan=FixedResources.evaluate(ioAuto,oneHost,true);
        check(ioPlan.error.isEmpty()&&ioPlan.result.units==2&&ioAuto.bindings.stream().anyMatch(x->x.kind==PoolResources.Kind.SSD)&&ioAuto.bindings.stream().noneMatch(x->x.kind==PoolResources.Kind.NVME),"SSD used only when HDD I/O insufficient");
        check(ioPlan.committed.stream().filter(x->x.kind==PoolResources.Kind.HDD).mapToInt(x->x.io).sum()==100,"HDD I/O reserved first");
        TaskEngine.Task occupied=new TaskEngine.Task(24,9);occupied.pool=POOL;occupied.enabled=false;
        add(occupied,bigger,PoolResources.Kind.HDD,0,256);
        FixedResources.Ledger noHdd=new FixedResources.Ledger(Collections.singletonList(bigger),CAPS,80,NONE,Collections.singletonList(occupied),null);
        diskAuto.bindings.clear();diskAuto.bindings.addAll(MaxResourceAllocator.allocate(diskAuto,noHdd,false));
        check(FixedResources.evaluate(diskAuto,noHdd,true).result.units==2&&diskAuto.bindings.stream().anyMatch(x->x.kind==PoolResources.Kind.SSD)&&diskAuto.bindings.stream().noneMatch(x->x.kind==PoolResources.Kind.HDD||x.kind==PoolResources.Kind.NVME),"retained HDD space falls back to SSD");
        // Screenshot regression: dual-core Celeron, 8 GB RAM and a 1 Gbit NIC.
        int[] basic=ServerSpecTest.minimal();
        basic[ServerSpec.BOARD]=ServerSpecTest.model("ASBrick H81-S");
        basic[ServerSpec.CPU]=ServerSpecTest.model("InTroll Celoron G1820");
        basic[ServerSpec.RAM+1]=basic[ServerSpec.RAM];
        basic[ServerSpec.PCIE]=ServerSpecTest.model("FakeTek G1000");
        TaskEngine.Node celeron=new TaskEngine.Node(new UUID(0,99),0,1000,basic,POOL);
        List<TaskEngine.Node> basicNodes=Collections.singletonList(celeron);
        TaskEngine.Task cpuMine=new TaskEngine.Task(30,0);cpuMine.pool=POOL;
        FixedResources.Ledger fresh=ledger(basicNodes,Collections.emptyList(),null);
        cpuMine.bindings.addAll(MaxResourceAllocator.allocate(cpuMine,fresh,false));
        check(FixedResources.evaluate(cpuMine,fresh,true).result.units==2,"two CPU mining units on dual-core server");
        check(cpuMine.bindings.stream().filter(x->x.kind==PoolResources.Kind.RAM).mapToInt(x->x.amount).sum()==2,"only two GB RAM selected");
        check(cpuMine.bindings.stream().filter(x->x.kind==PoolResources.Kind.NETWORK).mapToInt(x->x.amount).sum()==2,"only two Mb/s rounded up");
        cpuMine.enabled=false;
        FixedResources.Ledger paused=ledger(basicNodes,Collections.singletonList(cpuMine),cpuMine);
        List<PoolResources.Binding> resumed=MaxResourceAllocator.allocate(cpuMine,paused,false,null,Collections.emptyList());
        check(FixedResources.amounts(resumed).equals(FixedResources.amounts(cpuMine.bindings)),"paused task with old bindings can allocate again");
        // Retained data on a faster disk must not be silently moved to a slower disk.
        TaskEngine.Task retainedTask=new TaskEngine.Task(31,9);retainedTask.pool=POOL;
        PoolResources.Device ssd=device(bigger,PoolResources.Kind.SSD,0);
        PoolResources.Binding saved=FixedResources.binding(ssd,128);
        List<PoolResources.Binding> safe=MaxResourceAllocator.allocate(retainedTask,oneHost,false,Collections.singleton(bigger.id),Collections.singletonList(saved));
        retainedTask.bindings.addAll(safe);
        check(FixedResources.evaluate(retainedTask,oneHost,true).result.units==2,"pinned task can maximize on original server");
        check(FixedResources.amounts(safe).getOrDefault(FixedResources.key(saved),0)>=128,"retained SSD data preserved");
        check(FixedResources.hosts(safe).equals(Collections.singleton(bigger.id)),"pinned server preserved");
        check(MaxResourceAllocator.allocate(retainedTask,oneHost,false,Collections.singleton(b.id),Collections.singletonList(saved)).isEmpty(),"inconsistent pinned/retained allocation rejected");
        // A failed host's complete units can be reconstructed without touching healthy reservations.
        TaskEngine.Task failed=new TaskEngine.Task(40,0);failed.pool=POOL;failed.enabled=true;
        TaskEngine.Node spare=new TaskEngine.Node(new UUID(0,101),1,1000,basic,POOL);
        TaskEngine.Node foreign=new TaskEngine.Node(new UUID(0,102),1,1000,basic,OTHER);
        List<TaskEngine.Node> failNodes=Arrays.asList(celeron,spare,foreign);
        failed.bindings.addAll(MaxResourceAllocator.allocateUpTo(failed,ledger(Collections.singletonList(celeron),Collections.emptyList(),null),false,2));
        List<PoolResources.Binding> original=new ArrayList<>(failed.bindings);
        check(PoolFailover.lost(failed,celeron.id)==2,"failed host unit count");
        failed.bindings.clear();
        FixedResources.Ledger freeFail=new FixedResources.Ledger(failNodes,CAPS,1000,Collections.singleton(0),Collections.singletonList(failed),null);
        List<PoolResources.Binding> moved=PoolFailover.replacement(failed,freeFail,false,1);
        check(PoolFailover.units(failed,moved)==1&&FixedResources.hosts(moved).equals(Collections.singleton(spare.id)),"bounded migration stays in pool");
        failed.bindings.addAll(moved);
        freeFail=new FixedResources.Ledger(failNodes,CAPS,1000,Collections.singleton(0),Collections.singletonList(failed),null);
        List<PoolResources.Binding> moreMoved=PoolFailover.replacement(failed,freeFail,false,2);
        check(PoolFailover.units(failed,moreMoved)==1,"only spare capacity admitted");
        failed.bindings.clear();failed.bindings.addAll(PoolFailover.merge(moved,moreMoved));
        check(PoolFailover.units(failed,failed.bindings)==2,"merge keeps surviving units");
        check(FixedResources.evaluate(failed,new FixedResources.Ledger(failNodes,CAPS,1000,Collections.singleton(0),Collections.singletonList(failed),failed)).error.isEmpty(),"merged reservations valid");
        freeFail=new FixedResources.Ledger(failNodes,CAPS,1000,Collections.singleton(0),Collections.singletonList(failed),null);
        check(PoolFailover.replacement(failed,freeFail,false,2).isEmpty(),"no eviction or foreign capacity");
        check(PoolFailover.units(failed,original)==2,"original units unchanged");
        System.out.println("PASS fixed resources: "+checks+" assertions");
    }
}
