package odc;

import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import static odc.OdnsRules.*;

/** A laptop-local shopping list, never a financial authority. No prices or credentials are stored. */
final class OdnsCart {
    static final String KEY="ODNSCart";
    static final UUID EMPTY_REVISION=new UUID(0,0);
    final UUID revision,bank,checkout;
    final List<CartLine> lines;
    private OdnsCart(UUID revision,List<CartLine> lines,UUID bank,UUID checkout){
        validateCartStorage(lines);
        this.revision=Objects.requireNonNull(revision);
        this.lines=Collections.unmodifiableList(new ArrayList<>(lines));
        this.bank=bank;this.checkout=checkout;
    }
    static OdnsCart empty(){return new OdnsCart(EMPTY_REVISION,Collections.emptyList(),null,null);}
    boolean locked(){return checkout!=null;}
    OdnsCart replace(List<CartLine> next){
        if(locked())throw new IllegalStateException("Checkout pending");
        return sameCart(lines,next)?this:new OdnsCart(UUID.randomUUID(),next,null,null);
    }
    OdnsCart begin(UUID bank,UUID token){
        if(locked()||lines.isEmpty())throw new IllegalStateException("Invalid checkout");
        return new OdnsCart(UUID.randomUUID(),lines,Objects.requireNonNull(bank),Objects.requireNonNull(token));
    }
    OdnsCart settle(boolean paid){
        if(!locked())return this;
        return new OdnsCart(UUID.randomUUID(),paid?Collections.emptyList():lines,null,null);
    }
    String receiptKey(){if(!locked())throw new IllegalStateException("No checkout");return "odns:"+bank+":"+checkout;}
    NBTTagCompound view(){
        NBTTagCompound n=new NBTTagCompound();n.setUniqueId("Revision",revision);n.setBoolean("Locked",locked());
        NBTTagList list=new NBTTagList();
        for(CartLine line:lines){
            NBTTagCompound item=new NBTTagCompound();item.setString("Id",line.id);item.setInteger("Quantity",line.quantity);item.setBoolean("Assembled",line.assembled);
            NBTTagList parts=new NBTTagList();for(String part:line.components())parts.appendTag(new NBTTagString(part));
            item.setTag("Parts",parts);list.appendTag(item);
        }
        n.setTag("Lines",list);return n;
    }
    NBTTagCompound write(){
        NBTTagCompound n=view();n.setInteger("Version",1);
        if(locked()){n.setUniqueId("Bank",bank);n.setUniqueId("Checkout",checkout);}
        return n;
    }
    static List<CartLine> readLines(NBTTagCompound n){
        NBTTagList list=n.getTagList("Lines",10);
        if(list.tagCount()>CART_LINES)throw new IllegalArgumentException("Too many lines");
        List<CartLine> lines=new ArrayList<>();
        for(int i=0;i<list.tagCount();i++){
            NBTTagCompound item=list.getCompoundTagAt(i);NBTTagList parts=item.getTagList("Parts",8);
            int size=parts.tagCount();if(size!=0&&size!=ServerSpec.COUNT)throw new IllegalArgumentException("Invalid parts");
            String[] ids=new String[size];for(int k=0;k<size;k++)ids[k]=parts.getStringTagAt(k);
            lines.add(new CartLine(item.getString("Id"),item.getInteger("Quantity"),item.getBoolean("Assembled"),ids));
        }
        validateCartStorage(lines);return lines;
    }
    static OdnsCart read(NBTTagCompound root){
        if(root==null||!root.hasKey(KEY,10))return empty();
        NBTTagCompound n=root.getCompoundTag(KEY);
        try{
            if(n.getInteger("Version")!=1||!n.hasUniqueId("Revision"))return empty();
            UUID bank=n.hasUniqueId("Bank")?n.getUniqueId("Bank"):null,token=n.hasUniqueId("Checkout")?n.getUniqueId("Checkout"):null;
            if((bank==null)!=(token==null))return empty();
            return new OdnsCart(n.getUniqueId("Revision"),readLines(n),bank,token);
        }catch(IllegalArgumentException ex){return empty();}
    }
    static void store(NBTTagCompound root,OdnsCart cart){
        root.setTag(KEY,cart.write());
    }
    static OdnsCart readItem(ItemStack stack){return read(stack.getTagCompound());}
    static void writeItem(ItemStack stack,OdnsCart cart){
        if(!stack.hasTagCompound())stack.setTagCompound(new NBTTagCompound());
        store(stack.getTagCompound(),cart);
    }
}
