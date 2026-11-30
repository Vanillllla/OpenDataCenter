package odc;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
public final class CryptoPortTest {
    static void check(boolean b){if(!b)throw new AssertionError("Crypto port");}
    public static void main(String[] args){
        Bootstrap.register();CryptoPort p=new CryptoPort();
        check(!p.present());p.read(new NBTTagCompound());check(!p.present());
        check(!CryptoPort.accepts(ItemStack.EMPTY));check(!CryptoPort.accepts(new ItemStack(net.minecraft.init.Items.STICK)));
        ItemStack key=new ItemStack(Hardware.CRYPTO_KEY);check(CryptoPort.accepts(key));key.setCount(2);check(!CryptoPort.accepts(key));key.setCount(1);
        CryptoKeyAccess.prepareTrusted(key);
        // Forge registry is not initialized by this standalone test, so verify empty and public tag behavior
        // without serializing an unregistered mod item. Actual inventory persistence requires a game test.
        NBTTagCompound tag=new NBTTagCompound();tag.setTag("CryptoUSB",new NBTTagCompound());tag.setBoolean("USBPresent",true);
        NBTTagCompound wire=p.publicTag(tag);check(!wire.hasKey("CryptoUSB"));check(!wire.getBoolean("USBPresent"));
        NBTTagCompound visible=new NBTTagCompound();visible.setBoolean("USBPresent",true);p.read(visible);
        check(p.present()&&p.stack().isEmpty());check(p.publicTag(new NBTTagCompound()).getBoolean("USBPresent"));
        p.read(new NBTTagCompound());check(!p.present());NBTTagCompound saved=new NBTTagCompound();p.write(saved);check(!saved.hasKey("CryptoUSB"));
        System.out.println("PASS CryptoPort: blank legacy state, key type/count and render-only sync");
    }
}
