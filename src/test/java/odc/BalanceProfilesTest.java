package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

public final class BalanceProfilesTest {
    private static final String CPU="odc:cpu_introll_celoron_g1820";

    static JsonObject profile(BalanceData base,String id,JsonObject overrides){
        JsonObject manifest=base.manifest(), result=new JsonObject();
        manifest.addProperty("profileId",id);
        result.add("manifest",manifest);result.add("overrides",overrides);
        return result;
    }
    static JsonObject overrides(String file,String id,String key,int value){
        JsonObject dataset=new JsonObject(),row=new JsonObject();
        JsonArray rows=new JsonArray();row.addProperty("id",id);row.addProperty(key,value);
        rows.add(row);dataset.add(file,rows);
        return dataset;
    }

    public static void main(String[] args)throws Exception{
        BalanceCatalog original=BalanceCatalog.defaults();
        BalanceData base=original.data;
        check(base.checksum.equals(BalanceCatalog.LEGACY_CHECKSUM),"stock checksum and pre-profile save mapping");
        Path root=Files.createTempDirectory("odc-balance-profile-test");
        try{
            check(BalanceProfiles.load(root)==original&&Files.isRegularFile(root.resolve("default.json")),"default exported outside jar");
            check(!BalanceProfiles.validId("../outside")&&!BalanceProfiles.validId("con"),"profile IDs stay within the configuration directory");
            JsonObject legacy=overrides(Part.Kind.CPU.file,CPU,"cores",3);
            JsonObject custom=profile(base,"custom",overrides(Part.Kind.CPU.file,CPU,"cores",4));
            LegacyPrices.atomicWrite(root.resolve("legacy.json"),BalanceData.encoded(legacy));
            JsonObject selector=new JsonObject();selector.addProperty("schemaVersion",1);selector.addProperty("activeProfile","custom");
            LegacyPrices.atomicWrite(root.resolve("settings.json"),BalanceData.encoded(selector));
            Path profileFile=root.resolve("profiles/custom/profile.json");
            LegacyPrices.atomicWrite(profileFile,BalanceData.encoded(custom));
            BalanceCatalog first=BalanceProfiles.load(root);
            check(first.parts.byId(CPU).cores==4&&first.parts.byId(CPU).mhz==2400,"profile overrides migrator, inherits other fields");

            byte[] wire=BalanceWire.encode(first);
            check(BalanceWire.decode(wire,first.data.checksum).parts.byId(CPU).cores==4,"network round trip");
            reject(()->BalanceWire.decode(wire,base.checksum),"mismatched hash");
            reject(()->BalanceWire.decode(Arrays.copyOf(wire,wire.length-4),first.data.checksum),"truncated gzip");
            int count=BalanceWire.count(wire);
            BalanceWire.Assembly assembly=new BalanceWire.Assembly(first.data.checksum,count);
            byte[] reconstructed=null;
            for(int i=count-1;i>=0;i--)reconstructed=assembly.receive(first.data.checksum,count,i,BalanceWire.chunk(wire,i));
            check(Arrays.equals(wire,reconstructed),"bounded out-of-order assembly");
            reject(()->assembly.receive(first.data.checksum,count,0,BalanceWire.chunk(wire,0)),"duplicate segment");
            reject(()->new BalanceWire.Assembly(first.data.checksum,BalanceWire.MAX_CHUNKS+1),"oversized framing");
            BalanceWire.Assembly two=new BalanceWire.Assembly(first.data.checksum,2);
            check(two.receive(first.data.checksum,2,1,new byte[]{9})==null&&
                two.receive(first.data.checksum,2,0,new byte[BalanceWire.CHUNK]).length==BalanceWire.CHUNK+1,"two-part out-of-order assembly");

            BalanceCatalog.activateRemote(first);
            check(Part.byId(CPU).cores==4,"first remote catalog");
            BalanceCatalog.activateRemote(null);
            check(Part.byId(CPU).cores==2,"disconnect restores defaults");
            BalanceCatalog second=new BalanceCatalog(BalanceData.merge(base,legacy,
                profile(base,"second",overrides(Part.Kind.CPU.file,CPU,"cores",7))));
            BalanceCatalog.activateRemote(second);
            check(Part.byId(CPU).cores==7,"next server has independent data");
            BalanceCatalog.activateServer(first);
            check(Part.byId(CPU).cores==4,"integrated server authority");
            BalanceCatalog.activateRemote(null);

            byte[] exported=Files.readAllBytes(root.resolve("default.json"));
            custom.getAsJsonObject("overrides").getAsJsonArray(Part.Kind.CPU.file).get(0).getAsJsonObject().addProperty("cores",-1);
            LegacyPrices.atomicWrite(profileFile,BalanceData.encoded(custom));
            reject(()->BalanceProfiles.load(root),"invalid profile");
            check(Part.byId(CPU).cores==4&&Arrays.equals(exported,Files.readAllBytes(root.resolve("default.json"))),"failed load leaves active data and saved default");
            reject(()->BalanceData.merge(base,null,profile(base,"bad",overrides("infrastructure/chassis.json","odc:chassis_1u","units",2))),"locked geometry");
        }finally{
            BalanceCatalog.activateServer(null);BalanceCatalog.activateRemote(null);
            try(Stream<Path> walk=Files.walk(root)){
                for(Path p:walk.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(p);
            }
        }
        System.out.println("PASS balance profiles: inheritance, validation, checksum, wire limits and session isolation");
    }

    private interface Checked {void run()throws Exception;}
    private static void reject(Checked invalid,String why)throws Exception{
        try{invalid.run();}
        catch(IOException|IllegalArgumentException e){return;}
        throw new AssertionError(why);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
