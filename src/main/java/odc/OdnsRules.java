package odc;

import java.math.*;
import java.util.*;

/** Fixed-point pricing and side-independent filtering. No client prices are authoritative. */
final class OdnsRules {
    static final int MAX_QUANTITY=64;
    static BigDecimal multiplier(String s){
        if(s==null||!s.matches("[0-9]{1,4}(\\.[0-9]{1,6})?"))throw new IllegalArgumentException("Invalid multiplier");
        BigDecimal m=new BigDecimal(s);
        if(m.signum()<=0||m.compareTo(new BigDecimal("1000"))>0)throw new IllegalArgumentException("Invalid multiplier");
        return m;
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
    static final class Product {
        final String id,group,category,name;final long price;final int metadata,pack;final Map<String,String> specs;final String performance;
        Product(String id,String group,String category,String name,long price,int metadata,int pack,Map<String,String> specs,String performance){
            if(id==null||!id.matches("odc:[a-z0-9_]+")||price<=0||pack<1||pack>64||metadata<0)throw new IllegalArgumentException("Invalid product");
            this.id=id;this.group=group;this.category=category;this.name=name;this.price=price;this.metadata=metadata;this.pack=pack;
            this.specs=Collections.unmodifiableMap(new LinkedHashMap<>(specs));this.performance=performance;
        }
        String value(String key){return "price".equals(key)?EconomyStore.format(price):specs.get(key);}
    }
    static BigDecimal number(String s){try{return s==null?null:new BigDecimal(s);}catch(NumberFormatException e){return null;}}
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
    static List<Product> query(Collection<Product> products,String category,String search,Map<String,String> names,Filter filter,int sort){
        String q=search.trim().toLowerCase(Locale.ROOT);List<Product> out=new ArrayList<>();
        for(Product p:products)if((category.isEmpty()||category.equals(p.category))&&
            (p.name+" "+p.id+" "+names.getOrDefault(p.id,"")).toLowerCase(Locale.ROOT).contains(q)&&filter.matches(p))out.add(p);
        Comparator<Product> cmp;
        if(sort==1)cmp=Comparator.comparingLong(p->p.price);
        else if(sort==2)cmp=Comparator.<Product>comparingLong(p->p.price).reversed();
        else if(sort==3)cmp=Comparator.<Product,BigDecimal>comparing(p->{BigDecimal n=number(p.value(p.performance));return n==null?BigDecimal.ZERO:n;}).reversed();
        else cmp=Comparator.comparing(p->p.name.toLowerCase(Locale.ROOT));
        out.sort(cmp.thenComparing(p->p.id));return out;
    }
}
