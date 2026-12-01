package odc;

import java.io.IOException;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** A single promotion calendar per save, shared by every dimension and laptop. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class OdnsPromotions extends WorldSavedData {
    private static final String KEY="odc_odns_promotions";
    final OdnsRules.Promotions state=new OdnsRules.Promotions();
    public OdnsPromotions(){super(KEY);}
    public OdnsPromotions(String name){super(name);}
    static World overworld(World w){return w.getMinecraftServer().getWorld(0);}
    static OdnsRules.Promotions get(World w,Map<String,OdnsRules.Product> catalogue){
        World root=overworld(w);
        net.minecraft.world.storage.MapStorage storage=root.getPerWorldStorage();
        OdnsPromotions data=(OdnsPromotions)storage.getOrLoadData(OdnsPromotions.class,KEY);
        if(data==null){data=new OdnsPromotions();storage.setData(KEY,data);}
        Set<String> categories=new TreeSet<>();
        for(OdnsRules.Product p:catalogue.values())categories.add(p.category);
        List<String> ids=new ArrayList<>(catalogue.keySet());Collections.sort(ids);
        if(data.state.advance(BalanceEconomy.current().promotions,root.getSeed(),root.getTotalWorldTime(),new ArrayList<>(categories),ids))data.markDirty();
        return data.state;
    }
    @SubscribeEvent public static void tick(TickEvent.WorldTickEvent e){
        World w=e.world;
        if(e.phase!=TickEvent.Phase.END||w.isRemote||w.provider.getDimension()!=0||w.getTotalWorldTime()%20!=0)return;
        try{OdnsMarket.promotions(w);}catch(IOException ex){throw new IllegalStateException("Cannot initialize ODNS promotions",ex);}
    }
    @Override public void readFromNBT(NBTTagCompound n){
        state.category=n.getString("Category");state.special=n.getString("Special");
        state.categoryConfig=n.getString("CategoryConfig");state.randomConfig=n.getString("RandomConfig");
        state.categoryPercent=Math.max(0,Math.min(99,n.getInteger("CategoryPercent")));
        state.specialPercent=Math.max(0,Math.min(99,n.getInteger("SpecialPercent")));
        state.categoryUntil=Math.max(0,n.getLong("CategoryUntil"));state.nextSpecial=Math.max(0,n.getLong("NextSpecial"));
        state.specialUntil=Math.max(0,n.getLong("SpecialUntil"));
    }
    @Override public NBTTagCompound writeToNBT(NBTTagCompound n){
        n.setString("Category",state.category);n.setString("Special",state.special);
        n.setString("CategoryConfig",state.categoryConfig);n.setString("RandomConfig",state.randomConfig);
        n.setInteger("CategoryPercent",state.categoryPercent);n.setInteger("SpecialPercent",state.specialPercent);
        n.setLong("CategoryUntil",state.categoryUntil);n.setLong("NextSpecial",state.nextSpecial);n.setLong("SpecialUntil",state.specialUntil);
        return n;
    }
}
