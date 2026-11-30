package odc;
import java.util.UUID;
public final class CryptoSessionTest {
    static void check(boolean b){if(!b)throw new AssertionError("Crypto session");}
    public static void main(String[] args){
        CryptoSession a=new CryptoSession(),b=new CryptoSession();Object port=new Object(),other=new Object();UUID rev=UUID.randomUUID(),dc=UUID.randomUUID(),newRev=UUID.randomUUID();
        UUID t=a.quote(port,rev,dc);check(t.equals(a.quote(port,rev,dc)));check(!b.consume(t,port,rev,dc));
        check(!a.consume(t,other,rev,dc));check(!a.consume(t,port,newRev,dc));check(!a.consume(t,port,rev,UUID.randomUUID()));
        check(a.consume(t,port,rev,dc));check(!a.consume(t,port,rev,dc));
        UUID t2=a.quote(port,rev,dc);check(!t.equals(t2));a.invalidate();check(!a.consume(t2,port,rev,dc));
        UUID t3=a.quote(port,rev,dc);UUID t4=a.quote(port,newRev,dc);check(!t3.equals(t4));check(!a.consume(t3,port,newRev,dc));check(a.consume(t4,port,newRev,dc));
        System.out.println("PASS CryptoSession: window isolation, port/revision/center binding, replay and invalidation");
    }
}
