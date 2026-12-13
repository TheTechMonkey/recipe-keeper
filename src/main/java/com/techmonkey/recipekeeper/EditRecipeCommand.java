package com.techmonkey.recipekeeper;

import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.io.IOException;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * /editrecipe            edit the recipes for the item in your hand
 * /editrecipe item ID    edit the recipes for an item (what the K key sends)
 * /editrecipe recipe ID  edit one recipe by its id
 * /editrecipe new        start a new recipe
 * /editrecipe list       list every recipe you've changed
 * /editrecipe disable ID / restore ID
 */
public final class EditRecipeCommand {
    private EditRecipeCommand() {
    }

    private static final SuggestionProvider<CommandSourceStack> RECIPE_IDS = SuggestionProviders.serverOnly((server, context, builder) -> {
        String typed = builder.getRemaining().toLowerCase();
        server.getRecipeManager().getRecipes().stream()
                .map(holder -> holder.id().identifier().toString())
                .filter(id -> id.contains(typed))
                .sorted()
                .limit(200)
                .forEach(builder::suggest);
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> CHANGED_IDS = SuggestionProviders.serverOnly((server, context, builder) -> {
        EditsPack.listFiles().forEach(id -> builder.suggest(id.toString()));
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> ITEM_IDS = SuggestionProviders.serverOnly((server, context, builder) -> {
        String typed = builder.getRemaining().toLowerCase();
        BuiltInRegistries.ITEM.keySet().stream().map(Identifier::toString).filter(id -> id.contains(typed)).sorted().limit(200).forEach(builder::suggest);
        return builder.buildFuture();
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("editrecipe")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .executes(context -> editHeldItem(context.getSource().getPlayerOrException()))
                .then(Commands.literal("item")
                        .then(Commands.argument("item", IdentifierArgument.id()).suggests(ITEM_IDS)
                                .executes(context -> editItem(context.getSource().getPlayerOrException(), IdentifierArgument.getId(context, "item")))))
                .then(Commands.literal("recipe")
                        .then(Commands.argument("recipe", IdentifierArgument.id()).suggests(RECIPE_IDS)
                                .executes(context -> openRecipe(context.getSource().getPlayerOrException(), IdentifierArgument.getId(context, "recipe")))))
                .then(Commands.literal("new")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            if (EditorService.hasScreen(player)) {
                                EditorService.openNew(player, player.getMainHandItem());
                                return 1;
                            }
                            RecipeDraft draft = new RecipeDraft();
                            ItemStack held = player.getMainHandItem();
                            if (!held.isEmpty()) {
                                draft.result = held.copyWithCount(1);
                            }
                            EditorMenu.open(player, draft);
                            return 1;
                        }))
                .then(Commands.literal("list").executes(context -> list(context.getSource())))
                .then(Commands.literal("disable")
                        .then(Commands.argument("recipe", IdentifierArgument.id()).suggests(RECIPE_IDS)
                                .executes(context -> disable(context, IdentifierArgument.getId(context, "recipe")))))
                .then(Commands.literal("restore")
                        .then(Commands.argument("recipe", IdentifierArgument.id()).suggests(CHANGED_IDS)
                                .executes(context -> restore(context, IdentifierArgument.getId(context, "recipe"))))));
    }

    private static int editHeldItem(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            player.sendSystemMessage(Component.literal("Hold the item whose recipe you want to change, then try again. You can also hover over an item in JEI or your inventory and press the edit key (period by default).").withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        return showRecipesFor(player, held.getItem());
    }

    private static int editItem(ServerPlayer player, Identifier itemId) {
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            player.sendSystemMessage(Component.literal("There's no item called " + itemId + ".").withStyle(ChatFormatting.RED));
            return 0;
        }
        return showRecipesFor(player, BuiltInRegistries.ITEM.getValue(itemId));
    }

    private static int showRecipesFor(ServerPlayer player, Item item) {
        MinecraftServer server = player.level().getServer();
        if (EditorService.hasScreen(player)) {
            EditorService.open(player, item, null);
            return 1;
        }
        List<RecipeFiles.Found> recipes = RecipeFiles.recipesMaking(server, item);
        if (recipes.isEmpty()) {
            RecipeDraft draft = new RecipeDraft();
            draft.result = new ItemStack(item);
            EditorMenu.open(player, draft);
        } else {
            ChooserMenu.open(player, item, recipes);
        }
        return 1;
    }

    public static int openRecipe(ServerPlayer player, Identifier id) {
        MinecraftServer server = player.level().getServer();
        if (EditsPack.isDisabledFile(id)) {
            player.sendSystemMessage(Component.literal("Recipe " + id + " is disabled. ")
                    .withStyle(ChatFormatting.YELLOW)
                    .append(clickable("[Restore it]", "/editrecipe restore " + id, "Turn the recipe back on")));
            return 0;
        }
        JsonObject json = RecipeFiles.readActive(server, id);
        if (json == null) {
            player.sendSystemMessage(Component.literal("Couldn't find a recipe file for " + id + ". Recipes made by code in a mod can't be edited.").withStyle(ChatFormatting.RED));
            return 0;
        }
        Object result = RecipeFiles.toDraft(id, json);
        if (result instanceof RecipeDraft draft) {
            if (EditorService.hasScreen(player)) {
                EditorService.open(player, draft.result.getItem(), id);
                return 1;
            }
            EditorMenu.open(player, draft);
            return 1;
        }
        player.sendSystemMessage(Component.literal("Can't edit " + id + ": " + result + ". ")
                .withStyle(ChatFormatting.YELLOW)
                .append(clickable("[Disable it]", "/editrecipe disable " + id, "Turn this recipe off for everyone")));
        return 0;
    }

    private static int list(CommandSourceStack source) {
        List<Identifier> ids = EditsPack.listFiles();
        if (ids.isEmpty()) {
            source.sendSuccess(() -> Component.literal("You haven't changed any recipes yet."), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal(ids.size() + " recipes changed with Recipe Keeper (click one to edit):").withStyle(ChatFormatting.GOLD), false);
        for (Identifier id : ids) {
            boolean disabled = EditsPack.isDisabledFile(id);
            MutableComponent line = Component.literal(" - ").withStyle(ChatFormatting.GRAY);
            if (disabled) {
                line.append(Component.literal(id + " (disabled) ").withStyle(ChatFormatting.DARK_GRAY))
                        .append(clickable("[Restore]", "/editrecipe restore " + id, "Turn it back on"));
            } else {
                line.append(clickable(id.toString(), "/editrecipe recipe " + id, "Open in the editor"));
            }
            source.sendSuccess(() -> line, false);
        }
        return ids.size();
    }

    private static int disable(CommandContext<CommandSourceStack> context, Identifier id) {
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        if (!RecipeFiles.isLoaded(server, id)) {
            source.sendFailure(Component.literal("There's no active recipe called " + id + "."));
            return 0;
        }
        try {
            if (id.getNamespace().equals(RecipeKeeper.MOD_ID)) {
                EditsPack.delete(id);
            } else {
                EditsPack.write(id, EditsPack.disabledStub());
            }
        } catch (IOException e) {
            source.sendFailure(Component.literal("Couldn't write the file: " + e.getMessage()));
            return 0;
        }
        EditsPack.reload(server, () -> source.sendSuccess(() -> Component.literal("Recipe " + id + " is turned off for everyone. ")
                .withStyle(ChatFormatting.YELLOW)
                .append(clickable("[Undo]", "/editrecipe restore " + id, "Turn it back on")), true));
        return 1;
    }

    private static int restore(CommandContext<CommandSourceStack> context, Identifier id) {
        CommandSourceStack source = context.getSource();
        if (!EditsPack.hasFile(id)) {
            source.sendFailure(Component.literal("Recipe Keeper hasn't changed " + id + "."));
            return 0;
        }
        try {
            EditsPack.delete(id);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Couldn't remove the file: " + e.getMessage()));
            return 0;
        }
        EditsPack.reload(source.getServer(), () -> source.sendSuccess(
                () -> Component.literal("Recipe " + id + " is back to how its mod or Minecraft made it.").withStyle(ChatFormatting.GREEN), true));
        return 1;
    }

    private static MutableComponent clickable(String text, String command, String hover) {
        return Component.literal(text).withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }
}
