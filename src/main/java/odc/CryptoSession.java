package odc;

import java.util.*;

/** One-use token bound to the exact physical port revision and financial center. */
final class CryptoSession {
    private UUID nonce,revision,center;
    private Object port;
    long lastPoll=Long.MIN_VALUE;
    void invalidate(){nonce=null;port=null;revision=null;center=null;}
    UUID quote(Object p,UUID rev,UUID dc){
        if(nonce==null||port!=p||!Objects.equals(revision,rev)||!Objects.equals(center,dc)){
            nonce=UUID.randomUUID();port=p;revision=rev;center=dc;
        }return nonce;
    }
    boolean consume(UUID token,Object p,UUID rev,UUID dc){
        if(nonce==null||!nonce.equals(token)||port!=p||!Objects.equals(revision,rev)||!Objects.equals(center,dc))return false;
        invalidate();return true;
    }
}
