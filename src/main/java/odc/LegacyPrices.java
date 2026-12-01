package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/** One-time import of the previous ODNS user overrides. */
final class LegacyPrices {
    static Map<String,Long> load(Path config,Map<String,Long> defaults,BigDecimal multiplier)throws IOException{
        Path legacy=config.resolve("odns-prices.properties"), root=config.resolve("odc").resolve("balance"),
            imported=root.resolve("legacy-prices.json");
        if(!Files.exists(imported)&&!Files.exists(legacy))return defaults;
        if(!Files.exists(imported)){
            Properties raw=new Properties();
            try(java.io.InputStream input=Files.newInputStream(legacy)){raw.load(input);}
            JsonArray rows=new JsonArray();
            for(String id:defaults.keySet()){
                String value=raw.getProperty(id);
                if(value==null)continue;
                long price=EconomyStore.amount(value);
                if(price==defaults.get(id))continue;
                OdnsRules.price(price,multiplier);
                JsonObject row=new JsonObject();row.addProperty("id",id);row.addProperty("basePriceMilliNCoin",price);
                rows.add(row);
            }
            Path backup=root.resolve("backups").resolve("odns-prices.properties");
            Files.createDirectories(backup.getParent());
            if(!Files.exists(backup))Files.copy(legacy,backup);
            atomicWrite(imported,rows.toString().getBytes(StandardCharsets.UTF_8));
        }
        Map<String,Long> prices=new LinkedHashMap<>(defaults);
        JsonArray rows=BalanceData.read(file->Files.newInputStream(imported),imported.toString()).getAsJsonArray();
        java.util.Set<String> used=new java.util.HashSet<>();
        for(JsonElement record:rows){
            JsonObject row=record.getAsJsonObject();
            if(row.entrySet().size()!=2||!row.has("id")||!row.has("basePriceMilliNCoin")||!BalanceData.isString(row.get("id"))||
                !row.get("basePriceMilliNCoin").isJsonPrimitive()||!row.getAsJsonPrimitive("basePriceMilliNCoin").isNumber())
                throw BalanceData.invalid(imported.toString(),"invalid price record");
            String id=row.get("id").getAsString();
            if(!defaults.containsKey(id)||!used.add(id))throw BalanceData.invalid(imported.toString(),"unknown or repeated product "+id);
            long price=row.get("basePriceMilliNCoin").getAsBigDecimal().longValueExact();
            OdnsRules.price(price,multiplier);prices.put(id,price);
        }
        return Collections.unmodifiableMap(prices);
    }

    static void atomicWrite(Path path,byte[] content)throws IOException{
        Files.createDirectories(path.getParent());
        Path temp=Files.createTempFile(path.getParent(),".balance-",".tmp");
        try{
            try(java.nio.channels.FileChannel channel=java.nio.channels.FileChannel.open(temp,java.nio.file.StandardOpenOption.WRITE)){
                java.nio.ByteBuffer bytes=java.nio.ByteBuffer.wrap(content);
                while(bytes.hasRemaining())channel.write(bytes);
                channel.force(true);
            }
            try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){throw new IOException("Atomic replacement unavailable for "+path,e);}
        }finally{Files.deleteIfExists(temp);}
    }
}
