package com.techmonkey.recipekeeper;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Shown when an item has recipes: pick one to edit, or add a new one. */
public final class ChooserMenu extends ChestMenu {
    private static final int SIZE = 54;
    private static final int LIST_SIZE = 45;
    private static final int CLOSE_SLOT = 45;
    private static final int NEW_SLOT = 49;

    private final ServerPlayer player;
    private final Item item;
    private final List<RecipeFiles.Found> recipes;

    private ChooserMenu(int containerId, Inventory inventory, SimpleContainer display, ServerPlayer player, Item item, List<RecipeFiles.Found> recipes) {
        super(MenuType.GENERIC_9x6, containerId, inventory, display, 6);
        this.player = player;
        this.item = item;
        this.recipes = recipes;
        ItemStack filler = Icons.button(Items.STAINED_GLASS_PANE.gray(), " ", ChatFormatting.GRAY);
        for (int slot = LIST_SIZE; slot < SIZE; slot++) {
            display.setItem(slot, filler.copy());
        }
        for (int index = 0; index < Math.min(LIST_SIZE, recipes.size()); index++) {
            display.setItem(index, iconFor(recipes.get(index)));
        }
        display.setItem(CLOSE_SLOT, Icons.button(Items.BARRIER, "Close", ChatFormatting.RED));
        String itemName = new ItemStack(item).getHoverName().getString();
        display.setItem(NEW_SLOT, Icons.button(Items.CONCRETE.lime(), "Add a new " + itemName + " recipe", ChatFormatting.GREEN,
                "The recipes above stay as they are."));
    }

    public static void open(ServerPlayer player, Item item, List<RecipeFiles.Found> recipes) {
        String itemName = new ItemStack(item).getHoverName().getString();
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, menuPlayer) -> new ChooserMenu(containerId, inventory, new SimpleContainer(SIZE), player, item, recipes),
                Component.literal("Recipes for " + itemName + " (pick one)")));
    }

    private static ItemStack iconFor(RecipeFiles.Found found) {
        RecipeDraft.Mode mode = found.mode();
        boolean changed = EditsPack.hasFile(found.id());
        String changedLine = found.id().getNamespace().equals(RecipeKeeper.MOD_ID) ? "A recipe you added."
                : changed ? "You changed this recipe." : "As its mod or Minecraft made it.";
        if (mode == null) {
            return Icons.button(Items.STRUCTURE_VOID, found.id().toString(), ChatFormatting.GRAY,
                    "Type: " + RecipeFiles.typeOf(found.json()), changedLine, "",
                    "~This type can't be edited here.", "!Click to open it anyway to disable it");
        }
        ItemStack icon = Icons.button(mode.icon, found.id().toString(), ChatFormatting.WHITE,
                "Type: " + mode.label, changedLine, "", "!Click to edit");
        return changed ? Icons.glint(icon) : icon;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player clicker) {
        if (slot >= 0 && slot < SIZE) {
            if (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE) {
                choose(slot);
            }
            sendAllDataToRemote();
            return;
        }
        if (input == ContainerInput.PICKUP_ALL || input == ContainerInput.QUICK_CRAFT || input == ContainerInput.QUICK_MOVE) {
            sendAllDataToRemote();
            return;
        }
        super.clicked(slot, button, input, clicker);
    }

    private void choose(int slot) {
        if (slot == CLOSE_SLOT) {
            player.closeContainer();
            return;
        }
        if (slot == NEW_SLOT) {
            RecipeDraft draft = new RecipeDraft();
            draft.result = new ItemStack(item);
            player.level().getServer().execute(() -> EditorMenu.open(player, draft));
            return;
        }
        if (slot < recipes.size()) {
            RecipeFiles.Found found = recipes.get(slot);
            player.level().getServer().execute(() -> EditRecipeCommand.openRecipe(player, found.id()));
        }
    }
}
