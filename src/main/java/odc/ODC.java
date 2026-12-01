package odc;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.registry.GameRegistry;

@Mod(modid=ODC.ID, name="OpenDataCenter", version="0.7.6.2-alpha", acceptedMinecraftVersions="[1.12.2]", dependencies="required-after:forge@[14.23.5.2859,);after:hbm")
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ODC {
    public static final String ID="odc";
    @Mod.Instance(ID) public static ODC instance;
    static int batteryOutput=Infrastructure.current().creativeBatteryWatts;
    static final int[] transformerWatts={TransformerCore.defaultWatts(1),TransformerCore.defaultWatts(2),TransformerCore.defaultWatts(3)};
    static int heMilliJoules=Infrastructure.current().power.heMilliJoules,feMilliJoules=Infrastructure.current().power.feMilliJoules;
    static int transformerWatts(int tier){return transformerWatts[TransformerCore.tierIndex(tier)];}
    static int conversionRate(TransformerCore.Input input){return input==TransformerCore.Input.HE?heMilliJoules:feMilliJoules;}
    static int powerFluctuationPercent=Infrastructure.current().power.fluctuationPercent;
    static int externalShortfallWindows=Infrastructure.current().power.externalShortfallWindows;
    static double ambientTemperature=Infrastructure.current().thermal.ambient;
    static int thermalFailurePercent=Infrastructure.current().thermal.failurePercent;
    static int persistentSourceChunks=64;
    static int journalLimit=256;
    static boolean requireEnergy=true;
    static Market.Entry[] market;
    @Mod.EventHandler public void preInit(FMLPreInitializationEvent e) {
        Configuration c=new Configuration(e.getSuggestedConfigurationFile());
        c.load();
        requireEnergy=c.getBoolean("requireEnergy","energy",true,"Require electricity for computers, racks and network devices.");
        Infrastructure defaults=Infrastructure.current();
        batteryOutput=c.getInt("creativeBatteryOutput","energy",defaults.creativeBatteryWatts,1,1000000,"Maximum watts from each creative battery.");
        for(int tier=1;tier<=3;tier++)transformerWatts[tier-1]=c.getInt("transformerT"+tier+"Watts","energy",TransformerCore.defaultWatts(tier),1,TransformerCore.MAX_WATTS,"Maximum transformer output in watts.");
        heMilliJoules=c.getInt("heMilliJoulesPerUnit","energy",defaults.power.heMilliJoules,1,100000000,"Millijoules per HE.");
        feMilliJoules=c.getInt("feMilliJoulesPerUnit","energy",defaults.power.feMilliJoules,1,100000000,"Millijoules per FE.");
        externalShortfallWindows=c.getInt("externalShortfallWindows","energy",defaults.power.externalShortfallWindows,1,10,"Consecutive unpaid 20-tick external supply windows before a breaker trip.");
        powerFluctuationPercent=c.getInt("powerFluctuationPercent","energy",defaults.power.fluctuationPercent,0,100,"Symmetric power variation in percent each second.");
        persistentSourceChunks=c.getInt("persistentSourceChunks","energy",64,0,1024,"Maximum source/connection chunks forced per dimension; 0 disables ODC chunk loading.");
        ambientTemperature=c.getFloat("ambientTemperature","cooling",(float)defaults.thermal.ambient,0,100,"Ambient air temperature in Celsius.");
        thermalFailurePercent=c.getInt("thermalFailurePercent","cooling",defaults.thermal.failurePercent,0,100,"Independent percent chance per electronic component once per thermal shutdown.");
        journalLimit=c.getInt("journalLimit","dataos",256,16,4096,"Maximum retained events per data center.");
        ContractMarket.configure(c);ExchangeRuntime.configure(c);OdnsMarket.configure(c,e.getModConfigurationDirectory());c.save();
        market=Market.load(e.getModConfigurationDirectory());
        GameRegistry.registerTileEntity(Tiles.Rack.class,new ResourceLocation(ID,"rack"));
        GameRegistry.registerTileEntity(Tiles.Workbench.class,new ResourceLocation(ID,"workbench"));
        GameRegistry.registerTileEntity(Tiles.Computer.class,new ResourceLocation(ID,"computer"));
        GameRegistry.registerTileEntity(LaptopTile.class,new ResourceLocation(ID,"laptop"));
        GameRegistry.registerTileEntity(Tiles.Battery.class,new ResourceLocation(ID,"battery"));
        GameRegistry.registerTileEntity(Tiles.Transformer.class,new ResourceLocation(ID,"transformer"));
        GameRegistry.registerTileEntity(Tiles.Chiller.class,new ResourceLocation(ID,"liquid_chiller"));
        GameRegistry.registerTileEntity(Tiles.NetworkTerminal.class,new ResourceLocation(ID,"network_terminal"));
        GameRegistry.registerTileEntity(Tiles.Station.class,new ResourceLocation(ID,"network_station"));
        NetworkRegistry.INSTANCE.registerGuiHandler(this,new Menus.Handler());
        RackInteraction.init();OdnsPackets.register();CryptoPackets.register();ExchangePackets.register();PowerTickets.init();
    }
    @Mod.EventHandler public void serverStopped(net.minecraftforge.fml.common.event.FMLServerStoppedEvent e){OdnsMarket.reset();ExchangeRuntime.reset();EconomyAccess.closeAll();}
    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> e){e.getRegistry().registerAll(Hardware.BLOCKS);e.getRegistry().registerAll(Hardware.TOWER_SECTIONS);}
    @SubscribeEvent public static void items(RegistryEvent.Register<Item> e){
        for(Block b:Hardware.BLOCKS){
            ItemBlock ib;
            if(b==Hardware.LAPTOP_BLOCK)ib=(ItemBlock)Hardware.LAPTOP;
            else if(b instanceof Blocks.Chiller)ib=new Hardware.ChillerItem((Blocks.Chiller)b);
            else if(b instanceof Blocks.NetworkTerminal)ib=new Hardware.NetworkTerminalItem((Blocks.NetworkTerminal)b);
            else if(b instanceof Blocks.Transformer)ib=new Hardware.TransformerItem((Blocks.Transformer)b);
            else if(b==Hardware.COMPUTER)ib=new Hardware.PoweredItem(b,NetworkEquipment::dataosWatts);
            else if(b==Hardware.BATTERY)ib=new Hardware.PoweredItem(b,()->batteryOutput);
            else if(b==Hardware.TEST_RACK)ib=new Hardware.PoweredItem(b,()->Infrastructure.current().testRackWatts);
            else if(Hardware.antenna(b))ib=new Hardware.PoweredItem(b,NetworkEquipment.byId(b.getRegistryName().toString())::watts);
            else ib=new ItemBlock(b);
            ib.setRegistryName(b.getRegistryName());e.getRegistry().register(ib);
        }
        e.getRegistry().registerAll(Hardware.ITEMS.toArray(new Item[0]));
    }
}
