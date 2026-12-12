package com.techmonkey.recipekeeper;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A recipe being edited in the editor screen. */
public final class RecipeDraft {
    public enum Mode {
        SHAPED("Crafting table", "Items must be placed in this exact pattern.", Items.CRAFTING_TABLE, "minecraft:crafting_shaped", 0),
        SHAPELESS("Crafting table, any order", "Items can go anywhere in the grid.", Items.CRAFTER, "minecraft:crafting_shapeless", 0),
        SMELTING("Furnace", "One ingredient, cooked in a furnace.", Items.FURNACE, "minecraft:smelting", 200),
        BLASTING("Blast furnace", "One ingredient, cooked in a blast furnace.", Items.BLAST_FURNACE, "minecraft:blasting", 100),
        SMOKING("Smoker", "One ingredient, cooked in a smoker.", Items.SMOKER, "minecraft:smoking", 100),
        CAMPFIRE("Campfire", "One ingredient, cooked on a campfire.", Items.CAMPFIRE, "minecraft:campfire_cooking", 600),
        STONECUTTING("Stonecutter", "One ingredient, cut in a stonecutter.", Items.STONECUTTER, "minecraft:stonecutting", 0);

        public final String label;
        public final String hint;
        public final Item icon;
        public final String recipeType;
        public final int defaultCookTime;

        Mode(String label, String hint, Item icon, String recipeType, int defaultCookTime) {
            this.label = label;
            this.hint = hint;
            this.icon = icon;
            this.recipeType = recipeType;
            this.defaultCookTime = defaultCookTime;
        }

        public boolean usesGrid() {
            return this == SHAPED || this == SHAPELESS;
        }

        public boolean isCooking() {
            return defaultCookTime > 0;
        }

        public static Mode fromRecipeType(String type) {
            for (Mode mode : values()) {
                if (mode.recipeType.equals(type)) {
                    return mode;
                }
            }
            return null;
        }
    }

    public Mode mode = Mode.SHAPED;
    public final Choice[] grid = new Choice[9];
    public ItemStack result = ItemStack.EMPTY;
    public int cookTime = Mode.SMELTING.defaultCookTime;
    public double experience = 0.1;
    /** The recipe being changed, or null for a brand new recipe. */
    public Identifier recipeId;
    /** Recipe book category from the original file, kept so the recipe stays in the same tab. */
    public String category;

    /** Grid index of the single ingredient used by furnace-style and stonecutter recipes. */
    public static final int CENTER = 4;

    public Choice singleIngredient() {
        if (grid[CENTER] != null) {
            return grid[CENTER];
        }
        for (Choice choice : grid) {
            if (choice != null) {
                return choice;
            }
        }
        return null;
    }

    public boolean hasAnyIngredient() {
        for (Choice choice : grid) {
            if (choice != null) {
                return true;
            }
        }
        return false;
    }
}
