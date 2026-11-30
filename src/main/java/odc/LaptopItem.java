package odc;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;

/** Same registry ID as the former portable item; ordinary use on a surface places it. */
final class LaptopItem extends ItemBlock {
    LaptopItem(Block block){
        super(block);
        setTranslationKey("odc.laptop");
        setCreativeTab(Hardware.TAB);
        setMaxStackSize(1);
        setMaxDamage(0);
    }
    @Override public String getTranslationKey(){return "item.odc.laptop";}
    @Override public String getTranslationKey(ItemStack stack){return getTranslationKey();}
    @Override public ActionResult<ItemStack> onItemRightClick(World world,EntityPlayer player,EnumHand hand){
        ItemStack held=player.getHeldItem(hand);
        if(!player.isSneaking()||player.isSpectator()||held.isEmpty()||held.getItem()!=this)
            return new ActionResult<>(EnumActionResult.PASS,held);
        if(!world.isRemote)player.openGui(ODC.instance,Menus.LAPTOP,world,hand.ordinal(),0,0);
        return new ActionResult<>(EnumActionResult.SUCCESS,held);
    }
}
