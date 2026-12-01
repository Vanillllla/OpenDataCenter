package odc;

import java.util.*;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import static odc.OdnsRules.*;

public final class OdnsCartNBTTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        Bootstrap.register();
        String[] parts=new String[ServerSpec.COUNT];Arrays.fill(parts,"none");parts[0]="odc:board_asbrick_h81_s";
        List<CartLine> lines=Arrays.asList(new CartLine("odc:precision_chip",3,false,new String[0]),
            new CartLine("odc:prebuilt_cpu",2,false,new String[0]),
            new CartLine("odc:chassis_1u",5,true,parts),
            new CartLine("odc:chassis_1u",4,false,parts));
        OdnsCart empty=OdnsCart.empty(),saved=empty.replace(lines);
        check(!saved.revision.equals(empty.revision)&&empty.lines.isEmpty(),"independent laptops");
        NBTTagCompound n=new NBTTagCompound();OdnsCart.store(n,saved);
        OdnsCart loaded=OdnsCart.read(n.copy());
        check(loaded.revision.equals(saved.revision)&&sameCart(loaded.lines,lines),"NBT round trip");
        check(loaded.replace(lines)==loaded,"unchanged revision");
        ItemStack portable=new ItemStack(Items.DIAMOND);OdnsCart.writeItem(portable,loaded);
        check(sameCart(OdnsCart.readItem(portable.copy()).lines,lines),"portable NBT round trip");
        check(OdnsCart.readItem(new ItemStack(Items.DIAMOND)).lines.isEmpty(),"fresh item");
        UUID bank=UUID.randomUUID(),token=UUID.randomUUID();
        OdnsCart locked=loaded.begin(bank,token);OdnsCart.store(n,locked);
        OdnsCart resumed=OdnsCart.read(n.copy());
        check(resumed.locked()&&resumed.receiptKey().equals("odns:"+bank+":"+token),"pending checkout survives NBT");
        check(!resumed.view().hasUniqueId("Bank")&&!resumed.view().hasUniqueId("Checkout"),"private operation data not in view");
        check(resumed.settle(true).lines.isEmpty()&&!resumed.settle(true).locked(),"paid cart cleared");
        check(sameCart(resumed.settle(false).lines,lines),"failed purchase preserved");
        check(!resumed.settle(false).revision.equals(saved.revision),"stale edits rejected by revision");
        check(loaded.replace(Collections.emptyList()).lines.isEmpty(),"remove final line");
        try{locked.replace(Collections.emptyList());throw new AssertionError("locked cart edit");}catch(IllegalStateException expected){}
        for(List<CartLine> list:Arrays.asList(lines,Collections.<CartLine>emptyList())){
            ByteBuf b=Unpooled.buffer();
            try{
                new OdnsPackets.Request(1,saved.revision,list).toBytes(b);
                OdnsPackets.Request request=new OdnsPackets.Request();request.fromBytes(b);
                check(request.action==5&&saved.revision.equals(request.revision)&&sameCart(list,request.cart),"save packet");
            }finally{b.release();}
        }
        ByteBuf b=Unpooled.buffer();
        try{
            new OdnsPackets.Request(1,token,saved.revision,lines,new long[]{1,2,3,4},10).toBytes(b);
            OdnsPackets.Request request=new OdnsPackets.Request();request.fromBytes(b);
            check(request.action==4&&request.nonce.equals(token)&&request.revision.equals(saved.revision)&&sameCart(request.cart,lines)&&request.quotes[3]==4,"checkout packet");
        }finally{b.release();}
        System.out.println("PASS ODNS cart NBT, revision, receipt state and packet round trips");
    }
}
