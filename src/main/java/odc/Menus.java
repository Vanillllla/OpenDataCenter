package odc;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;
import java.util.*;

public final class Menus {
    static final int W=300,H=240;
    static final int RACK=0,WORKBENCH=1,CONTROL=2,MARKET=3,STATION=5,STATION_LIST=6,TRANSFORMER=7,BATTERY=8;
    public static final class Handler implements IGuiHandler {
        private Menu menu(int id,EntityPlayer p,World w,int x,int y,int z){TileEntity t=w.getTileEntity(new BlockPos(x,y,z));boolean correct=id==RACK&&t instanceof Tiles.Rack||id==WORKBENCH&&t instanceof Tiles.Workbench||(id==CONTROL||id==MARKET)&&t instanceof Tiles.Computer||(id==STATION||id==STATION_LIST)&&t instanceof Tiles.NetworkTerminal;
            if(!correct)return null;Tiles.Owned tile=(Tiles.Owned)t;if(!w.isRemote&&(!tile.allows(p)||p.getDistanceSq(x+.5,y+.5,z+.5)>64||id==WORKBENCH&&((Tiles.Workbench)t).editor!=null||id==RACK&&!((Tiles.Rack)t).doorAllowsAccess()))return null;return new Menu(id,p,tile);}
        private PanelMenu panel(int id,EntityPlayer p,World w,int x,int y,int z){TileEntity t=w.getTileEntity(new BlockPos(x,y,z));if(id==CONTROL&&!(t instanceof Tiles.Computer)||id!=CONTROL&&!(t instanceof Tiles.Rack))return null;Tiles.Owned a=(Tiles.Owned)t;if(!w.isRemote&&(!a.allows(p)||p.getDistanceSq(x+.5,y+.5,z+.5)>64))return null;if(id!=CONTROL){Tiles.Rack r=(Tiles.Rack)t;int bay=id%20;if(!w.isRemote&&(!r.doorAllowsAccess()||bay>=r.capacity()||(id<40?!r.isServer(bay):Hardware.switchTier(r.slots.get(bay))==0)))return null;}return new PanelMenu(id,p,a);}
        private boolean isPanel(int id){return id==CONTROL||id>=20&&id<=28||id>=40&&id<=48;}
        @Override public Object getServerGuiElement(int id,EntityPlayer p,World w,int x,int y,int z){return id==BATTERY?BatteryMenu.open(p,w,new BlockPos(x,y,z)):id==TRANSFORMER?TransformerMenu.open(p,w,new BlockPos(x,y,z)):isPanel(id)?panel(id,p,w,x,y,z):menu(id,p,w,x,y,z);}
        @Override public Object getClientGuiElement(int id,EntityPlayer p,World w,int x,int y,int z){if(id==BATTERY){BatteryMenu b=BatteryMenu.open(p,w,new BlockPos(x,y,z));return b==null?null:new BatteryScreen(b);}if(id==TRANSFORMER){TransformerMenu t=TransformerMenu.open(p,w,new BlockPos(x,y,z));return t==null?null:new TransformerScreen(t);}if(isPanel(id)){PanelMenu a=panel(id,p,w,x,y,z);return a==null?null:a.type==0?new DataOSScreen(a):new PanelScreen(a);}Menu m=menu(id,p,w,x,y,z);return m==null?null:m.networkMap()?new NetworkMapScreen(m):(id==STATION||id==STATION_LIST)?new NetworkInfoScreen(m):new Client.Screen(m);}
    }
    /** A write-through inventory view. Never stores a duplicate of the chassis contents. */
    static final class Parts extends InventoryBasic {
        final Tiles.Workbench bench;
        final boolean client;
        final EntityPlayer player;
        Parts(Tiles.Workbench b,EntityPlayer player){super("Hardware",false,ServerSpec.COUNT);bench=b;this.player=player;client=player.world.isRemote;}
        ItemStack linked(int slot){int i=ServerSpec.linkedCoolingSlot(slot);return i<0?ItemStack.EMPTY:bench.parts().get(i);}
        // Reserve room before mutation. The same stacking rules are used for actual delivery.
        private boolean store(List<ItemStack> bag,ItemStack value){
            if(value.isEmpty())return true;
            ItemStack rest=value.copy();
            for(ItemStack old:bag)if(!old.isEmpty()&&ItemStack.areItemsEqual(old,rest)&&ItemStack.areItemStackTagsEqual(old,rest)){
                int n=Math.min(rest.getCount(),Math.max(0,Math.min(old.getMaxStackSize(),player.inventory.getInventoryStackLimit())-old.getCount()));
                old.grow(n);rest.shrink(n);if(rest.isEmpty())return true;
            }
            for(int i=0;i<bag.size();i++)if(bag.get(i).isEmpty()){
                int n=Math.min(rest.getCount(),Math.min(rest.getMaxStackSize(),player.inventory.getInventoryStackLimit()));
                ItemStack one=rest.copy();one.setCount(n);bag.set(i,one);rest.shrink(n);if(rest.isEmpty())return true;
            }
            return false;
        }
        boolean room(ItemStack a,ItemStack b){
            if(a.isEmpty()&&b.isEmpty())return true;
            List<ItemStack> bag=new ArrayList<>();for(ItemStack stack:player.inventory.mainInventory)bag.add(stack.copy());
            return store(bag,a)&&store(bag,b);
        }
        boolean canRemove(int i){return (i!=ServerSpec.BOARD||ServerSpec.canRemoveBoard(Hardware.spec(bench.slots.get(0))))&&room(linked(i),ItemStack.EMPTY);}
        private ItemStack detach(NonNullList<ItemStack> p,int slot){
            int link=ServerSpec.linkedCoolingSlot(slot);if(link<0)return ItemStack.EMPTY;
            ItemStack cooler=p.get(link);p.set(link,ItemStack.EMPTY);return cooler;
        }
        private void deliver(ItemStack cooler){
            if(!cooler.isEmpty()){if(!store(player.inventory.mainInventory,cooler))throw new IllegalStateException("Reserved cooler space lost");player.inventory.markDirty();}
        }
        void predictReplacement(int slot){
            if(!client)return;NonNullList<ItemStack> p=bench.parts();ItemStack cooler=detach(p,slot);if(!cooler.isEmpty()){bench.write(p);deliver(cooler);}
        }
        @Override public ItemStack getStackInSlot(int i){return bench.parts().get(i);}
        @Override public boolean isEmpty(){for(ItemStack s:bench.parts())if(!s.isEmpty())return false;return true;}
        @Override public ItemStack decrStackSize(int i,int count){if(count<=0||i<0||i>=ServerSpec.COUNT||!canRemove(i))return ItemStack.EMPTY;NonNullList<ItemStack> p=bench.parts();ItemStack s=p.get(i);if(s.isEmpty())return ItemStack.EMPTY;ItemStack taken=s.splitStack(count);ItemStack cooler=ItemStack.EMPTY;if(s.isEmpty()){p.set(i,ItemStack.EMPTY);cooler=detach(p,i);}bench.write(p);deliver(cooler);return taken;}
        @Override public ItemStack removeStackFromSlot(int i){return decrStackSize(i,1);}
        @Override public void setInventorySlotContents(int i,ItemStack s){if(bench.chassis()==0||i<0||i>=ServerSpec.COUNT)return;NonNullList<ItemStack> p=bench.parts();ItemStack one=s.copy();if(!one.isEmpty())one.setCount(1);if(ItemStack.areItemStacksEqual(p.get(i),one))return;
            // The detached client inventory must accept authoritative window packets,
            // including a legacy invalid layout, without filtering packet order.
            if(!client&&(one.isEmpty()?!canRemove(i):!isItemValidForSlot(i,one)))return;
            ItemStack cooler=!client&&!p.get(i).isEmpty()?detach(p,i):ItemStack.EMPTY;
            p.set(i,one);bench.write(p);deliver(cooler);}
        @Override public int getInventoryStackLimit(){return 1;}
        @Override public boolean isItemValidForSlot(int i,ItemStack s){Part part=Hardware.MODELS.get(s.getItem());return part!=null&&!HardwareDamage.broken(s)&&ServerSpec.accepts(bench.chassisModel(),Hardware.spec(bench.slots.get(0)),i,part)&&(getStackInSlot(i).isEmpty()||canRemove(i));}
    }
    static final class Target {final Tiles.Rack rack;final int bay;final ItemStack item;Target(Tiles.Rack r,int b){rack=r;bay=b;item=r.slots.get(b);}}
    public static final class Menu extends Container {
        private final WorkbenchDrag assemblyDrag=new WorkbenchDrag();
        private ItemStack dragSource=ItemStack.EMPTY;
        final int type,machineSlots,revision;final EntityPlayer player;final Tiles.Owned tile;final Parts parts;final Tiles.Workbench assembly;
        final InventoryBasic offers=new InventoryBasic("Offers",false,4);
        final int[] data=new int[140],previous=new int[280];int page,selectedPort;boolean pageDirty=true;long lastTopology=Long.MIN_VALUE;final List<Target> visible=new ArrayList<>();List<Target> snapshot=new ArrayList<>(),reachable=new ArrayList<>();
        Menu(int id,EntityPlayer p,Tiles.Owned t){type=id;player=p;tile=t;revision=t instanceof Tiles.Rack?((Tiles.Rack)t).revision:0;Arrays.fill(previous,-1);
            if(id==WORKBENCH){
                Tiles.Workbench actual=(Tiles.Workbench)t;
                // Window packets own the client inventory view. Tile packets for world rendering
                // must never replace the chassis NBT during an in-flight GUI click.
                if(p.world.isRemote){assembly=new Tiles.Workbench();assembly.setInventorySlotContents(0,actual.slots.get(0).copy());}
                else{assembly=actual;actual.editor=this;}
                Tiles.Workbench a=assembly;parts=new Parts(a,p);addSlotToContainer(new Slot(a,0,12,41){ @Override public boolean isItemValid(ItemStack stack){return a.isItemValidForSlot(0,stack);} });for(int i=0;i<ServerSpec.COUNT;i++){final int j=i;addSlotToContainer(new Slot(parts,i,partX(i),partY(i)){
                    @Override public int getSlotStackLimit(){return 1;}
                    @Override public boolean isItemValid(ItemStack s){return parts.isItemValidForSlot(j,s);}
                    @Override public boolean isEnabled(){return getHasStack()||fits(j);}
                    // Legacy conflicting items remain visible and extractable, never insertable.
                    @Override public boolean canTakeStack(EntityPlayer p){return getHasStack()&&parts.canRemove(j);}
                });}machineSlots=1+ServerSpec.COUNT;
            }else{assembly=null;parts=null;if(id==RACK){Tiles.Rack r=(Tiles.Rack)t;for(int i=0;i<9;i++){final int j=i;addSlotToContainer(new Slot(r,i,rackX(i),rackY(i)){
                    @Override public int getSlotStackLimit(){return 1;}
                    @Override public boolean isItemValid(ItemStack s){return r.isItemValidForSlot(j,s);}
                    @Override public boolean isEnabled(){return j<r.capacity();}
                    @Override public boolean canTakeStack(EntityPlayer p){return j<r.capacity();}
                });}machineSlots=9;}
                else if(id==MARKET){for(int i=0;i<4;i++){if(!p.world.isRemote&&i<ODC.market.length)offers.setInventorySlotContents(i,ODC.market[i].stack());addSlotToContainer(new Slot(offers,i,25+i*68,72){@Override public boolean isItemValid(ItemStack s){return false;}@Override public boolean canTakeStack(EntityPlayer p){return false;}});}machineSlots=4;}else machineSlots=0;}
            if(id==STATION||id==STATION_LIST)return;
            for(int r=0;r<3;r++)for(int c=0;c<9;c++)addSlotToContainer(new Slot(p.inventory,c+r*9+9,id==WORKBENCH?AssemblyGuiLayout.playerX(c):70+c*18,id==WORKBENCH?AssemblyGuiLayout.playerY(r):162+r*18));for(int c=0;c<9;c++)addSlotToContainer(new Slot(p.inventory,c,id==WORKBENCH?AssemblyGuiLayout.playerX(c):70+c*18,id==WORKBENCH?AssemblyGuiLayout.hotbarY():220));
        }
        static int rackX(int i){return i<5?12:156;}static int rackY(int i){return 37+(i<5?i:i-5)*20;}
        static int partX(int i) {
            if(i>=ServerSpec.FAN)return 100+(i-ServerSpec.FAN)*18;
            if(i>=ServerSpec.GPU_COOLER)return 12+(i-ServerSpec.GPU_COOLER)*18;
            if(i>=ServerSpec.CPU_COOLER)return i==ServerSpec.CPU_COOLER?104:130;
            if(i==ServerSpec.BOARD) return 54;
            if(i==ServerSpec.CPU) return 104;
            if(i==ServerSpec.CPU2) return 130;
            if(i<ServerSpec.SATA) return 12+(i-ServerSpec.RAM)*18;
            if(i<ServerSpec.NVME) return 180+(i-ServerSpec.SATA)%6*18;
            if(i<ServerSpec.PCIE) return 180+(i-ServerSpec.NVME)*18;
            if(i<ServerSpec.PSU) return 12+(i-ServerSpec.PCIE)*18;
            return 180+(i-ServerSpec.PSU)*18;
        }
        static int partY(int i) {
            if(i>=ServerSpec.FAN)return 200;
            if(i>=ServerSpec.GPU_COOLER)return 132;
            if(i>=ServerSpec.CPU_COOLER)return 59;
            if(i<=ServerSpec.CPU || i==ServerSpec.CPU2) return 41;
            if(i<ServerSpec.SATA) return 82;
            if(i<ServerSpec.NVME) return 65+(i-ServerSpec.SATA)/6*18;
            if(i<ServerSpec.PCIE) return 31;
            return 112;
        }
        int chassis(){return assembly==null?0:assembly.chassis();}
        ChassisSpec chassisModel(){return assembly==null?null:assembly.chassisModel();}
        boolean fits(int i){return type==WORKBENCH&&ServerSpec.slotAvailable(chassisModel(),Hardware.spec(assembly.slots.get(0)),i);}
        @Override public void onContainerClosed(EntityPlayer p){super.onContainerClosed(p);if(type==WORKBENCH&&!p.world.isRemote&&((Tiles.Workbench)tile).editor==this)((Tiles.Workbench)tile).editor=null;}
        @Override public boolean canInteractWith(EntityPlayer p){return tile.getWorld()==p.world&&p.world.getTileEntity(tile.getPos())==tile&&p.getDistanceSq(tile.getPos().getX()+.5,tile.getPos().getY()+.5,tile.getPos().getZ()+.5)<=64&&tile.allows(p)&&(type!=RACK||((Tiles.Rack)tile).role!=-1&&((Tiles.Rack)tile).doorAllowsAccess()&&((Tiles.Rack)tile).revision==revision)&&(type!=WORKBENCH||p.world.isRemote||((Tiles.Workbench)tile).editor==this);}
        @Override public boolean canMergeSlot(ItemStack stack,Slot slot){
            // GuiContainer treats fast clicks on the same slot as PICKUP_ALL.
            // This operation is intentionally disabled for NBT-backed inventory.
            return type!=WORKBENCH&&super.canMergeSlot(stack,slot);
        }
        @Override public boolean canDragIntoSlot(Slot slot){
            if(type==RACK)return false;
            if(type==WORKBENCH&&slot.slotNumber<machineSlots)
                return !slot.getHasStack()&&(slot.slotNumber==0||fits(slot.slotNumber-1));
            return super.canDragIntoSlot(slot);
        }
        @Override public ItemStack slotClick(int slot,int drag,ClickType click,EntityPlayer p){
            if(!p.world.isRemote&&!canInteractWith(p)||type==MARKET&&slot>=0&&slot<4)return ItemStack.EMPTY;
            if(type==WORKBENCH){
                if(click==ClickType.QUICK_CRAFT)return dragWorkbench(slot,drag,p);
                assemblyDrag.reset();dragSource=ItemStack.EMPTY;
            }
            if(slot>=0&&slot<machineSlots){
                if(click==ClickType.QUICK_CRAFT||click==ClickType.SWAP||click==ClickType.PICKUP_ALL||click==ClickType.CLONE)return ItemStack.EMPTY;
                if(type==RACK&&slot>=((Tiles.Rack)tile).capacity())return ItemStack.EMPTY;
            }
            if((type==WORKBENCH||type==RACK)&&(click==ClickType.PICKUP_ALL||click==ClickType.QUICK_CRAFT))return ItemStack.EMPTY;
            if(type==WORKBENCH){
                if(slot>=0&&slot<machineSlots&&click==ClickType.PICKUP)pickupWorkbench(slot,drag,p);
                else super.slotClick(slot,drag,click,p);
                return workbenchReceipt(p);
            }
            return super.slotClick(slot,drag,click,p);
        }
        /** A click receipt is only a comparison value in CPacketClickWindow,
         * not a real item or an input to any mutation. Compare predicted POST
         * state so vanilla resends the entire window on divergence rather than
         * injecting an old cursor packet after every click in a fast sequence. */
        private ItemStack workbenchReceipt(EntityPlayer p){
            ItemStack receipt=new ItemStack(Hardware.CHASSIS1);
            net.minecraft.nbt.NBTTagCompound n=new net.minecraft.nbt.NBTTagCompound();
            n.setTag("Chassis",assembly.slots.get(0).writeToNBT(new net.minecraft.nbt.NBTTagCompound()));
            n.setTag("Cursor",p.inventory.getItemStack().writeToNBT(new net.minecraft.nbt.NBTTagCompound()));
            int[] bag=new int[p.inventory.mainInventory.size()];
            for(int i=0;i<bag.length;i++)bag[i]=p.inventory.mainInventory.get(i).writeToNBT(new net.minecraft.nbt.NBTTagCompound()).hashCode();
            n.setIntArray("Bag",bag);receipt.setTagCompound(n);return receipt;
        }
        private boolean dragEligible(Slot target,ItemStack source){
            if(!canDragIntoSlot(target)||!target.isItemValid(source))return false;
            ItemStack old=target.getStack();
            return (old.isEmpty()||ItemStack.areItemsEqual(old,source)&&ItemStack.areItemStackTagsEqual(old,source))
                &&old.getCount()<Math.min(source.getMaxStackSize(),target.getItemStackLimit(source));
        }
        private ItemStack dragWorkbench(int index,int encoded,EntityPlayer p){
            int stage=encoded&3,mode=(encoded>>2)&3;
            ItemStack cursor=p.inventory.getItemStack();
            if(stage==0){
                dragSource=assemblyDrag.begin(mode,cursor.getCount(),p.capabilities.isCreativeMode)?cursor.copy():ItemStack.EMPTY;
                return ItemStack.EMPTY;
            }
            if(!assemblyDrag.active(mode,cursor.getCount())||cursor.isEmpty()||
                !ItemStack.areItemsEqual(cursor,dragSource)||!ItemStack.areItemStackTagsEqual(cursor,dragSource)){
                assemblyDrag.reset();dragSource=ItemStack.EMPTY;
                return stage==2?workbenchReceipt(p):ItemStack.EMPTY;
            }
            if(stage==1){
                if(index>=0&&index<inventorySlots.size()&&dragEligible(inventorySlots.get(index),cursor))
                    assemblyDrag.add(index,inventorySlots.size());
                return ItemStack.EMPTY;
            }
            if(stage==2){
                int remaining=cursor.getCount();
                // Same ordered visit on both sides, even if GuiContainer's
                // HashSet iteration differs. Recheck PCIe coverage after each write.
                for(int i:assemblyDrag.slots()){
                    Slot target=inventorySlots.get(i);
                    if(!dragEligible(target,dragSource))continue;
                    int old=target.getStack().getCount();
                    int room=Math.min(dragSource.getMaxStackSize(),target.getItemStackLimit(dragSource))-old;
                    int count=assemblyDrag.amount(room,remaining);
                    if(count<=0)continue;
                    ItemStack next=dragSource.copy();next.setCount(old+count);
                    target.putStack(next);
                    ItemStack installed=target.getStack();
                    // The chassis receives its unique ID on the server; all
                    // other slots must match the actual written stack.
                    if(installed.getCount()==old+count&&(i==0&&Hardware.chassis(installed)==Hardware.chassis(next)
                       ||ItemStack.areItemStacksEqual(installed,next))){
                        remaining=Math.max(0,remaining-count);
                    }
                }
                ItemStack rest=dragSource.copy();rest.setCount(remaining);
                p.inventory.setItemStack(rest.isEmpty()?ItemStack.EMPTY:rest);
                assemblyDrag.reset();dragSource=ItemStack.EMPTY;
                return workbenchReceipt(p);
            }
            assemblyDrag.reset();dragSource=ItemStack.EMPTY;return ItemStack.EMPTY;
        }
        /** PICKUP on NBT-backed slots must not depend on mutating detached ItemStack references. */
        private void pickupWorkbench(int index,int button,EntityPlayer p){
            if(button!=0&&button!=1)return;
            Slot slot=inventorySlots.get(index);
            ItemStack old=slot.getStack().copy(),cursor=p.inventory.getItemStack();
            if(cursor.isEmpty()){
                if(!old.isEmpty()&&slot.canTakeStack(p)){
                    ItemStack taken=slot.decrStackSize(button==0?old.getCount():(old.getCount()+1)/2);
                    p.inventory.setItemStack(taken);
                    slot.onTake(p,taken);
                }
            }else if(old.isEmpty()){
                if(slot.isItemValid(cursor)){
                    ItemStack one=cursor.copy();one.setCount(1);
                    slot.putStack(one);
                    // Only debit the cursor when insertion actually succeeded.
                    if(slot.getHasStack()&&(index==0||ItemStack.areItemStacksEqual(slot.getStack(),one))){
                        cursor.shrink(1);
                        p.inventory.setItemStack(cursor.isEmpty()?ItemStack.EMPTY:cursor);
                    }
                }
            }else if(slot.canTakeStack(p)&&slot.isItemValid(cursor)&&cursor.getCount()==1){
                // Never mutate or alias the cursor, the chassis, or a detached parts stack.
                if(!ItemStack.areItemsEqual(old,cursor)||!ItemStack.areItemStackTagsEqual(old,cursor)){
                    slot.putStack(cursor.copy());
                    if(index==0||ItemStack.areItemStacksEqual(slot.getStack(),cursor)){if(index>0&&p.world.isRemote)parts.predictReplacement(index-1);p.inventory.setItemStack(old);}
                }
            }
            // The caller compares the complete predicted post-click state.
        }
        @Override public ItemStack transferStackInSlot(EntityPlayer p,int index){if(!canInteractWith(p)||index<0||index>=inventorySlots.size()||type!=RACK&&type!=WORKBENCH)return ItemStack.EMPTY;Slot src=inventorySlots.get(index);if(!src.getHasStack()||!src.canTakeStack(p))return ItemStack.EMPTY;ItemStack stack=src.getStack(),old=stack.copy();
            if(index<machineSlots) {
                // A parts slot reads from chassis NBT and returns a detached stack.
                // Merge a copy, then debit precisely the count accepted by the player.
                if(type==WORKBENCH&&index>0&&!parts.linked(index-1).isEmpty()&&!parts.room(old,parts.linked(index-1)))return ItemStack.EMPTY;
                ItemStack remaining=old.copy();
                if(!mergeItemStack(remaining,machineSlots,inventorySlots.size(),true)) return ItemStack.EMPTY;
                ItemStack taken=src.decrStackSize(old.getCount()-remaining.getCount());
                src.onTake(p,taken);
            } else {
                boolean moved=false;
                for(int i=0;i<machineSlots;i++) {
                    ItemStack current=src.getStack();if(current.isEmpty())break;
                    Slot dest=inventorySlots.get(i);
                    if(dest.getHasStack() || !dest.isItemValid(current)) continue;
                    if(type==WORKBENCH){
                        ItemStack one=current.copy();one.setCount(1);dest.putStack(one);
                        if(!dest.getHasStack()||(i!=0&&!ItemStack.areItemStacksEqual(dest.getStack(),one)))continue;
                        src.decrStackSize(1);
                    }else dest.putStack(src.decrStackSize(1));
                    moved=true;
                }
                if(!moved) return ItemStack.EMPTY;
                src.onSlotChanged();
            }
            return old;
        }
        void open(EntityPlayer p,int id){BlockPos b=tile.getPos();p.openGui(ODC.instance,id,p.world,b.getX(),b.getY(),b.getZ());}
        List<Target> targets(){List<Target> out=new ArrayList<>();Network.Domain d=Network.scan(player.world,tile.getPos());if(d!=null)for(Tiles.Owned t:d.devices)if(t instanceof Tiles.Rack&&Objects.equals(tile.owner,t.owner)){Tiles.Rack r=(Tiles.Rack)t;for(int i=0;i<r.capacity();i++)if(r.isServer(i))out.add(new Target(r,i));}return out;}
        private int lastPowerState=-1;private boolean clientPowered;
        boolean terminalPowered(){return !(tile instanceof Tiles.NetworkTerminal||tile instanceof Tiles.Computer)||(player.world.isRemote?clientPowered:((Tiles.Powered)tile).operational());}
        boolean canOperate(EntityPlayer p){return canInteractWith(p)&&terminalPowered();}
        @Override public boolean enchantItem(EntityPlayer p,int id){if(p.world.isRemote||!canOperate(p))return false;
            if(type==RACK){Tiles.Rack r=(Tiles.Rack)tile;if(id>=10&&id<19)return r.toggle(id-10);if(id>=30&&id<39){int b=id-30;return r.connect(b,r.portOf(b)>=0?r.portOf(b):selectedPort,p);}if(id>=50&&id<58){int port=id-50;if(port>=Hardware.ports(r.switchTier()))return false;selectedPort=port;return true;}return false;}
            if(type==CONTROL){Tiles.Computer c=(Tiles.Computer)tile;if(id==2){open(p,MARKET);return true;}if(id==100){page=Math.max(0,page-1);pageDirty=true;return true;}if(id==101){page++;pageDirty=true;return true;}if(id==102){snapshot=targets();reachable=snapshot;pageDirty=true;lastTopology=p.world.getTotalWorldTime();return true;}if(!c.online)return false;
                if(id==1||id==3){for(Target t:targets()){if(id==1)t.rack.miningMask|=1<<t.bay;else t.rack.miningMask&=~(1<<t.bay);t.rack.changed();}return true;}
                int row=id>=30&&id<35?id-30:id>=20&&id<25?id-20:-1;if(!pageDirty&&row>=0&&row<visible.size()){Target t=visible.get(row);boolean valid=false;for(Target current:targets())if(current.rack==t.rack&&current.bay==t.bay&&current.item==t.item){valid=true;break;}if(!valid)return false;if(id>=30)return t.rack.toggle(t.bay);t.rack.miningMask^=1<<t.bay;t.rack.changed();return true;}return false;}
            if(networkMap()&&id==102){open(p,STATION_LIST);return true;}
            if(type==STATION_LIST&&tile instanceof Tiles.NetworkTerminal&&id==103){open(p,STATION);return true;}
            if((type==STATION||type==STATION_LIST)&&(id==100||id==101)){page=Math.max(0,page+(id==100?-1:1));refresh();return true;}
            if(type==MARKET){if(id==2){open(p,CONTROL);return true;}return ((Tiles.Computer)tile).online&&id>=10&&id<14&&Market.buy(p,id-10);}return false;}
        void refresh(){Arrays.fill(data,0);if(type==RACK){Tiles.Rack r=(Tiles.Rack)tile;data[0]=r.capacity();data[1]=r.energy.availableWatts();data[2]=r.lastPower;data[3]=r.switchTier();data[4]=r.switchOnline?1:0;selectedPort=Math.min(selectedPort,Math.max(0,Hardware.ports(r.switchTier())-1));data[5]=selectedPort;data[6]=r.enabledMask;data[7]=r.poweredMask;data[8]=r.runningMask;for(int i=0;i<9;i++){data[10+i]=r.startAt(i)+1;data[20+i]=r.portOf(i)+1;data[30+i]=r.status[i];}for(int i=0;i<8;i++)data[40+i]=r.ports[i];}
            else if(type==CONTROL||type==MARKET){Tiles.Computer c=(Tiles.Computer)tile;data[0]=Market.Ledger.get(player.world).balance(player.getUniqueID());data[1]=c.online?1:0;data[2]=c.clusterPower;
                if(type==MARKET){for(int i=0;i<4;i++)data[3+i]=i<ODC.market.length&&!offers.getStackInSlot(i).isEmpty()?ODC.market[i].priceMilli:0;}
                else {data[3]=c.racks;data[4]=c.servers;data[5]=c.uplink;data[6]=c.switching;data[7]=c.networkUsed;data[8]=c.miningStats[2];data[9]=c.miningStats[4];long now=player.world.getTotalWorldTime();if(lastTopology==Long.MIN_VALUE){snapshot=targets();reachable=snapshot;lastTopology=now;}else if(now-lastTopology>=20){reachable=targets();lastTopology=now;}
                    int pages=Math.max(1,(snapshot.size()+4)/5);page=Math.max(0,Math.min(page,pages-1));data[10]=page;data[11]=pages;if(pageDirty){visible.clear();for(int i=page*5;i<Math.min(snapshot.size(),page*5+5);i++)visible.add(snapshot.get(i));pageDirty=false;}
                    for(int i=0;i<visible.size();i++){Target t=visible.get(i);int k=20+i*8;boolean valid=false;for(Target live:reachable)if(live.rack==t.rack&&live.bay==t.bay&&live.item==t.item){valid=true;break;}if(!valid)continue;data[k]=1;BlockPos pos=t.rack.getPos();data[k+1]=pos.getX();data[k+2]=pos.getY();data[k+3]=pos.getZ();data[k+4]=t.bay+1;data[k+5]=((t.rack.enabledMask>>t.bay)&1)|(((t.rack.miningMask>>t.bay)&1)<<1);data[k+6]=t.rack.status[t.bay];data[k+7]=t.rack.work[t.bay];}}}
            else if(type==STATION||type==STATION_LIST){
                Tiles.NetworkDevice s=(Tiles.NetworkDevice)tile;NetworkEquipment eq=s instanceof Tiles.Station?((Tiles.Station)s).equipment():((Tiles.NetworkTerminal)s).equipment();
                data[0]=s.online?1:0;data[1]=eq.mbps;data[2]=s.energy.availableWatts();data[3]=eq.watts;data[4]=eq.ordinal();
                BandwidthEngine.Result flow=PhysicalNetwork.bandwidth(player.world);BandwidthEngine.Usage self=flow.devices.get(s.networkId);data[9]=self==null?-1:(int)Math.round(self.served);
                List<PhysicalTopology.Peer> peers=PhysicalNetwork.opticalPeers(player.world,s.getPos());
                List<int[]> rows=new ArrayList<>();List<UUID> ids=new ArrayList<>();for(PhysicalTopology.Peer peer:peers){PhysicalTopology.Device d=peer.device;NetworkEquipment model=NetworkEquipment.byId(d.model);rows.add(new int[]{d.type.ordinal(),model==null?-1:model.ordinal(),d.pos.x,d.pos.y,d.pos.z,d.capacityMbps,peer.verified?(d.powered?2:1):0,-1});ids.add(d.id);}
                if(eq.terminal()){PhysicalTopology.View v=PhysicalNetwork.view(player.world,s.getPos());data[6]=v.complete?1:0;PhysicalNetwork registry=PhysicalNetwork.get(player.world);Set<UUID> shown=new HashSet<>();List<PhysicalTopology.State> states=new ArrayList<>(v.devices.values());states.sort(Comparator.comparing(q->q.device.id));for(PhysicalTopology.State state:states){PhysicalTopology.Device d=state.device;if(d.id.equals(s.networkId)||d.type!=PhysicalTopology.Type.TERMINAL&&d.type!=PhysicalTopology.Type.SWITCH&&d.type!=PhysicalTopology.Type.SERVER)continue;NetworkEquipment model=NetworkEquipment.byId(d.model);rows.add(new int[]{d.type.ordinal(),model==null?-1:model.ordinal(),d.pos.x,d.pos.y,d.pos.z,d.capacityMbps,state.loaded&&v.verifiedLanPositions.contains(d.pos)?(d.powered?2:1):0,d.slot});ids.add(d.id);shown.add(d.id);}
                    for(LogicalLinks.Link l:registry.uplinks.all())if(l.from.equals(s.networkId)&&!shown.contains(l.to)){rows.add(new int[]{PhysicalTopology.Type.SWITCH.ordinal(),-1,0,0,0,0,0,-2});ids.add(l.to);}
                }
                data[5]=peers.size();data[7]=rows.size();page=Math.max(0,Math.min(page,Math.max(0,rows.size()-6)));data[8]=page;for(int i=0;i<Math.min(6,rows.size()-page);i++){System.arraycopy(rows.get(page+i),0,data,10+i*8,8);UUID id=ids.get(page+i);BandwidthEngine.Usage usage=flow.devices.get(id);data[124+i]=usage==null||rows.get(page+i)[6]==0?-1:(int)Math.round(usage.served);PanelMenu.putLong(data,80+i*4,id.getMostSignificantBits());PanelMenu.putLong(data,82+i*4,id.getLeastSignificantBits());if(eq.terminal()){LogicalLinks.Link l=PhysicalNetwork.get(player.world).uplinks.find(s.networkId,id);data[112+i]=l==null?0:l.tier;}}for(int i=1;i<=3;i++)data[120+i]=LanCables.count(player,i);
            }}
        @Override public void detectAndSendChanges(){super.detectAndSendChanges();if(player.world.isRemote)return;if(tile instanceof Tiles.NetworkTerminal||tile instanceof Tiles.Computer){int power=terminalPowered()?1:0;if(power!=lastPowerState){lastPowerState=power;lastMapTick=Long.MIN_VALUE;for(IContainerListener l:listeners)l.sendWindowProperty(this,TerminalPower.PROPERTY,power);}if(power==0)return;}if(networkMap()){if(!canInteractWith(player))return;long now=player.world.getTotalWorldTime();if(lastMapTick==Long.MIN_VALUE||now-lastMapTick>=20){lastMapTick=now;net.minecraft.nbt.NBTTagCompound snap=NetworkMapView.snapshot((Tiles.NetworkTerminal)tile);for(int tier=1;tier<=3;tier++)snap.setInteger("Cable"+tier,LanCables.count(player,tier));snap.setInteger("EditSerial",mapEditSerial);snap.setInteger("Feedback",mapFeedback);if(!snap.equals(mapView)){mapView=snap;NetworkMapPackets.send(this,snap);}}return;}refresh();for(int i=0;i<data.length;i++){int lo=data[i]&65535,hi=data[i]>>>16;if(previous[i*2]!=lo){for(IContainerListener l:listeners)l.sendWindowProperty(this,i*2,lo);previous[i*2]=lo;}if(previous[i*2+1]!=hi){for(IContainerListener l:listeners)l.sendWindowProperty(this,i*2+1,hi);previous[i*2+1]=hi;}}}
        boolean networkMap(){return type==STATION&&tile instanceof Tiles.NetworkTerminal;}
        net.minecraft.nbt.NBTTagCompound mapView=new net.minecraft.nbt.NBTTagCompound(),mapPending;
        int mapSequence,mapEditSerial,mapFeedback;long lastMapTick=Long.MIN_VALUE;
        void acceptMap(int seq,int kind,net.minecraft.nbt.NBTTagCompound tag){
            if(kind==0){mapSequence=seq;mapPending=tag;mapPending.setTag("Nodes",new net.minecraft.nbt.NBTTagList());mapPending.setTag("Links",new net.minecraft.nbt.NBTTagList());return;}
            if(mapPending==null||seq!=mapSequence)return;
            if(kind==1||kind==2){net.minecraft.nbt.NBTTagList target=mapPending.getTagList(kind==1?"Nodes":"Links",10),rows=tag.getTagList("Rows",10);for(int i=0;i<rows.tagCount();i++)target.appendTag(rows.getCompoundTagAt(i));}
            if(kind==3){if(mapPending.getTagList("Nodes",10).tagCount()==mapPending.getInteger("NodeCount")&&mapPending.getTagList("Links",10).tagCount()==mapPending.getInteger("LinkCount"))mapView=mapPending;mapPending=null;}
        }
        @Override public void updateProgressBar(int id,int value){if(id==TerminalPower.PROPERTY){clientPowered=value!=0;return;}if(id<0||id>=data.length*2)return;int i=id/2,v=value&65535;data[i]=id%2==0?(data[i]&0xffff0000)|v:(data[i]&65535)|(v<<16);}
    }
}
