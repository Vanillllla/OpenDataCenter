package odc;

import java.math.*;
import java.util.*;

/** Fixed-point pricing and side-independent filtering. No client prices are authoritative. */
final class OdnsRules {
    static final int MAX_QUANTITY=64, VISIBLE_PRODUCTS=6;
    static final int PRICE_ASC=1, PRICE_DESC=2;
    static BigDecimal multiplier(String s){
        if(s==null||!s.matches("[0-9]{1,4}(\\.[0-9]{1,6})?"))throw new IllegalArgumentException("Invalid multiplier");
        BigDecimal m=new BigDecimal(s);
        if(m.signum()<=0||m.compareTo(new BigDecimal("1000"))>0)throw new IllegalArgumentException("Invalid multiplier");
        return m;
    }
    /** Additive steps relative to the configured base multiplier, not compounding. */
    static BigDecimal inflation(long score,int step,BigDecimal percent){
        if(score<0||step<=0||percent==null||percent.signum()<0)throw new IllegalArgumentException("Invalid inflation");
        long steps=score/(step*EconomyStore.SCORE_SCALE);
        return BigDecimal.ONE.add(percent.multiply(BigDecimal.valueOf(steps)).movePointLeft(2));
    }
    static BigDecimal inflation(long score,int step,BigDecimal percent,BigDecimal cap){
        return inflation(score,step,percent).min(BigDecimal.ONE.add(cap.movePointLeft(2)));
    }
    static long inflatedPrice(long base,BigDecimal m){
        if(base<=0||m==null||m.signum()<=0)throw new IllegalArgumentException("Invalid price");
        BigDecimal value=BigDecimal.valueOf(base).multiply(m).setScale(0,RoundingMode.HALF_UP);
        if(value.signum()<=0)throw new IllegalArgumentException("Zero price");
        return value.min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact();
    }
    static long price(long base,BigDecimal m){
        if(base<=0||m==null||m.signum()<=0)throw new IllegalArgumentException("Invalid price");
        long result=BigDecimal.valueOf(base).multiply(m).setScale(0,RoundingMode.HALF_UP).longValueExact();
        if(result<=0)throw new IllegalArgumentException("Zero price");return result;
    }
    static long total(long unit,int quantity){
        if(unit<=0||quantity<1||quantity>MAX_QUANTITY)throw new IllegalArgumentException("Invalid quantity");
        return Math.multiplyExact(unit,quantity);
    }
    // Minecraft time: 1000 simulation ticks per hour; 24000 per day.
    static final class PromotionConfig {
        final boolean daily,random;
        final int dailyHours,dailyMin,dailyMax,intervalMin,intervalMax,durationMin,durationMax,randomMin,randomMax;
        PromotionConfig(boolean daily,int dailyHours,int dailyMin,int dailyMax,boolean random,int intervalMin,int intervalMax,
                        int durationMin,int durationMax,int randomMin,int randomMax){
            if(dailyHours<1||dailyHours>87600||intervalMin<1||intervalMax>3650||intervalMin>intervalMax||
                durationMin<1||durationMax>87600||durationMin>durationMax||dailyMin<0||dailyMax>99||dailyMin>dailyMax||
                randomMin<0||randomMax>99||randomMin>randomMax)throw new IllegalArgumentException("Invalid promotion ranges (minimum must not exceed maximum)");
            this.daily=daily;this.dailyHours=dailyHours;this.dailyMin=dailyMin;this.dailyMax=dailyMax;this.random=random;
            this.intervalMin=intervalMin;this.intervalMax=intervalMax;this.durationMin=durationMin;this.durationMax=durationMax;
            this.randomMin=randomMin;this.randomMax=randomMax;
        }
        String categoryKey(){return daily+":"+dailyHours+":"+dailyMin+":"+dailyMax;}
        String randomKey(){return random+":"+intervalMin+":"+intervalMax+":"+durationMin+":"+durationMax+":"+randomMin+":"+randomMax;}
    }
    /** World-scoped state, persisted by the Minecraft adapter. */
    static final class Promotions {
        String category="",special="",categoryConfig="",randomConfig="";
        int categoryPercent,specialPercent;
        long categoryUntil,nextSpecial,specialUntil;
        private static int between(Random r,int min,int max){return min+r.nextInt(max-min+1);}
        private static Random rng(long seed,long tick,long salt){return new Random(seed^(tick*0x9E3779B97F4A7C15L)^salt);}
        private static String pick(List<String> values,String previous,Random rng){
            if(values.isEmpty())return "";
            int i=rng.nextInt(values.size());
            if(values.size()>1&&values.get(i).equals(previous))i=(i+1+rng.nextInt(values.size()-1))%values.size();
            return values.get(i);
        }
        private static long interval(PromotionConfig c,long seed,long start){
            return 24000L*between(rng(seed,start,0x7625L),c.intervalMin,c.intervalMax);
        }
        boolean advance(PromotionConfig c,long seed,long now,List<String> categories,List<String> items){
            boolean changed=false;
            if(!categoryConfig.equals(c.categoryKey())){
                categoryConfig=c.categoryKey();category="";categoryPercent=0;categoryUntil=0;changed=true;
            }
            if(!randomConfig.equals(c.randomKey())){
                randomConfig=c.randomKey();special="";specialPercent=0;specialUntil=0;
                nextSpecial=c.random?now+interval(c,seed,now):0;changed=true;
            }
            if(c.daily&&(categoryUntil<=now||!categories.contains(category))){
                long period=1000L*c.dailyHours,start=now-now%period;
                Random rng=rng(seed,start,0xD411L);
                category=pick(categories,category,rng);categoryPercent=between(rng,c.dailyMin,c.dailyMax);
                categoryUntil=start+period;changed=true;
            }
            if(c.random){
                // If custom durations overlap, the new offer replaces the previous one.
                int catchup=0;
                while(nextSpecial<=now&&catchup++<4096){
                    long start=nextSpecial;Random rng=rng(seed,start,0x5A1EL);
                    special=pick(items,special,rng);specialPercent=between(rng,c.randomMin,c.randomMax);
                    specialUntil=start+1000L*between(rng,c.durationMin,c.durationMax);
                    nextSpecial=start+interval(c,seed,start);changed=true;
                }
                if(nextSpecial<=now){nextSpecial=now+interval(c,seed,now);special="";specialPercent=0;specialUntil=0;changed=true;}
                if(!special.isEmpty()&&(specialUntil<=now||!items.contains(special))){
                    special="";specialPercent=0;specialUntil=0;changed=true;
                }
            }
            return changed;
        }
        int categoryDiscount(Product p){return category.equals(p.category)?categoryPercent:0;}
        int itemDiscount(Product p){return special.equals(p.id)?specialPercent:0;}
        long nextChange(PromotionConfig c){
            long next=Long.MAX_VALUE;
            if(c.daily)next=Math.min(next,categoryUntil);
            if(c.random){next=Math.min(next,nextSpecial);if(!special.isEmpty())next=Math.min(next,specialUntil);}
            return next;
        }
        String priceKey(){return category+":"+categoryPercent+":"+special+":"+specialPercent;}
    }
    static long discountedPrice(long base,BigDecimal multiplier,int category,int special){
        if(base<=0||multiplier.signum()<=0||category<0||category>99||special<0||special>99)throw new IllegalArgumentException("Invalid discount");
        BigDecimal value=BigDecimal.valueOf(base).multiply(multiplier)
            .multiply(BigDecimal.valueOf(100-category)).multiply(BigDecimal.valueOf(100-special)).movePointLeft(4)
            .setScale(0,RoundingMode.HALF_UP);
        return value.max(BigDecimal.ONE).min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact();
    }
    /** Configurator uses the same slot rules as the physical workbench. */
    static final int CART_LINES=32, CART_ITEMS=8192;
    /** Immutable shopping selection; the server always computes its own price. */
    static final class CartLine {
        final String id;final int quantity;final boolean assembled;private final String[] components;
        CartLine(String id,int quantity,boolean assembled,String[] components){
            if(id==null||!id.matches("odc:[a-z0-9_]{1,100}")||quantity<1||quantity>MAX_QUANTITY||
                components==null||(components.length!=0&&components.length!=ServerSpec.COUNT)||components.length==0&&assembled)
                throw new IllegalArgumentException("Invalid cart line");
            this.id=id;this.quantity=quantity;this.assembled=assembled;this.components=components.clone();
            for(String part:components)if(part==null||!part.matches("none|odc:[a-z0-9_]{1,100}"))throw new IllegalArgumentException("Invalid component");
        }
        String[] components(){return components.clone();}
        boolean configured(){return components.length!=0;}
        CartLine quantity(int n){return new CartLine(id,n,assembled,components);}
        boolean same(CartLine other){return id.equals(other.id)&&assembled==other.assembled&&Arrays.equals(components,other.components);}
        long price(Map<String,Product> catalogue,long fee){
            if(configured()){
                Configuration c=new Configuration(id,components);
                if(!c.compatible()||assembled&&!c.ready())throw new IllegalArgumentException("Invalid configuration");
                return Configuration.cost(catalogue,id,components,fee,assembled,quantity);
            }
            Product p=catalogue.get(id);if(p==null)throw new IllegalArgumentException("Unavailable product");
            return total(p.price,quantity);
        }
        int items(Map<String,Product> catalogue){
            if(configured()){
                int n=1;
                if(!assembled)for(String part:components)if(!"none".equals(part))n++;
                return Math.multiplyExact(n,quantity);
            }
            Product p=catalogue.get(id);if(p==null)throw new IllegalArgumentException("Unavailable product");
            return Math.multiplyExact(quantity,p.pack);
        }
    }
    static void validateCartStorage(List<CartLine> lines){
        if(lines.size()>CART_LINES)throw new IllegalArgumentException("Invalid cart size");
        int bytes=80;
        for(CartLine line:lines){
            // Bound encoded packets even when the catalogue has changed or a product was removed.
            bytes+=16+line.id.length();
            for(String part:line.components)bytes+=2+part.length();
        }
        if(bytes>28000)throw new IllegalArgumentException("Cart size limit");
    }
    static boolean sameCart(List<CartLine> a,List<CartLine> b){
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(a.get(i).quantity!=b.get(i).quantity||!a.get(i).same(b.get(i)))return false;
        return true;
    }
    static long cartTotal(List<CartLine> lines,Map<String,Product> catalogue,long fee){
        validateCartStorage(lines);
        if(lines.isEmpty())throw new IllegalArgumentException("Empty cart");
        long amount=0;int items=0;
        for(CartLine line:lines){
            amount=Math.addExact(amount,line.price(catalogue,fee));items=Math.addExact(items,line.items(catalogue));
        }
        if(items>CART_ITEMS)throw new IllegalArgumentException("Cart size limit");
        return amount;
    }
    static final class Configuration {
        final ChassisSpec chassis;
        final int[] parts;
        Configuration(String chassisId,String[] components){
            chassis=chassisId.startsWith("odc:")?ChassisSpec.byId(chassisId.substring(4)):null;
            if(chassis==null||components.length!=ServerSpec.COUNT)throw new IllegalArgumentException("Invalid chassis or slot count");
            parts=new int[components.length];
            for(int i=0;i<parts.length;i++)if(!"none".equals(components[i])){
                Part part=Part.byId(components[i]);
                if(part==null||part.index<=0)throw new IllegalArgumentException("Unknown component");
                parts[i]=part.index;
            }
        }
        boolean compatible(){
            if(parts[ServerSpec.BOARD]==0){
                for(int i=0;i<parts.length;i++)if(parts[i]!=0)return false;
                return true;
            }
            for(int i=0;i<parts.length;i++)if(parts[i]!=0&&!canSelect(chassis,parts,i,Part.at(parts[i])))return false;
            return true;
        }
        int state(){return ServerSpec.state(chassis,parts);}
        // Commercial assembly requires a usable LAN endpoint, including onboard NICs.
        // Do not change the simulation's hardware state or loose-component purchases.
        boolean hasNetwork(){return ServerSpec.nic(parts)>0;}
        boolean ready(){return compatible()&&state()==ServerSpec.READY&&hasNetwork();}
        static boolean canSelect(ChassisSpec chassis,int[] parts,int slot,Part candidate){
            if(chassis==null||slot<0||slot>=ServerSpec.COUNT||candidate==null||candidate.index<=0)return false;
            int[] copy=parts.clone();copy[slot]=0;
            return ServerSpec.accepts(chassis,copy,slot,candidate);
        }
        static long cost(Map<String,Product> catalogue,String chassis,String[] components,long fee,boolean assembled,int count){
            if(fee<0||count<1||count>MAX_QUANTITY||components.length!=ServerSpec.COUNT)throw new IllegalArgumentException("Invalid order");
            Product body=catalogue.get(chassis);
            if(body==null||!"chassis".equals(body.category))throw new IllegalArgumentException("Unknown chassis");
            long unit=body.price;
            for(String id:components)if(!"none".equals(id)){
                Product p=catalogue.get(id);
                if(p==null||!"parts".equals(p.group))throw new IllegalArgumentException("Unknown part");
                unit=Math.addExact(unit,p.price);
            }
            if(assembled)unit=Math.addExact(unit,fee);
            return total(unit,count);
        }
        static Map<String,Integer> looseItems(String chassis,String[] parts,int count){
            Map<String,Integer> items=new LinkedHashMap<>();items.put(chassis,count);
            for(String id:parts)if(!"none".equals(id))items.merge(id,count,Math::addExact);
            return items;
        }
    }
    static final class Product {
        final String id,group,category,name;final long price,regularPrice;final int metadata,pack,categoryDiscount,itemDiscount;final Map<String,String> specs;final String performance;
        Product(String id,String group,String category,String name,long price,int metadata,int pack,Map<String,String> specs,String performance){
            this(id,group,category,name,price,price,0,0,metadata,pack,specs,performance);
        }
        Product(String id,String group,String category,String name,long price,long regularPrice,int categoryDiscount,int itemDiscount,int metadata,int pack,Map<String,String> specs,String performance){
            if(id==null||!id.matches("odc:[a-z0-9_]+")||price<=0||regularPrice<price||categoryDiscount<0||categoryDiscount>99||itemDiscount<0||itemDiscount>99||pack<1||pack>64||metadata<0)throw new IllegalArgumentException("Invalid product");
            this.regularPrice=regularPrice;this.categoryDiscount=categoryDiscount;this.itemDiscount=itemDiscount;
            this.id=id;this.group=group;this.category=category;this.name=name;this.price=price;this.metadata=metadata;this.pack=pack;
            this.specs=Collections.unmodifiableMap(new LinkedHashMap<>(specs));this.performance=performance;
        }
        boolean prebuilt(){return "prebuilt".equals(category);}
        String itemId(){return prebuilt()?specs.get("chassisItem"):id;}
        boolean discounted(){return categoryDiscount>0||itemDiscount>0;}
        String value(String key){return "price".equals(key)?EconomyStore.format(price):specs.get(key);}
    }
    static BigDecimal number(String s){try{return s==null?null:new BigDecimal(s);}catch(NumberFormatException e){return null;}}
    /** Ordered, category-specific buying criteria; detailed specs stay on the product page. */
    static List<String> filterKeys(String category){
        List<String> keys=new ArrayList<>(Arrays.asList("price","tier"));
        switch(category){
        case "BOARD":Collections.addAll(keys,"socket","ddr","sockets","ramSlots","pciSlots","m2Slots","sataSlots");break;
        case "CPU":Collections.addAll(keys,"socket","ddr","cores","mhz");break;
        case "RAM":Collections.addAll(keys,"ddr","gb","mhz");break;
        case "GPU":Collections.addAll(keys,"gb","chips","mhz");break;
        case "HDD":case "SSD":case "NVME":case "PCIE":Collections.addAll(keys,"gb","speed");break;
        case "PSU":Collections.addAll(keys,"watts","efficiency");break;
        case "NIC":case "terminal":case "radio":case "patch":keys.add("mbps");break;
        case "switch":Collections.addAll(keys,"ports","mbps","portMbps");break;
        case "FAN":keys.add("conductance");break;
        case "CPU_COOLER":case "GPU_COOLER":Collections.addAll(keys,"cooling","coolingWatts");break;
        case "chiller":keys.add("coolingWatts");break;
        case "transformer":keys.add("watts");break;
        case "chassis":Collections.addAll(keys,"units","sockets","pciSlots","psuSlots","liquid");break;
        case "prebuilt":Collections.addAll(keys,"units","cores","ramGB","storageGB","gpuCount","mbps","watts");break;
        default:break;
        }
        if(category.isEmpty())return Collections.singletonList("price");
        return keys;
    }
    static int productOffset(int offset,int size){return Math.max(0,Math.min(offset,Math.max(0,size-VISIBLE_PRODUCTS)));}
    /** Handles snap to real catalogue values, not arbitrary rounded prices or capacities. */
    static final class NumericFacet {
        final String key;
        final List<BigDecimal> values;
        NumericFacet(String key,Collection<String> raw){
            this.key=key;SortedSet<BigDecimal> sorted=new TreeSet<>();
            for(String s:raw){BigDecimal n=number(s);if(n==null)throw new IllegalArgumentException("Non-numeric facet");sorted.add(n);}
            if(sorted.isEmpty())throw new IllegalArgumentException("Empty facet");
            values=Collections.unmodifiableList(new ArrayList<>(sorted));
        }
        int last(){return values.size()-1;}
        int clamp(int n){return Math.max(0,Math.min(last(),n));}
        int indexAt(int x,int left,int width){
            if(width<=0||last()==0)return 0;
            return clamp((int)Math.round((Math.max(0,Math.min(width,x-left))/(double)width)*last()));
        }
        int position(int index,int left,int width){return left+(last()==0?0:(int)Math.round(clamp(index)*(double)width/last()));}
        String text(int index){return values.get(clamp(index)).stripTrailingZeros().toPlainString();}
        int[] bounds(Filter filter){
            String[] r=filter.ranges.get(key);if(r==null)return new int[]{0,last()};
            BigDecimal min=number(r[0]),max=number(r[1]);int lo=0,hi=last();
            while(lo<last()&&min!=null&&values.get(lo).compareTo(min)<0)lo++;
            while(hi>0&&max!=null&&values.get(hi).compareTo(max)>0)hi--;
            return new int[]{lo,Math.max(lo,hi)};
        }
        void set(Filter filter,int low,int high){
            low=clamp(low);high=Math.max(low,clamp(high));
            if(low==0&&high==last())filter.ranges.remove(key);
            else filter.ranges.put(key,new String[]{low==0?"":text(low),high==last()?"":text(high)});
        }
        void move(Filter filter,int handle,int index){
            int[] b=bounds(filter);index=clamp(index);
            if(handle==0)b[0]=Math.min(index,b[1]);else b[1]=Math.max(index,b[0]);
            set(filter,b[0],b[1]);
        }
        int handle(int x,int left,int width,int low,int high){
            int a=position(low,left,width),b=position(high,left,width);
            if(a==b)return x<a||x==a&&high==last()?0:1;
            return Math.abs(x-a)<=Math.abs(x-b)?0:1;
        }
    }
    static final class Filter {
        final Map<String,Set<String>> choices=new LinkedHashMap<>();
        final Map<String,String[]> ranges=new LinkedHashMap<>();
        void toggle(String key,String value){Set<String> set=choices.computeIfAbsent(key,k->new LinkedHashSet<>());if(!set.add(value))set.remove(value);if(set.isEmpty())choices.remove(key);}
        void clear(){choices.clear();ranges.clear();}
        boolean matches(Product p){
            for(Map.Entry<String,Set<String>> e:choices.entrySet())if(!e.getValue().contains(p.value(e.getKey())))return false;
            for(Map.Entry<String,String[]> e:ranges.entrySet()){
                BigDecimal n=number(p.value(e.getKey())),min=number(e.getValue()[0]),max=number(e.getValue()[1]);
                if(min==null&&max==null)continue;
                if(n==null||min!=null&&n.compareTo(min)<0||max!=null&&n.compareTo(max)>0)return false;
            }return true;
        }
    }
    static final String PREBUILT_GROUP="prebuilt";
    // Navigation is deliberately independent of the product's technical group:
    // e.g. FAN is still a hardware part for the configurator and checkout.
    private static final Map<String,List<String>> CATALOG_LAYOUT=catalogLayout();
    private static Map<String,List<String>> catalogLayout(){
        Map<String,List<String>> layout=new LinkedHashMap<>();
        layout.put("parts",Arrays.asList("BOARD","CPU","CPU_COOLER","GPU","GPU_COOLER","HDD","SSD","NVME","PCIE","NIC","RAM","PSU"));
        layout.put("network",Arrays.asList("network_cable","patch","radio","switch","terminal"));
        layout.put("power",Arrays.asList("power_cable","transformer"));
        layout.put("server",Arrays.asList("chassis","control","rack","FAN","chiller","pipe"));
        layout.put(PREBUILT_GROUP,Collections.singletonList(PREBUILT_GROUP));
        layout.put("other",Arrays.asList("assembly","repair","spares","misc","decor"));
        return Collections.unmodifiableMap(layout);
    }
    static Set<String> catalogGroups(Collection<Product> products){
        // Keep all six tabs in a fixed order even when offers are disabled.
        return new LinkedHashSet<>(CATALOG_LAYOUT.keySet());
    }
    static String catalogGroup(String category){
        for(Map.Entry<String,List<String>> entry:CATALOG_LAYOUT.entrySet())
            if(entry.getValue().contains(category))return entry.getKey();
        // Future products must remain reachable even before a specific navigation rule is added.
        return "other";
    }
    static Set<String> catalogCategories(Collection<Product> products,String group){
        Set<String> available=new TreeSet<>();
        for(Product p:products)if(group.isEmpty()||group.equals(catalogGroup(p.category)))available.add(p.category);
        if(PREBUILT_GROUP.equals(group))available.add(PREBUILT_GROUP);
        Set<String> result=new LinkedHashSet<>();
        for(Map.Entry<String,List<String>> entry:CATALOG_LAYOUT.entrySet()){
            if(!group.isEmpty()&&!group.equals(entry.getKey()))continue;
            for(String category:entry.getValue())if(available.remove(category))result.add(category);
        }
        result.addAll(available);return result;
    }
    static List<Product> query(Collection<Product> products,String category,String search,Map<String,String> names,Filter filter,int sort){
        String q=search.trim().toLowerCase(Locale.ROOT);List<Product> out=new ArrayList<>();
        for(Product p:products)if((category.isEmpty()||category.equals(p.category))&&
            (p.name+" "+p.id+" "+names.getOrDefault(p.id,"")).toLowerCase(Locale.ROOT).contains(q)&&filter.matches(p))out.add(p);
        Comparator<Product> cmp;
        if(sort==PRICE_DESC)cmp=Comparator.<Product>comparingLong(p->p.price).reversed();
        else cmp=Comparator.comparingLong(p->p.price);
        out.sort(cmp.thenComparing(p->p.id));return out;
    }
}
