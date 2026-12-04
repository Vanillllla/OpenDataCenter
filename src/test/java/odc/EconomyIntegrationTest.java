package odc;

import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import static odc.EconomyStore.*;

public final class EconomyIntegrationTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static UUID id(){return UUID.randomUUID();}
    static TaskData.Job job(int n,int type,UUID anchor,UUID owner,UUID host){
        TaskData.Job j=new TaskData.Job(n,type,anchor,owner);j.enabled=true;
        j.bindings.add(new PoolResources.Binding(host,PoolResources.Kind.CPU,ServerSpec.CPU,0,1,1));
        return j;
    }
    static TaskEngine.Result result(UUID host,boolean full){
        TaskEngine.Result r=new TaskEngine.Result();r.rate=TaskEngine.SCALE;r.full=full;r.units=1;r.work=1;r.machines.add(host);return r;
    }
    static void recovery(Path path)throws Exception{
        UUID owner=id(),anchor=id(),host=id(),center,mineKey,contractKey;
        NBTTagCompound stale;
        TaskData d=new TaskData();
        d.wallet(anchor)[0]=10000;d.wallet(anchor)[1]=3000;d.market.owner(owner).setLong("Debt",100);
        TaskData.Job mining=job(1,0,anchor,owner,host),contract=job(2,9,anchor,owner,host);
        mining.elapsed=29000;mining.pending=1000;
        contract.terms.setLong("Goal",1);contract.terms.setLong("Pay",2000);contract.terms.setInteger("Rule",0);
        d.jobs.add(mining);d.jobs.add(contract);d.next=3;
        mineKey=mining.terms.getUniqueId("Key");contractKey=contract.terms.getUniqueId("Key");
        stale=d.writeToNBT(new NBTTagCompound()).copy();
        try(EconomyStore store=open(path)){
            d.attachFinanceForTest(store,"dimension:0");center=store.binding(member("controller",anchor));
            check(center!=null&&store.account(center).nc==10000&&store.account(center).kc==3000&&store.account(center).debt==100,"legacy balances and debt");
            d.clock();check(d.financialJob(mining,center),"bind mining");d.account(mining,result(host,false));d.finishCycle();
            check(store.account(center).kc==3000&&mining.pending==1000&&store.totalScore()==0,"unconfirmed resources produce no reward or score");
            d.clock();check(d.financialJob(mining,center)&&d.financialJob(contract,center),"bind tasks");
            d.account(mining,result(host,true));d.account(mining,result(host,true));d.account(contract,result(host,true));d.finishCycle();
            check(store.account(center).nc==11900&&store.account(center).kc==4000&&store.account(center).debt==0,"one funded interval, contract and debt repayment");
            check(store.totalScore()==2*EconomyStore.SCORE_SCALE,"confirmed mining equivalent and capped contract score counted once");
            check(store.taskMark(mineKey).revision==1&&store.taskMark(contractKey).revision==1,"durable task revisions");
            check(!d.jobs.contains(contract),"completed contract removed");
        }
        try(EconomyStore store=open(path)){
            TaskData recovered=new TaskData();recovered.readFromNBT(stale);recovered.attachFinanceForTest(store,"dimension:0");
            check(store.account(center).nc==11900&&store.account(center).kc==4000,"no repeated migration");
            check(recovered.jobs.size()==1&&recovered.jobs.get(0).terms.getUniqueId("Key").equals(mineKey),"recover completed contract and active job");
            TaskData.Job m=recovered.jobs.get(0);check(m.pending==0&&m.elapsed==0&&m.financeRevision==1,"recover paid interval instead of stale NBT");
            check(store.account(center).kc==4000,"no income without a simulation tick");
            recovered.clock();check(recovered.financialJob(m,center),"rebind same center");recovered.account(m,result(host,true));recovered.finishCycle();
            check(store.account(center).kc==4000&&store.account(center).nc==11900,"next second does not repay same interval");
            check(store.totalScore()==3*EconomyStore.SCORE_SCALE,"global score persisted and continues");
            UUID other=store.resolveCenter(owner,Collections.singletonList(member("controller",id())),true);
            check(!recovered.financialJob(m,other),"task cannot change financial center");
        }
    }
    static void durableLoss(Path path)throws Exception{
        UUID owner=id(),anchor=id(),host=id(),key;
        NBTTagCompound stale;
        TaskData data=new TaskData();data.wallet(anchor)[1]=100;
        TaskData.Job j=job(1,0,anchor,owner,host);data.jobs.add(j);key=j.terms.getUniqueId("Key");
        stale=data.writeToNBT(new NBTTagCompound()).copy();
        try(EconomyStore store=open(path)){
            data.attachFinanceForTest(store,"dimension:0");
            UUID center=store.binding(member("controller",anchor));
            check(data.financialJob(j,center),"bind before loss");
            j.pending=12;j.elapsed=1000;
            data.pauseForLoss(j,false,"Data cable disconnected",EventJournal.Category.NETWORK);
            check(!j.enabled&&j.pending==12&&store.taskMark(key)!=null,"durable pause");
        }
        try(EconomyStore store=open(path)){
            TaskData recovered=new TaskData();recovered.readFromNBT(stale);recovered.attachFinanceForTest(store,"dimension:0");
            TaskData.Job paused=recovered.jobs.get(0);
            check(!paused.enabled&&paused.pending==12&&paused.elapsed==1000,"stale NBT cannot resume cut task");
        }
    }
    static void upgradeReset(Path path)throws Exception{
        UUID owner=id(),anchor=id(),host=id(),otherAnchor=id(),key,otherKey,center;
        TaskData.Job running=job(3,0,anchor,owner,host);
        running.balanceChecksum=BalanceProfiles.resolve(path,"easy").data.checksum;
        String easyChecksum=BalanceProfiles.resolve(path,"easy").data.checksum;
        check(!TaskData.resetForUpgrade(running,ODC.VERSION,easyChecksum)&&running.enabled&&running.bindings.size()==1,
            "equal effective profiles keep active tasks and their resources");
        TaskData first=new TaskData(),other=new TaskData();
        TaskData.Job mining=job(1,0,anchor,owner,host),service=job(2,21,otherAnchor,owner,host);
        first.wallet(anchor)[0]=1000;other.wallet(otherAnchor)[0]=500;
        first.jobs.add(mining);other.jobs.add(service);
        key=mining.terms.getUniqueId("Key");otherKey=service.terms.getUniqueId("Key");
        NBTTagCompound stale,staleOther;
        try(EconomyStore store=open(path)){
            first.attachFinanceForTest(store,"dimension:0");other.attachFinanceForTest(store,"dimension:7");
            center=store.binding(member("controller",anchor));
            check(first.financialJob(mining,center)&&other.financialJob(service,store.binding(member("controller",otherAnchor))),"bind before upgrade");
            mining.allocationVersion="0.7.6.5-alpha";mining.pending=123;mining.elapsed=1000;mining.remainder=456;
            mining.retained.put(host,new int[ServerSpec.PSU]);mining.manual.put(host,new TaskEngine.Limit());mining.machines=Collections.singleton(host);
            service.balanceChecksum="different-profile";service.pending=987;service.elapsed=2000;service.terms.setLong("Start",1);
            first.checkpoint(mining);other.checkpoint(service);
            stale=first.writeToNBT(new NBTTagCompound()).copy();staleOther=other.writeToNBT(new NBTTagCompound()).copy();
        }
        try(EconomyStore store=open(path)){
            long score=store.totalScore();FinanceRuntime.resetStoredAllocations(store);
            check(store.taskMark(key).revision==2&&store.taskMark(otherKey).revision==2,"all dimensions and profile-only change reset durably");
            FinanceRuntime.resetStoredAllocations(store);
            check(store.taskMark(key).revision==2&&store.taskMark(otherKey).revision==2,"same version/profile idempotent");
            TaskData restored=new TaskData();restored.readFromNBT(stale);restored.attachFinanceForTest(store,"dimension:0");
            TaskData.Job paused=restored.jobs.get(0);
            check(!paused.enabled&&paused.bindings.isEmpty()&&paused.retained.isEmpty()&&paused.manual.isEmpty()&&paused.machines.isEmpty(),"stale NBT cannot restore reservations");
            check(paused.pending==123&&paused.elapsed==1000&&paused.remainder==456&&paused.allocationReset(),"earned fraction retained");
            TaskData remote=new TaskData();remote.readFromNBT(staleOther);remote.attachFinanceForTest(store,"dimension:7");
            TaskData.Job s=remote.jobs.get(0);check(!s.enabled&&s.bindings.isEmpty()&&s.pending==987&&s.elapsed==2000,"service pause without interruption loss");
            check(store.account(center).nc==1000&&store.totalScore()==score,"no financial operations or score change");
            // A new allocation stamped with the current version survives a normal restart.
            paused.bindings.add(new PoolResources.Binding(host,PoolResources.Kind.CPU,ServerSpec.CPU,0,1,1));
            paused.enabled=true;paused.terms.removeTag("AllocationReset");restored.checkpoint(paused);
            FinanceRuntime.resetStoredAllocations(store);
            check(store.taskMark(key).revision==3,"new allocation survives ordinary restart");
        }
    }
    static void contractDebt(Path path)throws Exception{
        UUID owner=id(),anchor=id(),host=id(),center;
        TaskData data=new TaskData();
        data.wallet(anchor)[0]=20000;
        TaskData.Job failed=job(1,9,anchor,owner,host),paid=job(2,9,anchor,owner,host);
        failed.terms.setLong("FailurePenalty",70000);
        paid.terms.setLong("Goal",1);paid.terms.setLong("Pay",60000);
        data.jobs.add(failed);data.jobs.add(paid);
        NBTTagCompound stale=data.writeToNBT(new NBTTagCompound());
        try(EconomyStore store=open(path)){
            data.attachFinanceForTest(store,"dimension:0");
            center=store.binding(member("controller",anchor));
            check(data.financialJob(failed,center)&&data.financialJob(paid,center),"bind contract accounts");
            data.market.end(data,failed,"deadline",failed.terms.getLong("FailurePenalty"));
            data.market.end(data,failed,"deadline",failed.terms.getLong("FailurePenalty"));
            check(store.account(center).nc==0&&store.account(center).debt==50000&&
                store.account(center).withdrawable(EconomyStore.Currency.NCOIN)==0,"deadline debt once");
            data.clock();
            check(data.financialJob(paid,center),"authorize confirmed payout in settlement cycle");
            data.account(paid,result(host,true));data.finishCycle();
            check(store.account(center).nc==10000&&store.account(center).debt==0,"next confirmed payout repays debt");
        }
        try(EconomyStore store=open(path)){
            TaskData recovered=new TaskData();recovered.readFromNBT(stale);
            recovered.attachFinanceForTest(store,"dimension:0");
            check(store.account(center).nc==10000&&store.account(center).debt==0&&recovered.jobs.isEmpty(),"stale tasks cannot replay a penalty or its repayment");
        }
    }
    static void concurrentServices(Path path)throws Exception{
        UUID owner=id(),anchor=id();
        TaskEngine.Node a=FixedResourcesTest.node(601,0,FixedResourcesTest.POOL),b=FixedResourcesTest.node(602,1,FixedResourcesTest.OTHER);
        List<TaskEngine.Node> nodes=Arrays.asList(a,b);
        TaskData data=new TaskData();data.wallet(anchor)[0]=1000000;
        TaskData.Job one=new TaskData.Job(601,24,anchor,owner),two=new TaskData.Job(602,24,anchor,owner);
        one.pool=a.pool;two.pool=b.pool;one.enabled=true;two.enabled=true;
        one.bindings.addAll(FixedResourcesTest.mail(one.id,a).bindings);
        two.bindings.addAll(FixedResourcesTest.mail(two.id,b).bindings);
        List<TaskEngine.Task> planned=new ArrayList<>();planned.add(one);
        FixedResourcesTest.commit(one,nodes,planned);
        data.jobs.add(one);
        try(EconomyStore store=open(path)){
            data.attachFinanceForTest(store,"dimension:0");
            UUID center=store.binding(member("controller",anchor));
            check(center!=null,"service center");
            data.clock();check(data.financialJob(one,center),"first service bound");
            TaskEngine.Plan p=FixedResourcesTest.run(nodes,planned,one.id);
            data.account(one,p.tasks.get(one.id));data.finishCycle();
            check(one.enabled&&one.promised==1,"first service running");
            planned.add(two);FixedResourcesTest.commit(two,nodes,planned);data.jobs.add(two);
            data.clock();check(data.financialJob(one,center)&&data.financialJob(two,center),"independent task bindings");
            p=FixedResourcesTest.run(nodes,planned,one.id,two.id);
            data.account(one,p.tasks.get(one.id));data.account(two,p.tasks.get(two.id));data.finishCycle();
            check(one.enabled&&two.enabled&&!one.terms.getBoolean("Fault")&&!two.terms.getBoolean("Fault"),"parallel services do not trigger SLA");
            check(one.elapsed==2000&&two.elapsed==1000&&store.account(center).nc==1000000&&store.account(center).debt==0,"separate accrual and no penalty");
            check(store.taskMark(one.terms.getUniqueId("Key"))!=null&&store.taskMark(two.terms.getUniqueId("Key"))!=null,"separate durable records");
            data.clock();check(data.financialJob(one,center)&&data.financialJob(two,center),"next cycle");
            p=FixedResources.plan(nodes,planned,new HashSet<>(Arrays.asList(one.id,two.id)),FixedResourcesTest.CAPS,1000,Collections.singleton(0));
            data.account(one,p.tasks.get(one.id));data.account(two,p.tasks.get(two.id));data.finishCycle();
            check(!one.enabled&&one.terms.getBoolean("Fault")&&two.enabled&&!two.terms.getBoolean("Fault"),"only genuine lost service interrupts");
        }
    }
    static void marketAcceptance(Path path)throws Exception{
        UUID owner=id(),anchor=id(),host=id(),pool=id(),center,freeKey,paidKey;
        TaskData d=new TaskData();long now=d.now();
        try(EconomyStore store=open(path)){
            center=store.resolveCenter(owner,Arrays.asList(member("controller",anchor),member("server",host)),true);
            UUID other=store.resolveCenter(owner,Collections.singletonList(member("controller",id())),true);
            d.attachFinanceForTest(store,"dimension:0");
            NBTTagCompound free=d.market.offer(9,0,1,now);free.setLong("Fee",0);freeKey=free.getUniqueId("Key");
            ContractMarket.list(d.market.owner(owner),"Offers").appendTag(free);
            check(d.market.acceptJob(d,owner,anchor,freeKey,now,pool,"Pool",other)==null,"reject unrelated center");
            check(d.next==0&&d.jobs.isEmpty(),"failed acceptance does not consume job ID");
            TaskData.Job accepted=d.market.acceptJob(d,owner,anchor,freeKey,now,pool,"Pool",center);
            check(accepted!=null&&d.jobs.get(0)==accepted&&store.taskMark(freeKey)!=null,"free contract persisted at zero balance");
            TaskConsole console=new TaskConsole();console.section=2;console.selected=freeKey;console.type=9;
            console.openAcceptedContract(accepted);
            check(console.assigning&&console.section==0&&console.selected.equals(freeKey)&&console.draftPool.equals(pool),"direct resource editor transition");
            check(console.selectionExists(d,owner,d.jobs,now)&&!accepted.enabled,"accepted selection remains valid without starting automatically");
            check(d.market.acceptJob(d,owner,anchor,freeKey,now,pool,"Pool",center)==null&&d.jobs.size()==1,"replay cannot create another contract");
            store.postSystem(Operation.credit("contract-funding",Kind.CREDIT,EconomyStore.Currency.NCOIN,100,center,owner.toString(),0,null));
            NBTTagCompound paid=d.market.offer(9,0,1,now);paid.setLong("Fee",40);paidKey=paid.getUniqueId("Key");
            ContractMarket.list(d.market.owner(owner),"Offers").appendTag(paid);
            TaskData.Job second=d.market.acceptJob(d,owner,anchor,paidKey,now,pool,"Pool",center);
            check(second!=null&&store.account(center).nc==60&&store.taskMark(paidKey)!=null,"paid contract exact debit and checkpoint");
            check(d.market.acceptJob(d,owner,anchor,paidKey,now,pool,"Pool",center)==null&&store.account(center).nc==60,"paid replay cannot debit twice");
            TaskData.Job mine=new TaskData.Job(d.next,0,anchor,owner),service=new TaskData.Job(d.next+1,21,anchor,owner);
            check(d.financialJob(mine,center)&&d.financialJob(service,center),"mining and service can bind to verified center");
        }
        try(EconomyStore store=open(path)){
            TaskData recovered=new TaskData();recovered.attachFinanceForTest(store,"dimension:0");
            check(TaskConsole.find(recovered.jobs,freeKey)!=null&&TaskConsole.find(recovered.jobs,paidKey)!=null,"accepted contracts recovered");
            check(store.account(center).nc==60,"recovery does not charge again");
        }
    }
    static void sharedMarket(Path path)throws Exception{
        UUID oldOwner=id(),anchor=id(),host=id(),pool=id(),center,key;
        TaskData d=new TaskData();long now=d.now();
        try(EconomyStore store=open(path)){
            center=store.resolveCenter(oldOwner,Arrays.asList(member("controller",anchor),member("server",host)),true);
            d.attachFinanceForTest(store,"dimension:0");
            NBTTagCompound offer=d.market.offer(9,0,1,now);offer.setLong("Fee",0);key=offer.getUniqueId("Key");
            ContractMarket.list(d.market.owner(center),"Offers").appendTag(offer);
            TaskData.Job accepted=d.market.acceptJob(d,center,anchor,key,now,pool,"Pool",center);
            check(accepted!=null&&center.equals(accepted.owner)&&store.taskMark(key)!=null,"shared market contract binds to account rather than legacy player");
            TaskData.Job mine=new TaskData.Job(d.next,0,anchor,center),service=new TaskData.Job(d.next+1,21,anchor,center);
            check(d.financialJob(mine,center)&&d.financialJob(service,center),"shared mining/service binding works with legacy account");
        }
        try(EconomyStore store=open(path)){
            TaskData recovered=new TaskData();recovered.attachFinanceForTest(store,"dimension:0");
            check(TaskConsole.find(recovered.jobs,key)!=null&&center.equals(store.binding(member("task",key))),"shared contract recovered without builder identity");
        }
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-integration-");
        try{sharedMarket(root.resolve("shared-market"));marketAcceptance(root.resolve("market-acceptance"));recovery(root.resolve("recovery"));durableLoss(root.resolve("loss"));upgradeReset(root.resolve("upgrade"));contractDebt(root.resolve("contract-debt"));concurrentServices(root.resolve("parallel-services"));System.out.println("PASS economy integration: migration, funded payment, debt, stale NBT, replay and immutable task binding");}
        finally{EconomyStoreTest.cleanup(root);}
    }
}
