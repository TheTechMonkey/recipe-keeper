package com.techmonkey.recipekeeper.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.techmonkey.recipekeeper.client.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * The K key: in the world it edits the held item's recipes; in your inventory or the creative
 * inventory it edits the recipes of the item under the mouse. It only sends /editrecipe, so the
 * server decides who is allowed (operators only).
 */
public final class RecipeKeeperClient implements ClientModInitializer {
    private static KeyMapping editKey;

    @Override
    public void onInitializeClient() {
        editKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.recipe_keeper.edit", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, KeyMapping.Category.CREATIVE));

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (editKey.consumeClick()) {
                if (minecraft.player != null) {
                    minecraft.player.connection.sendCommand("editrecipe");
                }
            }
        });

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
            if (!(screen instanceof CreativeModeInventoryScreen) && !(screen instanceof InventoryScreen)) {
                return;
            }
            ScreenKeyboardEvents.afterKeyPress(screen).register((pressedScreen, keyEvent) -> {
                if (!editKey.matches(keyEvent) || pressedScreen.getFocused() instanceof EditBox) {
                    return;
                }
                SlotWidget hovered = ((AbstractContainerScreenAccessor) pressedScreen).recipeKeeper$getHoveredSlot();
                if (hovered == null) {
                    return;
                }
                ItemStack stack = hovered.slot().getItem();
                Minecraft client = Minecraft.getInstance();
                if (!stack.isEmpty() && client.player != null) {
                    client.player.connection.sendCommand("editrecipe item " + BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
            });
        });
    }
}
