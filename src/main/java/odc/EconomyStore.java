package odc;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.CRC32;

/**
 * Server-only financial foundation. No client packet or legacy scheduler calls this
 * in 0.7.1.1. All amounts are milli-coins. One store per save, not per dimension.
 */
final class EconomyStore implements Closeable {
    static final int SCALE=1000, HISTORY_LIMIT=512;
    private static final int CRYPTO_EXTENSION=0x4b455931, MARKET_EXTENSION=0x4d4b5431, SCORE_EXTENSION=0x53434f31, REBIND_EXTENSION=0x52424e31;
    private static final int STOCK_EXTENSION=0x53544b31;
    private static final int MAGIC=0x4f444345, SNAPSHOT_MAGIC=0x4f444353, VERSION=1, MAX_FRAME=64*1024*1024;
    enum Currency { NCOIN, KRIPTOCOIN }
    enum Type { DATA_CENTER, BANK_ACCOUNT, CRYPTO_WALLET }
    enum Kind { CREDIT, TASK_PAYMENT, CONTRACT_PAYMENT, SERVICE_PAYMENT, MINING_PAYMENT,
        DEBIT, CONTRACT_FEE, TRANSFER, PENALTY, DEBT_PAYMENT, CORRECTION_CREDIT,
        CORRECTION_DEBIT, IMPORT_CREDIT, IMPORT_DEBT, MARKET_PURCHASE, EXCHANGE_BUY, EXCHANGE_SELL, BANK_DEPOSIT, SHARED_BANK_DEPOSIT,
        MARKET_SALE } // Append only: the ordinal is persisted in the WAL.
    enum Status { OK, INVALID, NOT_FOUND, INSUFFICIENT, OVERFLOW, DENIED, CONFLICT }

    interface Identity { String key(String username, UUID profile); }
    static final Identity USERNAME=(name,profile)->normalize(name);
    static String normalize(String name) {
        if(name==null || !name.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Invalid player name");
        return name.toLowerCase(Locale.ROOT);
    }
    static long amount(String decimal) {
        if(decimal==null || decimal.length()>64 || !decimal.matches("-?[0-9]+(?:\\.[0-9]+)?")) throw new IllegalArgumentException("Invalid amount");
        long value=new BigDecimal(decimal).setScale(3,RoundingMode.UNNECESSARY).movePointRight(3).longValueExact();
        if(value<0) throw new IllegalArgumentException("Negative amount");
        return value;
    }
    static String format(long value) { return BigDecimal.valueOf(value,3).toPlainString(); }
    static String formatNC(long value){
        java.text.NumberFormat formatter=java.text.NumberFormat.getNumberInstance();
        formatter.setMaximumFractionDigits(3);
        return formatter.format(BigDecimal.valueOf(value,3)).replace('\u00a0',' ').replace('\u202f',' ');
    }

    static final class Account {
        final UUID id, owner, profile;
        final Type type;
        final String name;
        final long nc,kc,debt,ncIn,kcIn,ncOut,kcOut;
        Account(UUID id,Type type,UUID owner,String name,UUID profile,long nc,long kc,long debt,
                long ncIn,long kcIn,long ncOut,long kcOut) {
            this.id=Objects.requireNonNull(id);this.type=Objects.requireNonNull(type);
            this.owner=owner;this.name=name;this.profile=profile;
            this.nc=nc;this.kc=kc;this.debt=debt;this.ncIn=ncIn;this.kcIn=kcIn;this.ncOut=ncOut;this.kcOut=kcOut;
            if(nc<0||kc<0||debt<0||ncIn<0||kcIn<0||ncOut<0||kcOut<0
                    ||type==Type.BANK_ACCOUNT&&(kc!=0||debt!=0||kcIn!=0||kcOut!=0||name==null||profile==null||owner!=null)
                    ||type==Type.CRYPTO_WALLET&&(nc!=0||debt!=0||ncIn!=0||ncOut!=0||owner!=null||name!=null||profile!=null)
                    ||type==Type.DATA_CENTER&&(owner==null||name!=null||profile!=null))
                throw new IllegalArgumentException("Invalid account");
            if(name!=null)normalize(name);
        }
        static Account empty(Type type,UUID owner,String name,UUID profile) {
            return new Account(UUID.randomUUID(),type,owner,name,profile,0,0,0,0,0,0,0);
        }
        long balance(Currency c){return c==Currency.NCOIN?nc:kc;}
        // NCoin debt is reserved before a player can withdraw; KC is independent.
        long withdrawable(Currency c){return type==Type.DATA_CENTER&&c==Currency.NCOIN?Math.max(0,nc-debt):balance(c);}
        boolean accepts(Currency c){return type==Type.DATA_CENTER||type==Type.BANK_ACCOUNT&&c==Currency.NCOIN||type==Type.CRYPTO_WALLET&&c==Currency.KRIPTOCOIN;}
        Account profile(String n,UUID p){return new Account(id,type,owner,n,p,nc,kc,debt,ncIn,kcIn,ncOut,kcOut);}
        Account change(Currency c,long delta,long debtDelta,boolean count) {
            long n=nc,k=kc,ni=ncIn,ki=kcIn,no=ncOut,ko=kcOut;
            if(c==Currency.NCOIN){n=Math.addExact(n,delta);if(count){if(delta>0)ni=Math.addExact(ni,delta);else no=Math.addExact(no,-delta);}}
            else {k=Math.addExact(k,delta);if(count){if(delta>0)ki=Math.addExact(ki,delta);else ko=Math.addExact(ko,-delta);}}
            return new Account(id,type,owner,name,profile,n,k,Math.addExact(debt,debtDelta),ni,ki,no,ko);
        }
        /** Apply a bank deposit to outstanding DC debt first; only the excess becomes spendable balance. */
        Account depositAgainstDebt(long amount) {
            if(type!=Type.DATA_CENTER||amount<0)throw new IllegalArgumentException("Invalid debt deposit");
            long paid=Math.min(amount,debt),remainder=Math.subtractExact(amount,paid);
            return new Account(id,type,owner,name,profile,Math.addExact(nc,remainder),kc,
                Math.subtractExact(debt,paid),Math.addExact(ncIn,amount),kcIn,ncOut,kcOut);
        }
    }
    static final class Operation {
        final String key,actor;
        final Kind kind;
        final Currency currency;
        final UUID from,to,task;
        final long amount,time,cryptoAmount,rate,marketPeriod;
        boolean exchange(){return kind==Kind.EXCHANGE_BUY||kind==Kind.EXCHANGE_SELL;}
        long amountFor(UUID id){return exchange()&&(kind==Kind.EXCHANGE_BUY?id.equals(to):id.equals(from))?cryptoAmount:amount;}
        Operation(String key,Kind kind,Currency currency,long amount,UUID from,UUID to,String actor,long time,UUID task){
            this(key,kind,currency,amount,from,to,actor,time,task,0,0,0);
        }
        Operation(String key,Kind kind,Currency currency,long amount,UUID from,UUID to,String actor,long time,UUID task,long cryptoAmount,long rate,long marketPeriod){
            this.cryptoAmount=cryptoAmount;this.rate=rate;this.marketPeriod=marketPeriod;
            this.key=checked(key,512);this.actor=checked(actor,256);this.kind=Objects.requireNonNull(kind);
            this.currency=Objects.requireNonNull(currency);this.amount=amount;this.from=from;this.to=to;this.time=time;this.task=task;
        }
        static Operation credit(String key,Kind kind,Currency c,long amount,UUID to,String actor,long tick,UUID task){
            return new Operation(key,kind,c,amount,null,to,actor,tick,task);
        }
        static Operation debit(String key,Kind kind,Currency c,long amount,UUID from,String actor,long tick,UUID task){
            return new Operation(key,kind,c,amount,from,null,actor,tick,task);
        }
        static String paymentKey(UUID task,long generation,long period,String event){
            if(generation<0||period<0)throw new IllegalArgumentException("Negative payment sequence");
            return "payment:"+Objects.requireNonNull(task)+":"+generation+":"+period+":"+checked(event,100);
        }
    }
    static final class Receipt {
        final UUID id;
        final Status status;
        private final byte[] digest;
        Receipt(UUID id,Status status,byte[] digest){this.id=id;this.status=status;this.digest=digest.clone();}
        boolean ok(){return status==Status.OK;}
    }
    static final class History {
        final Operation operation;
        final Receipt receipt;
        History(Operation o,Receipt r){operation=o;receipt=r;}
    }
    /** Optional durable integration checkpoint, written in the same frame as the payments. */
    static final class TaskMark {
        final UUID task;
        final long revision;
        private final byte[] state;
        TaskMark(UUID task,long revision,byte[] state){
            this.task=Objects.requireNonNull(task);this.revision=revision;this.state=state.clone();
            if(revision<1||state.length>1024*1024)throw new IllegalArgumentException("Invalid task checkpoint");
        }
        byte[] state(){return state.clone();}
    }
    static final class Stock {
        final int units;
        final long at;
        Stock(int units,long at){
            if(units<0||at<0)throw new IllegalArgumentException("Invalid component stock");
            this.units=units;this.at=at;
        }
    }
    private static final class Frame {
        final Map<String,Stock> stock=new LinkedHashMap<>();
        ExchangeMarket.State market;
        Long score; // absolute cumulative confirmed score, in SCORE_SCALE subunits
        final Map<UUID,Account> accounts=new LinkedHashMap<>();
        final Map<UUID,byte[]> crypto=new LinkedHashMap<>();
        final Map<String,UUID> bindings=new LinkedHashMap<>(), rebindings=new LinkedHashMap<>();
        final Map<String,Receipt> receipts=new LinkedHashMap<>();
        final List<History> history=new ArrayList<>();
        final Map<UUID,TaskMark> marks=new LinkedHashMap<>();
        final Map<UUID,ArrayDeque<History>> retained=new LinkedHashMap<>();
    }

    static final long SCORE_SCALE=100000L;
    private long score;
    private ExchangeMarket.State market;
    private final Map<String,Stock> stock=new HashMap<>();
    private final Map<UUID,Account> accounts=new HashMap<>();
    private final Map<UUID,byte[]> crypto=new HashMap<>();
    private final Map<String,UUID> banks=new HashMap<>(),bindings=new HashMap<>();
    private final Map<String,Receipt> receipts=new HashMap<>();
    private final Map<UUID,ArrayDeque<History>> history=new HashMap<>();
    private final Map<UUID,TaskMark> marks=new HashMap<>();
    private final Path path;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private RandomAccessFile file;
    private boolean failed,closed;
    private long sequence;

    static EconomyStore open(Path directory)throws IOException {return new EconomyStore(directory);}
    private EconomyStore(Path directory)throws IOException {
        Files.createDirectories(directory);
        path=directory.resolve("economy-v1.wal");
        Path lockPath=directory.resolve("economy.lock");
        boolean previouslyOpened=Files.exists(lockPath);
        lockChannel=FileChannel.open(lockPath,StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        FileLock acquired;
        try {acquired=lockChannel.tryLock();if(acquired==null)throw new IOException("Economy already open");}
        catch(IOException|RuntimeException ex){lockChannel.close();throw ex;}
        lock=acquired;
        try {
            boolean existed=Files.exists(path);
            if(!existed&&previouslyOpened)throw new IOException("Economy WAL missing; restore from backup instead of starting an empty store");
            file=new RandomAccessFile(path.toFile(),"rw");
            if(!existed){file.writeInt(MAGIC);file.writeInt(VERSION);file.getFD().sync();forceDirectory(path.getParent());}
            replay();
        } catch(IOException|RuntimeException ex){try{if(file!=null)file.close();}finally{try{lock.release();}finally{lockChannel.close();}}throw ex;}
    }
    private void usable(){if(closed||failed)throw new IllegalStateException("Economy store unavailable; reopen and recover");}
    synchronized Account account(UUID id){usable();return accounts.get(id);}
    synchronized Receipt receipt(String operationKey){usable();return receipts.get(operationKey);}
    synchronized TaskMark taskMark(UUID task){usable();return marks.get(task);}
    synchronized List<TaskMark> taskMarks(){usable();return new ArrayList<>(marks.values());}
    synchronized long totalScore(){usable();return score;}
    static long addScore(long a,long b){if(a<0||b<0)throw new IllegalArgumentException("Negative score");return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
    static long scoreForMillis(long rate,long millis){
        if(rate<0||millis<0)throw new IllegalArgumentException("Negative work");
        try{return Math.multiplyExact(rate,millis)/1000;}
        catch(ArithmeticException ex){return java.math.BigInteger.valueOf(rate).multiply(java.math.BigInteger.valueOf(millis)).divide(java.math.BigInteger.valueOf(1000)).min(java.math.BigInteger.valueOf(Long.MAX_VALUE)).longValueExact();}
    }
    synchronized int accountCount(){usable();return accounts.size();}
    synchronized UUID binding(String member){usable();return bindings.get(member);}
    synchronized List<History> history(UUID account,int offset,int count){
        usable();if(offset<0||count<0||count>128)throw new IllegalArgumentException("Invalid page");
        ArrayDeque<History> list=history.get(account);if(list==null)return Collections.emptyList();
        List<History> result=new ArrayList<>();Iterator<History> it=list.descendingIterator();
        while(offset>0&&it.hasNext()){it.next();offset--;}
        while(result.size()<count&&it.hasNext())result.add(it.next());
        return Collections.unmodifiableList(result);
    }
    synchronized Account bank(String name,UUID profile)throws IOException{
        usable();Objects.requireNonNull(profile);String key=USERNAME.key(name,profile);
        UUID id=banks.get(key);Account a=id==null?Account.empty(Type.BANK_ACCOUNT,null,name,profile):accounts.get(id);
        if(id!=null&&name.equals(a.name)&&profile.equals(a.profile))return a;
        if(id!=null)a=a.profile(name,profile);
        Frame f=new Frame();f.accounts.put(a.id,a);commit(f);return a;
    }
    /** No player-facing creation or spending capability is exposed yet. */
    synchronized Account newCryptoWallet()throws IOException{
        usable();Account a=Account.empty(Type.CRYPTO_WALLET,null,null,null);Frame f=new Frame();f.accounts.put(a.id,a);commit(f);return a;
    }
    /** Create only the wallet derived from a server-generated pending credential.
     * Account and verifier share one fsynced frame. Reusing the pending credential is idempotent.
     * Never invoke from a packet with caller-provided bytes.
     */
    synchronized Account initializeCrypto(byte[] secret)throws IOException{
        usable();UUID id=CryptoCredential.id(secret);byte[] verifier=CryptoCredential.verifier(secret);
        Account old=accounts.get(id);
        if(old!=null)return authenticateCrypto(id,secret);
        if(crypto.containsKey(id))throw new IllegalStateException("Orphan crypto verifier");
        Account a=new Account(id,Type.CRYPTO_WALLET,null,null,null,0,0,0,0,0,0,0);
        Frame f=new Frame();f.accounts.put(id,a);f.crypto.put(id,verifier);commit(f);return a;
    }
    synchronized Account authenticateCrypto(UUID id,byte[] secret){
        usable();
        if(id==null||!CryptoCredential.valid(secret)||!id.equals(CryptoCredential.id(secret)))return null;
        byte[] expected=crypto.get(id);Account a=accounts.get(id);
        return expected!=null&&a!=null&&a.type==Type.CRYPTO_WALLET&&MessageDigest.isEqual(expected,CryptoCredential.verifier(secret))?a:null;
    }
    synchronized List<History> cryptoHistory(UUID id,byte[] secret,int offset,int count){
        return authenticateCrypto(id,secret)==null?Collections.emptyList():history(id,offset,count);
    }
    /** Trusted adapter only: UI must separately validate live device, owner and current slot/nonce. */
    synchronized Receipt depositCrypto(UUID center,UUID owner,UUID nonce,UUID wallet,byte[] secret,long amount,long tick)throws IOException{return depositCrypto(center,owner,nonce,wallet,secret,amount,tick,false);}
    synchronized Receipt depositCryptoShared(UUID center,UUID actor,UUID nonce,UUID wallet,byte[] secret,long amount,long tick)throws IOException{return depositCrypto(center,actor,nonce,wallet,secret,amount,tick,true);}
    private Receipt depositCrypto(UUID center,UUID owner,UUID nonce,UUID wallet,byte[] secret,long amount,long tick,boolean shared)throws IOException{
        usable();Objects.requireNonNull(nonce);
        Account dc=accounts.get(center),target=authenticateCrypto(wallet,secret);
        if(dc==null||dc.type!=Type.DATA_CENTER||!shared&&!dc.owner.equals(owner)||target==null)
            return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        Operation op=new Operation("crypto-deposit:"+center+":"+nonce,Kind.TRANSFER,Currency.KRIPTOCOIN,amount,center,target.id,owner.toString(),tick,null);
        return batch(Collections.singletonList(op),Collections.emptyList(),false).get(0);
    }
    synchronized ExchangeMarket.State market(){usable();return market;}
    synchronized ExchangeMarket.State advanceMarket(ExchangeMarket.Config config,long now)throws IOException{
        usable();ExchangeMarket.State next=market==null?ExchangeMarket.initial(config,now,CryptoCredential.generate()):ExchangeMarket.advance(market,config,now);
        if(next!=market){Frame f=new Frame();f.market=next;commit(f);}
        return market;
    }
    /** Trusted server adapter: caller must consume a current laptop/USB-bound quote. */
    synchronized Receipt exchange(UUID bankId,UUID player,UUID wallet,byte[] secret,UUID nonce,boolean buy,long kc,long rate,long period,long tick)throws IOException{
        usable();Objects.requireNonNull(nonce);Account bank=accounts.get(bankId),key=authenticateCrypto(wallet,secret);
        if(bank==null||bank.type!=Type.BANK_ACCOUNT||!Objects.equals(bank.profile,player)||key==null)
            return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        long nc;
        Receipt old=receipts.get("exchange:"+nonce);
        try{
            long gross=ExchangeMarket.cost(kc,rate);
            // Validate old requests against the amount recorded under the original commission.
            if(old!=null){
                for(int fee=0;fee<=50;fee++){
                    long historical;
                    try{historical=ExchangeMarket.net(buy,gross,fee);}catch(ArithmeticException ignored){continue;}
                    Operation prior=new Operation("exchange:"+nonce,buy?Kind.EXCHANGE_BUY:Kind.EXCHANGE_SELL,Currency.NCOIN,historical,
                        buy?bank.id:key.id,buy?key.id:bank.id,player.toString(),tick,null,kc,rate,period);
                    if(Arrays.equals(fingerprint(prior),old.digest))return old;
                }
                return new Receipt(old.id,Status.CONFLICT,old.digest);
            }
            nc=ExchangeMarket.net(buy,gross,BalanceEconomy.current().exchange.feePercent);
        }
        catch(IllegalArgumentException ex){return new Receipt(UUID.randomUUID(),Status.INVALID,new byte[32]);}
        catch(ArithmeticException ex){return new Receipt(UUID.randomUUID(),Status.OVERFLOW,new byte[32]);}
        Operation op=new Operation("exchange:"+nonce,buy?Kind.EXCHANGE_BUY:Kind.EXCHANGE_SELL,Currency.NCOIN,nc,
            buy?bank.id:key.id,buy?key.id:bank.id,player.toString(),tick,null,kc,rate,period);
        // Preserve idempotent receipts for pre-upgrade fractional trades, but reject new sub-minimum trades.
        if(kc<ExchangeMarket.MIN_TRADE_KC)return new Receipt(UUID.randomUUID(),Status.INVALID,new byte[32]);
        if(market==null||market.rate!=rate||market.period!=period)return new Receipt(UUID.randomUUID(),Status.CONFLICT,new byte[32]);
        return batch(Collections.singletonList(op),Collections.emptyList(),false).get(0);
    }
    synchronized List<History> exchangeHistory(UUID bank,UUID wallet,int offset,int count){
        usable();if(offset<0||count<0||count>128)throw new IllegalArgumentException("Invalid exchange page");
        List<History> result=new ArrayList<>();ArrayDeque<History> q=history.get(bank);
        if(q==null)return result;
        Iterator<History> it=q.descendingIterator();
        while(it.hasNext()&&result.size()<count){History h=it.next();Operation o=h.operation;
            if(!o.exchange()||!wallet.equals(o.kind==Kind.EXCHANGE_BUY?o.to:o.from))continue;
            if(offset>0){offset--;continue;}result.add(h);
        }return Collections.unmodifiableList(result);
    }
    static String member(String kind,UUID id){
        if(!Arrays.asList("rack","controller","server","task","network").contains(kind))throw new IllegalArgumentException("Invalid member kind");
        return kind+":"+Objects.requireNonNull(id);
    }
    private static void memberCheck(String value){
        checked(value,128);int at=value.indexOf(':');if(at<0||!value.equals(member(value.substring(0,at),UUID.fromString(value.substring(at+1)))))throw new IllegalArgumentException("Invalid member");
    }
    /**
     * Legacy caller must provide a complete, verified, single-owner LAN observation.
     * Live gameplay calls resolveSharedCenter after verified topology instead.
     * Split fragments retain the same account; a merge of distinct accounts fails closed.
     * Bindings survive removal of physical members. Unknown/unverified domains do not allocate.
     */
    synchronized UUID resolveCenter(UUID owner,Collection<String> members,boolean verified)throws IOException{
        return resolveCenter(owner,members,verified,false);
    }
    synchronized UUID resolveSharedCenter(Collection<String> members,boolean verified)throws IOException{
        return resolveCenter(EventJournal.SHARED_SCOPE,members,verified,true);
    }
    private UUID resolveCenter(UUID owner,Collection<String> members,boolean verified,boolean shared)throws IOException{
        usable();Objects.requireNonNull(owner);
        if(!verified||members.isEmpty())return null;
        Set<String> unique=new LinkedHashSet<>(members);UUID chosen=null;
        for(String m:unique){memberCheck(m);UUID id=bindings.get(m);if(id==null)continue;
            Account a=accounts.get(id);if(a==null||a.type!=Type.DATA_CENTER||!shared&&!owner.equals(a.owner)||chosen!=null&&!chosen.equals(id))return null;chosen=id;}
        Frame f=new Frame();
        if(chosen==null){Account a=Account.empty(Type.DATA_CENTER,owner,null,null);chosen=a.id;f.accounts.put(chosen,a);}
        for(String m:unique)if(!bindings.containsKey(m))f.bindings.put(m,chosen);
        if(!f.accounts.isEmpty()||!f.bindings.isEmpty())commit(f);
        return chosen;
    }
    /**
     * Recover only a demonstrably empty provisional center created for an isolated controller.
     * Every source member must be present in this verified domain and be controller/network-only;
     * source accounts with infrastructure, tasks, balance, debt or history are never merged.
     */
    /** Consolidate only completely observed, unused legacy accounts. No money or tasks are moved. */
    synchronized UUID reconcileEmptySharedCenters(Collection<String> members)throws IOException{
        usable();Set<String> current=new HashSet<>(members);Set<UUID> candidates=new TreeSet<>();
        for(String m:current){UUID id=bindings.get(m);if(id!=null)candidates.add(id);}
        if(candidates.size()<2)return null;
        Set<UUID> protectedCenters=new TreeSet<>();
        for(UUID id:candidates){Account a=accounts.get(id);if(a==null||a.type!=Type.DATA_CENTER)return null;
            if(!emptyCenter(a))protectedCenters.add(id);
        }
        for(Map.Entry<String,UUID> entry:bindings.entrySet())if(candidates.contains(entry.getValue())&&(!current.contains(entry.getKey())||entry.getKey().startsWith("task:")))protectedCenters.add(entry.getValue());
        if(protectedCenters.size()>1)return null;
        UUID target=protectedCenters.isEmpty()?candidates.iterator().next():protectedCenters.iterator().next();
        Frame frame=new Frame();for(Map.Entry<String,UUID> entry:bindings.entrySet())if(candidates.contains(entry.getValue())&&!target.equals(entry.getValue())){
            if(!current.contains(entry.getKey())||entry.getKey().startsWith("task:"))return null;
            frame.rebindings.put(entry.getKey(),target);
        }
        try{validateRebindings(frame.rebindings);}catch(IllegalArgumentException|IllegalStateException ex){return null;}
        if(frame.rebindings.isEmpty())return null;commit(frame);return resolveSharedCenter(members,true);
    }
    synchronized boolean rebindEmptyControllerCenters(Collection<UUID> sources,UUID target,UUID owner,
                                                        Collection<String> currentMembers)throws IOException{
        usable();
        if(sources==null||sources.isEmpty()||target==null||owner==null||currentMembers==null||currentMembers.isEmpty())return false;
        Account destination=accounts.get(target);
        if(destination==null||destination.type!=Type.DATA_CENTER||!owner.equals(destination.owner))return false;
        Set<String> current=new HashSet<>();
        for(String member:currentMembers){memberCheck(member);current.add(member);}
        boolean currentInfrastructure=false;
        for(String member:current)if((member.startsWith("rack:")||member.startsWith("server:"))&&target.equals(bindings.get(member)))currentInfrastructure=true;
        if(!currentInfrastructure)return false;
        Frame frame=new Frame();
        for(UUID source:new HashSet<>(sources)){
            if(source==null||source.equals(target))return false;
            boolean found=false;
            for(Map.Entry<String,UUID> binding:bindings.entrySet())if(source.equals(binding.getValue())){
                if(!current.contains(binding.getKey())||!binding.getKey().startsWith("controller:")&&!binding.getKey().startsWith("network:"))return false;
                Account oldAccount=accounts.get(source);if(oldAccount==null||!owner.equals(oldAccount.owner))return false;
                frame.rebindings.put(binding.getKey(),target);found=true;
            }
            if(!found)return false;
        }
        try{validateRebindings(frame.rebindings);}catch(IllegalArgumentException|IllegalStateException ex){return false;}
        if(frame.rebindings.isEmpty())return false;
        commit(frame);
        return true;
    }

    synchronized boolean bindTask(UUID center,UUID owner,UUID task)throws IOException{return bindTask(center,owner,task,false);}
    synchronized boolean bindSharedTask(UUID center,UUID task)throws IOException{return bindTask(center,EventJournal.SHARED_SCOPE,task,true);}
    private boolean bindTask(UUID center,UUID owner,UUID task,boolean shared)throws IOException{
        usable();Account a=accounts.get(center);if(a==null||a.type!=Type.DATA_CENTER||!shared&&!a.owner.equals(owner))return false;
        String m=member("task",task);UUID previous=bindings.get(m);
        if(previous!=null)return previous.equals(center);
        Frame f=new Frame();f.bindings.put(m,center);commit(f);return true;
    }

    synchronized Stock stock(String id){usable();return stock.get(id);}

    /** The server thread computes the changed rows from the same world store.
     * A rejected or repeated payment must never write stock. */
    synchronized Receipt postMarket(Operation op,Map<String,Stock> changes)throws IOException{
        usable();
        if((op.kind!=Kind.MARKET_PURCHASE&&op.kind!=Kind.MARKET_SALE)||changes.isEmpty())
            throw new IllegalArgumentException("Invalid market operation");
        return batch(Collections.singletonList(op),Collections.emptyList(),false,0,changes).get(0);
    }

    /**
     * Trusted server-only API, never deserialize client requests into this method.
     * All effects and receipt keys in one batch are durably recorded in one frame.
     */
    synchronized Receipt postSystem(Operation op)throws IOException{
        usable();if(op.kind==Kind.IMPORT_CREDIT||op.kind==Kind.IMPORT_DEBT||op.exchange())throw new IllegalArgumentException("Use dedicated operation API");
        return batch(Collections.singletonList(op),Collections.emptyList(),false).get(0);
    }
    synchronized List<Receipt> postSystemBatch(List<Operation> ops,TaskMark mark,long expectedRevision)throws IOException{
        usable();for(Operation op:ops)if(op.kind==Kind.IMPORT_CREDIT||op.kind==Kind.IMPORT_DEBT||op.exchange())throw new IllegalArgumentException("Use dedicated operation API");
        if(mark!=null){
            TaskMark old=marks.get(mark.task);long rev=old==null?0:old.revision;
            if(expectedRevision!=rev||mark.revision!=Math.addExact(rev,1))throw new IllegalStateException("Task checkpoint conflict");
            for(Operation op:ops)if(!mark.task.equals(op.task))throw new IllegalArgumentException("Mismatched task");
        }
        return batch(ops,mark==null?Collections.emptyList():Collections.singletonList(mark),true);
    }
    /** Future GUI adapter must additionally validate session, live terminal, owner, and issued request nonce. */
    synchronized Receipt withdraw(UUID center,String username,UUID player,UUID nonce,long value,long tick)throws IOException{return withdraw(center,username,player,nonce,value,tick,false);}
    synchronized Receipt withdrawShared(UUID center,String username,UUID player,UUID nonce,long value,long tick)throws IOException{return withdraw(center,username,player,nonce,value,tick,true);}
    private Receipt withdraw(UUID center,String username,UUID player,UUID nonce,long value,long tick,boolean shared)throws IOException{
        usable();Objects.requireNonNull(nonce);Objects.requireNonNull(player);
        Account dc=accounts.get(center);
        if(dc==null||dc.type!=Type.DATA_CENTER||!shared&&!player.equals(dc.owner))
            return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        Account bank=bank(username,player);
        if(!player.equals(bank.profile))return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        Operation op=new Operation("withdraw:"+bank.id+":"+nonce,Kind.TRANSFER,Currency.NCOIN,value,center,bank.id,USERNAME.key(username,player),tick,null);
        return batch(Collections.singletonList(op),Collections.emptyList(),false).get(0);
    }
    /** Owner-authorized transfer from the player's bank account to the DC account.
     * Outstanding penalties are repaid before any remainder becomes spendable DC balance. */
    synchronized Receipt depositFromBank(UUID center,String username,UUID player,UUID nonce,long value,long tick)throws IOException{return depositFromBank(center,username,player,nonce,value,tick,false);}
    synchronized Receipt depositFromBankShared(UUID center,String username,UUID player,UUID nonce,long value,long tick)throws IOException{return depositFromBank(center,username,player,nonce,value,tick,true);}
    private Receipt depositFromBank(UUID center,String username,UUID player,UUID nonce,long value,long tick,boolean shared)throws IOException{
        usable();Objects.requireNonNull(nonce);Objects.requireNonNull(player);
        Account dc=accounts.get(center);
        if(dc==null||dc.type!=Type.DATA_CENTER||!shared&&!player.equals(dc.owner))
            return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        Account bank=bank(username,player);
        if(!player.equals(bank.profile))return new Receipt(UUID.randomUUID(),Status.DENIED,new byte[32]);
        Operation op=new Operation("bank-deposit:"+center+":"+bank.id+":"+nonce,shared?Kind.SHARED_BANK_DEPOSIT:Kind.BANK_DEPOSIT,
            Currency.NCOIN,value,bank.id,center,USERNAME.key(username,player),tick,null);
        return batch(Collections.singletonList(op),Collections.emptyList(),false).get(0);
    }
    /** Explicit cutover-only API: no import runs while legacy sources remain live. */
    synchronized List<Receipt> importLegacy(List<Operation> ops)throws IOException{
        usable();for(Operation op:ops)if(!op.key.startsWith("legacy:v1:")||(op.kind!=Kind.IMPORT_CREDIT&&op.kind!=Kind.IMPORT_DEBT))throw new IllegalArgumentException("Invalid migration operation");
        return batch(ops,Collections.emptyList(),true);
    }
    /** Commit multiple independently versioned task checkpoints in one durable frame. */
    synchronized List<Receipt> postTaskBatch(List<Operation> ops,Collection<TaskMark> checkpoints)throws IOException{return postTaskBatch(ops,checkpoints,0);}
    synchronized List<Receipt> postTaskBatch(List<Operation> ops,Collection<TaskMark> checkpoints,long scoreDelta)throws IOException{
        usable();if(scoreDelta<0||scoreDelta>0&&checkpoints.isEmpty())throw new IllegalArgumentException("Score requires a task checkpoint");Map<UUID,TaskMark> unique=new LinkedHashMap<>();
        for(TaskMark mark:checkpoints){
            TaskMark old=marks.get(mark.task);long revision=old==null?0:old.revision;
            if(mark.revision!=Math.addExact(revision,1)||unique.put(mark.task,mark)!=null)throw new IllegalStateException("Task checkpoint conflict");
        }
        for(Operation op:ops){
            if(op.task==null||!unique.containsKey(op.task)||op.kind==Kind.IMPORT_CREDIT||op.kind==Kind.IMPORT_DEBT||op.exchange())
                throw new IllegalArgumentException("Operation must belong to a checkpointed task");
            UUID center=bindings.get(member("task",op.task));
            if(center==null||!center.equals(op.from==null?op.to:op.from)||op.from!=null&&op.to!=null)
                throw new IllegalArgumentException("Task operation must use its bound center");
        }
        return batch(ops,unique.values(),true,scoreDelta);
    }
    private List<Receipt> batch(List<Operation> ops,Collection<TaskMark> checkpoints,boolean allOrNothing)throws IOException{return batch(ops,checkpoints,allOrNothing,0);}
    private List<Receipt> batch(List<Operation> ops,Collection<TaskMark> checkpoints,boolean allOrNothing,long scoreDelta)throws IOException{
        return batch(ops,checkpoints,allOrNothing,scoreDelta,Collections.emptyMap());
    }
    private List<Receipt> batch(List<Operation> ops,Collection<TaskMark> checkpoints,boolean allOrNothing,long scoreDelta,Map<String,Stock> changes)throws IOException{
        if(ops.size()>100000)throw new IllegalArgumentException("Batch too large");
        Frame f=new Frame();List<Receipt> results=new ArrayList<>();
        for(Operation op:ops){
            byte[] hash=fingerprint(op);
            Receipt old=f.receipts.get(op.key);if(old==null)old=receipts.get(op.key);
            if(old!=null){
                Receipt r=Arrays.equals(hash,old.digest)?old:new Receipt(old.id,Status.CONFLICT,hash);
                if(allOrNothing&&!r.ok())return Collections.singletonList(r);
                results.add(r);continue;
            }
            Status status=calculate(f,op);
            Receipt r=new Receipt(UUID.randomUUID(),status,hash);
            if(allOrNothing&&status!=Status.OK)return Collections.singletonList(r);
            f.receipts.put(op.key,r);f.history.add(new History(op,r));results.add(r);
        }
        for(TaskMark mark:checkpoints)f.marks.put(mark.task,mark);
        if(!changes.isEmpty()&&!f.receipts.isEmpty()&&results.get(0).ok())f.stock.putAll(changes);
        if(scoreDelta>0)f.score=addScore(score,scoreDelta);
        if(!f.receipts.isEmpty()||!f.marks.isEmpty()||f.score!=null)commit(f);
        return Collections.unmodifiableList(results);
    }
    private Account lookup(Frame f,UUID id){Account a=f.accounts.get(id);return a==null?accounts.get(id):a;}
    private Status calculate(Frame f,Operation o){
        if(o.amount<=0||o.time<0)return Status.INVALID;
        Account a=lookup(f,o.from),b=lookup(f,o.to);
        if(o.from!=null&&a==null||o.to!=null&&b==null)return Status.NOT_FOUND;
        if(o.exchange()){
            boolean buy=o.kind==Kind.EXCHANGE_BUY;
            if(a==null||b==null||a.type!=(buy?Type.BANK_ACCOUNT:Type.CRYPTO_WALLET)||b.type!=(buy?Type.CRYPTO_WALLET:Type.BANK_ACCOUNT)||o.currency!=Currency.NCOIN)return Status.INVALID;
            if(market==null||o.rate!=market.rate||o.marketPeriod!=market.period)return Status.CONFLICT;
            try{
                long gross=ExchangeMarket.tradeCost(o.cryptoAmount,o.rate);
                if(o.amount!=ExchangeMarket.net(buy,gross,BalanceEconomy.current().exchange.feePercent))return Status.INVALID;
                Currency debit=buy?Currency.NCOIN:Currency.KRIPTOCOIN,credit=buy?Currency.KRIPTOCOIN:Currency.NCOIN;
                long spend=buy?o.amount:o.cryptoAmount,receive=buy?o.cryptoAmount:o.amount;
                if(a.balance(debit)<spend)return Status.INSUFFICIENT;
                Account nextA=a.change(debit,-spend,0,true),nextB=b.change(credit,receive,0,true);
                f.accounts.put(nextA.id,nextA);f.accounts.put(nextB.id,nextB);return Status.OK;
            }catch(ArithmeticException ex){return Status.OVERFLOW;}
            catch(IllegalArgumentException ex){return Status.INVALID;}
        }
        if(a!=null&&!a.accepts(o.currency)||b!=null&&!b.accepts(o.currency))return Status.INVALID;
        long v=o.amount;
        Account nextA=null,nextB=null;
        try{
            switch(o.kind){
                case MARKET_SALE:
                    if(b==null||b.type!=Type.BANK_ACCOUNT||o.currency!=Currency.NCOIN)return Status.DENIED;
                    // fall through to checked credit arithmetic
                case CREDIT:case TASK_PAYMENT:case CONTRACT_PAYMENT:case SERVICE_PAYMENT:case MINING_PAYMENT:
                case CORRECTION_CREDIT:case IMPORT_CREDIT:
                    if(a!=null||b==null)return Status.INVALID;
                    if((o.kind==Kind.TASK_PAYMENT||o.kind==Kind.CONTRACT_PAYMENT||o.kind==Kind.SERVICE_PAYMENT||o.kind==Kind.MINING_PAYMENT)
                            &&(b.type!=Type.DATA_CENTER||o.task==null||!b.id.equals(bindings.get(member("task",o.task)))))return Status.DENIED;
                    nextB=b.change(o.currency,v,0,o.kind!=Kind.IMPORT_CREDIT);break;
                case IMPORT_DEBT:
                    if(a!=null||b==null||b.type!=Type.DATA_CENTER||o.currency!=Currency.NCOIN)return Status.INVALID;
                    nextB=b.change(o.currency,0,v,false);break;
                case MARKET_PURCHASE:
                    if(a==null||a.type!=Type.BANK_ACCOUNT||o.currency!=Currency.NCOIN)return Status.DENIED;
                    // fall through: same checked debit arithmetic
                case DEBIT:case CONTRACT_FEE:case CORRECTION_DEBIT:
                    if(a==null||b!=null)return Status.INVALID;
                    if(a.balance(o.currency)<v)return Status.INSUFFICIENT;
                    nextA=a.change(o.currency,-v,0,true);break;
                case TRANSFER:
                    if(a==null||b==null||a.id.equals(b.id))return Status.INVALID;
                    if(a.balance(o.currency)<v)return Status.INSUFFICIENT;
                    if(a.type==Type.DATA_CENTER&&b.type==Type.BANK_ACCOUNT&&v>a.withdrawable(o.currency))return Status.INSUFFICIENT;
                    nextA=a.change(o.currency,-v,0,true);nextB=b.change(o.currency,v,0,true);break;
                case SHARED_BANK_DEPOSIT:case BANK_DEPOSIT:
                    if(a==null||b==null||a.type!=Type.BANK_ACCOUNT||b.type!=Type.DATA_CENTER
                            ||o.currency!=Currency.NCOIN||o.kind==Kind.BANK_DEPOSIT&&!Objects.equals(a.profile,b.owner))return Status.DENIED;
                    if(a.nc<v)return Status.INSUFFICIENT;
                    nextA=a.change(Currency.NCOIN,-v,0,true);nextB=b.depositAgainstDebt(v);break;
                case PENALTY:
                    if(a==null||b!=null||a.type!=Type.DATA_CENTER||o.currency!=Currency.NCOIN)return Status.INVALID;
                    long paid=Math.min(v,a.nc);nextA=a.change(o.currency,-paid,v-paid,true);break;
                case DEBT_PAYMENT:
                    if(a==null||b!=null||a.type!=Type.DATA_CENTER||o.currency!=Currency.NCOIN)return Status.INVALID;
                    if(a.nc<v||a.debt<v)return Status.INSUFFICIENT;
                    nextA=a.change(o.currency,-v,-v,true);break;
                default:return Status.INVALID;
            }
        }catch(ArithmeticException ex){return Status.OVERFLOW;}
        if(nextA!=null)f.accounts.put(nextA.id,nextA);
        if(nextB!=null)f.accounts.put(nextB.id,nextB);
        return Status.OK;
    }
    private static String checked(String s,int max){if(s==null||s.isEmpty()||s.length()>max)throw new IllegalArgumentException("Invalid identifier");return s;}
    private static byte[] fingerprint(Operation o)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
        // Wall/simulation time is display metadata, not part of retry identity.
        writeOperation(out,o,false);out.flush();
        try{return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }

    private void commit(Frame f)throws IOException{
        usable();long next=Math.addExact(sequence,1);byte[] data=encode(f,next,false);
        try{file.seek(file.length());writeFrame(file,data);file.getFD().sync();}
        catch(IOException ex){failed=true;throw ex;}
        try{apply(f,false);sequence=next;}catch(RuntimeException ex){failed=true;throw ex;}
    }
    private boolean emptyCenter(Account account){
        if(account==null||account.nc!=0||account.kc!=0||account.debt!=0||account.ncIn!=0||account.kcIn!=0||account.ncOut!=0||account.kcOut!=0)return false;
        ArrayDeque<History> entries=history.get(account.id);
        return entries==null||entries.isEmpty();
    }
    private void validateRebindings(Map<String,UUID> rebindings){
        if(rebindings.isEmpty())return;
        Map<UUID,UUID> targets=new HashMap<>();
        Map<UUID,Set<String>> moved=new HashMap<>();
        for(Map.Entry<String,UUID> entry:rebindings.entrySet()){
            String member=entry.getKey();memberCheck(member);
            UUID source=bindings.get(member),target=entry.getValue();
            if(source==null||source.equals(target)||!member.startsWith("controller:")&&!member.startsWith("network:")&&!member.startsWith("rack:")&&!member.startsWith("server:"))
                throw new IllegalStateException("Invalid provisional-center rebind member");
            Account from=accounts.get(source),to=accounts.get(target);
            if(from==null||to==null||from.type!=Type.DATA_CENTER||to.type!=Type.DATA_CENTER||
                    !emptyCenter(from))
                throw new IllegalStateException("Provisional center is not empty or owner-compatible");
            UUID previous=targets.put(source,target);
            if(previous!=null&&!previous.equals(target))throw new IllegalStateException("Provisional center has multiple destinations");
            moved.computeIfAbsent(source,k->new HashSet<>()).add(member);
        }
        for(Map.Entry<UUID,Set<String>> group:moved.entrySet()){
            UUID source=group.getKey(),target=targets.get(source);
            for(Map.Entry<String,UUID> binding:bindings.entrySet())
                if(source.equals(binding.getValue())&&!group.getValue().contains(binding.getKey()))
                    throw new IllegalStateException("Provisional center has members outside the verified domain");
            boolean targetInfrastructure=false;
            for(Map.Entry<String,UUID> binding:bindings.entrySet())
                if(target.equals(binding.getValue())&&(binding.getKey().startsWith("rack:")||binding.getKey().startsWith("server:")))
                    targetInfrastructure=true;
            if(!targetInfrastructure)for(Map.Entry<String,UUID> entry:rebindings.entrySet())if(target.equals(entry.getValue())&&(entry.getKey().startsWith("rack:")||entry.getKey().startsWith("server:")))targetInfrastructure=true;
            if(!targetInfrastructure)throw new IllegalStateException("Rebind target has no persistent infrastructure");
        }
    }
    private void apply(Frame f,boolean snapshot){
        if(snapshot){accounts.clear();banks.clear();bindings.clear();receipts.clear();history.clear();marks.clear();crypto.clear();stock.clear();market=null;score=0;}
        stock.putAll(f.stock);
        if(f.score!=null){if(f.score<score)throw new IllegalStateException("Score rolled back");score=f.score;}
        if(f.market!=null){if(market!=null&&(f.market.period<market.period||f.market.cursor<market.cursor))throw new IllegalStateException("Market state rolled back");market=f.market;}
        for(Account a:f.accounts.values()){
            Account old=accounts.get(a.id);
            if(old!=null&&(old.type!=a.type||!Objects.equals(old.owner,a.owner)
                    ||a.type==Type.BANK_ACCOUNT&&!normalize(old.name).equals(normalize(a.name))))throw new IllegalStateException("Account identity changed");
            if(a.type==Type.BANK_ACCOUNT){UUID prev=banks.put(normalize(a.name),a.id);if(prev!=null&&!prev.equals(a.id))throw new IllegalStateException("Duplicate bank identity");}
            accounts.put(a.id,a);
        }
        for(Map.Entry<UUID,byte[]> e:f.crypto.entrySet()){
            Account a=accounts.get(e.getKey());
            if(a==null||a.type!=Type.CRYPTO_WALLET||e.getValue().length!=32||crypto.containsKey(e.getKey()))throw new IllegalStateException("Invalid or repeated crypto verifier");
            crypto.put(e.getKey(),e.getValue().clone());
        }
        for(Map.Entry<String,UUID> e:f.bindings.entrySet()){
            memberCheck(e.getKey());Account a=accounts.get(e.getValue());
            if(a==null||a.type!=Type.DATA_CENTER)throw new IllegalStateException("Invalid binding");
            UUID previous=bindings.put(e.getKey(),e.getValue());if(previous!=null&&!previous.equals(e.getValue()))throw new IllegalStateException("Binding changed");
        }
        if(!f.rebindings.isEmpty()&&(snapshot||!f.accounts.isEmpty()||!f.bindings.isEmpty()||!f.receipts.isEmpty()||
                !f.history.isEmpty()||!f.marks.isEmpty()||!f.crypto.isEmpty()||!f.stock.isEmpty()||f.market!=null||f.score!=null))
            throw new IllegalStateException("Provisional-center rebind must be an isolated frame");
        validateRebindings(f.rebindings);
        for(Map.Entry<String,UUID> e:f.rebindings.entrySet()){
            UUID previous=bindings.put(e.getKey(),e.getValue());
            if(previous==null||previous.equals(e.getValue()))throw new IllegalStateException("Invalid center rebind");
        }
        for(Map.Entry<String,Receipt> e:f.receipts.entrySet())if(receipts.put(e.getKey(),e.getValue())!=null)throw new IllegalStateException("Duplicate receipt");
        for(History h:f.history){
            Receipt r=receipts.get(h.operation.key);if(r==null||!r.id.equals(h.receipt.id))throw new IllegalStateException("Missing history receipt");
            addHistory(h.operation.from,h);if(!Objects.equals(h.operation.from,h.operation.to))addHistory(h.operation.to,h);
        }
        if(!snapshot&&!f.retained.isEmpty())throw new IllegalStateException("Unexpected retained history");
        for(Map.Entry<UUID,ArrayDeque<History>> e:f.retained.entrySet()){
            if(!accounts.containsKey(e.getKey()))throw new IllegalStateException("Unknown history account");
            for(History h:e.getValue()){
                Receipt r=receipts.get(h.operation.key);
                if(r==null||!r.id.equals(h.receipt.id)||!e.getKey().equals(h.operation.from)&&!e.getKey().equals(h.operation.to))throw new IllegalStateException("Invalid retained history");
            }
            history.put(e.getKey(),e.getValue());
        }
        for(TaskMark m:f.marks.values()){TaskMark old=marks.put(m.task,m);if(old!=null&&m.revision!=Math.addExact(old.revision,1))throw new IllegalStateException("Invalid checkpoint revision");}
    }
    private void addHistory(UUID id,History h){
        if(id==null||!accounts.containsKey(id))return;
        ArrayDeque<History> q=history.computeIfAbsent(id,k->new ArrayDeque<>());
        q.addLast(h);while(q.size()>HISTORY_LIMIT)q.removeFirst();
    }
    private void replay()throws IOException{
        file.seek(0);if(file.length()<8)throw new IOException("Incomplete economy header");
        int magic=file.readInt();
        if((magic!=MAGIC&&magic!=SNAPSHOT_MAGIC)||file.readInt()!=VERSION)throw new IOException("Invalid economy header");
        boolean expectSnapshot=magic==SNAPSHOT_MAGIC;
        if(expectSnapshot&&file.length()==8)throw new IOException("Missing economy checkpoint");
        while(file.getFilePointer()<file.length()){
            long start=file.getFilePointer(),remaining=file.length()-start;
            if(remaining<4){if(expectSnapshot)throw new IOException("Incomplete economy checkpoint");truncateTail(start);break;}
            int len=file.readInt();if(len<=0||len>MAX_FRAME)throw new IOException("Invalid economy record length at "+start);
            if(file.length()-file.getFilePointer()<(long)len+4){if(expectSnapshot)throw new IOException("Incomplete economy checkpoint");truncateTail(start);break;}
            byte[] bytes=new byte[len];file.readFully(bytes);int checksum=file.readInt();
            if(crc(bytes)!=checksum)throw new IOException("Economy checksum mismatch at "+start);
            try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
                long seq=in.readLong();boolean snap=in.readBoolean();
                if(snap!=expectSnapshot||(snap?(start!=8||seq<0):seq!=Math.addExact(sequence,1)))throw new IOException("Invalid economy sequence");
                Frame f=decode(in);if(in.read()!=-1)throw new IOException("Trailing economy data");
                apply(f,snap);sequence=seq;expectSnapshot=false;
            }catch(RuntimeException ex){throw new IOException("Invalid economy record at "+start,ex);}
        }
    }
    private void truncateTail(long start)throws IOException{file.setLength(start);file.getFD().sync();}
    private static void forceDirectory(Path folder){
        try(FileChannel dir=FileChannel.open(folder,StandardOpenOption.READ)){dir.force(true);}catch(IOException|UnsupportedOperationException ignored){}
    }
    private static int crc(byte[] bytes){CRC32 crc=new CRC32();crc.update(bytes);return (int)crc.getValue();}
    private static void writeFrame(RandomAccessFile out,byte[] data)throws IOException{out.writeInt(data.length);out.write(data);out.writeInt(crc(data));}
    /** Retain all retry receipts and latest task marks; compact account history to the bounded display window. */
    synchronized long journalBytes()throws IOException{usable();return file.length();}
    synchronized boolean checkpoint()throws IOException{
        usable();Frame f=new Frame();f.accounts.putAll(accounts);f.bindings.putAll(bindings);f.receipts.putAll(receipts);f.marks.putAll(marks);f.crypto.putAll(crypto);f.market=market;if(score>0)f.score=score;
        f.stock.putAll(stock);
        // Reconstruct history in original sequence order per account, without reintroducing expired records
        // from a different account: snapshot encodes each account's retained history separately below.
        byte[] bytes=encodeSnapshot(f,sequence,history);
        Path temp=Files.createTempFile(path.getParent(),"economy-checkpoint-",".tmp");
        try{
            try(RandomAccessFile out=new RandomAccessFile(temp.toFile(),"rw")){out.writeInt(SNAPSHOT_MAGIC);out.writeInt(VERSION);writeFrame(out,bytes);out.getFD().sync();}
            file.close();
            try{
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                // Some platforms do not allow directory fsync. This is best effort; a process crash
                // is covered, power loss guarantees depend on the filesystem and storage hardware.
                forceDirectory(path.getParent());
            }catch(AtomicMoveNotSupportedException ex){file=new RandomAccessFile(path.toFile(),"rw");return false;}
            catch(IOException ex){failed=true;throw ex;}
            try{file=new RandomAccessFile(path.toFile(),"rw");}catch(IOException ex){failed=true;throw ex;}
            return true;
        }finally{Files.deleteIfExists(temp);}
    }
    @Override public synchronized void close()throws IOException{
        if(closed)return;closed=true;
        try{if(file!=null)file.close();}finally{try{lock.release();}finally{lockChannel.close();}}
    }

    private static byte[] encode(Frame f,long seq,boolean snapshot)throws IOException{
        return encodeSnapshot(f,seq,snapshot?Collections.emptyMap():null);
    }
    private static byte[] encodeSnapshot(Frame f,long seq,Map<UUID,ArrayDeque<History>> retained)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeLong(seq);out.writeBoolean(retained!=null);
            out.writeInt(f.accounts.size());for(Account a:f.accounts.values())writeAccount(out,a);
            out.writeInt(f.bindings.size());for(Map.Entry<String,UUID> e:f.bindings.entrySet()){out.writeUTF(e.getKey());uuid(out,e.getValue());}
            out.writeInt(f.receipts.size());for(Map.Entry<String,Receipt> e:f.receipts.entrySet()){out.writeUTF(e.getKey());writeReceipt(out,e.getValue());}
            out.writeInt(f.history.size());for(History h:f.history)writeHistory(out,h);
            out.writeInt(f.marks.size());for(TaskMark m:f.marks.values()){uuid(out,m.task);out.writeLong(m.revision);out.writeInt(m.state.length);out.write(m.state);}
            // Snapshot histories are stored per account and replayed without adding the counterpart.
            out.writeInt(retained==null?0:retained.size());
            if(retained!=null)for(Map.Entry<UUID,ArrayDeque<History>> e:retained.entrySet()){
                uuid(out,e.getKey());out.writeInt(e.getValue().size());for(History h:e.getValue())writeHistory(out,h);
            }
            // Optional, versioned extension after the original v1 payload. Legacy frames end here.
            if(!f.crypto.isEmpty()){
                out.writeInt(CRYPTO_EXTENSION);out.writeInt(f.crypto.size());
                for(Map.Entry<UUID,byte[]> e:f.crypto.entrySet()){uuid(out,e.getKey());out.write(e.getValue());}
            }
            if(f.market!=null){out.writeInt(MARKET_EXTENSION);ExchangeMarket.write(out,f.market);}
            if(f.score!=null){out.writeInt(SCORE_EXTENSION);out.writeLong(f.score);}
            if(!f.stock.isEmpty()){
                out.writeInt(STOCK_EXTENSION);out.writeInt(f.stock.size());
                for(Map.Entry<String,Stock> row:f.stock.entrySet()){
                    out.writeUTF(row.getKey());out.writeInt(row.getValue().units);out.writeLong(row.getValue().at);
                }
            }
            if(!f.rebindings.isEmpty()){
                out.writeInt(REBIND_EXTENSION);out.writeInt(f.rebindings.size());
                for(Map.Entry<String,UUID> e:f.rebindings.entrySet()){out.writeUTF(e.getKey());uuid(out,e.getValue());}
            }
        }
        if(bytes.size()>MAX_FRAME)throw new IOException("Economy frame too large; split batches or archive store");
        return bytes.toByteArray();
    }
    private Frame decode(DataInputStream in)throws IOException{
        Frame f=new Frame();
        for(int n=count(in);n>0;n--){Account a=readAccount(in);if(f.accounts.put(a.id,a)!=null)throw new IOException("Duplicate account");}
        for(int n=count(in);n>0;n--){String key=in.readUTF();if(f.bindings.put(key,uuid(in))!=null)throw new IOException("Duplicate binding");}
        for(int n=count(in);n>0;n--){String key=in.readUTF();if(f.receipts.put(key,readReceipt(in))!=null)throw new IOException("Duplicate receipt");}
        for(int n=count(in);n>0;n--)f.history.add(readHistory(in));
        for(int n=count(in);n>0;n--){UUID id=uuid(in);long rev=in.readLong();int len=in.readInt();if(len<0||len>1024*1024)throw new IOException("Invalid task state");byte[] b=new byte[len];in.readFully(b);TaskMark m=new TaskMark(id,rev,b);if(f.marks.put(id,m)!=null)throw new IOException("Duplicate task mark");}
        int retained=count(in);
        if(retained!=0) {
            // apply() clears history on snapshot replay; stage these account-specific lists until after apply.
            for(int n=retained;n>0;n--){UUID id=uuid(in);int len=count(in);if(len>HISTORY_LIMIT||f.retained.containsKey(id))throw new IOException("Invalid history page");ArrayDeque<History> q=new ArrayDeque<>();while(len-->0)q.add(readHistory(in));f.retained.put(id,q);}
        }
        while(in.available()>0){
            int extension=in.readInt();
            if(extension==MARKET_EXTENSION&&f.market==null){f.market=ExchangeMarket.read(in);continue;}
            if(extension==SCORE_EXTENSION&&f.score==null){long n=in.readLong();if(n<0)throw new IOException("Invalid cumulative score");f.score=n;continue;}
            if(extension==STOCK_EXTENSION&&f.stock.isEmpty()){
                int n=count(in);if(n==0)throw new IOException("Empty stock extension");
                while(n-->0)if(f.stock.put(in.readUTF(),new Stock(in.readInt(),in.readLong()))!=null)
                    throw new IOException("Duplicate stock row");
                continue;
            }
            if(extension==REBIND_EXTENSION&&f.rebindings.isEmpty()){
                int n=count(in);if(n==0)throw new IOException("Empty rebind extension");
                while(n-->0){String member=in.readUTF();UUID target=uuid(in);if(f.rebindings.put(member,target)!=null)throw new IOException("Duplicate rebind member");}
                continue;
            }
            if(extension!=CRYPTO_EXTENSION||!f.crypto.isEmpty())throw new IOException("Unknown or repeated economy frame extension");
            int n=count(in);if(n==0)throw new IOException("Empty crypto extension");
            while(n-->0){UUID id=uuid(in);byte[] hash=new byte[32];in.readFully(hash);
                if(id==null||f.crypto.put(id,hash)!=null)throw new IOException("Duplicate crypto verifier");
            }
        }
        return f;
    }
    private static int count(DataInputStream in)throws IOException{int n=in.readInt();if(n<0||n>MAX_FRAME/4)throw new IOException("Invalid record count");return n;}
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeBoolean(id!=null);if(id!=null){out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}}
    private static UUID uuid(DataInputStream in)throws IOException{return in.readBoolean()?new UUID(in.readLong(),in.readLong()):null;}
    private static void writeAccount(DataOutputStream out,Account a)throws IOException{
        uuid(out,a.id);out.writeByte(a.type.ordinal());uuid(out,a.owner);out.writeUTF(a.name==null?"":a.name);uuid(out,a.profile);
        out.writeLong(a.nc);out.writeLong(a.kc);out.writeLong(a.debt);out.writeLong(a.ncIn);out.writeLong(a.kcIn);out.writeLong(a.ncOut);out.writeLong(a.kcOut);
    }
    private static Account readAccount(DataInputStream in)throws IOException{
        UUID id=uuid(in);Type type=Type.values()[in.readUnsignedByte()];UUID owner=uuid(in);String name=in.readUTF();UUID profile=uuid(in);
        return new Account(id,type,owner,name.isEmpty()?null:name,profile,in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong());
    }
    private static void writeReceipt(DataOutputStream out,Receipt r)throws IOException{uuid(out,r.id);out.writeByte(r.status.ordinal());out.write(r.digest);}
    private static Receipt readReceipt(DataInputStream in)throws IOException{UUID id=uuid(in);Status s=Status.values()[in.readUnsignedByte()];byte[] hash=new byte[32];in.readFully(hash);return new Receipt(Objects.requireNonNull(id),s,hash);}
    private static void writeOperation(DataOutputStream out,Operation o,boolean time)throws IOException{
        out.writeUTF(o.key);out.writeUTF(o.actor);out.writeByte(o.kind.ordinal());out.writeByte(o.currency.ordinal());out.writeLong(o.amount);uuid(out,o.from);uuid(out,o.to);uuid(out,o.task);if(time)out.writeLong(o.time);if(o.exchange()){out.writeLong(o.cryptoAmount);out.writeLong(o.rate);out.writeLong(o.marketPeriod);}
    }
    private static Operation readOperation(DataInputStream in)throws IOException{
        String key=in.readUTF(),actor=in.readUTF();Kind kind=Kind.values()[in.readUnsignedByte()];Currency c=Currency.values()[in.readUnsignedByte()];
        long amount=in.readLong();UUID from=uuid(in),to=uuid(in),task=uuid(in);long time=in.readLong();
        if(kind==Kind.EXCHANGE_BUY||kind==Kind.EXCHANGE_SELL)return new Operation(key,kind,c,amount,from,to,actor,time,task,in.readLong(),in.readLong(),in.readLong());
        return new Operation(key,kind,c,amount,from,to,actor,time,task);
    }
    private static void writeHistory(DataOutputStream out,History h)throws IOException{writeOperation(out,h.operation,true);writeReceipt(out,h.receipt);}
    private static History readHistory(DataInputStream in)throws IOException{return new History(readOperation(in),readReceipt(in));}
}
