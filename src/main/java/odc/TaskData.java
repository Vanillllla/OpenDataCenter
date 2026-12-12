package odc;
import java.math.BigInteger;
import static odc.EventJournal.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
/** Server-authoritative persistent jobs and wallets. Controller anchors are replaceable scheduling handles; financial identity is the persistent rack/server membership. */
public final class TaskData extends WorldSavedData {
    static final String KEY="odc_compute_v053"; static final String[] COINS={"NCoin","KriptoCoin"};static final String[] TYPES={"KriptoCoin / CoreHash","KriptoCoin / ParallelHash","KriptoCoin / MemoryHash","Bank service","AI training","AI inference"};
    static final class Job extends TaskEngine.Task { UUID anchor,owner; long financeRevision; boolean financeAllowed; int work,usedCPU,usedGPU,usedRAM,usedDisk,usedNet;long remainder,earned,elapsed,notice,pending;
        long paymentInterval;
        boolean normalizedRemainder;
        BigInteger carryNumerator,carryDenominator;
        String balanceChecksum=BalanceCatalog.current().data.checksum, allocationVersion=ODC.VERSION;
        boolean upgradeNotice;
        boolean allocationReset(){return terms.getBoolean("AllocationReset");}
        boolean failoverPending(){return terms.getInteger("FailoverPending")>0;}
        final long[] payments=new long[4];
        Set<UUID> machines=Collections.emptySet();
        boolean served;
        final NBTTagCompound terms=new NBTTagCompound();
        long cachedRate,lastAccounting;
        int promised,paidCount;
        boolean periodic(){return Workload.service(type);}
        String name,poolLabel=PoolResources.DEFAULT;boolean full; Job(int id,int type,UUID a,UUID o){super(id,type);anchor=a;owner=o;name="task.odc."+type;paymentInterval=BalanceEconomy.current().interval(type);terms.setUniqueId("Key",UUID.randomUUID());} }
    final Map<UUID,String> pools=new HashMap<>();
    String poolName(UUID server){return pools.getOrDefault(server,PoolResources.DEFAULT);}
    UUID poolId(UUID owner,UUID server){return PoolResources.id(owner,poolName(server));}
    boolean setPool(Tiles.Rack rack,int bay,String raw){
        String name=PoolResources.name(raw);if(name==null||!rack.isServer(bay))return false;
        UUID server=ClusterScheduler.serverId(rack.slots.get(bay));if(name.equals(poolName(server)))return true;
        // Do not move hardware with running work or retained data into another pool.
        for(Job j:jobs)if(!j.terms.hasKey("End")&&((j.retained.containsKey(server)&&Arrays.stream(j.retained.get(server)).anyMatch(v->v>0))||j.enabled&&(j.manual.containsKey(server)||j.machines.contains(server))||j.bindings.stream().anyMatch(b->b.server.equals(server)&&(j.enabled||b.storage()))))return false;
        EventSystem.rack(rack,bay,Level.INFO,Category.POOL,"pool_changed","Pool: "+poolName(server)+" -> "+name);
        if(name.equals(PoolResources.DEFAULT))pools.remove(server);else pools.put(server,name);
        OfflineState.invalidateAt(rack.getWorld(),rack.getPos());domains.clear();cache.clear();markDirty();rack.changed();return true;
    }
    final List<Job> jobs=new ArrayList<>();final Map<UUID,long[]> wallets=new HashMap<>();final EventJournal journal=new EventJournal(ODC.journalLimit); Map<UUID,EventSystem.Topology> eventTopology=new HashMap<>(); final Map<UUID,Boolean> routeFaults=new HashMap<>(); final Map<UUID,Boolean> resourceFaults=new HashMap<>(),networkState=new HashMap<>();int next=0;long ticks;int[] rate={1000,1500};
    public TaskData(){super(KEY);}public TaskData(String name){super(name);}
    static TaskData get(World w){net.minecraft.world.storage.MapStorage s=w.getPerWorldStorage();TaskData d=(TaskData)s.getOrLoadData(TaskData.class,KEY);if(d==null){d=new TaskData();s.setData(KEY,d);}if(!w.isRemote){d.financeWorld=w;
        // Recover and reset reservations before any consumer (routing, GUI or virtual power) sees them.
        if(w.getMinecraftServer()!=null&&w.getMinecraftServer().getWorld(0)!=null&&w.getMinecraftServer().isCallingFromMinecraftThread())d.finance();
    }return d;}
    private World financeWorld;
    private FinanceRuntime finance;
    boolean liveFinance(){return finance!=null||financeWorld!=null&&!financeWorld.isRemote;}
    void attachFinanceForTest(EconomyStore store,String scope)throws java.io.IOException{if(financeWorld!=null||finance!=null)throw new IllegalStateException("Already attached");finance=new FinanceRuntime(this,store,scope);}
    FinanceRuntime finance(){if(!liveFinance())throw new IllegalStateException("No server economy");if(finance==null)finance=new FinanceRuntime(this,financeWorld);return finance;}
    long[] wallet(UUID a){return liveFinance()?finance().balance(a):legacyWallet(a);}
    private long[] legacyWallet(UUID a){return wallets.computeIfAbsent(a,k->new long[2]);}
    UUID financialCenter(Tiles.Computer c){return liveFinance()?finance().resolve(c):null;}
    UUID marketScope(Tiles.Computer c){UUID center=financialCenter(c);return center==null?ClusterScheduler.key(c):center;}
    UUID jobMarketScope(Job j){return liveFinance()?finance().marketScope(j):j.owner;}
    boolean financialJob(Job j,UUID center){return !liveFinance()||finance().bind(j,center);}
    boolean canReattach(Job job,UUID center,Collection<String> currentServerMembers){
        if(!liveFinance()||job==null)return false;
        Set<UUID> required=new HashSet<>(FixedResources.hosts(job.bindings));
        if(required.isEmpty())required.addAll(job.machines);
        return finance().canReattach(job.anchor,job.owner,center,currentServerMembers,required);
    }
    void checkpoint(Job j){if(liveFinance())finance().checkpoint(j);}
    boolean acceptFee(Job j,long fee){return acceptFee(j,fee,null);}
    boolean acceptFee(Job j,long fee,UUID verifiedCenter){
        if(fee<0)return false;
        if(!liveFinance()){if(legacyWallet(j.anchor)[0]<fee)return false;legacyWallet(j.anchor)[0]-=fee;return true;}
        return verifiedCenter==null?finance().accept(j,fee):finance().accept(j,fee,verifiedCenter);
    }
    boolean accepted(UUID key){return liveFinance()&&finance().store.taskMark(key)!=null;}
    long credit(UUID a,int coin,long v){if(liveFinance())throw new IllegalStateException("Legacy credit disabled");long paid=a==null?0:EconomyEngine.credit(wallet(a),coin,v);if(paid>0)markDirty();return paid;}
    long jobCredit(Job j,int currency,long amount){
        if(liveFinance())return finance().payment(j,currency,amount);
        long repayment=0;
        if(currency==0){
            NBTTagCompound book=market.owner(j.owner);
            repayment=Math.min(amount,book.getLong("Debt"));
            book.setLong("Debt",book.getLong("Debt")-repayment);
        }
        long credited=credit(j.anchor,currency,amount-repayment);if(credited>0)jobEvent(j,Level.SUCCESS,Category.FINANCE,"payment","Payment credited",currency,credited);if(repayment>0)jobEvent(j,Level.INFO,Category.FINANCE,"payment","Debt repaid from earnings",currency,repayment);return repayment+credited;
    }
    boolean transfer(UUID from,UUID to,int coin,long v){if(liveFinance())return false;boolean ok=!from.equals(to)&&EconomyEngine.transfer(wallet(from),wallet(to),coin,v);if(ok)markDirty();return ok;}
    boolean exchange(UUID a,int coin,long amount){if(liveFinance())return false;boolean ok=coin>=1&&coin<2&&EconomyEngine.exchange(wallet(a),coin,amount,rate[coin]);if(ok)markDirty();return ok;}
    final Map<UUID,TaskConsole.Domain> domains=new HashMap<>();
    final ContractMarket market=new ContractMarket();
    private final Map<UUID,AllocationCache> cache=new HashMap<>();
    private final Set<UUID> usedCaches=new HashSet<>();
    private final Set<Job> transitionPaused=Collections.newSetFromMap(new IdentityHashMap<Job,Boolean>());
    void transitionPause(UUID anchor,UUID owner){
        for(Job j:jobs)if(j.enabled&&anchor.equals(j.anchor)&&(EventJournal.SHARED_SCOPE.equals(owner)||owner.equals(j.owner))&&!j.terms.hasKey("End"))transitionPaused.add(j);
    }
    private long worldMillis=System.currentTimeMillis();private boolean timeLoaded;
    long now(){return worldMillis;}
    void restoreClock(long time,long tick){if(!timeLoaded){worldMillis=time;timeLoaded=true;}else worldMillis=Math.max(worldMillis,time);ticks=Math.max(ticks,tick);}
    long elapsedMillis;
    List<Job> reservingJobs(){List<Job> result=new ArrayList<>();for(Job j:jobs)if(!j.terms.hasKey("End")&&!j.terms.getBoolean("Finished"))result.add(j);return result;}
    TaskEngine.Plan plan(UUID anchor,List<TaskEngine.Node> nodes,List<Job> jobs,int[] caps,int wan,Set<Integer> excluded) {
        return plan(anchor,nodes,jobs,caps,wan,excluded,null);
    }
    TaskEngine.Plan plan(UUID anchor,List<TaskEngine.Node> nodes,List<Job> jobs,int[] caps,int wan,Set<Integer> excluded,Set<Integer> networkBlocked) {
        if(anchor!=null)usedCaches.add(anchor);
        Set<Integer> local=new HashSet<>();for(Job j:jobs)if(!j.terms.hasKey("End"))local.add(j.id);
        List<Job> reservations=reservingJobs();return anchor==null?FixedResources.plan(nodes,reservations,local,caps,wan,excluded,networkBlocked):cache.computeIfAbsent(anchor,id->new AllocationCache()).get(nodes,reservations,local,caps,wan,excluded,networkBlocked);
    }
    void clock(){
        transitionPaused.clear();
        if(liveFinance())finance().startCycle();
        ticks++;
        // Exactly one simulated second per 20 game ticks, never wall-clock catch-up.
        elapsedMillis=1000;worldMillis+=elapsedMillis;
        if(!liveFinance()&&ticks%60==0) rate[1]=EconomyEngine.rate(rate[1],ticks,1);
        long wall=now();for(Job j:jobs){j.earned=0;j.financeAllowed=false;if(!liveFinance())settle(j,wall);}if(!liveFinance())market.tick(this,wall);
        for(Job j:jobs) j.served=false;
        markDirty();
    }
    void record(UUID owner,UUID scope,UUID source,Level level,Category category,Target target,String code,String message,int currency,long amount){journal.add(ticks,owner,scope,source,level,category,target,code,message,currency,amount);markDirty();}
    void jobEvent(Job j,Level l,Category c,String code,String message){jobEvent(j,l,c,code,message,-1,0);}
    void jobEvent(Job j,Level l,Category c,String code,String message,int coin,long amount){record(j.owner,j.anchor,j.terms.getUniqueId("Key"),l,c,Target.TASK,code,"#"+j.id+" "+message,coin,amount);}
    void resourceState(Job j,boolean fault){UUID id=j.terms.getUniqueId("Key");Boolean before=resourceFaults.put(id,fault);if(fault&&!Boolean.TRUE.equals(before))jobEvent(j,Level.ERROR,Category.RESOURCE,"resources_unavailable","Reserved resources unavailable");else if(!fault&&Boolean.TRUE.equals(before))jobEvent(j,Level.SUCCESS,Category.RESOURCE,"resources_restored","Reserved resources available");}
    /** Administrative reset, deliberately not the hardware-loss/SLA interruption path. */
    static boolean resetForUpgrade(Job j,String version,String hash){
        if(j.terms.hasKey("End")||j.terms.getBoolean("Finished")||
            version.equals(j.allocationVersion)&&hash.equals(j.balanceChecksum))return false;
        boolean assigned=j.enabled||!j.bindings.isEmpty()||!j.retained.isEmpty()||!j.manual.isEmpty()||!j.machines.isEmpty()||j.terms.hasKey("Start");
        j.allocationVersion=version;j.balanceChecksum=hash;
        j.enabled=false;j.financeAllowed=false;j.cachedRate=0;j.lastAccounting=0;j.promised=0;j.notice=0;
        j.bindings.clear();j.retained.clear();j.manual.clear();j.machines=Collections.emptySet();
        j.auto=false;j.strict=false;j.unitLimit=Integer.MAX_VALUE;clearFailover(j);
        j.work=j.usedCPU=j.usedGPU=j.usedRAM=j.usedDisk=j.usedNet=0;j.full=false;j.served=false;
        if(assigned){j.terms.setBoolean("AllocationReset",true);j.terms.setBoolean("Locked",false);j.upgradeNotice=true;}
        // Pending earned money, fractional carry, payment period, progress, accepted terms and UUID remain untouched.
        return true;
    }
    void resetAfterRestore(){
        String hash=BalanceCatalog.current().data.checksum;
        for(Job j:jobs){
            if(resetForUpgrade(j,ODC.VERSION,hash))markDirty();
            if(j.upgradeNotice){
                j.upgradeNotice=false;
                jobEvent(j,Level.INFO,Category.RESOURCE,"upgrade_allocation_reset","Mod version or balance changed: task paused; all resource reservations released");
                markDirty();
            }
        }
        domains.clear();cache.clear();usedCaches.clear();routeFaults.clear();resourceFaults.clear();
    }
    void pauseForBalance(Job job,String reason){
        job.enabled=false;job.cachedRate=0;job.machines=Collections.emptySet();
        job.work=0;job.served=false;
        jobEvent(job,Level.WARNING,Category.RESOURCE,"balance_reservation_invalid","Balance changed: "+reason);
        checkpoint(job);markDirty();
    }
    private final Map<UUID,Map<UUID,PhysicalTopology.Type>> discoveredNetwork=new HashMap<>();
    void observeNetwork(Tiles.Computer controller,UUID anchor){if(anchor==null||controller.owner==null)return;PhysicalTopology.View view=PhysicalNetwork.view(controller.getWorld(),controller.getPos());Map<UUID,PhysicalTopology.Type> current=new HashMap<>();for(PhysicalTopology.State state:view.devices.values()){PhysicalTopology.Device device=state.device;if(device.type==PhysicalTopology.Type.SERVER||device.type==PhysicalTopology.Type.SWITCH)continue;current.put(device.id,device.type);}Map<UUID,PhysicalTopology.Type> old=discoveredNetwork.getOrDefault(anchor,Collections.emptyMap());for(Map.Entry<UUID,PhysicalTopology.Type> e:current.entrySet())if(!old.containsKey(e.getKey()))record(controller.owner,anchor,e.getKey(),Level.INFO,Category.NETWORK,Target.NONE,e.getValue()==PhysicalTopology.Type.TERMINAL?"network_terminal_connected":"antenna_discovered",e.getValue()==PhysicalTopology.Type.TERMINAL?"Network terminal discovered":"Optical antenna discovered",-1,0);if(view.complete)for(Map.Entry<UUID,PhysicalTopology.Type> e:old.entrySet())if(!current.containsKey(e.getKey()))record(controller.owner,anchor,e.getKey(),Level.WARNING,Category.NETWORK,Target.NONE,e.getValue()==PhysicalTopology.Type.TERMINAL?"network_terminal_disconnected":"antenna_disconnected",e.getValue()==PhysicalTopology.Type.TERMINAL?"Network terminal disconnected":"Optical antenna disconnected",-1,0);if(!view.complete)for(Map.Entry<UUID,PhysicalTopology.Type> e:old.entrySet())current.putIfAbsent(e.getKey(),e.getValue());discoveredNetwork.put(anchor,current);}
    void routeState(Job j,boolean ok){UUID id=j.terms.getUniqueId("Key");Boolean old=routeFaults.put(id,!ok);if(!ok&&!Boolean.TRUE.equals(old))jobEvent(j,Level.WARNING,Category.NETWORK,"bandwidth_lost","Reserved network bandwidth unavailable");else if(ok&&Boolean.TRUE.equals(old))jobEvent(j,Level.SUCCESS,Category.NETWORK,"bandwidth_restored","Reserved network bandwidth restored");}
    void networkState(Tiles.Rack rack,int bay,boolean online){UUID id=ClusterScheduler.serverId(rack.slots.get(bay));Boolean before=networkState.put(id,online);if(Boolean.TRUE.equals(before)&&!online)EventSystem.rack(rack,bay,Level.WARNING,Category.NETWORK,"network_lost","Server network connection lost");else if(Boolean.FALSE.equals(before)&&online)EventSystem.rack(rack,bay,Level.SUCCESS,Category.NETWORK,"network_restored","Server network connection restored");}
    List<Entry> recentEvents(Tiles.Owned tile,int count){return EventSystem.recent(tile,this,count);}
    int errorCount(Tiles.Owned tile){return EventSystem.errors(tile,this);}
    List<Entry> financialEvents(Tiles.Owned tile){return EventSystem.financial(tile,this);}
    // pending and remainder retain fractional milli-coins (or contract points) across pauses.
    void account(Job j,TaskEngine.Result allocation) {
        if(j.served || !j.enabled || j.failoverPending() || allocation.rate<=0 || liveFinance()&&(!j.financeAllowed||!allocation.full)) return;
        if(j.periodic() && (allocation.units<j.promised || !allocation.machines.containsAll(j.machines))) {
            interrupt(j,false);
            return;
        }
        if(!j.terms.hasKey("Start"))j.terms.setLong("Start",now());
        if(Workload.contract(j.type)&&j.terms.getBoolean("Fixed"))j.terms.setBoolean("Locked",true);
        j.served=true;
        if(liveFinance()){
            // The current result is admitted only after power, thermal and network settlement.
            // Do not pay the previous cached rate on an unverified new tick.
            j.cachedRate=allocation.rate;j.promised=allocation.units;j.machines=allocation.machines;
            j.lastAccounting=now()-elapsedMillis;
            finance().begin(j);
            settleInternal(j,now());
            finance().finish(j,false);
        }else{
            settle(j,now());j.cachedRate=allocation.rate;j.promised=allocation.units;j.machines=allocation.machines;
        }
        }
    void settle(Job j,long now){if(!liveFinance())settleInternal(j,now);}
    private void settleInternal(Job j,long now){
        long from=j.lastAccounting;
        j.lastAccounting=now;
        if(from==0 || j.cachedRate<=0 || !j.enabled)return;
        long deadline=j.terms.getLong("Deadline");
        long remainingMs=Math.max(0,(deadline>0?Math.min(now,deadline):now)-from);
        long previous=j.cachedRate;
        boolean contract=Workload.contract(j.type);
        long divisor=1000L*TaskEngine.SCALE;
        if(!j.normalizedRemainder){
            if(j.remainder>0&&j.paymentInterval!=1000){
                j.carryNumerator=BigInteger.valueOf(j.remainder);
                j.carryDenominator=BigInteger.valueOf(j.paymentInterval*TaskEngine.SCALE);
                j.remainder=0;
            }
            j.normalizedRemainder=true;
        }
        long perSecond=BalanceEconomy.current().ratePerSecond(j.type,previous);
        while(remainingMs>0 && j.enabled) {
            long period=j.paymentInterval;
            long step=Math.min(remainingMs,contract?30000:period-j.elapsed);
            // Payout cadence batches the accrued amount; it does not change the rate.
            // 1 normalized reward = 1 milli-coin or one contract point before type-specific balancing.
            long whole=saturate((perSecond/divisor)*step,settleFraction(j,(perSecond%divisor)*step,divisor));
            remainingMs-=step;
            if(contract) {
                long before=j.progress;
                j.progress=Math.min(j.terms.getLong("Goal"),saturate(j.progress,whole));
                if(liveFinance()&&j.progress>before)finance().recordScore(j,EconomyStore.scoreForMillis(j.progress-before,EconomyStore.SCORE_SCALE*1000));
                if(j.progress==j.terms.getLong("Goal")) {
                    j.earned=jobCredit(j,0,ContractMarket.payout(j,now()));
                    j.enabled=false;
                    j.machines=Collections.emptySet();
                    j.terms.setLong("Received",j.earned);market.end(this,j,"completed",0);
                }
                continue;
            }
            // Mining and services have no contract Score counter: use their
            // confirmed compute rate before monetary factors, in score-equivalent units.
            if(liveFinance())finance().recordScore(j,EconomyStore.scoreForMillis(previous,step));
            j.pending=saturate(j.pending,whole);
            j.elapsed+=step;
            if(j.elapsed==period) {
                long amount=jobCredit(j,j.periodic()?0:1,j.pending);
                j.earned=saturate(j.earned,amount);j.terms.setLong("Received",saturate(j.terms.getLong("Received"),amount));
                if(j.periodic()) {
                    System.arraycopy(j.payments,1,j.payments,0,3);
                    j.payments[3]=amount;j.paidCount=Math.min(4,j.paidCount+1);
                }
                j.pending=0;
                j.elapsed=0;
                j.paymentInterval=BalanceEconomy.current().interval(j.type);
            }
        }
    }
    private static long settleFraction(Job j,long scaled,long divisor){
        if(j.carryDenominator==null){
            long total=scaled+j.remainder;
            j.remainder=total%divisor;
            return total/divisor;
        }
        BigInteger denominator=BigInteger.valueOf(divisor);
        BigInteger combined=j.carryDenominator.multiply(denominator);
        BigInteger numerator=j.carryNumerator.multiply(denominator).add(j.carryDenominator.multiply(BigInteger.valueOf(scaled)));
        BigInteger[] paid=numerator.divideAndRemainder(combined);
        BigInteger gcd=paid[1].gcd(combined);
        j.carryNumerator=paid[1].divide(gcd);j.carryDenominator=combined.divide(gcd);
        if(denominator.mod(j.carryDenominator).signum()==0){
            j.remainder=j.carryNumerator.multiply(denominator.divide(j.carryDenominator)).longValueExact();
            j.carryNumerator=j.carryDenominator=null;
        }
        return paid[0].longValueExact();
    }

    static long servicePenalty(Job job){
        int periods=BalanceEconomy.current().servicePenaltyPeriods;
        int known=Math.min(periods,job.paidCount);
        long penalty=0;
        for(int i=job.payments.length-known;i<job.payments.length;i++)penalty=saturate(penalty,job.payments[i]);
        long rate=BalanceEconomy.current().ratePerSecond(job.type,job.cachedRate);
        long estimate=(rate/(1000L*TaskEngine.SCALE))*job.paymentInterval+
            (rate%(1000L*TaskEngine.SCALE))*job.paymentInterval/(1000L*TaskEngine.SCALE);
        for(int i=known;i<periods;i++)penalty=saturate(penalty,estimate);
        return penalty;
    }
    void finishCycle() {
        for(Job j:jobs)if(j.enabled&&!j.served&&!transitionPaused.contains(j)&&!j.failoverPending()&&!j.bindings.isEmpty())resourceState(j,true);
        for(Job j:jobs) if(!j.served && !transitionPaused.contains(j) && !j.failoverPending() && !j.machines.isEmpty()) {
            if(j.periodic()&&(!liveFinance()||j.financeAllowed)) interrupt(j,false);
            else {j.machines=Collections.emptySet();j.cachedRate=0;}
        }
        // A short handoff preserves assignments and accrued fractions but
        // never marks work served or advances a payment clock.
        for(Job j:transitionPaused)if(!j.served)j.lastAccounting=now();
        transitionPaused.clear();
        if(liveFinance()){market.tick(this,now());finance().endCycle();}
        Set<UUID> liveJobs=new HashSet<>();for(Job j:jobs)if(j.enabled&&!j.terms.hasKey("End")){liveJobs.add(j.terms.getUniqueId("Key"));}resourceFaults.keySet().retainAll(liveJobs);routeFaults.keySet().retainAll(liveJobs);
        domains.keySet().retainAll(usedCaches);cache.keySet().retainAll(usedCaches);
        usedCaches.clear();
    }
    private void interrupt(Job j,boolean planned) {
        settle(j,now());
        if(liveFinance()&&!finance().bound(j)){j.cachedRate=0;j.machines=Collections.emptySet();return;}
        if(liveFinance())finance().begin(j);
        if(!planned || j.notice==0 || now()<j.notice) {
            long penalty=servicePenalty(j);
            j.terms.setBoolean("Fault",true);market.record(this,j,"interrupted",penalty);
            long paid;
            if(liveFinance())paid=finance().penalty(j,penalty);
            else{
                paid=Math.min(Math.max(0,wallet(j.anchor)[0]),penalty);
                wallet(j.anchor)[0]-=paid;
                NBTTagCompound book=market.owner(j.owner);
                book.setLong("Debt",book.getLong("Debt")+penalty-paid);
            }
            jobEvent(j,Level.ERROR,Category.TASK,"service_interrupted","Service interrupted");if(paid>0)jobEvent(j,Level.WARNING,Category.FINANCE,"penalty","Penalty debited",0,-paid);if(penalty>paid)jobEvent(j,Level.WARNING,Category.FINANCE,"debt","Penalty added to debt",0,-(penalty-paid));
        }
        jobEvent(j,Level.INFO,Category.RESOURCE,"compute_released","Compute reservations released; storage retained");if(planned&&j.notice>0)jobEvent(j,Level.INFO,Category.TASK,"maintenance_finished","Maintenance stop completed");
        j.enabled=false;
        j.served=true;
        j.pending=j.elapsed=j.remainder=j.notice=j.cachedRate=j.promised=0;
        j.machines=Collections.emptySet();
        if(liveFinance())finance().finish(j,true);
        markDirty();
    }
    /** Explicit hardware/topology loss is a latched pause, not temporary resource starvation.
     * Keep contract progress and retained storage. Service interruption keeps its existing SLA. */
    void pauseForLoss(Job j,boolean planned,String reason,Category category){
        if(!j.enabled||j.terms.hasKey("End"))return;
        if(j.failoverPending()&&j.periodic()){j.cachedRate=j.terms.getLong("FailoverRate");j.lastAccounting=now();}
        clearPendingFailover(j);
        if(j.periodic()){
            interrupt(j,planned);
            if(!j.enabled)return;
            // Financially unresolved tasks must still stop; do not invent a debit.
        }else settle(j,now());
        if(j.terms.hasKey("End"))return;
        j.enabled=false;j.served=true;j.cachedRate=0;j.lastAccounting=now();j.promised=0;j.notice=0;j.machines=Collections.emptySet();
        j.work=j.usedCPU=j.usedGPU=j.usedRAM=j.usedDisk=j.usedNet=0;j.full=false;
        jobEvent(j,Level.WARNING,category,"task_paused","Task paused: "+reason);
        jobEvent(j,Level.INFO,Category.RESOURCE,"compute_released","Compute reservations released; storage retained");
        checkpoint(j);markDirty();
    }
    void serverStopped(UUID server,boolean planned) {
        if(liveFinance())finance();
        for(Job j:jobs) if(j.enabled&&(j.machines.contains(server)||FixedResources.hosts(j.bindings).contains(server))){
            // Fixed/Pinned terms explicitly forbid automatic relocation; incomplete legacy allocations keep their old pause path.
            int lost=j.pool==null||j.terms.getBoolean("Fixed")||j.terms.getBoolean("Pinned")?0:PoolFailover.lost(j,server);
            if(lost<=0){pauseForLoss(j,planned,"Server stopped or damaged",Category.RESOURCE);continue;}
            settle(j,now());if(!j.enabled||j.terms.hasKey("End"))continue;
            if(!j.failoverPending()){j.terms.setLong("FailoverRate",j.cachedRate);j.terms.setBoolean("FailoverPlanned",planned);}
            else j.terms.setBoolean("FailoverPlanned",j.terms.getBoolean("FailoverPlanned")&&planned);
            j.terms.setInteger("FailoverPending",(int)Math.min(Integer.MAX_VALUE,(long)j.terms.getInteger("FailoverPending")+lost));
            j.bindings.removeIf(b->server.equals(b.server));j.retained.remove(server);j.manual.remove(server);
            j.machines=new HashSet<>(j.machines);j.machines.remove(server);
            j.cachedRate=0;j.lastAccounting=now();j.full=false;
            jobEvent(j,Level.WARNING,Category.RESOURCE,"failover_pending","Server lost: "+lost+" unit(s) queued for pool failover");
            checkpoint(j);markDirty();
        }
    }
    static void clearPendingFailover(Job j){
        j.terms.removeTag("FailoverPending");j.terms.removeTag("FailoverRate");j.terms.removeTag("FailoverPlanned");
    }
    static void clearFailover(Job j){clearPendingFailover(j);j.terms.removeTag("FailoverLost");}
    /** Called only by the verified live or exclusive virtual scheduler, before power/thermal settlement. */
    void recoverFailover(World w,List<Job> local,List<TaskEngine.Node> nodes,int[] caps,int wan,Set<Integer> excluded){
        recoverFailover(local,nodes,caps,wan,excluded,ignore->{
            NetworkAdmission.Quote quote=PhysicalNetwork.quote(w,ignore);
            return bs->quote.failure(NetworkAdmission.amounts(bs)).isEmpty();
        });
    }
    void recoverFailover(List<Job> local,List<TaskEngine.Node> nodes,int[] caps,int wan,Set<Integer> excluded,
        java.util.function.Function<Job,java.util.function.Predicate<Collection<PoolResources.Binding>>> quotes){
        if(wan<=0)return;
        List<Job> ordered=new ArrayList<>(local);ordered.sort(Comparator.comparingInt(j->j.id));
        for(Job j:ordered)if(j.enabled&&j.failoverPending()&&!j.terms.hasKey("End")){
            // Do not infer server death from an unloaded or temporarily invisible survivor.
            Set<UUID> visible=new HashSet<>();
            for(int i=0;i<nodes.size();i++)if(!excluded.contains(i)&&Objects.equals(j.pool,nodes.get(i).pool))visible.add(nodes.get(i).id);
            if(!visible.containsAll(FixedResources.hosts(j.bindings)))continue;
            int wanted=j.terms.getInteger("FailoverPending");
            int surviving=PoolFailover.units(j,j.bindings);
            Set<Integer> candidates=new HashSet<>(excluded);
            boolean single=j.terms.getBoolean("Single");
            Set<UUID> hosts=FixedResources.hosts(j.bindings);
            if(single&&!hosts.isEmpty())for(int i=0;i<nodes.size();i++)if(!hosts.contains(nodes.get(i).id))candidates.add(i);
            FixedResources.Ledger free=new FixedResources.Ledger(nodes,caps,wan,candidates,reservingJobs(),null);
            free.networkFit=quotes.apply(null);
            List<PoolResources.Binding> extra=PoolFailover.replacement(j,free,single,wanted);
            List<PoolResources.Binding> merged=PoolFailover.merge(j.bindings,extra);
            int moved=PoolFailover.units(j,extra);
            // Verify combined reservations and actual routes atomically before committing.
            if(moved>0){
                FixedResources.Ledger combined=new FixedResources.Ledger(nodes,caps,wan,excluded,reservingJobs(),j);
                combined.networkFit=quotes.apply(j);
                List<PoolResources.Binding> previous=new ArrayList<>(j.bindings);
                j.bindings.clear();j.bindings.addAll(merged);
                if(!FixedResources.evaluate(j,combined).error.isEmpty()){
                    j.bindings.clear();j.bindings.addAll(previous);moved=0;
                }
            }
            int lost=Math.max(0,wanted-moved);
            boolean planned=j.terms.getBoolean("FailoverPlanned");
            long oldRate=j.terms.getLong("FailoverRate");
            clearPendingFailover(j);
            if(lost>0){
                j.terms.setInteger("FailoverLost",(int)Math.min(Integer.MAX_VALUE,(long)j.terms.getInteger("FailoverLost")+lost));
                jobEvent(j,Level.WARNING,Category.RESOURCE,"failover_partial","Pool failover: "+moved+" restored, "+lost+" unit(s) lost; "+(surviving+moved)+" remaining");
            }else jobEvent(j,Level.SUCCESS,Category.RESOURCE,"failover_complete","Pool failover: "+moved+" unit(s) restored");
            if(surviving+moved==0){
                j.cachedRate=oldRate;j.lastAccounting=now();
                pauseForLoss(j,planned,"No spare capacity in pool",Category.RESOURCE);
                continue;
            }
            // Rebase service continuity to the recovered placement; only funded remaining units earn.
            j.promised=surviving+moved;j.machines=FixedResources.hosts(j.bindings);
            checkpoint(j);markDirty();
        }
    }
    // -1 = no service, 0 = ready to stop, positive = remaining seconds, MAX = no notice.
    int maintenance(UUID server,boolean announce) {
        if(liveFinance())finance();
        int wait=-1;
        long now=now();
        for(Job j:jobs) if(j.enabled && j.periodic() && (j.machines.contains(server)||FixedResources.hosts(j.bindings).contains(server))) {
            if(announce && j.notice==0) { j.notice=Math.max(1,now+BalanceEconomy.current().serviceNotice); jobEvent(j,Level.INFO,Category.TASK,"maintenance_started","Maintenance notice announced");checkpoint(j);markDirty(); }
            int seconds=j.notice==0?Integer.MAX_VALUE:(int)Math.max(0,(j.notice-now+999)/1000);
            wait=Math.max(wait,seconds);
        }
        return wait;
    }
    static NBTTagList writeBindings(List<PoolResources.Binding> bindings){NBTTagList list=new NBTTagList();for(PoolResources.Binding b:bindings){NBTTagCompound x=new NBTTagCompound();x.setUniqueId("Server",b.server);x.setString("Kind",b.kind.name());x.setInteger("Slot",b.slot);x.setInteger("Unit",b.unit);x.setInteger("Model",b.model);if(b.kind!=PoolResources.Kind.NETWORK&&Part.at(b.model).index>0)x.setString("ModelId","odc:"+Part.at(b.model).id);x.setInteger("Amount",b.amount);x.setInteger("IO",b.io);list.appendTag(x);}return list;}
    static void readBindings(NBTTagList list,List<PoolResources.Binding> bindings){bindings.clear();for(int i=0;i<list.tagCount();i++){NBTTagCompound x=list.getCompoundTagAt(i);if(!x.hasUniqueId("Server"))continue;try{bindings.add(new PoolResources.Binding(x.getUniqueId("Server"),PoolResources.Kind.valueOf(x.getString("Kind")),x.getInteger("Slot"),x.getInteger("Unit"),bindingModel(x),x.getInteger("Amount"),x.getInteger("IO")));}catch(IllegalArgumentException ignored){}}}
    private static int bindingModel(NBTTagCompound row){
        if(!row.hasKey("ModelId",8))return row.getInteger("Model");
        Part model=Part.byId(row.getString("ModelId"));
        if(model==null)return Integer.MAX_VALUE;
        Part saved=Part.at(row.getInteger("Model"));
        return saved.baseIndex()==model.index?saved.index:model.index;
    }
    static NBTTagCompound writeJob(Job j){NBTTagCompound x=new NBTTagCompound();x.setLong("FinanceRevision",j.financeRevision);x.setInteger("Id",j.id);x.setInteger("Type",j.type);x.setString("Name",j.name);x.setUniqueId("Anchor",j.anchor);x.setUniqueId("Owner",j.owner);x.setIntArray("Req",new int[]{0,j.cpu,j.gpus,j.ram,j.net,0,j.disk});if(j.pool!=null)x.setUniqueId("Pool",j.pool);x.setString("PoolLabel",j.poolLabel);x.setTag("Bindings",writeBindings(j.bindings));x.setBoolean("Strict",j.strict);x.setBoolean("Auto",j.auto);x.setBoolean("Enabled",j.enabled);x.setLong("Progress",j.progress);x.setLong("Remainder",j.remainder);
        x.setLong("Elapsed",j.elapsed);x.setLong("Pending",j.pending);x.setLong("Notice",j.notice);
        x.setLong("PaymentInterval",j.paymentInterval);
        x.setBoolean("NormalizedRemainder",j.normalizedRemainder);
        x.setString("BalanceHash",j.balanceChecksum);x.setString("AllocationVersion",j.allocationVersion);x.setBoolean("UpgradeNotice",j.upgradeNotice);
        if(j.carryDenominator!=null){x.setString("CarryNumerator",j.carryNumerator.toString());x.setString("CarryDenominator",j.carryDenominator.toString());}
        NBTTagList stored=new NBTTagList();for(Map.Entry<UUID,int[]> h:j.retained.entrySet()){
            NBTTagCompound r=new NBTTagCompound();r.setUniqueId("Id",h.getKey());r.setIntArray("GB",h.getValue());stored.appendTag(r);}
        x.setTag("Storage",stored);x.setLong("Accounted",j.lastAccounting);x.setTag("Terms",j.terms.copy());x.setLong("Cached",j.cachedRate);x.setInteger("PaidCount",j.paidCount);x.setInteger("Promised",j.promised);x.setInteger("Units",j.unitLimit);x.setInteger("Base",j.base);
        for(int k=0;k<4;k++) x.setLong("Paid"+k,j.payments[k]);
        NBTTagList hosts=new NBTTagList();
        for(UUID id:j.machines){NBTTagCompound host=new NBTTagCompound();host.setUniqueId("Id",id);hosts.appendTag(host);}
        x.setTag("Hosts",hosts);NBTTagList ms=new NBTTagList();for(Map.Entry<UUID,TaskEngine.Limit> e:j.manual.entrySet()){NBTTagCompound m=new NBTTagCompound();m.setUniqueId("Id",e.getKey());m.setInteger("CPU",e.getValue().cpu);if(e.getValue().allowedCores!=null)m.setByteArray("Cores",e.getValue().allowedCores.toByteArray());m.setInteger("GPU",e.getValue().mask);m.setInteger("IO",e.getValue().io);m.setInteger("RAM",e.getValue().ram);m.setInteger("NET",e.getValue().net);m.setInteger("Disk",e.getValue().disk);m.setInteger("IO",e.getValue().io);ms.appendTag(m);}x.setTag("Manual",ms);return x;}
    static Job readJob(NBTTagCompound x){int type=x.getInteger("Type");if(type<0||type>=Workload.count()||!x.hasUniqueId("Anchor")||!x.hasUniqueId("Owner"))return null;Job j=new Job(x.getInteger("Id"),type,x.getUniqueId("Anchor"),x.getUniqueId("Owner"));NBTTagList storage=x.getTagList("Storage",10);for(int k=0;k<storage.tagCount();k++){NBTTagCompound h=storage.getCompoundTagAt(k);int[] gb=h.getIntArray("GB");if(gb.length==ServerSpec.PSU)j.retained.put(h.getUniqueId("Id"),gb);}
        j.financeRevision=Math.max(0,x.getLong("FinanceRevision"));j.pool=x.hasUniqueId("Pool")?x.getUniqueId("Pool"):PoolResources.id(j.owner,PoolResources.DEFAULT);if(x.hasKey("PoolLabel"))j.poolLabel=x.getString("PoolLabel");readBindings(x.getTagList("Bindings",10),j.bindings);j.lastAccounting=0;j.terms.merge(x.getCompoundTag("Terms"));j.cachedRate=0;j.paidCount=Math.max(0,Math.min(j.payments.length,x.getInteger("PaidCount")));j.promised=x.getInteger("Promised");if(x.hasKey("Name"))j.name=x.getString("Name");j.strict=x.getBoolean("Strict");j.auto=x.getBoolean("Auto");j.enabled=x.getBoolean("Enabled")&&!j.bindings.isEmpty();j.progress=x.getLong("Progress");
        long legacyInterval=Workload.contract(type)?1000:j.periodic()?600_000:30_000;
        j.balanceChecksum=x.hasKey("BalanceHash",8)?x.getString("BalanceHash"):BalanceCatalog.LEGACY_CHECKSUM;
        j.allocationVersion=x.getString("AllocationVersion");j.upgradeNotice=x.getBoolean("UpgradeNotice");
        long storedInterval=x.hasKey("PaymentInterval",99)?x.getLong("PaymentInterval"):legacyInterval;
        if(!Workload.contract(type))j.paymentInterval=storedInterval>=1000&&storedInterval<=3_600_000?storedInterval:legacyInterval;
        j.normalizedRemainder=x.getBoolean("NormalizedRemainder");
        j.remainder=Math.max(0,x.getLong("Remainder"))%((j.normalizedRemainder?1000:j.paymentInterval)*TaskEngine.SCALE);
        j.elapsed=Math.max(0,x.getLong("Elapsed"))%j.paymentInterval;
        String numerator=x.getString("CarryNumerator"),denominator=x.getString("CarryDenominator");
        if(numerator.matches("[0-9]{1,2000}")&&denominator.matches("[1-9][0-9]{0,1999}")){
            BigInteger n=new BigInteger(numerator),d=new BigInteger(denominator);
            if(n.compareTo(d)<0){j.carryNumerator=n;j.carryDenominator=d;j.remainder=0;}
        }
        if(j.elapsed==0&&j.remainder==0&&j.carryDenominator==null&&x.getLong("Pending")==0)
            j.paymentInterval=BalanceEconomy.current().interval(type);
        j.pending=Math.max(0,x.getLong("Pending"));j.notice=x.getLong("Notice");
        if(x.hasKey("Units"))j.unitLimit=Math.max(1,x.getInteger("Units"));
        if(x.hasKey("Base"))j.base=Math.max(1,x.getInteger("Base"));
        for(int k=0;k<4;k++)j.payments[k]=Math.max(0,x.getLong("Paid"+k));
        NBTTagList hosts=x.getTagList("Hosts",10);j.machines=new HashSet<>();
        for(int k=0;k<hosts.tagCount();k++)j.machines.add(hosts.getCompoundTagAt(k).getUniqueId("Id"));
        NBTTagList ms=x.getTagList("Manual",10);for(int k=0;k<ms.tagCount();k++){NBTTagCompound m=ms.getCompoundTagAt(k);if(m.hasUniqueId("Id")){TaskEngine.Limit l=new TaskEngine.Limit(m.getInteger("CPU"),m.getInteger("GPU"));if(m.hasKey("Cores"))l.allowedCores=BitSet.valueOf(m.getByteArray("Cores"));l.io=m.hasKey("IO")?m.getInteger("IO"):Integer.MAX_VALUE;l.ram=m.hasKey("RAM")?m.getInteger("RAM"):Integer.MAX_VALUE;l.net=m.hasKey("NET")?m.getInteger("NET"):Integer.MAX_VALUE;l.disk=m.hasKey("Disk")?m.getInteger("Disk"):Integer.MAX_VALUE;j.manual.put(m.getUniqueId("Id"),l);}}return j;}
    @Override public NBTTagCompound writeToNBT(NBTTagCompound n){n.setLong("Time",now());n.setTag("Market",market.data);n.setInteger("Next",next);n.setLong("Ticks",ticks);n.setIntArray("Rate",rate);NBTTagList js=new NBTTagList();for(Job j:jobs){js.appendTag(writeJob(j));}n.setTag("Jobs",js);
        NBTTagList ws=new NBTTagList();for(Map.Entry<UUID,long[]> e:wallets.entrySet()){NBTTagCompound x=new NBTTagCompound();x.setUniqueId("Id",e.getKey());for(int i=0;i<2;i++)x.setLong("C"+i,e.getValue()[i]);ws.appendTag(x);}n.setTag("Wallets",ws);NBTTagList ps=new NBTTagList();for(Map.Entry<UUID,String> e:pools.entrySet()){NBTTagCompound x=new NBTTagCompound();x.setUniqueId("Id",e.getKey());x.setString("Name",e.getValue());ps.appendTag(x);}n.setTag("Pools",ps);n.setTag("Events",EventSystem.write(journal));return n;}
    @Override public void readFromNBT(NBTTagCompound n){if(n.hasKey("Time")){worldMillis=n.getLong("Time");timeLoaded=true;}market.data=n.getCompoundTag("Market");next=Math.max(0,n.getInteger("Next"));ticks=n.getLong("Ticks");int[] rates=n.getIntArray("Rate");if(rates.length==2)rate=rates;jobs.clear();NBTTagList js=n.getTagList("Jobs",10);for(int i=0;i<js.tagCount();i++){NBTTagCompound x=js.getCompoundTagAt(i);Job j=readJob(x);if(j==null)continue;jobs.add(j);next=Math.max(next,j.id+1);}wallets.clear();NBTTagList ws=n.getTagList("Wallets",10);for(int i=0;i<ws.tagCount();i++){NBTTagCompound x=ws.getCompoundTagAt(i);if(x.hasUniqueId("Id")){long[] v=legacyWallet(x.getUniqueId("Id"));for(int k=0;k<2;k++)v[k]=k==0?x.getLong("C"+k):Math.max(0,x.getLong("C"+k));}}pools.clear();NBTTagList ps=n.getTagList("Pools",10);for(int i=0;i<ps.tagCount();i++){NBTTagCompound x=ps.getCompoundTagAt(i);String name=PoolResources.name(x.getString("Name"));if(x.hasUniqueId("Id")&&name!=null)pools.put(x.getUniqueId("Id"),name);}EventSystem.load(journal,n.getTagList("Events",10));}
}
