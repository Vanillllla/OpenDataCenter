package odc;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** One introductory copy per saved player; never drop it into a full inventory. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class StarterGuideDelivery {
    private static final String RECEIPT="odcStarterGuideDelivered";

    private static boolean delivered(EntityPlayer player){
        return player.getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG).getBoolean(RECEIPT);
    }

    private static void markDelivered(EntityPlayer player){
        NBTTagCompound data=player.getEntityData();
        NBTTagCompound persisted=data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        persisted.setBoolean(RECEIPT,true);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG,persisted);
    }

    private static void offer(EntityPlayer player){
        if(!ODC.giveStarterGuide||!(player instanceof EntityPlayerMP)||player.isSpectator()||delivered(player))return;
        int slot=player.inventory.getFirstEmptyStack();
        if(slot<0)return;
        player.inventory.setInventorySlotContents(slot,new ItemStack(Hardware.STARTER_GUIDE));
        markDelivered(player);
        player.inventory.markDirty();
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        offer(event.player);
    }

    @SubscribeEvent public static void retry(TickEvent.PlayerTickEvent event){
        if(event.phase==TickEvent.Phase.END&&event.player.ticksExisted%20==0)offer(event.player);
    }

    @SubscribeEvent public static void clonePlayer(net.minecraftforge.event.entity.player.PlayerEvent.Clone event){
        if(event.getEntityPlayer() instanceof EntityPlayerMP&&delivered(event.getOriginal()))markDelivered(event.getEntityPlayer());
    }
}
