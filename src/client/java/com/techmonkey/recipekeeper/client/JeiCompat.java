package com.techmonkey.recipekeeper.client;

import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * JEI plugin: lets JEI's item list show beside the recipe editor, lets you drag items from JEI onto
 * the editor's slots, and keeps JEI's runtime so the edit key can ask what's under the mouse.
 */
public final class JeiCompat implements IModPlugin {
    static volatile IJeiRuntime runtime;

    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("recipe_keeper", "jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(RecipeEditorScreen.class, screen -> new IGuiProperties() {
            @Override
            public Class<? extends Screen> screenClass() {
                return RecipeEditorScreen.class;
            }

            @Override
            public int guiLeft() {
                return screen.guiLeft();
            }

            @Override
            public int guiTop() {
                return screen.guiTop();
            }

            @Override
            public int guiXSize() {
                return screen.guiWidth();
            }

            @Override
            public int guiYSize() {
                return screen.guiHeight();
            }

            @Override
            public int screenWidth() {
                return screen.width;
            }

            @Override
            public int screenHeight() {
                return screen.height;
            }
        });
        registration.addGhostIngredientHandler(RecipeEditorScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(RecipeEditorScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
                List<Target<I>> targets = new ArrayList<>();
                if (ingredient.getItemStack().isEmpty() || !screen.isEditable()) {
                    return targets;
                }
                ItemStack stack = ingredient.getItemStack().get();
                for (int[] target : screen.dropTargets()) {
                    int slot = target[0];
                    Rect2i area = new Rect2i(target[1], target[2], target[3], target[3]);
                    targets.add(new Target<>() {
                        @Override
                        public Rect2i getArea() {
                            return area;
                        }

                        @Override
                        public void accept(I ignored) {
                            screen.placeAt(slot, stack);
                        }
                    });
                }
                return targets;
            }

            @Override
            public void onComplete() {
            }

            @Override
            public <I> boolean quickMove(RecipeEditorScreen screen, ITypedIngredient<I> ingredient) {
                if (ingredient.getItemStack().isEmpty() || !screen.isEditable()) {
                    return false;
                }
                screen.place(ingredient.getItemStack().get());
                return true;
            }
        });
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }
}
