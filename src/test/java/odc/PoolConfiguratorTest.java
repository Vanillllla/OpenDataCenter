package odc;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
public final class PoolConfiguratorTest {
    static void check(boolean ok){if(!ok)throw new AssertionError("Pool configurator");}
    public static void main(String[] args){
        Bootstrap.register();
        ItemStack a=new ItemStack(Hardware.POOL_CONFIGURATOR),b=new ItemStack(Hardware.POOL_CONFIGURATOR);
        check(PoolConfiguratorItem.pool(a).equals(PoolResources.DEFAULT));
        check(PoolConfiguratorItem.setPool(a,"  Вычисления  "));
        check(PoolConfiguratorItem.pool(a).equals("Вычисления"));
        // Bootstrap does not register ODC items. Verify the tool copy, then round-trip
        // its NBT on a registered vanilla carrier rather than an unregistered item ID.
        check(PoolConfiguratorItem.pool(a.copy()).equals("Вычисления"));
        ItemStack carrier=new ItemStack(net.minecraft.init.Items.DIAMOND);
        carrier.setTagCompound(a.getTagCompound().copy());
        check(PoolConfiguratorItem.pool(new ItemStack(carrier.writeToNBT(new NBTTagCompound()))).equals("Вычисления"));
        check(PoolConfiguratorItem.pool(b).equals(PoolResources.DEFAULT));
        check(!PoolConfiguratorItem.setPool(a,"bad\nname"));
        check(!PoolConfiguratorItem.setPool(a,"123456789012345678901234567890123"));
        check(PoolConfiguratorItem.pool(a).equals("Вычисления"));
        ByteBuf buf=Unpooled.buffer();try{
            new PoolConfiguratorMenu.Save(12,"Вычисления").toBytes(buf);
            PoolConfiguratorMenu.Save m=new PoolConfiguratorMenu.Save();m.fromBytes(buf);
            check(m.window==12&&m.name.equals("Вычисления"));
        }finally{buf.release();}
        check(PoolConfiguratorItem.setPool(a,"")&&PoolConfiguratorItem.pool(a).equals(PoolResources.DEFAULT));
        System.out.println("PASS Pool configurator NBT and packet");
    }
}
