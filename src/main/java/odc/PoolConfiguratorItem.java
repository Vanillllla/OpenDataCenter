package odc;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Reusable pool name preset, not a credential and not a server identity. */
final class PoolConfiguratorItem extends Item {
    private static final String KEY="ODCPoolName";
    PoolConfiguratorItem(){
        setRegistryName(ODC.ID,"pool_configurator");setTranslationKey("odc.pool_configurator");
        setCreativeTab(Hardware.TAB);setMaxStackSize(1);
    }
    static boolean isTool(ItemStack s){return !s.isEmpty()&&s.getItem()==Hardware.POOL_CONFIGURATOR;}
    static String pool(ItemStack s){
        String name=PoolResources.name(s.hasTagCompound()?s.getTagCompound().getString(KEY):"");
        return name==null?PoolResources.DEFAULT:name;
    }
    static boolean setPool(ItemStack s,String raw){
        String name=PoolResources.name(raw);if(!isTool(s)||name==null)return false;
        if(!s.hasTagCompound())s.setTagCompound(new NBTTagCompound());
        s.getTagCompound().setString(KEY,name);return true;
    }
    private void open(World w,EntityPlayer p,EnumHand hand){
        if(!w.isRemote&&hand==EnumHand.MAIN_HAND&&!p.isSpectator())p.openGui(ODC.instance,Menus.POOL_TOOL,w,0,0,0);
    }
    @Override public ActionResult<ItemStack> onItemRightClick(World w,EntityPlayer p,EnumHand hand){
        if(hand!=EnumHand.MAIN_HAND||p.isSpectator())return new ActionResult<>(EnumActionResult.PASS,p.getHeldItem(hand));
        open(w,p,hand);return new ActionResult<>(EnumActionResult.SUCCESS,p.getHeldItem(hand));
    }
    @Override public EnumActionResult onItemUse(EntityPlayer p,World w,BlockPos pos,EnumHand hand,EnumFacing side,float x,float y,float z){
        if(hand!=EnumHand.MAIN_HAND||p.isSpectator())return EnumActionResult.PASS;
        // Rack activation owns the ray hit, door and permission checks.
        if(w.getBlockState(pos).getBlock() instanceof Blocks.Rack)return EnumActionResult.SUCCESS;
        open(w,p,hand);return EnumActionResult.SUCCESS;
    }
    @SideOnly(Side.CLIENT)
    @Override public void addInformation(ItemStack s,@Nullable World w,List<String> tips,ITooltipFlag flag){
        tips.add(I18n.format("gui.odc.pool_tool.current",pool(s)));
        tips.add(I18n.format("gui.odc.pool_tool.hint"));
    }
}
