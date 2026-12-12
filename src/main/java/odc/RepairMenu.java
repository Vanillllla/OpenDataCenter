package odc;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import static odc.RepairCatalog.*;
import static odc.RepairState.Result;
import static odc.RepairGame.Action;

final class RepairMenu extends Container {
    static final int SCAN=1, CANCEL=2, START=3, HIT=64;
    static final int MODE=0, SELECTED=1, STEP=2, TOTAL=3, TARGET=4, STATUS=5;
    static final int TAB=112,TEST=113,TRAY=114,CHANGE=128;
    static final int ACTION=6,PAGE=7,SOURCE=8;
    final int[] data=new int[9];
    final int[] report=new int[RepairStand.FIELDS];
    private final int[] oldReport=new int[report.length];
    private final int[] sent=new int[data.length];
    final RepairTile tile;
    private final EntityPlayer player;
    private RepairGame game;
    private ItemStack work=ItemStack.EMPTY;
    private final Random random=new Random();

    static RepairMenu open(EntityPlayer p,World world,BlockPos pos){
        // The open-window packet can precede the block update. Client slots are
        // a projection of the container, independent of the render-only tile.
        if(world.isRemote)return new RepairMenu(p,new RepairTile());
        if(!world.isBlockLoaded(pos))return null;
        TileEntity te=world.getTileEntity(pos);
        if(!(te instanceof RepairTile))return null;
        RepairTile tile=(RepairTile)te;
        if(!tile.isUsableByPlayer(p)||!RepairBlock.complete(world,pos)||tile.editor!=null)return null;
        return new RepairMenu(p,tile);
    }

    private RepairMenu(EntityPlayer p,RepairTile tile){
        this.tile=tile;
        player=p;
        if(!p.world.isRemote)tile.editor=this;
        Arrays.fill(sent,-1);
        Arrays.fill(oldReport,Integer.MIN_VALUE);
        report[0]=RepairStand.UNTESTED;
        for(int i=0;i<RepairTile.SIZE;i++){
            int x=i==0?335:i<RepairTile.SPARES?201+(i-1)*25:195+(i-RepairTile.SPARES)*20;
            int y=i==0?5:i<RepairTile.SPARES?197:239;
            if(i>=RepairTile.STAND){
                x=13+88*((i-RepairTile.STAND)/6);
                y=32+22*((i-RepairTile.STAND)%6);
            }
            addSlotToContainer(new Slot(tile,i,x,y){
                @Override public boolean isEnabled(){return visible(getSlotIndex());}
                @Override public boolean isItemValid(ItemStack stack){return tile.isItemValidForSlot(getSlotIndex(),stack);}
                @Override public int getSlotStackLimit(){return getSlotIndex()>=RepairTile.SPARES && getSlotIndex()<RepairTile.STAND?64:1;}
            });
        }
        for(int row=0;row<4;row++)for(int col=0;col<9;col++)
            addSlotToContainer(new Slot(p.inventory,row==3?col:9+row*9+col,13+18*col,192+row*18+(row==3?4:0)));
    }

    @Override public boolean canInteractWith(EntityPlayer p){
        if(p!=player)return false;
        if(p.world.isRemote)return true;
        return tile.getWorld()==p.world && Network.live(p.world,tile) && tile.isUsableByPlayer(p)
            && tile.editor==this && RepairBlock.complete(p.world,tile.getPos());
    }

    @Override public void onContainerClosed(EntityPlayer p){
        if(tile.editor==this)tile.editor=null;
        game=null;
        work=ItemStack.EMPTY;
        super.onContainerClosed(p);
    }

    boolean stand(){return data[PAGE]!=0;}
    private boolean visible(int i){return i>=RepairTile.SIZE||stand()==(i>=RepairTile.STAND);}
    @Override public ItemStack slotClick(int slot,int button,ClickType type,EntityPlayer p){
        if(!canInteractWith(p)||data[MODE]!=0||slot>=inventorySlots.size()||slot>=0&&!visible(slot)
                ||type!=ClickType.PICKUP && type!=ClickType.QUICK_MOVE)return ItemStack.EMPTY;
        data[STATUS]=0;
        if(stand())report[0]=RepairStand.UNTESTED;
        if(slot==data[SOURCE])data[SOURCE]=0;
        return super.slotClick(slot,button,type,p);
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer p,int index){
        if(!canInteractWith(p)||data[MODE]!=0||index<0||index>=inventorySlots.size()||!visible(index))return ItemStack.EMPTY;
        Slot source=getSlot(index);
        ItemStack stack=source.getStack();
        if(stack.isEmpty())return ItemStack.EMPTY;
        ItemStack old=stack.copy();
        if(index<RepairTile.SIZE){
            if(!mergeItemStack(stack,RepairTile.SIZE,inventorySlots.size(),true))return ItemStack.EMPTY;
        }else{
            for(int i=0;i<RepairTile.SIZE;i++){
                Slot dest=getSlot(i);
                if(!visible(i)||!dest.isItemValid(stack))continue;
                if(i>=RepairTile.SPARES&&i<RepairTile.STAND){
                    mergeItemStack(stack,RepairTile.SPARES,RepairTile.STAND,false);
                    break;
                }
                if(!dest.getHasStack()){dest.putStack(stack.splitStack(1));break;}
            }
        }
        if(stack.getCount()==old.getCount())return ItemStack.EMPTY;
        if(stack.isEmpty())source.putStack(ItemStack.EMPTY);
        else source.onSlotChanged();
        source.onTake(p,stack);
        tile.changed();
        return old;
    }

    List<Position> layout(){return RepairCatalog.current().layout(Hardware.part(tile.slots.get(0).getItem()));}
    Tool mode(){return data[MODE]==0?null:Tool.values()[data[MODE]-1];}

    private boolean stop(Result result){
        game=null;
        work=ItemStack.EMPTY;
        Arrays.fill(data,0,PAGE,0);
        data[STATUS]=result.ordinal();
        return true;
    }

    ItemStack spare(Position pos){return tile.spare(pos,data[SOURCE]);}
    @Override public boolean enchantItem(EntityPlayer p,int action){
        if(p.world.isRemote||p.openContainer!=this||!canInteractWith(p)||!p.inventory.getItemStack().isEmpty())return false;
        action&=255; // CPacketEnchantItem carries a signed byte.
        if(game==null && action==TAB){
            data[PAGE]^=1;
            data[STATUS]=0;
            report[0]=RepairStand.UNTESTED;
            return true;
        }
        if(stand()){
            if(action!=TEST)return false;
            RepairStand.evaluate(tile,report);
            return true;
        }
        if(game==null && action>=TRAY && action<TRAY+RepairTile.STAND-RepairTile.SPARES){
            int slot=RepairTile.SPARES+action-TRAY;
            data[SOURCE]=slot==data[SOURCE]||tile.slots.get(slot).isEmpty()?0:slot;
            data[STATUS]=0;
            return true;
        }
        if(action==CANCEL)return stop(Result.CANCELLED);
        ItemStack stack=tile.slots.get(0);
        if(stack.getCount()!=1||Hardware.part(stack.getItem())==null)return stop(Result.BROKEN_ONLY);
        List<Position> layout=layout();
        long tick=p.world.getTotalWorldTime();
        if(game==null){
            boolean scan=action==SCAN,change=action>=CHANGE;
            int index=action-(change?CHANGE:START);
            if(!scan && (index<0||index>=layout.size()))return false;
            Position pos=scan?null:layout.get(index);
            Action op=!change?Action.SERVICE:RepairState.vacant(stack,pos)?Action.INSTALL:Action.REMOVE;
            if(!change&&!HardwareDamage.broken(stack))return stop(Result.BROKEN_ONLY);
            Tool tool=scan?Tool.METER:change?pos.removalTool():pos.element.tool;
            if(tool==null || change && pos.element==Element.BASE)return stop(Result.LOCKED);
            if(!scan&&!change){
                if(RepairState.vacant(stack,pos)||RepairState.known(stack)&&RepairState.visible(stack,pos)!=RepairState.DAMAGED)
                    return stop(Result.LOCKED);
                if(pos.element==Element.BASE&&!RepairState.emptyBase(stack))return stop(Result.STRIP);
            }
            if(!tile.has(tool))return stop(Result.TOOL);
            if(op==Action.REMOVE && tile.freeTray()<0)return stop(Result.NO_ROOM);
            if((op==Action.INSTALL || !scan&&!change&&pos.element.replaceable())&&spare(pos).isEmpty())
                return stop(Result.SPARE);
            RepairState.begin(stack,random);
            tile.markDirty();
            if(!scan&&!change&&RepairState.locked(stack,pos))return stop(Result.LOCKED);
            work=stack;
            game=new RepairGame(tool,scan?-1:index,layout.size(),random,tick,op);
            data[ACTION]=op.ordinal();
            data[MODE]=tool.ordinal()+1;
            data[SELECTED]=game.position+1;
            data[TOTAL]=game.size();
            data[TARGET]=game.target();
            data[STATUS]=0;
            return true;
        }

        if(stack!=work || !tile.has(game.tool))return stop(Result.CANCELLED);
        if(action<HIT || action>=HIT+(game.tool==Tool.METER?layout.size():9))return false;
        boolean hit=game.hit(action-HIT,tick);
        if(!game.complete()){
            data[STEP]=game.step;
            data[TARGET]=game.target();
            data[STATUS]=hit?0:Result.MISS.ordinal();
            return true;
        }
        Result result;
        if(game.tool==Tool.METER){
            RepairState.diagnose(stack);
            result=Result.DIAGNOSED;
        }else{
            Position pos=layout.get(game.position);
            if(game.action==Action.REMOVE){
                int slot=tile.freeTray();
                if(slot<0)return stop(Result.NO_ROOM);
                ItemStack removed=RepairState.remove(stack,pos,random);
                if(removed.isEmpty())return stop(Result.LOCKED);
                tile.slots.set(slot,removed);
                result=Result.REMOVED;
            }else{
                ItemStack spare=spare(pos);
                result=game.action==Action.INSTALL?RepairState.install(stack,pos,spare):RepairState.finish(stack,pos,spare,random);
                if(spare!=ItemStack.EMPTY && spare.isEmpty()){
                    for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++)if(tile.slots.get(i)==spare)tile.slots.set(i,ItemStack.EMPTY);
                    data[SOURCE]=0;
                }
            }
        }
        tile.changed();
        return stop(result);
    }

    @Override public void detectAndSendChanges(){
        super.detectAndSendChanges();
        if(player.world.isRemote)return;
        for(int i=0;i<data.length;i++)if(sent[i]!=data[i]){
            for(IContainerListener listener:listeners)listener.sendWindowProperty(this,i,data[i]);
            sent[i]=data[i];
        }
        for(int i=0;i<report.length;i++)if(report[i]!=oldReport[i]){
            for(IContainerListener listener:listeners){
                listener.sendWindowProperty(this,16+2*i,report[i]&65535);
                listener.sendWindowProperty(this,17+2*i,report[i]>>>16);
            }
            oldReport[i]=report[i];
        }
    }
    @Override public void updateProgressBar(int id,int value){
        if(id>=0&&id<data.length)data[id]=value;
        if(id>=16&&id<16+2*report.length){
            int i=(id-16)/2;
            report[i]=id%2==0?(report[i]&0xffff0000)|(value&65535):(report[i]&65535)|(value<<16);
        }
    }
}
