package odc;

import static odc.Blocks.FACING;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/** Only the left half owns an inventory. Tool and stand visuals are derived, never saved. */
final class RepairBlock extends Blocks.Oriented {
    private static final PropertyBool RIGHT=PropertyBool.create("right");
    private static final net.minecraft.block.properties.PropertyInteger RIG=net.minecraft.block.properties.PropertyInteger.create("rig",0,7);
    private static final PropertyBool[] TOOLS={PropertyBool.create("a"),PropertyBool.create("b"),PropertyBool.create("c")};

    RepairBlock(){
        super("repair_bench");
        setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(RIGHT,false));
    }
    @Override protected BlockStateContainer createBlockState(){
        return new BlockStateContainer(this,FACING,RIGHT,RIG,TOOLS[0],TOOLS[1],TOOLS[2]);
    }
    @Override public int getMetaFromState(IBlockState s){return super.getMetaFromState(s)|(s.getValue(RIGHT)?4:0);}
    @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(RIGHT,(m&4)!=0);}
    @Override public boolean hasTileEntity(IBlockState s){return !s.getValue(RIGHT);}
    @Override public TileEntity createNewTileEntity(World w,int meta){return (meta&4)==0?new RepairTile():null;}
    @Override int gui(){return Menus.REPAIR;}

    private static BlockPos other(BlockPos p,IBlockState s){
        EnumFacing f=s.getValue(FACING);
        return p.offset(s.getValue(RIGHT)?f.rotateY():f.rotateYCCW());
    }
    private static boolean paired(IBlockState s,IBlockState next){
        return next.getBlock()==s.getBlock() && next.getValue(FACING)==s.getValue(FACING)
            && next.getValue(RIGHT)!=s.getValue(RIGHT);
    }
    static boolean complete(World w,BlockPos root){
        if(!w.isBlockLoaded(root))return false;
        IBlockState s=w.getBlockState(root);
        if(s.getBlock()!=Hardware.REPAIR || s.getValue(RIGHT))return false;
        BlockPos second=other(root,s);
        return w.isBlockLoaded(second)&&paired(s,w.getBlockState(second));
    }
    @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){
        boolean right=s.getValue(RIGHT);
        TileEntity tile=w.getTileEntity(right?other(p,s):p);
        int mask=tile instanceof RepairTile?((RepairTile)tile).modules():0;
        for(int i=0;i<3;i++)s=s.withProperty(TOOLS[i],(mask & (1<<(i+(right?3:0))))!=0);
        return s.withProperty(RIG,(mask>>>(right?9:6))&7);
    }

    static final class BenchItem extends ItemBlock {
        BenchItem(){super(Hardware.REPAIR);}
        @Override public boolean placeBlockAt(ItemStack stack,EntityPlayer player,World w,BlockPos p,
                EnumFacing side,float x,float y,float z,IBlockState s){
            BlockPos second=other(p,s);
            if(!w.isBlockLoaded(second)||!w.getWorldBorder().contains(second)||!player.canPlayerEdit(second,side,stack)
                    ||!w.getBlockState(second).getBlock().isReplaceable(w,second)||!w.mayPlace(block,second,false,side,player))return false;
            if(!super.placeBlockAt(stack,player,w,p,side,x,y,z,s))return false;
            if(w.getBlockState(p).getBlock()!=block)return false;
            if(w.setBlockState(second,s.withProperty(RIGHT,true),11))return true;
            w.setBlockToAir(p);
            return false;
        }
    }

    @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,
            EnumHand hand,EnumFacing face,float x,float y,float z){
        if(face==EnumFacing.UP && player.getHeldItem(hand).getItem() instanceof ItemBlock)return false;
        BlockPos root=s.getValue(RIGHT)?other(p,s):p;
        if(!w.isRemote && !player.isSpectator() && complete(w,root))
            player.openGui(ODC.instance,gui(),w,root.getX(),root.getY(),root.getZ());
        return true;
    }

    @Override public void breakBlock(World w,BlockPos p,IBlockState s){
        // Vanilla harvest drops the clicked half. Removing the mate without harvesting
        // leaves exactly one block drop and one call to the controller inventory drop.
        if(!w.isRemote){
            BlockPos mate=other(p,s);
            if(paired(s,w.getBlockState(mate)))w.setBlockToAir(mate);
        }
        super.breakBlock(w,p,s);
    }
}
