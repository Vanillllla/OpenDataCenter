package odc;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** Rack cable refunds must start outside the front face in all four orientations. */
public final class LanCableDropTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        for(BlockPos pos:new BlockPos[]{new BlockPos(0,64,0),new BlockPos(-17,5,-32)}){
            for(EnumFacing front:EnumFacing.Plane.HORIZONTAL){
                Vec3d at=LanCables.rackDropPosition(pos,front);
                double dx=at.x-pos.getX()-.5,dz=at.z-pos.getZ()-.5;
                check(Math.abs(dx*front.getXOffset()+dz*front.getZOffset()-.75)<1e-9,"front offset "+front);
                check(Math.abs(dx*front.getZOffset()-dz*front.getXOffset())<1e-9,"centered on front "+front);
                check(at.y==pos.getY()+.5,"drop height");
                check(new BlockPos(at.x,at.y,at.z).equals(pos.offset(front)),"outside rack "+front);
            }
        }
        System.out.println("PASS Rack cable front drop geometry");
    }
}
