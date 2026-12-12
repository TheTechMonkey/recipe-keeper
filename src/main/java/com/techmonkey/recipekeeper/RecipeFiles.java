package com.techmonkey.recipekeeper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Reads recipes from the loaded data packs and turns drafts back into recipe files. */
public final class RecipeFiles {
    private RecipeFiles() {
    }

    /** A loaded recipe that makes some item. */
    public record Found(Identifier id, JsonObject json, RecipeDraft.Mode mode) {
    }

    public static boolean isLoaded(MinecraftServer server, Identifier id) {
        return server.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, id)).isPresent();
    }

    /** The recipe file the game is using for this id (the top-most pack wins). */
    public static JsonObject readActive(MinecraftServer server, Identifier id) {
        Identifier file = Identifier.fromNamespaceAndPath(id.getNamespace(), "recipe/" + id.getPath() + ".json");
        Optional<Resource> resource = server.getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        try (Reader reader = resource.get().openAsReader()) {
            JsonElement element = JsonParser.parseReader(reader);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Every loaded recipe whose result is this item, sorted by id. */
    public static List<Found> recipesMaking(MinecraftServer server, Item item) {
        String wanted = BuiltInRegistries.ITEM.getKey(item).toString();
        Map<Identifier, Resource> files = server.getResourceManager().listResources("recipe", path -> path.getPath().endsWith(".json"));
        List<Found> found = new ArrayList<>();
        for (Map.Entry<Identifier, Resource> entry : files.entrySet()) {
            String path = entry.getKey().getPath();
            Identifier id = Identifier.fromNamespaceAndPath(entry.getKey().getNamespace(), path.substring("recipe/".length(), path.length() - ".json".length()));
            JsonObject json;
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonElement element = JsonParser.parseReader(reader);
                if (!element.isJsonObject()) {
                    continue;
                }
                json = element.getAsJsonObject();
            } catch (Exception e) {
                continue;
            }
            if (!wanted.equals(resultId(json)) || !isLoaded(server, id)) {
                continue;
            }
            found.add(new Found(id, json, RecipeDraft.Mode.fromRecipeType(typeOf(json))));
        }
        found.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return found;
    }

    public static String typeOf(JsonObject json) {
        return json.has("type") ? json.get("type").getAsString() : "";
    }

    private static String resultId(JsonObject json) {
        JsonElement result = json.get("result");
        if (result == null) {
            return null;
        }
        if (result.isJsonPrimitive()) {
            return result.getAsString();
        }
        if (result.isJsonObject() && result.getAsJsonObject().has("id")) {
            return result.getAsJsonObject().get("id").getAsString();
        }
        return null;
    }

    /**
     * Turns a recipe file into an editor draft. Returns the reason it can't be edited instead when
     * the recipe type or one of its ingredients isn't something the editor understands.
     */
    public static Object toDraft(Identifier id, JsonObject json) {
        RecipeDraft.Mode mode = RecipeDraft.Mode.fromRecipeType(typeOf(json));
        if (mode == null) {
            return "this recipe type (" + typeOf(json) + ") can't be edited here, only disabled";
        }
        RecipeDraft draft = new RecipeDraft();
        draft.recipeId = id;
        draft.mode = mode;
        if (json.has("category")) {
            draft.category = json.get("category").getAsString();
        }
        String resultText = resultId(json);
        Identifier resultItem = resultText == null ? null : Identifier.tryParse(resultText);
        if (resultItem == null || !BuiltInRegistries.ITEM.containsKey(resultItem)) {
            return "its result isn't a plain item";
        }
        int count = 1;
        if (json.get("result").isJsonObject() && json.getAsJsonObject("result").has("count")) {
            count = json.getAsJsonObject("result").get("count").getAsInt();
        }
        draft.result = new ItemStack(BuiltInRegistries.ITEM.getValue(resultItem), count);
        switch (mode) {
            case SHAPED -> {
                JsonArray pattern = json.getAsJsonArray("pattern");
                JsonObject key = json.getAsJsonObject("key");
                if (pattern == null || key == null || pattern.size() > 3) {
                    return "its pattern is not a normal 3 by 3 grid";
                }
                for (int row = 0; row < pattern.size(); row++) {
                    String line = pattern.get(row).getAsString();
                    if (line.length() > 3) {
                        return "its pattern is not a normal 3 by 3 grid";
                    }
                    for (int column = 0; column < line.length(); column++) {
                        char symbol = line.charAt(column);
                        if (symbol == ' ') {
                            continue;
                        }
                        Choice choice = parseIngredient(key.get(String.valueOf(symbol)));
                        if (choice == null) {
                            return "one of its ingredients uses a format the editor doesn't support";
                        }
                        draft.grid[row * 3 + column] = choice;
                    }
                }
            }
            case SHAPELESS -> {
                JsonArray ingredients = json.getAsJsonArray("ingredients");
                if (ingredients == null || ingredients.size() > 9) {
                    return "it has more than 9 ingredients";
                }
                for (int index = 0; index < ingredients.size(); index++) {
                    Choice choice = parseIngredient(ingredients.get(index));
                    if (choice == null) {
                        return "one of its ingredients uses a format the editor doesn't support";
                    }
                    draft.grid[index] = choice;
                }
            }
            default -> {
                Choice choice = parseIngredient(json.get("ingredient"));
                if (choice == null) {
                    return "its ingredient uses a format the editor doesn't support";
                }
                draft.grid[RecipeDraft.CENTER] = choice;
                if (mode.isCooking()) {
                    draft.cookTime = json.has("cookingtime") ? json.get("cookingtime").getAsInt() : mode.defaultCookTime;
                    draft.experience = json.has("experience") ? json.get("experience").getAsDouble() : 0.0;
                }
            }
        }
        return draft;
    }

    /** Ingredients are "item", "#tag", or a list of those; a list is shown as its first entry. */
    private static Choice parseIngredient(JsonElement element) {
        if (element == null) {
            return null;
        }
        if (element.isJsonPrimitive()) {
            return Choice.parse(element.getAsString());
        }
        if (element.isJsonArray() && !element.getAsJsonArray().isEmpty() && element.getAsJsonArray().get(0).isJsonPrimitive()) {
            return Choice.parse(element.getAsJsonArray().get(0).getAsString());
        }
        return null;
    }

    /** Builds the recipe file for a finished draft. */
    public static JsonObject toJson(RecipeDraft draft) {
        JsonObject json = new JsonObject();
        String namespace = BuiltInRegistries.ITEM.getKey(draft.result.getItem()).getNamespace();
        if (!namespace.equals("minecraft")) {
            // Skip the recipe quietly if the mod that adds the item is ever removed.
            JsonObject condition = new JsonObject();
            condition.addProperty("condition", "fabric:all_mods_loaded");
            JsonArray values = new JsonArray();
            values.add(namespace);
            condition.add("values", values);
            JsonArray conditions = new JsonArray();
            conditions.add(condition);
            json.add("fabric:load_conditions", conditions);
        }
        json.addProperty("type", draft.mode.recipeType);
        if (draft.category != null && draft.mode != RecipeDraft.Mode.STONECUTTING) {
            json.addProperty("category", draft.category);
        }
        switch (draft.mode) {
            case SHAPED -> writeShaped(draft, json);
            case SHAPELESS -> {
                JsonArray ingredients = new JsonArray();
                for (Choice choice : draft.grid) {
                    if (choice != null) {
                        ingredients.add(choice.toRecipeString());
                    }
                }
                json.add("ingredients", ingredients);
            }
            default -> {
                json.addProperty("ingredient", draft.singleIngredient().toRecipeString());
                if (draft.mode.isCooking()) {
                    json.addProperty("cookingtime", draft.cookTime);
                    json.addProperty("experience", Math.round(draft.experience * 100) / 100.0);
                }
            }
        }
        JsonObject result = new JsonObject();
        result.addProperty("id", BuiltInRegistries.ITEM.getKey(draft.result.getItem()).toString());
        if (draft.result.getCount() > 1) {
            result.addProperty("count", draft.result.getCount());
        }
        json.add("result", result);
        return json;
    }

    /** Trims empty rows and columns and gives each different ingredient its own letter. */
    private static void writeShaped(RecipeDraft draft, JsonObject json) {
        int top = 3;
        int bottom = -1;
        int left = 3;
        int right = -1;
        for (int index = 0; index < 9; index++) {
            if (draft.grid[index] != null) {
                top = Math.min(top, index / 3);
                bottom = Math.max(bottom, index / 3);
                left = Math.min(left, index % 3);
                right = Math.max(right, index % 3);
            }
        }
        Map<String, Character> letters = new LinkedHashMap<>();
        JsonArray pattern = new JsonArray();
        for (int row = top; row <= bottom; row++) {
            StringBuilder line = new StringBuilder();
            for (int column = left; column <= right; column++) {
                Choice choice = draft.grid[row * 3 + column];
                if (choice == null) {
                    line.append(' ');
                } else {
                    line.append(letters.computeIfAbsent(choice.toRecipeString(), key -> (char) ('A' + letters.size())));
                }
            }
            pattern.add(line.toString());
        }
        JsonObject key = new JsonObject();
        letters.forEach((ingredient, letter) -> key.addProperty(String.valueOf(letter), ingredient));
        json.add("pattern", pattern);
        json.add("key", key);
    }

    /** A file name for a new recipe that doesn't clash with an existing one. */
    public static Identifier newRecipeId(MinecraftServer server, Item result) {
        String base = BuiltInRegistries.ITEM.getKey(result).getPath().replace('/', '_');
        Identifier id = Identifier.fromNamespaceAndPath(RecipeKeeper.MOD_ID, base);
        int number = 2;
        while (EditsPack.hasFile(id) || isLoaded(server, id)) {
            id = Identifier.fromNamespaceAndPath(RecipeKeeper.MOD_ID, base + "_" + number++);
        }
        return id;
    }
}
