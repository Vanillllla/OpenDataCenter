package odc;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Server events and common geometry; independent of the client audio classes. */
final class PowerAudioEvents {
    private PowerAudioEvents(){}

    static Vec3d center(TileEntity tile){
        BlockPos p=tile.getPos();
        World w=tile.getWorld();
        if(tile instanceof Tiles.Transformer&&w!=null&&w.isBlockLoaded(p)&&
            w.getBlockState(p).getBlock() instanceof Blocks.Transformer){
            EnumFacing right=w.getBlockState(p).getValue(Blocks.FACING).rotateY();
            return new Vec3d(p.getX()+.5+right.getXOffset()*.5,p.getY()+1,p.getZ()+.5+right.getZOffset()*.5);
        }
        return new Vec3d(p.getX()+.5,p.getY()+.5,p.getZ()+.5);
    }

    static void observe(Tiles.Transformer tile){
        World w=tile.getWorld();
        if(w==null||w.isRemote)return;
        boolean working=PowerAudioState.working(tile.enabled,tile.powerLamp,
            Blocks.Transformer.complete(w,tile.getPos()));
        int event=tile.audioState.observe(working);
        if(event!=PowerAudioState.NONE&&workingOrPresent(tile))RackAudioPackets.publishPower(tile,event);
    }

    private static boolean workingOrPresent(TileEntity tile){
        World w=tile.getWorld();
        return w!=null&&!tile.isInvalid()&&w.isBlockLoaded(tile.getPos())&&w.getTileEntity(tile.getPos())==tile;
    }

    /** Choose one real protection source, including across saved-grid fragments.
     * A battery can emit the grid trip only; it has no loop or switch sounds. */
    static Tiles.Owned anchor(Tiles.Owned previous,PowerGrid.Source source){
        if(!(source instanceof Tiles.Transformer)&&!(source instanceof Tiles.Battery))return previous;
        Tiles.Owned candidate=(Tiles.Owned)source;
        if(!workingOrPresent(candidate))return previous;
        if(candidate instanceof Tiles.Transformer&&!Blocks.Transformer.complete(candidate.getWorld(),candidate.getPos()))return previous;
        if(previous==null)return candidate;
        boolean a=candidate instanceof Tiles.Transformer,b=previous instanceof Tiles.Transformer;
        if(a!=b)return a?candidate:previous;
        return candidate.getPos().toLong()<previous.getPos().toLong()?candidate:previous;
    }

    static void trip(Tiles.Owned anchor){
        if(anchor==null||!workingOrPresent(anchor)||anchor.getWorld().isRemote)return;
        long tick=anchor.getWorld().getTotalWorldTime();
        if(!PowerAudioState.allowTrip(anchor.lastAudioTrip,tick))return;
        anchor.lastAudioTrip=tick;
        RackAudioPackets.publishPower(anchor,PowerAudioState.TRIP);
    }
}
