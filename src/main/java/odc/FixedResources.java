package odc;

import java.util.*;

/** Authoritative physical reservations. Explicit server loss may trigger a bounded pool failover. */
final class FixedResources {
    static String key(PoolResources.Binding b){return b.server+":"+b.kind+":"+b.slot+":"+b.unit+":"+b.model;}
    static PoolResources.Binding binding(PoolResources.Device d,int amount){return new PoolResources.Binding(d.server,d.kind,d.slot,d.unit,d.model,amount);}
    static boolean storage(PoolResources.Kind k){return k==PoolResources.Kind.HDD||k==PoolResources.Kind.SSD||k==PoolResources.Kind.NVME;}
    static Map<String,Integer> amounts(Collection<PoolResources.Binding> bs){Map<String,Integer> m=new LinkedHashMap<>();for(PoolResources.Binding b:bs)m.merge(key(b),b.amount,(a,c)->(int)Math.min(Integer.MAX_VALUE,(long)a+c));return m;}
    static Set<UUID> hosts(Collection<PoolResources.Binding> bs){Set<UUID> s=new HashSet<>();for(PoolResources.Binding b:bs)s.add(b.server);return s;}
    interface NetworkRoom {int free(UUID server,Map<String,Integer> draft);}
    static final class Ledger {
        NetworkRoom networkRoom;java.util.function.Predicate<Collection<PoolResources.Binding>> networkFit;boolean routedNetwork;
        final List<TaskEngine.Node> nodes;final int[] caps;final int wan;final Set<Integer> excluded;
        final Map<UUID,Integer> index=new HashMap<>();final Map<String,PoolResources.Device> devices=new LinkedHashMap<>();final Map<String,Integer> held=new HashMap<>(),heldIO=new HashMap<>();
        final List<PoolResources.Device> links=new ArrayList<>();
        Ledger(List<TaskEngine.Node> nodes,int[] caps,int wan,Set<Integer> excluded,Collection<? extends TaskEngine.Task> jobs,TaskEngine.Task ignore){
            this.nodes=nodes;this.caps=caps;this.wan=wan;this.excluded=excluded;
            for(int i=0;i<nodes.size();i++){TaskEngine.Node n=nodes.get(i);index.put(n.id,i);for(PoolResources.Device d:PoolResources.catalog(n.id,n.parts)){devices.put(d.key(),d);if(d.kind==PoolResources.Kind.NETWORK)links.add(d);}}
            for(TaskEngine.Task t:jobs)if(t!=ignore)for(PoolResources.Binding b:t.bindings)if(t.enabled||b.storage()){held.merge(key(b),b.amount,(a,c)->(int)Math.min(Integer.MAX_VALUE,(long)a+c));if(t.enabled&&b.storage())heldIO.merge(key(b),b.io,(a,c)->(int)Math.min(Integer.MAX_VALUE,(long)a+c));}
        }
        int capacity(PoolResources.Device d){int i=index.get(d.server);return d.kind==PoolResources.Kind.NETWORK?Math.min(d.capacity,nodes.get(i).net):d.capacity;}
        int free(PoolResources.Device d,UUID pool,Map<String,Integer> draft){return free(d,pool,draft,true);}
        int free(PoolResources.Device d,UUID pool,Map<String,Integer> draft,boolean quote){
            int i=index.get(d.server);if(excluded.contains(i)||!Objects.equals(nodes.get(i).pool,pool))return 0;
            long free=(long)capacity(d)-held.getOrDefault(d.key(),0)-draft.getOrDefault(d.key(),0);
            if(d.kind==PoolResources.Kind.NETWORK&&routedNetwork)return Math.max(0,capacity(d)-draft.getOrDefault(d.key(),0));
            if(d.kind==PoolResources.Kind.NETWORK){long room=wan,rack=caps[nodes.get(i).rack];for(PoolResources.Device other:links){long n=(long)held.getOrDefault(other.key(),0)+draft.getOrDefault(other.key(),0);room-=n;if(nodes.get(index.get(other.server)).rack==nodes.get(i).rack)rack-=n;}free=Math.min(free,Math.min(room,rack));if(quote&&networkRoom!=null)free=Math.min(free,networkRoom.free(d.server,draft));}
            return (int)Math.max(0,free);
        }
        int freeIO(PoolResources.Device d){return Math.max(0,d.speed-heldIO.getOrDefault(d.key(),0));}
        boolean valid(UUID pool,Collection<PoolResources.Binding> bs){Map<String,Integer> draft=new HashMap<>();for(PoolResources.Binding b:bs){PoolResources.Device d=devices.get(key(b));if(d==null||draft.containsKey(d.key())||!b.matches(d)||b.amount>free(d,pool,draft,networkFit==null))return false;draft.merge(d.key(),b.amount,Integer::sum);}return networkFit==null||networkFit.test(bs);}
        List<PoolResources.Device> family(UUID pool,String family){List<PoolResources.Device> list=new ArrayList<>();for(PoolResources.Device d:devices.values())if(Objects.equals(nodes.get(index.get(d.server)).pool,pool)&&d.family().equals(family))list.add(d);return list;}
        int max(UUID pool,List<PoolResources.Device> list,Collection<PoolResources.Binding> current){Map<String,Integer> chosen=amounts(current);long total=0;for(PoolResources.Device d:list){int n=free(d,pool,chosen);total+=n+chosen.getOrDefault(d.key(),0);chosen.merge(d.key(),n,Integer::sum);}return (int)Math.min(Integer.MAX_VALUE,total);}
        /** Change total of identical devices, keeping existing physical choices whenever possible. */
        boolean adjust(UUID pool,List<PoolResources.Device> list,List<PoolResources.Binding> draft,int target){
            if(target<0||target>max(pool,list,draft))return false;
            Set<String> keys=new HashSet<>();for(PoolResources.Device d:list)keys.add(d.key());Map<String,Integer> chosen=amounts(draft);
            long current=0;for(String k:keys)current+=chosen.getOrDefault(k,0);if(current==target)return true;
            List<PoolResources.Device> sorted=new ArrayList<>(list);Map<UUID,Long> room=new HashMap<>();for(PoolResources.Device d:sorted)room.merge(d.server,(long)free(d,pool,chosen),Long::sum);
            // Prefer hosts already selected, then the largest free block of this family.
            Set<UUID> selected=hosts(draft);sorted.sort(Comparator.<PoolResources.Device>comparingInt(d->selected.contains(d.server)?0:1).thenComparing(d->-room.get(d.server)).thenComparing(d->d.server.toString()).thenComparingInt(d->d.slot).thenComparingInt(d->d.unit));
            if(current>target){Collections.reverse(sorted);long left=current-target;for(PoolResources.Device d:sorted){int old=chosen.getOrDefault(d.key(),0),n=(int)Math.min(left,old);chosen.put(d.key(),old-n);left-=n;if(left==0)break;}}
            else{long left=target-current;for(PoolResources.Device d:sorted){int n=(int)Math.min(left,free(d,pool,chosen));chosen.merge(d.key(),n,Integer::sum);left-=n;if(left==0)break;}if(left!=0)return false;}
            draft.removeIf(b->keys.contains(key(b)));for(PoolResources.Device d:list){int n=chosen.getOrDefault(d.key(),0);if(n>0)draft.add(binding(d,n));}return true;
        }
    }
    static final class Evaluation { final TaskEngine.Result result=new TaskEngine.Result();final List<PoolResources.Binding> committed=new ArrayList<>();String error="",detail=""; }
    static Evaluation evaluate(TaskEngine.Task job,Ledger ledger){return evaluate(job,ledger,false);}
    static Evaluation evaluate(TaskEngine.Task job,Ledger ledger,boolean draft){
        Evaluation e=new Evaluation();TaskEngine.Result r=e.result;Workload w=Workload.at(job.type);
        if(job.bindings.isEmpty()){e.error="empty";return e;}
        if(!ledger.valid(job.pool,job.bindings)){e.error="unavailable";return e;}
        if(!draft){e.committed.addAll(job.bindings);Map<String,Integer> usedIO=new HashMap<>();for(PoolResources.Binding b:job.bindings)if(b.storage()){PoolResources.Device d=ledger.devices.get(key(b));int used=usedIO.merge(key(b),b.io,Integer::sum);if(used>ledger.freeIO(d)){e.error="unavailable";e.detail="Disk I/O: "+b.server.toString().substring(0,8)+" / slot "+b.slot;return e;}}}
        Map<Integer,List<PoolResources.Binding>> byNode=new TreeMap<>();for(PoolResources.Binding b:job.bindings)byNode.computeIfAbsent(ledger.index.get(b.server),k->new ArrayList<>()).add(b);
        for(Map.Entry<Integer,List<PoolResources.Binding>> entry:byNode.entrySet()){
            int i=entry.getKey();TaskEngine.Node n=ledger.nodes.get(i);BitSet cores=new BitSet();int mask=0,ram=0,disk=0,net=0;int[] held=new int[ServerSpec.PSU];double ramClock=0,diskSpeed=0;int io=0;List<Integer> clocks=new ArrayList<>();List<Part> chips=new ArrayList<>();List<PoolResources.Binding> disks=new ArrayList<>();
            for(PoolResources.Binding b:entry.getValue()){
                PoolResources.Device d=ledger.devices.get(key(b));switch(b.kind){
                case CPU: int core=b.unit+(b.slot==ServerSpec.CPU2?Part.at(n.parts[ServerSpec.CPU]).cores:0);cores.set(core);clocks.add(d.speed);break;
                case GPU: int g=b.unit;for(int k=ServerSpec.PCIE;k<b.slot;k++)g+=Part.at(n.parts[k]).chips;mask|=1<<g;if(d.vram>=w.vram)chips.add(Part.at(b.model));break;
                case RAM: ram+=b.amount;ramClock+=b.amount*(double)d.speed;break;
                case NETWORK: net+=b.amount*10;break;
                default: disk+=b.amount;held[b.slot]+=b.amount;diskSpeed+=b.amount*(double)d.speed;disks.add(b);io+=draft?ledger.freeIO(d):b.io;break;
                }
            }
            int units=Integer.MAX_VALUE;units=TaskEngine.bound(units,cores.cardinality(),job.cpu);units=TaskEngine.bound(units,chips.size(),job.gpus);units=TaskEngine.bound(units,ram,job.ram);units=TaskEngine.bound(units,disk,job.disk);units=TaskEngine.bound(units,io,w.io);units=TaskEngine.bound(units,net,job.net);
            if(units==Integer.MAX_VALUE||units<=0){e.error="local requirements";e.detail=n.id.toString().substring(0,8)+": CPU "+cores.cardinality()+"/"+job.cpu+" GPU "+chips.size()+"/"+job.gpus+" RAM "+ram+"/"+job.ram+" GB; disk "+disk+"/"+job.disk+" GB; I/O "+io+"/"+w.io+" MB/s; NET "+net/10.0+"/"+job.net/10.0;continue;}
            // I/O is a separate, fixed reservation. A paused task holds disk space, not throughput.
            if(draft){int need=units*w.io;disks.sort(Comparator.comparingInt((PoolResources.Binding b)->b.kind.ordinal()).thenComparingInt(b->ledger.devices.get(key(b)).speed).thenComparingInt(b->b.slot));for(PoolResources.Binding b:entry.getValue())if(!b.storage())e.committed.add(b);
                for(PoolResources.Binding b:disks){int amount=Math.min(need,ledger.freeIO(ledger.devices.get(key(b))));need-=amount;e.committed.add(new PoolResources.Binding(b.server,b.kind,b.slot,b.unit,b.model,b.amount,amount));}
            }
            // Existing score coefficients; only complete local units perform work.
            Collections.sort(clocks,Collections.reverseOrder());chips.sort(Comparator.comparingDouble((Part p)->1000*p.gb*w.weight(2)+20*p.mhz*w.weight(1)).reversed());
            long rate=0;for(int u=0;u<units;u++){double boost=TaskEngine.SCALE+(job.ram>0?ramClock/Math.max(1,ram)*w.weight(3):0)+(job.disk>0?10*diskSpeed/Math.max(1,disk)*w.weight(4):0);for(int c=0;c<job.cpu;c++)boost+=w.weight(0)*clocks.get(u*job.cpu+c)/job.cpu;for(int g=0;g<job.gpus;g++){Part p=chips.get(u*job.gpus+g);boost+=(1000*p.gb*w.weight(2)+20*p.mhz*w.weight(1))/job.gpus;}rate=EventJournal.saturate(rate,Math.round(boost*w.x*job.base));}
            TaskEngine.Slice slice=new TaskEngine.Slice(i,units,mask,rate,job);slice.host=n.id;slice.cores=cores;r.slices.add(slice);r.rate=EventJournal.saturate(r.rate,rate);r.units=(int)Math.min(Integer.MAX_VALUE,(long)r.units+units);r.machines.add(n.id);r.placement.put(n.id,held);
        }
        for(PoolResources.Binding b:job.bindings)switch(b.kind){case CPU:r.cpu+=b.amount;break;case GPU:r.gpus+=b.amount;break;case RAM:r.ram+=b.amount;break;case NETWORK:r.net+=b.amount*10;break;default:r.disk+=b.amount;break;}
        r.work=TaskEngine.display(r.rate);r.full=r.units>0&&e.error.isEmpty();if(r.units<=0&&e.error.isEmpty())e.error="local requirements";return e;
    }
    /** An already accepted service must not lose units, hosts or throughput
     * merely because another job was added to the reservation ledger. */
    static boolean preserves(TaskEngine.Result before,TaskEngine.Result after){
        return before==null||!before.full||before.units<=0||
            after!=null&&after.full&&after.units>=before.units&&after.rate>=before.rate&&after.machines.containsAll(before.machines);
    }
    /** Reservations apply globally, even across a split network; only local jobs may execute. */
    static TaskEngine.Plan plan(List<TaskEngine.Node> nodes,List<? extends TaskEngine.Task> jobs,Set<Integer> local,int[] caps,int wan,Set<Integer> excluded){
        return plan(nodes,jobs,local,caps,wan,excluded,null);
    }
    static TaskEngine.Plan plan(List<TaskEngine.Node> nodes,List<? extends TaskEngine.Task> jobs,Set<Integer> local,int[] caps,int wan,Set<Integer> excluded,Set<Integer> networkBlocked){
        TaskEngine.Plan p=new TaskEngine.Plan(nodes.size());p.usedCores=new BitSet[nodes.size()];p.freeSpace=new int[nodes.size()][ServerSpec.PSU];p.freeIO=new int[nodes.size()][ServerSpec.PSU];
        Ledger all=new Ledger(nodes,caps,wan,excluded,jobs,null);BitSet[] runningCores=new BitSet[nodes.size()];int[] runningGpu=new int[nodes.size()];
        for(int i=0;i<nodes.size();i++){p.usedCores[i]=new BitSet();runningCores[i]=new BitSet();for(int s=ServerSpec.SATA;s<ServerSpec.PSU;s++){Part d=Part.at(nodes.get(i).parts[s]);p.freeSpace[i][s]=d.speed>0?d.gb:0;p.freeIO[i][s]=d.speed;}}
        for(PoolResources.Device d:all.devices.values()){
            int i=all.index.get(d.server),used=Math.min(all.capacity(d),all.held.getOrDefault(d.key(),0));if(used<=0)continue;
            switch(d.kind){case CPU:p.usedCores[i].set(d.unit+(d.slot==ServerSpec.CPU2?Part.at(nodes.get(i).parts[ServerSpec.CPU]).cores:0));p.cpu[i]+=used;break;
            case GPU:int g=d.unit;for(int k=ServerSpec.PCIE;k<d.slot;k++)g+=Part.at(nodes.get(i).parts[k]).chips;p.gpu[i]|=1<<g;break;
            case RAM:p.ram[i]+=used;break;case NETWORK:p.net[i]+=used*10;break;default:p.disk[i]+=used;p.freeSpace[i][d.slot]-=used;p.freeIO[i][d.slot]=Math.max(0,d.speed-all.heldIO.getOrDefault(d.key(),0));break;}
        }
        for(TaskEngine.Task t:jobs)if(local.contains(t.id)){
            TaskEngine.Result r=new TaskEngine.Result();p.tasks.put(t.id,r);if(!t.enabled||networkBlocked!=null&&networkBlocked.contains(t.id))continue;
            Ledger jobLedger=new Ledger(nodes,caps,wan,excluded,jobs,t);jobLedger.routedNetwork=networkBlocked!=null;Evaluation e=evaluate(t,jobLedger);if(!e.error.isEmpty())continue;
            r=e.result;p.tasks.put(t.id,r);for(TaskEngine.Slice s:r.slices){runningCores[s.node].or(s.cores);runningGpu[s.node]|=s.mask;}
        }
        for(int i=0;i<nodes.size();i++)if(!excluded.contains(i)){TaskEngine.Node n=nodes.get(i);int watts=n.watts(runningCores[i],runningGpu[i],p.dcWatts[i]);int input=n.inputWatts(watts);if(input<0)p.overload.add(i);else p.power[i]=input;}
        return p;
    }
}

/** On-demand planner for a new job's draft; no reservations are changed here.
 * Maximize complete local work units, then spread them and use the least capable
 * sufficient hardware on each host. Network bandwidth is integral Mb/s. */
final class MaxResourceAllocator {
    private static final Comparator<PoolResources.Device> PREFERENCE=Comparator
        .comparingInt((PoolResources.Device d)->d.kind.ordinal())
        .thenComparingInt(d->d.vram).thenComparingInt(d->d.speed)
        .thenComparingInt(d->d.slot).thenComparingInt(d->d.unit);
    private static final class Host {
        final UUID id;
        final List<PoolResources.Device> cpu=new ArrayList<>(),gpu=new ArrayList<>(),ram=new ArrayList<>(),disk=new ArrayList<>();
        PoolResources.Device nic;int limit;
        Host(UUID id){this.id=id;}
    }
    private final TaskEngine.Task task;
    private final Workload workload;
    private final FixedResources.Ledger ledger;
    private final List<Host> hosts=new ArrayList<>();
    private final Map<String,Integer> room=new HashMap<>(),retained=new HashMap<>();
    private final Set<UUID> required=new HashSet<>();
    private boolean impossible;
    private int[] minimum;
    private MaxResourceAllocator(TaskEngine.Task task,FixedResources.Ledger ledger,Set<UUID> pinned,Collection<PoolResources.Binding> keep){
        this.task=task;this.workload=Workload.at(task.type);this.ledger=ledger;
        if(pinned!=null)required.addAll(pinned);
        for(PoolResources.Binding b:keep){
            PoolResources.Device device=ledger.devices.get(FixedResources.key(b));
            if(!b.storage()||device==null||!b.matches(device)||pinned!=null&&!pinned.contains(b.server)){
                impossible=true;continue;
            }
            if(b.amount>ledger.free(device,task.pool,Collections.<String,Integer>emptyMap(),false)){
                impossible=true;continue;
            }
            retained.put(device.key(),b.amount);required.add(b.server);
        }
        Map<UUID,Host> grouped=new TreeMap<>();
        for(PoolResources.Device d:ledger.devices.values()){
            if(pinned!=null&&!pinned.contains(d.server))continue;
            int available=ledger.free(d,task.pool,Collections.emptyMap(),false);
            if(available<=0)continue;
            room.put(d.key(),available);
            Host h=grouped.computeIfAbsent(d.server,Host::new);
            switch(d.kind){
            case CPU:h.cpu.add(d);break;
            case GPU:if(d.vram>=workload.vram)h.gpu.add(d);break;
            case RAM:h.ram.add(d);break;
            case NETWORK:h.nic=d;break;
            default:h.disk.add(d);break;
            }
        }
        for(Host h:grouped.values()){
            for(List<PoolResources.Device> ds:Arrays.asList(h.cpu,h.gpu,h.ram,h.disk))ds.sort(PREFERENCE);
            int cap=TaskEngine.bound(Integer.MAX_VALUE,capacity(h.cpu),task.cpu);
            cap=TaskEngine.bound(cap,capacity(h.gpu),task.gpus);
            cap=TaskEngine.bound(cap,capacity(h.ram),task.ram);
            cap=TaskEngine.bound(cap,capacity(h.disk),task.disk);
            if(task.net>0)cap=Math.min(cap,h.nic==null?0:(int)Math.min(Integer.MAX_VALUE,(long)room.get(h.nic.key())*10/task.net));
            if(cap==Integer.MAX_VALUE||cap<=0)continue;
            // Each disk used for I/O also needs a positive space binding.
            int lo=0,hi=cap;
            while(lo<hi){int mid=lo+(hi-lo+1)/2;
                if(storageFits(h.disk,0,h.disk.size(),(long)mid*task.disk,(long)mid*workload.io))lo=mid;else hi=mid-1;
            }
            h.limit=lo;if(lo>0)hosts.add(h);
        }
        minimum=new int[hosts.size()];int found=0;
        for(int i=0;i<hosts.size();i++)if(required.contains(hosts.get(i).id)){minimum[i]=1;found++;}
        impossible|=found!=required.size();
    }
    static List<PoolResources.Binding> allocate(TaskEngine.Task task,FixedResources.Ledger ledger,boolean single){
        return allocate(task,ledger,single,null,Collections.emptyList());
    }
    static List<PoolResources.Binding> allocate(TaskEngine.Task task,FixedResources.Ledger ledger,boolean single,Set<UUID> pinned,Collection<PoolResources.Binding> retained){
        return new MaxResourceAllocator(task,ledger,pinned,retained).allocate(single,Integer.MAX_VALUE);
    }
    static List<PoolResources.Binding> allocateUpTo(TaskEngine.Task task,FixedResources.Ledger ledger,boolean single,int limit){
        if(limit<=0)return Collections.emptyList();
        return new MaxResourceAllocator(task,ledger,null,Collections.emptyList()).allocate(single,limit);
    }
    private int capacity(List<PoolResources.Device> ds){
        long n=0;for(PoolResources.Device d:ds)n+=room.get(d.key());return (int)Math.min(Integer.MAX_VALUE,n);
    }
    private int minDisks(List<PoolResources.Device> ds,int start,int end,long io){
        if(io<=0)return 0;
        List<Integer> speeds=new ArrayList<>();
        for(int i=start;i<end;i++)speeds.add(ledger.freeIO(ds.get(i)));
        speeds.sort(Collections.reverseOrder());
        for(int i=0;i<speeds.size();i++){io-=speeds.get(i);if(io<=0)return i+1;}
        return Integer.MAX_VALUE;
    }
    private boolean storageFits(List<PoolResources.Device> ds,int start,int end,long space,long io){
        if(space<0)return false;
        if(space==0)return io<=0;
        long capacity=0;for(int i=start;i<end;i++)capacity+=room.get(ds.get(i).key());
        int needed=minDisks(ds,start,end,io);
        return capacity>=space&&needed!=Integer.MAX_VALUE&&needed<=space;
    }
    private void take(List<PoolResources.Binding> out,List<PoolResources.Device> ds,int amount){
        for(PoolResources.Device d:ds){int n=Math.min(amount,room.get(d.key()));if(n>0)out.add(FixedResources.binding(d,n));amount-=n;if(amount==0)return;}
    }
    private void newStorage(List<PoolResources.Binding> out,Host h,int units){
        long space=(long)units*task.disk,io=(long)units*workload.io;
        if(space==0)return;
        // Find the least capable prefix that can satisfy both capacity and I/O.
        int end=0;while(end<h.disk.size()&&!storageFits(h.disk,0,end,space,io))end++;
        for(int i=0;i<end&&space>0;i++){
            PoolResources.Device d=h.disk.get(i);
            long leftIO=Math.max(0,io-ledger.freeIO(d));
            int needed=minDisks(h.disk,i+1,end,leftIO);
            if(needed==Integer.MAX_VALUE)continue;
            int n=(int)Math.max(0,Math.min(room.get(d.key()),space-needed));
            if(n>0&&storageFits(h.disk,i+1,end,space-n,leftIO)){
                out.add(FixedResources.binding(d,n));space-=n;io=leftIO;
            }
        }
    }
    private void storage(List<PoolResources.Binding> out,Host h,int units){
        List<PoolResources.Binding> initial=new ArrayList<>();newStorage(initial,h,units);
        Map<String,Integer> amounts=FixedResources.amounts(initial);
        long space=0,io=0;
        for(PoolResources.Device d:h.disk){
            int n=Math.max(amounts.getOrDefault(d.key(),0),retained.getOrDefault(d.key(),0));
            amounts.put(d.key(),n);space+=n;if(n>0)io+=ledger.freeIO(d);
        }
        // Keep old data in place; trim any redundant new reservation, fastest first.
        long needSpace=(long)units*task.disk,needIO=(long)units*workload.io;
        for(int i=h.disk.size()-1;i>=0;i--){
            PoolResources.Device d=h.disk.get(i);int n=amounts.get(d.key()),floor=retained.getOrDefault(d.key(),0);
            if(n==0)continue;
            if(floor==0&&io-ledger.freeIO(d)<needIO)floor=1;
            int remove=(int)Math.min(n-floor,Math.max(0,space-needSpace));
            n-=remove;space-=remove;if(n==0)io-=ledger.freeIO(d);amounts.put(d.key(),n);
        }
        for(PoolResources.Device d:h.disk){int n=amounts.get(d.key());if(n>0)out.add(FixedResources.binding(d,n));}
    }
    private int bandwidth(int units){return (int)(((long)units*task.net+9)/10);}
    private List<PoolResources.Binding> network(int[] counts){
        List<PoolResources.Binding> result=new ArrayList<>();
        for(int i=0;i<counts.length;i++){int amount=bandwidth(counts[i]);if(amount>0)result.add(FixedResources.binding(hosts.get(i).nic,amount));}
        return result;
    }
    private boolean fits(int[] counts){return ledger.valid(task.pool,network(counts));}
    private static long total(int[] n){long sum=0;for(int x:n)sum+=x;return sum;}
    private static long imbalance(int[] n){long sum=0;for(int x:n)sum+=(long)x*x;return sum;}
    private static boolean better(int[] a,int[] b){return total(a)>total(b)||total(a)==total(b)&&imbalance(a)<imbalance(b);}
    private void fill(int[] counts){
        // Lowest current count first, deterministic UUID tie-break. A failed
        // increment cannot become possible by adding other demands.
        PriorityQueue<Integer> q=new PriorityQueue<>(Comparator.<Integer>comparingInt(i->counts[i]).thenComparingInt(i->i));
        for(int i=0;i<counts.length;i++)if(counts[i]<hosts.get(i).limit)q.add(i);
        while(!q.isEmpty()){
            int i=q.remove();counts[i]++;
            if(!fits(counts)){counts[i]--;continue;}
            if(counts[i]<hosts.get(i).limit)q.add(i);
        }
    }
    private int[] balanced(int max){
        int lo=0,hi=max;int[] counts=minimum.clone();
        while(lo<hi){int mid=lo+(hi-lo+1)/2;
            for(int i=0;i<counts.length;i++)counts[i]=Math.max(minimum[i],Math.min(mid,hosts.get(i).limit));
            if(fits(counts))lo=mid;else hi=mid-1;
        }
        for(int i=0;i<counts.length;i++)counts[i]=Math.max(minimum[i],Math.min(lo,hosts.get(i).limit));
        fill(counts);return counts;
    }
    private int maxOn(int[] counts,int i,int step){
        int old=counts[i],lo=0,hi=(hosts.get(i).limit-old)/step;
        while(lo<hi){int mid=lo+(hi-lo+1)/2;counts[i]=old+mid*step;if(fits(counts))lo=mid;else hi=mid-1;}
        counts[i]=old+lo*step;return counts[i];
    }
    private int[] packed(int step){
        int[] counts=minimum.clone();List<Integer> order=new ArrayList<>();
        for(int i=0;i<counts.length;i++)order.add(i);
        order.sort(Comparator.<Integer>comparingInt(i->hosts.get(i).limit).reversed().thenComparingInt(i->i));
        for(int i:order)maxOn(counts,i,step);
        fill(counts);return counts;
    }
    private void rebalance(int[] counts,int quantum){
        boolean changed;
        do{
            changed=false;
            outer:for(int a=0;a<counts.length;a++)for(int b=0;b<counts.length;b++){
                int delta=Math.min(counts[a]-minimum[a],Math.min((counts[a]-counts[b])/2,hosts.get(b).limit-counts[b]));
                if(delta<=0)continue;
                for(int move:new int[]{delta,Math.min(delta,quantum),1}){
                    counts[a]-=move;counts[b]+=move;
                    if(fits(counts)){changed=true;break outer;}
                    counts[a]+=move;counts[b]-=move;
                }
            }
        }while(changed);
    }
    private long upper(){
        long sum=0;Map<Integer,Long> byRack=new HashMap<>();long held=0;Map<Integer,Long> heldRack=new HashMap<>();
        for(Host h:hosts){sum+=h.limit;byRack.merge(ledger.nodes.get(ledger.index.get(h.id)).rack,(long)h.limit,Long::sum);}
        if(task.net<=0)return sum;
        for(PoolResources.Device d:ledger.links){long n=ledger.held.getOrDefault(d.key(),0);held+=n;heldRack.merge(ledger.nodes.get(ledger.index.get(d.server)).rack,n,Long::sum);}
        long rackLimit=0;for(Map.Entry<Integer,Long> e:byRack.entrySet())
            rackLimit+=Math.min(e.getValue(),Math.max(0,(long)ledger.caps[e.getKey()]-heldRack.getOrDefault(e.getKey(),0L))*10/task.net);
        return Math.min(sum,Math.min(rackLimit,Math.max(0,(long)ledger.wan-held)*10/task.net));
    }
    // Bounded refinement for small, complicated routed networks. Do not run
    // an unbounded combinatorial search on the Minecraft server thread.
    private int budget;
    private int[] best;
    private void refine(int[] counts,int i,long used,long[] suffix,long target){
        if(budget<=0||total(best)>=target||used+suffix[i]<=total(best))return;
        if(i==counts.length){if(better(counts,best))best=counts.clone();return;}
        int high=(int)Math.min(hosts.get(i).limit,target-used);
        for(int n=high;n>=minimum[i]&&budget>0;n--){
            if(used+n+suffix[i+1]<=total(best))break;
            counts[i]=n;budget--;
            if(fits(counts))refine(counts,i+1,used+n,suffix,target);
            counts[i]=minimum[i];if(total(best)>=target)break;
        }
    }
    /** Reject replacement units that would exceed the target PSU even if compute slots are free. */
    private boolean powerFits(Host host,int units){
        if(units<=0)return true;
        TaskEngine.Node node=ledger.nodes.get(ledger.index.get(host.id));
        BitSet cores=new BitSet();int mask=0;
        List<PoolResources.Binding> added=new ArrayList<>();
        take(added,host.cpu,units*task.cpu);take(added,host.gpu,units*task.gpus);
        Set<String> keys=new HashSet<>();for(PoolResources.Binding b:added)keys.add(FixedResources.key(b));
        for(PoolResources.Device d:ledger.devices.values())if(d.server.equals(host.id)&&
            (ledger.held.getOrDefault(d.key(),0)>0||keys.contains(d.key()))){
            if(d.kind==PoolResources.Kind.CPU)cores.set(d.unit+(d.slot==ServerSpec.CPU2?Part.at(node.parts[ServerSpec.CPU]).cores:0));
            else if(d.kind==PoolResources.Kind.GPU){
                int g=d.unit;for(int k=ServerSpec.PCIE;k<d.slot;k++)g+=Part.at(node.parts[k]).chips;mask|=1<<g;
            }
        }
        return node.inputWatts(node.watts(cores,mask))>=0;
    }
    private List<PoolResources.Binding> allocate(boolean single,int limit){
        if(impossible||single&&required.size()>1||!fits(minimum))return Collections.emptyList();
        int[] counts=new int[hosts.size()];int max=0;
        for(int i=0;i<counts.length;i++){
            Host host=hosts.get(i);host.limit=Math.min(host.limit,limit);
            if(limit!=Integer.MAX_VALUE){
                int lo=0,hi=host.limit;
                while(lo<hi){int mid=lo+(hi-lo+1)/2;if(powerFits(host,mid))lo=mid;else hi=mid-1;}
                host.limit=lo;
            }
            counts[i]=host.limit;max=Math.max(max,counts[i]);
        }
        if(single){
            int[] winner=new int[counts.length];int[] trial=new int[counts.length];
            for(int i=0;i<counts.length;i++){if(!required.isEmpty()&&minimum[i]==0)continue;maxOn(trial,i,1);if(better(trial,winner))winner=trial.clone();trial[i]=0;}
            counts=winner;
        }else if(!fits(counts)){
            counts=balanced(max);
            int quantum=1;while((long)quantum*task.net%10!=0)quantum++;
            long target=upper();
            if(total(counts)<target){
                int[] candidate=packed(quantum);if(better(candidate,counts))counts=candidate;
                if(quantum!=1&&total(counts)<target){candidate=packed(1);if(better(candidate,counts))counts=candidate;}
                if(total(counts)<target&&counts.length<=8){
                    long[] suffix=new long[counts.length+1];for(int i=counts.length-1;i>=0;i--)suffix[i]=suffix[i+1]+hosts.get(i).limit;
                    budget=256;best=counts;refine(minimum.clone(),0,0,suffix,target);counts=best;
                }
                rebalance(counts,quantum);
            }
        }
        // Removing complete units cannot increase any resource or route demand.
        // Keep at most the failed unit count, never auto-expand an existing task.
        long excess=Math.max(0,total(counts)-limit);
        for(int i=counts.length-1;i>=0&&excess>0;i--){
            int remove=(int)Math.min(excess,counts[i]-minimum[i]);counts[i]-=remove;excess-=remove;
        }
        List<PoolResources.Binding> result=new ArrayList<>();
        for(int i=0;i<counts.length;i++){
            int n=counts[i];if(n<=0)continue;Host h=hosts.get(i);
            take(result,h.cpu,n*task.cpu);take(result,h.gpu,n*task.gpus);take(result,h.ram,n*task.ram);storage(result,h,n);
        }
        result.addAll(network(counts));
        return result;
    }
}

/** Pure failover helpers; all surviving physical reservations stay exactly where they are. */
final class PoolFailover {
    private PoolFailover(){}
    static int units(TaskEngine.Task job,Collection<PoolResources.Binding> bindings){
        Map<UUID,long[]> byHost=new HashMap<>();
        Workload w=Workload.at(job.type);
        for(PoolResources.Binding b:bindings){
            long[] a=byHost.computeIfAbsent(b.server,k->new long[6]);
            switch(b.kind){
                case CPU:a[0]+=b.amount;break;
                case GPU:if(Part.at(b.model).gb>=w.vram)a[1]+=b.amount;break;
                case RAM:a[2]+=b.amount;break;
                case NETWORK:a[5]+=10L*b.amount;break;
                default:a[3]+=b.amount;a[4]+=b.io;break;
            }
        }
        long total=0;int[] req={job.cpu,job.gpus,job.ram,job.disk,w.io,job.net};
        for(long[] a:byHost.values()){
            long n=Long.MAX_VALUE;
            for(int i=0;i<req.length;i++)if(req[i]>0)n=Math.min(n,a[i]/req[i]);
            if(n!=Long.MAX_VALUE)total=Math.min(Integer.MAX_VALUE,total+n);
        }
        return (int)total;
    }
    static int lost(TaskEngine.Task job,UUID server){
        List<PoolResources.Binding> bindings=new ArrayList<>();
        for(PoolResources.Binding b:job.bindings)if(server.equals(b.server))bindings.add(b);
        return units(job,bindings);
    }
    static List<PoolResources.Binding> replacement(TaskEngine.Task job,FixedResources.Ledger ledger,boolean single,int count){
        TaskEngine.Task draft=new TaskEngine.Task(job.id,job.type);
        draft.pool=job.pool;draft.cpu=job.cpu;draft.gpus=job.gpus;draft.ram=job.ram;draft.disk=job.disk;draft.net=job.net;draft.base=job.base;
        draft.enabled=true;
        draft.bindings.addAll(MaxResourceAllocator.allocateUpTo(draft,ledger,single,count));
        FixedResources.Evaluation evaluated=FixedResources.evaluate(draft,ledger,true);
        return evaluated.error.isEmpty()?evaluated.committed:Collections.emptyList();
    }
    static List<PoolResources.Binding> merge(Collection<PoolResources.Binding> original,Collection<PoolResources.Binding> extra){
        Map<String,PoolResources.Binding> result=new LinkedHashMap<>();
        for(PoolResources.Binding b:original)result.put(FixedResources.key(b),b);
        for(PoolResources.Binding b:extra)result.merge(FixedResources.key(b),b,(a,c)->
            new PoolResources.Binding(a.server,a.kind,a.slot,a.unit,a.model,Math.addExact(a.amount,c.amount),Math.addExact(a.io,c.io)));
        return new ArrayList<>(result.values());
    }
}
