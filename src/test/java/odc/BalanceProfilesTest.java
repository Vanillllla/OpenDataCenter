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
        // Adding promotion fields changes the current checksum but must not rewrite the historical save mapping.
        JsonObject legacyDocs=base.snapshot().getAsJsonObject("catalog");
        legacyDocs.remove("economy/prebuilt_servers.json");
        for(String file:Arrays.asList("economy/prices.json","infrastructure/other_equipment.json")){
            com.google.gson.JsonArray rows=legacyDocs.getAsJsonArray(file);
            for(int i=rows.size()-1;i>=0;i--)if(rows.get(i).getAsJsonObject().get("id").getAsString().equals("odc:pool_configurator"))rows.remove(i);
        }
        legacyDocs.getAsJsonArray("economy/odns.json").get(0).getAsJsonObject().remove("assemblyFeeMilliNCoin");
        JsonObject legacyOdns=legacyDocs.getAsJsonArray("economy/odns.json").get(0).getAsJsonObject();
        for(String key:Arrays.asList("categoryDiscountEnabled","categoryIntervalHours","categoryDiscountMinPercent","categoryDiscountMaxPercent",
            "randomDiscountEnabled","randomIntervalMinDays","randomIntervalMaxDays","randomDurationMinHours","randomDurationMaxHours",
            "randomDiscountMinPercent","randomDiscountMaxPercent"))legacyOdns.remove(key);
        byte[] legacyHash=java.security.MessageDigest.getInstance("SHA-256").digest(BalanceData.encoded(legacyDocs));
        StringBuilder legacyHex=new StringBuilder();for(byte b:legacyHash)legacyHex.append(String.format("%02x",b&255));
        check(legacyHex.toString().equals(BalanceCatalog.LEGACY_CHECKSUM)&&!base.checksum.equals(BalanceCatalog.LEGACY_CHECKSUM),"stock promotion fields and pre-profile save mapping");
        Path root=Files.createTempDirectory("odc-balance-profile-test");
        try{
            difficulty(root,base);
            check(!BalanceProfiles.validId("../outside")&&!BalanceProfiles.validId("con"),"profile IDs stay within the configuration directory");
            JsonObject legacy=overrides(Part.Kind.CPU.file,CPU,"cores",3);
            JsonObject custom=profile(base,"custom",overrides(Part.Kind.CPU.file,CPU,"cores",4));
            LegacyPrices.atomicWrite(root.resolve("legacy.json"),BalanceData.encoded(legacy));
            settings(root,"custom");
            Path profileFile=root.resolve("profiles/custom/profile.json");
            LegacyPrices.atomicWrite(profileFile,BalanceData.encoded(custom));
            BalanceCatalog first=BalanceProfiles.load(root);
            check(first.parts.byId(CPU).cores==4&&first.parts.byId(CPU).mhz==2400,"profile overrides migrator, inherits other fields");
            worldSelection(root);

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

    private static void difficulty(Path root,BalanceData stock)throws Exception{
        settings(root,"hard");
        LegacyPrices.atomicWrite(root.resolve("profiles/hard/profile.json"),BalanceData.encoded(
            profile(stock,"hard",overrides(Part.Kind.CPU.file,CPU,"cores",5))));
        BalanceData hard=BalanceProfiles.load(root).data;
        check(hard.profileId.equals("hard")&&hard.checksum.equals(stock.checksum),"reserved profile folder cannot shadow Hard");
        check(BalanceProfiles.choices(root).equals(Arrays.asList("easy","normal","hard")),"built-in choices are unique");
        check(Files.isRegularFile(root.resolve("default.json"))&&Files.isRegularFile(root.resolve("presets/hard.json")),"export for server editor");
        settings(root,"default");
        BalanceData normal=BalanceProfiles.load(root).data;
        check(normal.profileId.equals("normal")&&normal.checksum.equals(stock.checksum),"Default is a legacy alias for Normal");
        BalanceCatalog easy=BalanceProfiles.resolve(root,"easy");
        check(easy.data.checksum.equals(hard.checksum),"profile identity does not affect the checksum");
        check(BalanceWire.decode(BalanceWire.encode(easy),easy.data.checksum).data.profileId.equals("easy"),"wire keeps built-in identity");

        Path legacyRoot=root.resolve("previous-install");
        JsonObject snapshot=stock.snapshot();
        snapshot.getAsJsonObject("manifest").addProperty("modVersion","0.7.6.6-alpha");
        LegacyPrices.atomicWrite(legacyRoot.resolve("default.json"),BalanceData.encoded(snapshot));
        LegacyPrices.atomicWrite(legacyRoot.resolve("profiles/hard/profile.json"),BalanceData.encoded(
            profile(stock,"hard",overrides(Part.Kind.CPU.file,CPU,"cores",5))));
        settings(legacyRoot,"hard");
        BalanceCatalog migrated=BalanceProfiles.load(legacyRoot);
        check(migrated.data.profileId.equals("hard-legacy")&&migrated.parts.byId(CPU).cores==5,"preserve explicitly selected legacy profile");
        settings(legacyRoot,"hard");
        check(BalanceProfiles.load(legacyRoot).data.checksum.equals(stock.checksum),"migration no longer intercepts Hard");
    }

    private static void worldSelection(Path root)throws Exception{
        Path old=root.resolve("saves/existing").resolve(BalanceProfiles.WORLD_FILE);
        Path fresh=root.resolve("saves/new").resolve(BalanceProfiles.WORLD_FILE);
        check(BalanceProfiles.singleplayerDefault(root).equals("normal"),"new worlds default to Normal");
        BalanceProfiles.selectSingleplayerDefault(root,"easy");
        check(BalanceProfiles.loadWorld(root,old,()->true).data.profileId.equals("custom"),"existing world inherits previous selection");
        check(BalanceProfiles.loadWorld(root,fresh,()->false).data.profileId.equals("easy"),"new world inherits new default");
        BalanceProfiles.selectWorld(root,old,"hard");
        BalanceProfiles.selectSingleplayerDefault(root,"normal");
        BalanceCatalog changed=BalanceProfiles.loadWorld(root,old,()->{throw new AssertionError("saved selection wins");});
        check(changed.data.profileId.equals("hard")&&changed.parts.byId(CPU).cores==3,"world keeps its own profile and legacy overrides");
        check(BalanceProfiles.loadWorld(root,fresh,()->true).data.profileId.equals("easy"),"another world keeps its choice");
        check(BalanceProfiles.selected(root).equals("custom"),"world and new-world selections leave server selection independent");
    }

    private static void settings(Path root,String id)throws IOException{
        JsonObject selector=new JsonObject();selector.addProperty("schemaVersion",1);selector.addProperty("activeProfile",id);
        LegacyPrices.atomicWrite(root.resolve("settings.json"),BalanceData.encoded(selector));
    }

    private interface Checked {void run()throws Exception;}
    private static void reject(Checked invalid,String why)throws Exception{
        try{invalid.run();}
        catch(IOException|IllegalArgumentException e){return;}
        throw new AssertionError(why);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
