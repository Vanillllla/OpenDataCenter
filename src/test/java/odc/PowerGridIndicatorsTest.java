package odc;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.*;

/** Re-enter the world from a lamp update while PowerGrid.finish is still scanning tiles. */
public final class PowerGridIndicatorsTest {
    private static final class TestWorld extends World {
        final Map<BlockPos,TileEntity> tiles=new HashMap<>();
        Runnable firstUpdate;

        TestWorld(){
            super(new SaveHandlerMP(),new WorldInfo(new WorldSettings(0,GameType.SURVIVAL,false,false,WorldType.FLAT),"indicators"),
                new WorldProviderSurface(),new Profiler(),false);
        }
        @Override protected IChunkProvider createChunkProvider(){return null;}
        @Override protected boolean isChunkLoaded(int x,int z,boolean empty){return x==0;}
        @Override public TileEntity getTileEntity(BlockPos pos){return tiles.get(pos);}
        @Override public IBlockState getBlockState(BlockPos pos){
            if(!isBlockLoaded(pos))throw new AssertionError("Accessed unloaded chunk at "+pos);
            return Blocks.AIR.getDefaultState();
        }
        @Override public void notifyBlockUpdate(BlockPos pos,IBlockState before,IBlockState after,int flags){
            if(firstUpdate!=null){
                Runnable update=firstUpdate;
                firstUpdate=null;
                update.run();
            }
        }
        void add(int x,Tiles.Owned tile){
            tile.setWorld(this);
            tile.setPos(new BlockPos(x,64,0));
            tile.powerLamp=GridProtection.LAMP_GREEN;
            tiles.put(tile.getPos(),tile);
            loadedTileEntityList.add(tile);
        }
    }

    private static void expect(Tiles.Owned tile,int lamp){
        if(tile.powerLamp!=lamp)throw new AssertionError("Unexpected lamp at "+tile.getPos());
    }
    public static void main(String[] args){
        Bootstrap.register();
        TestWorld world=new TestWorld();
        PowerGrid.Topology grid=new PowerGrid.Topology();
        Network.cache(world).power=grid;
        Tiles.Rack first=new Tiles.Rack(),removed=new Tiles.Rack(),replacement=new Tiles.Rack();
        Tiles.Rack connected=new Tiles.Rack(),unloaded=new Tiles.Rack();
        Tiles.Transformer last=new Tiles.Transformer();
        world.add(0,first);
        world.add(1,removed);
        world.add(2,connected);
        world.add(16,unloaded);
        world.add(3,last);
        PowerGrid.Domain domain=new PowerGrid.Domain(world,Collections.singleton(connected.getPos()));
        domain.state=GridProtection.TRIPPED;
        domain.consumers.add(connected);
        grid.domains.add(domain);
        grid.byPos.put(connected.getPos(),domain);
        connected.powerLamp=GridProtection.LAMP_RED;
        world.firstUpdate=()->{
            world.loadedTileEntityList.remove(removed);
            world.add(1,replacement);
        };
        PowerGrid.finish(world);
        expect(first,GridProtection.LAMP_OFF);
        expect(last,GridProtection.LAMP_OFF);
        expect(connected,GridProtection.LAMP_RED);
        expect(unloaded,GridProtection.LAMP_GREEN);
        expect(removed,GridProtection.LAMP_GREEN);
        expect(replacement,GridProtection.LAMP_GREEN);
        // A cached grid may still reference the old tile after replacement.
        domain.consumers.add(removed);
        domain.state=GridProtection.OFF;
        PowerGrid.finish(world);
        expect(connected,GridProtection.LAMP_OFF);
        expect(removed,GridProtection.LAMP_GREEN);
        expect(replacement,GridProtection.LAMP_OFF);
        System.out.println("PowerGridIndicatorsTest OK");
    }
}
