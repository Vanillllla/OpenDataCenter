package odc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** Physical addresses are persistent. UI indices are local to the current catalog. */
final class RepairCatalog {
    enum Tool {
        METER, IRON, AIR, HEATER, MECHANIC, CLEANER;
        String id(){return "repair_"+name().toLowerCase(Locale.ROOT);}
    }

    enum Element {
        CPU_DIE(Tool.HEATER), GPU_DIE(Tool.HEATER), CONTACTS(Tool.CLEANER), PLATTER(null), BASE(Tool.MECHANIC),
        CAPACITOR(Tool.IRON), MOSFET(Tool.IRON), FUSE(Tool.IRON), SOCKET(Tool.IRON),
        VRAM(Tool.AIR), REGULATOR(Tool.AIR), CHIPSET(Tool.AIR), DRAM(Tool.AIR),
        DISK_IC(Tool.AIR), NAND(Tool.AIR), NIC_IC(Tool.AIR),
        FAN(Tool.MECHANIC), BEARING(Tool.MECHANIC), MOTOR(Tool.MECHANIC),
        MOUNT(Tool.MECHANIC), PIPE(Tool.MECHANIC), SEAL(Tool.MECHANIC);

        final Tool tool;
        Element(Tool tool){this.tool=tool;}
        String id(){return name().toLowerCase(Locale.ROOT);}
        boolean replaceable(){return tool!=null && tool!=Tool.HEATER && tool!=Tool.CLEANER;}
        String spare(){return "repair_"+id();}
    }

    private static final JsonObject TEMPLATES=BalanceData.read(BalanceData::resource,"repair-templates.json").getAsJsonObject();
    static final Map<String,Spare> SPARES;
    static {
        Map<String,Spare> registry=new LinkedHashMap<>();
        TEMPLATES.getAsJsonObject("spares").entrySet().forEach(entry->
            registry.put(entry.getKey(),new Spare(entry.getKey(),entry.getValue().getAsJsonObject())));
        SPARES=Collections.unmodifiableMap(registry);
    }

    static final class Spare {
        final String id,family;
        final Element element;
        final int mib,grade;
        final boolean sale;
        Spare(String key,JsonObject spec){
            id=key;
            family=spec.get("family").getAsString();
            element=Element.valueOf(spec.get("type").getAsString());
            mib=spec.get("mib").getAsInt();
            grade=spec.get("grade").getAsInt();
            sale=spec.get("sale").getAsBoolean();
        }
        String upgradeKey(){
            return "gui.odc.repair.pro_"+(element==Element.FAN&&"GPU".equals(family)?"gpu_fan":element.id());
        }
    }

    static final class Position {
        final String id,model;
        final Element element;
        final Spare factory;
        final List<Spare> choices;
        final int weight,number;
        // The sorted physical IDs, independent of weights and difficulty, define the report mask.
        long bit;
        Position(Part part,String id,Element element,int weight,int number,String item){
            this.id=id;
            model=part.id;
            this.element=element;
            this.weight=weight;
            this.number=number;
            factory=SPARES.get(item);
            if(factory==null||factory.element!=element)throw BalanceData.invalid(FILE,"unknown factory component "+item);
            List<Spare> options=new ArrayList<>();
            for(Spare spare:SPARES.values())if(spare.element==element && factory.family.equals(spare.family)
                    && spare.mib>=factory.mib && spare.mib<=2L*factory.mib)options.add(spare);
            options.sort(Comparator.comparingInt((Spare s)->s.mib).thenComparingInt(s->s.grade));
            choices=Collections.unmodifiableList(options);
        }
        boolean accepts(Spare variant){return choices.contains(variant);}
        Tool removalTool(){
            if(element==Element.CONTACTS)return Tool.IRON;
            if(element.tool==Tool.HEATER)return Tool.AIR;
            return element==Element.PLATTER?Tool.MECHANIC:element.tool;
        }
    }

    static final String FILE="repair/positions.json", RULES="repair/rules.json";
    static final class Layout {
        final List<Position> positions;
        final Map<String,Position> addresses;
        final long factoryMiB;
        Layout(List<Position> all){
            all.sort(Comparator.comparing(p->p.id));
            positions=Collections.unmodifiableList(all);
            Map<String,Position> index=new HashMap<>();
            long capacity=0;
            for(Position p:all){
                p.bit=1L<<index.size();
                index.put(p.id,p);
                capacity+=p.factory.mib;
            }
            addresses=Collections.unmodifiableMap(index);
            factoryMiB=capacity;
        }
    }
    private final Map<Integer,Layout> layouts=new HashMap<>();
    private final int second,third,cpu,gpu,dead,minLoss,maxLoss;

    RepairCatalog(BalanceData data,Part.Catalog parts){
        BalanceData.Row rules=Infrastructure.only(data,RULES,"repair");
        second=rules.integer("secondPercent");
        third=rules.integer("thirdPercent");
        cpu=rules.integer("cpuSuccessPercent");
        gpu=rules.integer("gpuSuccessPercent");
        dead=rules.integer("destroyedDiePercent");
        minLoss=rules.integer("minLossPercent");
        maxLoss=rules.integer("maxLossPercent");
        if(third>second || minLoss>maxLoss)throw BalanceData.invalid(RULES,"invalid repair probability range");
        for(Part part:parts.models()){
            if(part.index==0)continue;
            JsonObject template=TEMPLATES.getAsJsonObject("layouts").getAsJsonObject(part.id);
            // Balance profiles can change cooling performance without moving physical addresses.
            String group=part.kind==Part.Kind.CPU_COOLER
                ? SPARES.get(template.getAsJsonArray("MOUNT").get(0).getAsString()).family : part.kind.name();
            List<Position> layout=new ArrayList<>();
            for(BalanceData.Row row:data.rows(FILE)){
                if(!group.equals(row.text("group")))continue;
                Element element=Element.valueOf(row.text("element"));
                JsonArray items=template.getAsJsonArray(element.name());
                for(int i=1;i<=items.size();i++)
                    layout.add(new Position(part,row.text("id")+"."+i,element,row.integer("weight"),i,
                        items.get(i-1).getAsString()));
            }
            if(template.has("BASE"))layout.add(new Position(part,"odc:substrate.1",Element.BASE,1,1,
                template.getAsJsonArray("BASE").get(0).getAsString()));
            if(layout.isEmpty()||layout.size()>48)throw BalanceData.invalid(FILE,"invalid layout for "+part.id);
            layouts.put(part.index,new Layout(layout));
        }
    }

    static RepairCatalog current(){return BalanceCatalog.current().repair;}
    Layout template(Part part){return layouts.get(part.baseIndex());}
    List<Position> layout(Part part){return part==null?Collections.emptyList():template(part).positions;}

    List<Position> draw(Part part,Random random){
        List<Position> available=new ArrayList<>(layout(part)), result=new ArrayList<>();
        do {
            int sum=0;
            for(Position p:available)sum+=p.weight;
            int roll=random.nextInt(sum);
            for(int i=0;i<available.size();i++){
                if((roll-=available.get(i).weight)<0){
                    result.add(available.remove(i));
                    break;
                }
            }
        }while(!available.isEmpty() && result.size()<3 && random.nextInt(100)<(result.size()==1?second:third));
        return result;
    }

    boolean destroyed(Element element,Random random){
        return element==Element.PLATTER || element.tool==Tool.HEATER && random.nextInt(100)<dead;
    }
    boolean recovered(Element element,Random random){
        return random.nextInt(100)<(element==Element.CPU_DIE?cpu:gpu);
    }
    double retain(Random random){return 1-(minLoss+random.nextDouble()*(maxLoss-minLoss))/100.0;}
}
