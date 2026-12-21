package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;
import net.minecraft.util.math.BlockPos;
import java.util.UUID;

/** Forge window is the server session. It exposes no inventory slots or monetary operations. */
final class LaptopMenu extends Container {
    private final EntityPlayer player;
    private final World world;
    private final EnumHand hand;
    private final int slot;
    private final BlockPos placed;
    private final ItemStack heldLaptop;
    private final UUID sessionId=UUID.randomUUID();
    private boolean closed;
    final CryptoSession crypto=new CryptoSession();
    final ExchangeSession exchange=new ExchangeSession();
    final net.minecraft.tileentity.TileEntity placedTile;
    int lastExchangeSerial;
    long lastExchangeRead=Long.MIN_VALUE;
    boolean omazonCached;UUID omazonNonce;long omazonTick;int omazonRequests;
    UUID marketNonce,starterNonce;
    UUID componentNonce;
    long lastComponentOpen=Long.MIN_VALUE;
    boolean starterReady;
    long lastStarterRequest=Long.MIN_VALUE;
    long lastMarketRequest=Long.MIN_VALUE;
    private LaptopMenu(EntityPlayer player,World world,EnumHand hand){
        this.player=player;this.world=world;this.hand=hand;slot=player.inventory.currentItem;heldLaptop=player.getHeldItem(hand);placed=null;placedTile=null;
    }
    private LaptopMenu(EntityPlayer player,World world,BlockPos placed){this.player=player;this.world=world;this.placed=placed.toImmutable();hand=null;slot=-1;heldLaptop=ItemStack.EMPTY;placedTile=world.isRemote?world.getTileEntity(placed):LaptopTile.ensure(world,placed);}
    static LaptopMenu openPlaced(EntityPlayer player,World world,BlockPos pos){
        if(player==null||world==null||pos==null||player.world!=world)return null;
        LaptopMenu menu=new LaptopMenu(player,world,pos);return menu.canInteractWith(player)?menu:null;
    }
    static LaptopMenu open(EntityPlayer player,World world,int handIndex){
        if(player==null||world==null||player.world!=world||handIndex<0||handIndex>=EnumHand.values().length)return null;
        LaptopMenu menu=new LaptopMenu(player,world,EnumHand.values()[handIndex]);
        return menu.canInteractWith(player)?menu:null;
    }
    @Override public boolean canInteractWith(EntityPlayer p){
        if(p!=player||p.world!=world)return false;
        if(placed!=null)return LaptopShell.placedSessionValid(closed,p.isEntityAlive(),p.isSpectator(),
            world.isBlockLoaded(placed)&&world.getBlockState(placed).getBlock()==Hardware.LAPTOP_BLOCK&&(world.isRemote||placedTile!=null&&world.getTileEntity(placed)==placedTile),
            p.getDistanceSq(placed.getX()+.5,placed.getY()+.5,placed.getZ()+.5));
        ItemStack stack=p.getHeldItem(hand);
        return LaptopShell.sessionValid(closed,p.isEntityAlive(),p.isSpectator(),!stack.isEmpty()&&stack.getItem()==Hardware.LAPTOP,
            (hand!=EnumHand.MAIN_HAND||slot==p.inventory.currentItem)&&(world.isRemote||stack==heldLaptop));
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
    boolean hasUsb(){return placed!=null;}
    LaptopTile usbTile(){return placedTile instanceof LaptopTile?(LaptopTile)placedTile:null;}
    OdnsCart marketCart(){
        if(world.isRemote||!canInteractWith(player))throw new IllegalStateException("Inactive laptop");
        return placed!=null?usbTile().cart():OdnsCart.readItem(heldLaptop);
    }
    void marketCart(OdnsCart value){
        if(world.isRemote||!canInteractWith(player))throw new IllegalStateException("Inactive laptop");
        if(placed!=null)usbTile().cart(value);
        else{
            OdnsCart.writeItem(heldLaptop,value);
            syncHeldLaptop();
        }
    }
    OmazonCart omazonCart(){
        if(world.isRemote||!canInteractWith(player))throw new IllegalStateException("Inactive laptop");
        return placed!=null?usbTile().omazonCart():OmazonCart.readItem(heldLaptop);
    }
    void omazonCart(OmazonCart value){
        if(world.isRemote||!canInteractWith(player))throw new IllegalStateException("Inactive laptop");
        if(placed!=null)usbTile().omazonCart(value);
        else{
            OmazonCart.writeItem(heldLaptop,value);
            syncHeldLaptop();
        }
    }
    private void syncHeldLaptop(){
        player.inventory.markDirty();
        if(player instanceof EntityPlayerMP){
            EntityPlayerMP mp=(EntityPlayerMP)player;
            mp.connection.sendPacket(new net.minecraft.network.play.server.SPacketSetSlot(-2,hand==EnumHand.MAIN_HAND?slot:40,heldLaptop.copy()));
            mp.inventoryContainer.detectAndSendChanges();
        }
    }
    // Window properties are signed 16-bit packets. Split coordinates so long
    // distances from the world origin survive the trip to the laptop.
    private final int[] delivery=new int[4];
    private long nextLockerCheck;
    boolean hasLocker(){return delivery[3]>0;}
    Object[] lockerDetails(){return new Object[]{delivery[0],delivery[1],delivery[2],delivery[3]};}
    @Override public void detectAndSendChanges(){
        super.detectAndSendChanges();
        if(world.isRemote||listeners.isEmpty()||world.getTotalWorldTime()<nextLockerCheck)return;
        nextLockerCheck=world.getTotalWorldTime()+20;
        BlockPos at=ParcelDelivery.get(world).nearest(player);
        int[] values=at==null?new int[4]:new int[]{at.getX(),at.getY(),at.getZ(),ODC.deliverySeconds};
        for(int i=0;i<values.length;i++)if(delivery[i]!=values[i]){
            delivery[i]=values[i];
            for(net.minecraft.inventory.IContainerListener listener:listeners){
                listener.sendWindowProperty(this,2*i,values[i]&65535);
                listener.sendWindowProperty(this,2*i+1,values[i]>>>16);
            }
        }
    }
    @Override public void updateProgressBar(int id,int value){
        if(id<0||id>=delivery.length*2)return;
        int i=id/2;
        delivery[i]=id%2==0?(delivery[i]&0xffff0000)|(value&65535):(delivery[i]&65535)|(value<<16);
    }
    UUID sessionId(){return sessionId;}
    @Override public ItemStack transferStackInSlot(EntityPlayer player,int index){return ItemStack.EMPTY;}
    @Override public boolean enchantItem(EntityPlayer player,int id){return false;}
    @Override public void onContainerClosed(EntityPlayer p){closed=true;crypto.invalidate();exchange.close();super.onContainerClosed(p);}
}
