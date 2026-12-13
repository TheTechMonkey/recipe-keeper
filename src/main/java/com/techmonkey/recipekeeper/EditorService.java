package com.techmonkey.recipekeeper;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.techmonkey.recipekeeper.net.EditorPayloads;
import java.io.IOException;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Server side of the editor screen: sends an item's recipes to the screen, and saves, disables or
 * restores what the screen sends back. Only operators get anywhere.
 */
public final class EditorService {
    private EditorService() {
    }

    public static void registerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(EditorPayloads.Save.TYPE, (payload, context) ->
                context.server().execute(() -> save(context.player(), payload.data())));
        ServerPlayNetworking.registerGlobalReceiver(EditorPayloads.Action.TYPE, (payload, context) ->
                context.server().execute(() -> action(context.player(), payload.action(), payload.id())));
    }

    /** True when the player has Recipe Keeper installed, so they get the screen instead of the chest menus. */
    public static boolean hasScreen(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, EditorPayloads.Open.TYPE);
    }

    private static boolean isOperator(ServerPlayer player) {
        return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    /** Opens the screen on an item's recipes, picking {@code select} if given. */
    public static void open(ServerPlayer player, Item item, Identifier select) {
        MinecraftServer server = player.level().getServer();
        List<RecipeFiles.Found> recipes = RecipeFiles.recipesMaking(server, item);
        JsonObject data = new JsonObject();
        data.addProperty("item", BuiltInRegistries.ITEM.getKey(item).toString());
        JsonArray list = new JsonArray();
        int selected = recipes.isEmpty() ? -1 : 0;
        for (int index = 0; index < recipes.size(); index++) {
            RecipeFiles.Found found = recipes.get(index);
            if (found.id().equals(select)) {
                selected = index;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("id", found.id().toString());
            entry.addProperty("status", statusOf(found.id()));
            Object draft = RecipeFiles.toDraft(found.id(), found.json());
            if (draft instanceof RecipeDraft recipeDraft) {
                entry.add("draft", DraftJson.write(recipeDraft));
            } else {
                entry.addProperty("problem", String.valueOf(draft));
            }
            list.add(entry);
        }
        data.add("recipes", list);
        data.addProperty("select", selected);
        ServerPlayNetworking.send(player, new EditorPayloads.Open(data.toString()));
    }

    public static void openNew(ServerPlayer player, ItemStack held) {
        if (held.isEmpty()) {
            JsonObject data = new JsonObject();
            data.add("recipes", new JsonArray());
            data.addProperty("select", -1);
            ServerPlayNetworking.send(player, new EditorPayloads.Open(data.toString()));
        } else {
            JsonObject data = new JsonObject();
            data.addProperty("item", BuiltInRegistries.ITEM.getKey(held.getItem()).toString());
            data.add("recipes", new JsonArray());
            data.addProperty("select", -1);
            ServerPlayNetworking.send(player, new EditorPayloads.Open(data.toString()));
        }
    }

    private static String statusOf(Identifier id) {
        if (id.getNamespace().equals(RecipeKeeper.MOD_ID)) {
            return "added";
        }
        return EditsPack.hasFile(id) ? "changed" : "original";
    }

    private static void status(ServerPlayer player, String message, boolean ok) {
        ServerPlayNetworking.send(player, new EditorPayloads.Status(message, ok));
    }

    private static void save(ServerPlayer player, String data) {
        if (!isOperator(player)) {
            status(player, "Only operators can change recipes.", false);
            return;
        }
        RecipeDraft draft;
        try {
            draft = DraftJson.read(JsonParser.parseString(data).getAsJsonObject());
        } catch (IllegalArgumentException e) {
            status(player, "Can't save: " + e.getMessage() + ".", false);
            return;
        } catch (Exception e) {
            status(player, "Can't save: the editor sent something unreadable.", false);
            return;
        }
        if (draft.result.isEmpty()) {
            status(player, "Put the item this recipe makes in the result slot first.", false);
            return;
        }
        if (draft.mode.usesGrid() ? !draft.hasAnyIngredient() : draft.singleIngredient() == null) {
            status(player, draft.mode.usesGrid() ? "Add at least one ingredient." : "Add the ingredient.", false);
            return;
        }
        if (!draft.mode.usesGrid() && draft.grid[RecipeDraft.CENTER] == null) {
            draft.grid[RecipeDraft.CENTER] = draft.singleIngredient();
        }
        MinecraftServer server = player.level().getServer();
        boolean isNew = draft.recipeId == null;
        Identifier id = isNew ? RecipeFiles.newRecipeId(server, draft.result.getItem()) : draft.recipeId;
        try {
            EditsPack.write(id, RecipeFiles.toJson(draft));
        } catch (IOException e) {
            RecipeKeeper.LOGGER.error("Recipe Keeper: could not save {}", id, e);
            status(player, "Couldn't save the file: " + e.getMessage(), false);
            return;
        }
        status(player, "Saving " + id + "...", true);
        Item item = draft.result.getItem();
        EditsPack.reload(server, () -> {
            if (RecipeFiles.isLoaded(server, id)) {
                open(player, item, id);
                status(player, (isNew ? "Added " : "Saved ") + id + ". Everyone can use it now.", true);
            } else {
                status(player, "Saved " + id + ", but the game didn't load it. Check the server log.", false);
            }
        });
    }

    private static void action(ServerPlayer player, String action, String idText) {
        if (!isOperator(player)) {
            status(player, "Only operators can change recipes.", false);
            return;
        }
        Identifier id = Identifier.tryParse(idText);
        if (id == null) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        JsonObject active = RecipeFiles.readActive(server, id);
        Item item = null;
        if (active != null && active.has("result")) {
            Object draft = RecipeFiles.toDraft(id, active);
            if (draft instanceof RecipeDraft recipeDraft) {
                item = recipeDraft.result.getItem();
            }
        }
        Item reopen = item;
        try {
            if ("disable".equals(action)) {
                if (id.getNamespace().equals(RecipeKeeper.MOD_ID)) {
                    EditsPack.delete(id);
                } else {
                    EditsPack.write(id, EditsPack.disabledStub());
                }
            } else if ("restore".equals(action)) {
                if (!EditsPack.hasFile(id)) {
                    status(player, id + " hasn't been changed.", false);
                    return;
                }
                EditsPack.delete(id);
            } else {
                return;
            }
        } catch (IOException e) {
            status(player, "Couldn't change the file: " + e.getMessage(), false);
            return;
        }
        EditsPack.reload(server, () -> {
            if (reopen != null) {
                open(player, reopen, id);
            }
            status(player, "disable".equals(action)
                    ? "Turned off " + id + ". Bring it back with /editrecipe restore " + id
                    : "Restored " + id + " to how its mod or Minecraft made it.", true);
        });
    }
}
