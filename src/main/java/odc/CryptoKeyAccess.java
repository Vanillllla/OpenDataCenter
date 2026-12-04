package odc;

import java.io.IOException;
import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Server adapter. Call only with the actual stack in an authorized server-side slot.
 * prepare -> persist pending stack (if possible) -> initialize -> mark inventory dirty.
 * No client request carries credential bytes. No API accepts a public address alone.
 */
final class CryptoKeyAccess {
    private static final String TAG="ODCCrypto";
    private static final int VERSION=1;
    enum State { EMPTY,PENDING,ACTIVE,INVALID }
    private CryptoKeyAccess(){}
    static boolean isKey(ItemStack stack){return stack!=null&&!stack.isEmpty()&&stack.getItem()==Hardware.CRYPTO_KEY&&stack.getCount()==1;}
    static State state(ItemStack stack){
        if(!isKey(stack))return State.INVALID;
        NBTTagCompound root=stack.getTagCompound();
        if(root==null||!root.hasKey(TAG))return State.EMPTY;
        if(!root.hasKey(TAG,10))return State.INVALID;
        NBTTagCompound n=root.getCompoundTag(TAG);
        if(!n.hasKey("Version",3)||n.getInteger("Version")!=VERSION||!n.hasKey("State",1)||!n.hasUniqueId("Wallet")||!n.hasKey("Secret",7))return State.INVALID;
        byte[] secret=n.getByteArray("Secret");
        if(!CryptoCredential.valid(secret)||!CryptoCredential.id(secret).equals(n.getUniqueId("Wallet")))return State.INVALID;
        int s=n.getByte("State");return s==1?State.PENDING:s==2?State.ACTIVE:State.INVALID;
    }
    static UUID publicId(ItemStack stack){State s=state(stack);return s==State.PENDING||s==State.ACTIVE?stack.getTagCompound().getCompoundTag(TAG).getUniqueId("Wallet"):null;}
    private static byte[] secret(ItemStack stack){return stack.getTagCompound().getCompoundTag(TAG).getByteArray("Secret");}
    static State prepare(World world,ItemStack stack)throws IOException{
        EconomyAccess.get(world);return prepareTrusted(stack);
    }
    static State prepareTrusted(ItemStack stack){
        State s=state(stack);if(s!=State.EMPTY)return s;
        byte[] secret=CryptoCredential.generate();NBTTagCompound n=new NBTTagCompound();
        n.setInteger("Version",VERSION);n.setByte("State",(byte)1);n.setUniqueId("Wallet",CryptoCredential.id(secret));n.setByteArray("Secret",secret);
        if(!stack.hasTagCompound())stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound().setTag(TAG,n);return State.PENDING;
    }
    static EconomyStore.Account initialize(World world,ItemStack stack)throws IOException{
        return initializeTrusted(EconomyAccess.get(world),stack);
    }
    static EconomyStore.Account initializeTrusted(EconomyStore store,ItemStack stack)throws IOException{
        State s=state(stack);if(s==State.ACTIVE)return authenticateTrusted(store,stack);
        // Caller must prepare the actual stack first. An invalid or foreign active key is never reset.
        if(s!=State.PENDING)return null;
        EconomyStore.Account a=store.initializeCrypto(secret(stack));
        if(a!=null)stack.getTagCompound().getCompoundTag(TAG).setByte("State",(byte)2);
        return a;
    }
    static EconomyStore.Account authenticate(World world,ItemStack stack)throws IOException{return authenticateTrusted(EconomyAccess.get(world),stack);}
    static EconomyStore.Account authenticateTrusted(EconomyStore store,ItemStack stack){
        return state(stack)==State.ACTIVE?store.authenticateCrypto(publicId(stack),secret(stack)):null;
    }
    /** Caller must check current powered device access and consume a one-use nonce bound to the port. */
    static EconomyStore.Receipt deposit(World world,ItemStack stack,UUID center,UUID owner,UUID nonce,long amount,long tick)throws IOException{
        EconomyStore store=EconomyAccess.get(world);
        if(state(stack)!=State.ACTIVE)return store.depositCryptoShared(center,owner,nonce,null,null,amount,tick);
        return store.depositCryptoShared(center,owner,nonce,publicId(stack),secret(stack),amount,tick);
    }
    static EconomyStore.Receipt exchange(World world,ItemStack stack,UUID bank,UUID player,UUID nonce,boolean buy,long kc,long rate,long period,long tick)throws IOException{
        EconomyStore store=EconomyAccess.get(world);
        if(state(stack)!=State.ACTIVE)return store.exchange(bank,player,null,null,nonce,buy,kc,rate,period,tick);
        return store.exchange(bank,player,publicId(stack),secret(stack),nonce,buy,kc,rate,period,tick);
    }
    static List<EconomyStore.History> history(World world,ItemStack stack,int offset,int count)throws IOException{
        EconomyStore store=EconomyAccess.get(world);
        return state(stack)==State.ACTIVE?store.cryptoHistory(publicId(stack),secret(stack),offset,count):Collections.emptyList();
    }
}
