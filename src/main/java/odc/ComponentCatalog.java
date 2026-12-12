package odc;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.item.ItemStack;
import static odc.RepairCatalog.*;

/** Registry identities are shared by both sides. Prices belong to the active world profile. */
final class ComponentCatalog {
    static final Map<String,Product> PRODUCTS;
    static {
        Map<String,Product> products=new LinkedHashMap<>();
        for(Spare spare:SPARES.values())if(spare.sale)products.put(spare.id,new Product(spare,null));
        for(Tool tool:Tool.values())products.put(tool.id(),new Product(null,tool));
        PRODUCTS=Collections.unmodifiableMap(products);
    }

    static final class Product {
        final String id,category;
        final Spare spare;
        final Tool tool;
        final int max,period; // one unit per period of overworld ticks
        Product(Spare spare,Tool tool){
            this.spare=spare;this.tool=tool;
            if(tool!=null){
                id=tool.id();category="tools";max=4;period=12000;
                return;
            }
            id=spare.id;
            switch(spare.element){
                case BASE:category="base";max=8;period=6000;break;
                case DRAM:case VRAM:case NAND:
                    category="memory";max=16;period=1800;break;
                case FAN:case MOTOR:case BEARING:case MOUNT:case PIPE:case SEAL:
                    category="mechanics";max=spare.grade>0?12:48;period=spare.grade>0?2400:600;break;
                case CAPACITOR:case MOSFET:case FUSE:
                    category="electronics";max=192;period=120;break;
                default:category="electronics";max=spare.grade>0?8:24;period=spare.grade>0?3600:1200;
            }
        }
        ItemStack stack(){return new ItemStack(Hardware.REPAIR_ITEMS.get(id));}
        boolean fits(Part part){
            if(part==null||part.index==0)return false;
            if(tool==Tool.METER)return true;
            for(Position p:RepairCatalog.current().layout(part)){
                if(spare!=null?p.accepts(spare):p.element.tool==tool||p.removalTool()==tool)return true;
            }
            return false;
        }
        EconomyStore.Stock live(EconomyStore.Stock saved,long now){
            if(saved==null||saved.units>=max)return new EconomyStore.Stock(max,now);
            long elapsed=now-Math.min(now,saved.at);
            int units=(int)Math.min(max,saved.units+elapsed/period);
            // Do not bank replenishment time while the shelf is full.
            return new EconomyStore.Stock(units,units==max?now:now-elapsed%period);
        }
    }

    static boolean sellable(ItemStack stack){
        Spare spare=Hardware.variant(stack);
        // Healthy retail and salvaged parts carry no state. Reject unknown or malformed
        // tags too, rather than normalising a questionable item to a new one.
        return spare!=null&&spare.sale&&stack.getItem()==Hardware.REPAIR_ITEMS.get(spare.id)
            &&stack.getCount()<=stack.getMaxStackSize()&&RepairState.damage(stack)==0
            &&(!stack.hasTagCompound()||stack.getTagCompound().isEmpty());
    }

    private final BalanceEconomy economy;
    private final Map<String,Long> payouts=new HashMap<>();
    ComponentCatalog(BalanceCatalog balance){
        economy=balance.economy;
        // Anchor buyback to the pre-inflation price. Holding old stock never earns
        // the growth of the world score. Recompute bounds once per world profile.
        for(Product p:PRODUCTS.values())if(p.spare!=null){
            long retail=price(p,economy.multiplier);
            payouts.put(p.id,BigDecimal.valueOf(retail).multiply(BigDecimal.valueOf(30,2)).longValue());
        }
        Map<String,List<String>> parts=new HashMap<>();
        for(Part part:balance.parts.models())if(part.index>0){
            List<String> removable=new ArrayList<>();
            for(Position pos:balance.repair.layout(part))
                if(pos.element!=Element.BASE&&pos.factory.sale)removable.add(pos.factory.id);
            String id="odc:"+part.id;
            parts.put(id,removable);
            cap(removable,economy.prices.get(id));
        }
        for(BalanceEconomy.ServerOffer offer:economy.serverOffers.values())if(offer.enabled){
            List<String> removable=new ArrayList<>();
            for(String id:offer.components())if(!"none".equals(id))removable.addAll(parts.get(id));
            cap(removable,offer.price);
        }
    }
    private void cap(List<String> removable,long base){
        OdnsRules.PromotionConfig c=economy.promotions;
        long minimum=OdnsRules.discountedPrice(base,economy.multiplier,c.daily?c.dailyMax:0,c.random?c.randomMax:0);
        BigInteger limit=BigInteger.valueOf(minimum).multiply(BigInteger.valueOf(3)).divide(BigInteger.valueOf(4));
        BigInteger sum=BigInteger.ZERO;
        for(String id:removable)sum=sum.add(BigInteger.valueOf(payouts.get(id)));
        if(sum.compareTo(limit)<=0)return;
        // Count every position in the sum but scale each shared price only once.
        for(String id:new HashSet<>(removable))
            payouts.put(id,BigInteger.valueOf(payouts.get(id)).multiply(limit).divide(sum).longValueExact());
    }
    long price(Product p,BigDecimal multiplier){
        return OdnsRules.inflatedPrice(economy.prices.get("odc:"+p.id),multiplier);
    }
    long payout(Product p){return payouts.getOrDefault(p.id,0L);}
}
