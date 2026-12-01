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
    static final UUID STARTER_NONCE=new UUID(0,0);
    enum Stage { PREPARED, DELIVERING, DONE, REJECTED }
    static final class Line {
        final String item;final int metadata,count;final boolean loose;private final String[] components;
        Line(String item,int metadata,int count,String[] components,boolean loose){
            if(item==null||!item.matches("odc:[a-z0-9_]{1,100}")||metadata<0||count<1||count>4096||
                (components.length!=0&&components.length!=ServerSpec.COUNT)||loose&&components.length==0||
                components.length!=0&&count>OdnsRules.MAX_QUANTITY)throw new IllegalArgumentException("Invalid delivery line");
            this.item=item;this.metadata=metadata;this.count=count;this.loose=loose;this.components=components.clone();
            for(String part:components)if(part==null||!part.matches("none|odc:[a-z0-9_]{1,100}"))throw new IllegalArgumentException("Invalid component");
        }
        String[] components(){return components.clone();}
    }
    static final class Order {
        final UUID bank,nonce;final String item;final int metadata,count;final long total;final Stage stage;private final String[] components;final boolean loose;final List<Line> lines;
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage){
            this(bank,nonce,item,metadata,count,total,stage,new String[0]);
        }
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage,String[] components){
            this(bank,nonce,item,metadata,count,total,stage,components,false);
        }
        Order(UUID bank,UUID nonce,String item,int metadata,int count,long total,Stage stage,String[] components,boolean loose){
            this(bank,nonce,total,stage,Collections.singletonList(new Line(item,metadata,count,components,loose)));
        }
        Order(UUID bank,UUID nonce,long total,Stage stage,List<Line> lines){
            if(lines.isEmpty()||lines.size()>OdnsRules.CART_LINES||total<0||(total==0)!=STARTER_NONCE.equals(nonce))
                throw new IllegalArgumentException("Invalid order");
            this.bank=Objects.requireNonNull(bank);this.nonce=Objects.requireNonNull(nonce);this.total=total;this.stage=Objects.requireNonNull(stage);
            this.lines=Collections.unmodifiableList(new ArrayList<>(lines));
            Line first=this.lines.get(0);item=first.item;metadata=first.metadata;count=first.count;components=first.components();loose=first.loose;
        }
        String[] components(){return components.clone();}
        String key(){return "odns:"+bank+":"+nonce;}
        boolean starter(){return total==0;}
        Order stage(Stage s){return new Order(bank,nonce,total,s,lines);}
    }
    final Path root;
    OdnsJournal(Path root)throws IOException{this.root=root;Files.createDirectories(root);}
    Path active(UUID bank){return root.resolve(bank+".pending");}
    Path archive(Order o){return archive(o.bank,o.nonce);}
    private Path archive(UUID bank,UUID nonce){return root.resolve(bank+"-"+nonce+".order");}
    boolean starterClaimed(UUID bank)throws IOException{
        Path path=archive(bank,STARTER_NONCE);
        if(!Files.exists(path))return false;
        Order order=read(path);
        if(!order.starter()||!bank.equals(order.bank)||order.stage!=Stage.DONE)throw new IOException("Invalid starter archive");
        return true;
    }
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
        try(DataOutputStream d=new DataOutputStream(bytes)){
            d.writeInt(4);d.writeUTF(o.bank.toString());d.writeUTF(o.nonce.toString());d.writeLong(o.total);d.writeByte(o.stage.ordinal());d.writeInt(o.lines.size());
            for(Line line:o.lines){d.writeUTF(line.item);d.writeInt(line.metadata);d.writeInt(line.count);d.writeInt(line.components.length);
                for(String part:line.components)d.writeUTF(part);d.writeBoolean(line.loose);}
        }
        byte[] body=bytes.toByteArray();CRC32 crc=new CRC32();crc.update(body);
        Path temp=Files.createTempFile(root,"order-",".tmp");
        try{
            try(FileOutputStream f=new FileOutputStream(temp.toFile());DataOutputStream d=new DataOutputStream(f)){d.writeInt(body.length);d.write(body);d.writeInt((int)crc.getValue());d.flush();f.getFD().sync();}
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);syncDir();
        }finally{Files.deleteIfExists(temp);}
    }
    private Order read(Path path)throws IOException{
        if(Files.size(path)>262144)throw new IOException("Oversize order");
        try(DataInputStream in=new DataInputStream(Files.newInputStream(path))){
            int n=in.readInt();if(n<1||n>262132)throw new IOException("Invalid order length");
            byte[] body=new byte[n];in.readFully(body);CRC32 crc=new CRC32();crc.update(body);
            if(in.readInt()!=(int)crc.getValue()||in.read()!=-1)throw new IOException("Invalid order CRC");
            try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(body))){
                int version=d.readInt();if(version<1||version>4)throw new IOException("Order version");
                UUID bank=UUID.fromString(d.readUTF()),nonce=UUID.fromString(d.readUTF());
                if(version==4){
                    long total=d.readLong();Stage stage=Stage.values()[d.readUnsignedByte()];int count=d.readInt();
                    if(count<1||count>OdnsRules.CART_LINES)throw new IOException("Invalid order lines");
                    List<Line> lines=new ArrayList<>();
                    for(int i=0;i<count;i++){
                        String id=d.readUTF();int meta=d.readInt(),qty=d.readInt(),slots=d.readInt();
                        if(slots!=0&&slots!=ServerSpec.COUNT)throw new IOException("Invalid assembly slots");
                        String[] parts=new String[slots];for(int k=0;k<slots;k++)parts[k]=d.readUTF();
                        lines.add(new Line(id,meta,qty,parts,d.readBoolean()));
                    }
                    if(d.read()!=-1)throw new IOException("Trailing order data");
                    return new Order(bank,nonce,total,stage,lines);
                }
                String item=d.readUTF();
                int meta=d.readInt(),count=d.readInt();long total=d.readLong();Stage stage=Stage.values()[d.readUnsignedByte()];
                int slots=version>=2?d.readInt():0;if(slots!=0&&slots!=ServerSpec.COUNT)throw new IOException("Invalid assembly slots");
                String[] parts=new String[slots];for(int i=0;i<slots;i++)parts[i]=d.readUTF();
                Order o=new Order(bank,nonce,item,meta,count,total,stage,parts,version>=3&&d.readBoolean());
                if(d.read()!=-1)throw new IOException("Trailing order data");return o;
            }catch(RuntimeException ex){throw new IOException("Invalid order",ex);}
        }
    }
}
