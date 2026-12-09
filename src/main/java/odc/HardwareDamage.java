package odc;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.NonNullList;
import odc.api.FailureReason;

/** A broken part remains the same registry item and model, with its own NBT.
 * No replacement item is spawned, no physical slot or binding index changes. */
final class HardwareDamage {
    static final String BROKEN="ODCBroken",FAULT="ThermalFault",TEMPS="ThermalTemperatures";
    private HardwareDamage(){}
    static boolean broken(ItemStack part){
        Part model=Hardware.part(part.getItem());
        return !part.isEmpty()&&model!=null&&part.hasTagCompound()&&part.getTagCompound().getBoolean(BROKEN)
            &&(model.electronic()||FailureReason.NATURAL_WEAR.name().equals(part.getTagCompound().getString("ODCFailureReason")));
    }
    static FailureReason reason(ItemStack part){
        if(!broken(part))return null;
        return FailureReason.NATURAL_WEAR.name().equals(part.getTagCompound().getString("ODCFailureReason"))
            ?FailureReason.NATURAL_WEAR:FailureReason.OVERHEATING;
    }
    static boolean mark(ItemStack part){return mark(part,FailureReason.OVERHEATING);}
    static boolean mark(ItemStack part,FailureReason reason){
        Part model=Hardware.part(part.getItem());
        if(part.isEmpty()||model==null||broken(part)||(reason==FailureReason.OVERHEATING&&!model.electronic()))return false;
        NBTTagCompound tag=part.hasTagCompound()?part.getTagCompound():new NBTTagCompound();
        tag.setString("ODCFailureReason",reason.name());
        tag.setBoolean(BROKEN,true);part.setTagCompound(tag);return true;
    }
    static long natural(NonNullList<ItemStack> parts){
        long bits=0;for(int i=0;i<parts.size();i++)if(reason(parts.get(i))==FailureReason.NATURAL_WEAR)bits|=1L<<i;return bits;
    }
    static long mask(NonNullList<ItemStack> parts){
        long bits=0;for(int i=0;i<parts.size();i++)if(broken(parts.get(i)))bits|=1L<<i;return bits;
    }
    static long mask(ItemStack chassis){return mask(Hardware.parts(chassis));}
    static int fault(ItemStack item){
        if(!item.hasTagCompound())return 0;
        int f=item.getTagCompound().getInteger(FAULT);
        return f==ComputeEngine.OVERHEAT||f==ComputeEngine.HARDWARE_FAILURE?f:0;
    }
    static void latch(ItemStack item,int reason){
        NBTTagCompound n=item.hasTagCompound()?item.getTagCompound():new NBTTagCompound();
        if(reason==0)n.removeTag(FAULT);else n.setInteger(FAULT,reason);
        item.setTagCompound(n);
    }
    static void checkpoint(ItemStack item,ThermalEngine.State state){
        NBTTagCompound n=item.hasTagCompound()?item.getTagCompound():new NBTTagCompound();
        n.setIntArray(TEMPS,state.snapshot());item.setTagCompound(n);
    }
    static void restore(ItemStack item,ThermalEngine.State state){
        if(item.hasTagCompound())state.restore(item.getTagCompound().getIntArray(TEMPS),Infrastructure.current().thermal.ambient);
    }
}
