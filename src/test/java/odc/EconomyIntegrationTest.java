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
        mining.elapsed=29000;mining.pending=967;
        contract.terms.setLong("Goal",1);contract.terms.setLong("Pay",2000);contract.terms.setInteger("Rule",0);
        d.jobs.add(mining);d.jobs.add(contract);d.next=3;
        mineKey=mining.terms.getUniqueId("Key");contractKey=contract.terms.getUniqueId("Key");
        stale=d.writeToNBT(new NBTTagCompound()).copy();
        try(EconomyStore store=open(path)){
            d.attachFinanceForTest(store,"dimension:0");center=store.binding(member("controller",anchor));
            check(center!=null&&store.account(center).nc==10000&&store.account(center).kc==3000&&store.account(center).debt==100,"legacy balances and debt");
            d.clock();check(d.financialJob(mining,center),"bind mining");d.account(mining,result(host,false));d.finishCycle();
            check(store.account(center).kc==3000&&mining.pending==967&&store.totalScore()==0,"unconfirmed resources produce no reward or score");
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
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-integration-");
        try{ContractMarket.mineFactor=1;ContractMarket.scoreFactor=1;recovery(root.resolve("recovery"));durableLoss(root.resolve("loss"));System.out.println("PASS economy integration: migration, funded payment, debt, stale NBT, replay and immutable task binding");}
        finally{EconomyStoreTest.cleanup(root);}
    }
}
