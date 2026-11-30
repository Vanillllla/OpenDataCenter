package odc;

import java.nio.file.*;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class CryptoKeyNBTTest {
    static void check(boolean b){if(!b)throw new AssertionError("Crypto Key NBT");}
    public static void main(String[] args)throws Exception{
        Bootstrap.register();
        Path p=Files.createTempDirectory("odc-crypto-nbt-");
        try(EconomyStore store=EconomyStore.open(p)){
            ItemStack blank=new ItemStack(Hardware.CRYPTO_KEY);
            check(CryptoKeyAccess.state(blank)==CryptoKeyAccess.State.EMPTY);
            check(CryptoKeyAccess.prepareTrusted(blank)==CryptoKeyAccess.State.PENDING);
            ItemStack pending=blank.copy();
            EconomyStore.Account a=CryptoKeyAccess.initializeTrusted(store,blank);
            check(a!=null&&a.kc==0&&CryptoKeyAccess.state(blank)==CryptoKeyAccess.State.ACTIVE);
            check(CryptoKeyAccess.initializeTrusted(store,pending).id.equals(a.id));
            check(CryptoKeyAccess.authenticateTrusted(store,blank.copy()).id.equals(a.id));
            ItemStack corrupt=blank.copy();corrupt.getTagCompound().getCompoundTag("ODCCrypto").removeTag("Secret");
            check(CryptoKeyAccess.state(corrupt)==CryptoKeyAccess.State.INVALID);
            check(CryptoKeyAccess.prepareTrusted(corrupt)==CryptoKeyAccess.State.INVALID);
            check(CryptoKeyAccess.initializeTrusted(store,corrupt)==null);
            check(store.accountCount()==1);
            ItemStack bad=new ItemStack(Hardware.CRYPTO_KEY);bad.setTagCompound(new NBTTagCompound());bad.getTagCompound().setString("ODCCrypto","bad");
            check(CryptoKeyAccess.state(bad)==CryptoKeyAccess.State.INVALID);
            check(CryptoKeyAccess.state(ItemStack.EMPTY)==CryptoKeyAccess.State.INVALID);
        }finally{EconomyStoreTest.cleanup(p);}
        System.out.println("PASS Crypto Key NBT");
    }
}
