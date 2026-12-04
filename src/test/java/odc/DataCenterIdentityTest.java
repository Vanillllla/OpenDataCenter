package odc;

import java.nio.file.*;
import java.util.*;

import static odc.EconomyStore.member;

public final class DataCenterIdentityTest {
    static int checks;
    static UUID id(){return UUID.randomUUID();}
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}

    static void shared(Path path)throws Exception{
        UUID a=id(),b=id(),center,other;
        String t1=member("controller",id()),t2=member("controller",id()),r1=member("rack",id()),r2=member("rack",id()),r3=member("rack",id());
        UUID task=id(),nonce=id(),bank;
        try(EconomyStore store=EconomyStore.open(path)){
            center=store.resolveCenter(a,Arrays.asList(t1,r1),true);
            other=store.resolveCenter(b,Arrays.asList(t2,r2),true);
            check(!center.equals(other),"old accounts were independent");
            check(store.postSystem(EconomyStore.Operation.credit("shared:funded",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,10000,center,"test",0,null)).ok(),"fund existing center");
            check(center.equals(DataCenterIdentity.resolveShared(store,Arrays.asList(t1,t2,r1,r2),true)),"mixed legacy owners share the funded account and reconcile empty one");
            check(center.equals(store.binding(t2))&&center.equals(store.binding(r2)),"both builders' infrastructure is bound to the same account");
            check(DataCenterIdentity.resolveShared(store,Arrays.asList(t1,t2,r1,r2),false)==null,"unverified topology stays blocked");
            check(DataCenterIdentity.resolveShared(store,Arrays.asList(t1,t1,r1),true)==null,"duplicate device UUID stays blocked");
            UUID separate=DataCenterIdentity.resolveShared(store,Collections.singletonList(r3),true);
            check(separate!=null&&!separate.equals(center),"unconnected LAN has separate balance");
            check(store.bindSharedTask(center,task)&&!store.bindSharedTask(separate,task),"task cannot be rebound to a different account");
            bank=store.bank("SecondBuilder",b).id;
            check(store.postSystem(EconomyStore.Operation.credit("shared:bank",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,5000,bank,"test",0,null)).ok(),"fund second player's bank");
            check(store.depositFromBankShared(center,"SecondBuilder",b,nonce,2000,1).ok(),"second player can fund center");
            check(store.depositFromBankShared(center,"SecondBuilder",b,nonce,2000,2).ok(),"shared deposit replay");
            check(store.withdrawShared(center,"SecondBuilder",b,id(),1000,3).ok(),"second player can withdraw");
            check(store.account(center).nc==11000&&store.account(bank).nc==4000,"balances conserved");
            byte[] secret=CryptoCredential.generate();UUID wallet=store.initializeCrypto(secret).id;
            check(store.postSystem(EconomyStore.Operation.credit("shared:kc",EconomyStore.Kind.CREDIT,EconomyStore.Currency.KRIPTOCOIN,1000,center,"test",0,null)).ok(),"fund KC");
            check(store.depositCryptoShared(center,b,id(),wallet,CryptoCredential.generate(),500,4).status==EconomyStore.Status.DENIED,"invalid crypto credential denied");
            check(store.depositCryptoShared(center,b,id(),wallet,secret,500,4).ok()&&store.account(wallet).kc==500,"shared KC withdrawal uses authenticated key");
            check(store.postSystem(EconomyStore.Operation.credit("shared:other",EconomyStore.Kind.CREDIT,EconomyStore.Currency.NCOIN,500,separate,"test",0,null)).ok(),"fund independent LAN");
            check(DataCenterIdentity.resolveShared(store,Arrays.asList(t1,r1,r2,t2,r3),true)==null,"two active accounts fail closed");
            check(store.account(center).nc==11000&&store.account(separate).nc==500,"conflicting balances unchanged");
        }
        try(EconomyStore store=EconomyStore.open(path)){
            check(center.equals(store.binding(t2))&&center.equals(store.binding(r2))&&store.account(center).nc==11000&&store.account(bank).nc==4000,"shared binding and transfers survive WAL reopen");
            check(center.equals(store.binding(member("task",task))),"task binding survived");
        }
    }

    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-center-identity-");
        Path storePath=root.resolve("store");
        UUID owner=id(),otherOwner=id(),oldController=id(),movedController=id(),secondController=id();
        UUID rack=id(),server=id(),original=null;
        String oldMember=member("controller",oldController),movedMember=member("controller",movedController);
        String secondMember=member("controller",secondController),rackMember=member("rack",rack),serverMember=member("server",server);
        try{
            shared(root.resolve("shared"));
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
