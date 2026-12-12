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

final class RepairMenu extends Container {
    static final int SCAN=1, CANCEL=2, START=3, HIT=64;
    static final int MODE=0, SELECTED=1, STEP=2, TOTAL=3, TARGET=4, STATUS=5;
    final int[] data=new int[6];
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
        for(int i=0;i<RepairTile.SIZE;i++){
            int x=i==0?335:i<RepairTile.SPARES?201+(i-1)*25:195+(i-RepairTile.SPARES)*20;
            int y=i==0?5:i<RepairTile.SPARES?197:239;
            addSlotToContainer(new Slot(tile,i,x,y){
                @Override public boolean isItemValid(ItemStack stack){return tile.isItemValidForSlot(getSlotIndex(),stack);}
                @Override public int getSlotStackLimit(){return getSlotIndex()<RepairTile.SPARES?1:64;}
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

    @Override public ItemStack slotClick(int slot,int button,ClickType type,EntityPlayer p){
        if(!canInteractWith(p)||data[MODE]!=0||slot>=inventorySlots.size()
                ||type!=ClickType.PICKUP && type!=ClickType.QUICK_MOVE)return ItemStack.EMPTY;
        data[STATUS]=0;
        return super.slotClick(slot,button,type,p);
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer p,int index){
        if(!canInteractWith(p)||data[MODE]!=0||index<0||index>=inventorySlots.size())return ItemStack.EMPTY;
        Slot source=getSlot(index);
        ItemStack stack=source.getStack();
        if(stack.isEmpty())return ItemStack.EMPTY;
        ItemStack old=stack.copy();
        if(index<RepairTile.SIZE){
            if(!mergeItemStack(stack,RepairTile.SIZE,inventorySlots.size(),true))return ItemStack.EMPTY;
        }else{
            for(int i=0;i<RepairTile.SIZE;i++){
                Slot dest=getSlot(i);
                if(!dest.isItemValid(stack))continue;
                if(i>=RepairTile.SPARES){
                    mergeItemStack(stack,RepairTile.SPARES,RepairTile.SIZE,false);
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
        Arrays.fill(data,0);
        data[STATUS]=result.ordinal();
        return true;
    }

    @Override public boolean enchantItem(EntityPlayer p,int action){
        if(p.world.isRemote||p.openContainer!=this||!canInteractWith(p)||!p.inventory.getItemStack().isEmpty())return false;
        if(action==CANCEL)return stop(Result.CANCELLED);
        ItemStack stack=tile.slots.get(0);
        if(stack.getCount()!=1||!HardwareDamage.broken(stack))return stop(Result.BROKEN_ONLY);
        List<Position> layout=layout();
        long tick=p.world.getTotalWorldTime();
        if(game==null){
            boolean scan=action==SCAN;
            int index=action-START;
            if(!scan && (index<0||index>=layout.size()))return false;
            Position pos=scan?null:layout.get(index);
            Tool tool=scan?Tool.METER:pos.element.tool;
            if(tool==null || !scan && RepairState.known(stack) && RepairState.visible(stack,pos)!=RepairState.DAMAGED)
                return stop(Result.LOCKED);
            if(!tile.has(tool))return stop(Result.TOOL);
            if(!scan && pos.element.replaceable() && tile.spare(pos).isEmpty())return stop(Result.SPARE);
            RepairState.begin(stack,random);
            tile.markDirty();
            if(!scan && RepairState.locked(stack,pos))return stop(Result.LOCKED);
            work=stack;
            game=new RepairGame(tool,scan?-1:index,layout.size(),random,tick);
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
            ItemStack spare=tile.spare(pos);
            result=RepairState.finish(stack,pos,spare,random);
            if(spare!=ItemStack.EMPTY && spare.isEmpty())
                for(int i=RepairTile.SPARES;i<RepairTile.SIZE;i++)if(tile.slots.get(i)==spare)tile.slots.set(i,ItemStack.EMPTY);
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
    }
    @Override public void updateProgressBar(int id,int value){
        if(id>=0&&id<data.length)data[id]=value;
    }
}
