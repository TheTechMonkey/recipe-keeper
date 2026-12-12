package com.techmonkey.recipekeeper;

import com.google.gson.JsonObject;
import java.io.IOException;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The recipe editor: a six-row chest screen that only shows copies of items. Nothing placed in it is
 * taken from the player, and nothing can be taken out of it.
 */
public final class EditorMenu extends ChestMenu {
    private static final int SIZE = 54;
    private static final int INFO_SLOT = 4;
    private static final int ARROW_SLOT = 23;
    private static final int RESULT_SLOT = 25;
    private static final int MODE_SLOT = 37;
    private static final int COOK_TIME_SLOT = 39;
    private static final int EXPERIENCE_SLOT = 41;
    private static final int HELP_SLOT = 43;
    private static final int CANCEL_SLOT = 45;
    private static final int DISABLE_SLOT = 47;
    private static final int RESTORE_SLOT = 49;
    private static final int SAVE_SLOT = 53;

    private final SimpleContainer display;
    private final RecipeDraft draft;
    private final ServerPlayer player;
    private String problem;
    private boolean confirmingDisable;
    private boolean confirmingRestore;

    private EditorMenu(int containerId, Inventory inventory, SimpleContainer display, RecipeDraft draft, ServerPlayer player) {
        super(MenuType.GENERIC_9x6, containerId, inventory, display, 6);
        this.display = display;
        this.draft = draft;
        this.player = player;
        redraw();
    }

    public static void open(ServerPlayer player, RecipeDraft draft) {
        String title = draft.recipeId == null ? "New recipe" : "Edit recipe: " + draft.recipeId.getPath();
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, menuPlayer) -> new EditorMenu(containerId, inventory, new SimpleContainer(SIZE), draft, player),
                Component.literal(title)));
    }

    private static int slotForGrid(int gridIndex) {
        return 10 + (gridIndex / 3) * 9 + gridIndex % 3;
    }

    private static int gridForSlot(int slot) {
        for (int index = 0; index < 9; index++) {
            if (slotForGrid(index) == slot) {
                return index;
            }
        }
        return -1;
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
                handleClick(slot, button, input == ContainerInput.QUICK_MOVE);
            }
            sendAllDataToRemote();
            return;
        }
        if (input == ContainerInput.QUICK_MOVE && slot >= SIZE) {
            // Shift-click in your own inventory: copy that item into the first empty grid spot.
            ItemStack stack = getSlot(slot).getItem();
            if (!stack.isEmpty()) {
                addToFirstEmpty(stack);
            }
            sendAllDataToRemote();
            return;
        }
        if (input == ContainerInput.PICKUP_ALL || input == ContainerInput.QUICK_CRAFT) {
            // Collecting or dragging could reach the display copies, so don't allow it here.
            sendAllDataToRemote();
            return;
        }
        super.clicked(slot, button, input, clicker);
    }

    private void handleClick(int slot, int button, boolean shift) {
        boolean rightClick = button == 1;
        ItemStack carried = getCarried();
        problem = null;
        if (slot != DISABLE_SLOT) {
            confirmingDisable = false;
        }
        if (slot != RESTORE_SLOT) {
            confirmingRestore = false;
        }
        int gridIndex = gridForSlot(slot);
        if (gridIndex >= 0) {
            if (!draft.mode.usesGrid() && gridIndex != RecipeDraft.CENTER) {
                return;
            }
            if (!carried.isEmpty()) {
                draft.grid[gridIndex] = Choice.of(carried.getItem());
            } else if (draft.grid[gridIndex] != null) {
                draft.grid[gridIndex] = (rightClick && !shift) ? draft.grid[gridIndex].nextTagChoice() : null;
            }
        } else if (slot == RESULT_SLOT) {
            if (!carried.isEmpty()) {
                draft.result = carried.copyWithCount(Math.max(1, carried.getCount()));
            } else if (!draft.result.isEmpty()) {
                if (shift) {
                    draft.result = ItemStack.EMPTY;
                } else {
                    int count = draft.result.getCount() + (rightClick ? -1 : 1);
                    draft.result.setCount(Math.max(1, Math.min(64, count)));
                }
            }
        } else if (slot == MODE_SLOT) {
            changeMode(rightClick ? -1 : 1);
        } else if (slot == COOK_TIME_SLOT && draft.mode.isCooking()) {
            if (shift) {
                draft.cookTime = draft.mode.defaultCookTime;
            } else {
                draft.cookTime = Math.max(20, Math.min(6000, draft.cookTime + (rightClick ? -20 : 20)));
            }
        } else if (slot == EXPERIENCE_SLOT && draft.mode.isCooking()) {
            if (shift) {
                draft.experience = 0;
            } else {
                draft.experience = Math.max(0, Math.min(10, Math.round((draft.experience + (rightClick ? -0.1 : 0.1)) * 10) / 10.0));
            }
        } else if (slot == CANCEL_SLOT) {
            player.closeContainer();
            player.sendSystemMessage(Component.literal("Recipe editor closed, nothing was changed.").withStyle(ChatFormatting.GRAY));
            return;
        } else if (slot == SAVE_SLOT) {
            save();
            return;
        } else if (slot == DISABLE_SLOT && draft.recipeId != null) {
            if (!confirmingDisable) {
                confirmingDisable = true;
            } else {
                disable();
                return;
            }
        } else if (slot == RESTORE_SLOT && draft.recipeId != null && EditsPack.hasFile(draft.recipeId)) {
            if (!confirmingRestore) {
                confirmingRestore = true;
            } else {
                restore();
                return;
            }
        }
        redraw();
    }

    private void addToFirstEmpty(ItemStack stack) {
        if (!draft.mode.usesGrid()) {
            draft.grid[RecipeDraft.CENTER] = Choice.of(stack.getItem());
        } else {
            for (int index = 0; index < 9; index++) {
                if (draft.grid[index] == null) {
                    draft.grid[index] = Choice.of(stack.getItem());
                    break;
                }
            }
        }
        redraw();
    }

    private void changeMode(int step) {
        RecipeDraft.Mode[] modes = RecipeDraft.Mode.values();
        RecipeDraft.Mode previous = draft.mode;
        draft.mode = modes[Math.floorMod(previous.ordinal() + step, modes.length)];
        if (!draft.mode.usesGrid() && draft.grid[RecipeDraft.CENTER] == null) {
            draft.grid[RecipeDraft.CENTER] = draft.singleIngredient();
        }
        if (draft.mode.isCooking() && (!previous.isCooking() || draft.cookTime == previous.defaultCookTime)) {
            draft.cookTime = draft.mode.defaultCookTime;
        }
        draft.category = null;
    }

    private void save() {
        if (draft.result.isEmpty()) {
            problem = "Put the item this recipe makes in the result slot first.";
        } else if (draft.mode.usesGrid() ? !draft.hasAnyIngredient() : draft.grid[RecipeDraft.CENTER] == null) {
            problem = draft.mode.usesGrid() ? "Add at least one ingredient to the grid." : "Put the ingredient in the middle slot.";
        }
        if (problem != null) {
            redraw();
            sendAllDataToRemote();
            return;
        }
        MinecraftServer server = player.level().getServer();
        boolean isNew = draft.recipeId == null;
        Identifier id = isNew ? RecipeFiles.newRecipeId(server, draft.result.getItem()) : draft.recipeId;
        JsonObject json = RecipeFiles.toJson(draft);
        try {
            EditsPack.write(id, json);
        } catch (IOException e) {
            RecipeKeeper.LOGGER.error("Recipe Keeper: could not save {}", id, e);
            problem = "Couldn't save the file: " + e.getMessage();
            redraw();
            sendAllDataToRemote();
            return;
        }
        player.closeContainer();
        String itemName = draft.result.getHoverName().getString();
        player.sendSystemMessage(Component.literal("Saving the " + itemName + " recipe...").withStyle(ChatFormatting.GRAY));
        EditsPack.reload(server, () -> {
            boolean loaded = RecipeFiles.isLoaded(server, id);
            if (loaded) {
                player.sendSystemMessage(Component.literal((isNew ? "Added" : "Saved") + " the " + itemName + " recipe. Everyone can use it now.").withStyle(ChatFormatting.GREEN));
            } else {
                player.sendSystemMessage(Component.literal("Saved " + id + ", but the game didn't load it. Check the server log for the reason.").withStyle(ChatFormatting.RED));
            }
        });
    }

    private void disable() {
        MinecraftServer server = player.level().getServer();
        Identifier id = draft.recipeId;
        try {
            if (id.getNamespace().equals(RecipeKeeper.MOD_ID)) {
                // A recipe made in this editor: just delete it.
                EditsPack.delete(id);
            } else {
                EditsPack.write(id, EditsPack.disabledStub());
            }
        } catch (IOException e) {
            problem = "Couldn't change the file: " + e.getMessage();
            redraw();
            sendAllDataToRemote();
            return;
        }
        player.closeContainer();
        EditsPack.reload(server, () -> player.sendSystemMessage(
                Component.literal("Recipe " + id + " is turned off. Bring it back with /editrecipe restore " + id).withStyle(ChatFormatting.YELLOW)));
    }

    private void restore() {
        MinecraftServer server = player.level().getServer();
        Identifier id = draft.recipeId;
        try {
            EditsPack.delete(id);
        } catch (IOException e) {
            problem = "Couldn't remove the file: " + e.getMessage();
            redraw();
            sendAllDataToRemote();
            return;
        }
        player.closeContainer();
        EditsPack.reload(server, () -> player.sendSystemMessage(
                Component.literal("Recipe " + id + " is back to how its mod or Minecraft made it.").withStyle(ChatFormatting.GREEN)));
    }

    private void redraw() {
        ItemStack filler = Icons.button(Items.STAINED_GLASS_PANE.gray(), " ", ChatFormatting.GRAY);
        for (int slot = 0; slot < SIZE; slot++) {
            display.setItem(slot, filler.copy());
        }
        drawInfo();
        drawGrid();
        display.setItem(ARROW_SLOT, Icons.button(Items.ARROW, "makes", ChatFormatting.GRAY));
        drawResult();
        RecipeDraft.Mode mode = draft.mode;
        display.setItem(MODE_SLOT, Icons.button(mode.icon, "Type: " + mode.label, ChatFormatting.AQUA,
                mode.hint, "", "!Left-click: next type", "!Right-click: previous type",
                "~Crafting table, any order, furnace, blast furnace,", "~smoker, campfire, stonecutter"));
        if (mode.isCooking()) {
            display.setItem(COOK_TIME_SLOT, Icons.button(Items.CLOCK, "Cook time: " + formatSeconds(draft.cookTime), ChatFormatting.GOLD,
                    "Normal for this type: " + formatSeconds(mode.defaultCookTime), "", "!Left-click: 1 second longer",
                    "!Right-click: 1 second shorter", "!Shift-click: back to normal"));
            display.setItem(EXPERIENCE_SLOT, Icons.button(Items.EXPERIENCE_BOTTLE, "Experience: " + draft.experience, ChatFormatting.GREEN,
                    "Experience given for each item cooked.", "", "!Left-click: +0.1", "!Right-click: -0.1", "!Shift-click: none"));
        }
        display.setItem(HELP_SLOT, Icons.button(Items.BOOK, "How to use", ChatFormatting.LIGHT_PURPLE,
                "Pick up any item, then click a grid slot", "to use it. Your item is never taken.",
                "Shift-click an item in your inventory to", "drop it into the next empty grid slot.", "",
                "Right-click an ingredient to accept any item", "in one of its tags, like any plank or any wool.", "",
                "Click the result slot with an item to set what", "the recipe makes. Click it empty-handed to change", "how many it makes.", "",
                "Save sends the change to every player right away."));
        display.setItem(CANCEL_SLOT, Icons.button(Items.BARRIER, "Cancel", ChatFormatting.RED, "Close without changing anything."));
        if (draft.recipeId != null) {
            boolean madeHere = draft.recipeId.getNamespace().equals(RecipeKeeper.MOD_ID);
            display.setItem(DISABLE_SLOT, confirmingDisable
                    ? Icons.glint(Icons.button(Items.TNT, "Click again to confirm", ChatFormatting.RED,
                            madeHere ? "This recipe will be deleted." : "Nobody will be able to make it this way anymore."))
                    : Icons.button(Items.TNT, madeHere ? "Delete this recipe" : "Disable this recipe", ChatFormatting.RED,
                            madeHere ? "Removes the recipe you added." : "Turns this recipe off for everyone.",
                            madeHere ? "" : "You can bring it back later.", "~Asks you to click twice."));
            if (EditsPack.hasFile(draft.recipeId) && !madeHere) {
                display.setItem(RESTORE_SLOT, confirmingRestore
                        ? Icons.glint(Icons.button(Items.WATER_BUCKET, "Click again to confirm", ChatFormatting.AQUA, "Your changes to this recipe will be removed."))
                        : Icons.button(Items.WATER_BUCKET, "Restore original", ChatFormatting.AQUA,
                                "Undo your changes and go back to the recipe", "its mod or Minecraft came with.", "~Asks you to click twice."));
            }
        }
        if (problem != null) {
            display.setItem(SAVE_SLOT, Icons.glint(Icons.button(Items.CONCRETE.red(), "Can't save yet", ChatFormatting.RED, problem, "", "!Click to try again")));
        } else {
            display.setItem(SAVE_SLOT, Icons.button(Items.CONCRETE.lime(), "Save", ChatFormatting.GREEN,
                    "Save this recipe and send it", "to every player right away."));
        }
    }

    private void drawInfo() {
        String heading = draft.recipeId == null ? "New recipe" : "Editing " + draft.recipeId;
        String status;
        if (draft.recipeId == null) {
            status = "Saved as a new recipe; existing recipes stay.";
        } else if (draft.recipeId.getNamespace().equals(RecipeKeeper.MOD_ID)) {
            status = "A recipe you added.";
        } else if (EditsPack.hasFile(draft.recipeId)) {
            status = "Already changed by you before.";
        } else {
            status = "Unchanged, as its mod or Minecraft made it.";
        }
        display.setItem(INFO_SLOT, Icons.button(Items.WRITABLE_BOOK, heading, ChatFormatting.WHITE, status));
    }

    private void drawGrid() {
        for (int index = 0; index < 9; index++) {
            int slot = slotForGrid(index);
            if (!draft.mode.usesGrid() && index != RecipeDraft.CENTER) {
                display.setItem(slot, Icons.button(Items.STAINED_GLASS_PANE.black(), "Not used", ChatFormatting.DARK_GRAY,
                        draft.mode.label + " recipes use only the middle slot."));
                continue;
            }
            Choice choice = draft.grid[index];
            if (choice == null) {
                display.setItem(slot, Icons.button(Items.STAINED_GLASS_PANE.lightGray(), "Empty", ChatFormatting.GRAY,
                        "!Click with an item to put it here"));
                continue;
            }
            ItemStack shown = new ItemStack(choice.shownItem());
            String itemName = shown.getHoverName().getString();
            boolean hasTags = !choice.tagsOfShownItem().isEmpty();
            if (choice.isTag()) {
                Icons.glint(Icons.name(shown, "Any of #" + choice.tag(), ChatFormatting.AQUA,
                        choice.tagSize() + " items count, for example " + itemName + ".", "",
                        "!Right-click: next tag", "!Left-click: remove", "!Click with an item: replace"));
            } else {
                Icons.name(shown, itemName, ChatFormatting.WHITE,
                        "Only this exact item counts.", "",
                        hasTags ? "!Right-click: accept any item in one of its tags" : "~This item has no tags",
                        "!Left-click: remove", "!Click with an item: replace");
            }
            display.setItem(slot, shown);
        }
    }

    private void drawResult() {
        if (draft.result.isEmpty()) {
            display.setItem(RESULT_SLOT, Icons.button(Items.STAINED_GLASS_PANE.lightGray(), "Result: empty", ChatFormatting.YELLOW,
                    "!Click with an item to set what this makes"));
            return;
        }
        ItemStack shown = draft.result.copy();
        Icons.name(shown, "Makes " + shown.getCount() + " " + draft.result.getHoverName().getString(), ChatFormatting.GREEN,
                "~" + BuiltInRegistries.ITEM.getKey(shown.getItem()), "",
                "!Left-click: make one more", "!Right-click: make one less", "!Shift-click: clear", "!Click with an item: replace");
        display.setItem(RESULT_SLOT, shown);
    }

    private static String formatSeconds(int ticks) {
        double seconds = ticks / 20.0;
        return (seconds == Math.floor(seconds) ? String.valueOf((int) seconds) : String.valueOf(seconds)) + " seconds";
    }
}
