package odc;

import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.inventory.ClickType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.*;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.fml.common.registry.GameRegistry;
import odc.api.FailureReason;
import static odc.RepairCatalog.*;
import static odc.RepairMenu.*;
import static odc.RepairState.Result;

/** Real container, registry stacks and NBT on a server-side World fixture, with no GUI. */
public final class HardwareRepairTest {
    private static int checks;
    private static final Random FIRST=new Random(){
        @Override public int nextInt(int bound){return 0;}
        @Override public double nextDouble(){return .5;}
    };
    private static final Random LAST=new Random(){
        @Override public int nextInt(int bound){return bound-1;}
    };
    private static void check(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }
    private static ItemStack part(Part.Kind kind){
        for(Part p:Part.models())if(p.kind==kind)return new ItemStack(Hardware.component(p.index));
        throw new AssertionError(kind);
    }
    private static ItemStack item(String id){return new ItemStack(Hardware.REPAIR_ITEMS.get(id));}
    private static NBTTagCompound faults(ItemStack s){return s.getTagCompound().getCompoundTag("ODCDefects");}
    private static List<Position> layout(ItemStack s){return current().layout(Hardware.part(s.getItem()));}

    private static void catalog(){
        for(Part part:Part.models())if(part.index>0){
            List<Position> all=current().layout(part),chosen=current().draw(part,FIRST);
            HashSet<String> ids=new HashSet<>();
            for(Position p:all){
                check(ids.add(p.id),"unique physical position "+p.id);
                if(p.element.replaceable())check(Hardware.spare(item(p.element.spare()))==p.element,"registered spare");
            }
            check(chosen.size()==Math.min(3,all.size())&&new HashSet<>(chosen).size()==chosen.size(),"distinct extra faults");
            check(current().draw(part,LAST).size()==1,"single primary failure");
        }
        check(Hardware.REPAIR_ITEMS.size()==23,"six modules and seventeen spare types");
        for(String id:Hardware.REPAIR_ITEMS.keySet())
            check(BalanceEconomy.current().prices.containsKey("odc:"+id),"priced "+id);
        for(Tool tool:Tool.values()){
            RepairGame g=new RepairGame(tool,0,9,new Random(42),0);
            check(!g.hit(g.target(),0),"no same-tick completion");
            check(g.hit(g.target(),1),"first input");
            check(!g.hit((g.target()+1)%9,2)&&g.step==0,"incorrect sequence resets");
            for(int i=0;i<g.size();i++)check(g.hit(g.target(),3+i),"correct input");
            check(g.complete()&&!g.hit(0,100),"cannot replay");
        }
    }

    private static void damageAndWear(){
        ItemStack board=part(Part.Kind.BOARD);
        NBTTagCompound legacy=new NBTTagCompound();
        legacy.setBoolean(HardwareDamage.BROKEN,true);
        board.setTagCompound(legacy);
        check(HardwareDamage.broken(board)&&faults(board).isEmpty(),"old broken part");
        RepairState.begin(board,FIRST);
        check(faults(board).getSize()==3,"three broken capacitors");
        ItemStack roundTrip=new ItemStack(board.writeToNBT(new NBTTagCompound()));
        check(faults(roundTrip).equals(faults(board)),"fault map persisted");
        check(!RepairState.share(board).hasKey("ODCDefects") && !RepairState.known(board),"blind state withheld");
        RepairState.begin(roundTrip,LAST);
        check(faults(roundTrip).equals(faults(board)),"no reroll after reload");
        double expected=1;
        for(int i=0;i<3;i++){
            Position p=layout(roundTrip).get(i);
            check(RepairState.finish(roundTrip,p,item("repair_fuse"),FIRST)==Result.SPARE,"reject wrong spare");
            ItemStack spare=item("repair_capacitor");
            check(RepairState.finish(roundTrip,p,spare,FIRST)==(i==2?Result.READY:Result.PARTIAL),"all faults gate readiness");
            check(spare.isEmpty()&&!RepairState.known(roundTrip),"blind replacement consumes exactly one");
            expected*=.75;
            check(RepairState.factor(roundTrip.getTagCompound().getCompoundTag(RepairState.WEAR))==expected,"compound wear");
        }
        check(!HardwareDamage.broken(roundTrip),"repaired");
        NonNullList<ItemStack> parts=Hardware.emptyParts();
        parts.set(ServerSpec.BOARD,roundTrip);
        int[] models=Hardware.tiers(parts);
        RackWear.Ledger live=new RackWear.Ledger(models,parts,null);
        RackWear.Ledger restored=new RackWear.Ledger(models,null,live.write(models));
        restored.device.initialize(()->.5,1);
        long due=Hardware.part(roundTrip.getItem()).reliability.sample(.5,expected);
        check(restored.device.deadline==due,"virtual owner samples reduced lifetime");
        restored.apply(parts);
        check(!RepairState.share(roundTrip).getCompoundTag(RepairState.WEAR).hasKey("Lifetime"),"lifetime private");
        check(new RackWear.Ledger(models,parts,null).device.parts[0].lifetime==due,"reinstallation keeps deadline");
        HardwareDamage.mark(roundTrip,FailureReason.NATURAL_WEAR);
        check(faults(roundTrip).isEmpty(),"new cycle remains lazy");
        RepairState.begin(roundTrip,LAST);
        check(faults(roundTrip).getSize()==1,"fresh cycle generated once");
        Position socket=layout(roundTrip).get(layout(roundTrip).size()-1);
        check(RepairState.finish(roundTrip,socket,item("repair_socket"),FIRST)==Result.READY,"second repair");
        NBTTagCompound wear=roundTrip.getTagCompound().getCompoundTag(RepairState.WEAR);
        check(!wear.hasKey("Lifetime")&&!wear.hasKey("Used")&&RepairState.factor(wear)==expected*.75,"reset only old cycle");

        ItemStack gpu=part(Part.Kind.GPU);
        HardwareDamage.mark(gpu);
        RepairState.begin(gpu,FIRST);
        Position graphicsDie=layout(gpu).stream().filter(p->p.element==Element.GPU_DIE).findFirst().get();
        faults(gpu).setByte(graphicsDie.id,(byte)RepairState.DAMAGED);
        check(RepairState.finish(gpu,graphicsDie,ItemStack.EMPTY,FIRST)==Result.PARTIAL,"GPU reflow can succeed");
        check(RepairState.finish(gpu,graphicsDie,ItemStack.EMPTY,LAST)==Result.LOCKED,"no second blind reflow in one cycle");
        ItemStack cpu=part(Part.Kind.CPU);
        HardwareDamage.mark(cpu);
        RepairState.begin(cpu,LAST);
        Position die=layout(cpu).stream().filter(p->p.element==Element.CPU_DIE).findFirst().get();
        check(RepairState.finish(cpu,die,ItemStack.EMPTY,LAST)==Result.FAILED,"failed reflow");
        cpu=new ItemStack(cpu.writeToNBT(new NBTTagCompound()));
        RepairState.begin(cpu,FIRST);
        RepairState.diagnose(cpu);
        check(RepairState.visible(cpu,die)==RepairState.DEAD,"dead die persists");
        check(RepairState.finish(cpu,die,ItemStack.EMPTY,FIRST)==Result.LOCKED && HardwareDamage.broken(cpu),"permanent lock");
    }

    private static final class BenchWorld extends World {
        RepairTile bench;
        long tick;
        EnumFacing facing=EnumFacing.NORTH;
        boolean loaded=true;
        BenchWorld(boolean remote){
            super(new SaveHandlerMP(),new WorldInfo(new WorldSettings(0,GameType.SURVIVAL,false,false,WorldType.FLAT),"repair"),
                new WorldProviderSurface(),new Profiler(),remote);
        }
        @Override protected IChunkProvider createChunkProvider(){return null;}
        @Override protected boolean isChunkLoaded(int x,int z,boolean empty){return loaded;}
        @Override public BlockPos getSpawnPoint(){return BlockPos.ORIGIN;}
        @Override public long getTotalWorldTime(){return tick;}
        @Override public TileEntity getTileEntity(BlockPos pos){return pos.equals(BlockPos.ORIGIN)?bench:null;}
        @Override public IBlockState getBlockState(BlockPos pos){
            if(pos.equals(BlockPos.ORIGIN))return Hardware.REPAIR.getStateFromMeta(facing.getHorizontalIndex());
            if(pos.equals(BlockPos.ORIGIN.offset(facing.rotateYCCW())))return Hardware.REPAIR.getStateFromMeta(4+facing.getHorizontalIndex());
            return net.minecraft.init.Blocks.AIR.getDefaultState();
        }
        @Override public void notifyBlockUpdate(BlockPos p,IBlockState a,IBlockState b,int flags){}
        @Override public void markChunkDirty(BlockPos p,TileEntity tile){}
    }
    private static void complete(RepairMenu menu,BenchWorld world,EntityPlayer player){
        int steps=menu.data[TOTAL];
        check(steps>1,"interactive game");
        for(int i=0;i<steps;i++){
            world.tick++;
            check(menu.enchantItem(player,HIT+menu.data[TARGET]),"server accepts target");
        }
        check(menu.mode()==null,"game finished");
    }

    private static void container(){
        BenchWorld client=new BenchWorld(true);
        EntityPlayer remote=new EntityPlayer(client,new GameProfile(UUID.randomUUID(),"repairClient")){
            public boolean isSpectator(){return false;}
            public boolean isCreative(){return false;}
        };
        client.loaded=false;
        RepairMenu projection=RepairMenu.open(remote,client,BlockPos.ORIGIN);
        check(projection!=null && projection.inventorySlots.size()==51,"client opens all slots before block update");
        BenchWorld world=new BenchWorld(false);
        RepairTile tile=new RepairTile();
        world.bench=tile;tile.setWorld(world);
        for(EnumFacing facing:EnumFacing.Plane.HORIZONTAL){
            world.facing=facing;
            check(RepairBlock.complete(world,BlockPos.ORIGIN),"paired "+facing);
        }
        EntityPlayer player=new EntityPlayer(world,new GameProfile(UUID.randomUUID(),"repair")){
            public boolean isSpectator(){return false;}
            public boolean isCreative(){return false;}
        };
        player.setPosition(.5,.5,.5);
        RepairMenu menu=RepairMenu.open(player,world,BlockPos.ORIGIN);
        player.openContainer=menu;
        check(menu!=null && RepairMenu.open(player,world,BlockPos.ORIGIN)==null,"exclusive access");
        ItemStack fan=part(Part.Kind.FAN);
        tile.setInventorySlotContents(0,fan);
        menu.enchantItem(player,SCAN);
        check(!fan.hasTagCompound(),"healthy diagnostics refused");
        HardwareDamage.mark(fan,FailureReason.NATURAL_WEAR);
        menu.enchantItem(player,SCAN);
        check(menu.data[STATUS]==Result.TOOL.ordinal()&&faults(fan).isEmpty(),"missing meter leaves fault unrolled");
        menu.getSlot(RepairTile.SIZE).putStack(item("repair_meter"));
        menu.slotClick(RepairTile.SIZE,0,ClickType.QUICK_MOVE,player);
        check(tile.has(Tool.METER)&&faults(fan).isEmpty(),"module installed without rolling");
        check(!menu.enchantItem(player,HIT),"no finish packet");
        menu.enchantItem(player,SCAN);
        check(!faults(fan).isEmpty()&&!RepairState.known(fan),"start rolls but withholds");
        NBTTagCompound snapshot=faults(fan).copy();
        menu.onContainerClosed(player);
        check(tile.slots.get(0)==fan && !RepairState.known(fan),"closing preserves item and cancels game");
        RepairTile next=new RepairTile();
        next.readFromNBT(tile.writeToNBT(new NBTTagCompound()));
        next.setWorld(world);world.bench=next;
        check(next.has(Tool.METER)&&next.modules()==1,"persisted module");
        fan=next.slots.get(0);
        menu=RepairMenu.open(player,world,BlockPos.ORIGIN);
        player.openContainer=menu;
        for(int scan=0;scan<2;scan++){
            menu.enchantItem(player,SCAN);
            complete(menu,world,player);
            check(RepairState.known(fan)&&snapshot.equals(faults(fan)),"repeat diagnostics stable");
        }
        int index=RepairState.visible(fan,layout(fan).get(0))!=0?0:1;
        menu.enchantItem(player,START+index);
        check(menu.data[STATUS]==Result.TOOL.ordinal(),"mechanical tool required");
        next.setInventorySlotContents(Tool.MECHANIC.ordinal()+1,item("repair_mechanic"));
        menu.enchantItem(player,START+index);
        check(menu.data[STATUS]==Result.SPARE.ordinal(),"matching spare required");
        ItemStack spare=item(layout(fan).get(index).element.spare());
        spare.setCount(2);
        next.setInventorySlotContents(RepairTile.SPARES,spare);
        menu.enchantItem(player,START+index);
        menu.slotClick(0,0,ClickType.PICKUP,player);
        check(next.slots.get(0)==fan,"locked during operation");
        complete(menu,world,player);
        check(spare.getCount()==1&&RepairState.visible(fan,layout(fan).get(index))==0,"one replacement");
        next.setInventorySlotContents(0,part(Part.Kind.FAN));
        HardwareDamage.mark(next.slots.get(0),FailureReason.NATURAL_WEAR);
        menu.enchantItem(player,START+index);
        check(!faults(next.slots.get(0)).isEmpty()&&!RepairState.known(next.slots.get(0)),"first blind operation rolls");
        world.loaded=false;
        next.onChunkUnload();
        check(!menu.enchantItem(player,HIT+menu.data[TARGET]) && spare.getCount()==1,"unload cancels ownership");
    }

    public static void main(String[] args){
        Bootstrap.register();
        for(Item item:Hardware.ITEMS)ForgeRegistries.ITEMS.register(item);
        GameRegistry.registerTileEntity(RepairTile.class,new ResourceLocation("odc:repair_bench"));
        catalog();
        damageAndWear();
        container();
        System.out.println("PASS HardwareRepair: "+checks+" checks");
    }
}
