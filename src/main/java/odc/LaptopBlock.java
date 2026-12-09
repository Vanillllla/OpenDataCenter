package odc;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.Rotation;
import net.minecraft.util.Mirror;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/** Decorative, unpowered laptop. No tile entity or infrastructure graph membership. */
final class LaptopBlock extends Block {
    static final PropertyDirection FACING=PropertyDirection.create("facing",EnumFacing.Plane.HORIZONTAL);
    // Exact scaled model bounds in sixteenths of a block; model front points north.
    private static final AxisAlignedBB OUTLINE=box(2.4,0,2.8,13.6,9.12,13.2);
    private static final AxisAlignedBB[] SOLIDS={
        box(2.4,0,2.8,13.6,1.12,13.2),
        box(2.4,1.12,12,13.6,9.12,13.04),
        box(3.2,1.12,11.52,5.6,1.6,12.08),
        box(10.4,1.12,11.52,12.8,1.6,12.08)
    };
    LaptopBlock(){
        super(Blocks.HAND_HARVEST_METAL);
        setRegistryName(ODC.ID,"laptop");setTranslationKey("odc.laptop");
        setCreativeTab(Hardware.TAB);setHardness(0.3f);setResistance(3.0f);
        setSoundType(SoundType.METAL);setLightOpacity(0);
        setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(CryptoPort.CONNECTED,false));
    }
    private static AxisAlignedBB box(double x,double y,double z,double X,double Y,double Z){return new AxisAlignedBB(x/16,y/16,z/16,X/16,Y/16,Z/16);}
    private static AxisAlignedBB rotate(AxisAlignedBB b,EnumFacing f){
        switch(f){
            case EAST:return new AxisAlignedBB(1-b.maxZ,b.minY,b.minX,1-b.minZ,b.maxY,b.maxX);
            case SOUTH:return new AxisAlignedBB(1-b.maxX,b.minY,1-b.maxZ,1-b.minX,b.maxY,1-b.minZ);
            case WEST:return new AxisAlignedBB(b.minZ,b.minY,1-b.maxX,b.maxZ,b.maxY,1-b.minX);
            default:return b;
        }
    }
    @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,CryptoPort.CONNECTED);}
    @Override public IBlockState getStateFromMeta(int m){return getDefaultState().withProperty(FACING,EnumFacing.byHorizontalIndex(m&3));}
    @Override public int getMetaFromState(IBlockState s){return s.getValue(FACING).getHorizontalIndex();}
    @Override public IBlockState withRotation(IBlockState s,Rotation r){return s.withProperty(FACING,r.rotate(s.getValue(FACING)));}
    @Override public IBlockState withMirror(IBlockState s,Mirror m){return s.withRotation(m.toRotation(s.getValue(FACING)));}
    @Override public IBlockState getStateForPlacement(World w,BlockPos pos,EnumFacing side,float x,float y,float z,int meta,EntityLivingBase e){
        return getDefaultState().withProperty(FACING,e.getHorizontalFacing().getOpposite());
    }
    private boolean supported(World w,BlockPos p){return w.isSideSolid(p.down(),EnumFacing.UP);}
    @Override public boolean canPlaceBlockAt(World w,BlockPos p){return super.canPlaceBlockAt(w,p)&&supported(w,p);}
    @Override public void neighborChanged(IBlockState s,World w,BlockPos p,Block b,BlockPos from){
        if(!w.isRemote&&!supported(w,p)){dropBlockAsItem(w,p,s,0);w.setBlockToAir(p);}
    }
    @Override public boolean isOpaqueCube(IBlockState s){return false;}
    @Override public boolean isFullCube(IBlockState s){return false;}
    @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing f){return BlockFaceShape.UNDEFINED;}
    @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return rotate(OUTLINE,s.getValue(FACING));}
    @Override public void addCollisionBoxToList(IBlockState s,World w,BlockPos p,AxisAlignedBB query,List<AxisAlignedBB> out,@Nullable Entity entity,boolean actual){
        for(AxisAlignedBB b:SOLIDS)addCollisionBoxToList(p,query,out,rotate(b,s.getValue(FACING)));
    }
    @Override public boolean hasTileEntity(IBlockState s){return true;}
    @Override public net.minecraft.tileentity.TileEntity createTileEntity(World w,IBlockState s){return new LaptopTile();}
    @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){
        net.minecraft.tileentity.TileEntity t=w.getTileEntity(p);
        return s.withProperty(CryptoPort.CONNECTED,t instanceof LaptopTile&&((LaptopTile)t).usb.present());
    }
    @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase placer,net.minecraft.item.ItemStack item){
        super.onBlockPlacedBy(w,p,s,placer,item);
        if(!w.isRemote){LaptopTile t=LaptopTile.ensure(w,p);if(t!=null){t.cart(OdnsCart.readItem(item));t.omazonCart(OmazonCart.readItem(item));}}
    }
    // Forge keeps the tile alive until harvestBlock/getDrops has copied the cart.
    @Override public boolean removedByPlayer(IBlockState s,World w,BlockPos p,EntityPlayer player,boolean willHarvest){
        if(willHarvest)return true;
        return super.removedByPlayer(s,w,p,player,false);
    }
    @Override public void harvestBlock(World w,EntityPlayer player,BlockPos p,IBlockState s,@Nullable net.minecraft.tileentity.TileEntity tile,net.minecraft.item.ItemStack tool){
        try{super.harvestBlock(w,player,p,s,tile,tool);}finally{w.setBlockToAir(p);}
    }
    @Override public boolean canSilkHarvest(World w,BlockPos p,IBlockState s,EntityPlayer player){return false;}
    @Override public void getDrops(net.minecraft.util.NonNullList<net.minecraft.item.ItemStack> drops,IBlockAccess w,BlockPos p,IBlockState s,int fortune){
        net.minecraft.item.ItemStack item=new net.minecraft.item.ItemStack(Hardware.LAPTOP);
        net.minecraft.tileentity.TileEntity t=w.getTileEntity(p);
        if(t instanceof LaptopTile){
            LaptopTile laptop=(LaptopTile)t;
            OdnsCart cart=laptop.cart();
            if(!cart.lines.isEmpty()||cart.locked())OdnsCart.writeItem(item,cart);
            OmazonCart omazon=laptop.omazonCart();
            if(!omazon.lines.isEmpty()||omazon.locked())OmazonCart.writeItem(item,omazon);
        }
        drops.add(item);
    }
    @Override public void breakBlock(World w,BlockPos p,IBlockState s){
        net.minecraft.tileentity.TileEntity t=w.getTileEntity(p);
        if(!w.isRemote&&t instanceof LaptopTile)((LaptopTile)t).usb.drop(t);
        super.breakBlock(w,p,s);w.removeTileEntity(p);
    }
    @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){
        if(player.isSpectator())return false;
        if(CryptoInteraction.handles(player,hand))return CryptoInteraction.interact(w,p,player);
        if(!w.isRemote){LaptopTile.ensure(w,p);player.openGui(ODC.instance,Menus.LAPTOP_BLOCK,w,p.getX(),p.getY(),p.getZ());}
        return true;
    }
}
