package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public final class BalanceInfrastructureTest {
    private static final BalanceData.Source DEFAULTS=file->BalanceData.resource("default/"+file);
    public static void main(String[] args){
        Infrastructure base=Infrastructure.current();
        check(ChassisSpec.COMPUTE_1.liquid()&&!ChassisSpec.COMPACT_1.liquid(),"chassis cooling");
        check(base.transformerWatts(3)==100000&&base.power.heMilliJoules==50&&base.power.feMilliJoules==50,"transformer defaults");
        check(base.chillerThermal(2)==25000&&base.chillerElectrical(2)==6000,"independent thermal and electrical power");
        check(LiquidCore.available(2,3000,true)==12500&&LiquidCore.available(2,6000,false)==0,"cooling requires paid power");
        check(base.testRackWatts==50000&&base.creativeBatteryWatts==50000,"creative supplies");
        String file="infrastructure/switches.json";
        JsonArray rows=BalanceData.read(DEFAULTS,file).getAsJsonArray();
        JsonObject first=rows.get(0).getAsJsonObject();
        first.addProperty("bandwidthMbps",321);
        Infrastructure updated=load(file,rows);
        check(updated.switchModel(1).total==321&&base.switchModel(1).total==200,"isolated edit of switch capacity");
        first.addProperty("ports",8);
        rejects(file,rows,"geometry");
        first.addProperty("ports",4);
        first.addProperty("bandwidthMbps",50000);
        first.addProperty("portBandwidthMbps",100);
        updated=load(file,rows);
        check(updated.switchModel(1).total==50000,"legacy port speed cannot limit shared budget");
        JsonObject legacy=new JsonObject();JsonArray overrides=new JsonArray();JsonObject patch=new JsonObject();
        patch.addProperty("id","odc:switch_basic");patch.addProperty("portBandwidthMbps",1);patch.addProperty("bandwidthMbps",60000);
        overrides.add(patch);legacy.add(file,overrides);
        BalanceData merged=BalanceData.merge(BalanceData.defaults(),legacy,null);
        check(new Infrastructure(merged).switchModel(1).total==60000,"legacy override ignored, total applied");
        check(!merged.row(file,"odc:switch_basic").has("portBandwidthMbps"),"legacy field removed from effective catalog");
        file="infrastructure/chassis.json";
        rows=BalanceData.read(DEFAULTS,file).getAsJsonArray();
        rows.get(0).getAsJsonObject().addProperty("units",2);
        rejects(file,rows,"height belongs to the item geometry");
        rows.get(0).getAsJsonObject().addProperty("units",1);
        rows.get(0).getAsJsonObject().addProperty("psuSlots",2);
        rejects(file,rows,"physical PSU positions");
        file="infrastructure/patch_cables.json";
        rows=BalanceData.read(DEFAULTS,file).getAsJsonArray();
        rows.get(1).getAsJsonObject().addProperty("bandwidthMbps",100);
        rejects(file,rows,"preceding cable tier");
        System.out.println("PASS balance infrastructure: power, cooling, identity, port geometry and cable limits");
    }
    private static Infrastructure load(String file,JsonArray rows){
        byte[] replacement=rows.toString().getBytes(StandardCharsets.UTF_8);
        return new Infrastructure(BalanceData.load(name->name.equals(file)?new ByteArrayInputStream(replacement):DEFAULTS.open(name)));
    }
    private static void rejects(String file,JsonArray rows,String reason){
        try{load(file,rows);}
        catch(IllegalArgumentException ex){check(ex.getMessage().contains(reason),ex.getMessage());return;}
        throw new AssertionError(reason);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
