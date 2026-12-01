package odc;
import static odc.EventJournal.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraftforge.common.config.Configuration;

/** Offers and lifecycle records; monetary effects are committed through TaskData/FinanceRuntime. */
final class ContractMarket {
    NBTTagCompound data=new NBTTagCompound();
    final Random random=new Random();
    private static BigDecimal scorePriceMilli=BalanceEconomy.current().ncoinPerScoreMilli;
    static double mineFactor=BalanceEconomy.current().miningFactor,serviceFactor=BalanceEconomy.current().serviceFactor,
        scoreFactor=BalanceEconomy.current().scoreFactor;
    static final String[] CLIENTS={"Meridian Compute","Northbyte Labs","Copperline Media","Orchid Storage","Atlas Dynamics","Polar Relay"};
    static void configure(Configuration c){
        BalanceEconomy e=BalanceEconomy.current();
        // The legacy config used a Java float. Lift that represented value into exact
        // decimal once, so large contract rewards keep their previous rounding.
        scorePriceMilli=c.hasKey("tasks","NCoinPerScore")?
            new BigDecimal((double)c.getFloat("NCoinPerScore","tasks",.01f,0,100,"Base NCoin per Score")).movePointRight(3):
            e.ncoinPerScoreMilli;
        mineFactor=c.getFloat("miningFactor","tasks",(float)e.miningFactor,0,100,"Mining income factor");
        serviceFactor=c.getFloat("serviceFactor","tasks",(float)e.serviceFactor,0,100,"Service income factor");
        scoreFactor=c.getFloat("scoreFactor","tasks",(float)e.scoreFactor,0,100,"Contract score per second");
    }
    static boolean continuous(NBTTagCompound terms){
        return terms.hasKey("Continuous")?terms.getBoolean("Continuous"):BalanceEconomy.current().contracts.continuous(terms.getInteger("Rule"));
    }
    static double factor(int type){return Workload.contract(type)?scoreFactor:Workload.service(type)?serviceFactor:mineFactor;}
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
        Workload w=Workload.at(type);
        BalanceEconomy.Contracts settings=BalanceEconomy.current().contracts;
        NBTTagCompound n=new NBTTagCompound();
        n.setUniqueId("Key",UUID.randomUUID());n.setInteger("Type",type);n.setInteger("Rule",rule);n.setInteger("Size",size);
        n.setString("Company",CLIENTS[random.nextInt(CLIENTS.length)]);
        n.setLong("Goal",Math.max(1,rounded(BigDecimal.valueOf(w.score).multiply(settings.goal(size)))));
        BigDecimal standard=BigDecimal.valueOf(w.score).multiply(scorePriceMilli).multiply(settings.price(size));
        n.setLong("Fee",rounded(standard.multiply(settings.fee(rule))));n.setLong("Pay",rounded(standard.multiply(settings.reward(rule))));
        n.setLong("Expires",now+(settings.expiresMin+random.nextInt(settings.expiresMax-settings.expiresMin+1))*60000L);
        if(settings.timed(rule)){
            int i=random.nextInt(settings.deadlineCount());
            while(i+1<settings.deadlineCount()&&settings.deadlineMinutes(i)*60*w.x*settings.deadlineSizingCores<n.getLong("Goal"))i++;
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
    void supply(UUID owner,long now){
        NBTTagCompound book=owner(owner);
        if(now<book.getLong("Refresh"))return;
        BalanceEconomy.Contracts settings=BalanceEconomy.current().contracts;
        book.setLong("Refresh",now+settings.refreshSeconds*1000L);
        NBTTagList offers=list(book,"Offers");
        for(int i=offers.tagCount()-1;i>=0;i--)if(offers.getCompoundTagAt(i).getLong("Expires")<=now)offers.removeTag(i);
        while(offers.tagCount()<settings.offersPerPlayer){
            offers.appendTag(offer(settings.pickType(random),settings.pickRule(random),settings.pickSize(random),now));
        }
    }
    boolean accept(TaskData d,UUID owner,UUID wallet,UUID key,long now,UUID pool,String poolLabel){
        NBTTagList offers=list(owner(owner),"Offers");
        for(int i=0;i<offers.tagCount();i++){
            NBTTagCompound o=offers.getCompoundTagAt(i);
            if(!o.getUniqueId("Key").equals(key))continue;
            long fee=o.getLong("Fee");
            if(d.accepted(key)||now>=o.getLong("Expires") || fee>0 && d.wallet(wallet)[0]<fee)return false;
            TaskData.Job j=new TaskData.Job(d.next++,o.getInteger("Type"),wallet,owner);
            j.pool=Objects.requireNonNull(pool);j.poolLabel=poolLabel;j.auto=false;j.terms.merge(o);j.terms.setLong("Accepted",now);
            if(o.getLong("Duration")>0)j.terms.setLong("Deadline",now+o.getLong("Duration"));
            if(!d.acceptFee(j,fee))return false;offers.removeTag(i);d.jobs.add(j);d.jobEvent(j,Level.SUCCESS,Category.TASK,"contract_accepted","Contract accepted");if(fee>0)d.jobEvent(j,Level.INFO,Category.FINANCE,"contract_fee","Contract fee",0,-fee);d.markDirty();return true;
        }
        return false;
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
        NBTTagList history=list(owner(j.owner),"History");
        if(history.tagCount()>=100)history.removeTag(0);history.appendTag(n);d.markDirty();
    }
    void end(TaskData d,TaskData.Job j,String status,long penalty){
        if(j.terms.hasKey("End"))return;
        d.jobEvent(j,"completed".equals(status)?Level.SUCCESS:Level.INFO,Category.TASK,"task_"+status,"Task ended: "+status);if(!j.bindings.isEmpty())d.jobEvent(j,Level.INFO,Category.RESOURCE,"resources_released","All reservations released");j.retained.clear();j.bindings.clear();j.enabled=false;j.cachedRate=0;j.machines=Collections.emptySet();j.terms.setBoolean("End",true);j.terms.setString("FinanceEndStatus",status);j.terms.setLong("FinanceEndPenalty",penalty);
        record(d,j,status,penalty);d.checkpoint(j);
    }
    void tick(TaskData d,long now){
        d.jobs.removeIf(j->j.terms.hasKey("End"));
        d.jobs.removeIf(j->j.terms.getBoolean("Finished"));
        for(TaskData.Job j:d.jobs){
            long deadline=j.terms.getLong("Deadline");
            if(deadline>0 && now>=deadline){end(d,j,"deadline",0);continue;}
            if(Workload.contract(j.type) && continuous(j.terms) && j.terms.hasKey("Start") && j.cachedRate==0){
                long idle=j.terms.getLong("Idle")+d.elapsedMillis;
                j.terms.setLong("Idle",idle);
                if(idle>j.terms.getInteger("Grace"))end(d,j,"downtime",0);
            }
        }
    }
}
