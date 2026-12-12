package odc;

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
        CPU_DIE(Tool.HEATER), GPU_DIE(Tool.HEATER), CONTACTS(Tool.CLEANER), PLATTER(null),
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

    static final class Position {
        final String id;
        final Element element;
        final int weight, number;
        Position(String id,Element element,int weight,int number){
            this.id=id;
            this.element=element;
            this.weight=weight;
            this.number=number;
        }
        boolean accepts(Element variant){return element.replaceable() && variant==element;}
    }

    static final String FILE="repair/positions.json", RULES="repair/rules.json";
    private final Map<Integer,List<Position>> layouts=new HashMap<>();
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
            String group=part.kind==Part.Kind.CPU_COOLER ? part.cooling.name() : part.kind.name();
            List<Position> layout=new ArrayList<>();
            for(BalanceData.Row row:data.rows(FILE)){
                if(!group.equals(row.text("group")))continue;
                Element element=Element.valueOf(row.text("element"));
                int count=element==Element.GPU_DIE?part.chips:row.integer("count");
                for(int i=1;i<=count;i++)
                    layout.add(new Position(row.text("id")+"."+i,element,row.integer("weight"),i));
            }
            if(layout.isEmpty()||layout.size()>48)throw BalanceData.invalid(FILE,"invalid layout for "+part.id);
            layout.sort(Comparator.comparing(p->p.id));
            layouts.put(part.index,Collections.unmodifiableList(layout));
        }
    }

    static RepairCatalog current(){return BalanceCatalog.current().repair;}
    List<Position> layout(Part part){return part==null?Collections.emptyList():layouts.get(part.index);}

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
