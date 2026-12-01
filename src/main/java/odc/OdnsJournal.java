package odc;

import java.io.*;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.zip.CRC32;

/** One immutable audit record per order; a per-bank active pointer prevents overlapping unresolved deliveries.
 * Files are written before the next external effect. DELIVERING is deliberately never auto-replayed.
 */
final class OdnsJournal {
    enum Stage { PREPARED, DELIVERING, DONE, REJECTED }
    static final class Order {
        final UUID bank,nonce;final String item;final int metadata,count;final long total;final Stage stage;private final String[] components;final boolean loose;
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage){
            this(bank,nonce,item,metadata,count,total,stage,new String[0]);
        }
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage,String[] components){
            this(bank,nonce,item,metadata,count,total,stage,components,false);
        }
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage,String[] components,boolean loose){
            this.loose=loose;
            if(loose&&(components.length!=ServerSpec.COUNT||count>OdnsRules.MAX_QUANTITY))throw new IllegalArgumentException("Invalid loose order");
            if(components.length!=0&&components.length!=ServerSpec.COUNT)throw new IllegalArgumentException("Invalid assembly");
            this.components=components.clone();
            for(String part:components)if(!part.matches("none|odc:[a-z0-9_]{1,100}"))throw new IllegalArgumentException("Invalid component");
            this.bank=Objects.requireNonNull(bank);this.nonce=Objects.requireNonNull(nonce);this.item=item;this.metadata=metadata;this.count=count;this.total=total;this.stage=stage;
            if(!item.matches("odc:[a-z0-9_]+")||metadata<0||count<1||count>4096||total<=0)throw new IllegalArgumentException("Invalid order");
        }
        String[] components(){return components.clone();}
        String key(){return "odns:"+bank+":"+nonce;}
        Order stage(Stage s){return new Order(bank,nonce,item,metadata,count,total,s,components,loose);}
    }
    final Path root;
    OdnsJournal(Path root)throws IOException{this.root=root;Files.createDirectories(root);}
    Path active(UUID bank){return root.resolve(bank+".pending");}
    Path archive(Order o){return root.resolve(o.bank+"-"+o.nonce+".order");}
    Order pending(UUID bank)throws IOException{Path p=active(bank);if(!Files.exists(p))return null;Order o=read(p);if(!bank.equals(o.bank))throw new IOException("Wrong pending owner");return o;}
    void prepare(Order o)throws IOException{
        if(o.stage!=Stage.PREPARED||pending(o.bank)!=null||Files.exists(archive(o)))throw new IOException("Existing order");
        write(active(o.bank),o);
    }
    void transition(Order o,Stage next)throws IOException{
        Order old=pending(o.bank);
        if(old==null||!old.nonce.equals(o.nonce)||old.stage!=o.stage)throw new IOException("Order state conflict");
        if(!(o.stage==Stage.PREPARED&&(next==Stage.DELIVERING||next==Stage.REJECTED)||o.stage==Stage.DELIVERING&&next==Stage.DONE))throw new IOException("Invalid transition");
        Order n=o.stage(next);write(active(o.bank),n);
        if(next==Stage.DONE||next==Stage.REJECTED)finish(n);
    }
    void finish(Order o)throws IOException{
        if(o.stage!=Stage.DONE&&o.stage!=Stage.REJECTED)throw new IOException("Not terminal");
        write(archive(o),o);Files.deleteIfExists(active(o.bank));syncDir();
    }
    private void syncDir()throws IOException{
        try(FileChannel dir=FileChannel.open(root,StandardOpenOption.READ)){dir.force(true);}
        catch(UnsupportedOperationException|AccessDeniedException ignored){}
    }
    private void write(Path target,Order o)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(bytes)){d.writeInt(3);d.writeUTF(o.bank.toString());d.writeUTF(o.nonce.toString());d.writeUTF(o.item);d.writeInt(o.metadata);d.writeInt(o.count);d.writeLong(o.total);d.writeByte(o.stage.ordinal());d.writeInt(o.components.length);for(String part:o.components)d.writeUTF(part);d.writeBoolean(o.loose);}
        byte[] body=bytes.toByteArray();CRC32 crc=new CRC32();crc.update(body);
        Path temp=Files.createTempFile(root,"order-",".tmp");
        try{
            try(FileOutputStream f=new FileOutputStream(temp.toFile());DataOutputStream d=new DataOutputStream(f)){d.writeInt(body.length);d.write(body);d.writeInt((int)crc.getValue());d.flush();f.getFD().sync();}
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);syncDir();
        }finally{Files.deleteIfExists(temp);}
    }
    private Order read(Path path)throws IOException{
        if(Files.size(path)>8192)throw new IOException("Oversize order");
        try(DataInputStream in=new DataInputStream(Files.newInputStream(path))){
            int n=in.readInt();if(n<1||n>8180)throw new IOException("Invalid order length");
            byte[] body=new byte[n];in.readFully(body);CRC32 crc=new CRC32();crc.update(body);
            if(in.readInt()!=(int)crc.getValue()||in.read()!=-1)throw new IOException("Invalid order CRC");
            try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(body))){
                int version=d.readInt();if(version!=1&&version!=2&&version!=3)throw new IOException("Order version");
                UUID bank=UUID.fromString(d.readUTF()),nonce=UUID.fromString(d.readUTF());String item=d.readUTF();
                int meta=d.readInt(),count=d.readInt();long total=d.readLong();Stage stage=Stage.values()[d.readUnsignedByte()];
                int slots=version>=2?d.readInt():0;if(slots!=0&&slots!=ServerSpec.COUNT)throw new IOException("Invalid assembly slots");
                String[] parts=new String[slots];for(int i=0;i<slots;i++)parts[i]=d.readUTF();
                Order o=new Order(bank,nonce,item,meta,count,total,stage,parts,version>=3&&d.readBoolean());
                if(d.read()!=-1)throw new IOException("Trailing order data");return o;
            }catch(RuntimeException ex){throw new IOException("Invalid order",ex);}
        }
    }
}
