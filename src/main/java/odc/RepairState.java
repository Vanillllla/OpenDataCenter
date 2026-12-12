package odc;

import java.util.Random;
import java.util.UUID;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import static odc.RepairCatalog.*;

/** Sparse position overrides. Absent positions use the factory element from the catalog. */
final class RepairState {
    private static final String FAULTS="ODCDefects", KNOWN="ODCDiagnosed", SLOTS="ODCPositions";
    static final String WEAR="ODCReliability", FACTOR="Retained";
    static final int DAMAGED=1, DEAD=2;
    private RepairState(){}

    static boolean known(ItemStack stack){
        return stack.hasTagCompound() && stack.getTagCompound().getBoolean(KNOWN);
    }
    static int visible(ItemStack stack,Position pos){
        return known(stack)?stack.getTagCompound().getCompoundTag(FAULTS).getByte(pos.id):0;
    }

    /** Called only by the server, after validating the requested operation. */
    static void begin(ItemStack stack,Random random){
        if(!HardwareDamage.broken(stack) || stack.getCount()!=1)return;
        NBTTagCompound tag=stack.getTagCompound();
        if(tag.hasKey(FAULTS))return;
        NBTTagCompound faults=new NBTTagCompound();
        RepairCatalog catalog=RepairCatalog.current();
        for(Position p:catalog.draw(Hardware.part(stack.getItem()),random))
            faults.setByte(p.id,(byte)(catalog.destroyed(p.element,random)?DEAD:DAMAGED));
        tag.setTag(FAULTS,faults);
        tag.removeTag(KNOWN);
        // Also distinguish otherwise stackable legacy thermal failures on the client.
        NBTTagCompound wear=tag.getCompoundTag(WEAR);
        if(!wear.hasUniqueId("Instance"))wear.setUniqueId("Instance",UUID.randomUUID());
        tag.setTag(WEAR,wear);
    }

    static boolean locked(ItemStack stack,Position pos){
        NBTTagCompound tag=stack.getTagCompound();
        if(tag.getCompoundTag(FAULTS).getByte(pos.id)==DEAD)return true;
        if(pos.element.tool!=Tool.HEATER)return false;
        NBTTagCompound position=tag.getCompoundTag(SLOTS).getCompoundTag(pos.id);
        return position.hasUniqueId("Attempt") && position.getUniqueId("Attempt").equals(tag.getCompoundTag(WEAR).getUniqueId("Instance"));
    }

    static void diagnose(ItemStack stack){stack.getTagCompound().setBoolean(KNOWN,true);}

    static double factor(NBTTagCompound wear){
        double value=wear.getDouble(FACTOR);
        return value>0 && value<=1?value:1;
    }

    enum Result { IDLE, TOOL, SPARE, BROKEN_ONLY, LOCKED, DIAGNOSED, PARTIAL, READY, FAILED, MISS, CANCELLED }

    /** The caller owns a validated stack and consumes one spare only on a committed replacement. */
    static Result finish(ItemStack stack,Position p,ItemStack spare,Random random){
        if(!HardwareDamage.broken(stack) || stack.getCount()!=1)return Result.BROKEN_ONLY;
        NBTTagCompound tag=stack.getTagCompound(), faults=tag.getCompoundTag(FAULTS);
        if(faults.isEmpty() || p.element.tool==null || locked(stack,p))return Result.LOCKED;
        if(known(stack) && !faults.hasKey(p.id))return Result.LOCKED;
        NBTTagCompound slots=tag.getCompoundTag(SLOTS), position=slots.getCompoundTag(p.id);
        RepairCatalog balance=RepairCatalog.current();
        if(p.element.replaceable()){
            if(!p.accepts(Hardware.spare(spare)))return Result.SPARE;
            ItemStack installed=spare.copy();
            installed.setCount(1);
            position.setTag("Installed",installed.writeToNBT(new NBTTagCompound()));
            spare.shrink(1);
        }else if(p.element.tool==Tool.HEATER){
            boolean success=balance.recovered(p.element,random);
            position.setUniqueId("Attempt",tag.getCompoundTag(WEAR).getUniqueId("Instance"));
            position.setBoolean("Recovered",success);
            if(!success)faults.setByte(p.id,(byte)DEAD);
        }
        if(!position.isEmpty()){
            slots.setTag(p.id,position);
            tag.setTag(SLOTS,slots);
        }
        if(faults.getByte(p.id)==DEAD)return Result.FAILED;
        faults.removeTag(p.id);
        NBTTagCompound wear=tag.getCompoundTag(WEAR);
        wear.setDouble(FACTOR,Math.max(Double.MIN_NORMAL,factor(wear)*balance.retain(random)));
        tag.setTag(WEAR,wear);
        if(!faults.isEmpty())return Result.PARTIAL;
        tag.removeTag(FAULTS);
        tag.removeTag(KNOWN);
        tag.removeTag(HardwareDamage.BROKEN);
        tag.removeTag("ODCFailureReason");
        wear.removeTag("Lifetime");
        wear.removeTag("Used");
        wear.removeTag("Failure");
        // A new operating cycle must not accept checkpoints from the previous one.
        wear.setUniqueId("Instance",UUID.randomUUID());
        return Result.READY;
    }

    /** Strip private data from inventory packets, including parts inside a chassis. */
    static NBTTagCompound share(ItemStack stack){
        NBTTagCompound tag=stack.getTagCompound();
        if(tag==null || !(tag.hasKey(WEAR)||tag.hasKey(FAULTS)||tag.hasKey("Hardware")))return tag;
        NBTTagCompound copy=tag.copy();
        redact(copy);
        return copy;
    }
    static void redactInventory(NBTTagCompound inventory){
        NBTTagList items=inventory.getTagList("Items",10);
        for(int i=0;i<items.tagCount();i++){
            NBTTagCompound item=items.getCompoundTagAt(i);
            if(!item.hasKey("tag"))continue;
            NBTTagCompound copy=item.getCompoundTag("tag").copy();
            redact(copy);
            item.setTag("tag",copy);
        }
    }
    private static void redact(NBTTagCompound tag){
        if(!tag.getBoolean(KNOWN))tag.removeTag(FAULTS);
        NBTTagCompound wear=tag.getCompoundTag(WEAR);
        wear.removeTag("Lifetime");
        wear.removeTag("Used");
        if(tag.hasKey("Hardware"))redactInventory(tag.getCompoundTag("Hardware"));
    }
}
