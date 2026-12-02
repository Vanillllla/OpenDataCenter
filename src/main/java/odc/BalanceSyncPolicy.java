package odc;

import java.util.concurrent.TimeUnit;

/** Local transports share the already validated server catalog. Remote peers must acknowledge it. */
final class BalanceSyncPolicy {
    static final int DEFAULT_SECONDS=180,MIN_SECONDS=30,MAX_SECONDS=600;
    private BalanceSyncPolicy(){}
    static boolean requiresTransfer(boolean localChannel){return !localChannel;}
    static long timeoutNanos(int seconds){
        return TimeUnit.SECONDS.toNanos(Math.max(MIN_SECONDS,Math.min(MAX_SECONDS,seconds)));
    }
    static boolean expired(long now,long started,int seconds){
        return now-started>=timeoutNanos(seconds);
    }
}
