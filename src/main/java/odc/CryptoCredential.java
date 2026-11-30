package odc;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.UUID;

/** Pure credential primitives; no balances, player identity or client authority. */
final class CryptoCredential {
    private static final SecureRandom RANDOM=new SecureRandom();
    private CryptoCredential(){}
    static byte[] generate(){byte[] s=new byte[32];RANDOM.nextBytes(s);return s;}
    static boolean valid(byte[] s){return s!=null&&s.length==32;}
    private static byte[] hash(String domain,byte[] s){
        if(!valid(s))throw new IllegalArgumentException("Invalid crypto credential");
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            md.update(domain.getBytes(StandardCharsets.US_ASCII));md.update((byte)0);return md.digest(s);
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static UUID id(byte[] s){
        ByteBuffer b=ByteBuffer.wrap(hash("ODC-wallet-id-v1",s));
        long hi=(b.getLong()&0xffffffffffff0fffL)|0x0000000000004000L;
        long lo=(b.getLong()&0x3fffffffffffffffL)|0x8000000000000000L;
        return new UUID(hi,lo);
    }
    static byte[] verifier(byte[] s){return hash("ODC-wallet-verifier-v1",s);}
    static String address(UUID id){return "KC-"+id.toString().toUpperCase(java.util.Locale.ROOT);}
}
