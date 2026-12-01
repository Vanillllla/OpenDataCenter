package odc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Configuration-directory layout for the packaged default and sparse overrides. */
final class BalanceProfiles {
    static final String DEFAULT="default", NORMAL="normal", WORLD_FILE="odc-balance-profile.json";
    private static final String SERVER_SETTINGS="settings.json", SINGLEPLAYER_SETTINGS="singleplayer.json";
    private static final List<String> BUILT_INS=Collections.unmodifiableList(Arrays.asList("easy",NORMAL,"hard"));
    private BalanceProfiles(){}

    static Path root(Path config){return config.resolve("odc").resolve("balance");}
    static boolean validId(String id){return id!=null&&id.matches("[a-z0-9][a-z0-9_.-]{0,47}")&&!id.endsWith(".")&&
        !id.matches("(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?");}

    static String canonicalId(String id){return DEFAULT.equals(id)?NORMAL:id;}
    static boolean builtIn(String id){return BUILT_INS.contains(canonicalId(id));}

    static BalanceCatalog load(Path root)throws IOException{
        migrateReserved(root);
        BalanceCatalog catalog=resolve(root,selected(root));
        export(root);
        return catalog;
    }

    static BalanceCatalog loadWorld(Path root,Path worldSelection,BooleanSupplier existingWorld)throws IOException{
        migrateReserved(root);
        String selection=readSelection(worldSelection,null);
        boolean first=selection==null;
        if(first){
            JsonObject defaults=worldDefaults(root);
            selection=defaults.get(existingWorld.getAsBoolean()?"legacyProfile":"activeProfile").getAsString();
        }
        BalanceCatalog catalog=resolve(root,selection);
        export(root);
        if(first)writeSelection(worldSelection,selection);
        return catalog;
    }

    static BalanceCatalog resolve(Path root,String id){
        id=canonicalId(id);
        if(!validId(id))throw BalanceData.invalid("profile","invalid profile ID");
        BalanceData stock=BalanceCatalog.defaults().data;
        BalanceData base=builtIn(id)?BalanceData.merge(stock,null,official(id)):stock;
        JsonObject legacy=optional(root.resolve("legacy.json"));
        JsonObject custom=builtIn(id)?null:profile(root,id);
        return new BalanceCatalog(legacy==null&&custom==null?base:BalanceData.merge(base,legacy,custom));
    }

    private static JsonObject official(String id){
        if(!NORMAL.equals(id)){
            String path="presets/"+id+".json";
            return checkProfile(BalanceData.object(BalanceData.read(BalanceData::resource,path),path),id,path);
        }
        JsonObject manifest=BalanceCatalog.defaults().data.manifest();
        manifest.addProperty("profileId",NORMAL);
        JsonObject profile=new JsonObject();profile.add("manifest",manifest);profile.add("overrides",new JsonObject());
        return profile;
    }

    private static JsonObject profile(Path root,String id){
        Path file=root.resolve("profiles").resolve(id).resolve("profile.json");
        return checkProfile(read(file),id,file.toString());
    }

    private static JsonObject checkProfile(JsonObject profile,String id,String source){
        JsonElement manifest=profile.get("manifest");
        if(manifest==null||!manifest.isJsonObject()||!manifest.getAsJsonObject().has("profileId")||
            !BalanceData.isString(manifest.getAsJsonObject().get("profileId"))||
            !id.equals(manifest.getAsJsonObject().get("profileId").getAsString()))
            throw BalanceData.invalid(source+".manifest.profileId","must match "+id);
        return profile;
    }

    static List<String> choices(Path root)throws IOException{
        List<String> choices=new ArrayList<>(BUILT_INS);
        Path profiles=root.resolve("profiles");
        if(Files.isDirectory(profiles))try(Stream<Path> directories=Files.list(profiles)){
            choices.addAll(directories.filter(folder->Files.isRegularFile(folder.resolve("profile.json")))
                .map(folder->folder.getFileName().toString()).filter(id->validId(id)&&!builtIn(id)).sorted()
                .collect(Collectors.toList()));
        }
        return choices;
    }

    static String description(Path root,String id){
        JsonObject manifest=(builtIn(id)?official(canonicalId(id)):profile(root,id)).getAsJsonObject("manifest");
        JsonElement description=manifest.get("description");
        if(description==null||!BalanceData.isString(description)||description.getAsString().length()>256)
            throw BalanceData.invalid(id+".manifest.description","invalid description");
        return description.getAsString();
    }

    static String selected(Path root){return readSelection(root.resolve(SERVER_SETTINGS),NORMAL);}
    static String selectedWorld(Path selection,String active){return readSelection(selection,active);}
    static String singleplayerDefault(Path root)throws IOException{
        migrateReserved(root);
        return worldDefaults(root).get("activeProfile").getAsString();
    }
    static void selectSingleplayerDefault(Path root,String id)throws IOException{
        migrateReserved(root);
        resolve(root,id);
        JsonObject value=worldDefaults(root);
        value.addProperty("activeProfile",canonicalId(id));
        LegacyPrices.atomicWrite(root.resolve(SINGLEPLAYER_SETTINGS),BalanceData.encoded(value));
    }
    static void selectWorld(Path root,Path selection,String id)throws IOException{
        resolve(root,id);
        writeSelection(selection,id);
    }

    private static JsonObject worldDefaults(Path root)throws IOException{
        Path file=root.resolve(SINGLEPLAYER_SETTINGS);
        JsonObject value=optional(file);
        if(value==null){
            value=selection(NORMAL);
            value.addProperty("legacyProfile",selected(root));
            LegacyPrices.atomicWrite(file,BalanceData.encoded(value));
            return value;
        }
        if(!validVersion(value)||value.entrySet().size()!=3)
            throw BalanceData.invalid(file.toString(),"invalid singleplayer selection");
        for(String key:Arrays.asList("activeProfile","legacyProfile"))
            value.addProperty(key,readId(value,key,file));
        return value;
    }

    private static String readSelection(Path file,String fallback){
        JsonObject value=optional(file);
        if(value==null)return fallback;
        if(!validVersion(value)||value.entrySet().size()!=2)
            throw BalanceData.invalid(file.toString(),"invalid selection schema");
        return readId(value,"activeProfile",file);
    }
    private static boolean validVersion(JsonObject settings){
        JsonElement version=settings.get("schemaVersion");
        return version!=null&&version.isJsonPrimitive()&&version.getAsJsonPrimitive().isNumber()&&
            version.getAsBigDecimal().compareTo(java.math.BigDecimal.valueOf(BalanceData.SCHEMA_VERSION))==0;
    }
    private static String readId(JsonObject value,String key,Path file){
        JsonElement id=value.get(key);
        if(id==null||!BalanceData.isString(id)||!validId(id.getAsString()))
            throw BalanceData.invalid(file.toString(),"invalid "+key);
        return canonicalId(id.getAsString());
    }
    private static JsonObject selection(String id){
        JsonObject value=new JsonObject();value.addProperty("schemaVersion",BalanceData.SCHEMA_VERSION);
        value.addProperty("activeProfile",canonicalId(id));
        return value;
    }
    private static void writeSelection(Path file,String id)throws IOException{
        LegacyPrices.atomicWrite(file,BalanceData.encoded(selection(id)));
    }

    static JsonObject optional(Path file){return Files.notExists(file)?null:read(file);}
    static JsonObject read(Path file){
        return BalanceData.object(BalanceData.read(name->Files.newInputStream(file),file.toString()),file.toString());
    }
    private static void export(Path root)throws IOException{
        BalanceData stock=BalanceCatalog.defaults().data;
        writeIfChanged(root.resolve("default.json"),BalanceData.encoded(stock.snapshot()));
        writeIfChanged(root.resolve("schema.json"),BalanceData.encoded(BalanceData.read(BalanceData::resource,"schema.json")));
        for(String id:Arrays.asList("easy","hard"))
            writeIfChanged(root.resolve("presets/"+id+".json"),BalanceData.encoded(official(id)));
        Path settings=root.resolve(SERVER_SETTINGS);
        if(Files.notExists(settings))writeSelection(settings,NORMAL);
    }

    /** Before the first preset export, preserve profiles which used the newly reserved names. */
    private static void migrateReserved(Path root)throws IOException{
        if(Files.exists(root.resolve("presets/easy.json")))return;
        JsonObject previous=optional(root.resolve("default.json"));
        if(previous==null)return;
        JsonElement manifest=previous.get("manifest");
        if(manifest==null||!manifest.isJsonObject())return;
        JsonElement version=manifest.getAsJsonObject().get("modVersion");
        if(version==null||!BalanceData.isString(version)||!version.getAsString().matches("0\\.7\\.6\\.[456]-alpha"))return;
        String selected=selected(root), raw=rawServerId(root);
        for(String id:BUILT_INS){
            Path file=root.resolve("profiles/"+id+"/profile.json");
            if(!Files.isRegularFile(file))continue;
            JsonObject old;
            try{old=profile(root,id);}
            catch(IllegalArgumentException ex){
                if(id.equals(selected)&&!DEFAULT.equals(raw))throw ex;
                continue;
            }
            String stem=id+"-legacy", migrated=stem;
            for(int suffix=2;;suffix++){
                Path copy=root.resolve("profiles/"+migrated+"/profile.json");
                old.getAsJsonObject("manifest").addProperty("profileId",migrated);
                byte[] content=BalanceData.encoded(old);
                if(Files.notExists(copy)){LegacyPrices.atomicWrite(copy,content);break;}
                if(Files.size(copy)==content.length&&Arrays.equals(content,Files.readAllBytes(copy)))break;
                migrated=stem+"-"+suffix;
            }
            if(id.equals(selected)&&!DEFAULT.equals(raw))
                writeSelection(root.resolve(SERVER_SETTINGS),migrated);
        }
    }
    private static String rawServerId(Path root){
        JsonObject settings=optional(root.resolve(SERVER_SETTINGS));
        return settings==null?DEFAULT:settings.get("activeProfile").getAsString();
    }
    private static void writeIfChanged(Path path,byte[] content)throws IOException{
        if(Files.exists(path)&&Files.size(path)==content.length&&Arrays.equals(content,Files.readAllBytes(path)))return;
        LegacyPrices.atomicWrite(path,content);
    }
}
