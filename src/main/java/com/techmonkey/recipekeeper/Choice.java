package com.techmonkey.recipekeeper;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * One ingredient slot: either one exact item, or any item in a tag (like "any plank").
 * {@code shownItem} is the item displayed in the editor; for a tag it is the item the tag was picked from.
 */
public record Choice(Item shownItem, Identifier tag) {
    public static Choice of(Item item) {
        return new Choice(item, null);
    }

    public boolean isTag() {
        return tag != null;
    }

    /** The ingredient as written in a recipe file: "minecraft:stick" or "#minecraft:planks". */
    public String toRecipeString() {
        return isTag() ? "#" + tag : BuiltInRegistries.ITEM.getKey(shownItem).toString();
    }

    /** Reads "minecraft:stick" or "#minecraft:planks". Returns null if the item or tag does not exist. */
    public static Choice parse(String text) {
        if (text.startsWith("#")) {
            Identifier tagId = Identifier.tryParse(text.substring(1));
            if (tagId == null) {
                return null;
            }
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
            Item first = BuiltInRegistries.ITEM.get(tagKey)
                    .flatMap(set -> set.stream().findFirst())
                    .map(Holder::value)
                    .orElse(Items.BARRIER);
            return new Choice(first, tagId);
        }
        Identifier itemId = Identifier.tryParse(text);
        if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) {
            return null;
        }
        return of(BuiltInRegistries.ITEM.getValue(itemId));
    }

    /** The tags the shown item belongs to, sorted by name, for cycling with right-click. */
    public List<Identifier> tagsOfShownItem() {
        return shownItem.builtInRegistryHolder().tags()
                .map(TagKey::location)
                .sorted((a, b) -> a.toString().compareTo(b.toString()))
                .toList();
    }

    /** Right-click: exact item, then each of its tags in turn, then back to the exact item. */
    public Choice nextTagChoice() {
        List<Identifier> tags = tagsOfShownItem();
        if (tags.isEmpty()) {
            return this;
        }
        if (!isTag()) {
            return new Choice(shownItem, tags.get(0));
        }
        int index = tags.indexOf(tag);
        if (index < 0 || index + 1 >= tags.size()) {
            return of(shownItem);
        }
        return new Choice(shownItem, tags.get(index + 1));
    }

    /** How many items the tag covers, shown in the tooltip. */
    public int tagSize() {
        if (!isTag()) {
            return 1;
        }
        return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, tag)).map(HolderSet::size).orElse(0);
    }
}
