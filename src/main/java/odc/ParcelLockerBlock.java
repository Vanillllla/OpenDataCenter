package odc;

import static odc.Blocks.FACING;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockFaceShape;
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

final class ParcelLockerBlock extends Blocks.Oriented {
    // Low bit selects the right column, high bit the upper row, viewed from the front.
    private static final PropertyInteger PART=PropertyInteger.create("part",0,3);
    private boolean dismantling;

    ParcelLockerBlock(){
        super("parcel_locker");
        setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(PART,0));
    }
    @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,PART);}
    @Override public int getMetaFromState(IBlockState s){return super.getMetaFromState(s)|(s.getValue(PART)<<2);}
    @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(PART,(m>>2)&3);}
    @Override public TileEntity createNewTileEntity(World w,int meta){return new ParcelLockerTile();}
    @Override public boolean isFullCube(IBlockState state){return true;}
    @Override public boolean isOpaqueCube(IBlockState state){return true;}
    @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing side){return BlockFaceShape.SOLID;}
    @Override int gui(){return Menus.LOCKER;}

    static BlockPos base(BlockPos p,IBlockState s){
        int part=s.getValue(PART);
        return p.down(part>>1).offset(s.getValue(FACING).rotateY(),part&1);
    }
    private static BlockPos cell(BlockPos root,IBlockState s,int part){
        return root.up(part>>1).offset(s.getValue(FACING).rotateYCCW(),part&1);
    }
    static boolean complete(World w,BlockPos root){
        IBlockState s=w.getBlockState(root);
        if(s.getBlock()!=Hardware.LOCKER||s.getValue(PART)!=0)return false;
        for(int i=1;i<4;i++)if(w.getBlockState(cell(root,s,i))!=s.withProperty(PART,i))return false;
        return true;
    }

    static final class LockerItem extends ItemBlock {
        LockerItem(){super(Hardware.LOCKER);}
        @Override public boolean placeBlockAt(ItemStack stack,EntityPlayer player,World w,BlockPos root,
                EnumFacing side,float x,float y,float z,IBlockState state){
            if(root.getY()+1>=w.getHeight())return false;
            for(int i=1;i<4;i++){
                BlockPos at=cell(root,state,i);
                if(!w.isBlockLoaded(at)||!w.getWorldBorder().contains(at)||!player.canPlayerEdit(at,side,stack)
                    ||!w.getBlockState(at).getBlock().isReplaceable(w,at)||!w.mayPlace(block,at,false,side,player))return false;
            }
            if(!super.placeBlockAt(stack,player,w,root,side,x,y,z,state)||w.getBlockState(root)!=state)return false;
            for(int i=1;i<4;i++)if(!w.setBlockState(cell(root,state,i),state.withProperty(PART,i),11)){
                w.setBlockToAir(root);
                return false;
            }
            if(!w.isRemote)ParcelDelivery.get(w).placed(root);
            return true;
        }
    }
    @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,
            EnumHand hand,EnumFacing side,float x,float y,float z){
        if(player.getHeldItem(hand).getItem() instanceof ItemBlock)return false;
        return super.onBlockActivated(w,p,s,player,hand,side,x,y,z);
    }
    @Override public void breakBlock(World w,BlockPos p,IBlockState s){
        if(!w.isRemote&&!dismantling){
            dismantling=true;
            try{
                BlockPos root=base(p,s);
                ParcelDelivery.get(w).removed(w,root);
                for(int i=0;i<4;i++){
                    BlockPos at=cell(root,s,i);
                    if(!at.equals(p)&&w.getBlockState(at)==s.withProperty(PART,i))w.setBlockToAir(at);
                }
            }finally{dismantling=false;}
        }
        super.breakBlock(w,p,s);
    }
}
