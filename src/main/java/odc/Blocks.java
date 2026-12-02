package odc;

import net.minecraft.block.*;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.*;
import net.minecraft.block.state.*;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import javax.annotation.Nullable;

final class Blocks {
    static final PropertyDirection FACING=PropertyDirection.create("facing",EnumFacing.Plane.HORIZONTAL);
    static final PropertyInteger PART=PropertyInteger.create("part",0,2);
    static final PropertyBool UPPER=PropertyBool.create("upper");
    static final PropertyBool ACTIVE=PropertyBool.create("active");
    static final PropertyBool[] LINK={PropertyBool.create("down"),PropertyBool.create("up"),PropertyBool.create("north"),PropertyBool.create("south"),PropertyBool.create("west"),PropertyBool.create("east")};
    static abstract class Oriented extends BlockContainer {
        Oriented(String id){super(Material.IRON);setRegistryName(ODC.ID,id);setTranslationKey(ODC.ID+"."+id);setHardness(2.5f);setResistance(8);setSoundType(SoundType.METAL);setCreativeTab(Hardware.TAB);}
        @Override public EnumBlockRenderType getRenderType(IBlockState s){return EnumBlockRenderType.MODEL;}
        @Override public IBlockState getStateFromMeta(int m){return getDefaultState().withProperty(FACING,EnumFacing.byHorizontalIndex(m&3));}
        @Override public int getMetaFromState(IBlockState s){return s.getValue(FACING).getHorizontalIndex();}
        @Override public IBlockState getStateForPlacement(World w,BlockPos p,EnumFacing face,float x,float y,float z,int meta,EntityLivingBase e){return getDefaultState().withProperty(FACING,e.getHorizontalFacing().getOpposite());}
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack item){super.onBlockPlacedBy(w,p,s,e,item);Network.invalidate(w);if(!w.isRemote&&e instanceof EntityPlayer){TileEntity t=w.getTileEntity(p);if(t instanceof Tiles.Owned)((Tiles.Owned)t).setOwner(((EntityPlayer)e).getUniqueID());}}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){TileEntity t=w.getTileEntity(p);if(!w.isRemote&&t instanceof Tiles.NetworkTerminal)PhysicalNetwork.removeUplinks(w,p,((Tiles.NetworkTerminal)t).networkId);if(!w.isRemote&&t instanceof Tiles.InventoryTile)InventoryHelper.dropInventoryItems(w,p,(Tiles.InventoryTile)t);super.breakBlock(w,p,s);Network.invalidate(w);PowerState.changed(w,p,true);OfflineState.invalidateAt(w,p);PhysicalNetwork.blockRemoved(w,p,this);}
        @Override public void onBlockAdded(World w,BlockPos p,IBlockState s){super.onBlockAdded(w,p,s);Network.invalidate(w);PowerState.changed(w,p,true);OfflineState.invalidateAt(w,p);PhysicalNetwork.blockAdded(w,p,this);}
        @Override public boolean isOpaqueCube(IBlockState s){return false;}
        @Override public boolean isFullCube(IBlockState s){return false;}
        @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing f){return BlockFaceShape.UNDEFINED;}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){
            if(!w.isRemote){TileEntity t=w.getTileEntity(p);if(t instanceof Tiles.Owned&&((Tiles.Owned)t).owner==null)((Tiles.Owned)t).setOwner(player.getUniqueID());if(t instanceof Tiles.Owned&&!((Tiles.Owned)t).allows(player)){player.sendStatusMessage(new net.minecraft.util.text.TextComponentString("Access denied: owner only"),true);return true;}int id=gui();if(id>=0)player.openGui(ODC.instance,id,w,p.getX(),p.getY(),p.getZ());}return true;
        }
        abstract int gui();
    }
    static final class Rack extends Oriented {
        final boolean glass;
        Rack(String id,boolean glass){super(id);this.glass=glass;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(PART,0));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,PART);}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){TileEntity t=w.getTileEntity(p);return s.withProperty(PART,t instanceof Tiles.Rack?((Tiles.Rack)t).role==1?1:((Tiles.Rack)t).role==-1?2:0:0);}
        @Override public BlockRenderLayer getRenderLayer(){return BlockRenderLayer.CUTOUT;}
        @Override public TileEntity createNewTileEntity(World w,int meta){return new Tiles.Rack();}
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack i){super.onBlockPlacedBy(w,p,s,e,i);RackMultiblock.placed(w,p);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){RackMultiblock.breakRack(w,p);super.breakBlock(w,p,s);}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){if(hand==EnumHand.MAIN_HAND){if(LiquidNetwork.interact(w,p,s,player,side))return true;return RackInteraction.interact(w,p,player,side,x,y,z);}return true;}
        @Override int gui(){return 0;}
    }
    /** The model is derived from the real inventory, never from a second saved item. */
    /** Two horizontal cells, one liquid endpoint and one electrical load. Facing is the pipe end. */
    static final class Chiller extends Oriented {
        final int tier;
        private static final ThreadLocal<Boolean> dismantling=ThreadLocal.withInitial(()->false);
        Chiller(int tier){super("liquid_chiller_t"+tier);this.tier=tier;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(ACTIVE,false).withProperty(UPPER,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,ACTIVE,UPPER);}
        @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(UPPER,(m&4)!=0);}
        @Override public int getMetaFromState(IBlockState s){return super.getMetaFromState(s)|(s.getValue(UPPER)?4:0);}
        @Override public boolean hasTileEntity(IBlockState s){return !s.getValue(UPPER);}
        @Nullable @Override public TileEntity createNewTileEntity(World w,int meta){return (meta&4)==0?new Tiles.Chiller():null;}
        static BlockPos base(IBlockAccess w,BlockPos p){IBlockState s=w.getBlockState(p);return s.getBlock() instanceof Chiller&&s.getValue(UPPER)?p.offset(s.getValue(FACING)):p;}
        static BlockPos tail(BlockPos p,EnumFacing facing){return p.offset(facing.getOpposite());}
        static boolean matches(IBlockAccess w,BlockPos p,Block b,EnumFacing f,boolean tail){IBlockState s=w.getBlockState(p);return s.getBlock()==b&&s.getValue(FACING)==f&&s.getValue(UPPER)==tail;}
        static boolean complete(World w,BlockPos p){if(!w.isBlockLoaded(p))return false;IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof Chiller)||s.getValue(UPPER))return false;BlockPos q=tail(p,s.getValue(FACING));return w.isBlockLoaded(q)&&matches(w,q,s.getBlock(),s.getValue(FACING),true);}
        static boolean liquidFace(IBlockAccess w,BlockPos p,EnumFacing side){IBlockState s=w.getBlockState(p);return s.getBlock() instanceof Chiller&&LiquidCore.liquidFace(s.getValue(UPPER),side==s.getValue(FACING));}
        static boolean powerFace(IBlockAccess w,BlockPos p,EnumFacing side){IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof Chiller))return false;EnumFacing f=s.getValue(FACING);return LiquidCore.powerFace(s.getValue(UPPER),side==f,side==f.getOpposite());}
        boolean canPlaceStructure(World w,BlockPos p,IBlockState s,EntityPlayer player,ItemStack item,EnumFacing side){
            BlockPos q=tail(p,s.getValue(FACING));
            for(BlockPos at:new BlockPos[]{p,q})if(!w.isBlockLoaded(at)||!player.canPlayerEdit(at,side,item)||!w.mayPlace(this,at,false,side,player)||!w.getBlockState(at).getBlock().isReplaceable(w,at))return false;
            return true;
        }
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack item){
            super.onBlockPlacedBy(w,p,s,e,item);if(!w.isRemote&&!s.getValue(UPPER)){w.setBlockState(tail(p,s.getValue(FACING)),s.withProperty(UPPER,true),3);Network.invalidate(w);LiquidNetwork.invalidate(w);}
        }
        @Override public void onBlockAdded(World w,BlockPos p,IBlockState s){super.onBlockAdded(w,p,s);LiquidNetwork.invalidate(w);}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){TileEntity t=w.getTileEntity(base(w,p));return s.withProperty(ACTIVE,t instanceof Tiles.Chiller&&((Tiles.Chiller)t).online);}
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random r,int fortune){return s.getValue(UPPER)?net.minecraft.init.Items.AIR:super.getItemDropped(s,r,fortune);}
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){if(!w.isRemote&&player.capabilities.isCreativeMode&&s.getValue(UPPER)){BlockPos q=p.offset(s.getValue(FACING));if(matches(w,q,this,s.getValue(FACING),false))w.setBlockToAir(q);}super.onBlockHarvested(w,p,s,player);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){
            if(!w.isRemote&&!dismantling.get()){dismantling.set(true);try{EnumFacing f=s.getValue(FACING);boolean rear=s.getValue(UPPER);BlockPos q=rear?p.offset(f):tail(p,f);if(matches(w,q,this,f,!rear)){if(rear)w.destroyBlock(q,true);else w.setBlockToAir(q);}}finally{dismantling.remove();}}
            super.breakBlock(w,p,s);LiquidNetwork.invalidate(w);
        }
        @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
        @Override public void randomDisplayTick(IBlockState s,World w,BlockPos p,java.util.Random random){
            if(!getActualState(s,w,p).getValue(ACTIVE)||random.nextInt(3)!=0||!ClientGraphics.particle(p,random))return;
            RenderStats.add(RenderStats.Metric.PARTICLES,1);
            w.spawnParticle(EnumParticleTypes.CLOUD,p.getX()+.5+(random.nextDouble()-.5)*.36,p.getY()+1.02,p.getZ()+.5+(random.nextDouble()-.5)*.36,0,.035+random.nextDouble()*.035,0);
        }
        @Override int gui(){return -1;}
    }
    static final class LiquidPipe extends Block {
        LiquidPipe(){super(Material.IRON);setRegistryName(ODC.ID,"liquid_pipe");setTranslationKey(ODC.ID+".liquid_pipe");setCreativeTab(Hardware.TAB);setHardness(.7f);setSoundType(SoundType.METAL);IBlockState s=blockState.getBaseState();for(PropertyBool p:LINK)s=s.withProperty(p,false);setDefaultState(s);}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,LINK[0],LINK[1],LINK[2],LINK[3],LINK[4],LINK[5]);}
        @Override public int getMetaFromState(IBlockState s){return 0;}
        @Override public IBlockState getStateFromMeta(int meta){return getDefaultState();}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){for(EnumFacing f:EnumFacing.VALUES)s=s.withProperty(LINK[f.getIndex()],LiquidNetwork.pipeContact(w,p.offset(f),f.getOpposite()));return s;}
        @Override public boolean isOpaqueCube(IBlockState s){return false;}
        @Override public boolean isFullCube(IBlockState s){return false;}
        @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing f){return BlockFaceShape.UNDEFINED;}
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){s=getActualState(s,w,p);return new AxisAlignedBB(s.getValue(LINK[4])?0:.3125,s.getValue(LINK[0])?0:.3125,s.getValue(LINK[2])?0:.3125,s.getValue(LINK[5])?1:.6875,s.getValue(LINK[1])?1:.6875,s.getValue(LINK[3])?1:.6875);}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return getBoundingBox(s,w,p);}
        @Override public void onBlockAdded(World w,BlockPos p,IBlockState s){super.onBlockAdded(w,p,s);LiquidNetwork.invalidate(w);OfflineState.invalidateAt(w,p);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){super.breakBlock(w,p,s);LiquidNetwork.invalidate(w);OfflineState.invalidateAt(w,p);}
    }
    static final class Workbench extends Oriented {
        // Render index 3 denotes the 4U case (there is no 3U item).
        static final PropertyInteger CHASSIS=PropertyInteger.create("chassis",0,3);
        Workbench(){super("workbench");setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(CHASSIS,0));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,CHASSIS);}
        @Override public TileEntity createNewTileEntity(World w,int meta){return new Tiles.Workbench();}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){
            TileEntity t=w.getTileEntity(p);int units=t instanceof Tiles.Workbench?((Tiles.Workbench)t).chassis():0;
            return s.withProperty(CHASSIS,units==4?3:units==2?2:units==1?1:0);
        }
        @Override int gui(){return Menus.WORKBENCH;}
    }
    static final class Machine extends Oriented {
        final int type;
        Machine(String id,int type){super(id);this.type=type;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(ACTIVE,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,ACTIVE);}
        @Override public TileEntity createNewTileEntity(World w,int meta){return type==1?new Tiles.Workbench():type==2?new Tiles.Computer():type==3?new Tiles.Battery():new Tiles.Station();}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){TileEntity t=w.getTileEntity(p);return s.withProperty(ACTIVE,t instanceof Tiles.Powered?((Tiles.Powered)t).online:t instanceof Tiles.Battery&&((Tiles.Battery)t).breakerState==GridProtection.ON);}
        @Override public BlockRenderLayer getRenderLayer(){return type>=5?BlockRenderLayer.CUTOUT:BlockRenderLayer.SOLID;}
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return type>=5?new AxisAlignedBB(0.0625,0,0.0625,0.9375,1,0.9375):super.getBoundingBox(s,w,p);}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return type>=5?getBoundingBox(s,w,p):super.getCollisionBoundingBox(s,w,p);}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){return type>=5?false:super.onBlockActivated(w,p,s,player,hand,side,x,y,z);}
        @Override int gui(){return type==1?1:type==2?2:type==3?Menus.BATTERY:-1;}
    }
    /** Four real collision cells, one controller and one dropped item. */
    static final class Transformer extends Oriented {
        static final PropertyInteger INDICATOR=PropertyInteger.create("indicator",0,3);
        static final PropertyInteger CELL=PropertyInteger.create("part",0,3);
        final int tier;
        private static final ThreadLocal<Boolean> dismantling=ThreadLocal.withInitial(()->false);
        Transformer(int tier){super("transformer_t"+tier);this.tier=tier;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(INDICATOR,0).withProperty(CELL,0));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,INDICATOR,CELL);}
        @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(CELL,TransformerLayout.part(m));}
        @Override public int getMetaFromState(IBlockState s){return TransformerLayout.meta(s.getValue(FACING).getHorizontalIndex(),s.getValue(CELL));}
        @Override public boolean hasTileEntity(IBlockState s){return s.getValue(CELL)==0;}
        @Nullable @Override public TileEntity createNewTileEntity(World w,int meta){return TransformerLayout.part(meta)==0?new Tiles.Transformer():null;}
        static BlockPos cell(BlockPos base,EnumFacing front,int part){return base.offset(front.rotateY(),TransformerLayout.right(part)).up(TransformerLayout.up(part));}
        static BlockPos base(IBlockAccess w,BlockPos p){
            IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof Transformer))return p;
            int part=s.getValue(CELL);return p.offset(s.getValue(FACING).rotateYCCW(),TransformerLayout.right(part)).down(TransformerLayout.up(part));
        }
        static boolean matches(IBlockAccess w,BlockPos p,Block block,EnumFacing front,int part){
            IBlockState s=w.getBlockState(p);return s.getBlock()==block&&s.getValue(FACING)==front&&s.getValue(CELL)==part;
        }
        static boolean complete(World w,BlockPos base){
            if(!w.isBlockLoaded(base))return false;IBlockState s=w.getBlockState(base);
            if(!(s.getBlock() instanceof Transformer)||s.getValue(CELL)!=0)return false;
            EnumFacing front=s.getValue(FACING);
            for(int part=1;part<4;part++){BlockPos p=cell(base,front,part);if(!w.isBlockLoaded(p)||!matches(w,p,s.getBlock(),front,part))return false;}
            return true;
        }
        static boolean outputFace(IBlockAccess w,BlockPos p,EnumFacing side){
            IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof Transformer))return false;
            EnumFacing front=s.getValue(FACING);return TransformerLayout.output(s.getValue(CELL),side==front.rotateY())&&matches(w,base(w,p),s.getBlock(),front,0);
        }
        boolean canPlaceStructure(World w,BlockPos p,IBlockState s,EntityPlayer player,ItemStack item,EnumFacing side){
            if(p.getY()<0||p.getY()+1>=w.getHeight())return false;
            for(int part=0;part<4;part++){
                BlockPos q=cell(p,s.getValue(FACING),part);
                if(!w.isBlockLoaded(q)||!player.canPlayerEdit(q,side,item)||!w.mayPlace(this,q,false,side,player)||!w.getBlockState(q).getBlock().isReplaceable(w,q))return false;
            }
            return true;
        }
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack item){
            super.onBlockPlacedBy(w,p,s,e,item);
            if(!w.isRemote&&s.getValue(CELL)==0){
                for(int part=1;part<4;part++)w.setBlockState(cell(p,s.getValue(FACING),part),s.withProperty(CELL,part),3);
                Network.invalidate(w);
            }
        }
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){
            TileEntity t=w.getTileEntity(base(w,p));int model=0;
            if(t instanceof Tiles.Transformer){Tiles.Transformer transformer=(Tiles.Transformer)t;model=GridProtection.transformerModel(transformer.enabled,transformer.powerLamp);}
            return s.withProperty(INDICATOR,model);
        }
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){
            BlockPos q=base(w,p);return matches(w,q,this,s.getValue(FACING),0)&&super.onBlockActivated(w,q,w.getBlockState(q),player,hand,side,x,y,z);
        }
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random r,int fortune){return s.getValue(CELL)==0?super.getItemDropped(s,r,fortune):net.minecraft.init.Items.AIR;}
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){
            if(!w.isRemote&&player.capabilities.isCreativeMode&&s.getValue(CELL)!=0){
                BlockPos q=p.offset(s.getValue(FACING).rotateYCCW(),TransformerLayout.right(s.getValue(CELL))).down(TransformerLayout.up(s.getValue(CELL)));
                if(matches(w,q,this,s.getValue(FACING),0))w.setBlockToAir(q);
            }
            super.onBlockHarvested(w,p,s,player);
        }
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){
            int part=s.getValue(CELL);EnumFacing front=s.getValue(FACING);
            BlockPos q=p.offset(front.rotateYCCW(),TransformerLayout.right(part)).down(TransformerLayout.up(part));
            if(!w.isRemote&&!dismantling.get()){
                dismantling.set(true);
                try{
                    if(part!=0&&matches(w,q,this,front,0))w.destroyBlock(q,true);
                    for(int i=1;i<4;i++){BlockPos at=cell(q,front,i);if(!at.equals(p)&&matches(w,at,this,front,i))w.setBlockToAir(at);}
                }finally{dismantling.remove();}
            }
            super.breakBlock(w,p,s);
        }
        @Override int gui(){return Menus.TRANSFORMER;}
    }
    static final class NetworkTerminal extends Oriented {
        
        static final PropertyInteger CELL=PropertyInteger.create("part",0,3);
        final NetworkEquipment equipment;
        private static final ThreadLocal<Boolean> dismantling=ThreadLocal.withInitial(()->false);
        NetworkTerminal(NetworkEquipment e){super(e.id);equipment=e;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(ACTIVE,false).withProperty(CELL,0));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,ACTIVE,CELL);}
        @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(CELL,TransformerLayout.part(m));}
        @Override public int getMetaFromState(IBlockState s){return TransformerLayout.meta(s.getValue(FACING).getHorizontalIndex(),s.getValue(CELL));}
        @Override public boolean hasTileEntity(IBlockState s){return s.getValue(CELL)==0;}
        @Nullable @Override public TileEntity createNewTileEntity(World w,int meta){return TransformerLayout.part(meta)==0?new Tiles.NetworkTerminal():null;}
        static BlockPos cell(BlockPos base,EnumFacing front,int part){return base.offset(front.rotateY(),TransformerLayout.right(part)).up(TransformerLayout.up(part));}
        static BlockPos base(IBlockAccess w,BlockPos p){
            IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof NetworkTerminal))return p;
            int part=s.getValue(CELL);return p.offset(s.getValue(FACING).rotateYCCW(),TransformerLayout.right(part)).down(TransformerLayout.up(part));
        }
        static boolean matches(IBlockAccess w,BlockPos p,Block block,EnumFacing front,int part){
            IBlockState s=w.getBlockState(p);return s.getBlock()==block&&s.getValue(FACING)==front&&s.getValue(CELL)==part;
        }
        static boolean complete(World w,BlockPos base){
            if(!w.isBlockLoaded(base))return false;IBlockState s=w.getBlockState(base);
            if(!(s.getBlock() instanceof NetworkTerminal)||s.getValue(CELL)!=0)return false;
            EnumFacing front=s.getValue(FACING);
            for(int part=1;part<4;part++){BlockPos p=cell(base,front,part);if(!w.isBlockLoaded(p)||!matches(w,p,s.getBlock(),front,part))return false;}
            return true;
        }
        static boolean portFace(IBlockAccess w,BlockPos p,EnumFacing side,boolean fiber){
            IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof NetworkTerminal))return false;
            EnumFacing front=s.getValue(FACING);return TransformerLayout.rearPort(s.getValue(CELL),side==front.getOpposite(),fiber)&&matches(w,base(w,p),s.getBlock(),front,0);
        }
        boolean canPlaceStructure(World w,BlockPos p,IBlockState s,EntityPlayer player,ItemStack item,EnumFacing side){
            if(p.getY()<0||p.getY()+1>=w.getHeight())return false;
            for(int part=0;part<4;part++){
                BlockPos q=cell(p,s.getValue(FACING),part);
                if(!w.isBlockLoaded(q)||!player.canPlayerEdit(q,side,item)||!w.mayPlace(this,q,false,side,player)||!w.getBlockState(q).getBlock().isReplaceable(w,q))return false;
            }
            return true;
        }
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack item){
            super.onBlockPlacedBy(w,p,s,e,item);
            if(!w.isRemote&&s.getValue(CELL)==0){
                for(int part=1;part<4;part++)w.setBlockState(cell(p,s.getValue(FACING),part),s.withProperty(CELL,part),3);
                Network.invalidate(w);
            }
        }
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){
            TileEntity t=w.getTileEntity(base(w,p));return s.withProperty(ACTIVE,t instanceof Tiles.NetworkTerminal&&((Tiles.NetworkTerminal)t).online);
        }
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return FULL_BLOCK_AABB;}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){
            BlockPos q=base(w,p);return matches(w,q,this,s.getValue(FACING),0)&&super.onBlockActivated(w,q,w.getBlockState(q),player,hand,side,x,y,z);
        }
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random r,int fortune){return s.getValue(CELL)==0?super.getItemDropped(s,r,fortune):net.minecraft.init.Items.AIR;}
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){
            if(!w.isRemote&&player.capabilities.isCreativeMode&&s.getValue(CELL)!=0){
                BlockPos q=p.offset(s.getValue(FACING).rotateYCCW(),TransformerLayout.right(s.getValue(CELL))).down(TransformerLayout.up(s.getValue(CELL)));
                if(matches(w,q,this,s.getValue(FACING),0))w.setBlockToAir(q);
            }
            super.onBlockHarvested(w,p,s,player);
        }
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){
            int part=s.getValue(CELL);EnumFacing front=s.getValue(FACING);
            BlockPos q=p.offset(front.rotateYCCW(),TransformerLayout.right(part)).down(TransformerLayout.up(part));
            if(!w.isRemote&&!dismantling.get()){
                dismantling.set(true);
                try{
                    if(part!=0&&matches(w,q,this,front,0))w.destroyBlock(q,true);
                    for(int i=1;i<4;i++){BlockPos at=cell(q,front,i);if(!at.equals(p)&&matches(w,at,this,front,i))w.setBlockToAir(at);}
                }finally{dismantling.remove();}
            }
            super.breakBlock(w,p,s);
        }
        @Override int gui(){return Menus.STATION;}
    }
    /** One controller for each station. Tall tower uses non-item structural cells. */
    static final class Station extends Oriented {
        final NetworkEquipment equipment;
        private static final ThreadLocal<Boolean> dismantling=ThreadLocal.withInitial(()->false);
        Station(NetworkEquipment e){super(e.id);equipment=e;setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(PART,0).withProperty(ACTIVE,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,PART,ACTIVE);}
        @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(PART,Math.min(2,m>>2));}
        @Override public int getMetaFromState(IBlockState s){return super.getMetaFromState(s)|(s.getValue(PART)<<2);}
        @Override public boolean hasTileEntity(IBlockState s){return s.getValue(PART)==0;}
        @Override public TileEntity createNewTileEntity(World w,int meta){return (meta>>2)==0?new Tiles.Station():null;}
        static BlockPos cell(BlockPos base,EnumFacing f,int y,int q){return base.up(y).offset(f.rotateY(),StationLayout.right(q)).offset(f,StationLayout.forward(q));}
        static BlockPos origin(BlockPos p,EnumFacing f,int y,int q){return p.down(y).offset(f.rotateYCCW(),StationLayout.right(q)).offset(f.getOpposite(),StationLayout.forward(q));}
        static boolean part(IBlockState s){return s.getBlock() instanceof TowerSection||s.getBlock() instanceof Station&&s.getValue(PART)!=0;}
        static BlockPos base(IBlockAccess w,BlockPos p){
            IBlockState s=w.getBlockState(p);
            if(s.getBlock() instanceof Station)return p.down(s.getValue(PART));
            if(s.getBlock() instanceof TowerSection)return origin(p,s.getValue(FACING),((TowerSection)s.getBlock()).level,s.getValue(TowerSection.QUADRANT));
            return p;
        }
        private IBlockState section(EnumFacing f,int y,int q){
            if(q==0&&y<3)return getDefaultState().withProperty(FACING,f).withProperty(PART,y);
            return Hardware.TOWER_SECTIONS[y].getDefaultState().withProperty(FACING,f).withProperty(TowerSection.QUADRANT,q);
        }
        private boolean matches(IBlockAccess w,BlockPos p,EnumFacing f,int y,int q){
            IBlockState actual=w.getBlockState(p),wanted=section(f,y,q);
            return actual.getBlock()==wanted.getBlock()&&actual.getValue(FACING)==f
                &&(actual.getBlock() instanceof Station?actual.getValue(PART)==y:actual.getValue(TowerSection.QUADRANT)==q);
        }
        private int quadrants(){int w=StationLayout.width(equipment);return w*w;}
        static boolean complete(World w,BlockPos p){
            if(!w.isBlockLoaded(p))return false;IBlockState s=w.getBlockState(p);
            if(!(s.getBlock() instanceof Station)||s.getValue(PART)!=0)return false;
            Station station=(Station)s.getBlock();EnumFacing f=s.getValue(FACING);
            for(int y=0;y<StationLayout.height(station.equipment);y++)for(int q=0;q<station.quadrants();q++){
                BlockPos at=cell(p,f,y,q);if(!w.isBlockLoaded(at)||!station.matches(w,at,f,y,q))return false;
            }
            return true;
        }
        static boolean portFace(IBlockAccess w,BlockPos p,EnumFacing side,boolean fiber){
            IBlockState s=w.getBlockState(p);if(!(s.getBlock() instanceof Station))return false;
            EnumFacing f=s.getValue(FACING);
            return StationLayout.port(s.getValue(PART),0,side==f.getOpposite(),side==f.rotateYCCW(),fiber);
        }
        static java.util.List<BlockPos> cells(World w,BlockPos p){
            java.util.List<BlockPos> out=new java.util.ArrayList<>();IBlockState s=w.getBlockState(p);
            if(!(s.getBlock() instanceof Station)||s.getValue(PART)!=0)return out;
            Station station=(Station)s.getBlock();EnumFacing f=s.getValue(FACING);
            for(int y=0;y<StationLayout.height(station.equipment);y++)for(int q=0;q<station.quadrants();q++)out.add(cell(p,f,y,q));return out;
        }
        boolean canPlaceStructure(World w,BlockPos p,IBlockState s,EntityPlayer player,ItemStack item,EnumFacing side){
            if(p.getY()<0||p.getY()+StationLayout.height(equipment)>w.getHeight())return false;
            EnumFacing f=s.getValue(FACING);
            for(int y=0;y<StationLayout.height(equipment);y++)for(int q=0;q<quadrants();q++){
                BlockPos at=cell(p,f,y,q);Block b=section(f,y,q).getBlock();
                if(!w.isBlockLoaded(at)||!player.canPlayerEdit(at,side,item)||!w.mayPlace(b,at,false,side,player)||!w.getBlockState(at).getBlock().isReplaceable(w,at))return false;
            }
            return true;
        }
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase owner,ItemStack item){
            super.onBlockPlacedBy(w,p,s,owner,item);
            if(!w.isRemote&&s.getValue(PART)==0){
                EnumFacing f=s.getValue(FACING);
                for(int y=0;y<StationLayout.height(equipment);y++)for(int q=0;q<quadrants();q++)if(y!=0||q!=0)w.setBlockState(cell(p,f,y,q),section(f,y,q),3);
                Network.invalidate(w);PhysicalNetwork.changed(w,p);
            }
        }
        static boolean active(IBlockAccess w,BlockPos p){TileEntity t=w.getTileEntity(base(w,p));return t instanceof Tiles.Station&&((Tiles.Station)t).online;}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){return s.withProperty(ACTIVE,active(w,p));}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){return false;}
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random r,int fortune){return s.getValue(PART)==0?super.getItemDropped(s,r,fortune):net.minecraft.init.Items.AIR;}
        static void harvest(World w,BlockPos p,IBlockState s,EntityPlayer player,int y,int q){
            if(w.isRemote||!player.capabilities.isCreativeMode||y==0&&q==0)return;
            EnumFacing f=s.getValue(FACING);BlockPos root=origin(p,f,y,q);IBlockState b=w.getBlockState(root);
            if(b.getBlock() instanceof Station&&b.getValue(PART)==0&&b.getValue(FACING)==f){
                Station station=(Station)b.getBlock();
                if(y<StationLayout.height(station.equipment)&&q<station.quadrants()&&station.matches(w,p,f,y,q))w.setBlockToAir(root);
            }
        }
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){harvest(w,p,s,player,s.getValue(PART),0);super.onBlockHarvested(w,p,s,player);}
        static void dismantle(World w,BlockPos p,IBlockState s,int y,int q){
            if(w.isRemote||dismantling.get())return;
            EnumFacing f=s.getValue(FACING);BlockPos root=origin(p,f,y,q);
            Station station;
            if(y==0&&q==0&&s.getBlock() instanceof Station)station=(Station)s.getBlock();
            else{
                IBlockState b=w.getBlockState(root);
                if(!(b.getBlock() instanceof Station)||b.getValue(PART)!=0||b.getValue(FACING)!=f)return;
                station=(Station)b.getBlock();
                if(y>=StationLayout.height(station.equipment)||q>=station.quadrants()||station.section(f,y,q).getBlock()!=s.getBlock())return;
            }
            dismantling.set(true);
            try{
                if(!root.equals(p))w.destroyBlock(root,true);
                for(int ly=0;ly<StationLayout.height(station.equipment);ly++)for(int lq=0;lq<station.quadrants();lq++){
                    if(ly==0&&lq==0)continue;
                    BlockPos at=cell(root,f,ly,lq);
                    if(!at.equals(p)&&station.matches(w,at,f,ly,lq))w.setBlockToAir(at);
                }
            }finally{dismantling.remove();}
        }
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){dismantle(w,p,s,s.getValue(PART),0);super.breakBlock(w,p,s);}
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return equipment==NetworkEquipment.TOWER?FULL_BLOCK_AABB:s.getValue(PART)==0?new AxisAlignedBB(0,0,0,1,1,1):new AxisAlignedBB(.25,0,.25,.75,1,.75);}
        @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return getBoundingBox(s,w,p);}
        @Override int gui(){return -1;}
    }
    /** Layer-specific structural block; metadata stores facing and quadrant, no duplicate TE or item. */
    static final class TowerSection extends Block {
        static final PropertyInteger QUADRANT=PropertyInteger.create("quadrant",0,3);
        final int level;
        TowerSection(int level){super(Material.IRON);this.level=level;setRegistryName(ODC.ID,"telecom_tower_section_"+level);setTranslationKey(ODC.ID+".telecom_tower");setHardness(2.5f);setResistance(8);setSoundType(SoundType.METAL);setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(QUADRANT,0).withProperty(ACTIVE,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,QUADRANT,ACTIVE);}
        @Override public IBlockState getStateFromMeta(int m){return getDefaultState().withProperty(FACING,EnumFacing.byHorizontalIndex(m&3)).withProperty(QUADRANT,(m>>>2)&3);}
        @Override public int getMetaFromState(IBlockState s){return s.getValue(FACING).getHorizontalIndex()|(s.getValue(QUADRANT)<<2);}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){return s.withProperty(ACTIVE,Station.active(w,p));}
        @Override public boolean isOpaqueCube(IBlockState s){return false;}
        @Override public boolean isFullCube(IBlockState s){return false;}
        @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing f){return BlockFaceShape.UNDEFINED;}
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random r,int fortune){return net.minecraft.init.Items.AIR;}
        @Override public ItemStack getPickBlock(IBlockState s,RayTraceResult target,World w,BlockPos p,EntityPlayer player){return new ItemStack(Hardware.TOWER);}
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){Station.harvest(w,p,s,player,level,s.getValue(QUADRANT));super.onBlockHarvested(w,p,s,player);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){Station.dismantle(w,p,s,level,s.getValue(QUADRANT));super.breakBlock(w,p,s);}
    }
    /** One two-block terminal, with the controller and energy buffer in its lower half only. */
    static final class Terminal extends Oriented {
        Terminal(){super("computer");setDefaultState(blockState.getBaseState().withProperty(FACING,EnumFacing.NORTH).withProperty(ACTIVE,false).withProperty(UPPER,false).withProperty(CryptoPort.CONNECTED,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,FACING,ACTIVE,UPPER,CryptoPort.CONNECTED);}
        @Override public IBlockState getStateFromMeta(int m){return super.getStateFromMeta(m).withProperty(UPPER,(m&4)!=0);}
        @Override public int getMetaFromState(IBlockState s){return super.getMetaFromState(s)|(s.getValue(UPPER)?4:0);}
        @Override public boolean hasTileEntity(IBlockState s){return !s.getValue(UPPER);}
        @Nullable @Override public TileEntity createNewTileEntity(World w,int meta){return (meta&4)!=0?null:new Tiles.Computer();}
        static BlockPos base(IBlockAccess w,BlockPos p){IBlockState s=w.getBlockState(p);return s.getBlock() instanceof Terminal&&s.getValue(UPPER)?p.down():p;}
        @Override public boolean canPlaceBlockAt(World w,BlockPos p){return p.getY()<w.getHeight()-1&&super.canPlaceBlockAt(w,p)&&w.getBlockState(p.up()).getBlock().isReplaceable(w,p.up());}
        @Override public void onBlockPlacedBy(World w,BlockPos p,IBlockState s,EntityLivingBase e,ItemStack item){super.onBlockPlacedBy(w,p,s,e,item);if(!w.isRemote&&!s.getValue(UPPER))w.setBlockState(p.up(),s.withProperty(UPPER,true),3);}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){TileEntity t=w.getTileEntity(base(w,p));return s.withProperty(ACTIVE,t instanceof Tiles.Computer&&((Tiles.Computer)t).online).withProperty(CryptoPort.CONNECTED,!s.getValue(UPPER)&&t instanceof Tiles.Computer&&((Tiles.Computer)t).usb.present());}
        @Override public boolean onBlockActivated(World w,BlockPos p,IBlockState s,EntityPlayer player,EnumHand hand,EnumFacing side,float x,float y,float z){BlockPos q=base(w,p);if(CryptoInteraction.handles(player,hand))return CryptoInteraction.interact(w,q,player);return super.onBlockActivated(w,q,w.getBlockState(q),player,hand,side,x,y,z);}
        @Override public void onBlockHarvested(World w,BlockPos p,IBlockState s,EntityPlayer player){
            if(!w.isRemote&&player.capabilities.isCreativeMode&&s.getValue(UPPER)){BlockPos low=p.down();IBlockState other=w.getBlockState(low);if(other.getBlock()==this&&!other.getValue(UPPER))w.setBlockToAir(low);}
            super.onBlockHarvested(w,p,s,player);
        }
        @Override public net.minecraft.item.Item getItemDropped(IBlockState s,java.util.Random random,int fortune){return s.getValue(UPPER)?net.minecraft.init.Items.AIR:super.getItemDropped(s,random,fortune);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){
            if(!w.isRemote){boolean upper=s.getValue(UPPER);if(!upper){TileEntity t=w.getTileEntity(p);if(t instanceof Tiles.Computer){Tiles.Computer c=(Tiles.Computer)t;c.usb.drop(c);TaskData d=TaskData.get(w);d.record(c.owner,c.id,c.id,EventJournal.Level.INFO,EventJournal.Category.HARDWARE,EventJournal.Target.NONE,"terminal_removed","DataOS terminal removed",-1,0);d.journal.move(c.owner,c.id,EventSystem.survivor(c));d.markDirty();}}BlockPos other=upper?p.down():p.up();IBlockState os=w.getBlockState(other);
                if(os.getBlock()==this&&os.getValue(UPPER)!=upper){if(upper)w.destroyBlock(other,true);else w.setBlockToAir(other);}}
            super.breakBlock(w,p,s);
        }
        @Override int gui(){return 2;}
    }
    static final class Decor extends Block {
        Decor(String id){super(Material.IRON);setRegistryName(ODC.ID,id);setTranslationKey(ODC.ID+"."+id);setHardness(2.0f);setResistance(8);setSoundType(SoundType.METAL);setCreativeTab(Hardware.TAB);}
    }
    static final class Cable extends Block {
        final boolean power,relay,fiber;
        Cable(String id,boolean power,boolean relay){this(id,power,relay,false);}
        Cable(String id,boolean power,boolean relay,boolean fiber){super(Material.IRON);this.power=power;this.relay=relay;this.fiber=fiber;setRegistryName(ODC.ID,id);setTranslationKey(ODC.ID+"."+id);setCreativeTab(Hardware.TAB);setHardness(0.5f);setSoundType(SoundType.METAL);IBlockState s=blockState.getBaseState();for(PropertyBool p:LINK)s=s.withProperty(p,false);setDefaultState(s.withProperty(ACTIVE,false));}
        @Override protected BlockStateContainer createBlockState(){return new BlockStateContainer(this,LINK[0],LINK[1],LINK[2],LINK[3],LINK[4],LINK[5],ACTIVE);}
        @Override public IBlockState getStateFromMeta(int m){return getDefaultState().withProperty(ACTIVE,relay&&(m&1)!=0);}
        @Override public int getMetaFromState(IBlockState s){return relay&&s.getValue(ACTIVE)?1:0;}
        @Override public IBlockState getActualState(IBlockState s,IBlockAccess w,BlockPos p){for(EnumFacing f:EnumFacing.VALUES){IBlockState neighbor=w.getBlockState(p.offset(f));Block b=neighbor.getBlock();boolean antenna=Hardware.antenna(b)&&Station.portFace(w,p.offset(f),f.getOpposite(),fiber);boolean yes=fiber?(b==Hardware.FIBER_CABLE||Hardware.networkTerminal(b)&&NetworkTerminal.portFace(w,p.offset(f),f.getOpposite(),true)||antenna):(b==Hardware.RACK||b==Hardware.RACK_GLASS||!power&&b==Hardware.TEST_RACK||b==Hardware.COMPUTER||Hardware.networkTerminal(b)&&(!power||NetworkTerminal.portFace(w,p.offset(f),f.getOpposite(),false))||(power?(antenna||b instanceof Chiller&&Chiller.powerFace(w,p.offset(f),f.getOpposite())||b==Hardware.POWER_CABLE||b==Hardware.RELAY||b==Hardware.BATTERY||Hardware.transformer(b)&&Transformer.outputFace(w,p.offset(f),f.getOpposite())):b==Hardware.DATA_CABLE));s=s.withProperty(LINK[f.getIndex()],yes);}return s;}
        @Override public boolean isOpaqueCube(IBlockState s){return false;}
        @Override public boolean isFullCube(IBlockState s){return false;}
        @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w,IBlockState s,BlockPos p,EnumFacing f){return BlockFaceShape.UNDEFINED;}
        @Override public AxisAlignedBB getBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){s=getActualState(s,w,p);double lo=relay?.25:.375,hi=1-lo;return new AxisAlignedBB(s.getValue(LINK[4])?0:lo,s.getValue(LINK[0])?0:lo,s.getValue(LINK[2])?0:lo,s.getValue(LINK[5])?1:hi,s.getValue(LINK[1])?1:hi,s.getValue(LINK[3])?1:hi);}
        @Nullable @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s,IBlockAccess w,BlockPos p){return getBoundingBox(s,w,p);}
        @Override public void addCollisionBoxToList(IBlockState s,World w,BlockPos p,AxisAlignedBB entityBox,java.util.List<AxisAlignedBB> boxes,@Nullable net.minecraft.entity.Entity entity,boolean actual){s=getActualState(s,w,p);double lo=relay?.25:.375,hi=1-lo;addCollisionBoxToList(p,entityBox,boxes,new AxisAlignedBB(lo,lo,lo,hi,hi,hi));for(EnumFacing f:EnumFacing.VALUES)if(s.getValue(LINK[f.getIndex()]))addCollisionBoxToList(p,entityBox,boxes,new AxisAlignedBB(f==EnumFacing.WEST?0:.375,f==EnumFacing.DOWN?0:.375,f==EnumFacing.NORTH?0:.375,f==EnumFacing.EAST?1:.625,f==EnumFacing.UP?1:.625,f==EnumFacing.SOUTH?1:.625));}
        void updateRelay(World w,BlockPos p,IBlockState s){if(relay&&!w.isRemote&&s.getValue(ACTIVE)!=w.isBlockPowered(p)){OfflineState.invalidateAt(w,p);w.setBlockState(p,s.withProperty(ACTIVE,w.isBlockPowered(p)),3);PowerState.changed(w,p,false);Network.invalidate(w);}}
        @Override public void onBlockAdded(World w,BlockPos p,IBlockState s){super.onBlockAdded(w,p,s);Network.invalidate(w);PowerState.changed(w,p,true);OfflineState.invalidateAt(w,p);PhysicalNetwork.blockAdded(w,p,this);updateRelay(w,p,s);}
        @Override public void breakBlock(World w,BlockPos p,IBlockState s){super.breakBlock(w,p,s);Network.invalidate(w);PowerState.changed(w,p,true);OfflineState.invalidateAt(w,p);PhysicalNetwork.blockRemoved(w,p,this);}
        @Override public void neighborChanged(IBlockState s,World w,BlockPos p,Block b,BlockPos from){super.neighborChanged(s,w,p,b,from);updateRelay(w,p,s);}
    }
}
