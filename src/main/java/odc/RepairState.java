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
    private static final String CHECKED="ODCChecked", OPEN="ODCServiceOpen";
    static final String WEAR="ODCReliability", FACTOR="Retained";
    static final int DAMAGED=1, DEAD=2;
    private RepairState(){}

    private static final String EMPTY="Empty", INSTALLED="Installed";

    /** The sparse slot record doubles as the receipt for wear paid on removal. */
    private static NBTTagCompound position(ItemStack stack,Position p){
        return stack.hasTagCompound()?stack.getTagCompound().getCompoundTag(SLOTS).getCompoundTag(p.id):new NBTTagCompound();
    }
    static boolean vacant(ItemStack stack,Position p){
        return stack.hasTagCompound() && position(stack,p).getBoolean(EMPTY);
    }
    static int missing(ItemStack stack){
        if(!stack.hasTagCompound()||!stack.getTagCompound().hasKey(SLOTS))return 0;
        NBTTagCompound slots=stack.getTagCompound().getCompoundTag(SLOTS);
        int count=0;
        for(String key:slots.getKeySet())if(slots.getCompoundTag(key).getBoolean(EMPTY))count++;
        return count;
    }
    static boolean covered(Part part){
        if(part==null)return false;
        switch(part.kind){
            case GPU:case PSU:case HDD:case SSD:case CPU:return true;
            default:return false;
        }
    }
    static boolean open(ItemStack stack){return stack.hasTagCompound()&&stack.getTagCompound().getBoolean(OPEN);}
    static Result cover(ItemStack stack,boolean opening){
        if(stack.getCount()!=1||!covered(Hardware.part(stack.getItem()))||open(stack)==opening)return Result.LOCKED;
        if(opening){
            if(!stack.hasTagCompound())stack.setTagCompound(new NBTTagCompound());
            stack.getTagCompound().setBoolean(OPEN,true);
            return Result.OPENED;
        }
        if(missing(stack)>0)return Result.INCOMPLETE;
        stack.getTagCompound().removeTag(OPEN);
        if(stack.getTagCompound().isEmpty())stack.setTagCompound(null);
        return Result.CLOSED;
    }
    static boolean incomplete(ItemStack stack){return open(stack)||missing(stack)>0;}
    static boolean emptyBase(ItemStack stack){
        if(!incomplete(stack))return false;
        for(Position p:RepairCatalog.current().layout(Hardware.part(stack.getItem())))
            if(p.element!=Element.BASE && !vacant(stack,p))return false;
        return true;
    }
    static int damage(ItemStack spare){
        if(!spare.hasTagCompound())return 0;
        NBTTagCompound tag=spare.getTagCompound();
        return tag.getBoolean("Destroyed")?DEAD:tag.getBoolean(HardwareDamage.BROKEN)?DAMAGED:0;
    }
    static boolean fits(Position p,ItemStack spare){
        Spare type=Hardware.variant(spare);
        return p.accepts(type) && damage(spare)==0 && (type.sale || spare.hasTagCompound()
            && p.model.equals(spare.getTagCompound().getString("Donor")));
    }
    static Spare installed(ItemStack item,Position p){
        if(!item.hasTagCompound()||!item.getTagCompound().hasKey(SLOTS))return p.factory;
        NBTTagCompound slot=position(item,p);
        if(slot.getBoolean(EMPTY))return null;
        String id=slot.getCompoundTag(INSTALLED).getString("id");
        Spare variant=id.startsWith("odc:")?SPARES.get(id.substring(4)):null;
        // Pre-0.8.6.2 generic replacements were always factory-equivalent.
        return p.accepts(variant)?variant:p.factory;
    }
    static Part effective(ItemStack stack,Part base){
        if(!stack.hasTagCompound()||!stack.getTagCompound().hasKey(SLOTS))return base;
        Layout layout=RepairCatalog.current().template(base);
        long current=layout.factoryMiB;
        int grade=0;
        // Only visit deltas. The resulting immutable Part is shared by all equivalent builds.
        for(String id:stack.getTagCompound().getCompoundTag(SLOTS).getKeySet()){
            Position p=layout.addresses.get(id);
            if(p==null)continue;
            Spare spare=installed(stack,p);
            if(spare==null)continue; // Other installed upgrades still matter on a partially stripped device.
            current+=spare.mib-p.factory.mib;
            grade+=spare.grade;
        }
        int gb=layout.factoryMiB==0?base.gb:(int)Math.min(131071,base.gb*current/layout.factoryMiB);
        return Part.at(Part.variant(base,gb,grade));
    }
    private static void wear(NBTTagCompound tag,Random random){
        NBTTagCompound state=tag.getCompoundTag(WEAR);
        double k=RepairCatalog.current().retain(random);
        state.setDouble(FACTOR,Math.max(Double.MIN_NORMAL,factor(state)*k));
        if(!state.hasUniqueId("Instance"))state.setUniqueId("Instance",UUID.randomUUID());
        long lifetime=state.getLong("Lifetime"),used=state.getLong("Used");
        if(lifetime>used && !tag.getBoolean(HardwareDamage.BROKEN))
            state.setLong("Lifetime",used+Math.max(1L,(long)((lifetime-used)*k)));
        tag.setTag(WEAR,state);
    }
    private static void put(NBTTagCompound tag,Position p,NBTTagCompound record){
        NBTTagCompound slots=tag.getCompoundTag(SLOTS);
        if(record.isEmpty())slots.removeTag(p.id);
        else slots.setTag(p.id,record);
        if(slots.isEmpty())tag.removeTag(SLOTS);else tag.setTag(SLOTS,slots);
    }
    private static void installOne(NBTTagCompound tag,Position p,ItemStack spare){
        NBTTagCompound record=new NBTTagCompound();
        if(Hardware.variant(spare)!=p.factory || spare.hasTagCompound()){
            ItemStack one=spare.copy();
            one.setCount(1);
            record.setTag(INSTALLED,one.writeToNBT(new NBTTagCompound()));
        }
        put(tag,p,record);
        spare.shrink(1);
    }
    static ItemStack remove(ItemStack stack,Position p,Random random){
        Part model=Hardware.part(stack.getItem());
        if(stack.getCount()!=1||model==null||!p.model.equals(model.id)||p.element==Element.BASE||vacant(stack,p))
            return ItemStack.EMPTY;
        begin(stack,random);
        NBTTagCompound tag=stack.hasTagCompound()?stack.getTagCompound():new NBTTagCompound();
        NBTTagCompound faults=tag.getCompoundTag(FAULTS),record=position(stack,p);
        Spare actual=installed(stack,p);
        ItemStack result=new ItemStack(Hardware.REPAIR_ITEMS.get(actual.id));
        if(record.hasKey(INSTALLED)){
            ItemStack saved=new ItemStack(record.getCompoundTag(INSTALLED));
            if(Hardware.variant(saved)==actual)result=saved;
        }
        result.setCount(1);
        int damage=faults.getByte(p.id);
        if(!actual.sale || damage!=0){
            NBTTagCompound state=result.hasTagCompound()?result.getTagCompound():new NBTTagCompound();
            if(!actual.sale)state.setString("Donor",model.id);
            if(record.hasUniqueId("Attempt"))state.setBoolean("Reflowed",true);
            if(damage!=0)state.setBoolean(HardwareDamage.BROKEN,true);
            if(damage==DEAD)state.setBoolean("Destroyed",true);
            result.setTagCompound(state);
        }
        faults.removeTag(p.id);
        NBTTagCompound empty=new NBTTagCompound();
        empty.setBoolean(EMPTY,true);
        put(tag,p,empty);
        wear(tag,random);
        stack.setTagCompound(tag);
        return result;
    }
    static Result install(ItemStack stack,Position p,ItemStack spare){
        Part model=Hardware.part(stack.getItem());
        if(stack.getCount()!=1||model==null||!p.model.equals(model.id)||!vacant(stack,p))return Result.LOCKED;
        if(!fits(p,spare))return Result.SPARE;
        installOne(stack.getTagCompound(),p,spare);
        return settle(stack);
    }
    private static Result settle(ItemStack stack){
        NBTTagCompound tag=stack.getTagCompound();
        if(missing(stack)>0)return Result.INCOMPLETE;
        if(!tag.getCompoundTag(FAULTS).isEmpty())return Result.PARTIAL;
        if(!HardwareDamage.broken(stack))return open(stack)?Result.REASSEMBLE:Result.READY;
        tag.removeTag(FAULTS);
        tag.removeTag(KNOWN);
        tag.removeTag(CHECKED);
        tag.removeTag(HardwareDamage.BROKEN);
        tag.removeTag("ODCFailureReason");
        NBTTagCompound state=tag.getCompoundTag(WEAR);
        state.removeTag("Lifetime");
        state.removeTag("Used");
        state.removeTag("Failure");
        state.setUniqueId("Instance",UUID.randomUUID());
        return open(stack)?Result.REASSEMBLE:Result.READY;
    }

    static boolean known(ItemStack stack){
        return stack.hasTagCompound() && stack.getTagCompound().getBoolean(KNOWN);
    }
    static boolean checked(ItemStack stack,Position pos){
        return known(stack)||stack.hasTagCompound()&&(stack.getTagCompound().getLong(CHECKED)&pos.bit)!=0;
    }
    static int checks(ItemStack stack,Part model){
        return known(stack)?RepairCatalog.current().layout(model).size():
            stack.hasTagCompound()?Long.bitCount(stack.getTagCompound().getLong(CHECKED)):0;
    }
    static int visible(ItemStack stack,Position pos){
        return checked(stack,pos)?stack.getTagCompound().getCompoundTag(FAULTS).getByte(pos.id):0;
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
        tag.removeTag(CHECKED);
        // Also distinguish otherwise stackable legacy thermal failures on the client.
        NBTTagCompound wear=tag.getCompoundTag(WEAR);
        if(!wear.hasUniqueId("Instance"))wear.setUniqueId("Instance",UUID.randomUUID());
        tag.setTag(WEAR,wear);
    }

    static boolean attempted(ItemStack stack,Position pos){
        if(pos.element.tool!=Tool.HEATER||!stack.hasTagCompound())return false;
        NBTTagCompound slot=position(stack,pos);
        return slot.hasUniqueId("Attempt")||slot.getCompoundTag(INSTALLED).getCompoundTag("tag").getBoolean("Reflowed");
    }
    static boolean locked(ItemStack stack,Position pos){
        return stack.getTagCompound().getCompoundTag(FAULTS).getByte(pos.id)==DEAD||attempted(stack,pos);
    }

    static Result diagnose(ItemStack stack,Position p){
        Part part=Hardware.part(stack.getItem());
        if(!HardwareDamage.broken(stack)||stack.getCount()!=1)return Result.BROKEN_ONLY;
        NBTTagCompound tag=stack.getTagCompound();
        if(!tag.hasKey(FAULTS)||vacant(stack,p)||!p.model.equals(part.id))return Result.LOCKED;
        if(!known(stack)){
            long bits=tag.getLong(CHECKED)|p.bit;
            tag.setLong(CHECKED,bits);
            if(Long.bitCount(bits)==RepairCatalog.current().layout(part).size()){
                tag.setBoolean(KNOWN,true);
                tag.removeTag(CHECKED);
            }
        }
        int value=visible(stack,p);
        return value==DEAD?Result.DESTROYED:value==DAMAGED?Result.FAULT:Result.GOOD;
    }

    static double factor(NBTTagCompound wear){
        double value=wear.getDouble(FACTOR);
        return value>0 && value<=1?value:1;
    }

    enum Result { IDLE, TOOL, SPARE, BROKEN_ONLY, LOCKED, GOOD, FAULT, DESTROYED, PARTIAL, READY, FAILED,
        CANCELLED, NO_ROOM, REMOVED, INCOMPLETE, STRIP, OPENED, CLOSED, REASSEMBLE, COVERED, SOUND, EMPTY, INCOMPATIBLE }

    /** The caller owns a validated stack and consumes one spare only on a committed replacement. */
    static Result finish(ItemStack stack,Position p,ItemStack spare,Random random){
        if(!HardwareDamage.broken(stack) || stack.getCount()!=1)return Result.BROKEN_ONLY;
        NBTTagCompound tag=stack.getTagCompound(), faults=tag.getCompoundTag(FAULTS);
        if(!p.model.equals(Hardware.part(stack.getItem()).id)||vacant(stack,p)||faults.isEmpty()||p.element.tool==null||locked(stack,p))return Result.LOCKED;
        if(p.element==Element.BASE&&!emptyBase(stack))return Result.STRIP;
        if(checked(stack,p) && !faults.hasKey(p.id))return Result.LOCKED;
        NBTTagCompound position=position(stack,p);
        RepairCatalog balance=RepairCatalog.current();
        if(p.element.replaceable()){
            if(!fits(p,spare))return Result.SPARE;
            installOne(tag,p,spare);
        }else if(p.element.tool==Tool.HEATER){
            boolean success=balance.recovered(p.element,random);
            position.setUniqueId("Attempt",tag.getCompoundTag(WEAR).getUniqueId("Instance"));
            position.setBoolean("Recovered",success);
            if(!success)faults.setByte(p.id,(byte)DEAD);
            put(tag,p,position);
        }
        if(faults.getByte(p.id)==DEAD){
            diagnose(stack,p);
            return Result.FAILED;
        }
        faults.removeTag(p.id);
        wear(tag,random);
        return settle(stack);
    }

    /** Strip private data from inventory packets, including parts inside a chassis. */
    static NBTTagCompound share(ItemStack stack){
        NBTTagCompound tag=stack.getTagCompound();
        if(tag==null || !(tag.hasKey(WEAR)||tag.hasKey(FAULTS)||tag.hasKey("Hardware")))return tag;
        NBTTagCompound copy=tag.copy();
        redact(copy,Hardware.part(stack.getItem()));
        return copy;
    }
    static void redactInventory(NBTTagCompound inventory){
        NBTTagList items=inventory.getTagList("Items",10);
        for(int i=0;i<items.tagCount();i++){
            NBTTagCompound item=items.getCompoundTagAt(i);
            if(!item.hasKey("tag"))continue;
            NBTTagCompound copy=item.getCompoundTag("tag").copy();
            redact(copy,copy.hasKey(CHECKED)?Part.byId(item.getString("id")):null);
            item.setTag("tag",copy);
        }
    }
    private static void redact(NBTTagCompound tag,Part model){
        if(!tag.getBoolean(KNOWN)){
            long mask=tag.getLong(CHECKED);
            NBTTagCompound faults=tag.getCompoundTag(FAULTS),report=new NBTTagCompound();
            if(mask!=0&&model!=null)for(Position p:RepairCatalog.current().layout(model))
                if((mask&p.bit)!=0&&faults.hasKey(p.id))report.setByte(p.id,faults.getByte(p.id));
            if(report.isEmpty())tag.removeTag(FAULTS);else tag.setTag(FAULTS,report);
        }
        NBTTagCompound wear=tag.getCompoundTag(WEAR);
        wear.removeTag("Lifetime");
        wear.removeTag("Used");
        if(tag.hasKey("Hardware"))redactInventory(tag.getCompoundTag("Hardware"));
    }
}
