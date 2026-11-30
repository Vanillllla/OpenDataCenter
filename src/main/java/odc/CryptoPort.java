package odc;

import java.io.IOException;
import java.util.UUID;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** One actual item, stored only by its physical tile. Client tile updates contain presence only. */
final class CryptoPort {
    static final PropertyBool CONNECTED=PropertyBool.create("usb");
    private static final String STORAGE="CryptoUSB",VISIBLE="USBPresent";
    private ItemStack stack=ItemStack.EMPTY;
    private UUID revision=UUID.randomUUID();
    private boolean visual;
    ItemStack stack(){return stack;}
    UUID revision(){return revision;}
    boolean present(){return visual||!stack.isEmpty();}
    static boolean accepts(ItemStack s){return CryptoKeyAccess.isKey(s);}
    void read(NBTTagCompound n){
        stack=n.hasKey(STORAGE,10)?new ItemStack(n.getCompoundTag(STORAGE)):ItemStack.EMPTY;
        visual=n.getBoolean(VISIBLE);revision=UUID.randomUUID();
    }
    void write(NBTTagCompound n){n.removeTag(STORAGE);n.removeTag(VISIBLE);if(!stack.isEmpty())n.setTag(STORAGE,stack.writeToNBT(new NBTTagCompound()));}
    NBTTagCompound publicTag(NBTTagCompound n){n.removeTag(STORAGE);n.setBoolean(VISIBLE,present());return n;}
    private void changed(TileEntity tile){
        revision=UUID.randomUUID();visual=false;tile.markDirty();
        World w=tile.getWorld();
        if(w!=null&&!w.isRemote){net.minecraft.block.state.IBlockState state=w.getBlockState(tile.getPos());w.notifyBlockUpdate(tile.getPos(),state,state,3);}
    }
    String insert(TileEntity tile,EntityPlayerMP p,int index)throws IOException{
        if(!stack.isEmpty())return "OCCUPIED";
        if(index<0||index>=p.inventory.mainInventory.size())return "INVALID";
        ItemStack held=p.inventory.mainInventory.get(index);if(!accepts(held))return "INVALID";
        // Save the pending credential before transferring possession. Vanilla saves are not transactional.
        if(CryptoKeyAccess.prepare(p.world,held)==CryptoKeyAccess.State.PENDING){
            p.inventory.markDirty();p.getServerWorld().getSaveHandler().getPlayerNBTManager().writePlayerData(p);
        }
        p.inventory.mainInventory.set(index,ItemStack.EMPTY);stack=held;changed(tile);
        p.inventory.markDirty();p.inventoryContainer.detectAndSendChanges();
        return activate(tile);
    }
    String activate(TileEntity tile)throws IOException{
        if(stack.isEmpty())return "EMPTY";
        if(!accepts(stack))return "INVALID";
        if(CryptoKeyAccess.state(stack)==CryptoKeyAccess.State.EMPTY){CryptoKeyAccess.prepare(tile.getWorld(),stack);changed(tile);}
        if(CryptoKeyAccess.state(stack)==CryptoKeyAccess.State.PENDING){
            if(CryptoKeyAccess.initialize(tile.getWorld(),stack)==null)return "INVALID";
            changed(tile);
        }
        return CryptoKeyAccess.authenticate(tile.getWorld(),stack)!=null?"OK":"INVALID";
    }
    String extract(TileEntity tile,EntityPlayerMP p){
        if(stack.isEmpty())return "EMPTY";
        int index=p.inventory.getFirstEmptyStack();if(index<0||index>=p.inventory.mainInventory.size())return "FULL";
        ItemStack value=stack;stack=ItemStack.EMPTY;changed(tile);
        p.inventory.mainInventory.set(index,value);p.inventory.markDirty();p.inventoryContainer.detectAndSendChanges();return "OK";
    }
    void drop(TileEntity tile){
        World w=tile.getWorld();if(w==null||w.isRemote||stack.isEmpty())return;
        ItemStack value=stack;stack=ItemStack.EMPTY;changed(tile);
        net.minecraft.util.math.BlockPos p=tile.getPos();
        EntityItem entity=new EntityItem(w,p.getX()+.5,p.getY()+.5,p.getZ()+.5,value);entity.setDefaultPickupDelay();w.spawnEntity(entity);
    }
}
