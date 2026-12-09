package odc;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Non-ticking storage for a placed laptop only. */
public final class LaptopTile extends TileEntity {
    final CryptoPort usb=new CryptoPort();
    private OmazonCart omazonCart=OmazonCart.empty();
    OmazonCart omazonCart(){return omazonCart;}
    void omazonCart(OmazonCart value){omazonCart=value;markDirty();}
    private OdnsCart cart=OdnsCart.empty();
    OdnsCart cart(){return cart;}
    void cart(OdnsCart value){cart=value;markDirty();}
    static LaptopTile ensure(World w,BlockPos p){
        if(w==null||!w.isBlockLoaded(p)||w.getBlockState(p).getBlock()!=Hardware.LAPTOP_BLOCK)return null;
        TileEntity t=w.getTileEntity(p);
        if(t==null&&!w.isRemote){t=new LaptopTile();w.setTileEntity(p,t);t.markDirty();}
        return t instanceof LaptopTile?(LaptopTile)t:null;
    }
    @Override public boolean onlyOpsCanSetNbt(){return true;}
    @Override public void readFromNBT(NBTTagCompound n){super.readFromNBT(n);usb.read(n);cart=OdnsCart.read(n);omazonCart=OmazonCart.read(n);}
    @Override public NBTTagCompound writeToNBT(NBTTagCompound n){super.writeToNBT(n);usb.write(n);OdnsCart.store(n,cart);OmazonCart.store(n,omazonCart);return n;}
    @Override public NBTTagCompound getUpdateTag(){NBTTagCompound n=usb.publicTag(writeToNBT(new NBTTagCompound()));n.removeTag(OdnsCart.KEY);n.removeTag(OmazonCart.KEY);return n;}
    @Override public SPacketUpdateTileEntity getUpdatePacket(){return new SPacketUpdateTileEntity(pos,0,getUpdateTag());}
    @Override public void onDataPacket(NetworkManager manager,SPacketUpdateTileEntity packet){boolean before=usb.present();readFromNBT(packet.getNbtCompound());if(world!=null){if(world.isRemote)RenderStats.add(RenderStats.Metric.TILE_PACKETS,1);if(before!=usb.present())Tiles.renderUpdate(world,pos,pos);else if(world.isRemote)RenderStats.add(RenderStats.Metric.SKIPPED_REBUILD_REQUESTS,1);}}
}
