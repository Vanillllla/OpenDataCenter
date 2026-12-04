package odc;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.World;
import static odc.EconomyStore.*;
import odc.EconomyStore.Currency;

/** Adapter from the existing confirmed scheduler to the world-scoped durable ledger. */
final class FinanceRuntime {
    final EconomyStore store;
    private final TaskData data;
    private final World world;
    private final String scope;
    private final Set<UUID> blockedOwners=new HashSet<>(), orphanAnchors=new HashSet<>();
    private final Map<UUID,UUID> currentCenters=new HashMap<>();
    private TaskData.Job active;
    private final List<Operation> pending=new ArrayList<>();
    private boolean force,cycling;
    private long pendingScore,cycleScore;
    private final List<Operation> cycleOps=new ArrayList<>();
    private final Map<UUID,TaskMark> cycleMarks=new LinkedHashMap<>();
    private final Map<UUID,Integer> cycleCounts=new HashMap<>();
    private final Map<UUID,Long> projectedDebt=new HashMap<>(),projectedNC=new HashMap<>();

    FinanceRuntime(TaskData d,World w){
        data=d;world=w;scope="dimension:"+w.provider.getDimension();
        try{
            store=EconomyAccess.get(w);
            restore();
            migrate();
            migrateSharedHistory();
            data.resetAfterRestore();
        }catch(IOException ex){throw failure(ex);}
    }
    // Headless integration tests use the same migration, settlement and recovery code.
    FinanceRuntime(TaskData d,EconomyStore s,String testScope)throws IOException{
        data=d;world=null;store=s;scope=testScope;resetStoredAllocations(store);restore();migrate();data.resetAfterRestore();
    }
    private IllegalStateException failure(Exception ex){
        return new IllegalStateException("ODC finance unavailable: stop and recover the world economy before retrying",ex);
    }
    /** Each dimension owns a distinct legacy TaskData file. Retain frozen source records for recovery. */
    private void migrate()throws IOException{
        Map<UUID,Set<UUID>> owners=new HashMap<>();
        for(TaskData.Job j:data.jobs){UUID center=store.binding(member("task",j.terms.getUniqueId("Key")));if(center==null||!center.equals(j.owner))owners.computeIfAbsent(j.anchor,k->new HashSet<>()).add(j.owner);}
        for(String k:data.market.data.getKeySet()){
            UUID owner=UUID.fromString(k);
            NBTTagCompound book=data.market.data.getCompoundTag(k);
            for(String name:book.getKeySet())if(name.startsWith("Terminal")&&!name.endsWith("Most")&&!name.endsWith("Least")&&book.hasUniqueId(name))
                owners.computeIfAbsent(book.getUniqueId(name),x->new HashSet<>()).add(owner);
            // NBT UUIDs are stored as a pair of long tags, not a single tag.
            for(String name:book.getKeySet())if(name.startsWith("Terminal")&&name.endsWith("Most")){
                String prefix=name.substring(0,name.length()-4);
                if(book.hasUniqueId(prefix))owners.computeIfAbsent(book.getUniqueId(prefix),x->new HashSet<>()).add(owner);
            }
        }
        List<LegacyEconomyMigration.Row> rows=LegacyEconomyMigration.taskRows(data,scope);
        List<LegacyEconomyMigration.Row> eligible=new ArrayList<>();
        Map<String,UUID> targets=new HashMap<>();
        for(LegacyEconomyMigration.Row row:rows){
            if(store.receipt(row.key())!=null||row.source.endsWith(":owner-debt"))continue;
            Set<UUID> known=owners.getOrDefault(row.legacyId,Collections.emptySet());
            if(known.size()!=1){orphanAnchors.add(row.legacyId);blockedOwners.addAll(known);continue;}
            UUID owner=known.iterator().next();
            UUID center=store.resolveCenter(owner,Collections.singletonList(member("controller",row.legacyId)),true);
            if(center==null){orphanAnchors.add(row.legacyId);blockedOwners.add(owner);continue;}
            eligible.add(row);targets.put(row.key(),center);
        }
        for(LegacyEconomyMigration.Row row:rows){
            if(!row.source.endsWith(":owner-debt")||store.receipt(row.key())!=null)continue;
            UUID owner=row.legacyId;
            Set<UUID> centers=new HashSet<>();
            List<UUID> anchors=new ArrayList<>();
            for(Map.Entry<UUID,Set<UUID>> e:owners.entrySet())if(e.getValue().contains(owner)){
                if(e.getValue().size()!=1){blockedOwners.add(owner);continue;}
                anchors.add(e.getKey());
                UUID center=store.binding(member("controller",e.getKey()));
                if(center!=null)centers.add(center);
            }
            // Owner-wide old debt cannot safely be assigned when ownership spans unknown
            // or multiple financial centers. Preserve it in the frozen source and block.
            if(anchors.size()==1&&centers.isEmpty()){
                UUID center=store.resolveCenter(owner,Collections.singletonList(member("controller",anchors.get(0))),true);
                if(center!=null)centers.add(center);
            }
            boolean allKnown=true;
            for(UUID anchor:anchors)if(store.binding(member("controller",anchor))==null)allKnown=false;
            if(!allKnown||centers.size()!=1||blockedOwners.contains(owner)){blockedOwners.add(owner);continue;}
            eligible.add(row);targets.put(row.key(),centers.iterator().next());
        }
        if(!eligible.isEmpty()){
            List<Receipt> imported=LegacyEconomyMigration.apply(store,eligible,targets);
            if(imported.size()!=eligible.size()||imported.stream().anyMatch(r->!r.ok()))throw new IOException("Legacy import rejected");
        }
        if(!orphanAnchors.isEmpty()||!blockedOwners.isEmpty())
            System.err.println("[ODC] "+scope+": unresolved frozen economy rows; orphan anchors="+orphanAnchors+", blocked owners="+blockedOwners+". See migration documentation.");
    }
    /** All durable task marks share one world WAL, including unloaded dimensions.
     * Each revision is advanced without financial operations. A partial failure is
     * retryable: committed marks already carry the new version and profile hash. */
    static void resetStoredAllocations(EconomyStore store)throws IOException{
        String hash=BalanceCatalog.current().data.checksum;
        List<TaskMark> batch=new ArrayList<>();
        for(TaskMark old:store.taskMarks()){
            NBTTagCompound state=CompressedStreamTools.readCompressed(new ByteArrayInputStream(old.state()));
            NBTTagCompound saved=state.getCompoundTag("Job");
            if(saved.getCompoundTag("Terms").hasKey("End")||saved.getCompoundTag("Terms").getBoolean("Finished"))continue;
            if(ODC.VERSION.equals(saved.getString("AllocationVersion"))&&hash.equals(saved.getString("BalanceHash")))continue;
            TaskData.Job job=TaskData.readJob(saved);
            if(job==null||!old.task.equals(job.terms.getUniqueId("Key"))||job.financeRevision!=old.revision)
                throw new IOException("Invalid durable task checkpoint during allocation reset: "+old.task);
            if(!TaskData.resetForUpgrade(job,ODC.VERSION,hash))continue;
            job.financeRevision=Math.addExact(old.revision,1);
            state.setTag("Job",TaskData.writeJob(job));
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(state,bytes);
            batch.add(new TaskMark(old.task,job.financeRevision,bytes.toByteArray()));
            // Stay well below the WAL frame size limit (each mark <= 1 MiB).
            if(batch.size()>=32){store.postTaskBatch(Collections.emptyList(),batch);batch.clear();}
        }
        if(!batch.isEmpty())store.postTaskBatch(Collections.emptyList(),batch);
    }
    private void restore()throws IOException{
        Map<UUID,TaskData.Job> jobs=new HashMap<>();
        for(TaskData.Job j:data.jobs){
            UUID key=j.terms.getUniqueId("Key");
            if(jobs.put(key,j)!=null)throw new IOException("Duplicate persistent task UUID: "+key);
            TaskMark mark=store.taskMark(key);
            if(j.financeRevision>0&&(mark==null||j.financeRevision>mark.revision))
                throw new IOException("Task save is newer than its financial journal: "+key);
        }
        for(TaskMark mark:store.taskMarks()){
            NBTTagCompound saved=CompressedStreamTools.readCompressed(new ByteArrayInputStream(mark.state()));
            if(!scope.equals(saved.getString("Scope")))continue;
            TaskData.Job old=jobs.get(mark.task);
            if(old!=null&&old.financeRevision>=mark.revision)continue;
            TaskData.Job recovered=TaskData.readJob(saved.getCompoundTag("Job"));
            if(recovered==null||!mark.task.equals(recovered.terms.getUniqueId("Key"))||recovered.financeRevision!=mark.revision)
                throw new IOException("Invalid durable task checkpoint: "+mark.task);
            if(old!=null)data.jobs.remove(old);
            if(!recovered.terms.hasKey("End")&&!recovered.terms.getBoolean("Finished"))data.jobs.add(recovered);
            else if(recovered.terms.hasKey("FinanceEndStatus")){
                NBTTagList history=ContractMarket.list(data.market.owner(marketScope(recovered)),"History");
                boolean present=false;
                for(int i=0;i<history.tagCount();i++)if(mark.task.equals(history.getCompoundTagAt(i).getUniqueId("Key"))&&history.getCompoundTagAt(i).getString("Status").equals(recovered.terms.getString("FinanceEndStatus")))present=true;
                if(!present){
                    NBTTagCompound record=recovered.terms.copy();
                    record.setString("Status",recovered.terms.getString("FinanceEndStatus"));record.setLong("End",saved.getLong("Time"));
                    record.setInteger("Type",recovered.type);record.setLong("Penalty",recovered.terms.getLong("FinanceEndPenalty"));
                    if(history.tagCount()>=100)history.removeTag(0);history.appendTag(record);
                }
            }
            data.next=Math.max(data.next,recovered.id+1);
            data.restoreClock(saved.getLong("Time"),saved.getLong("Ticks"));
            // A durable acceptance must not remain in the old offer list after NBT rollback.
            NBTTagList offers=ContractMarket.list(data.market.owner(marketScope(recovered)),"Offers");
            for(int i=offers.tagCount()-1;i>=0;i--)if(mark.task.equals(offers.getCompoundTagAt(i).getUniqueId("Key")))offers.removeTag(i);
            data.markDirty();
        }
    }
    /** Copy identifiable legacy history to its durable account, never by player name.
     * Keep old books for migration/recovery; ambiguous records are not reassigned. */
    private void migrateSharedHistory(){
        Map<UUID,Set<String>> seen=new HashMap<>();
        List<NBTTagCompound> records=new ArrayList<>();
        for(String key:new ArrayList<>(data.market.data.getKeySet())){
            UUID book=UUID.fromString(key);NBTTagList history=ContractMarket.list(data.market.data.getCompoundTag(key),"History");
            for(int i=0;i<history.tagCount();i++){
                NBTTagCompound row=history.getCompoundTagAt(i);if(!row.hasUniqueId("Key"))continue;
                UUID center=store.binding(member("task",row.getUniqueId("Key")));if(center==null)continue;
                String identity=historyIdentity(row);
                if(center.equals(book))seen.computeIfAbsent(center,k->new HashSet<>()).add(identity);else records.add(row.copy());
            }
        }
        records.sort(Comparator.comparingLong(row->row.getLong("End")));
        for(NBTTagCompound row:records){UUID center=store.binding(member("task",row.getUniqueId("Key")));
            if(!seen.computeIfAbsent(center,k->new HashSet<>()).add(historyIdentity(row)))continue;
            NBTTagList history=ContractMarket.list(data.market.owner(center),"History");
            if(history.tagCount()>=100)history.removeTag(0);history.appendTag(row);data.markDirty();
        }
        for(TaskData.Job j:data.jobs)if(j.pool!=null){UUID pool=PoolResources.id(EventJournal.SHARED_SCOPE,j.poolLabel);if(!pool.equals(j.pool)){j.pool=pool;data.markDirty();}}
    }
    private static String historyIdentity(NBTTagCompound row){return row.getUniqueId("Key")+":"+row.getString("Status")+":"+row.getLong("End");}
    void startCycle(){
        if(cycling)throw new IllegalStateException("Previous finance cycle not committed");
        currentCenters.clear();cycling=true;
    }
    void endCycle(){
        if(!cycling||active!=null)throw new IllegalStateException("Incomplete finance cycle");
        try{
            if(!cycleMarks.isEmpty()){
                List<Receipt> result=store.postTaskBatch(cycleOps,cycleMarks.values(),cycleScore);
                if(result.size()!=cycleOps.size()||result.stream().anyMatch(r->!r.ok()))throw new IOException("Financial cycle rejected");
                data.markDirty();
            }
        }catch(IOException|RuntimeException ex){throw failure(ex);}
        finally{cycling=false;cycleScore=0;cycleOps.clear();cycleMarks.clear();cycleCounts.clear();projectedDebt.clear();projectedNC.clear();}
    }
    private long debt(UUID id){return cycling?projectedDebt.getOrDefault(id,store.account(id).debt):store.account(id).debt;}
    private long nc(UUID id){return cycling?projectedNC.getOrDefault(id,store.account(id).nc):store.account(id).nc;}
    UUID resolve(Tiles.Computer c){
        currentCenters.remove(c.id);
        if(orphanAnchors.contains(c.id))return null;
        try{
            Network.Domain domain=Network.scan(world,c.getPos());
            if(domain==null)return null;
            for(Tiles.Owned t:domain.devices)if(t instanceof Tiles.Computer&&orphanAnchors.contains(((Tiles.Computer)t).id))return null;
            UUID center=EconomyAccess.resolve(c);
            if(center!=null&&blockedOwners.contains(store.account(center).owner))center=null;
            for(Tiles.Owned t:domain.devices)if(t instanceof Tiles.Computer){
                UUID id=((Tiles.Computer)t).id;
                if(center==null)currentCenters.remove(id);else currentCenters.put(id,center);
            }
            return center;
        }catch(IOException ex){throw failure(ex);}
    }
    // Resolve only through a verified domain in production; tests supply an already verified center.
    void testCenter(UUID anchor,UUID center){if(world!=null)throw new IllegalStateException("Test only");currentCenters.put(anchor,center);}
    long[] balance(UUID anchor){
        Account a=store.account(currentCenters.get(anchor));
        return a==null?new long[2]:new long[]{a.nc,a.kc};
    }
    UUID marketScope(TaskData.Job j){UUID id=center(j);return id!=null&&(world!=null||id.equals(j.owner))?id:j.owner;}
    private boolean shared(TaskData.Job j,UUID center){return world!=null||Objects.equals(center,j.owner);}
    boolean bind(TaskData.Job j,UUID center){
        if(center==null||blockedOwners.contains(j.owner)||orphanAnchors.contains(j.anchor))return false;
        try{
            Account a=store.account(center);
            boolean shared=shared(j,center);
            if(a==null||a.type!=Type.DATA_CENTER||!shared&&!j.owner.equals(a.owner))return false;
            if(shared&&!center.equals(store.binding(member("controller",j.anchor)))&&store.binding(member("task",j.terms.getUniqueId("Key")))==null)return false;
            if(!(shared?store.bindSharedTask(center,j.terms.getUniqueId("Key")):store.bindTask(center,j.owner,j.terms.getUniqueId("Key"))))return false;
            if(world!=null&&j.pool!=null)j.pool=PoolResources.id(EventJournal.SHARED_SCOPE,j.poolLabel);
            j.financeAllowed=true;return true;
        }catch(IOException ex){throw failure(ex);}
    }
    boolean canReattach(UUID previousController,UUID owner,UUID center,Collection<String> currentServerMembers,Collection<UUID> requiredServers){
        if(blockedOwners.contains(owner)||orphanAnchors.contains(previousController))return false;
        return world!=null?DataCenterIdentity.canReattachShared(store,previousController,center,currentServerMembers,requiredServers):DataCenterIdentity.canReattach(store,owner,previousController,center,currentServerMembers,requiredServers);
    }
    boolean bindOffline(TaskData.Job j,OfflineState.Snapshot s){
        if(blockedOwners.contains(j.owner)||orphanAnchors.contains(s.anchor))return false;
        UUID center=store.binding(member("task",j.terms.getUniqueId("Key")));
        if(center==null||!center.equals(store.binding(member("controller",s.anchor))))return false;
        for(TaskEngine.Node node:s.nodes)if(!center.equals(store.binding(member("server",node.id))))return false;
        return bind(j,center);
    }
    private UUID center(TaskData.Job j){return store.binding(member("task",j.terms.getUniqueId("Key")));}
    boolean bound(TaskData.Job j){
        UUID id=center(j);Account a=store.account(id);
        return id!=null&&a!=null&&a.type==Type.DATA_CENTER&&(shared(j,id)||j.owner.equals(a.owner))&&!blockedOwners.contains(j.owner)&&!orphanAnchors.contains(j.anchor);
    }
    void begin(TaskData.Job j){
        if(active!=null||!bound(j))throw new IllegalStateException("Unresolved financial task");
        active=j;pending.clear();pendingScore=0;force=false;
    }
    void recordScore(TaskData.Job j,long subunits){
        if(active!=j||!cycling)throw new IllegalStateException("Score outside confirmed simulation cycle");
        pendingScore=EconomyStore.addScore(pendingScore,subunits);
    }
    private String key(TaskData.Job j,String event){
        UUID task=j.terms.getUniqueId("Key");
        long revision=cycleMarks.containsKey(task)?j.financeRevision:Math.addExact(j.financeRevision,1);
        return Operation.paymentKey(task,0,revision,event+":"+(cycleCounts.getOrDefault(task,0)+pending.size()));
    }
    long payment(TaskData.Job j,int currency,long amount){
        if(amount<=0)return 0;
        if(active!=j||currency<0||currency>1)throw new IllegalStateException("Payment outside confirmed settlement");
        UUID id=center(j),task=j.terms.getUniqueId("Key");
        Currency coin=Currency.values()[currency];
        Kind kind=currency==1?Kind.MINING_PAYMENT:Workload.contract(j.type)?Kind.CONTRACT_PAYMENT:j.periodic()?Kind.SERVICE_PAYMENT:Kind.TASK_PAYMENT;
        pending.add(Operation.credit(key(j,"payment"),kind,coin,amount,id,"scheduler",data.ticks,task));
        long repay=coin==Currency.NCOIN?Math.min(amount,debt(id)):0;
        if(repay>0)pending.add(Operation.debit(key(j,"repay"),Kind.DEBT_PAYMENT,coin,repay,id,"scheduler",data.ticks,task));
        if(cycling&&coin==Currency.NCOIN){projectedDebt.put(id,Math.subtractExact(debt(id),repay));projectedNC.put(id,Math.addExact(nc(id),amount-repay));}
        if(amount>repay)data.jobEvent(j,EventJournal.Level.SUCCESS,EventJournal.Category.FINANCE,"payment","Payment credited",currency,amount-repay);
        if(repay>0)data.jobEvent(j,EventJournal.Level.INFO,EventJournal.Category.FINANCE,"payment","Debt repaid from earnings",currency,repay);
        return amount;
    }
    long penalty(TaskData.Job j,long amount){
        if(amount<=0)return 0;
        if(active!=j)throw new IllegalStateException("Penalty outside settlement");
        UUID id=center(j);
        pending.add(Operation.debit(key(j,"penalty"),Kind.PENALTY,Currency.NCOIN,amount,id,"scheduler",data.ticks,j.terms.getUniqueId("Key")));
        long paid=Math.min(amount,nc(id));
        if(cycling){projectedDebt.put(id,Math.addExact(debt(id),amount-paid));projectedNC.put(id,nc(id)-paid);}
        return paid;
    }
    boolean accept(TaskData.Job j,long fee){return accept(j,fee,currentCenters.get(j.anchor));}
    boolean accept(TaskData.Job j,long fee,UUID id){
        if(id==null||fee<0||!id.equals(store.binding(member("controller",j.anchor))))return false;
        Account account=store.account(id);
        if(account==null||account.type!=Type.DATA_CENTER||!shared(j,id)&&!j.owner.equals(account.owner)||nc(id)<fee)return false;
        if(store.taskMark(j.terms.getUniqueId("Key"))!=null||!bind(j,id))return false;
        begin(j);
        if(fee>0){pending.add(Operation.debit(key(j,"accept"),Kind.CONTRACT_FEE,Currency.NCOIN,fee,id,j.owner.toString(),data.ticks,j.terms.getUniqueId("Key")));if(cycling)projectedNC.put(id,nc(id)-fee);}
        finish(j,true);return true;
    }
    void checkpoint(TaskData.Job j){
        if(active==j){force=true;return;}
        if(!bound(j))return;
        begin(j);finish(j,true);
    }
    void finish(TaskData.Job j,boolean always){
        if(active!=j)throw new IllegalStateException("Mismatched financial task");
        try{
            if(always||force||!pending.isEmpty()||pendingScore>0){
                UUID task=j.terms.getUniqueId("Key");
                long previous=j.financeRevision;
                if(!cycleMarks.containsKey(task))j.financeRevision=Math.addExact(previous,1);
                NBTTagCompound state=new NBTTagCompound();
                state.setString("Scope",scope);state.setLong("Time",data.now());state.setLong("Ticks",data.ticks);
                state.setTag("Job",TaskData.writeJob(j));
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                CompressedStreamTools.writeCompressed(state,bytes);
                TaskMark mark=new TaskMark(task,j.financeRevision,bytes.toByteArray());
                if(cycling){
                    cycleMarks.put(task,mark);cycleOps.addAll(pending);cycleScore=EconomyStore.addScore(cycleScore,pendingScore);
                    cycleCounts.put(task,Math.addExact(cycleCounts.getOrDefault(task,0),pending.size()));
                }else{
                    List<Receipt> result=store.postSystemBatch(pending,mark,previous);
                    if(result.size()!=pending.size()||result.stream().anyMatch(r->!r.ok()))throw new IOException("Financial settlement rejected");
                }
                data.markDirty();
            }
        }catch(IOException|RuntimeException ex){throw failure(ex);}
        finally{active=null;pending.clear();pendingScore=0;force=false;}
    }
}
