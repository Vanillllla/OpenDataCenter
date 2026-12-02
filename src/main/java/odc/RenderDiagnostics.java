package odc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.command.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid=ODC.ID,value=Side.CLIENT)
public final class RenderDiagnostics {
    private static boolean registered;
    private static long nextOverlay;
    private static String overlayText="";
    static void register(){if(!registered){ClientCommandHandler.instance.registerCommand(new Command());registered=true;}}
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase==TickEvent.Phase.END){ClientGraphics.camera(e.renderTickTime);return;}
        if(!RenderStats.active)return;
        if(Minecraft.getMinecraft().world==null){RenderStats.stop();RenderStats.restore();return;}
        RenderStats.frame(System.nanoTime());
    }
    @SubscribeEvent public static void overlay(RenderGameOverlayEvent.Text e){
        if(!RenderStats.overlay)return;
        long now=System.nanoTime();
        if(now>=nextOverlay){overlayText=RenderStats.brief();nextOverlay=now+1000000000L;}
        e.getLeft().add(overlayText);
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.world.WorldEvent.Unload e){
        if(e.getWorld().isRemote){RackRenderer.clearWorld();ClientGraphics.clearCamera();RenderStats.stop();RenderStats.restore();RenderStats.overlay=false;}
    }
    private static final class Command extends CommandBase {
        @Override public String getName(){return "odc_render_stats";}
        @Override public String getUsage(ICommandSender s){return "/odc_render_stats [start|stop|reset|report|overlay|layer <name> <on|off>|particles <0..100>|profile <ultra|high|medium|low>|restore]";}
        @Override public int getRequiredPermissionLevel(){return 0;}
        @Override public boolean checkPermission(MinecraftServer server,ICommandSender sender){return true;}
        @Override public List<String> getTabCompletions(MinecraftServer server,ICommandSender s,String[] args,BlockPos pos){
            if(args.length==1)return getListOfStringsMatchingLastWord(args,"start","stop","reset","report","overlay","layer","particles","profile","restore");
            if(args.length==2&&"layer".equals(args[0])){List<String> names=new ArrayList<>();for(RenderStats.Layer l:RenderStats.Layer.values())names.add(l.name().toLowerCase(Locale.ROOT));return getListOfStringsMatchingLastWord(args,names);}
            if(args.length==3&&"layer".equals(args[0]))return getListOfStringsMatchingLastWord(args,"on","off");
            if(args.length==2&&"profile".equals(args[0]))return getListOfStringsMatchingLastWord(args,"ultra","high","medium","low");
            if(args.length==2&&"particles".equals(args[0]))return getListOfStringsMatchingLastWord(args,"0","25","50","100");
            return Collections.emptyList();
        }
        @Override public void execute(MinecraftServer server,ICommandSender sender,String[] args)throws CommandException{
            String op=args.length==0?"report":args[0];
            if("layer".equals(op)){
                if(args.length!=3||!("on".equals(args[2])||"off".equals(args[2])))throw new WrongUsageException(getUsage(sender));
                try{RenderStats.set(RenderStats.Layer.valueOf(args[1].toUpperCase(Locale.ROOT)),"on".equals(args[2]));}
                catch(IllegalArgumentException ex){throw new CommandException("Unknown render layer: "+args[1]);}
            }else if("profile".equals(op)){
                if(args.length!=2)throw new WrongUsageException(getUsage(sender));
                try{GraphicsOptions.Profile profile=GraphicsOptions.Profile.valueOf(args[1].toUpperCase(Locale.ROOT));if(profile==GraphicsOptions.Profile.CUSTOM)throw new IllegalArgumentException();ClientGraphics.apply(GraphicsOptions.preset(profile));}
                catch(IllegalArgumentException ex){throw new CommandException("Unknown graphics preset: "+args[1]);}
                catch(IOException ex){throw new CommandException("Cannot save graphics settings: "+ex.getMessage());}
            }else if("particles".equals(op)){
                if(args.length!=2)throw new WrongUsageException(getUsage(sender));
                RenderStats.particlePercent(parseInt(args[1],0,100));
            }else{
                if(args.length>1)throw new WrongUsageException(getUsage(sender));
                switch(op){
                    case "start":RenderStats.start();break;
                    case "stop":RenderStats.stop();break;
                    case "reset":RenderStats.reset();break;
                    case "restore":RenderStats.restore();break;
                    case "overlay":RenderStats.overlay=!RenderStats.overlay;break;
                    case "report":
                        try{
                            Path folder=Minecraft.getMinecraft().gameDir.toPath().resolve("odc-render-reports");
                            Files.createDirectories(folder);
                            Path report=Files.createTempFile(folder,"render-",".json");
                            Files.write(report,RenderStats.json().getBytes(StandardCharsets.UTF_8));
                            sender.sendMessage(new TextComponentString("ODC report: "+report.toAbsolutePath()));
                        }catch(IOException ex){throw new CommandException("Cannot save ODC render report: "+ex.getMessage());}
                        break;
                    default:throw new WrongUsageException(getUsage(sender));
                }
            }
            nextOverlay=0;sender.sendMessage(new TextComponentString(RenderStats.brief()));
        }
    }
}
