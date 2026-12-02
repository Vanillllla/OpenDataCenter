package odc;

final class BalanceSyncPolicyTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        // Only the in-process connection skips transfer. A remote LAN guest is
        // still a remote transport, even when its host is an integrated server.
        check(!BalanceSyncPolicy.requiresTransfer(true));
        check(BalanceSyncPolicy.requiresTransfer(false));
        check(BalanceSyncPolicy.DEFAULT_SECONDS==180);
        check(BalanceSyncPolicy.timeoutNanos(180)==180_000_000_000L);
        check(BalanceSyncPolicy.timeoutNanos(0)==30_000_000_000L);
        check(BalanceSyncPolicy.timeoutNanos(601)==600_000_000_000L);
        long started=1234L;
        check(!BalanceSyncPolicy.expired(started+30_000_000_000L,started,180));
        check(!BalanceSyncPolicy.expired(started+179_999_999_999L,started,180));
        check(BalanceSyncPolicy.expired(started+180_000_000_000L,started,180));
        check(BalanceSyncPolicy.expired(started+30_000_000_000L,started,30));
        check(!BalanceSyncPolicy.expired(started+599_999_999_999L,started,600));
        check(BalanceSyncPolicy.expired(started+600_000_000_000L,started,600));
        // nanoTime is monotonic, but its signed representation can wrap.
        long wrap=Long.MAX_VALUE-100;
        check(!BalanceSyncPolicy.expired(wrap+29_000_000_000L,wrap,30));
        check(BalanceSyncPolicy.expired(wrap+30_000_000_000L,wrap,30));
        System.out.println("BalanceSyncPolicyTest OK");
    }
}
