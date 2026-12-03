package odc;

import java.io.IOException;
import java.util.*;

/** Stable data-center identity is derived from persistent infrastructure, never terminal coordinates. */
final class DataCenterIdentity {
    private DataCenterIdentity(){}

    /**
     * Resolve only when the observed LAN has persistent infrastructure or already-known identity.
     * An unbound controller by itself is not a data center: registering it would reserve a new
     * account before it is connected to its existing racks and servers.
     */
    static UUID resolveCenter(EconomyStore store,UUID owner,Collection<String> members,boolean verified)throws IOException{
        if(store==null||owner==null||members==null||members.isEmpty()||!verified||!canResolve(store,members))return null;
        UUID resolved=store.resolveCenter(owner,members,true);
        if(resolved!=null)return resolved;

        // Older builds could bind a freshly placed, isolated controller to an empty account
        // before its cable was connected. Repair that save only if rack/server members identify
        // exactly one destination and every conflicting account is provably empty.
        Set<UUID> infrastructureCenters=new HashSet<>(),provisionalCenters=new HashSet<>();
        for(String member:members){
            UUID bound=store.binding(member);if(bound==null)continue;
            if(member.startsWith("rack:")||member.startsWith("server:"))infrastructureCenters.add(bound);
        }
        if(infrastructureCenters.size()!=1)return null;
        UUID target=infrastructureCenters.iterator().next();
        for(String member:members){
            UUID bound=store.binding(member);
            if(bound==null||bound.equals(target))continue;
            if(!member.startsWith("controller:")&&!member.startsWith("network:"))return null;
            provisionalCenters.add(bound);
        }
        if(provisionalCenters.isEmpty()||!store.rebindEmptyControllerCenters(provisionalCenters,target,owner,members))return null;
        System.err.println("[ODC] Reattached empty provisional controller account(s) to the verified data center "+target);
        return store.resolveCenter(owner,members,true);
    }

    static boolean canResolve(EconomyStore store,Collection<String> members){
        if(store==null||members==null||members.isEmpty())return false;
        for(String member:members){
            if(member==null)continue;
            if(member.startsWith("rack:")||member.startsWith("server:"))return true;
            if(store.binding(member)!=null)return true;
        }
        return false;
    }

    /**
     * A task may move to a replacement controller only when its old controller and every
     * server UUID required by that task are proven members of the same financial center.
     * Requiring all task hosts prevents two split LAN fragments from scheduling the same job.
     */
    static boolean canReattach(EconomyStore store,UUID owner,UUID previousController,UUID center,
                               Collection<String> currentServerMembers,Collection<UUID> requiredServers){
        if(store==null||owner==null||previousController==null||center==null||
                currentServerMembers==null||requiredServers==null||requiredServers.isEmpty())return false;
        EconomyStore.Account account=store.account(center);
        if(account==null||account.type!=EconomyStore.Type.DATA_CENTER||!owner.equals(account.owner))return false;
        if(!center.equals(store.binding(EconomyStore.member("controller",previousController))))return false;
        Set<String> current=new HashSet<>(currentServerMembers);
        for(UUID server:requiredServers){
            if(server==null)return false;
            String member=EconomyStore.member("server",server);
            if(!current.contains(member)||!center.equals(store.binding(member)))return false;
        }
        return true;
    }
}
