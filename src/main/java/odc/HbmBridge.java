package odc;

import api.hbm.energy.IEnergyConnector;
import api.hbm.energy.IEnergyConductor;
import api.hbm.energy.IPowerNet;
import com.hbm.lib.ForgeDirection;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/** Optional native HE push adapter; no private fields or fabricated extraction. */
final class HbmBridge {
    static void disconnect(Tiles.Transformer t){
        IPowerNet previous=(IPowerNet)t.hbmNetwork;t.hbmNetwork=null;
        if(previous!=null&&previous.isSubscribed(t))previous.unsubscribe(t);
    }
    static void subscribe(Tiles.Transformer t){
        IPowerNet next=null;
        if(t.isLoaded()&&Blocks.Transformer.complete(t.getWorld(),t.getPos())){
            EnumFacing side=t.inputSide();BlockPos p=t.getPos().offset(side);
            if(t.getWorld().isBlockLoaded(p)){
                TileEntity tile=t.getWorld().getTileEntity(p);
                if(tile instanceof IEnergyConductor&&Network.live(t.getWorld(),tile)){
                    IEnergyConductor conductor=(IEnergyConductor)tile;IPowerNet candidate=conductor.getPowerNet();
                    if(candidate!=null&&candidate.isValid()&&conductor.canConnect(ForgeDirection.getOrientation(side.getOpposite())))next=candidate;
                }
            }
        }
        if(t.hbmNetwork!=next){disconnect(t);t.hbmNetwork=next;}
        // HBM may remove an unloaded subscriber or rebuild the network. Even
        // a previously known network must be checked again after every tick.
        if(next!=null&&!next.isSubscribed(t))next.subscribe(t);
    }
}
