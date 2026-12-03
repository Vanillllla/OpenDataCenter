package odc;

import java.nio.file.*;
import java.util.*;

import static odc.EconomyStore.member;

public final class DataCenterIdentityTest {
    static int checks;
    static UUID id(){return UUID.randomUUID();}
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}

    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-center-identity-");
        try(EconomyStore store=EconomyStore.open(root.resolve("store"))){
            UUID owner=id(),otherOwner=id();
            UUID oldController=id(),movedController=id(),secondController=id();
            UUID rack=id(),server=id();
            String oldMember=member("controller",oldController);
            String movedMember=member("controller",movedController);
            String secondMember=member("controller",secondController);
            String rackMember=member("rack",rack);
            String serverMember=member("server",server);

            UUID original=DataCenterIdentity.resolveCenter(store,owner,
                Arrays.asList(oldMember,rackMember,serverMember),true);
            check(original!=null,"initial verified rack/server creates a center");

            int accounts=store.accountCount();
            check(DataCenterIdentity.resolveCenter(store,owner,Collections.singletonList(movedMember),true)==null,
                "unbound controller-only LAN does not create a premature center");
            check(store.accountCount()==accounts&&store.binding(movedMember)==null,
                "isolated replacement controller leaves the ledger untouched");

            UUID restored=DataCenterIdentity.resolveCenter(store,owner,
                Arrays.asList(movedMember,rackMember,serverMember),true);
            check(original.equals(restored),"replacement terminal resolves through persistent rack/server IDs");
            check(original.equals(store.binding(movedMember)),"replacement controller is bound to the existing center");

            Set<String> currentServers=Collections.singleton(serverMember);
            Set<UUID> requiredServers=Collections.singleton(server);
            check(DataCenterIdentity.canReattach(store,owner,oldController,original,currentServers,requiredServers),
                "job can reattach when its old controller and required server belong to the same center");

            UUID same=DataCenterIdentity.resolveCenter(store,owner,
                Arrays.asList(movedMember,secondMember,rackMember,serverMember),true);
            check(original.equals(same),"two terminals in one LAN resolve to one data center");
            check(DataCenterIdentity.canReattach(store,owner,oldController,same,currentServers,requiredServers),
                "additional terminal does not break existing job identity");

            UUID otherController=id(),otherRack=id(),otherServer=id();
            String otherControllerMember=member("controller",otherController);
            String otherRackMember=member("rack",otherRack);
            String otherServerMember=member("server",otherServer);
            UUID independent=DataCenterIdentity.resolveCenter(store,owner,
                Arrays.asList(otherControllerMember,otherRackMember,otherServerMember),true);
            check(independent!=null&&!independent.equals(original),"independent infrastructure receives a separate center");
            check(!DataCenterIdentity.canReattach(store,owner,oldController,independent,
                Collections.singleton(otherServerMember),Collections.singleton(otherServer)),
                "task from first center cannot migrate into an independent center");
            check(!DataCenterIdentity.canReattach(store,owner,oldController,original,
                Collections.singleton(otherServerMember),Collections.singleton(otherServer)),
                "matching owner and account are insufficient without the task's server UUIDs");
            check(!DataCenterIdentity.canReattach(store,owner,oldController,original,
                currentServers,Arrays.asList(server,otherServer)),
                "partial server overlap cannot reattach a multi-host task");
            check(!DataCenterIdentity.canReattach(store,otherOwner,oldController,original,
                currentServers,requiredServers),"center owner is verified");
            check(!DataCenterIdentity.canReattach(store,owner,otherController,original,
                currentServers,requiredServers),"old controller binding is verified");

            check(DataCenterIdentity.resolveCenter(store,owner,Collections.singletonList(oldMember),true).equals(original),
                "previously bound controller can still resolve a rackless fragment");
            check(DataCenterIdentity.resolveCenter(store,owner,Arrays.asList(movedMember,rackMember,serverMember),false)==null,
                "incomplete observations cannot enroll or merge a center");
            check(DataCenterIdentity.resolveCenter(store,owner,
                Arrays.asList(oldMember,otherControllerMember,otherRackMember,otherServerMember),true)==null,
                "a domain containing two independent centers fails closed");
        }finally{
            EconomyStoreTest.cleanup(root);
        }
        System.out.println("DataCenterIdentityTest PASS: "+checks+" checks");
    }
}
