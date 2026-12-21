package odc;
import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.util.NonNullList;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.world.World;
import net.minecraft.util.ResourceLocation;
import javax.annotation.Nullable;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import java.util.Comparator;
import java.util.List;
import static odc.RepairCatalog.Element.*;

final class Hardware {
    static final CreativeTabs TAB=new CreativeTabs("odc"){@Override public ItemStack createIcon(){return new ItemStack(CHASSIS4);}};
    // Sort only the tab view. Registration order, saved IDs and the JEI search stacks stay unchanged.
    static final CreativeTabs HARDWARE_TAB=new CreativeTabs("odc_hardware"){
        @Override public ItemStack createIcon(){return new ItemStack(component(Part.byId("cpu_introll_corex_4770").index));}
        @SideOnly(Side.CLIENT) @Override public void displayAllRelevantItems(NonNullList<ItemStack> stacks){
            int first=stacks.size();
            super.displayAllRelevantItems(stacks);
            Comparator<Part> order=Comparator.comparing((Part p)->p.kind)
                .thenComparing(p->p.memoryType).thenComparingInt(p->p.pci).thenComparingInt(p->p.tier)
                .thenComparingInt(p->p.gb).thenComparing(p->p.name);
            stacks.subList(first,stacks.size()).sort(Comparator.comparing(s->part(s.getItem()),Comparator.nullsLast(order)));
        }
    };
    static final CreativeTabs SPARES_TAB=new CreativeTabs("odc_spares"){
        @Override public ItemStack createIcon(){return new ItemStack(REPAIR_ITEMS.get(CAPACITOR.spare()));}
        @SideOnly(Side.CLIENT) @Override public void displayAllRelevantItems(NonNullList<ItemStack> stacks){
            int first=stacks.size();
            super.displayAllRelevantItems(stacks);
            List<RepairCatalog.Element> groups=java.util.Arrays.asList(CAPACITOR,MOSFET,FUSE,REGULATOR,
                DISK_IC,NIC_IC,CHIPSET,DRAM,VRAM,NAND,CPU_DIE,GPU_DIE,SOCKET,CONTACTS,
                PLATTER,FAN,BEARING,MOTOR,MOUNT,PIPE,SEAL,BASE);
            Comparator<RepairCatalog.Spare> order=Comparator.comparingInt((RepairCatalog.Spare s)->groups.indexOf(s.element))
                .thenComparing(s->s.family).thenComparingInt(s->s.mib).thenComparingInt(s->s.grade).thenComparing(s->s.id);
            stacks.subList(first,stacks.size()).sort(Comparator.comparing(Hardware::variant,Comparator.nullsLast(order)));
        }
    };
    static final Block RACK=new Blocks.Rack("rack",false),RACK_GLASS=new Blocks.Rack("rack_glass",true),TEST_RACK=new Blocks.Rack("test_rack",false),WORKBENCH=new Blocks.Workbench(),REPAIR=new RepairBlock(),LOCKER=new ParcelLockerBlock(),COMPUTER=new Blocks.Terminal(),BATTERY=new Blocks.Machine("creative_battery",3),STATION=new Blocks.Station(NetworkEquipment.RADIO),SATELLITE=new Blocks.Station(NetworkEquipment.SATELLITE),TOWER=new Blocks.Station(NetworkEquipment.TOWER),NETWORK_TERMINAL=new Blocks.NetworkTerminal(NetworkEquipment.TERMINAL_1),NETWORK_TERMINAL_T2=new Blocks.NetworkTerminal(NetworkEquipment.TERMINAL_2),NETWORK_TERMINAL_T3=new Blocks.NetworkTerminal(NetworkEquipment.TERMINAL_3),FIBER_CABLE=new Blocks.Cable("fiber_cable",false,false,true),DATA_CABLE=new Blocks.Cable("data_cable",false,false),POWER_CABLE=new Blocks.Cable("power_cable",true,false),RELAY=new Blocks.Cable("power_relay",true,true),FLOOR=new Blocks.Decor("raised_floor"),PANEL=new Blocks.Decor("wall_panel");
    static final Block TRANSFORMER_T1=new Blocks.Transformer(1),TRANSFORMER_T2=new Blocks.Transformer(2),TRANSFORMER_T3=new Blocks.Transformer(3);
    static final Block LIQUID_PIPE=new Blocks.LiquidPipe(),CHILLER_T1=new Blocks.Chiller(1),CHILLER_T2=new Blocks.Chiller(2),CHILLER_T3=new Blocks.Chiller(3);
    static final Blocks.TowerSection[] TOWER_SECTIONS={new Blocks.TowerSection(0),new Blocks.TowerSection(1),new Blocks.TowerSection(2),new Blocks.TowerSection(3),new Blocks.TowerSection(4)};
    static final Block LAPTOP_BLOCK=new LaptopBlock();
    static final Block[] BLOCKS={RACK,RACK_GLASS,TEST_RACK,WORKBENCH,REPAIR,COMPUTER,BATTERY,STATION,SATELLITE,TOWER,NETWORK_TERMINAL,NETWORK_TERMINAL_T2,NETWORK_TERMINAL_T3,FIBER_CABLE,DATA_CABLE,POWER_CABLE,RELAY,FLOOR,PANEL,TRANSFORMER_T1,TRANSFORMER_T2,TRANSFORMER_T3,LIQUID_PIPE,CHILLER_T1,CHILLER_T2,CHILLER_T3,LAPTOP_BLOCK,LOCKER};
    static final class NetworkTerminalItem extends ItemBlock {
        private final NetworkEquipment equipment;
        NetworkTerminalItem(Blocks.NetworkTerminal block){super(block);equipment=block.equipment;}
        @Override public boolean placeBlockAt(ItemStack stack,net.minecraft.entity.player.EntityPlayer player,World world,net.minecraft.util.math.BlockPos pos,net.minecraft.util.EnumFacing side,float hitX,float hitY,float hitZ,net.minecraft.block.state.IBlockState state){
            return ((Blocks.NetworkTerminal)block).canPlaceStructure(world,pos,state,player,stack,side)&&super.placeBlockAt(stack,player,world,pos,side,hitX,hitY,hitZ,state);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack stack,@Nullable World world,List<String> tips,ITooltipFlag flag){super.addInformation(stack,world,tips,flag);tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.network_terminal.capacity",equipment.mbps()));tips.add(equipment.watts()+" W");}
    }
    static final class TransformerItem extends ItemBlock {
        private final int tier;
        TransformerItem(Blocks.Transformer block){super(block);tier=block.tier;}
        @Override public boolean placeBlockAt(ItemStack stack,net.minecraft.entity.player.EntityPlayer player,World world,net.minecraft.util.math.BlockPos pos,net.minecraft.util.EnumFacing side,float hitX,float hitY,float hitZ,net.minecraft.block.state.IBlockState state){
            return ((Blocks.Transformer)block).canPlaceStructure(world,pos,state,player,stack,side)&&super.placeBlockAt(stack,player,world,pos,side,hitX,hitY,hitZ,state);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack stack,@Nullable World world,List<String> tips,ITooltipFlag flag){
            super.addInformation(stack,world,tips,flag);
            tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.transformer.capacity",ODC.transformerWatts(tier)));
            tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.transformer.pending"));
            tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.transformer.ports"));
        }
    }
    static final class ChillerItem extends ItemBlock {
        final int tier;
        ChillerItem(Blocks.Chiller block){super(block);tier=block.tier;}
        @Override public boolean placeBlockAt(ItemStack stack,net.minecraft.entity.player.EntityPlayer player,World world,net.minecraft.util.math.BlockPos pos,net.minecraft.util.EnumFacing side,float hitX,float hitY,float hitZ,net.minecraft.block.state.IBlockState state){
            return ((Blocks.Chiller)block).canPlaceStructure(world,pos,state,player,stack,side)&&super.placeBlockAt(stack,player,world,pos,side,hitX,hitY,hitZ,state);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack stack,@Nullable World world,List<String> tips,ITooltipFlag flag){
            tips.add(LiquidCore.rated(tier)+" W thermal");tips.add(LiquidCore.electric(tier)+" W electrical");
        }
    }
    static final class PoweredItem extends ItemBlock {
        private final java.util.function.IntSupplier watts;
        PoweredItem(Block block,java.util.function.IntSupplier watts){super(block);this.watts=watts;}
        @Override public boolean placeBlockAt(ItemStack stack,net.minecraft.entity.player.EntityPlayer player,World world,net.minecraft.util.math.BlockPos pos,net.minecraft.util.EnumFacing side,float hitX,float hitY,float hitZ,net.minecraft.block.state.IBlockState state){
            return (!(block instanceof Blocks.Station)||((Blocks.Station)block).canPlaceStructure(world,pos,state,player,stack,side))&&super.placeBlockAt(stack,player,world,pos,side,hitX,hitY,hitZ,state);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack stack,@Nullable World world,List<String> tips,ITooltipFlag flag){super.addInformation(stack,world,tips,flag);tips.add(watts.getAsInt()+" W");if(block instanceof Blocks.Station)tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.station.ports"));}
    }
    static boolean transformer(Block b){return b instanceof Blocks.Transformer;}
    static boolean networkTerminal(Block b){return b instanceof Blocks.NetworkTerminal;}
    static boolean antenna(Block b){return b==STATION||b==SATELLITE||b==TOWER;}
    static final java.util.Map<ChassisSpec,Item> CHASSIS=new java.util.EnumMap<>(ChassisSpec.class);
    static {for(ChassisSpec c:ChassisSpec.values())CHASSIS.put(c,new Chassis(c));}
    static final Item CHASSIS1=CHASSIS.get(ChassisSpec.BASIC_1),CHASSIS2=CHASSIS.get(ChassisSpec.BASIC_2),CHASSIS4=CHASSIS.get(ChassisSpec.BASIC_4);
    static final Item CHIP=new PrecisionChip(), PATCH=new PatchItem(1), PATCH2=new PatchItem(2), PATCH3=new PatchItem(3);
    static final Item LAPTOP=new LaptopItem(LAPTOP_BLOCK),CRYPTO_KEY=new CryptoKeyItem(),POOL_CONFIGURATOR=new PoolConfiguratorItem();
    static final Item STARTER_GUIDE=new StarterGuideItem();
    static final Item MANIFOLD=item("liquid_manifold","0U | Rack liquid cooling");
    static final Item[] SWITCHES=new Item[SwitchLimits.count()+1];
    private static final Item[] COMPONENTS=new Item[Part.models().size()];
    static final java.util.List<Item> ITEMS=new java.util.ArrayList<>(java.util.Arrays.asList(CHASSIS1,CHASSIS2,CHASSIS4,CHIP,PATCH,PATCH2,PATCH3,MANIFOLD,CRYPTO_KEY,POOL_CONFIGURATOR,STARTER_GUIDE));
    static final java.util.Map<String,Item> REPAIR_ITEMS=new java.util.LinkedHashMap<>();
    static {
        for(RepairCatalog.Tool tool:RepairCatalog.Tool.values())
            REPAIR_ITEMS.put(tool.id(),item(tool.id(),"").setMaxStackSize(1));
        for(RepairCatalog.Spare spare:RepairCatalog.SPARES.values())
            REPAIR_ITEMS.put(spare.id,new SpareItem(spare));
        ITEMS.addAll(REPAIR_ITEMS.values());
        for(ChassisSpec c:ChassisSpec.values())if(c!=ChassisSpec.legacy(c.units))ITEMS.add(CHASSIS.get(c));
        for(int i=1;i<SWITCHES.length;i++){SWITCHES[i]=new SwitchItem(i);ITEMS.add(SWITCHES[i]);}
        for(Part model:Part.models()) if(model.index>0) {
            Item component=new PartItem(model);
            COMPONENTS[model.index]=component;
            ITEMS.add(component);
        }
    }
    static RepairCatalog.Spare variant(ItemStack stack){
        if(stack.isEmpty()||stack.getMetadata()!=0||!(stack.getItem() instanceof SpareItem))return null;
        return ((SpareItem)stack.getItem()).spec;
    }
    static RepairCatalog.Element spare(ItemStack stack){
        RepairCatalog.Spare spare=variant(stack);
        return spare==null || RepairState.damage(stack)!=0?null:spare.element;
    }
    private static final class SpareItem extends Component {
        final RepairCatalog.Spare spec;
        SpareItem(RepairCatalog.Spare spare){super(spare.id,"");spec=spare;setCreativeTab(SPARES_TAB);}
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack stack,@Nullable World w,List<String> tips,ITooltipFlag flag){
            int damage=RepairState.damage(stack);
            tips.add((damage==0?net.minecraft.util.text.TextFormatting.GREEN:net.minecraft.util.text.TextFormatting.RED)
                +net.minecraft.client.resources.I18n.format("gui.odc.repair.condition_"+damage));
            if(spec.grade>0)tips.add(net.minecraft.client.resources.I18n.format(spec.upgradeKey()));
            if(!spec.sale && stack.hasTagCompound()){
                Part model=Part.byId(stack.getTagCompound().getString("Donor"));
                if(model!=null)tips.add(model.name);
            }
        }
    }
    private static Item item(String id,String tip){return new Component(id,tip);}
    static Item component(int index){return COMPONENTS[Part.at(index).baseIndex()];}
    static Part part(Item item){return item instanceof PartItem?Part.at(((PartItem)item).index):null;}
    static ChassisSpec chassis(ItemStack s){return s.getItem() instanceof Chassis?((Chassis)s.getItem()).model:null;}
    static int size(ItemStack s){ChassisSpec c=chassis(s);return c==null?0:c.units;}
    static int units(ItemStack s){return s.isEmpty()?0:size(s);}
    static int switchTier(ItemStack s){if(!s.isEmpty())for(int i=1;i<SWITCHES.length;i++)if(s.getItem()==SWITCHES[i])return i;return 0;}
    static int rackUnits(ItemStack s){return switchTier(s)>0?1:units(s);}
    static int ports(int tier){return SwitchLimits.ports(tier);}
    static int switchMbps(int tier){return SwitchLimits.totalMbps(tier);}
    static Item lan(int tier){return tier==2?PATCH2:tier==3?PATCH3:PATCH;}
    static int switchPower(int tier){return SwitchLimits.power(tier);}
    static int model(ItemStack s) {
        if(s.isEmpty()) return 0;
        Part part=part(s.getItem());
        return part==null || s.getCount()!=1 || RepairState.incomplete(s)?-1:RepairState.effective(s,part).index;
    }
    static NonNullList<ItemStack> emptyParts(){return NonNullList.withSize(ServerSpec.COUNT,ItemStack.EMPTY);}
    static NonNullList<ItemStack> parts(ItemStack s){NonNullList<ItemStack> p=emptyParts();if(units(s)>0&&s.hasTagCompound())ItemStackHelper.loadAllItems(s.getTagCompound().getCompoundTag("Hardware"),p);return p;}
    static int[] tiers(List<ItemStack> p){int[] out=new int[ServerSpec.COUNT];for(int i=0;i<out.length;i++)out[i]=model(p.get(i));return out;}
    static int[] spec(ItemStack s){return tiers(parts(s));}
    static void writeParts(ItemStack s,NonNullList<ItemStack> p){if(units(s)==0)return;NBTTagCompound n=s.hasTagCompound()?s.getTagCompound():new NBTTagCompound();NBTTagCompound h=new NBTTagCompound();ItemStackHelper.saveAllItems(h,p);n.setTag("Hardware",h);n.setInteger("HardwareSchema",2);s.setTagCompound(n);}
    static void ensureId(ItemStack s){if(units(s)==0)return;NBTTagCompound n=s.hasTagCompound()?s.getTagCompound():new NBTTagCompound();if(!n.hasUniqueId("ServerId")){n.setUniqueId("ServerId",java.util.UUID.randomUUID());s.setTagCompound(n);}}
    static java.util.UUID switchId(ItemStack s){if(switchTier(s)==0)throw new IllegalArgumentException("Not a switch");NBTTagCompound n=s.hasTagCompound()?s.getTagCompound():new NBTTagCompound();if(!n.hasUniqueId("SwitchId")){n.setUniqueId("SwitchId",java.util.UUID.randomUUID());s.setTagCompound(n);}return n.getUniqueId("SwitchId");}
    static int state(ItemStack s){
        NonNullList<ItemStack> p=parts(s);
        int[] physical=tiers(p);
        long natural=HardwareDamage.natural(p);
        return RackWear.state(chassis(s),physical,RackWear.functional(physical,natural),HardwareDamage.mask(p)&~natural);
    }
    static int[] operationalSpec(ItemStack s){
        NonNullList<ItemStack> p=parts(s);
        return RackWear.functional(tiers(p),HardwareDamage.natural(p));
    }
    // Physical spec remains stable for PCIe occupancy, cooling and reservations.
    // Use only for inventory/capability discovery, never renumber existing bindings.
    static int[] functionalSpec(ItemStack s){NonNullList<ItemStack> p=parts(s);int[] models=tiers(p);for(int i=0;i<models.length;i++)if(HardwareDamage.broken(p.get(i)))models[i]=0;return models;}
    static ThermalProfile thermalProfile(ItemStack s){return ServerSpec.thermalProfile(chassis(s),operationalSpec(s));}
    static int gpus(ItemStack s){return ServerSpec.gpuTotal(functionalSpec(s));}
    static int vram(ItemStack s){return ServerSpec.vram(functionalSpec(s));}
    static int nic(ItemStack s){return ServerSpec.nic(functionalSpec(s));}
    static int idle(ItemStack s){int[] p=operationalSpec(s);return ServerSpec.idleInputWatts(p);}
    private static class Component extends Item {
        final String tip;
        @Override public NBTTagCompound getNBTShareTag(ItemStack stack){return RepairState.share(stack);}
        Component(String id,String tip){this.tip=tip;setRegistryName(ODC.ID,id);setTranslationKey(ODC.ID+"."+id);setCreativeTab(TAB);}
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){if(!tip.isEmpty())java.util.Collections.addAll(tips,tip.split("\n"));if(HardwareDamage.broken(s)){
            tips.add(net.minecraft.util.text.TextFormatting.RED+net.minecraft.client.resources.I18n.format("tooltip.odc.broken"));
            tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.failure."+HardwareDamage.reason(s).name().toLowerCase(java.util.Locale.ROOT)));
        }}
    }
    // Historical crafting component, deliberately retained as a market collectible.
    private static final class PrecisionChip extends Component {
        PrecisionChip(){super("precision_chip","");}
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){
            super.addInformation(s,w,tips,flag);
            tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.precision_chip.useless"));
        }
    }
    private static final class PartItem extends Component {
        final int index;
        PartItem(Part model){super(model.id,"");index=model.index;setCreativeTab(HARDWARE_TAB);}
        @Override public String getItemStackDisplayName(ItemStack s){return Part.at(index).name;}
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){
            Part model=RepairState.effective(s,Part.at(index));
            if(RepairState.open(s))tips.add(net.minecraft.util.text.TextFormatting.GOLD+net.minecraft.client.resources.I18n.format("gui.odc.repair.result_reassemble"));
            if(RepairState.missing(s)>0){
                int missing=RepairState.missing(s);
                tips.add(net.minecraft.util.text.TextFormatting.RED+net.minecraft.client.resources.I18n.format(
                    RepairState.emptyBase(s)?"gui.odc.repair.empty_base":"gui.odc.repair.incomplete",missing));
            }
            if(model.index!=index)tips.add(net.minecraft.util.text.TextFormatting.AQUA+net.minecraft.client.resources.I18n.format("gui.odc.repair.modified"));
            java.util.Collections.addAll(tips,model.details());
            super.addInformation(s,w,tips,flag);
            int checks=RepairState.checks(s,model);
            if(checks>0)tips.add(net.minecraft.client.resources.I18n.format("gui.odc.repair.checks",checks,RepairCatalog.current().layout(model).size()));
            if(checks>0)for(RepairCatalog.Position pos:RepairCatalog.current().layout(model)){
                int damage=RepairState.visible(s,pos);
                if(damage!=0)tips.add(net.minecraft.util.text.TextFormatting.RED+RepairScreen.fault(s,pos,damage));
            }
            if(model.cooling!=null)tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.cooling.compatibility."+model.cooling.name().toLowerCase(java.util.Locale.ROOT)));
            if(model.reliability.enabled)tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.reliability.average",model.reliability.averageLifetimeHours));
            if(model.electronic())tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.thermal.limit",model.criticalC));
            if(model.onboardNicMbps()>0)tips.add(net.minecraft.client.resources.I18n.format("tooltip.odc.board.onboard_nic",model.onboardNicMbps()));
        }
    }
    private static final class SwitchItem extends Component {
        final int index;
        SwitchItem(int index){super(SwitchLimits.id(index),"");this.index=index;}
        @Override public String getItemStackDisplayName(ItemStack stack){
            SwitchLimits.Model model=SwitchLimits.model(index);
            return net.minecraft.util.text.translation.I18n.translateToLocalFormatted("item.odc.switch.variant."+model.ports,model.total);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){
            SwitchLimits.Model m=SwitchLimits.model(index);
            tips.add(m.ports+" ports | "+m.total+" Mb/s total");tips.add(m.power+" W");
        }
    }
    private static final class PatchItem extends Component {
        final int tier;
        PatchItem(int tier){super(Infrastructure.PATCH_IDS[tier-1],"");this.tier=tier;}
        @Override public String getItemStackDisplayName(ItemStack stack){
            int speed=LogicalLinks.speed(tier);
            String unit=speed>=1000&&speed%1000==0?"gbps":"mbps";
            return net.minecraft.util.text.translation.I18n.translateToLocalFormatted("item.odc.patch."+unit,tier,unit.equals("gbps")?speed/1000:speed);
        }
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){
            tips.add(LogicalLinks.speed(tier)+" Mb/s");
        }
    }
    private static final class Chassis extends Component {
        final ChassisSpec model;
        Chassis(ChassisSpec c){super(c.id,"");model=c;setMaxStackSize(1);addPropertyOverride(new ResourceLocation(ODC.ID,"ready"),(stack,world,entity)->state(stack)==ServerSpec.READY?1:0);}
        @SideOnly(Side.CLIENT) @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){tips.add(model.units+"U | "+model.psuSlots()+" PSU | "+model.pcieSlots()+" PCIe | "+model.fanSlots()+" FAN");super.addInformation(s,w,tips,flag);tips.add(net.minecraft.client.resources.I18n.format(model.liquid()?"gui.odc.liquid_yes":"gui.odc.liquid_no"));int[] p=functionalSpec(s);tips.add(net.minecraft.client.resources.I18n.format("gui.odc.boot."+state(s)));tips.add(ServerSpec.cpuCores(p)+" cores | "+gpus(s)+" GPU");tips.add(ServerSpec.ramGB(p)+" GB RAM | "+ServerSpec.diskGB(p)+" GB disk | "+vram(s)+" GB VRAM");tips.add(ServerSpec.psu(p)+" W PSU | "+ServerSpec.nic(p)+" Mb/s NIC");if(state(s)==ServerSpec.READY){int idle=ServerSpec.idleInputWatts(p);tips.add(net.minecraft.client.resources.I18n.format(idle<0?"tooltip.odc.psu.overload":"tooltip.odc.server.idle",Math.max(0,idle)));}Part board=Part.at(p[ServerSpec.BOARD]);
            for(ItemStack part:parts(s)) if(!part.isEmpty()) {
                Part device=part(part.getItem());
                String link=device!=null && (device.kind==Part.Kind.GPU || device.kind==Part.Kind.NIC) && board.pci>0
                    ?" ["+(device.pci<board.pci?device.pcieName():board.pcieName())+"]":"";
                tips.add("  "+part.getDisplayName()+link);
            }}
    }
}
