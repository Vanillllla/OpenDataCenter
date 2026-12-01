package odc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Configuration-directory layout for the packaged default and sparse overrides. */
final class BalanceProfiles {
    static final String DEFAULT="default";
    private BalanceProfiles(){}

    static Path root(Path config){return config.resolve("odc").resolve("balance");}
    static boolean validId(String id){return id!=null&&id.matches("[a-z0-9][a-z0-9_.-]{0,47}")&&!id.endsWith(".")&&
        !id.matches("(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?");}

    static BalanceCatalog load(Path root)throws IOException{
        BalanceCatalog stock=BalanceCatalog.defaults();
        JsonObject legacy=optional(root.resolve("legacy.json"));
        String id=selected(root);
        JsonObject profile=null;
        if(!DEFAULT.equals(id)){
            Path folder=root.resolve("profiles").resolve(id);
            if(!Files.isDirectory(folder))throw BalanceData.invalid("settings.json","profile directory not found for "+id);
            profile=read(folder.resolve("profile.json"));
        }
        BalanceCatalog selected=legacy==null&&profile==null?stock:new BalanceCatalog(BalanceData.merge(stock.data,legacy,profile));
        if(!selected.data.profileId.equals(id))
            throw BalanceData.invalid("profile.json.manifest.profileId","must match selected profile "+id);
        export(root,stock.data);
        return selected;
    }

    static String selected(Path root){
        JsonObject settings=optional(root.resolve("settings.json"));
        if(settings==null)return DEFAULT;
        JsonElement id=settings.get("activeProfile");
        JsonElement version=settings.get("schemaVersion");
        if(settings.entrySet().size()!=2||version==null||!version.isJsonPrimitive()||
            !version.getAsJsonPrimitive().isNumber()||version.getAsBigDecimal().compareTo(java.math.BigDecimal.ONE)!=0||
            id==null||!BalanceData.isString(id)||!validId(id.getAsString()))
            throw BalanceData.invalid("settings.json","invalid schema version or profile ID");
        return id.getAsString();
    }

    static JsonObject optional(Path file){return Files.notExists(file)?null:read(file);}
    static JsonObject read(Path file){
        return BalanceData.object(BalanceData.read(name->Files.newInputStream(file),file.toString()),file.toString());
    }
    private static void export(Path root,BalanceData stock)throws IOException{
        writeIfChanged(root.resolve("default.json"),BalanceData.encoded(stock.snapshot()));
        writeIfChanged(root.resolve("schema.json"),BalanceData.encoded(BalanceData.read(BalanceData::resource,"schema.json")));
        Path selection=root.resolve("settings.json");
        if(Files.notExists(selection)){
            JsonObject settings=new JsonObject();settings.addProperty("schemaVersion",BalanceData.SCHEMA_VERSION);
            settings.add("activeProfile",new JsonPrimitive(DEFAULT));
            LegacyPrices.atomicWrite(selection,BalanceData.encoded(settings));
        }
    }
    private static void writeIfChanged(Path path,byte[] content)throws IOException{
        if(Files.exists(path)&&Files.size(path)==content.length&&Arrays.equals(content,Files.readAllBytes(path)))return;
        LegacyPrices.atomicWrite(path,content);
    }
}
