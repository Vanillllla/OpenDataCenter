package odc;

import java.util.Arrays;
import java.util.Objects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Client-only view; retains no TileEntity, world, ItemStack or thermal data. */
final class RackVisualSnapshot {
    static final class Module {
        final int units,tier,ports,psuSlots,psuMask;
        final boolean liquid;
        final String panel;
        Module(int units,int tier,int ports,int psuSlots,int psuMask,boolean liquid,String panel){
            this.units=units;this.tier=tier;this.ports=ports;this.psuSlots=psuSlots;this.psuMask=psuMask;this.liquid=liquid;this.panel=panel;
        }
        @Override public boolean equals(Object other){
            if(!(other instanceof Module))return false;Module m=(Module)other;
            return units==m.units&&tier==m.tier&&ports==m.ports&&psuSlots==m.psuSlots&&psuMask==m.psuMask&&liquid==m.liquid&&Objects.equals(panel,m.panel);
        }
        @Override public int hashCode(){return Objects.hash(units,tier,ports,psuSlots,psuMask,liquid,panel);}
    }
    static final class Geometry {
        final int capacity,height;
        final boolean manifold;
        private final Module[] modules;
        private final int[] ports,tiers;
        private final int hash;
        Geometry(int capacity,int height,boolean manifold,Module[] modules,int[] ports,int[] tiers){
            this.capacity=capacity;this.height=height;this.manifold=manifold;this.modules=modules.clone();this.ports=ports.clone();this.tiers=tiers.clone();
            hash=Objects.hash(capacity,height,manifold,Arrays.hashCode(this.modules),Arrays.hashCode(this.ports),Arrays.hashCode(this.tiers));
        }
        Module module(int i){return modules[i];}
        int bay(int p){return ports[p]-1;}
        int tier(int p){return tiers[p];}
        boolean connected(int p){int b=bay(p);return b>=0&&b<capacity&&modules[b]!=null&&modules[b].tier==0;}
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other){
            if(this==other)return true;if(!(other instanceof Geometry))return false;Geometry g=(Geometry)other;
            return capacity==g.capacity&&height==g.height&&manifold==g.manifold&&Arrays.equals(modules,g.modules)&&Arrays.equals(ports,g.ports)&&Arrays.equals(tiers,g.tiers);
        }
    }
    final Geometry geometry;
    final int errors;
    private RackVisualSnapshot(Geometry g,int errors){geometry=g;this.errors=errors;}
    /** A slot key includes only hardware and damage; temperatures and server UUIDs do not matter. */
    private static final class Slot {
        final Item item;
        final int count,fault;
        final NBTTagCompound hardware;
        final Module module;
        final boolean error;
        Slot(ItemStack stack){
            item=stack.getItem();count=stack.getCount();fault=HardwareDamage.fault(stack);
            NBTTagCompound tag=hardware(stack);hardware=tag==null?null:tag.copy();
            int tier=Hardware.switchTier(stack),units=tier>0?1:Hardware.units(stack);
            if(units==0){module=null;error=false;return;}
            if(tier>0){module=new Module(1,tier,Hardware.ports(tier),0,0,false,SwitchLimits.panel(tier));error=false;return;}
            net.minecraft.util.NonNullList<ItemStack> parts=Hardware.parts(stack);
            int[] spec=Hardware.tiers(parts);ChassisSpec chassis=Hardware.chassis(stack);
            long broken=HardwareDamage.mask(parts),natural=HardwareDamage.natural(parts);
            int state=RackWear.state(chassis,spec,RackWear.functional(spec,natural),broken&~natural);
            module=new Module(units,0,0,chassis.psuSlots(),RackPowerMesh.psuMask(chassis,spec),RackCoolingMesh.connected(chassis,spec),chassis.frontPanel(state==ServerSpec.READY));
            error=fault!=0||broken!=0;
        }
        private static NBTTagCompound hardware(ItemStack s){return s.hasTagCompound()&&s.getTagCompound().hasKey("Hardware",10)?s.getTagCompound().getCompoundTag("Hardware"):null;}
        boolean matches(ItemStack s){return item==s.getItem()&&count==s.getCount()&&fault==HardwareDamage.fault(s)&&Objects.equals(hardware,hardware(s));}
    }
    static final class Entry {
        private final Slot[] slots=new Slot[9];
        private BalanceCatalog catalog;
        private long revision=Long.MIN_VALUE;
        private RackVisualSnapshot snapshot;
        RackVisualSnapshot get(Tiles.Rack rack){
            BalanceCatalog current=BalanceCatalog.current();
            if(snapshot!=null&&revision==rack.visualRevision&&catalog==current)return snapshot;
            long time=RenderStats.begin();
            boolean fresh=catalog!=current;
            int capacity=rack.capacity(),errors=0;
            Module[] modules=new Module[capacity];
            for(int i=0;i<capacity;i++){
                ItemStack s=rack.slots.get(i);
                if(fresh||slots[i]==null||!slots[i].matches(s)){slots[i]=new Slot(s);RenderStats.add(RenderStats.Metric.VISUAL_SLOT_REBUILDS,1);}
                modules[i]=slots[i].module;if(slots[i].error)errors|=1<<i;
            }
            // Clear inaccessible slots so shrinking then expanding cannot retain stale data.
            for(int i=capacity;i<slots.length;i++)slots[i]=null;
            int[] tiers=new int[8];for(int p=0;p<tiers.length;p++)tiers[p]=rack.cableTier(p);
            Geometry g=new Geometry(capacity,rack.role==1?2:1,rack.manifold,modules,rack.ports,tiers);
            if(snapshot!=null&&g.equals(snapshot.geometry))g=snapshot.geometry;
            if(snapshot==null||g!=snapshot.geometry||errors!=snapshot.errors){
                snapshot=new RackVisualSnapshot(g,errors);RenderStats.add(RenderStats.Metric.VISUAL_SNAPSHOTS,1);
            }
            revision=rack.visualRevision;catalog=current;
            RenderStats.end(RenderStats.Metric.HARDWARE_NS,time);return snapshot;
        }
    }
}
