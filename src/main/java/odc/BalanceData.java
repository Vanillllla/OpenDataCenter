package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable, schema-checked input for the typed runtime catalogs. */
final class BalanceData {
    static final String ROOT="/odc/balance/";
    static final int SCHEMA_VERSION=1;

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
        static final JsonObject SCHEMA=read(BalanceData::resource,"schema.json").getAsJsonObject();
    }
    private static class Defaults {
        static final BalanceData DATA=load(file->resource("default/"+file));
    }
    static BalanceData defaults(){return Defaults.DATA;}
    static InputStream resource(String path){return BalanceData.class.getResourceAsStream(ROOT+path);}

    private final Map<String,Map<String,Row>> files;
    final String profileId, catalogVersion, modVersion, description;

    private BalanceData(Map<String,Map<String,Row>> files,JsonObject manifest){
        this.files=Collections.unmodifiableMap(files);
        profileId=manifest.get("profileId").getAsString();
        catalogVersion=manifest.get("catalogVersion").getAsString();
        modVersion=manifest.get("modVersion").getAsString();
        description=manifest.get("description").getAsString();
    }

    static BalanceData load(Source source){
        JsonObject manifest=object(read(source,"manifest.json"),"manifest.json");
        validate(manifest,Schema.SCHEMA.getAsJsonObject("manifest"),"manifest.json");
        Map<String,Map<String,Row>> files=new LinkedHashMap<>();
        for(Map.Entry<String,JsonElement> file:Schema.SCHEMA.getAsJsonObject("files").entrySet()){
            String name=file.getKey();
            JsonElement document=read(source,name);
            if(!document.isJsonArray())throw invalid(name,"expected an array");
            Map<String,Row> rows=new LinkedHashMap<>();
            int index=0;
            for(JsonElement record:document.getAsJsonArray()){
                String path=name+"["+index+"]";
                index++;
                JsonObject values=object(record,path);
                JsonElement id=values.get("id");
                if(id!=null&&isString(id))path=name+"#"+id.getAsString();
                validate(values,file.getValue().getAsJsonObject(),path);
                if(rows.put(values.get("id").getAsString(),new Row(values,path))!=null)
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
            try(JsonReader reader=new JsonReader(new InputStreamReader(input,StandardCharsets.UTF_8.newDecoder()))){
                JsonElement json=readValue(reader,0);
                if(reader.peek()!=JsonToken.END_DOCUMENT)throw new IOException("trailing content");
                return json;
            }
        }catch(IOException|IllegalStateException|NumberFormatException e){
            throw new IllegalArgumentException(path+": "+e.getMessage(),e);
        }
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
