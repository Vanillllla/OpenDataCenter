package odc;

import java.nio.file.Path;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.registry.GameRegistry;

@Mod(modid=ODC.ID, name="OpenDataCenter", version=ODC.VERSION, acceptedMinecraftVersions="[1.12.2]",
    dependencies="required-after:forge@[14.23.5.2859,);after:hbm", guiFactory="odc.DifficultyGuiFactory")
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class ODC {
    public static final String ID="odc", VERSION="0.8.6.6";
    @Mod.Instance(ID) public static ODC instance;
    private static Path config, forgeConfig;
    static OmazonCatalog omazon;
    static Path balanceRoot(){return BalanceProfiles.root(config);}
    static Path worldBalanceSelection(MinecraftServer server){
        return server.getActiveAnvilConverter().getFile(server.getFolderName(),BalanceProfiles.WORLD_FILE).toPath();
    }
    static int transformerWatts(int tier){return Infrastructure.current().transformerWatts(tier);}
    static int conversionRate(TransformerCore.Input input){
        Infrastructure.Power power=Infrastructure.current().power;
        return input==TransformerCore.Input.HE?power.heMilliJoules:power.feMilliJoules;
    }
    static int persistentSourceChunks=64;
    static int deliverySeconds=15;
    static int journalLimit=256;
    static int balanceSyncTimeoutSeconds=BalanceSyncPolicy.DEFAULT_SECONDS;
    static boolean requireEnergy=true;
    static boolean naturalWear=true;
    static double lifetimeMultiplier=1;
    static boolean giveStarterGuide=true;
    @Mod.EventHandler public void preInit(FMLPreInitializationEvent e) {
        config=e.getModConfigurationDirectory().toPath();
        forgeConfig=e.getSuggestedConfigurationFile().toPath();
        Configuration c=new Configuration(forgeConfig.toFile());
        c.load();
        requireEnergy=c.getBoolean("requireEnergy","energy",true,"Require electricity for computers, racks and network devices.");
        persistentSourceChunks=c.getInt("persistentSourceChunks","energy",64,0,1024,"Maximum source/connection chunks forced per dimension; 0 disables ODC chunk loading.");
        deliverySeconds=c.getInt("deliverySeconds","delivery",15,1,86400,"Marketplace delivery time in seconds (20 game ticks per second).");
        journalLimit=c.getInt("journalLimit","dataos",256,16,4096,"Maximum retained events per data center.");
        balanceSyncTimeoutSeconds=c.getInt("balanceSyncTimeoutSeconds","network",BalanceSyncPolicy.DEFAULT_SECONDS,
            BalanceSyncPolicy.MIN_SECONDS,BalanceSyncPolicy.MAX_SECONDS,"Real seconds to wait for a remote client's balance catalog acknowledgement. Local integrated-server connections do not need a transfer. Restart Minecraft/server after changing.");
        giveStarterGuide=c.getBoolean("giveStarterGuide","guide",true,"Give each player one introductory book per world, retrying when inventory space is available. Restart Minecraft/server after changing.");
        naturalWear=c.getBoolean("enabled","reliability",true,"Enable natural wear independently of thermal damage. Restart after changing.");
        double configuredLifetime=c.get("reliability","lifetimeMultiplier",1.0,"Multiplier for newly initialized component lifetimes.",0.01,100.0).getDouble();
        lifetimeMultiplier=Double.isFinite(configuredLifetime)?Math.max(0.01,Math.min(100.0,configuredLifetime)):1.0;
        c.save();
        GameRegistry.registerTileEntity(Tiles.Rack.class,new ResourceLocation(ID,"rack"));
        GameRegistry.registerTileEntity(ParcelLockerTile.class,new ResourceLocation(ID,"parcel_locker"));
        GameRegistry.registerTileEntity(RepairTile.class,new ResourceLocation(ID,"repair_bench"));
        GameRegistry.registerTileEntity(Tiles.Workbench.class,new ResourceLocation(ID,"workbench"));
        GameRegistry.registerTileEntity(Tiles.Computer.class,new ResourceLocation(ID,"computer"));
        GameRegistry.registerTileEntity(LaptopTile.class,new ResourceLocation(ID,"laptop"));
        GameRegistry.registerTileEntity(Tiles.Battery.class,new ResourceLocation(ID,"battery"));
        GameRegistry.registerTileEntity(Tiles.Transformer.class,new ResourceLocation(ID,"transformer"));
        GameRegistry.registerTileEntity(Tiles.Chiller.class,new ResourceLocation(ID,"liquid_chiller"));
        GameRegistry.registerTileEntity(Tiles.NetworkTerminal.class,new ResourceLocation(ID,"network_terminal"));
        GameRegistry.registerTileEntity(Tiles.Station.class,new ResourceLocation(ID,"network_station"));
        NetworkRegistry.INSTANCE.registerGuiHandler(this,new Menus.Handler());
        RackInteraction.init();OdnsPackets.register();OmazonPackets.register();ComponentPackets.register();RepairPackets.register();StoreOfferPackets.register();CryptoPackets.register();ExchangePackets.register();PoolConfiguratorMenu.register();BalancePackets.register();PowerTickets.init();
    }
    @Mod.EventHandler public void serverAboutToStart(net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent event){
        ReliabilityRuntime.reset();
        try{
            LegacyBalance.migrate(config,forgeConfig);
            MinecraftServer server=event.getServer();
            BalanceCatalog selected=server.isDedicatedServer()?BalanceProfiles.load(balanceRoot()):
                BalanceProfiles.loadWorld(balanceRoot(),worldBalanceSelection(server),()->{
                    WorldInfo info=server.getActiveAnvilConverter().getWorldInfo(server.getFolderName());
                    return info!=null&&info.isInitialized();
                });
            BalancePackets.start(selected);
            BalanceCatalog.activateServer(selected);
            OdnsMarket.reset();ExchangeRuntime.reset();
            System.out.println("[ODC] Balance profile "+selected.data.profileId+" SHA-256 "+selected.data.checksum);
            for(String warning:selected.warnings)System.err.println("[ODC] Balance warning: "+warning);
        }catch(java.io.IOException|IllegalArgumentException ex){
            throw new IllegalStateException("OpenDataCenter balance profile rejected at "+balanceRoot()+": "+ex.getMessage(),ex);
        }
    }
    @Mod.EventHandler public void serverStarting(net.minecraftforge.fml.common.event.FMLServerStartingEvent e){
        try{
            omazon=OmazonCatalog.load(config.resolve("odc/omazon"),OmazonCatalog.registry(e.getServer()));
            for(String warning:omazon.warnings)System.err.println("[ODC] OMazon: "+warning);
        }catch(Exception ex){
            omazon=new OmazonCatalog();System.err.println("[ODC] OMazon catalog unavailable: "+ex);
        }
        OmazonPackets.start();
        ComponentPackets.catalog=new ComponentCatalog(BalanceCatalog.current());
        try{OmazonPackets.openMarket(e.getServer().getWorld(0));}
        catch(Exception ex){System.err.println("[ODC] OMazon world state unavailable: "+ex);}
        EconomyCommands.register(e);
    }
    @Mod.EventHandler public void serverStopped(net.minecraftforge.fml.common.event.FMLServerStoppedEvent e){
        ReliabilityRuntime.reset();
        StoreOfferPackets.stop();ComponentPackets.catalog=null;OmazonPackets.market=null;omazon=null;BalancePackets.stop();BalanceCatalog.activateServer(null);OdnsMarket.reset();ExchangeRuntime.reset();EconomyAccess.closeAll();
    }
    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> e){e.getRegistry().registerAll(Hardware.BLOCKS);e.getRegistry().registerAll(Hardware.TOWER_SECTIONS);}
    @SubscribeEvent public static void items(RegistryEvent.Register<Item> e){
        for(Block b:Hardware.BLOCKS){
            ItemBlock ib;
            if(b==Hardware.LAPTOP_BLOCK)ib=(ItemBlock)Hardware.LAPTOP;
            else if(b==Hardware.LOCKER)ib=new ParcelLockerBlock.LockerItem();
            else if(b==Hardware.REPAIR)ib=new RepairBlock.BenchItem();
            else if(b instanceof Blocks.Chiller)ib=new Hardware.ChillerItem((Blocks.Chiller)b);
            else if(b instanceof Blocks.NetworkTerminal)ib=new Hardware.NetworkTerminalItem((Blocks.NetworkTerminal)b);
            else if(b instanceof Blocks.Transformer)ib=new Hardware.TransformerItem((Blocks.Transformer)b);
            else if(b==Hardware.COMPUTER)ib=new Hardware.PoweredItem(b,NetworkEquipment::dataosWatts);
            else if(b==Hardware.BATTERY)ib=new Hardware.PoweredItem(b,()->Infrastructure.current().creativeBatteryWatts);
            else if(b==Hardware.TEST_RACK)ib=new Hardware.PoweredItem(b,()->Infrastructure.current().testRackWatts);
            else if(Hardware.antenna(b))ib=new Hardware.PoweredItem(b,NetworkEquipment.byId(b.getRegistryName().toString())::watts);
            else ib=new ItemBlock(b);
            ib.setRegistryName(b.getRegistryName());e.getRegistry().register(ib);
        }
        e.getRegistry().registerAll(Hardware.ITEMS.toArray(new Item[0]));
    }
}
