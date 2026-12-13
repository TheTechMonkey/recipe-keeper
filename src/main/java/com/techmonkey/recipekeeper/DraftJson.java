package com.techmonkey.recipekeeper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Turns an editor draft into JSON and back, for sending between the screen and the server. */
public final class DraftJson {
    private DraftJson() {
    }

    public static JsonObject write(RecipeDraft draft) {
        JsonObject json = new JsonObject();
        if (draft.recipeId != null) {
            json.addProperty("id", draft.recipeId.toString());
        }
        json.addProperty("mode", draft.mode.name());
        JsonArray grid = new JsonArray();
        for (Choice choice : draft.grid) {
            if (choice == null) {
                grid.add(JsonNull.INSTANCE);
            } else {
                JsonObject slot = new JsonObject();
                slot.addProperty("value", choice.toRecipeString());
                slot.addProperty("shown", BuiltInRegistries.ITEM.getKey(choice.shownItem()).toString());
                grid.add(slot);
            }
        }
        json.add("grid", grid);
        if (!draft.result.isEmpty()) {
            json.addProperty("result", BuiltInRegistries.ITEM.getKey(draft.result.getItem()).toString());
            json.addProperty("count", draft.result.getCount());
        }
        json.addProperty("cookTime", draft.cookTime);
        json.addProperty("xp", draft.experience);
        if (draft.category != null) {
            json.addProperty("category", draft.category);
        }
        return json;
    }

    /** Reads a draft. Throws IllegalArgumentException with a readable reason if something is wrong. */
    public static RecipeDraft read(JsonObject json) {
        RecipeDraft draft = new RecipeDraft();
        if (json.has("id")) {
            draft.recipeId = Identifier.tryParse(json.get("id").getAsString());
        }
        try {
            draft.mode = RecipeDraft.Mode.valueOf(json.get("mode").getAsString());
        } catch (Exception e) {
            throw new IllegalArgumentException("unknown recipe type");
        }
        JsonArray grid = json.getAsJsonArray("grid");
        for (int index = 0; grid != null && index < Math.min(9, grid.size()); index++) {
            JsonElement element = grid.get(index);
            if (element == null || element.isJsonNull()) {
                continue;
            }
            JsonObject slot = element.getAsJsonObject();
            Choice parsed = Choice.parse(slot.get("value").getAsString());
            if (parsed == null) {
                throw new IllegalArgumentException("no item or tag called " + slot.get("value").getAsString());
            }
            if (parsed.isTag() && slot.has("shown")) {
                Item shown = itemOrNull(slot.get("shown").getAsString());
                if (shown != null) {
                    parsed = new Choice(shown, parsed.tag());
                }
            }
            draft.grid[index] = parsed;
        }
        if (json.has("result")) {
            Item result = itemOrNull(json.get("result").getAsString());
            if (result == null) {
                throw new IllegalArgumentException("no item called " + json.get("result").getAsString());
            }
            int count = json.has("count") ? json.get("count").getAsInt() : 1;
            draft.result = new ItemStack(result, Math.max(1, Math.min(64, count)));
        }
        if (json.has("cookTime")) {
            draft.cookTime = Math.max(1, Math.min(72000, json.get("cookTime").getAsInt()));
        }
        if (json.has("xp")) {
            draft.experience = Math.max(0, Math.min(1000, json.get("xp").getAsDouble()));
        }
        if (json.has("category")) {
            draft.category = json.get("category").getAsString();
        }
        return draft;
    }

    public static Item itemOrNull(String text) {
        Identifier id = Identifier.tryParse(text);
        return id != null && BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.getValue(id) : null;
    }
}
