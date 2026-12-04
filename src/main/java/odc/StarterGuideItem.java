package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;

/** Read-only introductory book. Pages are resolved using the reader's client language. */
final class StarterGuideItem extends Item {
    static final int PAGE_COUNT=5;

    StarterGuideItem(){
        setRegistryName(ODC.ID,"starter_guide");
        setTranslationKey(ODC.ID+".starter_guide");
        setCreativeTab(Hardware.TAB);
        setMaxStackSize(1);
    }

    @Override public ActionResult<ItemStack> onItemRightClick(World world,EntityPlayer player,EnumHand hand){
        ItemStack held=player.getHeldItem(hand);
        if(player.isSpectator())return new ActionResult<>(EnumActionResult.PASS,held);
        if(world.isRemote)Client.openStarterGuide(player);
        return new ActionResult<>(EnumActionResult.SUCCESS,held);
    }
}
