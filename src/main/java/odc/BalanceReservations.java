package odc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Revalidates old physical reservations once their real servers are visible. */
final class BalanceReservations {
    static void revalidate(TaskData data,List<TaskData.Job> jobs,List<Tiles.Rack> racks){
        String hash=BalanceCatalog.current().data.checksum;
        if(jobs.stream().noneMatch(job->job.enabled&&!hash.equals(job.balanceChecksum)))return;
        Set<UUID> loaded=new HashSet<>();
        List<TaskEngine.Node> nodes=new ArrayList<>();
        for(int ri=0;ri<racks.size();ri++){
            Tiles.Rack rack=racks.get(ri);
            for(int bay=0;bay<rack.capacity();bay++)if(rack.isServer(bay)){
                net.minecraft.item.ItemStack stack=rack.slots.get(bay);
                UUID id=ClusterScheduler.serverId(stack);
                if(!loaded.add(id)||Hardware.state(stack)!=ServerSpec.READY)continue;
                int[] parts=Hardware.operationalSpec(stack);
                nodes.add(new TaskEngine.Node(id,ri,Math.min(ServerSpec.nic(parts),rack.patchLimit(bay)),parts,
                    data.poolId(rack.owner,id),Hardware.chassis(stack)));
            }
        }
        revalidate(data,jobs,loaded,nodes,racks.size(),hash);
    }

    static void revalidate(TaskData data,List<TaskData.Job> jobs,Set<UUID> loaded,List<TaskEngine.Node> nodes,int racks,String hash){
        FixedResources.Ledger visible=new FixedResources.Ledger(nodes,new int[racks],0,Collections.emptySet(),Collections.emptyList(),null);
        for(TaskData.Job job:jobs){
            if(!job.enabled||hash.equals(job.balanceChecksum))continue;
            boolean allLoaded=true;
            String reason=null;
            for(PoolResources.Binding binding:job.bindings){
                if(!loaded.contains(binding.server)){allLoaded=false;continue;}
                PoolResources.Device device=visible.devices.get(FixedResources.key(binding));
                if(device==null||!binding.matches(device)||binding.amount>visible.capacity(device)||binding.io>device.speed){
                    reason=binding.kind+" / "+binding.server.toString().substring(0,8)+" / slot "+binding.slot;
                    break;
                }
            }
            if(reason==null&&!allLoaded)continue;
            if(reason==null){
                FixedResources.Ledger ledger=new FixedResources.Ledger(nodes,new int[racks],0,Collections.emptySet(),data.jobs,job);
                ledger.routedNetwork=true;
                FixedResources.Evaluation result=FixedResources.evaluate(job,ledger);
                if(!result.error.isEmpty())reason=result.detail.isEmpty()?result.error:result.detail;
            }
            job.balanceChecksum=hash;
            if(reason!=null)data.pauseForBalance(job,reason);
            else data.markDirty();
        }
    }
}
