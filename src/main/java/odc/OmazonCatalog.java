package odc;

import com.google.gson.*;
import com.google.gson.stream.*;
import com.google.gson.internal.Streams;
import java.io.*;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.advancements.Advancement;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.*;
import net.minecraft.nbt.JsonToNBT;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** Immutable after server startup. A product has one identity regardless of its category paths. */
final class OmazonCatalog {
    final Map<String,JsonObject> categories=new LinkedHashMap<>();
    final Map<String,Product> products=new LinkedHashMap<>();
    final List<String> warnings=new ArrayList<>();
    static final int MAX_PRODUCTS=8192, MAX_CATEGORIES=512;
    interface Registry {
        ItemStack stack(JsonObject spec);
        boolean advancement(String id);
    }
    static Registry registry(MinecraftServer server){
        return new Registry(){
            public ItemStack stack(JsonObject spec){
                String id=str(spec,"item","");
                require(id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"),"invalid registry ID "+id);
                Item item=ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
                require(item!=null&&item!=net.minecraft.init.Items.AIR,"missing item "+id);
                ItemStack stack=new ItemStack(item,1,integer(spec,"meta",0,0,32767));
                if(spec.has("nbt"))try{stack.setTagCompound(JsonToNBT.getTagFromJson(str(spec,"nbt","")));}
                catch(Exception e){throw new IllegalArgumentException("invalid SNBT for "+id,e);}
                return stack;
            }
            public boolean advancement(String id){return server.getAdvancementManager().getAdvancement(new ResourceLocation(id))!=null;}
        };
    }
    static void require(boolean valid,String message){if(!valid)throw new IllegalArgumentException(message);}
    static String str(JsonObject obj,String key,String fallback){
        if(!obj.has(key))return fallback;
        JsonElement v=obj.get(key);
        require(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString(),"invalid "+key);
        return v.getAsString();
    }
    static boolean enabled(JsonObject o){
        if(!o.has("enabled"))return true;
        JsonElement v=o.get("enabled");require(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isBoolean(),"invalid enabled");return v.getAsBoolean();
    }
    static BigDecimal number(JsonObject o,String key,String fallback){
        if(!o.has(key)){require(fallback!=null,"missing "+key);return new BigDecimal(fallback);}
        JsonElement n=o.get(key);require(n.isJsonPrimitive()&&n.getAsJsonPrimitive().isNumber(),"invalid "+key);
        BigDecimal value=n.getAsBigDecimal();
        require(value.precision()<=20&&Math.abs((long)value.scale())<=12,"out of range "+key);
        return value;
    }
    static int integer(JsonObject o,String k,int fallback,int min,int max){
        int n=number(o,k,Integer.toString(fallback)).intValueExact();
        require(n>=min&&n<=max,"invalid "+k);return n;
    }
    static JsonObject optional(JsonObject o,String key){
        if(!o.has(key))return null;
        JsonObject v=o.getAsJsonObject(key);return enabled(v)?v:null;
    }
    static String id(JsonObject o){
        String id=str(o,"id","");require(id.matches("[a-z0-9_.:-]{1,64}"),"invalid id");return id;
    }
    static List<String> strings(JsonObject o,String key,int max){
        JsonArray a=o.getAsJsonArray(key);require(a!=null&&a.size()>0&&a.size()<=max,"invalid "+key);
        List<String> result=new ArrayList<>();
        for(JsonElement e:a){require(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString(),"invalid "+key);result.add(e.getAsString());}
        return result;
    }
    static void labels(JsonObject o){
        str(o,"name","");str(o,"description","");
        if(o.has("translations"))for(Map.Entry<String,JsonElement> t:o.getAsJsonObject("translations").entrySet())
            require(t.getValue().isJsonPrimitive()&&t.getValue().getAsJsonPrimitive().isString(),"invalid translation");
    }
    static final class Product {
        final String id; final JsonObject json; final long base;
        final List<ItemStack> stacks=new ArrayList<>();final List<Integer> counts=new ArrayList<>();
        final List<String> advancements;final boolean any;
        final OmazonRules rules;
        Product(JsonObject o,Registry registry,Set<String> categories){
            this.id=id(o);json=o;labels(o);
            require(categories.containsAll(strings(o,"categories",64)),"unknown or disabled category");
            base=number(o,"price",null).movePointRight(3).longValueExact();require(base>0,"invalid price");
            rules=new OmazonRules(o,base);
            require(o.has("item")!=o.has("items"),"specify item or items");
            if(o.has("item"))part(o,registry);
            else{
                JsonArray parts=o.getAsJsonArray("items");require(parts.size()>0&&parts.size()<=32,"invalid bundle size");
                for(JsonElement part:parts)part(part.getAsJsonObject(),registry);
            }
            JsonObject r=optional(o,"requirements");
            advancements=r==null?Collections.emptyList():strings(r,"advancements",32);
            String mode=r==null?"all":str(r,"mode","all");
            require(mode.equals("any")||mode.equals("all"),"invalid advancement mode");any=mode.equals("any");
            for(String a:advancements)require(a.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")&&registry.advancement(a),"missing advancement "+a);
        }
        void part(JsonObject o,Registry registry){
            stacks.add(registry.stack(o));counts.add(integer(o,"count",1,1,65536));
        }
        boolean unlocked(EntityPlayerMP p){
            return unlocked(id->{
                Advancement a=p.getServerWorld().getMinecraftServer().getAdvancementManager().getAdvancement(new ResourceLocation(id));
                return a!=null&&p.getAdvancements().getProgress(a).isDone();
            });
        }
        boolean unlocked(java.util.function.Predicate<String> progress){
            for(String id:advancements){
                boolean done=progress.test(id);
                if(done==any)return any;
            }
            return !any;
        }
    }
    static JsonElement read(Path file)throws IOException{
        require(Files.size(file)<=8388608,"file exceeds 8 MiB");
        try(Reader in=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
            JsonReader reader=new JsonReader(in);reader.setLenient(false);
            JsonElement value=Streams.parse(reader);
            require(reader.peek()==JsonToken.END_DOCUMENT,"trailing JSON");return value;
        }
    }
    void entries(Path file,Consumer<JsonObject> accept){
        try{
            for(JsonElement entry:read(file).getAsJsonArray())try{
                JsonObject o=entry.getAsJsonObject();
                require(o.toString().getBytes(StandardCharsets.UTF_8).length<=12000,"entry exceeds 12 KB");accept.accept(o);
            }catch(RuntimeException e){warnings.add(file+": "+(entry.isJsonObject()?entry.getAsJsonObject().get("id"):"?")+" "+e);}
        }catch(Exception e){warnings.add(file+": "+e);}
    }
    static OmazonCatalog load(Path root,Registry registry)throws IOException{
        if(!Files.exists(root)){
            Files.createDirectories(root.resolve("catalog"));
            for(String name:new String[]{"categories.json","settings.json","vanilla.json"})
                try(InputStream in=OmazonCatalog.class.getResourceAsStream("/assets/odc/omazon/"+name)){
                    Files.copy(in,root.resolve(name.equals("vanilla.json")?"catalog/"+name:name));
                }
        }
        OmazonCatalog c=new OmazonCatalog();
        if(!enabled(read(root.resolve("settings.json")).getAsJsonObject()))return c;
        Set<String> seen=new HashSet<>();
        c.entries(root.resolve("categories.json"),o->{
            String id=id(o);require(seen.add(id),"duplicate category");if(!enabled(o))return;
            labels(o);require(!str(o,"name","").isEmpty(),"missing name");
            str(o,"parent","");integer(o,"order",0,Integer.MIN_VALUE,Integer.MAX_VALUE);
            if(o.has("icon")){
                JsonObject spec=new JsonObject();if(o.get("icon").isJsonPrimitive())spec.addProperty("item",str(o,"icon",""));else spec=o.getAsJsonObject("icon");
                registry.stack(spec);
            }
            require(c.categories.size()<MAX_CATEGORIES,"too many categories");c.categories.put(id,o);
        });
        for(String start:new ArrayList<>(c.categories.keySet())){
            String cursor=start;Set<String> ancestors=new HashSet<>();
            while(!cursor.isEmpty()){
                JsonObject parent=c.categories.get(cursor);
                if(parent==null||!ancestors.add(cursor)||ancestors.size()>32){
                    c.categories.remove(start);c.warnings.add("Invalid category path: "+start);break;
                }
                cursor=str(parent,"parent","");
            }
        }
        seen.clear();
        Path dir=root.resolve("catalog");
        if(Files.isDirectory(dir))try(Stream<Path> files=Files.list(dir)){
            files.filter(f->f.getFileName().toString().endsWith(".json")).sorted().forEach(f->c.entries(f,o->{
                String id=id(o);require(seen.add(id),"duplicate product");if(!enabled(o))return;
                require(c.products.size()<MAX_PRODUCTS,"too many products");
                c.products.put(id,new Product(o,registry,c.categories.keySet()));
            }));
        }
        return c;
    }
}
