package odc;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

final class StarterKit {
    private static final String DELIVERED="odcStarterDelivered";

    static List<OdnsJournal.Line> contents(){
        BalanceEconomy.ServerOffer build=BalanceCatalog.defaults().economy.serverOffers.get("odc:prebuilt_starter_reference");
        List<OdnsJournal.Line> lines=new ArrayList<>();
        lines.add(new OdnsJournal.Line(build.chassis,0,1,build.components(),true));
        for(String id:new String[]{"rack","workbench","computer","network_terminal","radio_station","transformer_t1","switch_basic"})
            lines.add(new OdnsJournal.Line("odc:"+id,0,1,new String[0],false));
        for(String id:new String[]{"data_cable","fiber_cable","power_cable"})
            lines.add(new OdnsJournal.Line("odc:"+id,0,32,new String[0],false));
        lines.add(new OdnsJournal.Line("odc:ethernet_patch",0,2,new String[0],false));
        return lines;
    }

    static boolean delivered(EntityPlayerMP player){return player.getEntityData().getBoolean(DELIVERED);}

    /** Persist the receipt and items in the same NBT commit before releasing the journal. */
    static void saveDelivery(EntityPlayerMP player)throws IOException{
        player.getEntityData().setBoolean(DELIVERED,true);
        try{
            savePlayer(player);
        }catch(IOException|RuntimeException ex){
            player.getEntityData().removeTag(DELIVERED);
            throw ex;
        }
    }

    static void savePlayer(EntityPlayerMP player)throws IOException{
        MinecraftServer server=player.getServerWorld().getMinecraftServer();
        Path world=server.getWorld(0).getSaveHandler().getWorldDirectory().toPath();
        Path players=world.resolve("playerdata");
        boolean host=server.isSinglePlayer()&&player.getName().equals(server.getServerOwner());
        Path target=host?world.resolve("level.dat"):players.resolve(player.getCachedUniqueIdString()+".dat");
        commitPlayerData(target,player.writeToNBT(new NBTTagCompound()),host);
    }

    static void commitPlayerData(Path target,NBTTagCompound payload,boolean host)throws IOException{
        if(host){
            NBTTagCompound level;
            try(InputStream input=Files.newInputStream(target)){level=CompressedStreamTools.readCompressed(input);}
            if(!level.hasKey("Data",10))throw new IOException("Missing world data");
            level.getCompoundTag("Data").setTag("Player",payload);
            payload=level;
        }
        Path directory=target.getParent();
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,"odc-starter-",".tmp");
        boolean moved=false;
        try{
            ByteArrayOutputStream compressed=new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(payload,compressed);
            try(FileOutputStream file=new FileOutputStream(temp.toFile())){
                compressed.writeTo(file);
                file.getFD().sync();
            }
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            moved=true;
            // Directory fsync is unavailable on some platforms, including Windows.
            try(FileChannel parent=FileChannel.open(directory,StandardOpenOption.READ)){parent.force(true);}
            catch(IOException|UnsupportedOperationException|SecurityException ignored){}
        }finally{
            if(!moved)Files.deleteIfExists(temp);
        }
    }
}
