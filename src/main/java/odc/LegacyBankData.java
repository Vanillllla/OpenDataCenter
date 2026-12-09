package odc;

import java.util.UUID;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/** Reads the original personal balances for one-time imports into EconomyStore. */
public final class LegacyBankData extends WorldSavedData {
    private static final String DATA_NAME="odc_wallets";
    private NBTTagCompound balances=new NBTTagCompound();

    public LegacyBankData(String name){super(name);}

    static LegacyBankData get(World world){
        MapStorage storage=world.getMapStorage();
        LegacyBankData data=(LegacyBankData)storage.getOrLoadData(LegacyBankData.class,DATA_NAME);
        if(data==null){
            data=new LegacyBankData(DATA_NAME);
            storage.setData(DATA_NAME,data);
        }
        return data;
    }

    long legacyRaw(UUID id){return balances.getLong(id.toString());}
    @Override public void readFromNBT(NBTTagCompound n){balances=n.getCompoundTag("Balances");}
    @Override public NBTTagCompound writeToNBT(NBTTagCompound n){n.setTag("Balances",balances);return n;}
}
