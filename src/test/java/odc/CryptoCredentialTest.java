package odc;

import java.io.RandomAccessFile;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static odc.EconomyStore.*;
import odc.EconomyStore.Currency;

public final class CryptoCredentialTest {
    private static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("Crypto check "+checks);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("odc-crypto-");
        try{
            byte[] secret=CryptoCredential.generate(),other=CryptoCredential.generate();
            UUID wallet=CryptoCredential.id(secret),second=CryptoCredential.id(other),owner=UUID.randomUUID(),center,legacy;
            check(!wallet.equals(second));check(secret.length==32);check(!Arrays.equals(secret,CryptoCredential.verifier(secret)));
            Path path=root.resolve("world");
            // Write a legacy-format wallet before any credential extension.
            try(EconomyStore store=open(path)){legacy=store.newCryptoWallet().id;check(store.authenticateCrypto(legacy,secret)==null);}
            try(EconomyStore store=open(path)){
                Account a=store.initializeCrypto(secret);check(a.id.equals(wallet)&&a.kc==0&&a.nc==0&&a.owner==null);
                int n=store.accountCount();check(store.initializeCrypto(secret.clone()).id.equals(wallet));check(store.accountCount()==n);
                check(store.initializeCrypto(other).id.equals(second));
                check(store.authenticateCrypto(wallet,secret.clone())!=null);
                check(store.authenticateCrypto(wallet,other)==null);check(store.authenticateCrypto(second,secret)==null);
                check(store.authenticateCrypto(wallet,null)==null);check(store.authenticateCrypto(wallet,new byte[31])==null);
                check(store.authenticateCrypto(legacy,secret)==null);
                center=store.resolveCenter(owner,Collections.singletonList(member("controller",UUID.randomUUID())),true);
                check(store.postSystem(Operation.credit("mine",Kind.CREDIT,Currency.KRIPTOCOIN,10000,center,"test",0,null)).ok());
                UUID nonce=UUID.randomUUID();
                check(store.depositCrypto(center,UUID.randomUUID(),nonce,wallet,secret,1000,1).status==Status.DENIED);
                check(store.depositCrypto(center,owner,nonce,wallet,other,1000,1).status==Status.DENIED);
                check(store.depositCrypto(center,owner,nonce,wallet,secret,1000,1).ok());
                check(store.depositCrypto(center,owner,nonce,wallet,secret.clone(),1000,2).ok());
                check(store.depositCrypto(center,owner,nonce,second,other,1000,2).status==Status.CONFLICT);
                check(store.account(wallet).kc==1000&&store.account(center).kc==9000&&store.account(second).kc==0);
                check(store.cryptoHistory(wallet,secret,0,1).size()==1&&store.cryptoHistory(wallet,other,0,1).isEmpty());
                ExecutorService threads=Executors.newFixedThreadPool(2);
                try{
                    Callable<Receipt> debit=()->store.depositCrypto(center,owner,UUID.randomUUID(),wallet,secret.clone(),6000,3);
                    Future<Receipt> x=threads.submit(debit),y=threads.submit(debit);
                    check(x.get().ok()!=y.get().ok());
                }finally{threads.shutdownNow();}
                check(store.account(wallet).kc==7000&&store.account(center).kc==3000);
            }
            try(EconomyStore store=open(path)){
                check(store.authenticateCrypto(wallet,secret).kc==7000);check(store.authenticateCrypto(second,other).kc==0);
                check(store.authenticateCrypto(legacy,secret)==null);check(store.checkpoint());
            }
            try(EconomyStore store=open(path)){
                check(store.authenticateCrypto(wallet,secret.clone()).kc==7000);check(store.cryptoHistory(wallet,secret,0,128).size()==3);
                check(store.initializeCrypto(secret).kc==7000);check(store.account(legacy)!=null);
            }
            // Withdraw the remaining live server balance; missing key, invalid amount and replay cannot alter it twice.
            UUID full=UUID.randomUUID();
            try(EconomyStore store=open(path)){
                long remaining=store.account(center).kc;check(remaining==3000);
                check(store.depositCrypto(center,owner,UUID.randomUUID(),null,null,remaining,4).status==Status.DENIED);
                check(store.depositCrypto(center,owner,UUID.randomUUID(),wallet,secret,remaining+1,4).status==Status.INSUFFICIENT);
                check(store.depositCrypto(center,owner,UUID.randomUUID(),wallet,secret,0,4).status==Status.INVALID);
                check(store.depositCrypto(center,owner,full,wallet,secret,remaining,5).ok());
                check(store.depositCrypto(center,owner,full,wallet,secret.clone(),remaining,6).ok());
                check(store.account(center).kc==0&&store.account(wallet).kc==10000&&store.account(wallet).nc==0);
            }
            try(EconomyStore store=open(path)){check(store.account(center).kc==0&&store.authenticateCrypto(wallet,secret).kc==10000);}
            // Simulate crash with a torn activation frame and retry the same persisted pending credential.
            Path torn=root.resolve("torn");
            try(EconomyStore store=open(torn)){store.initializeCrypto(secret);}
            try(RandomAccessFile file=new RandomAccessFile(torn.resolve("economy-v1.wal").toFile(),"rw")){file.setLength(file.length()-3);}
            try(EconomyStore store=open(torn)){check(store.authenticateCrypto(wallet,secret)==null);check(store.initializeCrypto(secret).id.equals(wallet));check(store.accountCount()==1);}
            try(EconomyStore store=open(root.resolve("independent"))){check(store.authenticateCrypto(wallet,secret)==null);check(store.accountCount()==0);}
            System.out.println("PASS CryptoCredential: "+checks+" checks");
        }finally{EconomyStoreTest.cleanup(root);}
    }
}
