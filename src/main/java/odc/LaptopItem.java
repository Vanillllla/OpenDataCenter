package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;

/** A portable interface, not an energy consumer or a financial account. */
final class LaptopItem extends Item {
    LaptopItem(){
        setRegistryName(ODC.ID,"laptop");
        setTranslationKey("odc.laptop");
        setCreativeTab(Hardware.TAB);
        setMaxStackSize(1);
        setMaxDamage(0);
    }
    @Override public ActionResult<ItemStack> onItemRightClick(World world,EntityPlayer player,EnumHand hand){
        ItemStack held=player.getHeldItem(hand);
        if(player.isSpectator()||held.isEmpty()||held.getItem()!=this)
            return new ActionResult<>(EnumActionResult.PASS,held);
        if(!world.isRemote)player.openGui(ODC.instance,Menus.LAPTOP,world,hand.ordinal(),0,0);
        return new ActionResult<>(EnumActionResult.SUCCESS,held);
    }
}
