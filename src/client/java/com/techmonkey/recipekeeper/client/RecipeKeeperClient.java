package com.techmonkey.recipekeeper.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.techmonkey.recipekeeper.client.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.api.ClientModInitializer;
import com.techmonkey.recipekeeper.net.EditorPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * The edit key (default: period). On any screen it edits the item under the mouse: an item in
 * JEI's list, bookmarks or recipe view, or an item in an inventory slot. In the world it edits
 * the held item. It only sends /editrecipe, so the server decides who is allowed (operators only).
 */
public final class RecipeKeeperClient implements ClientModInitializer {
    private static KeyMapping editKey;
    private static final boolean JEI_LOADED = FabricLoader.getInstance().isModLoaded("jei");

    @Override
    public void onInitializeClient() {
        // New id (was key.recipe_keeper.edit on K, which clashed with Iris and others) so the new default applies.
        editKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.recipe_keeper.edit_item", InputConstants.Type.KEYBOARD, InputConstants.KEY_PERIOD, KeyMapping.Category.CREATIVE));

        ClientPlayNetworking.registerGlobalReceiver(EditorPayloads.Open.TYPE, (payload, context) ->
                context.client().execute(() -> RecipeEditorScreen.openFromServer(payload.data())));
        ClientPlayNetworking.registerGlobalReceiver(EditorPayloads.Status.TYPE, (payload, context) ->
                context.client().execute(() -> RecipeEditorScreen.showStatus(payload.message(), payload.ok())));

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (editKey.consumeClick()) {
                if (minecraft.player != null) {
                    minecraft.player.connection.sendCommand("editrecipe");
                }
            }
        });

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) ->
                ScreenKeyboardEvents.afterKeyPress(screen).register((pressedScreen, keyEvent) -> {
                    if (editKey.matches(keyEvent)) {
                        editItemUnderMouse(pressedScreen);
                    }
                }));
    }

    private static void editItemUnderMouse(Screen screen) {
        if (screen.getFocused() instanceof EditBox) {
            return;
        }
        if (JEI_LOADED && JeiLookup.isTypingInJei()) {
            return;
        }
        ItemStack stack = JEI_LOADED ? JeiLookup.itemUnderMouse() : ItemStack.EMPTY;
        if (stack.isEmpty() && screen instanceof AbstractContainerScreen<?>) {
            SlotWidget hovered = ((AbstractContainerScreenAccessor) screen).recipeKeeper$getHoveredSlot();
            if (hovered != null) {
                stack = hovered.slot().getItem();
            }
        }
        Minecraft client = Minecraft.getInstance();
        if (!stack.isEmpty() && client.player != null) {
            client.player.connection.sendCommand("editrecipe item " + BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
    }
}
