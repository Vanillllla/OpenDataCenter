package odc;
import static odc.EventJournal.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import net.minecraft.nbt.*;

/** Offers and lifecycle records; monetary effects are committed through TaskData/FinanceRuntime. */
final class ContractMarket {
    NBTTagCompound data=new NBTTagCompound();
    final Random random=new Random();
    static final String[] CLIENTS={"Meridian Compute","Northbyte Labs","Copperline Media","Orchid Storage","Atlas Dynamics","Polar Relay"};
    static boolean continuous(NBTTagCompound terms){
        return terms.hasKey("Continuous")?terms.getBoolean("Continuous"):BalanceEconomy.current().contracts.continuous(terms.getInteger("Rule"));
    }
    static double factor(int type){return BalanceEconomy.current().factor(type);}
    private static long rounded(BigDecimal value){return value.setScale(0,RoundingMode.HALF_UP).longValueExact();}
    NBTTagCompound owner(UUID owner){
        String key=owner.toString();
        if(!data.hasKey(key))data.setTag(key,new NBTTagCompound());
        return data.getCompoundTag(key);
    }
    static NBTTagList list(NBTTagCompound n,String key){
        if(!n.hasKey(key))n.setTag(key,new NBTTagList());
        return n.getTagList(key,10);
    }
    NBTTagCompound offer(int type,int rule,int size,long now) {
        BalanceEconomy economy=BalanceEconomy.current();
        BalanceEconomy.Contracts settings=economy.contracts;
        NBTTagCompound n=new NBTTagCompound();
        n.setUniqueId("Key",UUID.randomUUID());n.setInteger("Type",type);n.setInteger("Rule",rule);n.setInteger("Size",size);
        n.setString("Company",CLIENTS[random.nextInt(CLIENTS.length)]);
        n.setLong("Goal",economy.contractGoal(type,size));
        BigDecimal standard=economy.contractStandard(type,size);
        n.setLong("Fee",rounded(standard.multiply(settings.fee(rule))));n.setLong("Pay",rounded(standard.multiply(settings.reward(rule))));
        n.setLong("FailurePenalty",rounded(BigDecimal.valueOf(n.getLong("Pay")).multiply(settings.penalty(rule))));
        n.setLong("Expires",now+(settings.expiresMin+random.nextInt(settings.expiresMax-settings.expiresMin+1))*60000L);
        if(settings.timed(rule)){
            int i=random.nextInt(settings.deadlineCount());
            double referenceMinutes=12*settings.goal(size).doubleValue()*32/settings.deadlineSizingCores;
            while(i+1<settings.deadlineCount()&&settings.deadlineMinutes(i)<1.3*referenceMinutes)i++;
            n.setLong("Duration",settings.deadlineMinutes(i)*60000L);n.setInteger("Bonus",random.nextInt(settings.bonusPercent+1));
        }
        boolean continuous=settings.continuous(rule);
        n.setBoolean("Continuous",continuous);
        n.setBoolean("Fixed",continuous&&random.nextInt(100)<settings.fixedPercent);
        n.setBoolean("Pinned",continuous&&random.nextInt(100)<settings.pinnedPercent);
        n.setBoolean("Single",random.nextInt(100)<settings.singlePercent);
        n.setInteger("Grace",settings.graceSeconds(random)*1000);
        return n;
    }
    void supply(UUID owner,long now){supply(owner,now,()->0);}
    void supply(UUID owner,long now,java.util.function.LongSupplier worldScore){
        NBTTagCompound book=owner(owner);
        if(now<book.getLong("Refresh"))return;
        BalanceEconomy.Contracts settings=BalanceEconomy.current().contracts;
        book.setLong("Refresh",now+settings.refreshSeconds*1000L);
        NBTTagList offers=list(book,"Offers");
        for(int i=offers.tagCount()-1;i>=0;i--)if(offers.getCompoundTagAt(i).getLong("Expires")<=now)offers.removeTag(i);
        boolean[] present=new boolean[4];
        boolean introductory=false;
        for(int i=0;i<offers.tagCount();i++){
            NBTTagCompound o=offers.getCompoundTagAt(i);
            present[Workload.at(o.getInteger("Type")).tier]=true;
            introductory|=o.getBoolean("Introductory");
        }
        if(!introductory&&offers.tagCount()<settings.offersPerPlayer){
            NBTTagCompound o=offer(settings.pickTier(random,1,true),0,1,now);
            o.setBoolean("Introductory",true);
            offers.appendTag(o);
            present[1]=true;
        }
        for(int tier=1;tier<=3&&offers.tagCount()<settings.offersPerPlayer;tier++){
            if(!present[tier])addOffer(offers,settings.pickTier(random,tier,false),settings,now);
        }
        long score=offers.tagCount()<settings.offersPerPlayer?worldScore.getAsLong():0;
        while(offers.tagCount()<settings.offersPerPlayer){
            addOffer(offers,settings.pickType(random,score),settings,now);
        }
    }
    private void addOffer(NBTTagList offers,int type,BalanceEconomy.Contracts settings,long now){
        offers.appendTag(offer(type,settings.pickRule(random),settings.pickSize(random,Workload.at(type).tier),now));
    }
    boolean accept(TaskData d,UUID owner,UUID wallet,UUID key,long now,UUID pool,String poolLabel){
        return acceptJob(d,owner,wallet,key,now,pool,poolLabel,null)!=null;
    }
    /** Return the actual accepted job to the window instead of rediscovering it. */
    TaskData.Job acceptJob(TaskData d,UUID owner,UUID wallet,UUID key,long now,UUID pool,String poolLabel,UUID verifiedCenter){
        NBTTagList offers=list(owner(owner),"Offers");
        for(int i=0;i<offers.tagCount();i++){
            NBTTagCompound o=offers.getCompoundTagAt(i);
            if(!o.getUniqueId("Key").equals(key))continue;
            long fee=o.getLong("Fee");
            if(d.accepted(key)||now>=o.getLong("Expires")||fee<0||pool==null)return null;
            TaskData.Job j=new TaskData.Job(d.next,o.getInteger("Type"),wallet,owner);
            j.pool=pool;j.poolLabel=poolLabel;j.auto=false;j.terms.merge(o);j.terms.setUniqueId("Key",key);j.terms.setLong("Accepted",now);
            if(o.getLong("Duration")>0)j.terms.setLong("Deadline",now+o.getLong("Duration"));
            if(!d.acceptFee(j,fee,verifiedCenter))return null;
            d.next++;offers.removeTag(i);d.jobs.add(j);d.jobEvent(j,Level.SUCCESS,Category.TASK,"contract_accepted","Contract accepted");if(fee>0)d.jobEvent(j,Level.INFO,Category.FINANCE,"contract_fee","Contract fee",0,-fee);d.markDirty();return j;
        }
        return null;
    }
    static long payout(TaskData.Job j,long now){
        long duration=j.terms.getLong("Duration"),pay=j.terms.getLong("Pay");
        if(duration<=0)return pay;
        long remaining=Math.max(0,j.terms.getLong("Deadline")-now);
        if(!j.terms.hasKey("Continuous"))return pay+Math.round(pay*j.terms.getInteger("Bonus")*.01*remaining/duration);
        BigDecimal bonus=BigDecimal.valueOf(pay).multiply(BigDecimal.valueOf(j.terms.getInteger("Bonus")))
            .multiply(BigDecimal.valueOf(remaining)).divide(BigDecimal.valueOf(duration).movePointRight(2),0,RoundingMode.HALF_UP);
        return Math.addExact(pay,bonus.longValueExact());
    }
    void record(TaskData d,TaskData.Job j,String status,long penalty){
        NBTTagCompound n=j.terms.copy();n.setString("Status",status);n.setLong("End",d.now());
        n.setInteger("Type",j.type);n.setLong("Penalty",penalty);n.setLong("Received",j.terms.getLong("Received"));
        NBTTagList history=list(owner(d.jobMarketScope(j)),"History");
        if(history.tagCount()>=100)history.removeTag(0);history.appendTag(n);d.markDirty();
    }
    void end(TaskData d,TaskData.Job j,String status,long penalty){
        if(j.terms.hasKey("End"))return;
        FinanceRuntime finance=penalty>0&&d.liveFinance()?d.finance():null;
        if(finance!=null&&!finance.bound(j))return;
        if(finance!=null)finance.begin(j);
        if(penalty>0){
            long paid;
            if(finance!=null)paid=finance.penalty(j,penalty);
            else{
                paid=Math.min(penalty,d.wallet(j.anchor)[0]);
                d.wallet(j.anchor)[0]-=paid;
                NBTTagCompound book=owner(j.owner);
                book.setLong("Debt",EventJournal.saturate(book.getLong("Debt"),penalty-paid));
            }
            if(paid>0)d.jobEvent(j,Level.WARNING,Category.FINANCE,"penalty","Penalty debited",0,-paid);
            if(penalty>paid)d.jobEvent(j,Level.WARNING,Category.FINANCE,"debt","Penalty added to debt",0,-(penalty-paid));
        }
        d.jobEvent(j,"completed".equals(status)?Level.SUCCESS:Level.INFO,Category.TASK,"task_"+status,"Task ended: "+status);if(!j.bindings.isEmpty())d.jobEvent(j,Level.INFO,Category.RESOURCE,"resources_released","All reservations released");j.retained.clear();j.bindings.clear();j.enabled=false;j.cachedRate=0;j.machines=Collections.emptySet();j.terms.setBoolean("End",true);j.terms.setString("FinanceEndStatus",status);j.terms.setLong("FinanceEndPenalty",penalty);
        record(d,j,status,penalty);
        if(finance!=null)finance.finish(j,true);
        else d.checkpoint(j);
    }
    void tick(TaskData d,long now){
        d.jobs.removeIf(j->j.terms.hasKey("End"));
        d.jobs.removeIf(j->j.terms.getBoolean("Finished"));
        for(TaskData.Job j:d.jobs){
            long deadline=j.terms.getLong("Deadline");
            if(deadline>0 && now>=deadline){end(d,j,"deadline",j.terms.getLong("FailurePenalty"));continue;}
            if(Workload.contract(j.type) && continuous(j.terms) && j.terms.hasKey("Start") && !j.allocationReset() && j.cachedRate==0){
                long idle=j.terms.getLong("Idle")+d.elapsedMillis;
                j.terms.setLong("Idle",idle);
                if(idle>j.terms.getInteger("Grace"))end(d,j,"downtime",j.terms.getLong("FailurePenalty"));
            }
        }
    }
}
