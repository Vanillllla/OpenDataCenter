package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/** Regressions for data validation and the persisted legacy index mapping. */
public final class BalanceHardwareTest {
    private static final String CPU="odc:cpu_introll_celoron_g1820", BOARD="odc:board_asbrick_h81_s",
        RAM="odc:ram_kingstoned_value_4";
    private static final BalanceData.Source DEFAULTS=file->BalanceData.resource("default/"+file);

    public static void main(String[] args)throws Exception{
        StringBuilder ids=new StringBuilder();
        for(Part p:Part.models())if(p.index>0)
            ids.append(p.index).append(":odc:").append(p.id).append(':').append(p.kind).append('\n');
        byte[] sum=MessageDigest.getInstance("SHA-256").digest(ids.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder();
        for(byte b:sum)hex.append(String.format("%02x",b&255));
        check(Part.models().size()==93&&hex.toString().equals("9838c9efd24013966961a06c24a3e3a220cd6b7bf09f610dd3b5ac357b5adab3"),"all 92 legacy identities and indices");
        check(ServerSpec.compatible(ServerSpec.CPU,Part.byId(CPU),Part.byId(BOARD)),"legacy CPU socket");
        check(ServerSpec.compatible(ServerSpec.RAM,Part.byId(RAM),Part.byId(BOARD)),"legacy memory type");

        JsonArray processors=records(Part.Kind.CPU.file), reversed=new JsonArray();
        for(int i=processors.size()-1;i>=0;i--)reversed.add(processors.get(i));
        Map<String,String> edits=new HashMap<>();
        edits.put(Part.Kind.CPU.file,reversed.toString());
        check(load(edits).byId(CPU).index==Part.byId(CPU).index,"record order does not change legacy index");

        JsonArray sockets=records(Part.SOCKETS), memory=records(Part.MEMORY_TYPES), boards=records(Part.Kind.BOARD.file),
            modules=records(Part.Kind.RAM.file);
        addType(sockets,"test_socket","Test Socket");
        addType(memory,"test_memory","Test Memory");
        row(processors,CPU).addProperty("socket","test_socket");
        row(processors,CPU).addProperty("memoryType","test_memory");
        row(boards,BOARD).addProperty("socket","test_socket");
        row(boards,BOARD).addProperty("memoryType","test_memory");
        row(modules,RAM).addProperty("memoryType","test_memory");
        edits.put(Part.Kind.CPU.file,processors.toString());
        edits.put(Part.SOCKETS,sockets.toString());
        edits.put(Part.MEMORY_TYPES,memory.toString());
        edits.put(Part.Kind.BOARD.file,boards.toString());
        edits.put(Part.Kind.RAM.file,modules.toString());
        Part.Catalog custom=load(edits);
        check(ServerSpec.compatible(ServerSpec.CPU,custom.byId(CPU),custom.byId(BOARD)),"new socket and memory match");
        check("Test Socket".equals(custom.byId(CPU).socketName())&&"Test Memory".equals(custom.byId(CPU).memoryName()),"registry names");
        check(ServerSpec.compatible(ServerSpec.RAM,custom.byId(RAM),custom.byId(BOARD)),"new memory accepted");
        check(!ServerSpec.compatible(ServerSpec.RAM,Part.byId(RAM),custom.byId(BOARD)),"old memory rejected");
        check(!ServerSpec.compatible(ServerSpec.CPU,custom.byId(CPU),Part.byId(BOARD)),"old socket rejected");

        JsonObject cpu=row(processors,CPU);
        cpu.addProperty("socket","missing");
        rejects(Part.Kind.CPU.file,processors.toString(),"socket: unknown ID");
        cpu.addProperty("socket",Part.byId(CPU).socket);
        cpu.addProperty("memoryType",Part.byId(CPU).memoryType);
        cpu.remove("cores");
        rejects(Part.Kind.CPU.file,processors.toString(),"cores: missing");
        cpu.addProperty("cores",4.25);
        rejects(Part.Kind.CPU.file,processors.toString(),"cores: expected a whole number");
        cpu.addProperty("cores",4);
        processors.add(cpu);
        rejects(Part.Kind.CPU.file,processors.toString(),"duplicate ID");
        rejects(Part.Kind.CPU.file,"[{\"id\":\"a\",\"id\":\"b\"}]","duplicate field");
        rejects(Part.Kind.CPU.file,"[/* comment */]","path");

        JsonArray gpu=records(Part.Kind.GPU.file);
        gpu.get(0).getAsJsonObject().addProperty("chips",5);
        gpu.get(0).getAsJsonObject().addProperty("slotWidth",1);
        rejects(Part.Kind.GPU.file,gpu.toString(),"31 GPU chip");
        JsonArray alteredBoard=records(Part.Kind.BOARD.file);
        alteredBoard.get(0).getAsJsonObject().addProperty("sataSlots",13);
        rejects(Part.Kind.BOARD.file,alteredBoard.toString(),"sataSlots: expected");
        System.out.println("PASS balance hardware: identity, order, compatibility, schema and aggregate GPU limits");
    }

    private static JsonArray records(String file){return BalanceData.read(DEFAULTS,file).getAsJsonArray();}
    private static JsonObject row(JsonArray records,String id){
        for(JsonElement record:records)if(record.getAsJsonObject().get("id").getAsString().equals(id))return record.getAsJsonObject();
        throw new AssertionError(id);
    }
    private static void addType(JsonArray rows,String id,String name){
        JsonObject record=new JsonObject();record.addProperty("id",id);record.addProperty("name",name);rows.add(record);
    }
    private static Part.Catalog load(Map<String,String> edits){
        return new Part.Catalog(BalanceData.load(file->edits.containsKey(file)?
            new ByteArrayInputStream(edits.get(file).getBytes(StandardCharsets.UTF_8)):DEFAULTS.open(file)));
    }
    private static void rejects(String file,String json,String diagnosis){
        try{load(java.util.Collections.singletonMap(file,json));}
        catch(IllegalArgumentException ex){check(ex.getMessage().contains(diagnosis),ex.getMessage());return;}
        throw new AssertionError("accepted invalid "+file);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
