package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Immutable, schema-checked input for the typed runtime catalogs. */
final class BalanceData {
    static final String ROOT="/odc/balance/";
    static final int SCHEMA_VERSION=1;
    static final int MAX_BYTES=1024*1024;
    private static final String SCHEMA_FILE="schema.json";
    /** Accept legacy switch files/profiles without retaining an obsolete speed limit. */
    private static boolean obsolete(String file,String field){return "infrastructure/switches.json".equals(file)&&"portBandwidthMbps".equals(field);}

    interface Source { InputStream open(String path) throws IOException; }

    static final class Row {
        private final JsonObject values;
        final String path;
        Row(JsonObject values,String path){this.values=values;this.path=path;}
        boolean has(String key){return values.has(key);}
        String text(String key){return values.get(key).getAsString();}
        int integer(String key){return values.get(key).getAsInt();}
        long whole(String key){return values.get(key).getAsLong();}
        double number(String key){return values.get(key).getAsDouble();}
        BigDecimal decimal(String key){return values.get(key).getAsBigDecimal();}
        boolean flag(String key){return values.get(key).getAsBoolean();}
        IllegalArgumentException error(String key,String message){return invalid(path+"."+key,message);}
    }

    private static class Schema {
        static final JsonObject SCHEMA=read(BalanceData::resource,SCHEMA_FILE).getAsJsonObject();
    }
    private static class Defaults {
        static final BalanceData DATA=load(file->resource("default/"+file));
    }
    static BalanceData defaults(){return Defaults.DATA;}
    static InputStream resource(String path){return BalanceData.class.getResourceAsStream(ROOT+path);}

    private final Map<String,Map<String,Row>> files;
    final String profileId, catalogVersion, modVersion, description, checksum;

    private BalanceData(Map<String,Map<String,Row>> files,JsonObject manifest){
        this.files=Collections.unmodifiableMap(files);
        profileId=manifest.get("profileId").getAsString();
        catalogVersion=manifest.get("catalogVersion").getAsString();
        modVersion=manifest.get("modVersion").getAsString();
        description=manifest.get("description").getAsString();
        checksum=sha256(encoded(documents()));
    }

    static BalanceData load(Source source){
        JsonObject manifest=object(read(source,"manifest.json"),"manifest.json");
        JsonObject documents=new JsonObject();
        for(Map.Entry<String,JsonElement> file:Schema.SCHEMA.getAsJsonObject("files").entrySet())
            documents.add(file.getKey(),read(source,file.getKey()));
        return validateDocuments(manifest,documents);
    }

    static BalanceData validateDocuments(JsonObject manifest,JsonObject documents){
        validate(manifest,Schema.SCHEMA.getAsJsonObject("manifest"),"manifest.json");
        Map<String,Map<String,Row>> files=new LinkedHashMap<>();
        if(documents.entrySet().size()!=Schema.SCHEMA.getAsJsonObject("files").entrySet().size())
            throw invalid("catalog","unexpected number of catalog files");
        for(Map.Entry<String,JsonElement> file:Schema.SCHEMA.getAsJsonObject("files").entrySet()){
            String name=file.getKey();
            JsonElement document=documents.get(name);
            if(document==null||!document.isJsonArray())throw invalid(name,"expected an array");
            Map<String,Row> rows=new LinkedHashMap<>();
            int index=0;
            for(JsonElement record:document.getAsJsonArray()){
                String path=name+"["+index+"]";
                index++;
                JsonObject values=copy(object(record,path));
                if(obsolete(name,"portBandwidthMbps"))values.remove("portBandwidthMbps");
                JsonElement id=values.get("id");
                if(id!=null&&isString(id))path=name+"#"+id.getAsString();
                validate(values,file.getValue().getAsJsonObject(),path);
                if(rows.put(values.get("id").getAsString(),new Row(copy(values),path))!=null)
                    throw invalid(path,"duplicate ID");
            }
            files.put(name,Collections.unmodifiableMap(rows));
        }
        for(Map.Entry<String,Map<String,Row>> file:files.entrySet()){
            JsonObject fields=Schema.SCHEMA.getAsJsonObject("files").getAsJsonObject(file.getKey());
            for(Map.Entry<String,JsonElement> entry:fields.entrySet()){
                JsonObject field=entry.getValue().getAsJsonObject();
                if(!field.has("reference"))continue;
                String key=entry.getKey(), target=field.get("reference").getAsString();
                for(Row row:file.getValue().values())
                    if(!files.get(target).containsKey(row.text(key)))
                        throw row.error(key,"unknown ID "+row.text(key)+" in "+target);
            }
        }
        return new BalanceData(files,manifest);
    }

    JsonObject manifest(){
        JsonObject manifest=new JsonObject();
        manifest.addProperty("schemaVersion",SCHEMA_VERSION);manifest.addProperty("profileId",profileId);
        manifest.addProperty("catalogVersion",catalogVersion);manifest.addProperty("modVersion",modVersion);
        manifest.addProperty("description",description);
        return manifest;
    }

    private JsonObject documents(){
        JsonObject result=new JsonObject();
        for(Map.Entry<String,Map<String,Row>> file:files.entrySet()){
            JsonArray records=new JsonArray();
            for(Row row:new TreeMap<>(file.getValue()).values())records.add(copy(row.values));
            result.add(file.getKey(),records);
        }
        return result;
    }

    JsonObject snapshot(){
        JsonObject envelope=new JsonObject();
        envelope.add("manifest",manifest());envelope.add("catalog",documents());envelope.addProperty("checksum",checksum);
        return envelope;
    }

    static BalanceData fromSnapshot(JsonObject snapshot){
        if(snapshot.entrySet().size()!=3||!snapshot.has("manifest")||!snapshot.has("catalog")||!snapshot.has("checksum"))
            throw invalid("snapshot","expected manifest, catalog and checksum");
        BalanceData data=validateDocuments(object(snapshot.get("manifest"),"manifest"),
            object(snapshot.get("catalog"),"catalog"));
        if(!isString(snapshot.get("checksum"))||!data.checksum.equals(snapshot.get("checksum").getAsString()))
            throw invalid("checksum","catalog contents do not match");
        return data;
    }

    static BalanceData merge(BalanceData base,JsonObject legacy,JsonObject profile){
        JsonObject manifest=base.manifest();
        JsonObject documents=base.documents();
        if(legacy!=null)applyOverrides(documents,legacy);
        if(profile!=null){
            if(profile.entrySet().size()!=2||!profile.has("manifest")||!profile.has("overrides"))
                throw invalid("profile.json","expected manifest and overrides");
            manifest=object(profile.get("manifest"),"manifest");
            validate(manifest,Schema.SCHEMA.getAsJsonObject("manifest"),"manifest");
            applyOverrides(documents,object(profile.get("overrides"),"overrides"));
        }
        return validateDocuments(manifest,documents);
    }

    private static void applyOverrides(JsonObject documents,JsonObject overrides){
        for(Map.Entry<String,JsonElement> file:overrides.entrySet()){
            String name=file.getKey();
            JsonObject fields=Schema.SCHEMA.getAsJsonObject("files").getAsJsonObject(name);
            if(fields==null||!file.getValue().isJsonArray())throw invalid(name,"unknown file or malformed overrides");
            Map<String,JsonObject> rows=new TreeMap<>();
            for(JsonElement record:documents.getAsJsonArray(name)){
                JsonObject row=record.getAsJsonObject();
                rows.put(row.get("id").getAsString(),row);
            }
            java.util.Set<String> used=new java.util.HashSet<>();
            for(JsonElement record:file.getValue().getAsJsonArray()){
                JsonObject patch=object(record,name);
                if(!patch.has("id")||!isString(patch.get("id")))throw invalid(name,"override requires a text ID");
                String id=patch.get("id").getAsString(),path=name+"#"+id;
                if(!used.add(id))throw invalid(path,"duplicate override ID");
                JsonObject row=rows.get(id);
                if(row==null){
                    if(!name.equals(Part.SOCKETS)&&!name.equals(Part.MEMORY_TYPES))
                        throw invalid(path,"new ID is only allowed in socket and memory registries");
                    row=new JsonObject();row.addProperty("id",id);rows.put(id,row);
                }
                for(Map.Entry<String,JsonElement> field:patch.entrySet()){
                    String key=field.getKey();
                    if(key.equals("id")||obsolete(name,key))continue;
                    if(!fields.has(key))throw invalid(path+"."+key,"unknown field");
                    if(!fields.getAsJsonObject(key).get("editable").getAsBoolean())
                        throw invalid(path+"."+key,"field belongs to the identity or geometry");
                    row.add(key,field.getValue());
                }
            }
            JsonArray merged=new JsonArray();rows.values().forEach(merged::add);documents.add(name,merged);
        }
    }

    private static JsonObject copy(JsonObject value){
        JsonObject result=new JsonObject();
        for(Map.Entry<String,JsonElement> field:value.entrySet())result.add(field.getKey(),field.getValue());
        return result;
    }

    static byte[] encoded(JsonElement value){
        StringBuilder text=new StringBuilder();canonical(value,text);return text.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static void canonical(JsonElement value,StringBuilder text){
        if(value.isJsonObject()){
            Map<String,JsonElement> sorted=new TreeMap<>();
            for(Map.Entry<String,JsonElement> field:value.getAsJsonObject().entrySet())sorted.put(field.getKey(),field.getValue());
            text.append('{');
            boolean first=true;
            for(Map.Entry<String,JsonElement> field:sorted.entrySet()){
                if(!first)text.append(',');
                first=false;
                text.append(new JsonPrimitive(field.getKey())).append(':');
                canonical(field.getValue(),text);
            }
            text.append('}');
        }else if(value.isJsonArray()){
            text.append('[');
            boolean first=true;
            for(JsonElement child:value.getAsJsonArray()){
                if(!first)text.append(',');
                first=false;canonical(child,text);
            }
            text.append(']');
        }else if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isNumber())
            text.append(value.getAsBigDecimal().stripTrailingZeros().toPlainString());
        else text.append(value);
    }

    private static String sha256(byte[] input){
        try{
            byte[] sum=MessageDigest.getInstance("SHA-256").digest(input);
            char[] chars="0123456789abcdef".toCharArray();
            StringBuilder result=new StringBuilder(64);
            for(byte b:sum)result.append(chars[(b&255)>>>4]).append(chars[b&15]);
            return result.toString();
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }

    List<Row> rows(String file){return new ArrayList<>(files.get(file).values());}
    Set<String> ids(String file){return files.get(file).keySet();}
    Set<String> fileNames(){return files.keySet();}
    Row row(String file,String id){
        Row row=files.get(file).get(id);
        if(row==null)throw invalid(file,"unknown ID "+id);
        return row;
    }

    private static void validate(JsonObject values,JsonObject fields,String path){
        for(Map.Entry<String,JsonElement> entry:values.entrySet())
            if(!fields.has(entry.getKey()))throw invalid(path+"."+entry.getKey(),"unknown field");
        for(Map.Entry<String,JsonElement> entry:fields.entrySet()){
            String key=entry.getKey(), at=path+"."+key;
            JsonObject field=entry.getValue().getAsJsonObject();
            JsonElement value=values.get(key);
            if(value==null)throw invalid(at,"missing required field");
            String type=field.get("type").getAsString();
            switch(type){
                case "string":
                    if(!isString(value))throw invalid(at,"expected text");
                    String s=value.getAsString();
                    if(s.trim().isEmpty()||s.length()>field.get("maxLength").getAsInt()||
                        s.chars().anyMatch(c->Character.isISOControl(c)||c==167))
                        throw invalid(at,"invalid text length or control character");
                    if(field.has("pattern")&&!s.matches(field.get("pattern").getAsString()))
                        throw invalid(at,"invalid identifier");
                    if(field.has("choices")){
                        boolean found=false;
                        for(JsonElement choice:field.getAsJsonArray("choices"))found|=choice.equals(value);
                        if(!found)throw invalid(at,"unsupported value "+s);
                    }
                    break;
                case "boolean":
                    if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isBoolean())throw invalid(at,"expected a boolean");
                    break;
                case "integer": case "decimal":
                    if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw invalid(at,"expected a number");
                    BigDecimal number=value.getAsBigDecimal();
                    if(type.equals("integer")&&number.stripTrailingZeros().scale()>0)throw invalid(at,"expected a whole number");
                    BigDecimal min=field.get("minimum").getAsBigDecimal(),max=field.get("maximum").getAsBigDecimal();
                    if(number.compareTo(min)<0||number.compareTo(max)>0)
                        throw invalid(at,"expected a value between "+min.toPlainString()+" and "+max.toPlainString());
                    break;
                default:throw invalid(at,"unknown schema type "+type);
            }
        }
    }

    static JsonElement read(Source source,String path){
        try(InputStream input=source.open(path)){
            if(input==null)throw new IOException("missing file");
            try(JsonReader reader=new JsonReader(new InputStreamReader(new Limited(input),StandardCharsets.UTF_8.newDecoder()))){
                JsonElement json=readValue(reader,0);
                if(reader.peek()!=JsonToken.END_DOCUMENT)throw new IOException("trailing content");
                return json;
            }
        }catch(IOException|IllegalStateException|NumberFormatException e){
            throw new IllegalArgumentException(path+": "+e.getMessage(),e);
        }
    }

    private static final class Limited extends FilterInputStream {
        private int read;
        Limited(InputStream input){super(input);}
        @Override public int read()throws IOException{
            int b=super.read();if(b!=-1)count(1);return b;
        }
        @Override public int read(byte[] b,int offset,int size)throws IOException{
            int n=super.read(b,offset,Math.min(size,MAX_BYTES-read+1));if(n>0)count(n);return n;
        }
        private void count(int n)throws IOException{read+=n;if(read>MAX_BYTES)throw new IOException("JSON exceeds the size limit");}
    }

    private static JsonElement readValue(JsonReader reader,int depth)throws IOException{
        if(depth>32)throw new IOException("JSON nesting exceeds 32 levels");
        switch(reader.peek()){
            case BEGIN_OBJECT:
                JsonObject object=new JsonObject();reader.beginObject();
                while(reader.hasNext()){
                    String key=reader.nextName();
                    if(object.has(key))throw new IOException("duplicate field "+reader.getPath());
                    object.add(key,readValue(reader,depth+1));
                }
                reader.endObject();return object;
            case BEGIN_ARRAY:
                JsonArray array=new JsonArray();reader.beginArray();
                while(reader.hasNext())array.add(readValue(reader,depth+1));
                reader.endArray();return array;
            case STRING:return new JsonPrimitive(reader.nextString());
            case NUMBER:
                String raw=reader.nextString();
                BigDecimal number=new BigDecimal(raw);
                if(raw.length()>128||number.scale()<-128||number.scale()>128)
                    throw new IOException("number is too large or precise at "+reader.getPath());
                return new JsonPrimitive(number);
            case BOOLEAN:return new JsonPrimitive(reader.nextBoolean());
            case NULL:reader.nextNull();return JsonNull.INSTANCE;
            default:throw new IOException("expected a value at "+reader.getPath());
        }
    }

    static boolean isString(JsonElement value){return value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString();}
    static JsonObject object(JsonElement value,String path){
        if(!value.isJsonObject())throw invalid(path,"expected an object");
        return value.getAsJsonObject();
    }
    static IllegalArgumentException invalid(String path,String message){return new IllegalArgumentException(path+": "+message);}
}
