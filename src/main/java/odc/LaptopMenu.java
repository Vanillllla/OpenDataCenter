package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;
import java.util.UUID;

/** Forge window is the server session. It exposes no inventory slots or monetary operations. */
final class LaptopMenu extends Container {
    private final EntityPlayer player;
    private final World world;
    private final EnumHand hand;
    private final int slot;
    private final UUID sessionId=UUID.randomUUID();
    private boolean closed;
    UUID marketNonce;
    long lastMarketRequest=Long.MIN_VALUE;
    private LaptopMenu(EntityPlayer player,World world,EnumHand hand){
        this.player=player;this.world=world;this.hand=hand;slot=player.inventory.currentItem;
    }
    static LaptopMenu open(EntityPlayer player,World world,int handIndex){
        if(player==null||world==null||player.world!=world||handIndex<0||handIndex>=EnumHand.values().length)return null;
        LaptopMenu menu=new LaptopMenu(player,world,EnumHand.values()[handIndex]);
        return menu.canInteractWith(player)?menu:null;
    }
    @Override public boolean canInteractWith(EntityPlayer p){
        if(p!=player||p.world!=world)return false;
        ItemStack stack=p.getHeldItem(hand);
        return LaptopShell.sessionValid(closed,p.isEntityAlive(),p.isSpectator(),!stack.isEmpty()&&stack.getItem()==Hardware.LAPTOP,
            hand!=EnumHand.MAIN_HAND||slot==p.inventory.currentItem);
    }
    /** Future server handlers must call this after scheduling onto the server thread.
     * The connection supplies the player; window ID and active container are not sufficient alone.
     * A future request token/quote protocol must separately prevent replay of purchases.
     */
    static LaptopMenu active(EntityPlayerMP p,int window){
        if(p==null||p.world.isRemote||!(p.openContainer instanceof LaptopMenu))return null;
        LaptopMenu menu=(LaptopMenu)p.openContainer;
        return menu.windowId==window&&menu.canInteractWith(p)?menu:null;
    }
    UUID sessionId(){return sessionId;}
    @Override public ItemStack transferStackInSlot(EntityPlayer player,int index){return ItemStack.EMPTY;}
    @Override public boolean enchantItem(EntityPlayer player,int id){return false;}
    @Override public void onContainerClosed(EntityPlayer p){closed=true;super.onContainerClosed(p);}
}
