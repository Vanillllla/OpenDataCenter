package odc;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import odc.EconomyStore.Currency;
import static odc.EconomyStore.*;

public final class EconomyStoreTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Economy check "+checks);}
    static void eq(long a,long b){check(a==b);}
    static UUID id(){return UUID.randomUUID();}
    static Operation credit(String k,Currency c,long v,UUID to){return Operation.credit(k,Kind.CREDIT,c,v,to,"test",0,null);}
    static Operation debit(String k,long v,UUID from){return Operation.debit(k,Kind.DEBIT,Currency.NCOIN,v,from,"test",0,null);}
    static void cleanup(Path p)throws IOException{
        try(java.util.stream.Stream<Path> s=Files.walk(p)){for(Path f:(Iterable<Path>)s.sorted(Comparator.reverseOrder())::iterator)Files.deleteIfExists(f);}
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-economy-test-");
        try{functional(root.resolve("functional"));corruption(root.resolve("corrupt"));missingAndSnapshot(root.resolve("missing"),root.resolve("snapshot"));concurrent(root.resolve("concurrent"));walletWithdrawals(root.resolve("withdrawals"));bankDeposits(root.resolve("bank-deposits"));adminCredits(root.resolve("admin"));taskBatches(root);benchmark(root);System.out.println("EconomyStore: "+checks+" checks");}
        finally{cleanup(root);}
    }
    static void functional(Path p)throws Exception{
        eq(amount("12.345"),12345);check(format(12345).equals("12.345"));
        try{amount("1.0001");throw new AssertionError();}catch(ArithmeticException expected){checks++;}
        try{amount("-1");throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
        try{amount("999999999999999999999");throw new AssertionError();}catch(ArithmeticException expected){checks++;}
        UUID owner=id(),other=id(),bank,dc,crypto,task=id(),r1=id(),r2=id(),c1=id(),c2=id(),dc2;
        String a=member("rack",r1),b=member("rack",r2),c=member("controller",c1),d=member("controller",c2);
        UUID nonce=id(),tx;String oldKey="initial";
        try(EconomyStore s=open(p)){
            bank=s.bank("Steve",owner).id;
            check(s.bank("STEVE",other).id.equals(bank));check(s.account(bank).profile.equals(other));
            check(!s.bank("Alex",other).id.equals(bank));
            check(s.resolveCenter(owner,Arrays.asList(a,c),false)==null);
            dc=s.resolveCenter(owner,Arrays.asList(a,c),true);check(dc!=null);
            check(s.resolveCenter(owner,Arrays.asList(a,b,c,d),true).equals(dc));
            check(s.resolveCenter(owner,Arrays.asList(b,d),true).equals(dc)); // split
            check(s.resolveCenter(other,Arrays.asList(a),true)==null);
            check(s.resolveCenter(owner,Arrays.asList(b,member("controller",id())),true).equals(dc)); // replaced terminal
            dc2=s.resolveCenter(owner,Arrays.asList(member("rack",id())),true);
            String otherMember=member("controller",id());
            // Bind a distinct center via its existing member, then attempt a merge.
            String x=member("task",id());check(s.bindTask(dc2,owner,UUID.fromString(x.substring(5))));
            check(s.resolveCenter(owner,Arrays.asList(a,x,otherMember),true)==null);check(s.binding(otherMember)==null);
            check(s.bindTask(dc,owner,task));check(!s.bindTask(dc2,owner,task));
            crypto=s.newCryptoWallet().id;
            Receipt receipt=s.postSystem(credit(oldKey,Currency.NCOIN,10000,dc));check(receipt.ok());tx=receipt.id;
            check(s.postSystem(credit(oldKey,Currency.NCOIN,10000,dc)).id.equals(tx));
            check(s.postSystem(credit(oldKey,Currency.NCOIN,10001,dc)).status==Status.CONFLICT);
            check(s.postSystem(credit("crypto",Currency.KRIPTOCOIN,777,dc)).ok());
            check(s.postSystem(credit("wrong",Currency.KRIPTOCOIN,1,bank)).status==Status.INVALID);
            check(s.postSystem(credit("bad",Currency.NCOIN,-1,dc)).status==Status.INVALID);
            check(s.withdraw(dc,"Steve",other,id(),1,0).status==Status.DENIED);
            check(s.withdraw(dc,"Steve",owner,nonce,3000,0).ok());
            check(s.withdraw(dc,"STEVE",owner,nonce,3000,10).ok()); // same normalized identity, time excluded
            eq(s.account(dc).nc,7000);eq(s.account(bank).nc,3000);eq(s.account(dc).kc,777);
            check(s.postSystem(debit("insufficient",7001,dc)).status==Status.INSUFFICIENT);
            check(s.postSystem(Operation.debit("penalty",Kind.PENALTY,Currency.NCOIN,8000,dc,"test",0,null)).ok());
            eq(s.account(dc).nc,0);eq(s.account(dc).debt,1000);
            Operation payment=Operation.credit(Operation.paymentKey(task,0,1,"work"),Kind.TASK_PAYMENT,Currency.NCOIN,5000,dc,"scheduler",20,task);
            check(s.postSystemBatch(Arrays.asList(payment),new TaskMark(task,1,new byte[]{1,2,3}),0).get(0).ok());
            check(s.postSystem(payment).ok());eq(s.account(dc).nc,5000);
            check(s.postSystem(Operation.debit("repay",Kind.DEBT_PAYMENT,Currency.NCOIN,1000,dc,"test",0,null)).ok());
            eq(s.account(dc).nc,4000);eq(s.account(dc).debt,0);
            check(s.postSystemBatch(Arrays.asList(credit("batch1",Currency.NCOIN,1,dc),debit("batch2",5000,dc)),null,0).get(0).status==Status.INSUFFICIENT);
            eq(s.account(dc).nc,4000);check(s.receipt("batch1")==null);
            check(s.postSystem(credit("overflow",Currency.NCOIN,Long.MAX_VALUE,dc)).status==Status.OVERFLOW);
            check(s.postSystem(new Operation("key-copy",Kind.TRANSFER,Currency.KRIPTOCOIN,77,dc,crypto,"trusted-system",0,null)).ok());eq(s.account(crypto).kc,77);
            Operation legacy=Operation.credit("legacy:v1:save:old:balance",Kind.IMPORT_CREDIT,Currency.NCOIN,100,bank,"migration:v1",0,null);
            check(s.importLegacy(Arrays.asList(legacy)).get(0).ok());check(s.importLegacy(Arrays.asList(legacy)).get(0).ok());eq(s.account(bank).nc,3100);
            check(s.importLegacy(Arrays.asList(Operation.credit(legacy.key,Kind.IMPORT_CREDIT,Currency.NCOIN,101,bank,"migration:v1",0,null))).get(0).status==Status.CONFLICT);
            check(s.history(dc,0,20).size()>0);check(s.history(dc,1000,10).isEmpty());
            for(int i=0;i<520;i++)check(s.postSystem(credit("history:"+i,Currency.NCOIN,1,dc)).ok());
            eq(s.history(dc,0,128).size(),128);eq(s.history(dc,511,5).size(),1);
            s.checkpoint(); // portable fallback retains original log
        }
        try(EconomyStore s=open(p)){
            eq(s.account(dc).nc,4520);eq(s.account(bank).nc,3100);eq(s.account(crypto).kc,77);
            check(s.receipt(oldKey).id.equals(tx));check(s.binding(a).equals(dc));check(s.binding(b).equals(dc));
            check(s.taskMark(task).revision==1&&Arrays.equals(s.taskMark(task).state(),new byte[]{1,2,3}));
            eq(s.history(dc,511,5).size(),1);
            check(s.postSystem(credit(oldKey,Currency.NCOIN,10000,dc)).ok());eq(s.account(dc).nc,4520);
            try{try(EconomyStore ignored=open(p)){throw new AssertionError("Second writer opened");}}catch(IOException|java.nio.channels.OverlappingFileLockException expected){checks++;}
        }
        // Simulate torn tail: all acknowledged transactions remain intact.
        try(RandomAccessFile f=new RandomAccessFile(p.resolve("economy-v1.wal").toFile(),"rw")){f.seek(f.length());f.writeInt(30);f.write(new byte[]{1,2,3});}
        try(EconomyStore s=open(p)){eq(s.account(dc).nc,4520);check(s.postSystem(credit("after-torn",Currency.NCOIN,1,dc)).ok());}
        try(EconomyStore s=open(p)){eq(s.account(dc).nc,4521);}
    }
    static void adminCredits(Path p)throws Exception{
        UUID bank,wallet;
        try(EconomyStore s=open(p)){
            bank=s.bank("Admin",id()).id;
            wallet=s.initializeCrypto(CryptoCredential.generate()).id;
            long score=s.totalScore();
            Operation nc=Operation.credit("admin:nc",Kind.CORRECTION_CREDIT,Currency.NCOIN,amount("12.345"),bank,"admin:console",1,null);
            Operation kc=Operation.credit("admin:kc",Kind.CORRECTION_CREDIT,Currency.KRIPTOCOIN,amount("2.001"),wallet,"admin:console",1,null);
            check(s.postSystem(nc).ok());check(s.postSystem(nc).ok());check(s.postSystem(kc).ok());
            eq(s.account(bank).nc,12345);eq(s.account(wallet).kc,2001);eq(s.totalScore(),score);
            check(s.postSystem(Operation.credit("admin:wrong",Kind.CORRECTION_CREDIT,Currency.KRIPTOCOIN,1,bank,"admin:console",1,null)).status==Status.INVALID);
        }
        try(EconomyStore s=open(p)){
            eq(s.account(bank).nc,12345);eq(s.account(wallet).kc,2001);eq(s.totalScore(),0);
            check(s.history(bank,0,1).size()==1);check(s.history(wallet,0,1).size()==1);
        }
    }
    static void walletWithdrawals(Path p)throws Exception{
        UUID owner=id(),other=id(),center,bank,otherBank,nonce=id(),full=id();
        try(EconomyStore s=open(p)){
            center=s.resolveCenter(owner,Arrays.asList(member("controller",id()),member("controller",id())),true);
            bank=s.bank("Owner",owner).id;otherBank=s.bank("Visitor",other).id;
            check(s.postSystem(credit("fund",Currency.NCOIN,10000,center)).ok());
            check(s.importLegacy(Collections.singletonList(Operation.credit("legacy:v1:wallet-test:debt",Kind.IMPORT_DEBT,Currency.NCOIN,2000,center,"migration:v1",0,null))).get(0).ok());
            eq(s.account(center).withdrawable(Currency.NCOIN),8000);
            check(s.withdraw(center,"Visitor",other,id(),1000,1).status==Status.DENIED);
            check(s.withdraw(center,"Owner",owner,id(),8001,1).status==Status.INSUFFICIENT);
            check(s.withdraw(center,"Owner",owner,nonce,3000,1).ok());
            check(s.withdraw(center,"OWNER",owner,nonce,3000,2).ok());
            eq(s.account(center).nc,7000);eq(s.account(bank).nc,3000);eq(s.account(otherBank).nc,0);
            check(s.withdraw(center,"Owner",owner,nonce,3001,2).status==Status.CONFLICT);
            ExecutorService pool=Executors.newFixedThreadPool(2);
            try{
                Callable<Receipt> transfer=()->s.withdraw(center,"Owner",owner,id(),3000,3);
                Future<Receipt> a=pool.submit(transfer),b=pool.submit(transfer);
                check(a.get().ok()!=b.get().ok());
            }finally{pool.shutdownNow();}
            long available=s.account(center).withdrawable(Currency.NCOIN);eq(available,2000);
            check(s.withdraw(center,"Owner",owner,full,available,4).ok());
            check(s.withdraw(center,"Owner",owner,full,available,5).ok());
            eq(s.account(center).nc,2000);eq(s.account(center).debt,2000);eq(s.account(bank).nc,8000);
            eq(s.account(center).withdrawable(Currency.NCOIN),0);
            check(s.withdraw(center,"Owner",owner,id(),1,5).status==Status.INSUFFICIENT);
            check(s.postSystem(Operation.debit("repay",Kind.DEBT_PAYMENT,Currency.NCOIN,2000,center,"test",6,null)).ok());
            eq(s.account(center).nc,0);eq(s.account(center).debt,0);
            check(s.postSystem(credit("overflow-fund",Currency.NCOIN,1,center)).ok());
            // Destination total at Long.MAX_VALUE: rejected transfer must leave source intact.
            check(s.postSystem(credit("max-bank",Currency.NCOIN,Long.MAX_VALUE-8000,bank)).ok());
            check(s.withdraw(center,"Owner",owner,id(),1,7).status==Status.OVERFLOW);
            eq(s.account(center).nc,1);eq(s.account(bank).nc,Long.MAX_VALUE);
        }
        try(EconomyStore s=open(p)){
            eq(s.account(center).nc,1);eq(s.account(center).debt,0);eq(s.account(bank).nc,Long.MAX_VALUE);
            check(s.withdraw(center,"Owner",owner,nonce,3000,8).ok());eq(s.account(center).nc,1);
        }
    }
    static void bankDeposits(Path p)throws Exception{
        UUID owner=id(),other=id(),center,bank,nonce=id(),partial=id(),retry=id();
        try(EconomyStore s=open(p)){
            center=s.resolveCenter(owner,Arrays.asList(member("controller",id()),member("controller",id())),true);
            bank=s.bank("Owner",owner).id;
            UUID visitor=s.bank("Visitor",other).id;
            check(s.postSystem(credit("personal-fund",Currency.NCOIN,20000,bank)).ok());
            check(s.importLegacy(Collections.singletonList(Operation.credit("legacy:v1:bank-deposit:debt",Kind.IMPORT_DEBT,
                Currency.NCOIN,7000,center,"migration:v1",0,null))).get(0).ok());
            check(s.depositFromBank(center,"Visitor",other,id(),1000,1).status==Status.DENIED);
            check(s.depositFromBank(center,"Owner",owner,id(),20001,1).status==Status.INSUFFICIENT);
            check(s.depositFromBank(center,"Owner",owner,nonce,5000,2).ok());
            check(s.depositFromBank(center,"OWNER",owner,nonce,5000,3).ok()); // same nonce is idempotent
            check(s.depositFromBank(center,"Owner",owner,nonce,5001,3).status==Status.CONFLICT);
            eq(s.account(bank).nc,15000);eq(s.account(center).nc,0);eq(s.account(center).debt,2000);
            eq(s.account(center).ncIn,5000);eq(s.account(bank).ncOut,5000);
            check(s.depositFromBank(center,"Owner",owner,partial,4000,4).ok());
            eq(s.account(bank).nc,11000);eq(s.account(center).nc,2000);eq(s.account(center).debt,0);
            eq(s.account(center).withdrawable(Currency.NCOIN),2000);
            check(s.history(center,0,10).stream().anyMatch(h->h.operation.kind==Kind.BANK_DEPOSIT&&h.operation.amount==4000));
            check(s.depositFromBank(center,"Owner",owner,retry,1,5).ok());
            eq(s.account(center).nc,2001);eq(s.account(center).debt,0);
            check(s.account(visitor).nc==0);
        }
        try(EconomyStore s=open(p)){
            eq(s.account(bank).nc,10999);eq(s.account(center).nc,2001);eq(s.account(center).debt,0);
            check(s.depositFromBank(center,"Owner",owner,nonce,5000,8).ok());eq(s.account(bank).nc,10999);
        }
    }
    static void corruption(Path p)throws Exception{
        try(EconomyStore s=open(p)){s.bank("Player",id());}
        Path log=p.resolve("economy-v1.wal");long size=Files.size(log);
        try(RandomAccessFile f=new RandomAccessFile(log.toFile(),"rw")){f.seek(size-1);int b=f.readUnsignedByte();f.seek(size-1);f.writeByte(b^1);}
        try{try(EconomyStore ignored=open(p)){throw new AssertionError("Corruption accepted");}}catch(IOException expected){checks++;}
        eq(Files.size(log),size); // do not replace or silently reset corrupt store
    }
    static void missingAndSnapshot(Path missing,Path snap)throws Exception{
        try(EconomyStore s=open(missing)){s.bank("Player",id());}
        Files.delete(missing.resolve("economy-v1.wal"));
        try{try(EconomyStore ignored=open(missing)){throw new AssertionError("Missing ledger silently recreated");}}catch(IOException expected){checks++;}
        boolean compacted;
        try(EconomyStore s=open(snap)){s.bank("Player",id());compacted=s.checkpoint();}
        if(compacted){
            try(RandomAccessFile f=new RandomAccessFile(snap.resolve("economy-v1.wal").toFile(),"rw")){f.setLength(12);}
            try{try(EconomyStore ignored=open(snap)){throw new AssertionError("Truncated checkpoint accepted");}}catch(IOException expected){checks++;}
        }
    }
    static void concurrent(Path p)throws Exception{
        try(EconomyStore s=open(p)){
            UUID bank=s.bank("Player",id()).id;check(s.postSystem(credit("initial",Currency.NCOIN,100,bank)).ok());
            ExecutorService pool=Executors.newFixedThreadPool(8);
            try{
                List<Future<Receipt>> pending=new ArrayList<>();
                for(int i=0;i<30;i++){final int k=i;pending.add(pool.submit(()->s.postSystem(debit("spend:"+k,10,bank))));}
                int paid=0;for(Future<Receipt> f:pending)if(f.get().ok())paid++;
                eq(paid,10);eq(s.account(bank).nc,0);
            }finally{pool.shutdownNow();}
        }
    }
    static void taskBatches(Path root)throws Exception{
        for(int count:new int[]{100,1000,10000}){
            Path p=root.resolve("task-batch-"+count);UUID owner=id(),dc;
            List<UUID> tasks=new ArrayList<>();
            try(EconomyStore s=open(p)){
                dc=s.resolveCenter(owner,Collections.singletonList(member("controller",id())),true);
                List<Operation> ops=new ArrayList<>();List<TaskMark> marks=new ArrayList<>();
                for(int i=0;i<count;i++){
                    UUID task=id();tasks.add(task);check(s.bindTask(dc,owner,task));
                    ops.add(Operation.credit(Operation.paymentKey(task,0,1,"confirmed"),Kind.TASK_PAYMENT,Currency.NCOIN,1,dc,"scheduler",20,task));
                    marks.add(new TaskMark(task,1,new byte[]{1,2,3}));
                }
                long start=System.nanoTime();List<Receipt> results=s.postTaskBatch(ops,marks);
                eq(results.size(),count);check(results.stream().allMatch(Receipt::ok));eq(s.account(dc).nc,count);
                System.out.println("Economy settlement "+count+" synthetic task payments + checkpoints: "+(System.nanoTime()-start)/1000000+" ms (standalone, not Minecraft MSPT)");
                UUID first=tasks.get(0);try{s.postTaskBatch(ops,marks);throw new AssertionError("Repeated task revision");}catch(IllegalStateException expected){checks++;}
                eq(s.account(dc).nc,count);
                Operation bad=Operation.debit(Operation.paymentKey(first,0,2,"invalid"),Kind.CONTRACT_FEE,Currency.NCOIN,count+1,dc,"scheduler",21,first);
                check(s.postTaskBatch(Collections.singletonList(bad),Collections.singletonList(new TaskMark(first,2,new byte[]{4}))).get(0).status==Status.INSUFFICIENT);
                check(s.taskMark(first).revision==1);
            }
            try(EconomyStore s=open(p)){eq(s.account(dc).nc,count);for(UUID task:tasks)check(s.taskMark(task).revision==1);}
        }
    }
    static void benchmark(Path root)throws Exception{
        for(int count:new int[]{100,1000,10000}){
            long start=System.nanoTime();
            try(EconomyStore s=open(root.resolve("bench-"+count))){
                List<Operation> batch=new ArrayList<>();
                for(int i=0;i<count;i++){UUID account=s.bank("P"+i,id()).id;batch.add(credit("bench:"+i,Currency.NCOIN,100,account));}
                eq(s.accountCount(),count);
                for(int i=0;i<batch.size();i+=1000){List<Operation> part=batch.subList(i,Math.min(i+1000,batch.size()));List<Receipt> receipts=s.postSystemBatch(part,null,0);eq(receipts.size(),part.size());for(Receipt r:receipts)check(r.ok());}
                long elapsed=System.nanoTime()-start;
                System.out.println("Economy benchmark "+count+" accounts + "+count+" credits: "+(elapsed/1000000)+" ms (standalone durable I/O, not Minecraft MSPT)");
                s.checkpoint();
            }
            try(EconomyStore s=open(root.resolve("bench-"+count))){eq(s.accountCount(),count);check(s.receipt("bench:"+(count-1)).ok());}
        }
    }
}
