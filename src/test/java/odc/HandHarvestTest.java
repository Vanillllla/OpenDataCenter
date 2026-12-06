package odc;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.math.BlockPos;

/** Check the real block definitions, not a second copy of their configuration. */
public final class HandHarvestTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void hand(Block block,float hardness){
        IBlockState state=block.getDefaultState();
        String id=block.getRegistryName().toString();
        check(state.getMaterial().isToolNotRequired(),id+" can be harvested without a tool");
        check(state.getMaterial().isSolid()&&state.getMaterial().blocksMovement(),id+" retains solid material");
        check(state.getMaterial().getMaterialMapColor()==Material.IRON.getMaterialMapColor(),id+" retains metal map color");
        check(Math.abs(state.getBlockHardness(null,BlockPos.ORIGIN)-hardness)<1e-6,id+" quick hand breaking");
    }
    public static void main(String[] args){
        Bootstrap.register();
        hand(Hardware.LAPTOP_BLOCK,.3f);
        hand(Hardware.DATA_CABLE,.2f);
        hand(Hardware.POWER_CABLE,.2f);
        hand(Hardware.FIBER_CABLE,.2f);
        hand(Hardware.LIQUID_PIPE,.25f);
        check(!Hardware.RELAY.getDefaultState().getMaterial().isToolNotRequired(),"relay unchanged");
        check(!Hardware.RACK.getDefaultState().getMaterial().isToolNotRequired(),"rack unchanged");
        System.out.println("PASS HandHarvestTest: laptop and four cable/pipe blocks");
    }
}
