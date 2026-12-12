package odc;

import java.util.EnumSet;
import net.minecraft.item.ItemStack;
import static odc.RepairCatalog.*;

/** A display projection, never used to run a damaged or incomplete device. */
final class RepairMetrics {
    final Part base,model;
    final int installedGB,availableGB,checked,count,lostDies;
    final boolean broken,open,incomplete;
    final EnumSet<Element> unavailable=EnumSet.noneOf(Element.class);
    String memory="";

    RepairMetrics(ItemStack stack){
        base=Hardware.part(stack.getItem());
        model=RepairState.effective(stack,base);
        broken=HardwareDamage.broken(stack);
        open=RepairState.open(stack);
        incomplete=RepairState.incomplete(stack);
        checked=RepairState.checks(stack,base);
        Layout layout=RepairCatalog.current().template(base);
        count=layout.positions.size();
        long installed=0,available=0;
        int dies=0;
        for(Position p:layout.positions){
            Spare spare=RepairState.installed(stack,p);
            if(p.element==Element.VRAM||p.element==Element.DRAM)memory=p.factory.family;
            if(spare!=null)installed+=spare.mib;
            if(spare==null||RepairState.visible(stack,p)!=0){
                unavailable.add(p.element);
                if(p.element==Element.GPU_DIE)dies++;
            }
            else available+=spare.mib;
        }
        lostDies=Math.min(dies,model.chips);
        installedGB=capacity(layout,installed);
        availableGB=capacity(layout,available);
    }

    private int capacity(Layout layout,long mib){
        // Keep the same rounding per accelerator as RepairState.effective and ServerSpec.vram.
        return (layout.factoryMiB==0?base.gb:(int)(base.gb*mib/layout.factoryMiB))*Math.max(1,base.chips);
    }
    boolean lost(Element... types){
        for(Element type:types)if(unavailable.contains(type))return true;
        return false;
    }
}
