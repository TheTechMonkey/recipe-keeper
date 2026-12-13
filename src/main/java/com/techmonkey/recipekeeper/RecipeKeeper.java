package com.techmonkey.recipekeeper;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RecipeKeeper implements ModInitializer {
    public static final String MOD_ID = "recipe_keeper";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        EditsPack.createIfMissing();
        com.techmonkey.recipekeeper.net.EditorPayloads.register();
        EditorService.registerReceivers();
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> EditRecipeCommand.register(dispatcher));
    }
}
