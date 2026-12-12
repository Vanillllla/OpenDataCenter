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
                check(p.accepts(p.factory)&&Hardware.spare(item(p.factory.id))==p.element,"registered spare");
            }
            check(chosen.size()==Math.min(3,all.size())&&new HashSet<>(chosen).size()==chosen.size(),"distinct extra faults");
            check(current().draw(part,LAST).size()==1,"single primary failure");
        }
        check(Hardware.REPAIR_ITEMS.size()==6+SPARES.size(),"six modules and spare registry");
        for(String id:Hardware.REPAIR_ITEMS.keySet())
            check(BalanceEconomy.current().prices.containsKey("odc:"+id)==(!SPARES.containsKey(id)||SPARES.get(id).sale),"priced "+id);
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
            ItemStack spare=item(p.factory.id);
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
        RepairState.begin(roundTrip,new Random(){
            @Override public int nextInt(int bound){return bound==100?99:bound-2;}
        });
        check(faults(roundTrip).getSize()==1,"fresh cycle generated once");
        Position socket=layout(roundTrip).get(layout(roundTrip).size()-2);
        check(RepairState.finish(roundTrip,socket,item(socket.factory.id),FIRST)==Result.READY,"second repair");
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

    private static Position first(ItemStack stack,Element element){
        return layout(stack).stream().filter(p->p.element==element).findFirst().get();
    }
    private static ItemStack reload(ItemStack stack){
        return new ItemStack(stack.writeToNBT(new NBTTagCompound()));
    }
    private static NBTTagCompound wear(ItemStack stack){
        return stack.getTagCompound().getCompoundTag(RepairState.WEAR);
    }
    private static void salvage(){
        ItemStack board=part(Part.Kind.BOARD);
        Position cap=first(board,Element.CAPACITOR);
        check(!board.hasTagCompound(),"factory uses no NBT");
        ItemStack removed=RepairState.remove(board,cap,FIRST);
        check(RepairState.damage(removed)==0 && RepairState.missing(board)==1 && Hardware.model(board)<0,"one empty position");
        check(RepairState.remove(board,cap,FIRST).isEmpty(),"empty position cannot duplicate");
        ItemStack wrong=item("repair_capacitor_low");
        check(RepairState.install(board,cap,wrong)==Result.SPARE && wrong.getCount()==1,"electrical category");
        board=reload(board);
        check(RepairState.install(board,cap,removed)==Result.READY && removed.isEmpty(),"reassemble once");
        check(!board.getTagCompound().hasKey("ODCPositions")&&RepairState.factor(wear(board))==.75,"factory restored without double charge");
        UUID identity=wear(board).getUniqueId("Instance");
        wear(board).setLong("Lifetime",1100);
        wear(board).setLong("Used",100);
        removed=RepairState.remove(board,cap,FIRST);
        board=reload(board);
        check(RepairState.install(board,cap,removed)==Result.READY && wear(board).getLong("Used")==100
            && wear(board).getLong("Lifetime")==850 && identity.equals(wear(board).getUniqueId("Instance"))
            && RepairState.factor(wear(board))==.5625,"shrink remaining lifetime, retain usage and instance");
        HardwareDamage.mark(board);
        RepairState.begin(board,LAST);
        Position base=first(board,Element.BASE);
        check(RepairState.finish(board,base,item(base.factory.id),FIRST)==Result.STRIP,"strip before replacing base");
        java.util.Map<Position,ItemStack> tray=new java.util.LinkedHashMap<>();
        for(Position p:layout(board))if(p!=base)tray.put(p,RepairState.remove(board,p,FIRST));
        check(RepairState.emptyBase(board)&&Hardware.model(board)<0&&RepairState.remove(board,base,FIRST).isEmpty(),"empty base retained");
        double k=RepairState.factor(wear(board));
        check(RepairState.finish(board,base,item(base.factory.id),FIRST)==Result.INCOMPLETE,"base replacement");
        for(Position p:tray.keySet())RepairState.install(board,p,tray.get(p));
        check(!HardwareDamage.broken(board)&&Hardware.model(board)>0&&RepairState.factor(wear(board))==k*.75,"rebuild with wear");

        ItemStack failed=part(Part.Kind.BOARD);
        HardwareDamage.mark(failed);
        removed=RepairState.remove(failed,cap,FIRST);
        check(RepairState.damage(reload(removed))==RepairState.DAMAGED&&!RepairState.known(failed)
            && !RepairState.share(failed).hasKey("ODCDefects"),"blind salvage keeps damage private on remaining parts");
        check(RepairState.install(failed,cap,removed)==Result.SPARE,"reject damaged spare");
        check(RepairState.install(failed,cap,item(cap.factory.id))==Result.PARTIAL&&faults(failed).getSize()==2,"other faults remain");
        ItemStack cpu=part(Part.Kind.CPU);
        HardwareDamage.mark(cpu);
        RepairState.begin(cpu,LAST);
        Position die=first(cpu,Element.CPU_DIE);
        check(RepairState.finish(cpu,die,ItemStack.EMPTY,LAST)==Result.FAILED,"dead donor");
        ItemStack dead=reload(RepairState.remove(cpu,die,FIRST));
        ItemStack donor=part(Part.Kind.CPU);
        ItemStack good=RepairState.remove(donor,die,FIRST);
        check(RepairState.damage(dead)==RepairState.DEAD&&RepairState.install(donor,die,dead)==Result.SPARE,"permanent across transfers");
        check(RepairState.install(cpu,die,good)==Result.READY&&good.isEmpty(),"replace with live donor");
    }

    private static void upgrade(ItemStack device,Element element){
        for(Position p:layout(device))if(p.element==element){
            Spare upgraded=p.choices.get(p.choices.size()-1);
            check(upgraded!=p.factory&&!RepairState.remove(device,p,FIRST).isEmpty(),"remove "+element);
            ItemStack input=item(upgraded.id);
            check(RepairState.install(device,p,input)==Result.READY&&input.isEmpty(),"upgrade "+element);
        }
    }
    private static void engineering(){
        ItemStack gpu=new ItemStack(Hardware.component(Part.byId("gpu_novideo_teslo_t4").index));
        Position bank=first(gpu,Element.VRAM);
        check(!RepairState.fits(bank,item("repair_vram_gddr5_4096"))&&!RepairState.fits(bank,item("repair_vram_gddr6_12288")),"generation and capacity limits");
        upgrade(gpu,Element.VRAM);
        ItemStack ram=part(Part.Kind.RAM),ssd=part(Part.Kind.SSD),fan=part(Part.Kind.FAN),nic=part(Part.Kind.NIC);
        upgrade(ram,Element.DRAM);
        upgrade(ssd,Element.NAND);
        upgrade(ssd,Element.DISK_IC);
        upgrade(fan,Element.MOTOR);
        upgrade(nic,Element.NIC_IC);
        NonNullList<ItemStack> parts=Hardware.emptyParts();
        parts.set(ServerSpec.PCIE,reload(gpu));
        parts.set(ServerSpec.PCIE+3,reload(nic));
        parts.set(ServerSpec.RAM,reload(ram));
        parts.set(ServerSpec.SATA,reload(ssd));
        parts.set(ServerSpec.FAN,reload(fan));
        int[] models=Hardware.tiers(parts);
        TaskEngine.Node node=new TaskEngine.Node(UUID.randomUUID(),0,1,models);
        check(ServerSpec.vram(models)==32&&Part.at(node.gpu[0]).gb==32&&Part.at(node.gpu[0]).watts>Hardware.part(gpu.getItem()).watts,"16 to 32 GB, tasks and power");
        PoolResources.Device accelerator=PoolResources.catalog(node.id,models).stream()
            .filter(d->d.kind==PoolResources.Kind.GPU).findFirst().get();
        List<PoolResources.Binding> bindings=new java.util.ArrayList<>();
        bindings.add(new PoolResources.Binding(node.id,accelerator.kind,accelerator.slot,0,accelerator.model,1));
        TaskData.readBindings(TaskData.writeBindings(bindings),bindings);
        check(accelerator.vram==32&&bindings.get(0).model==node.gpu[0],"upgraded GPU pool and persistent binding");
        check(node.ram==8&&node.disk==2*Hardware.part(ssd.getItem()).gb&&Part.at(models[ServerSpec.SATA]).speed>Hardware.part(ssd.getItem()).speed,"RAM, NAND and controller");
        check(ServerSpec.nic(models)>Hardware.part(nic.getItem()).mbps,"network upgrade");
        double air=ServerSpec.thermalProfile(ChassisSpec.BASIC_4,models).airConductance;
        models[ServerSpec.FAN]=Hardware.part(fan.getItem()).index;
        check(air>ServerSpec.thermalProfile(ChassisSpec.BASIC_4,models).airConductance,"fan upgrade");
        ItemStack cooler=new ItemStack(Hardware.component(Part.byId("cpu_cooler_tower_120").index));
        upgrade(cooler,Element.FAN);
        upgrade(cooler,Element.PIPE);
        Part improved=Part.at(Hardware.model(cooler)),stock=Hardware.part(cooler.getItem());
        check(improved.coolingWatts>stock.coolingWatts&&improved.resistance<stock.resistance,"upgraded heat pipes and cooler fan");
        check(Hardware.variant(RepairState.remove(gpu,bank,FIRST)).mib==8192,"upgraded part is recoverable");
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
        check(projection!=null && projection.inventorySlots.size()==RepairTile.SIZE+36,"client opens all slots before block update");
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
        ItemStack ram=part(Part.Kind.RAM);
        tile.setInventorySlotContents(0,ram);
        tile.setInventorySlotContents(1+Tool.AIR.ordinal(),item("repair_air"));
        int address=CHANGE+layout(ram).indexOf(first(ram,Element.DRAM));
        for(int i=RepairTile.SPARES;i<RepairTile.STAND;i++)tile.setInventorySlotContents(i,item("repair_dram_ddr3_2048"));
        menu.enchantItem(player,(byte)address);
        check(menu.data[STATUS]==Result.NO_ROOM.ordinal(),"no extraction without tray space");
        tile.setInventorySlotContents(RepairTile.SPARES,ItemStack.EMPTY);
        menu.enchantItem(player,(byte)address);
        check(!menu.enchantItem(player,TAB),"no switching mid-operation");
        complete(menu,world,player);
        check(RepairState.incomplete(ram)&&!menu.enchantItem(player,HIT)&&tile.freeTray()<0,"one physical output");
        menu.onContainerClosed(player);
        double paid=RepairState.factor(wear(ram));
        menu=RepairMenu.open(player,world,BlockPos.ORIGIN);
        player.openContainer=menu;
        menu.enchantItem(player,TRAY+1);
        menu.enchantItem(player,address);
        complete(menu,world,player);
        check(RepairState.factor(wear(ram))==paid&&Part.at(Hardware.model(ram)).gb==5,"selected upgrade after reopen");
        menu.enchantItem(player,TAB);
        menu.slotClick(0,0,ClickType.PICKUP,player);
        check(menu.stand()&&tile.slots.get(0)==ram,"hidden slots locked");
        menu.enchantItem(player,TEST);
        check(menu.report[0]==ServerSpec.NO_BOARD,"missing parts");
        int start=RepairTile.STAND;
        tile.setInventorySlotContents(start,part(Part.Kind.BOARD));
        tile.setInventorySlotContents(start+1,part(Part.Kind.CPU));
        tile.setInventorySlotContents(start+3,tile.removeStackFromSlot(0));
        tile.setInventorySlotContents(start+5,part(Part.Kind.SSD));
        tile.setInventorySlotContents(start+10,part(Part.Kind.PSU));
        ItemStack gpu=part(Part.Kind.GPU);
        tile.setInventorySlotContents(start+7,gpu);
        HardwareDamage.mark(gpu);
        RepairState.begin(gpu,LAST);
        menu.enchantItem(player,TEST);
        check(menu.report[0]==ServerSpec.BROKEN&&!RepairState.known(gpu)&&menu.report[2]==0,"no stand diagnosis");
        Position fault=first(gpu,Element.CAPACITOR);
        gpu.getTagCompound().setTag("ODCDefects",new NBTTagCompound());
        faults(gpu).setByte(fault.id,(byte)RepairState.DAMAGED);
        check(RepairState.finish(gpu,fault,item(fault.factory.id),FIRST)==Result.READY,"blind GPU repair");
        menu.enchantItem(player,TEST);
        check(menu.report[0]==ServerSpec.READY&&menu.report[2]==5&&!wear(ram).hasKey("Lifetime"),"passive stand boot");
        RepairTile saved=new RepairTile();
        saved.readFromNBT(tile.writeToNBT(new NBTTagCompound()));
        int[] output=new int[RepairStand.FIELDS];
        RepairStand.evaluate(saved,output);
        check(java.util.Arrays.equals(menu.report,output)&&saved.modules()==tile.modules(),"persistent stand and visuals");
        saved.setInventorySlotContents(start+3,new ItemStack(Hardware.component(Part.byId("ram_susung_enterprise_128").index)));
        RepairStand.evaluate(saved,output);
        check(output[0]==ServerSpec.INVALID,"incompatible memory");
        menu.enchantItem(player,TAB);
        for(int i=1;i<RepairTile.SIZE;i++)tile.setInventorySlotContents(i,ItemStack.EMPTY);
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
        ItemStack spare=item(layout(fan).get(index).factory.id);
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
        salvage();
        engineering();
        container();
        System.out.println("PASS HardwareRepair: "+checks+" checks");
    }
}
