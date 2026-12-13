package com.techmonkey.recipekeeper.client;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.ItemStack;

/** Only touched when JEI is installed, so the mod still runs without it. */
final class JeiLookup {
    private JeiLookup() {
    }

    static boolean isTypingInJei() {
        IJeiRuntime runtime = JeiCompat.runtime;
        return runtime != null && runtime.getGuiRuntime().getIngredientListOverlay().hasKeyboardFocus();
    }

    /** The item under the mouse in JEI's recipe view, item list or bookmarks, or empty. */
    static ItemStack itemUnderMouse() {
        IJeiRuntime runtime = JeiCompat.runtime;
        if (runtime == null) {
            return ItemStack.EMPTY;
        }
        if (runtime.getGuiRuntime().getRecipesGui().isOpen()) {
            ItemStack fromRecipe = runtime.getGuiRuntime().getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(ItemStack.EMPTY);
            if (!fromRecipe.isEmpty()) {
                return fromRecipe;
            }
        }
        ItemStack fromList = runtime.getGuiRuntime().getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        if (fromList != null && !fromList.isEmpty()) {
            return fromList;
        }
        ItemStack fromBookmarks = runtime.getGuiRuntime().getBookmarkOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        return fromBookmarks == null ? ItemStack.EMPTY : fromBookmarks;
    }
}
