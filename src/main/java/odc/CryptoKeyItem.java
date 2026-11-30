package odc;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Bearer credential, connected by sneaking and right-clicking a physical USB device. */
final class CryptoKeyItem extends Item {
    CryptoKeyItem(){
        setRegistryName(ODC.ID,"crypto_key");setTranslationKey("odc.crypto_key");
        setCreativeTab(Hardware.TAB);setMaxStackSize(1);setMaxDamage(0);
        addPropertyOverride(new ResourceLocation(ODC.ID,"activated"),(stack,world,entity)->CryptoKeyAccess.state(stack)==CryptoKeyAccess.State.ACTIVE?1:0);
    }
    @SideOnly(Side.CLIENT)
    @Override public void addInformation(ItemStack stack,@Nullable World world,List<String> tips,ITooltipFlag flag){
        CryptoKeyAccess.State state=CryptoKeyAccess.state(stack);
        tips.add(I18n.format("tooltip.odc.crypto_key."+state.name().toLowerCase(java.util.Locale.ROOT)));
        tips.add(I18n.format("gui.odc.crypto.physical_insert"));
        java.util.UUID id=CryptoKeyAccess.publicId(stack);
        if(id!=null)tips.add(I18n.format("tooltip.odc.crypto_key.address",CryptoCredential.address(id)));
    }
}
