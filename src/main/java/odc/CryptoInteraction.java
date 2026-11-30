package odc;

import java.io.IOException;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** Normal Minecraft block interaction packet; no custom inventory mutation packet. */
@Mod.EventBusSubscriber(modid=ODC.ID)
public final class CryptoInteraction {
    private CryptoInteraction(){}
    static boolean handles(EntityPlayer p,EnumHand hand){
        ItemStack held=p.getHeldItemMainhand();
        return CryptoInteractionRules.handles(p.isSneaking(),hand==EnumHand.MAIN_HAND,p.isEntityAlive(),p.isSpectator(),held.isEmpty(),!held.isEmpty()&&held.getItem()==Hardware.CRYPTO_KEY);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onSneakClick(PlayerInteractEvent.RightClickBlock e){
        if(!handles(e.getEntityPlayer(),e.getHand())||e.getUseBlock()==Event.Result.DENY)return;
        IBlockState state=e.getWorld().getBlockState(e.getPos());
        if(!(state.getBlock() instanceof Blocks.Terminal)&&state.getBlock()!=Hardware.LAPTOP_BLOCK)return;
        // Forge normally skips activation when sneaking with a held item.
        e.setUseBlock(Event.Result.ALLOW);e.setUseItem(Event.Result.DENY);
    }
    static boolean interact(World w,BlockPos pos,EntityPlayer player){
        if(w.isRemote)return true;
        if(!(player instanceof EntityPlayerMP)||player.world!=w||!handles(player,EnumHand.MAIN_HAND)||!w.isBlockLoaded(pos))return true;
        EntityPlayerMP p=(EntityPlayerMP)player;
        if(p.getDistanceSq(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>64||!w.isBlockModifiable(p,pos))return true;
        IBlockState state=w.getBlockState(pos);
        TileEntity tile=w.getTileEntity(pos);CryptoPort port;
        if(state.getBlock() instanceof Blocks.Terminal&&!state.getValue(Blocks.UPPER)&&tile instanceof Tiles.Computer){
            Tiles.Computer terminal=(Tiles.Computer)tile;
            if(!terminal.allows(p)){message(p,"DENIED");return true;}
            port=terminal.usb;
        }else if(state.getBlock()==Hardware.LAPTOP_BLOCK){
            LaptopTile laptop=LaptopTile.ensure(w,pos);if(laptop==null)return true;
            tile=laptop;port=laptop.usb;
        }else return true;
        ItemStack held=p.getHeldItemMainhand();
        CryptoInteractionRules.Action action=CryptoInteractionRules.action(held.isEmpty(),!held.isEmpty()&&held.getItem()==Hardware.CRYPTO_KEY,port.present());
        try{
            switch(action){
                case INSERT:
                    String result=port.insertHeld(tile,p);
                    message(p,"OK".equals(result)?"INSERTED":result);break;
                case EXTRACT:
                    String extracted=port.extractHeld(tile,p);
                    message(p,"OK".equals(extracted)?"EXTRACTED":extracted);break;
                case OCCUPIED:message(p,"OCCUPIED");break;
                case EMPTY:message(p,"EMPTY");break;
                default:break;
            }
        }catch(IOException|RuntimeException ex){message(p,"ERROR");}
        return true;
    }
    private static void message(EntityPlayerMP p,String status){p.sendStatusMessage(new TextComponentTranslation("gui.odc.crypto.result."+status),true);}
}
