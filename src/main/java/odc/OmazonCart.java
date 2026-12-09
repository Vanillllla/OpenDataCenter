package odc;

import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

final class OmazonCart {
    static final String KEY="OMazonCart";
    static final UUID EMPTY_REVISION=new UUID(0,0);
    static final int MAX_LINES=32, MAX_QUANTITY=65536;

    final UUID revision;
    final Map<String,Integer> lines;
    private final String pendingReceipt;

    OmazonCart(UUID revision,Map<String,Integer> lines,String pendingReceipt){
        if(lines.size()>MAX_LINES)throw new IllegalArgumentException("Too many OMazon cart lines");
        for(Map.Entry<String,Integer> line:lines.entrySet()){
            int quantity=line.getValue();
            if(!line.getKey().matches("[a-z0-9_.:-]{1,64}")||quantity<1||quantity>MAX_QUANTITY)
                throw new IllegalArgumentException("Invalid OMazon cart line");
        }
        this.revision=Objects.requireNonNull(revision);
        this.lines=Collections.unmodifiableMap(new LinkedHashMap<>(lines));
        this.pendingReceipt=pendingReceipt;
    }

    static OmazonCart empty(){return new OmazonCart(EMPTY_REVISION,Collections.emptyMap(),"");}

    static Map<String,Integer> quantities(Map<String,OmazonPackets.Line> cart){
        Map<String,Integer> quantities=new LinkedHashMap<>();
        cart.forEach((id,line)->quantities.put(id,line.quantity));
        return quantities;
    }

    OmazonCart replace(UUID expected,UUID next,Map<String,Integer> lines){
        if(locked()||!revision.equals(expected)||next.equals(revision)||next.equals(EMPTY_REVISION))return this;
        return new OmazonCart(next,lines,"");
    }

    boolean matches(UUID expected,Map<String,OmazonPackets.Line> quote){
        return !locked()&&revision.equals(expected)&&lines.equals(quantities(quote));
    }

    boolean locked(){return !pendingReceipt.isEmpty();}

    OmazonCart begin(String key){return new OmazonCart(UUID.randomUUID(),lines,key);}

    OmazonCart reconcile(EconomyStore store){
        if(!locked())return this;
        EconomyStore.Receipt receipt=store.receipt(pendingReceipt);
        return new OmazonCart(UUID.randomUUID(),receipt!=null&&receipt.ok()?Collections.emptyMap():lines,"");
    }

    OmazonCart retain(Set<String> products){
        if(products.containsAll(lines.keySet())||locked())return this;
        Map<String,Integer> remaining=new LinkedHashMap<>(lines);
        remaining.keySet().retainAll(products);
        return new OmazonCart(UUID.randomUUID(),remaining,"");
    }

    NBTTagCompound view(){
        NBTTagCompound n=new NBTTagCompound();
        NBTTagList items=new NBTTagList();
        n.setUniqueId("Revision",revision);
        lines.forEach((id,quantity)->{
            NBTTagCompound line=new NBTTagCompound();
            line.setString("Id",id);
            line.setInteger("Quantity",quantity);
            items.appendTag(line);
        });
        n.setTag("Items",items);
        return n;
    }

    NBTTagCompound write(){
        NBTTagCompound n=view();
        if(locked())n.setString("Receipt",pendingReceipt);
        return n;
    }

    static OmazonCart readState(NBTTagCompound n){
        if(!n.hasUniqueId("Revision"))return empty();
        NBTTagList items=n.getTagList("Items",10);
        if(items.tagCount()>MAX_LINES)return empty();
        Map<String,Integer> lines=new LinkedHashMap<>();
        for(int i=0;i<items.tagCount();i++){
            NBTTagCompound line=items.getCompoundTagAt(i);
            if(lines.put(line.getString("Id"),line.getInteger("Quantity"))!=null)return empty();
        }
        try{return new OmazonCart(n.getUniqueId("Revision"),lines,n.getString("Receipt"));}
        catch(IllegalArgumentException ex){return empty();}
    }

    static OmazonCart read(NBTTagCompound root){
        return root==null?empty():readState(root.getCompoundTag(KEY));
    }

    static void store(NBTTagCompound root,OmazonCart cart){
        if(!cart.lines.isEmpty()||cart.locked()||!cart.revision.equals(EMPTY_REVISION))root.setTag(KEY,cart.write());
        else root.removeTag(KEY);
    }

    static OmazonCart readItem(ItemStack stack){return read(stack.getTagCompound());}

    static void writeItem(ItemStack stack,OmazonCart cart){
        if(!stack.hasTagCompound())stack.setTagCompound(new NBTTagCompound());
        store(stack.getTagCompound(),cart);
    }
}
