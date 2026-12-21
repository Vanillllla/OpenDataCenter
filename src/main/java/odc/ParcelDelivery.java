package odc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** One server-side index per dimension. Orders and collected inventory share a
 * single snapshot so chunk unloading cannot separate a parcel from its receipt. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ParcelDelivery {
    static final int SIZE=54, RANGE=512;
    private static final Map<World,ParcelDelivery> worlds=new WeakHashMap<>();
    private final Map<BlockPos,Locker> lockers=new LinkedHashMap<>();
    private final Path file;
    private long next=Long.MAX_VALUE;
    private boolean dirty;

    static NonNullList<ItemStack> empty(){return NonNullList.withSize(SIZE,ItemStack.EMPTY);}

    private static final class Parcel {
        final String key;
        final long due;
        final NonNullList<ItemStack> items=NonNullList.create();
        Parcel(String key,long due,List<ItemStack> goods){
            this.key=key;this.due=due;
            for(ItemStack item:goods)if(!item.isEmpty())items.add(item.copy());
        }
        boolean insert(List<ItemStack> slots){
            for(ItemStack item:items){
                ItemStack rest=item.copy();
                OdnsDeliveryInventory.insert(slots,64,rest);
                if(!rest.isEmpty())return false;
            }
            return true;
        }
    }
    private static final class Locker {
        boolean placed;
        final NonNullList<ItemStack> ready=empty();
        final List<Parcel> pending=new ArrayList<>();
        List<ItemStack> snapshot(){
            List<ItemStack> copy=new ArrayList<>(SIZE);
            for(ItemStack stack:ready)copy.add(stack.copy());
            return copy;
        }
    }

    private ParcelDelivery(World world)throws IOException{
        file=world.getSaveHandler().getWorldDirectory().toPath().resolve("data/odc-economy/lockers-"+world.provider.getDimension()+".dat");
        if(Files.notExists(file))return;
        try(InputStream input=Files.newInputStream(file)){
            NBTTagList rows=CompressedStreamTools.readCompressed(input).getTagList("lockers",10);
            for(int i=0;i<rows.tagCount();i++){
                NBTTagCompound row=rows.getCompoundTagAt(i);
                Locker locker=new Locker();
                locker.placed=row.getBoolean("placed");
                ItemStackHelper.loadAllItems(row,locker.ready);
                NBTTagList parcels=row.getTagList("pending",10);
                for(int n=0;n<parcels.tagCount();n++){
                    NBTTagCompound tag=parcels.getCompoundTagAt(n);
                    NonNullList<ItemStack> goods=empty();
                    ItemStackHelper.loadAllItems(tag,goods);
                    Parcel parcel=new Parcel(tag.getString("key"),tag.getLong("due"),goods);
                    locker.pending.add(parcel);
                    next=Math.min(next,parcel.due);
                }
                lockers.put(BlockPos.fromLong(row.getLong("pos")),locker);
            }
        }
    }
    private void save()throws IOException{
        if(!dirty)return;
        NBTTagCompound data=new NBTTagCompound();
        NBTTagList rows=new NBTTagList();
        lockers.forEach((pos,locker)->{
            NBTTagCompound row=new NBTTagCompound();
            row.setLong("pos",pos.toLong());row.setBoolean("placed",locker.placed);
            ItemStackHelper.saveAllItems(row,locker.ready);
            NBTTagList parcels=new NBTTagList();
            for(Parcel parcel:locker.pending){
                NBTTagCompound tag=new NBTTagCompound();
                tag.setString("key",parcel.key);tag.setLong("due",parcel.due);
                ItemStackHelper.saveAllItems(tag,parcel.items);
                parcels.appendTag(tag);
            }
            row.setTag("pending",parcels);rows.appendTag(row);
        });
        data.setTag("lockers",rows);
        StarterKit.commitPlayerData(file,data,false);
        dirty=false;
    }
    static ParcelDelivery get(World world){
        if(world.isRemote)throw new IllegalStateException("Server lockers only");
        return worlds.computeIfAbsent(world,w->{
            try{return new ParcelDelivery(w);}
            catch(IOException ex){throw new IllegalStateException("Cannot read parcel lockers",ex);}
        });
    }
    void placed(BlockPos pos){
        Locker locker=lockers.computeIfAbsent(pos.toImmutable(),p->new Locker());
        if(!locker.placed){locker.placed=true;dirty=true;}
    }
    void removed(World world,BlockPos pos){
        Locker locker=lockers.get(pos);
        if(locker==null||!locker.placed)return;
        locker.placed=false;
        for(ItemStack stack:locker.ready)if(!stack.isEmpty())
            InventoryHelper.spawnItemStack(world,pos.getX(),pos.getY(),pos.getZ(),stack);
        locker.ready.clear();
        // Keep the address until all paid orders arrive, even if the cabinet was dismantled.
        if(locker.pending.isEmpty())lockers.remove(pos);
        dirty=true;
    }
    NonNullList<ItemStack> items(BlockPos pos){
        Locker locker=lockers.get(pos);
        return locker==null||!locker.placed?null:locker.ready;
    }
    void changed(){dirty=true;}

    BlockPos nearest(EntityPlayer player){
        BlockPos origin=player.getPosition(),best=null;
        double distance=RANGE*RANGE;
        for(Map.Entry<BlockPos,Locker> entry:lockers.entrySet()){
            if(!entry.getValue().placed)continue;
            BlockPos pos=entry.getKey();
            double d=origin.distanceSq(pos);
            if(d<distance||d==distance&&(best==null||pos.compareTo(best)<0)){best=pos;distance=d;}
        }
        return best;
    }

    private static boolean paid(EconomyStore store,Parcel parcel){
        EconomyStore.Receipt receipt=store.receipt(parcel.key);
        return receipt!=null&&receipt.ok();
    }
    /** Called on the server thread immediately before the debit. The market
     * receipt commits the reservation. A failed/interrupted debit issues nothing. */
    static String reserve(EntityPlayer player,EconomyStore store,String key,List<ItemStack> goods)throws IOException{
        World world=player.world;
        ParcelDelivery index=get(world);
        BlockPos pos=index.nearest(player);
        while(pos!=null&&!ParcelLockerBlock.complete(world,pos)){
            index.removed(world,pos);
            pos=index.nearest(player);
        }
        if(pos==null)return "no_locker";
        Locker locker=index.lockers.get(pos);
        if(locker.pending.removeIf(parcel->!paid(store,parcel)))index.dirty=true;
        List<ItemStack> slots=locker.snapshot();
        for(Parcel parcel:locker.pending)if(!parcel.insert(slots))return "locker_full";
        Parcel parcel=new Parcel(key,world.getTotalWorldTime()+20L*ODC.deliverySeconds,goods);
        if(parcel.items.isEmpty()||!parcel.insert(slots))return "locker_full";
        locker.pending.add(parcel);
        index.dirty=true;
        try{index.save();}
        catch(IOException|RuntimeException ex){locker.pending.remove(parcel);throw ex;}
        index.next=Math.min(index.next,parcel.due);
        return null;
    }
    private void deliver(World world,long now)throws IOException{
        EconomyStore store=EconomyAccess.get(world);
        long wake=Long.MAX_VALUE;
        Iterator<Map.Entry<BlockPos,Locker>> entries=lockers.entrySet().iterator();
        while(entries.hasNext()){
            Map.Entry<BlockPos,Locker> entry=entries.next();
            BlockPos pos=entry.getKey();
            Locker locker=entry.getValue();
            Iterator<Parcel> parcels=locker.pending.iterator();
            while(parcels.hasNext()){
                Parcel parcel=parcels.next();
                if(now<parcel.due){wake=Math.min(wake,parcel.due);continue;}
                if(paid(store,parcel)){
                    if(locker.placed){
                        List<ItemStack> slots=locker.snapshot();
                        if(!parcel.insert(slots)){wake=Math.min(wake,now+20);continue;}
                        OdnsDeliveryInventory.applyStaged(locker.ready,slots);
                    }else{
                        if(!world.isBlockLoaded(pos)){wake=Math.min(wake,now+20);continue;}
                        for(ItemStack stack:parcel.items)InventoryHelper.spawnItemStack(world,pos.getX(),pos.getY(),pos.getZ(),stack);
                    }
                }
                parcels.remove();dirty=true;
            }
            if(!locker.placed&&locker.pending.isEmpty())entries.remove();
        }
        next=wake;
        save();
    }
    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent event){
        World world=event.world;
        if(world.isRemote||event.phase!=TickEvent.Phase.END)return;
        ParcelDelivery index=worlds.get(world);
        if(index==null||world.getTotalWorldTime()<index.next)return;
        try{index.deliver(world,world.getTotalWorldTime());}
        catch(IOException ex){
            index.next=world.getTotalWorldTime()+20;
            System.err.println("[ODC] Parcel delivery delayed: "+ex);
        }
    }
    private static void flush(World world){
        if(world.isRemote)return;
        ParcelDelivery index=worlds.get(world);
        if(index!=null)try{index.save();}
        catch(IOException ex){System.err.println("[ODC] Cannot save parcel lockers: "+ex);}
    }
    @SubscribeEvent public static void load(WorldEvent.Load event){if(!event.getWorld().isRemote)get(event.getWorld());}
    @SubscribeEvent public static void save(WorldEvent.Save event){flush(event.getWorld());}
    @SubscribeEvent public static void unload(WorldEvent.Unload event){
        if(!event.getWorld().isRemote){flush(event.getWorld());worlds.remove(event.getWorld());}
    }
}
