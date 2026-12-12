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
    static final int CANCEL=2,START=3,OPEN=51,CLOSE=52,DIAGNOSTICS=53,BENCH=54,SCAN=64,
        TAB=112,TEST=113,TRAY=114,CHANGE=128;
    static final int MODE=0,SELECTED=1,STATUS=2,ACTION=3,PAGE=4,SOURCE=5,SESSION=6,GAME=7;
    private static final int REPORT=GAME+RepairGame.FIELDS;
    final int[] data=new int[REPORT];
    final int[] report=new int[RepairStand.FIELDS];
    private final int[] oldReport=new int[report.length];
    private final int[] sent=new int[data.length];
    final RepairTile tile;
    private final EntityPlayer player;
    private RepairGame game;
    private ItemStack work=ItemStack.EMPTY, snapshot=ItemStack.EMPTY, supply=ItemStack.EMPTY;
    private long lastInput;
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
            int x=i==0?404:i<RepairTile.SPARES?203+(i-1)*39:198+(i-RepairTile.SPARES)*29;
            int y=i==0?6:i<RepairTile.SPARES?235:281;
            if(i>=RepairTile.STAND){
                x=17+116*((i-RepairTile.STAND)/6);
                y=40+24*((i-RepairTile.STAND)%6);
            }
            addSlotToContainer(new Slot(tile,i,x,y){
                @Override public boolean isEnabled(){return visible(getSlotIndex());}
                @Override public boolean isItemValid(ItemStack stack){return tile.isItemValidForSlot(getSlotIndex(),stack);}
                @Override public int getSlotStackLimit(){return getSlotIndex()>=RepairTile.SPARES && getSlotIndex()<RepairTile.STAND?64:1;}
            });
        }
        for(int row=0;row<4;row++)for(int col=0;col<9;col++)
            addSlotToContainer(new Slot(p.inventory,row==3?col:9+row*9+col,13+18*col,232+row*18+(row==3?4:0)));
    }

    @Override public boolean canInteractWith(EntityPlayer p){
        if(p!=player)return false;
        if(p.world.isRemote)return true;
        return tile.getWorld()==p.world && Network.live(p.world,tile) && tile.isUsableByPlayer(p)
            && tile.editor==this && RepairBlock.complete(p.world,tile.getPos());
    }

    @Override public void onContainerClosed(EntityPlayer p){
        if(tile.editor==this)tile.editor=null;
        stop(Result.CANCELLED);
        super.onContainerClosed(p);
    }

    boolean stand(){return data[PAGE]==2;}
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
        snapshot=supply=work=ItemStack.EMPTY;
        data[MODE]=0;
        data[STATUS]=result.ordinal();
        return true;
    }

    ItemStack spare(Position pos){return tile.spare(pos,data[SOURCE]);}
    ItemStack pinned(){return data[SOURCE]==0?ItemStack.EMPTY:tile.slots.get(data[SOURCE]);}
    static boolean cover(Action a){return a==Action.OPEN||a==Action.CLOSE;}
    static Tool required(Action a,Position p){
        if(cover(a))return Tool.MECHANIC;
        if(a==Action.SCAN)return Tool.METER;
        return a==Action.SERVICE?p.element.tool:p.removalTool();
    }
    static boolean consumes(Action a,Position p){
        return a==Action.INSTALL||a==Action.SERVICE&&p.element.replaceable();
    }
    Element coverElement(){
        Part model=Hardware.part(tile.slots.get(0).getItem());
        return model!=null&&model.kind==Part.Kind.GPU?Element.FAN:Element.BASE;
    }

    // Same predicates on the projected inventory and the authoritative server.
    // In particular, never consult an undiscovered fault to enable/disable an action.
    Result reason(Action a,Position pos){
        ItemStack stack=tile.slots.get(0);
        Part model=Hardware.part(stack.getItem());
        if(model==null||stack.getCount()!=1)return Result.EMPTY;
        if(cover(a)){
            if(!RepairState.covered(model)||RepairState.open(stack)==(a==Action.OPEN))return Result.LOCKED;
            if(a==Action.CLOSE&&RepairState.missing(stack)>0)return Result.INCOMPLETE;
        }else{
            if(pos==null||!pos.model.equals(model.id))return Result.EMPTY;
            if((a==Action.SCAN||a==Action.SERVICE)&&!HardwareDamage.broken(stack))return Result.BROKEN_ONLY;
            if(RepairState.covered(model)&&pos.element!=Element.FAN&&!RepairState.open(stack))return Result.COVERED;
            if(RepairState.vacant(stack,pos)!=(a==Action.INSTALL))return Result.EMPTY;
            if(a==Action.SERVICE){
                if(RepairState.visible(stack,pos)==RepairState.DEAD)return Result.DESTROYED;
                if(RepairState.checked(stack,pos)&&RepairState.visible(stack,pos)==0)return Result.SOUND;
                if(pos.element==Element.BASE&&!RepairState.emptyBase(stack))return Result.STRIP;
                if(pos.element.tool==Tool.HEATER&&RepairState.attempted(stack,pos))return Result.LOCKED;
            }
            if(a==Action.REMOVE&&pos.element==Element.BASE)return Result.LOCKED;
        }
        Tool tool=required(a,pos);
        if(tool==null)return Result.LOCKED;
        if(!tile.has(tool))return Result.TOOL;
        if(a==Action.REMOVE&&tile.freeTray()<0)return Result.NO_ROOM;
        if(consumes(a,pos)&&spare(pos).isEmpty())return pinned().isEmpty()?Result.SPARE:Result.INCOMPATIBLE;
        return Result.IDLE;
    }

    private boolean active(EntityPlayer p){
        return !p.world.isRemote&&p.openContainer==this&&canInteractWith(p)&&p.inventory.getItemStack().isEmpty();
    }
    @Override public boolean enchantItem(EntityPlayer p,int action){
        if(!active(p))return false;
        action&=255;
        if(game!=null)return action==CANCEL&&stop(Result.CANCELLED);
        if(action==TAB||action==DIAGNOSTICS||action==BENCH){
            data[PAGE]=action==TAB?(stand()?0:2):action==DIAGNOSTICS?1:0;
            data[STATUS]=0;
            report[0]=RepairStand.UNTESTED;
            return true;
        }
        if(stand()){
            if(action!=TEST)return false;
            RepairStand.evaluate(tile,report);
            return true;
        }
        if(action>=TRAY&&action<TRAY+RepairTile.STAND-RepairTile.SPARES){
            int slot=RepairTile.SPARES+action-TRAY;
            data[SOURCE]=slot==data[SOURCE]||tile.slots.get(slot).isEmpty()?0:slot;
            data[STATUS]=0;
            return true;
        }
        ItemStack stack=tile.slots.get(0);
        Action op;
        Position pos=null;
        int index=-1;
        if(action==OPEN||action==CLOSE)op=action==OPEN?Action.OPEN:Action.CLOSE;
        else{
            List<Position> layout=layout();
            int base=action>=CHANGE?CHANGE:action>=SCAN?SCAN:START;
            index=action-base;
            if(index<0||index>=layout.size())return false;
            pos=layout.get(index);
            op=base==SCAN?Action.SCAN:base==START?Action.SERVICE:RepairState.vacant(stack,pos)?Action.INSTALL:Action.REMOVE;
        }
        Result blocked=reason(op,pos);
        if(blocked!=Result.IDLE)return stop(blocked);
        if(!cover(op)){
            RepairState.begin(stack,random);
            tile.markDirty();
        }
        work=stack;
        snapshot=stack.copy();
        supply=consumes(op,pos)?spare(pos):ItemStack.EMPTY;
        lastInput=p.world.getTotalWorldTime();
        game=new RepairGame(required(op,pos),index,pos==null?coverElement():pos.element,lastInput,op);
        data[ACTION]=op.ordinal();
        data[MODE]=game.tool.ordinal()+1;
        data[SELECTED]=index+1;
        data[STATUS]=0;
        data[SESSION]=data[SESSION]%32767+1;
        game.write(data,GAME);
        return true;
    }

    // This is the only progress path. A sample is tied to one open window and
    // operation. A late packet after a cancel/restart cannot touch the next part.
    boolean input(EntityPlayer p,int session,int x,int y,int buttons){
        if(game==null||session!=data[SESSION]||!active(p)||buttons<0||buttons>2)return false;
        if((x<0||x>=RepairGame.W||y<0||y>=RepairGame.H)&&!(x==-1&&y==-1&&buttons==0))return false;
        long tick=p.world.getTotalWorldTime();
        if(tick<=lastInput)return false;
        lastInput=tick;
        if(tile.slots.get(0)!=work||!tile.has(game.tool))return stop(Result.CANCELLED);
        game.input(x,y,buttons,tick);
        game.write(data,GAME);
        if(!game.complete())return true;
        Position pos=game.position<0?null:layout().get(game.position);
        Action op=game.action;
        if(!ItemStack.areItemStacksEqual(snapshot,work)||reason(op,pos)!=Result.IDLE||
            consumes(op,pos)&&spare(pos)!=supply)return stop(Result.CANCELLED);
        Result result;
        if(cover(op))result=RepairState.cover(work,op==Action.OPEN);
        else if(op==Action.SCAN)result=RepairState.diagnose(work,pos);
        else if(op==Action.REMOVE){
            int slot=tile.freeTray();
            if(slot<0)return stop(Result.NO_ROOM);
            ItemStack removed=RepairState.remove(work,pos,random);
            if(removed.isEmpty())return stop(Result.LOCKED);
            tile.slots.set(slot,removed);
            result=Result.REMOVED;
        }else{
            Spare chosen=Hardware.variant(supply);
            if(op==Action.INSTALL)result=RepairState.install(work,pos,supply);
            else result=RepairState.finish(work,pos,supply,random);
            if(chosen!=null&&supply.isEmpty()){
                for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++)if(tile.slots.get(i)==supply)tile.slots.set(i,ItemStack.EMPTY);
                if(data[SOURCE]!=0){
                    data[SOURCE]=0;
                    for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++){
                        ItemStack next=tile.slots.get(i);
                        if(Hardware.variant(next)==chosen&&RepairState.fits(pos,next)){data[SOURCE]=i;break;}
                    }
                }
            }
        }
        tile.changed();
        return stop(result);
    }

    @Override public void detectAndSendChanges(){
        super.detectAndSendChanges();
        if(player.world.isRemote)return;
        // Publish the mode last on start, first on stop. Window properties may
        // arrive across a frame boundary; never render a new tool with old data.
        for(int n=0;n<data.length;n++){
            int i=data[MODE]==0?n:(n+1)%data.length;
            if(sent[i]==data[i])continue;
            for(IContainerListener listener:listeners)listener.sendWindowProperty(this,i,data[i]);
            sent[i]=data[i];
        }
        for(int i=0;i<report.length;i++)if(report[i]!=oldReport[i]){
            for(IContainerListener listener:listeners){
                listener.sendWindowProperty(this,REPORT+2*i,report[i]&65535);
                listener.sendWindowProperty(this,REPORT+1+2*i,report[i]>>>16);
            }
            oldReport[i]=report[i];
        }
    }
    @Override public void updateProgressBar(int id,int value){
        if(id>=0&&id<data.length)data[id]=value;
        if(id>=REPORT&&id<REPORT+2*report.length){
            int i=(id-REPORT)/2;
            report[i]=(id-REPORT)%2==0?(report[i]&0xffff0000)|(value&65535):(report[i]&65535)|(value<<16);
        }
    }
}
