package odc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.*;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import odc.api.FailureReason;
import odc.api.ReliabilityProfile;

public final class ReliabilityTest {
    private static final long FIVE = ReliabilityEngine.CHECK_NANOS;
    private static final ReliabilityProfile PROFILE = new ReliabilityProfile(true, 1000, 25);
    private static int checks;

    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    private static final class Owner implements ReliabilityEngine.Owner {
        final String name;
        final List<String> events;
        boolean present = true;
        Owner(String name, List<String> events) { this.name=name;this.events=events; }
        @Override public boolean valid() { return present; }
        @Override public void failed(int slot) { events.add(name+"/"+slot); }
    }

    private static ReliabilityEngine.Component remaining(long ticks) {
        return new ReliabilityEngine.Component(PROFILE,ticks,0,null);
    }

    private static ReliabilityEngine.Device device(ReliabilityEngine.Component... parts) {
        ReliabilityEngine.Device device=new ReliabilityEngine.Device(parts);
        device.initialize(()->.5,1);
        return device;
    }

    private static void profiles() {
        check(PROFILE.sample(0,1)==750000&&PROFILE.sample(.5,1)==1000000&&PROFILE.sample(1,1)==1250000,"uniform bounds and Minecraft hours");
        check(new ReliabilityProfile(true,24,0).sample(.13,1)==24000,"Minecraft day and zero deviation");
        check(PROFILE.sample(.5,2)==2000000,"multiplier applied once");
        check(new ReliabilityProfile(true,Long.MAX_VALUE/1000,100).sample(1,100)==Long.MAX_VALUE,"saturating sample");
        try { new ReliabilityProfile(true,0,20); throw new AssertionError("invalid hours accepted"); }
        catch(IllegalArgumentException expected) { checks++; }
        try { new ReliabilityProfile(true,1,Double.NaN); throw new AssertionError("invalid deviation accepted"); }
        catch(IllegalArgumentException expected) { checks++; }
        for(Part part:Part.models()) if(part.index>0)
            check(part.reliability.enabled&&part.reliability.sample(1,1)<=2880000,"default upper bound "+part.id);
        int[] rolls={0};
        Random random=new Random(442);
        ReliabilityEngine.Component a=new ReliabilityEngine.Component(PROFILE,0,0,null);
        ReliabilityEngine.Component b=new ReliabilityEngine.Component(PROFILE,0,0,null);
        ReliabilityEngine.Device device=new ReliabilityEngine.Device(new ReliabilityEngine.Component[]{a,b});
        device.initialize(()->{rolls[0]++;return random.nextDouble();},1);
        device.initialize(()->{throw new AssertionError("lifetime rerolled");},2);
        check(rolls[0]==2&&a.lifetime!=b.lifetime,"independent initialization");
        double sum=0;
        for(int i=0;i<10000;i++)sum+=PROFILE.sample(random.nextDouble(),1);
        check(Math.abs(sum/10000-1000000)<6000,"seeded uniform mean");
    }

    private static void scheduler() {
        ReliabilityEngine<String> engine=new ReliabilityEngine<>();
        List<String> events=new ArrayList<>();
        Owner a=new Owner("A",events), b=new Owner("B",events), replaced=new Owner("old",events);
        ReliabilityEngine.Device first=device(remaining(10),remaining(10)), second=device(remaining(20));
        engine.tick(0,0);
        engine.operated("replacement",device(remaining(1)),replaced,0,1);
        engine.stop("replacement",replaced);
        engine.operated("replacement",device(remaining(500)),a,0,1);
        engine.operated("a",first,a,0,5);
        engine.operated("b",second,b,0,5);
        engine.tick(1,FIVE);
        check(events.isEmpty(),"elapsed wall time at low TPS is not operating time");
        engine.stop("a",a);
        engine.tick(50,2*FIVE);
        check(first.clock==5&&events.isEmpty(),"power loss stops wear and invalidates the event");
        check(engine.operated("a",first,a,50,5),"only the funded interval can use the remaining life");
        check(!engine.operated("a",first,a,51,1),"withhold work past exhaustion");
        engine.operated("b",second,b,50,15);
        engine.tick(70,3*FIVE-1);
        check(events.isEmpty(),"no processing before five real seconds");
        engine.tick(70,3*FIVE);
        check(events.equals(Arrays.asList("A/0","B/0","A/1"))||events.equals(Arrays.asList("B/0","A/0","A/1")),
            "both due devices and both slots are handled, replacement untouched: "+events);
        engine.tick(1000,4*FIVE);
        check(events.size()==3,"no duplicate failures");
        ReliabilityEngine.Device hot=device(remaining(10000));
        engine.operated("hot",hot,a,1001,20);
        check(hot.parts[0].fail(FailureReason.OVERHEATING,hot.clock),"overheat before lifetime");
        engine.changed("hot",hot,a);
        check(!hot.parts[0].fail(FailureReason.NATURAL_WEAR,hot.clock),"first cause wins");
        engine.tick(20000,5*FIVE);
        check(events.size()==3&&hot.parts[0].failure==FailureReason.OVERHEATING,"overheating invalidates natural event");
        ReliabilityEngine.Component disabled=new ReliabilityEngine.Component(ReliabilityProfile.DISABLED,1000,25,null);
        ReliabilityEngine.Device mixed=device(disabled,remaining(100));
        engine.operated("mixed",mixed,a,21000,20);
        check(disabled.usedAt(mixed.clock)==25&&mixed.next==1,"disabled models preserve prior wear while other parts operate");
    }

    private static void largeQueue() {
        for(int count:new int[]{1000,10000,100000}){
            long start=System.nanoTime();
            ReliabilityEngine<Integer> engine=new ReliabilityEngine<>();
            int[] failed={0};
            ReliabilityEngine.Owner owner=new ReliabilityEngine.Owner(){
                @Override public boolean valid(){return true;}
                @Override public void failed(int slot){failed[0]++;}
            };
            engine.tick(0,0);
            for(int i=0;i<count;i++){
                engine.operated(i,device(remaining(1)),owner,200,1);
                if((i&1)==0)engine.stop(i,owner);
            }
            engine.tick(100,FIVE);
            check(failed[0]==0,"large queue has no due event");
            engine.tick(200,2*FIVE);
            check(failed[0]<=1024,"bounded work on the first tick of a large batch");
            for(int i=1;i<=1+count/1024;i++)engine.tick(200+i,2*FIVE+i);
            check(failed[0]==count/2,"large due batch drains exactly once");
            System.out.printf("Reliability queue at %,d devices: %.1f ms combined enqueue, cancellation and dispatch%n",
                count,(System.nanoTime()-start)/1e6);
        }
    }

    private static void addon() {
        ReliabilityRuntime.reset();
        net.minecraft.server.MinecraftServer server=new net.minecraft.server.dedicated.DedicatedServer(
            new java.io.File("."),null,null,null,null,null){
                @Override public boolean isCallingFromMinecraftThread(){return true;}
            };
        net.minecraft.util.ResourceLocation model=new net.minecraft.util.ResourceLocation("odc_test","relay");
        net.minecraft.util.ResourceLocation type=new net.minecraft.util.ResourceLocation("odc_test","network_device");
        HardwareReliability.registerModel(model,new ReliabilityProfile(true,1,0));
        NBTTagCompound[] saved={new NBTTagCompound()};
        int[] callbacks={0};
        HardwareReliability.Participant relay=new HardwareReliability.Participant(){
            public int slots(){return 1;}
            public net.minecraft.util.ResourceLocation model(int slot){return model;}
            public NBTTagCompound load(int slot){return saved[slot];}
            public void save(int slot,NBTTagCompound state){saved[slot]=state;}
            public void failed(int slot,FailureReason reason){
                check(reason==FailureReason.NATURAL_WEAR,"addon sees its natural failure");
                callbacks[0]++;
            }
        };
        UUID id=UUID.randomUUID();
        ReliabilityRuntime.engine().tick(0,0);
        try(HardwareReliability.Device live=HardwareReliability.open(server,type,id,relay)){
            check(live.operated(600),"addon funds first interval");
            live.stop();
            ReliabilityRuntime.engine().tick(600,FIVE);
            check(callbacks[0]==0,"addon stop cancels event");
        }
        check(saved[0].getLong("Lifetime")==1000&&saved[0].getLong("Used")==600,"addon removes and saves its device");
        try(HardwareReliability.Device virtual=HardwareReliability.open(server,type,id,relay)){
            check(virtual.operated(400),"addon funds remaining interval");
            ReliabilityRuntime.engine().tick(1200,2*FIVE);
            check(callbacks[0]==1&&!virtual.overheated(0),"second simulation owner gets original scheduled failure once");
        }
        check("NATURAL_WEAR".equals(saved[0].getString("Failure")),"addon failure persisted by callback");
    }

    private static void hardware() {
        int[] physical=ThermalEngineTest.config("Passive Copper",4,false);
        ChassisSpec chassis=ChassisSpec.GPU_4;
        long fans=0;
        for(int i=0;i<4;i++)fans|=1L<<(ServerSpec.FAN+i);
        int[] working=RackWear.functional(physical,fans);
        ThermalEngineTest.Fixture intact=new ThermalEngineTest.Fixture(chassis,physical);
        ThermalEngineTest.Fixture degraded=new ThermalEngineTest.Fixture(chassis,working);
        check(RackWear.state(chassis,physical,working,0)==ServerSpec.READY,"fan failures leave server enabled");
        check(degraded.state.profile.airConductance<intact.state.profile.airConductance&&degraded.ac<intact.ac,"failed fans lose cooling and power draw");
        ThermalProtection.Accident hot=null;
        for(int i=0;i<1500&&hot==null;i++){
            intact.state.step(intact.dc,intact.ac,intact.ac,25,null);
            degraded.state.step(degraded.dc,degraded.ac,degraded.ac,25,null);
            hot=ThermalProtection.evaluate(degraded.state,true,false,0,fans,100,n->0);
        }
        check(hot!=null&&hot.damage!=0&&(hot.damage&fans)==0,"ordinary thermal simulation trips after cooling is lost");
        check(intact.state.temperature(ServerSpec.CPU)<degraded.state.temperature(ServerSpec.CPU),"intact fans hold a lower CPU temperature");
        check(ThermalProtection.evaluate(degraded.state,true,false,hot.damage,fans|hot.damage,100,n->{throw new AssertionError("duplicate thermal roll");})==null,
            "historic thermal damage blocks the same repeat processing");
        for(int[] expected:new int[][]{{ServerSpec.BOARD,ServerSpec.NO_BOARD},{ServerSpec.CPU,ServerSpec.NO_CPU},
                {ServerSpec.RAM,ServerSpec.NO_RAM},{ServerSpec.SATA,ServerSpec.NO_DISK},{ServerSpec.PSU,ServerSpec.NO_PSU}}){
            int slot=expected[0];
            check(RackWear.state(chassis,physical,RackWear.functional(physical,1L<<slot),0)==expected[1],"critical component "+slot);
        }
        check(ServerSpec.gpuTotal(RackWear.functional(physical,1L<<ServerSpec.PCIE))==0,"GPU capacity removed");
        int[] dual=physical.clone();dual[ServerSpec.PSU+1]=dual[ServerSpec.PSU];
        int[] single=RackWear.functional(dual,1L<<ServerSpec.PSU);
        check(ServerSpec.inputWatts(single,ServerSpec.psu(single))>0,"remaining PSU supports load within capacity");
        check(ServerSpec.inputWatts(single,ServerSpec.psu(single)+1)<0&&ServerSpec.inputWatts(dual,ServerSpec.psu(single)+1)>0,
            "existing PSU overload rule applies after reserve fails");
    }

    private static final class TestWorld extends World {
        final MapStorage saves=new MapStorage(null);
        Tiles.Rack rack;
        long tick;
        TestWorld() {
            super(new SaveHandlerMP(),new WorldInfo(new WorldSettings(0,GameType.SURVIVAL,false,false,WorldType.FLAT),"reliability"),
                new WorldProviderSurface(),new Profiler(),false);
        }
        @Override public MapStorage getPerWorldStorage(){return saves;}
        @Override protected IChunkProvider createChunkProvider(){return null;}
        @Override protected boolean isChunkLoaded(int x,int z,boolean empty){return rack!=null;}
        @Override public long getTotalWorldTime(){return tick;}
        @Override public TileEntity getTileEntity(BlockPos pos){return rack;}
        @Override public IBlockState getBlockState(BlockPos pos){return Blocks.AIR.getDefaultState();}
        @Override public void notifyBlockUpdate(BlockPos p,IBlockState a,IBlockState b,int flags){}
        @Override public void markChunkDirty(BlockPos p,TileEntity tile){}
    }

    private static void adapters() {
        Bootstrap.register();
        for(Item item:Hardware.ITEMS)ForgeRegistries.ITEMS.register(item);
        boolean energy=ODC.requireEnergy;
        try{
            ODC.requireEnergy=false;
            ReliabilityRuntime.reset();
            ReliabilityRuntime.engine().tick(0,0);
            TestWorld world=new TestWorld();
            Tiles.Rack rack=new Tiles.Rack();
            rack.setWorld(world);rack.setPos(BlockPos.ORIGIN);world.rack=rack;
            int[] physical=ThermalEngineTest.config("Tower Titan",2,false);
            ItemStack chassis=new ItemStack(Hardware.CHASSIS.get(ChassisSpec.GPU_4));
            NonNullList<ItemStack> parts=Hardware.emptyParts();
            for(int i=0;i<parts.size();i++)if(physical[i]>0)parts.set(i,new ItemStack(Hardware.component(physical[i])));
            Hardware.writeParts(chassis,parts);
            rack.slots.set(0,chassis);rack.enabledMask=rack.poweredMask=1;
            ThermalRuntime.Entry live=ThermalRuntime.entry(rack,0);
            RackWear.operated(rack,0,live);
            live.wear.device.parts[ServerSpec.FAN].lifetime=40;
            live.wear.device.select();live.wear.savedClock=-1;
            ThermalRuntime.checkpoint(rack,0);
            check(live.wear.device.clock==20,"funded live idle server accrues wear");
            UUID id=ClusterScheduler.serverId(chassis),instance=live.wear.instances[ServerSpec.FAN];
            RackWear.stop(rack,0);world.rack=null;

            OfflineState offline=OfflineState.get(world);
            OfflineState.Snapshot snapshot=new OfflineState.Snapshot();
            snapshot.anchor=UUID.randomUUID();snapshot.owner=UUID.randomUUID();
            snapshot.consumers.add(BlockPos.ORIGIN);snapshot.positions.add(BlockPos.ORIGIN);
            snapshot.caps=new int[]{0};snapshot.budget=new int[]{0};snapshot.gridByRack=new int[]{-1};
            snapshot.transition.observe(PersistentPower.Mode.VIRTUAL,0);
            snapshot.transition.observe(PersistentPower.Mode.VIRTUAL,20);
            TaskData data=TaskData.get(world);
            TaskData.Job job=new TaskData.Job(1,0,snapshot.anchor,snapshot.owner);job.enabled=true;data.jobs.add(job);
            PersistentThermal.Server virtual=new PersistentThermal.Server(id,snapshot.owner,BlockPos.ORIGIN,0,live.chassis,physical,live.state);
            virtual.wear=live.wear;virtual.idleWatts=live.idleAC;
            snapshot.thermal.servers.add(virtual);offline.snapshots.put(snapshot.anchor,snapshot);
            // Load via the same NBT path as a saved virtual domain, including the rack index.
            offline.readFromNBT(offline.writeToNBT(new NBTTagCompound()));
            snapshot=offline.snapshots.values().iterator().next();
            virtual=snapshot.thermal.servers.get(0);
            snapshot.transition.observe(PersistentPower.Mode.VIRTUAL,0);
            snapshot.transition.observe(PersistentPower.Mode.VIRTUAL,20);
            world.tick=40;
            snapshot.thermal.step(world,data,offline,snapshot,null,new HashSet<>(),new PowerGrid.Domain[0],false,false,new HashSet<>());
            check(virtual.wear.device.clock==20,"virtual step accrues once after restart");
            ReliabilityRuntime.engine().tick(20,FIVE);
            check(virtual.natural==(1L<<ServerSpec.FAN)&&virtual.powered,"virtual fan fails without shutting down server");
            check(virtual.wear.instances[ServerSpec.FAN].equals(instance),"same component instance in virtual mode");

            offline.readFromNBT(offline.writeToNBT(new NBTTagCompound()));
            world.rack=rack;
            PersistentThermal.reconcile(offline,rack);
            ItemStack fan=Hardware.parts(chassis).get(ServerSpec.FAN);
            check(HardwareDamage.reason(fan)==FailureReason.NATURAL_WEAR,"virtual cause restored to physical item");
            check(!HardwareDamage.mark(fan),"existing thermal mark cannot overwrite natural failure");
            check(fan.getTagCompound().getCompoundTag("ODCReliability").getLong("Used")==40,"no duplicate operating time after transfer");
            check(Hardware.state(chassis)==ServerSpec.READY,"physical server can still start with remaining fan");
            ItemStack old=new ItemStack(Hardware.component(physical[ServerSpec.CPU]));
            NBTTagCompound legacy=new NBTTagCompound();legacy.setBoolean(HardwareDamage.BROKEN,true);old.setTagCompound(legacy);
            check(HardwareDamage.reason(old)==FailureReason.OVERHEATING,"pre-update damage defaults to overheating");

            live=ThermalRuntime.entry(rack,0);
            RackWear.operated(rack,0,live);
            live.wear.device.parts[ServerSpec.FAN+1].lifetime=60;
            live.wear.device.select();
            ReliabilityRuntime.engine().changed(id,live.wear.device,live.wearOwner);
            RackWear.operated(rack,0,live);
            ReliabilityRuntime.engine().tick(40,2*FIVE);
            check(HardwareDamage.reason(Hardware.parts(chassis).get(ServerSpec.FAN+1))==FailureReason.NATURAL_WEAR,
                "live fan fails at ambient temperature");

            ODC.naturalWear=false;
            live.wear=null;
            ThermalProtectionTest.set(live.state,ServerSpec.CPU,live.state.profile.criticalC(ServerSpec.CPU)+1);
            RackWear.operated(rack,0,live);
            check(live.wear==null,"disabled natural wear performs no initialization");
            ThermalSafety.check(rack,new TaskData());
            check(HardwareDamage.fault(chassis)!=0&&(rack.enabledMask&1)==0,"actual live thermal adapter still trips with natural wear disabled");

            world.rack=null;world.tick=80;
            snapshot.thermal.servers.clear();
            virtual=new PersistentThermal.Server(id,snapshot.owner,BlockPos.ORIGIN,0,ChassisSpec.GPU_4,physical);
            virtual.idleWatts=live.idleAC;
            virtual.wear=new RackWear.Ledger(physical,null,null);
            virtual.wear.device.initialize(()->.5,1);
            long initial=virtual.wear.device.parts[ServerSpec.CPU].lifetime;
            snapshot.thermal.servers.add(virtual);
            ThermalProtectionTest.set(virtual.state,ServerSpec.CPU,virtual.state.profile.criticalC(ServerSpec.CPU)+100);
            int chance=Infrastructure.current().thermal.failurePercent;
            check(chance>0,"built-in thermal damage chance is positive");
            Random rolls=new Random();
            long seed=0;
            for(;;seed++){
                rolls.setSeed(seed);
                rolls.nextInt(100);
                if(rolls.nextInt(100)<chance)break;
            }
            world.rand.setSeed(seed);
            snapshot.thermal.step(world,new TaskData(),offline,snapshot,null,new HashSet<>(),new PowerGrid.Domain[0],false,false,new HashSet<>());
            check(virtual.fault==ComputeEngine.HARDWARE_FAILURE&&virtual.wear.device.parts[ServerSpec.CPU].failure==FailureReason.OVERHEATING,
                "virtual thermal adapter independently breaks a new CPU");
            PersistentThermal.Server restored=PersistentThermal.Server.read(virtual.write());
            check(restored.wear.device.parts[ServerSpec.CPU].failure==FailureReason.OVERHEATING
                &&restored.wear.device.parts[ServerSpec.CPU].lifetime==initial
                &&restored.wear.device.parts[ServerSpec.CPU].used==0,"virtual thermal cause and unused lifetime survive NBT");
        }finally{
            ODC.requireEnergy=energy;
            ODC.naturalWear=true;
            ReliabilityRuntime.reset();
        }
    }

    public static void main(String[] args) {
        profiles();scheduler();largeQueue();hardware();adapters();addon();
        System.out.println("Reliability: "+checks+" checks passed");
    }
}
