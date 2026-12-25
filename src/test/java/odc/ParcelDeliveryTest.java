package odc;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.*;

/** A drop from a dismantled locker can trigger another locker's onLoad. */
public final class ParcelDeliveryTest {
    private static final BlockPos REMOVED=new BlockPos(0,64,0),ACTIVE=new BlockPos(4,64,0),NEW=new BlockPos(16,64,0);

    private static final class TestWorld extends World {
        int dropped;
        boolean loaded;
        TestWorld(Path root){
            super(new SaveHandlerMP(){@Override public File getWorldDirectory(){return root.toFile();}},
                new WorldInfo(new WorldSettings(0,GameType.SURVIVAL,false,false,WorldType.FLAT),"delivery"),
                new WorldProviderSurface(),new Profiler(),false);
        }
        @Override protected IChunkProvider createChunkProvider(){return null;}
        @Override protected boolean isChunkLoaded(int x,int z,boolean empty){return loaded;}
        @Override public boolean spawnEntity(Entity entity){
            dropped+=((EntityItem)entity).getItem().getCount();
            ParcelDelivery.get(this).placed(NEW);
            return true;
        }
    }

    private static NBTTagCompound locker(BlockPos pos,boolean placed,String key){
        NBTTagCompound row=new NBTTagCompound(),parcel=new NBTTagCompound();
        row.setLong("pos",pos.toLong());
        row.setBoolean("placed",placed);
        parcel.setString("key",key);
        parcel.setLong("due",20);
        NonNullList<ItemStack> goods=ParcelDelivery.empty();
        goods.set(0,new ItemStack(Items.IRON_INGOT,3));
        ItemStackHelper.saveAllItems(parcel,goods);
        NBTTagList pending=new NBTTagList();
        pending.appendTag(parcel);
        row.setTag("pending",pending);
        return row;
    }

    public static void main(String[] args)throws Exception{
        Bootstrap.register();
        Path root=Files.createTempDirectory("odc-parcels-");
        try(EconomyStore store=EconomyStore.open(root.resolve("bank"))){
            UUID center=store.resolveCenter(UUID.randomUUID(),Collections.singleton(EconomyStore.member("rack",UUID.randomUUID())),true);
            if(!store.postSystem(EconomyStoreTest.credit("fund",EconomyStore.Currency.NCOIN,10,center)).ok()
                ||!store.postSystem(EconomyStoreTest.debit("drop",1,center)).ok()
                ||!store.postSystem(EconomyStoreTest.debit("deliver",1,center)).ok())throw new AssertionError("Missing receipts");
            NBTTagList rows=new NBTTagList();
            rows.appendTag(locker(REMOVED,false,"drop"));
            rows.appendTag(locker(ACTIVE,true,"deliver"));
            NBTTagCompound data=new NBTTagCompound();
            data.setTag("lockers",rows);
            StarterKit.commitPlayerData(root.resolve("data/odc-economy/lockers-0.dat"),data,false);
            TestWorld world=new TestWorld(root);
            ParcelDelivery.get(world).deliver(world,20,store);
            if(world.dropped!=0)throw new AssertionError("Dropped into an unloaded chunk");
            world.loaded=true;
            ParcelDelivery.get(world).deliver(world,40,store);
            TestWorld reloaded=new TestWorld(root);
            reloaded.loaded=true;
            ParcelDelivery index=ParcelDelivery.get(reloaded);
            index.deliver(reloaded,60,store);
            if(world.dropped!=3||reloaded.dropped!=0||index.items(NEW)==null||index.items(ACTIVE).get(0).getCount()!=3)
                throw new AssertionError("Expected one drop, one intact delivery and the newly loaded locker after reload");
            System.out.println("ParcelDeliveryTest OK");
        }finally{EconomyStoreTest.cleanup(root);}
    }
}
