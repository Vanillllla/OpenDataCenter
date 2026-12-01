package odc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class BalanceWire {
    static final int PROTOCOL=1,CHUNK=24000,MAX_CHUNKS=12,MAX_COMPRESSED=CHUNK*MAX_CHUNKS;
    private BalanceWire(){}

    static byte[] encode(BalanceCatalog catalog)throws IOException{
        byte[] raw=BalanceData.encoded(catalog.data.snapshot());
        if(raw.length>BalanceData.MAX_BYTES)throw new IOException("Balance catalog is too large");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(GZIPOutputStream zip=new GZIPOutputStream(bytes)){zip.write(raw);}
        if(bytes.size()>MAX_COMPRESSED)throw new IOException("Compressed balance catalog is too large");
        return bytes.toByteArray();
    }
    static BalanceCatalog decode(byte[] compressed,String checksum)throws IOException{
        if(compressed.length==0||compressed.length>MAX_COMPRESSED)throw new IOException("Invalid balance payload length");
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        try(GZIPInputStream zip=new GZIPInputStream(new ByteArrayInputStream(compressed))){
            byte[] buffer=new byte[4096];
            int n;
            while((n=zip.read(buffer))!=-1){
                if(raw.size()+n>BalanceData.MAX_BYTES)throw new IOException("Uncompressed balance catalog is too large");
                raw.write(buffer,0,n);
            }
        }
        BalanceData data=BalanceData.fromSnapshot(BalanceData.object(
            BalanceData.read(path->new ByteArrayInputStream(raw.toByteArray()),"balance packet"),"balance packet"));
        if(!data.checksum.equals(checksum))throw new IOException("Balance payload checksum mismatch");
        return new BalanceCatalog(data);
    }
    static int count(byte[] payload){return (payload.length+CHUNK-1)/CHUNK;}
    static byte[] chunk(byte[] payload,int index){return Arrays.copyOfRange(payload,index*CHUNK,Math.min(payload.length,(index+1)*CHUNK));}

    static final class Assembly {
        private final String checksum;
        private final byte[][] chunks;
        private int received;
        Assembly(String checksum,int count)throws IOException{
            if(checksum==null||!checksum.matches("[0-9a-f]{64}")||count<1||count>MAX_CHUNKS)
                throw new IOException("Invalid catalog framing");
            this.checksum=checksum;chunks=new byte[count][];
        }
        byte[] receive(String checksum,int count,int index,byte[] bytes)throws IOException{
            if(!this.checksum.equals(checksum)||count!=chunks.length||index<0||index>=count||
                chunks[index]!=null||bytes.length==0||bytes.length>CHUNK||index<count-1&&bytes.length!=CHUNK)
                throw new IOException("Invalid catalog segment");
            chunks[index]=bytes.clone();
            if(++received!=chunks.length)return null;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            for(byte[] chunk:chunks)out.write(chunk);
            return out.toByteArray();
        }
    }
}
