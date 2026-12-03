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
        Path storePath=root.resolve("store");
        UUID owner=id(),otherOwner=id(),oldController=id(),movedController=id(),secondController=id();
        UUID rack=id(),server=id(),original=null;
        String oldMember=member("controller",oldController),movedMember=member("controller",movedController);
        String secondMember=member("controller",secondController),rackMember=member("rack",rack),serverMember=member("server",server);
        try{
            try(EconomyStore store=EconomyStore.open(storePath)){
                original=DataCenterIdentity.resolveCenter(store,owner,Arrays.asList(oldMember,rackMember,serverMember),true);
                check(original!=null,"initial verified rack/server creates a center");

                // Reproduce a save made by the old code: a replacement terminal was enrolled alone.
                UUID provisional=store.resolveCenter(owner,Collections.singletonList(movedMember),true);
                check(provisional!=null&&!provisional.equals(original),"old code created a provisional controller-only account");
                UUID restored=DataCenterIdentity.resolveCenter(store,owner,Arrays.asList(movedMember,rackMember,serverMember),true);
                check(original.equals(restored),"legacy provisional account is safely reattached through server UUIDs");
                check(original.equals(store.binding(movedMember)),"replacement controller binding is durably redirected");
                check(store.account(provisional).nc==0&&store.account(provisional).debt==0,
                    "empty provisional account is retained without moving money");

                Set<String> currentServers=Collections.singleton(serverMember);
                Set<UUID> requiredServers=Collections.singleton(server);
                check(DataCenterIdentity.canReattach(store,owner,oldController,original,currentServers,requiredServers),
                    "job can reattach when its old controller and required server belong to the same center");

                UUID same=DataCenterIdentity.resolveCenter(store,owner,
                    Arrays.asList(movedMember,secondMember,rackMember,serverMember),true);
                check(original.equals(same),"two terminals in one LAN resolve to one data center");
                check(DataCenterIdentity.canReattach(store,owner,oldController,same,currentServers,requiredServers),
                    "additional terminal does not break existing job identity");

                // The exact recovered center must accept bank transfers in both directions.
                UUID bank=store.bank("Owner",owner).id;
                check(store.postSystem(EconomyStore.Operation.credit("test:bank-funded",EconomyStore.Kind.CORRECTION_CREDIT,
                    EconomyStore.Currency.NCOIN,10000,bank,"test",1,null)).ok(),"fund personal bank");
                UUID deposit=id(),withdraw=id();
                check(store.depositFromBank(restored,"Owner",owner,deposit,4000,2).ok(),"deposit after terminal replacement");
                check(store.depositFromBank(same,"Owner",owner,deposit,4000,3).ok(),"same deposit nonce cannot duplicate payment");
                check(store.account(original).nc==4000&&store.account(bank).nc==6000,"deposit targets original center");
                check(store.withdraw(same,"Owner",owner,withdraw,1000,4).ok(),"withdraw through second controller");
                check(store.withdraw(restored,"Owner",owner,withdraw,1000,5).ok(),"same withdrawal nonce cannot duplicate payment");
                check(store.account(original).nc==3000&&store.account(bank).nc==7000,"withdraw targets personal bank");
                check(store.withdraw(restored,"Visitor",otherOwner,id(),1,6).status==EconomyStore.Status.DENIED,
                    "another owner cannot withdraw through recovered terminal");
                check(store.depositFromBank(restored,"Visitor",otherOwner,id(),1,6).status==EconomyStore.Status.DENIED,
                    "another owner cannot deposit through recovered terminal");
                check(store.withdraw(restored,"Owner",owner,id(),store.account(original).withdrawable(EconomyStore.Currency.NCOIN),7).ok(),
                    "withdraw all after reattachment");
                check(store.account(original).nc==0&&store.account(bank).nc==10000,"round trip conserves money");
                int accounts=store.accountCount();UUID isolatedController=id();
                String isolatedMember=member("controller",isolatedController);
                check(DataCenterIdentity.resolveCenter(store,owner,Collections.singletonList(isolatedMember),true)==null,
                    "unbound controller-only LAN does not create a premature center");
                check(store.accountCount()==accounts&&store.binding(isolatedMember)==null,
                    "isolated replacement controller leaves the ledger untouched");

                // A provisional account with any financial activity is not silently merged.
                UUID fundedController=id();String fundedMember=member("controller",fundedController);
                UUID funded=store.resolveCenter(owner,Collections.singletonList(fundedMember),true);
                store.postSystem(EconomyStore.Operation.credit("test:provisional-credit",
                    EconomyStore.Kind.CORRECTION_CREDIT,EconomyStore.Currency.NCOIN,1000,funded,"test",1,null));
                check(DataCenterIdentity.resolveCenter(store,owner,Arrays.asList(fundedMember,rackMember,serverMember),true)==null,
                    "provisional account with financial history is not merged");
                check(funded.equals(store.binding(fundedMember))&&store.account(funded).nc==1000,
                    "non-empty provisional account and its balance remain untouched");

                UUID otherController=id(),otherRack=id(),otherServer=id();
                String otherControllerMember=member("controller",otherController);
                String otherRackMember=member("rack",otherRack),otherServerMember=member("server",otherServer);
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
            }
            try(EconomyStore reopened=EconomyStore.open(storePath)){
                check(original.equals(reopened.binding(movedMember)),"provisional-account recovery survives WAL replay");
                check(reopened.account(original).nc==0&&reopened.bank("Owner",owner).nc==10000,"wallet round trip survives WAL replay");
            }
        }finally{
            EconomyStoreTest.cleanup(root);
        }
        System.out.println("DataCenterIdentityTest PASS: "+checks+" checks");
    }
}
