package odc;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

public class TaskSystemTest {
    static final UUID owner=UUID.randomUUID(),wallet=UUID.randomUUID();
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static TaskEngine.Result allocate(int type, TaskEngine.Node... nodes){
        TaskEngine.Task t=new TaskEngine.Task(0,type);t.enabled=true;
        return TaskEngine.plan(Arrays.asList(nodes),Collections.singletonList(t),new int[]{100000},100000,Collections.emptyMap(),Collections.emptySet()).tasks.get(0);
    }
    static int part(String name){return ServerSpecTest.model(name);}
    static TaskEngine.Node node(int[] p){return new TaskEngine.Node(UUID.randomUUID(),0,100000,p);}
    static void hardware(){
        int[] p=ServerSpecTest.minimal();check(allocate(0,node(p)).units==2,"budget CPU");
        p[0]=part("ASBrick Rack EP2C612 WS");p[1]=p[ServerSpec.CPU2]=part("InTroll Zeon 2696 v4");
        p[ServerSpec.RAM]=p[ServerSpec.RAM+1]=part("Susung Enterprise 64");
        p[ServerSpec.SATA]=part("Susung Enterprise 8");p[ServerSpec.NVME]=part("Susung 1200 Titan");
        p[ServerSpec.PSU]=p[ServerSpec.PSU+1]=part("SuperMacro 1500 Titanium");
        p[ServerSpec.PCIE]=part("NoVideo Teslo M10");
        p[ServerSpec.PCIE+2]=p[ServerSpec.PCIE+3]=part("NoVideo Teslo P4");
        p[ServerSpec.PCIE+4]=part("Melonox Connect 100");
        check(ServerSpec.cpuCores(p)==88 && ServerSpec.state(4,p)==0,"dual CPU");
        TaskEngine.Node multi=node(p);check(allocate(1,multi).units==6 && allocate(15,multi).units==0,"independent GPU memory");
        check(allocate(10,multi,node(p)).units==2*allocate(10,multi).units,"distributed score");
        TaskEngine.Task a=new TaskEngine.Task(1,1),b=new TaskEngine.Task(2,1);a.enabled=b.enabled=true;
        TaskEngine.Plan plan=TaskEngine.plan(Collections.singletonList(multi),Arrays.asList(a,b),new int[]{1000},1000,Collections.emptyMap(),Collections.emptySet());
        check(plan.tasks.get(1).units+plan.tasks.get(2).units==6,"exclusive reservation");
        p[0]=part("GigaBite SP6 Titan");p[1]=part("AMDead Epyx 9654");p[ServerSpec.CPU2]=0;
        p[ServerSpec.RAM]=part("Susung Enterprise 128");p[ServerSpec.RAM+1]=0;
        p[ServerSpec.PCIE]=part("NoVideo H200X");p[ServerSpec.PCIE+1]=p[ServerSpec.PCIE+2]=p[ServerSpec.PCIE+3]=0;
        check(allocate(15,node(p)).units==1,"AI server");
    }
    static TaskData.Job accept(TaskData d,int rule,long now){
        NBTTagCompound offer=d.market.offer(9,rule,1,now);
        ContractMarket.list(d.market.owner(owner),"Offers").appendTag(offer);
        UUID key=offer.getUniqueId("Key");long before=d.wallet(wallet)[0];
        check(d.market.accept(d,owner,wallet,key,now,PoolResources.id(owner,"GPU Pool"),"GPU Pool"),"accept");
        check(!d.market.accept(d,owner,wallet,key,now,PoolResources.id(owner,"GPU Pool"),"GPU Pool") && d.wallet(wallet)[0]==before-offer.getLong("Fee"),"atomic fee");
        TaskData.Job job=d.jobs.get(d.jobs.size()-1);check(job.pool.equals(PoolResources.id(owner,"GPU Pool"))&&job.poolLabel.equals("GPU Pool")&&!job.auto,"pool assignment");return job;
    }
    static void contracts(){
        long now=System.currentTimeMillis();
        for(int rule=0;rule<8;rule++){
            TaskData d=new TaskData();d.wallet(wallet)[0]=1000000000;TaskData.Job j=accept(d,rule,now);
            j.enabled=true;j.cachedRate=j.terms.getLong("Goal")*TaskEngine.SCALE;j.lastAccounting=now;
            d.settle(j,now+1000);long paid=d.wallet(wallet)[0];d.settle(j,now+2000);
            check(j.terms.hasKey("End") && paid==d.wallet(wallet)[0],"single completion");
            j=accept(d,rule,now);
            if(BalanceEconomy.current().contracts.timed(rule)){long deadline=j.terms.getLong("Deadline");TaskData saved=new TaskData();saved.readFromNBT(d.writeToNBT(new NBTTagCompound()));saved.market.tick(saved,deadline+1);check(saved.jobs.stream().allMatch(k->k.terms.hasKey("End")),"deadline after reload");}
            else if(ContractMarket.continuous(j.terms)){j.terms.setLong("Start",now);d.elapsedMillis=j.terms.getInteger("Grace")+1;d.market.tick(d,now+d.elapsedMillis);check(j.terms.hasKey("End"),"cumulative downtime");}
            else{d.market.end(d,j,"cancelled",0);check(j.terms.hasKey("End"),"cancel");}
        }
        TaskData d=new TaskData();d.market.supply(owner,now);NBTTagCompound stored=d.writeToNBT(new NBTTagCompound());TaskData loaded=new TaskData();loaded.readFromNBT(stored);
        loaded.market.supply(owner,now+1);check(loaded.market.data.equals(d.market.data),"stable offers");
        NBTTagCompound paid=d.market.offer(10,7,1,now);ContractMarket.list(d.market.owner(owner),"Offers").appendTag(paid);
        check(!d.market.accept(d,owner,wallet,paid.getUniqueId("Key"),now,PoolResources.id(owner,"GPU Pool"),"GPU Pool"),"insufficient funds");

        TaskData mature=new TaskData();mature.market.supply(owner,now,()->Long.MAX_VALUE);
        NBTTagList offers=ContractMarket.list(mature.market.owner(owner),"Offers");
        Set<Integer> tiers=new HashSet<>();
        boolean free=false;
        for(int i=0;i<offers.tagCount();i++){
            NBTTagCompound o=offers.getCompoundTagAt(i);
            int tier=Workload.at(o.getInteger("Type")).tier;
            tiers.add(tier);
            free|=tier==1&&o.getBoolean("Introductory")&&o.getLong("Fee")==0&&o.getLong("Duration")==0;
            check(tier>1||o.getInteger("Size")<5,"no multi-hour T1 offers");
        }
        check(tiers.size()==3&&free,"mature market includes all tiers and starter contract");
        BalanceEconomy.Contracts cfg=BalanceEconomy.current().contracts;
        Random sample=new Random(7);
        int early=0,late=0;
        for(int i=0;i<1000;i++){
            if(Workload.at(cfg.pickType(sample,0)).tier==3)early++;
            if(Workload.at(cfg.pickType(sample,Long.MAX_VALUE)).tier==3)late++;
        }
        check(early<100&&late>350,"market adapts to completed world work");
        for(int type:new int[]{12,16}){
            NBTTagCompound regular=mature.market.offer(type,0,1,now),giant=mature.market.offer(type,0,5,now);
            check(giant.getLong("Goal")>=27*regular.getLong("Goal")&&giant.getLong("Pay")>=30*regular.getLong("Pay"),
                "multi-hour contract has scaled Score and reward");
        }
    }
    static void services(){
        TaskData d=new TaskData();TaskData.Job j=new TaskData.Job(0,21,wallet,owner);d.jobs.add(j);
        UUID host=UUID.randomUUID();long now=System.currentTimeMillis();j.enabled=true;j.cachedRate=TaskEngine.SCALE;j.lastAccounting=now-600000;j.machines=Collections.singleton(host);
        d.settle(j,now);check(d.wallet(wallet)[0]==216000,"service interval");
        d.serverStopped(host,false);d.serverStopped(host,false);check(d.wallet(wallet)[0]==0 && d.market.owner(owner).getLong("Debt")==216000,"one penalty, missing payouts and debt");
        j.enabled=true;j.cachedRate=TaskEngine.SCALE;j.machines=Collections.singleton(host);d.maintenance(host,true);check(d.maintenance(host,false)>0,"notice");
        j.notice=now-1;d.serverStopped(host,true);check(d.wallet(wallet)[0]==0 && d.market.owner(owner).getLong("Debt")==216000,"planned stop");
    }
    static void reservations(){
        int[] parts=ServerSpecTest.minimal();parts[1]=part("AMDead Epyx 9654");parts[ServerSpec.RAM]=part("Susung Enterprise 128");
        parts[ServerSpec.SATA]=part("SeaBait Basic 256");
        TaskEngine.Node n=node(parts);
        TaskEngine.Task disk=new TaskEngine.Task(1,9);disk.enabled=true;
        TaskEngine.Plan p=TaskEngine.plan(Collections.singletonList(n),Collections.singletonList(disk),new int[]{10000},10000,Collections.emptyMap(),Collections.emptySet());
        check(p.tasks.get(1).units==2 && p.freeIO[0][ServerSpec.SATA]==0,"HDD bandwidth independent of capacity");
        disk.retained.putAll(p.tasks.get(1).placement);disk.enabled=false;
        p=TaskEngine.plan(Collections.singletonList(n),Collections.singletonList(disk),new int[]{10000},10000,Collections.emptyMap(),Collections.emptySet());
        check(p.disk[0]==128 && p.cpu[0]==0 && p.net[0]==0 && p.freeIO[0][ServerSpec.SATA]==100,"paused storage");
        TaskEngine.Task mining=new TaskEngine.Task(2,0);mining.enabled=true;
        p=TaskEngine.plan(Collections.singletonList(n),Collections.singletonList(mining),new int[]{1},1,Collections.emptyMap(),Collections.emptySet());
        check(p.tasks.get(2).units==1,"fractional Mbit network");
        check(TaskEngine.plan(Collections.singletonList(n),Collections.singletonList(mining),new int[]{1000},0,Collections.emptyMap(),Collections.emptySet()).tasks.get(2).units==0,"network loss");
        check(TaskEngine.plan(Collections.singletonList(n),Collections.singletonList(mining),new int[]{1000},1000,Collections.emptyMap(),Collections.singleton(0)).tasks.get(2).units==0,"power exclusion");
    }
    static void persistence(){
        long now=System.currentTimeMillis();
        TaskData d=new TaskData();TaskData.Job j=new TaskData.Job(1,1,wallet,owner);j.enabled=true;j.cachedRate=2*TaskEngine.SCALE;j.lastAccounting=now;
        j.bindings.add(new PoolResources.Binding(UUID.randomUUID(),PoolResources.Kind.CPU,ServerSpec.CPU,0,part("InTroll CoreX 4770"),1));d.jobs.add(j);d.settle(j,now+15000);check(d.wallet(wallet)[1]==0,"partial interval");
        TaskData restored=new TaskData();restored.readFromNBT(d.writeToNBT(new NBTTagCompound()));TaskData.Job saved=restored.jobs.get(0);
        restored.settle(saved,now+30000);check(restored.wallet(wallet)[1]==0,"no offline reward");saved.cachedRate=2*TaskEngine.SCALE;restored.settle(saved,now+45000);restored.settle(saved,now+45000);
        check(restored.wallet(wallet)[1]==2,"checkpoint pays once after live resumption");
        d=new TaskData();d.market.supply(owner,now);Set<String> combos=new HashSet<>();
        for(int t=9;t<21;t++)for(int rule=0;rule<8;rule++)for(int size=0;size<6;size++){
            NBTTagCompound o=d.market.offer(t,rule,size,now);combos.add(o.getInteger("Type")+"/"+o.getInteger("Rule")+"/"+o.getInteger("Size"));
        }
        check(combos.size()==576,"contract variants");
    }
    static void poolPersistence(){TaskData d=new TaskData();UUID server=UUID.randomUUID();d.pools.put(server,"GPU Pool");TaskData.Job j=new TaskData.Job(0,0,wallet,owner);j.pool=d.poolId(owner,server);j.poolLabel="GPU Pool";j.bindings.add(new PoolResources.Binding(server,PoolResources.Kind.CPU,ServerSpec.CPU,0,1,1));d.jobs.add(j);TaskData copy=new TaskData();copy.readFromNBT(d.writeToNBT(new NBTTagCompound()));check(copy.poolName(server).equals("GPU Pool")&&copy.jobs.get(0).pool.equals(j.pool)&&copy.jobs.get(0).bindings.get(0).server.equals(server),"pool binding persistence");}
    static void lossPause(){
        TaskData d=new TaskData();UUID host=UUID.randomUUID(),other=UUID.randomUUID();
        TaskData.Job mine=new TaskData.Job(1,0,wallet,owner),contract=new TaskData.Job(2,9,wallet,owner),unaffected=new TaskData.Job(3,0,wallet,owner);
        for(TaskData.Job j:Arrays.asList(mine,contract,unaffected)){j.enabled=true;j.cachedRate=100;j.bindings.add(new PoolResources.Binding(j==unaffected?other:host,PoolResources.Kind.CPU,ServerSpec.CPU,0,1,1));d.jobs.add(j);}
        mine.elapsed=1000;mine.pending=12;mine.remainder=3;contract.progress=42;contract.terms.setLong("Goal",500);
        contract.bindings.add(new PoolResources.Binding(host,PoolResources.Kind.HDD,0,0,1,64));
        d.serverStopped(host,false);d.serverStopped(host,false);
        check(!mine.enabled&&!contract.enabled&&unaffected.enabled,"only jobs on stopped server pause");
        check(mine.cachedRate==0&&mine.elapsed==1000&&mine.pending==12&&mine.remainder==3&&contract.progress==42&&contract.bindings.size()==2,"preserve progress and data");
        TaskData restored=new TaskData();restored.readFromNBT(d.writeToNBT(new NBTTagCompound()));
        check(!restored.jobs.get(0).enabled&&!restored.jobs.get(1).enabled&&restored.jobs.get(2).enabled,"pause persists after reload");
        check(restored.jobs.get(1).progress==42&&restored.jobs.get(1).bindings.size()==2,"retained contract resources");
        TaskData f=new TaskData();TaskData.Job flexible=new TaskData.Job(4,0,wallet,owner);
        flexible.pool=PoolResources.id(owner,"pool");flexible.enabled=true;flexible.pending=17;
        int[] parts=ServerSpecTest.minimal();parts[ServerSpec.PCIE]=part("FakeTek G1000");
        TaskEngine.Node dead=new TaskEngine.Node(host,0,1000,parts,flexible.pool);
        TaskEngine.Node healthy=new TaskEngine.Node(other,0,1000,parts,flexible.pool);
        for(TaskEngine.Node n:Arrays.asList(dead,healthy)){
            flexible.bindings.addAll(MaxResourceAllocator.allocateUpTo(flexible,new FixedResources.Ledger(Collections.singletonList(n),new int[]{1000},1000,Collections.emptySet(),Collections.emptyList(),null),false,1));
        }
        check(PoolFailover.units(flexible,flexible.bindings)==2,"two valid units");
        f.jobs.add(flexible);f.serverStopped(host,false);f.serverStopped(host,false);
        check(flexible.enabled&&flexible.terms.getInteger("FailoverPending")==1&&FixedResources.hosts(flexible.bindings).equals(Collections.singleton(other)),"loss queued exactly once; survivor retained");
        TaskData persisted=new TaskData();persisted.readFromNBT(f.writeToNBT(new NBTTagCompound()));
        check(persisted.jobs.get(0).failoverPending()&&persisted.jobs.get(0).pending==17,"pending migration and earnings survive save");
        TaskData.Job recovered=persisted.jobs.get(0);
        persisted.recoverFailover(persisted.jobs,Collections.singletonList(healthy),new int[]{1000},1000,Collections.emptySet(),ignore->bs->true);
        check(recovered.enabled&&!recovered.failoverPending()&&PoolFailover.units(recovered,recovered.bindings)==2&&recovered.terms.getInteger("FailoverLost")==0,"full recovery");
        check(recovered.pending==17&&recovered.promised==2,"no change to accrued reward");
        f.recoverFailover(f.jobs,Collections.singletonList(healthy),new int[]{1000},1000,Collections.emptySet(),ignore->bs->bs.isEmpty());
        check(flexible.enabled&&!flexible.failoverPending()&&PoolFailover.units(flexible,flexible.bindings)==1&&flexible.terms.getInteger("FailoverLost")==1,"no network room: healthy unit survives with warning");
        f.serverStopped(other,false);
        f.recoverFailover(f.jobs,Collections.emptyList(),new int[]{1000},1000,Collections.emptySet(),ignore->bs->true);
        check(!flexible.enabled&&!flexible.failoverPending()&&flexible.bindings.isEmpty()&&flexible.terms.getInteger("FailoverLost")==2,"total loss pauses task once");
    }
    static void balanceIntervals(){
        TaskData d=new TaskData();
        TaskData.Job legacy=new TaskData.Job(1,0,wallet,owner);
        legacy.bindings.add(new PoolResources.Binding(UUID.randomUUID(),PoolResources.Kind.CPU,ServerSpec.CPU,0,1,1));
        legacy.enabled=true;legacy.elapsed=12000;legacy.pending=3;legacy.remainder=1;
        // A world that used a different period finishes the partly elapsed window first.
        legacy.paymentInterval=13000;
        TaskData.Job j=TaskData.readJob(TaskData.writeJob(legacy));
        check(j.paymentInterval==13000&&j.elapsed==12000&&j.pending==3&&j.remainder==1,"old period and fractional amount restored");
        j.cachedRate=1;j.lastAccounting=1000;d.settle(j,2000);
        check(j.paymentInterval==30000&&j.elapsed==0&&d.wallet(wallet)[1]==3&&j.carryNumerator!=null,"fraction preserved when the period changes");
        TaskData.Job decoded=TaskData.readJob(TaskData.writeJob(j));
        check(decoded.carryNumerator.equals(j.carryNumerator)&&decoded.carryDenominator.equals(j.carryDenominator),"exact fraction survives reload");
        TaskData fast=new TaskData(),slow=new TaskData();
        TaskData.Job a=new TaskData.Job(2,0,wallet,owner),b=new TaskData.Job(2,0,wallet,owner);
        for(TaskData.Job job:Arrays.asList(a,b)){
            job.enabled=true;job.cachedRate=TaskEngine.SCALE;job.lastAccounting=1000;
        }
        a.paymentInterval=1000;b.paymentInterval=30000;
        fast.settle(a,61000);slow.settle(b,61000);
        check(fast.wallet(wallet)[1]+a.pending==slow.wallet(wallet)[1]+b.pending&&a.remainder==b.remainder&&a.remainder>0,
            "payout cadence preserves sub-milli KC accrual");
    }
    static void balanceReservations(){
        TaskData d=new TaskData();
        int[] parts=ServerSpecTest.minimal();
        Part cpu=Part.at(parts[ServerSpec.CPU]);
        TaskData.Job job=new TaskData.Job(1,9,wallet,owner);
        UUID host=UUID.randomUUID();
        job.enabled=true;job.progress=88;job.terms.setLong("Goal",500);job.terms.setLong("Pay",7000);job.terms.setLong("Fee",200);
        job.bindings.add(new PoolResources.Binding(host,PoolResources.Kind.CPU,ServerSpec.CPU,cpu.cores-1,cpu.index,1));
        job.bindings.add(new PoolResources.Binding(host,PoolResources.Kind.HDD,ServerSpec.SATA,0,parts[ServerSpec.SATA],5));
        d.jobs.add(job);
        BalanceData base=BalanceCatalog.defaults().data;
        BalanceCatalog different=new BalanceCatalog(BalanceData.merge(base,null,BalanceProfilesTest.profile(base,"fewer_cores",
            BalanceProfilesTest.overrides(Part.Kind.CPU.file,"odc:"+cpu.id,"cores",cpu.cores-1))));
        try{
            BalanceCatalog.activateServer(different);
            TaskEngine.Node node=new TaskEngine.Node(host,0,1000,parts);
            BalanceReservations.revalidate(d,d.jobs,Collections.singleton(host),Collections.singletonList(node),1,different.data.checksum);
            check(!job.enabled&&job.bindings.size()==2&&job.progress==88,"invalid core pauses and retains storage");
            check(job.terms.getLong("Pay")==7000&&job.terms.getLong("Fee")==200,"accepted obligations survive");
            OfflineState.Snapshot old=new OfflineState.Snapshot();
            old.balanceChecksum=BalanceCatalog.LEGACY_CHECKSUM;
            check(!OfflineState.balanceMatches(old),"stale virtual snapshot ineligible");
        }finally{BalanceCatalog.activateServer(null);}
    }
    static void balanceMigration()throws Exception{
        java.nio.file.Path config=java.nio.file.Files.createTempDirectory("odc-legacy-forge");
        java.lang.reflect.Field gameDir=net.minecraftforge.fml.relauncher.FMLInjectionData.class.getDeclaredField("minecraftHome");
        gameDir.setAccessible(true);
        Object previous=gameDir.get(null);
        gameDir.set(null,config.toFile());
        try{
            java.nio.file.Path cfg=config.resolve("odc.cfg");
            java.nio.file.Files.write(cfg,Collections.singletonList("energy {\n    I:transformerT1Watts=6910\n}"));
            LegacyBalance.migrate(config,cfg);
            java.nio.file.Files.write(cfg,Collections.singletonList("energy {\n    I:transformerT1Watts=7000\n}"));
            LegacyBalance.migrate(config,cfg);
            java.nio.file.Path root=BalanceProfiles.root(config);
            check(BalanceProfiles.load(root).infrastructure.transformerWatts(1)==6910,"Forge config is imported once");
            check(java.nio.file.Files.isRegularFile(root.resolve("backups/odc.cfg")),"Forge config backup");
        }finally{
            gameDir.set(null,previous);
            try(java.util.stream.Stream<java.nio.file.Path> walk=java.nio.file.Files.walk(config)){
                for(java.nio.file.Path path:walk.sorted(Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.delete(path);
            }
        }
    }
    public static void main(String[] args)throws Exception{poolPersistence();hardware();contracts();services();reservations();persistence();lossPause();balanceIntervals();balanceReservations();balanceMigration();System.out.println("PASS task system");}
}
