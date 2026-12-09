package odc;

import java.util.*;
import mezz.jei.api.*;
import mezz.jei.api.gui.IDrawable;
import mezz.jei.api.gui.IGuiItemStackGroup;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Loaded by the optional recipe viewer, never by common mod initialization. */
@JEIPlugin
@SideOnly(Side.CLIENT)
public final class StoreJeiPlugin implements IModPlugin {
    private static final String CATEGORY=ODC.ID+":store_purchase";
    private final Lookup lookup=new Lookup();

    @Override public void registerCategories(IRecipeCategoryRegistration registration){
        registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override public void register(IModRegistry registration){
        registration.addRecipeRegistryPlugin(lookup);
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime){
        ClientStoreOffers.enable(()->{
            lookup.reset();
            // The recipe viewer may have cached visible categories before the server joined.
            runtime.getRecipeRegistry().unhideRecipeCategory(CATEGORY);
        });
    }

    private static final class Lookup implements IRecipeRegistryPlugin {
        private StoreOffers indexed;
        private List<Purchase> all=Collections.emptyList();

        void reset(){
            indexed=null;
            all=Collections.emptyList();
        }

        private static List<StoreOffers.Offer> offers(IFocus<?> focus){
            if(!(focus.getValue() instanceof ItemStack))return Collections.emptyList();
            ItemStack item=(ItemStack)focus.getValue();
            StoreOffers stores=ClientStoreOffers.current();
            if(focus.getMode()==IFocus.Mode.OUTPUT)return stores.sources(item);
            return item.getItem()==Hardware.LAPTOP?stores.all:Collections.emptyList();
        }

        @Override public <V> List<String> getRecipeCategoryUids(IFocus<V> focus){
            return offers(focus).isEmpty()?Collections.emptyList():Collections.singletonList(CATEGORY);
        }

        @Override public <T extends IRecipeWrapper,V> List<T> getRecipeWrappers(IRecipeCategory<T> category,IFocus<V> focus){
            if(!CATEGORY.equals(category.getUid()))return Collections.emptyList();
            return wrappers(offers(focus));
        }

        @Override public <T extends IRecipeWrapper> List<T> getRecipeWrappers(IRecipeCategory<T> category){
            if(!CATEGORY.equals(category.getUid()))return Collections.emptyList();
            return wrappers(ClientStoreOffers.current().all);
        }

        @SuppressWarnings("unchecked")
        private <T extends IRecipeWrapper> List<T> wrappers(List<StoreOffers.Offer> offers){
            StoreOffers current=ClientStoreOffers.current();
            if(offers==current.all){
                if(indexed!=current){
                    indexed=current;
                    all=Collections.unmodifiableList(purchases(offers));
                }
                // The category UID above belongs only to Category<Purchase>.
                return (List<T>)all;
            }
            return (List<T>)purchases(offers);
        }

        private static List<Purchase> purchases(List<StoreOffers.Offer> offers){
            List<Purchase> recipes=new ArrayList<>(offers.size());
            for(StoreOffers.Offer offer:offers)recipes.add(new Purchase(offer));
            return recipes;
        }
    }

    private static final class Purchase implements IRecipeWrapper {
        private final StoreOffers.Offer offer;
        Purchase(StoreOffers.Offer offer){this.offer=offer;}

        @Override public void getIngredients(IIngredients ingredients){
            ingredients.setInput(VanillaTypes.ITEM,new ItemStack(Hardware.LAPTOP));
            ingredients.setOutput(VanillaTypes.ITEM,offer.stack.copy());
        }

        @Override public void drawInfo(Minecraft mc,int width,int height,int mouseX,int mouseY){
            mc.fontRenderer.drawString(I18n.format("jei.odc.purchase.shop",offer.shop.title),6,4,0x243447);
            if(offer.bundle)mc.fontRenderer.drawString(I18n.format("jei.odc.purchase.bundle"),6,16,0x606870);
        }
    }

    private static final class Category implements IRecipeCategory<Purchase> {
        private final IDrawable background,slot,arrow;

        Category(IGuiHelper gui){
            background=gui.createBlankDrawable(160,57);
            slot=gui.getSlotDrawable();
            arrow=gui.createDrawable(new net.minecraft.util.ResourceLocation("minecraft","textures/gui/container/furnace.png"),79,34,24,17);
        }

        @Override public String getUid(){return CATEGORY;}
        @Override public String getTitle(){return I18n.format("jei.odc.purchase");}
        @Override public String getModName(){return "OpenDataCenter";}
        @Override public IDrawable getBackground(){return background;}

        @Override public void drawExtras(Minecraft mc){
            slot.draw(mc,28,30);
            arrow.draw(mc,68,31);
            slot.draw(mc,114,30);
        }

        @Override public void setRecipe(IRecipeLayout layout,Purchase recipe,IIngredients ingredients){
            IGuiItemStackGroup stacks=layout.getItemStacks();
            stacks.init(0,true,28,30);
            stacks.init(1,false,114,30);
            stacks.set(ingredients);
        }
    }
}
