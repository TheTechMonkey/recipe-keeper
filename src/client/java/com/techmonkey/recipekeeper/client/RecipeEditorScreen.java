package com.techmonkey.recipekeeper.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.techmonkey.recipekeeper.Choice;
import com.techmonkey.recipekeeper.DraftJson;
import com.techmonkey.recipekeeper.RecipeDraft;
import com.techmonkey.recipekeeper.net.EditorPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * The recipe editor. Pick a slot, then fill it by clicking an item in your inventory below, dragging
 * an item from JEI, or typing an id or #tag. Save sends it to the server.
 */
public final class RecipeEditorScreen extends Screen {
    private static final int WIDTH = 236;
    private static final int HEIGHT = 262;
    private static final int SLOT = 18;
    private static final int GRID_X = 30;
    private static final int GRID_Y = 66;
    private static final int RESULT_X = 140;
    private static final int RESULT_Y = 84;
    private static final int RESULT_INDEX = 9;
    private static final int INVENTORY_X = 37;
    private static final int INVENTORY_Y = 156;

    private static final int PANEL = 0xFFC6C6C6;
    private static final int PANEL_LIGHT = 0xFFFFFFFF;
    private static final int PANEL_DARK = 0xFF555555;
    private static final int SLOT_BACK = 0xFF8B8B8B;
    private static final int SELECTED = 0xFF3CB043;
    private static final int TEXT = 0xFF404040;

    /** One recipe the server sent: either an editable draft or a reason it can't be edited. */
    private record Entry(Identifier id, String status, RecipeDraft draft, String problem) {
    }

    private final Item item;
    private final List<Entry> entries = new ArrayList<>();
    /** Index into entries, or -1 while making a new recipe. */
    private int current;
    private RecipeDraft draft;
    private int selectedSlot = 0;
    private String statusText = "";
    private boolean statusOk = true;
    private boolean confirmDisable;
    private boolean confirmRestore;

    private int left;
    private int top;
    private Button typeButton;
    private EditBox valueBox;
    private EditBox timeBox;
    private EditBox xpBox;
    private Button disableButton;
    private Button restoreButton;

    private RecipeEditorScreen(Item item, List<Entry> entries, int select) {
        super(Component.literal("Recipe Keeper"));
        this.item = item;
        this.entries.addAll(entries);
        selectEntry(select);
    }

    /** Builds the screen from the server's "open" packet. */
    public static void openFromServer(String data) {
        JsonObject json = JsonParser.parseString(data).getAsJsonObject();
        Item item = json.has("item") ? DraftJson.itemOrNull(json.get("item").getAsString()) : null;
        List<Entry> entries = new ArrayList<>();
        JsonArray recipes = json.getAsJsonArray("recipes");
        for (JsonElement element : recipes) {
            JsonObject entry = element.getAsJsonObject();
            Identifier id = Identifier.tryParse(entry.get("id").getAsString());
            String status = entry.has("status") ? entry.get("status").getAsString() : "original";
            RecipeDraft draft = null;
            String problem = entry.has("problem") ? entry.get("problem").getAsString() : null;
            if (entry.has("draft")) {
                try {
                    draft = DraftJson.read(entry.getAsJsonObject("draft"));
                } catch (IllegalArgumentException e) {
                    problem = e.getMessage();
                }
            }
            entries.add(new Entry(id, status, draft, problem));
        }
        int select = json.has("select") ? json.get("select").getAsInt() : -1;
        Minecraft minecraft = Minecraft.getInstance();
        RecipeEditorScreen screen = new RecipeEditorScreen(item, entries, select);
        if (minecraft.gui.screen() instanceof RecipeEditorScreen open) {
            screen.statusText = open.statusText;
            screen.statusOk = open.statusOk;
        }
        minecraft.gui.setScreen(screen);
    }

    /** A status line from the server, shown at the bottom if the editor is still open. */
    public static void showStatus(String message, boolean ok) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof RecipeEditorScreen screen) {
            screen.setStatus(message, ok);
        } else if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(Component.literal(message));
        }
    }

    private void selectEntry(int index) {
        confirmDisable = false;
        confirmRestore = false;
        if (index < 0 || index >= entries.size()) {
            current = -1;
            draft = new RecipeDraft();
            if (item != null) {
                draft.result = new ItemStack(item);
            }
        } else {
            current = index;
            Entry entry = entries.get(index);
            draft = entry.draft() != null ? copy(entry.draft()) : null;
        }
        selectedSlot = draft != null && !draft.mode.usesGrid() ? RecipeDraft.CENTER : 0;
    }

    private static RecipeDraft copy(RecipeDraft source) {
        return DraftJson.read(DraftJson.write(source));
    }

    // ---------------------------------------------------------------- layout and widgets

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = Math.max(4, (height - HEIGHT) / 2);
        Entry entry = current >= 0 ? entries.get(current) : null;

        addRenderableWidget(Button.builder(Component.literal("<"), b -> step(-1))
                .bounds(left + 6, top + 18, 16, 16).tooltip(Tooltip.create(Component.literal("Previous recipe for this item"))).build())
                .active = entries.size() > 1 || (current < 0 && !entries.isEmpty());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> step(1))
                .bounds(left + 172, top + 18, 16, 16).tooltip(Tooltip.create(Component.literal("Next recipe for this item"))).build())
                .active = entries.size() > 1 || (current < 0 && !entries.isEmpty());
        addRenderableWidget(Button.builder(Component.literal("+ New"), b -> {
                    selectEntry(-1);
                    setStatus("New recipe. The others for this item stay as they are.", true);
                    rebuildWidgets();
                })
                .bounds(left + 192, top + 18, 38, 16).tooltip(Tooltip.create(Component.literal("Add another recipe that makes this item"))).build());

        if (draft != null) {
            typeButton = addRenderableWidget(Button.builder(Component.literal("Type: " + draft.mode.label), b -> changeMode(1))
                    .bounds(left + 6, top + 40, 150, 18)
                    .tooltip(Tooltip.create(Component.literal(draft.mode.hint + "\nClick: next type. Right-click: previous type."))).build());

            int valueY = top + 132;
            valueBox = new EditBox(font, left + 6, valueY, 140, 16, Component.literal("Item id or #tag"));
            valueBox.setMaxLength(256);
            valueBox.setHint(Component.literal("item id or #tag"));
            valueBox.setValue(slotText(selectedSlot));
            addRenderableWidget(valueBox);
            addRenderableWidget(Button.builder(Component.literal("Set"), b -> applyValue())
                    .bounds(left + 150, valueY - 1, 38, 18)
                    .tooltip(Tooltip.create(Component.literal("Put this item or #tag in the selected slot (or press Enter)."))).build());
            addRenderableWidget(Button.builder(Component.literal("Clear"), b -> clearSlot(selectedSlot))
                    .bounds(left + 192, valueY - 1, 38, 18)
                    .tooltip(Tooltip.create(Component.literal("Empty the selected slot."))).build());

            addRenderableWidget(Button.builder(Component.literal("-"), b -> changeCount(-1))
                    .bounds(left + RESULT_X - 2, top + RESULT_Y + 26, 14, 14).tooltip(Tooltip.create(Component.literal("Make one less"))).build());
            addRenderableWidget(Button.builder(Component.literal("+"), b -> changeCount(1))
                    .bounds(left + RESULT_X + 14, top + RESULT_Y + 26, 14, 14).tooltip(Tooltip.create(Component.literal("Make one more"))).build());

            if (draft.mode.isCooking()) {
                timeBox = new EditBox(font, left + 192, top + 72, 38, 14, Component.literal("Seconds"));
                timeBox.setValue(formatNumber(draft.cookTime / 20.0));
                timeBox.setResponder(text -> {
                    Double seconds = parse(text);
                    if (seconds != null && seconds > 0) {
                        draft.cookTime = (int) Math.round(seconds * 20);
                    }
                });
                addRenderableWidget(timeBox);
                xpBox = new EditBox(font, left + 192, top + 100, 38, 14, Component.literal("Experience"));
                xpBox.setValue(formatNumber(draft.experience));
                xpBox.setResponder(text -> {
                    Double xp = parse(text);
                    if (xp != null && xp >= 0) {
                        draft.experience = xp;
                    }
                });
                addRenderableWidget(xpBox);
            } else {
                timeBox = null;
                xpBox = null;
            }
        } else {
            typeButton = null;
            valueBox = null;
        }

        int buttonY = top + HEIGHT - 38;
        Button save = addRenderableWidget(Button.builder(Component.literal("Save"), b -> save())
                .bounds(left + 6, buttonY, 52, 20)
                .tooltip(Tooltip.create(Component.literal("Save and send this recipe to every player right away."))).build());
        save.active = draft != null;
        boolean madeHere = entry != null && "added".equals(entry.status());
        disableButton = addRenderableWidget(Button.builder(Component.literal(confirmDisable ? "Sure?" : madeHere ? "Delete" : "Disable"), b -> disable())
                .bounds(left + 62, buttonY, 52, 20)
                .tooltip(Tooltip.create(Component.literal(madeHere ? "Delete this recipe you added. Click twice." : "Turn this recipe off for everyone. Click twice."))).build());
        disableButton.active = entry != null;
        restoreButton = addRenderableWidget(Button.builder(Component.literal(confirmRestore ? "Sure?" : "Restore"), b -> restore())
                .bounds(left + 118, buttonY, 52, 20)
                .tooltip(Tooltip.create(Component.literal("Undo your changes and go back to the original recipe. Click twice."))).build());
        restoreButton.active = entry != null && "changed".equals(entry.status());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(left + 174, buttonY, 56, 20).build());
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.fill(left, top, left + WIDTH, top + HEIGHT, PANEL);
        g.fill(left, top, left + WIDTH, top + 1, PANEL_LIGHT);
        g.fill(left, top, left + 1, top + HEIGHT, PANEL_LIGHT);
        g.fill(left, top + HEIGHT - 1, left + WIDTH, top + HEIGHT, PANEL_DARK);
        g.fill(left + WIDTH - 1, top, left + WIDTH, top + HEIGHT, PANEL_DARK);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        String itemName = item != null ? new ItemStack(item).getHoverName().getString() : "New recipe";
        g.text(font, "Recipe Keeper: " + itemName, left + 6, top + 6, TEXT, false);

        String which;
        Entry entry = current >= 0 ? entries.get(current) : null;
        if (entry == null) {
            which = "New recipe";
        } else {
            which = (current + 1) + "/" + entries.size() + "  " + entry.id();
        }
        g.text(font, font.plainSubstrByWidth(which, 144), left + 26, top + 22, TEXT, false);
        if (entry != null) {
            String label = switch (entry.status()) {
                case "added" -> "Added by you";
                case "changed" -> "Changed by you";
                default -> "Original";
            };
            g.text(font, label, left + 160, top + 45, "original".equals(entry.status()) ? 0xFF707070 : 0xFF2A7D2A, false);
        }

        if (draft == null) {
            g.textWithWordWrap(font, Component.literal("This recipe can't be edited here: " + entry.problem()
                    + ". You can still turn it off with Disable."), left + 10, top + 70, WIDTH - 20, TEXT, false);
        } else {
            drawRecipe(g, mouseX, mouseY);
        }

        g.text(font, "Inventory: click an item to put it in the selected slot", left + 6, top + INVENTORY_Y - 11, 0xFF707070, false);
        drawInventory(g, mouseX, mouseY);

        if (!statusText.isEmpty()) {
            g.text(font, font.plainSubstrByWidth(statusText, WIDTH - 12), left + 6, top + HEIGHT - 13,
                    statusOk ? 0xFF2A7D2A : 0xFFB02020, false);
        }
    }

    private void drawRecipe(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (int index = 0; index < 9; index++) {
            if (!isSlotUsed(index)) {
                continue;
            }
            int x = left + GRID_X + (index % 3) * SLOT;
            int y = top + GRID_Y + (index / 3) * SLOT;
            drawSlot(g, x, y, index == selectedSlot);
            Choice choice = draft.grid[index];
            if (choice != null) {
                g.item(new ItemStack(choice.shownItem()), x + 1, y + 1);
                if (choice.isTag()) {
                    g.text(font, "#", x + 12, y + 1, 0xFF55FFFF, true);
                }
            }
            if (inside(mouseX, mouseY, x, y, SLOT)) {
                g.setComponentTooltipForNextFrame(font, slotTooltip(index), mouseX, mouseY);
            }
        }
        // Arrow from the grid to the result.
        int arrowX = left + 96;
        int arrowY = top + RESULT_Y + 4;
        g.fill(arrowX, arrowY + 3, arrowX + 26, arrowY + 6, 0xFF8B8B8B);
        for (int step = 0; step < 6; step++) {
            g.fill(arrowX + 26 + step, arrowY + step - 1, arrowX + 27 + step, arrowY + 10 - step, 0xFF8B8B8B);
        }

        int resultX = left + RESULT_X - 4;
        int resultY = top + RESULT_Y - 4;
        drawBigSlot(g, resultX, resultY, selectedSlot == RESULT_INDEX);
        if (!draft.result.isEmpty()) {
            g.item(draft.result, resultX + 5, resultY + 5);
            g.itemDecorations(font, draft.result, resultX + 5, resultY + 5);
        }
        if (inside(mouseX, mouseY, resultX, resultY, 26)) {
            List<Component> lines = new ArrayList<>();
            if (draft.result.isEmpty()) {
                lines.add(Component.literal("Result: empty"));
            } else {
                lines.add(Component.literal("Makes " + draft.result.getCount() + " " + draft.result.getHoverName().getString()));
                lines.add(Component.literal(BuiltInRegistries.ITEM.getKey(draft.result.getItem()).toString()).withStyle(s -> s.withColor(0x808080)));
            }
            lines.add(Component.literal("Click to select, then pick the item. Scroll to change the count.").withStyle(s -> s.withColor(0xAAAAAA)));
            g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
        if (draft.mode.isCooking()) {
            g.text(font, "Seconds", left + 192, top + 62, TEXT, false);
            g.text(font, "XP", left + 192, top + 90, TEXT, false);
        }
        if (!draft.mode.usesGrid()) {
            g.text(font, "Ingredient", left + GRID_X - 4, top + GRID_Y + SLOT * 2 + 4, 0xFF707070, false);
        }
    }

    private void drawInventory(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (minecraft.player == null) {
            return;
        }
        for (int index = 0; index < 36; index++) {
            int[] pos = inventoryPos(index);
            drawSlot(g, pos[0], pos[1], false);
            ItemStack stack = minecraft.player.getInventory().getItem(index);
            if (!stack.isEmpty()) {
                g.item(stack, pos[0] + 1, pos[1] + 1);
                if (inside(mouseX, mouseY, pos[0], pos[1], SLOT)) {
                    g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
                }
            }
        }
    }

    /** Hotbar on the bottom row like the normal inventory. */
    private int[] inventoryPos(int index) {
        int row = index < 9 ? 3 : (index - 9) / 9;
        int column = index % 9;
        int y = top + INVENTORY_Y + row * SLOT + (index < 9 ? 4 : 0);
        return new int[] {left + INVENTORY_X + column * SLOT, y};
    }

    private void drawSlot(GuiGraphicsExtractor g, int x, int y, boolean selected) {
        g.fill(x, y, x + SLOT, y + SLOT, selected ? SELECTED : PANEL_DARK);
        g.fill(x + 1, y + 1, x + SLOT, y + SLOT, PANEL_LIGHT);
        g.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, SLOT_BACK);
        if (selected) {
            g.outline(x, y, SLOT, SLOT, SELECTED);
        }
    }

    private void drawBigSlot(GuiGraphicsExtractor g, int x, int y, boolean selected) {
        g.fill(x, y, x + 26, y + 26, selected ? SELECTED : PANEL_DARK);
        g.fill(x + 1, y + 1, x + 26, y + 26, PANEL_LIGHT);
        g.fill(x + 1, y + 1, x + 25, y + 25, SLOT_BACK);
        if (selected) {
            g.outline(x, y, 26, 26, SELECTED);
        }
    }

    private List<Component> slotTooltip(int index) {
        List<Component> lines = new ArrayList<>();
        Choice choice = draft.grid[index];
        if (choice == null) {
            lines.add(Component.literal("Empty"));
        } else if (choice.isTag()) {
            lines.add(Component.literal("Any of #" + choice.tag()).withStyle(s -> s.withColor(0x55FFFF)));
            lines.add(Component.literal(choice.tagSize() + " items, for example " + new ItemStack(choice.shownItem()).getHoverName().getString()));
        } else {
            lines.add(new ItemStack(choice.shownItem()).getHoverName());
            lines.add(Component.literal(BuiltInRegistries.ITEM.getKey(choice.shownItem()).toString()).withStyle(s -> s.withColor(0x808080)));
        }
        lines.add(Component.literal("Click: select. Right-click: use a tag instead. Shift-click: clear.").withStyle(s -> s.withColor(0xAAAAAA)));
        return lines;
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (draft != null && event.button() == 1 && typeButton != null && typeButton.isMouseOver(mouseX, mouseY)) {
            changeMode(-1);
            return true;
        }
        if (draft != null) {
            for (int index = 0; index < 9; index++) {
                if (!isSlotUsed(index)) {
                    continue;
                }
                int x = left + GRID_X + (index % 3) * SLOT;
                int y = top + GRID_Y + (index / 3) * SLOT;
                if (inside(mouseX, mouseY, x, y, SLOT)) {
                    if (event.hasShiftDown() || event.button() == 2) {
                        clearSlot(index);
                    } else if (event.button() == 1) {
                        selectSlot(index);
                        if (draft.grid[index] != null) {
                            draft.grid[index] = draft.grid[index].nextTagChoice();
                            valueBox.setValue(slotText(index));
                        }
                    } else {
                        selectSlot(index);
                    }
                    return true;
                }
            }
            if (inside(mouseX, mouseY, left + RESULT_X - 4, top + RESULT_Y - 4, 26)) {
                if (event.hasShiftDown()) {
                    clearSlot(RESULT_INDEX);
                } else {
                    selectSlot(RESULT_INDEX);
                }
                return true;
            }
            if (minecraft.player != null) {
                for (int index = 0; index < 36; index++) {
                    int[] pos = inventoryPos(index);
                    if (inside(mouseX, mouseY, pos[0], pos[1], SLOT)) {
                        ItemStack stack = minecraft.player.getInventory().getItem(index);
                        if (!stack.isEmpty()) {
                            place(stack);
                        }
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (draft != null && inside(mouseX, mouseY, left + RESULT_X - 4, top + RESULT_Y - 4, 26)) {
            changeCount(scrollY > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (valueBox != null && valueBox.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            applyValue();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------- editing

    private boolean isSlotUsed(int index) {
        return draft.mode.usesGrid() || index == RecipeDraft.CENTER;
    }

    private void selectSlot(int index) {
        selectedSlot = index;
        if (valueBox != null) {
            valueBox.setValue(slotText(index));
        }
    }

    private String slotText(int index) {
        if (draft == null) {
            return "";
        }
        if (index == RESULT_INDEX) {
            return draft.result.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(draft.result.getItem()).toString();
        }
        Choice choice = draft.grid[index];
        return choice == null ? "" : choice.toRecipeString();
    }

    /** Puts an item (from the inventory or JEI) into the selected slot, then moves to the next empty one. */
    public void place(ItemStack stack) {
        if (draft == null || stack.isEmpty()) {
            return;
        }
        if (selectedSlot == RESULT_INDEX) {
            int count = draft.result.isEmpty() || draft.result.getItem() != stack.getItem() ? 1 : draft.result.getCount();
            draft.result = new ItemStack(stack.getItem(), count);
            valueBox.setValue(slotText(RESULT_INDEX));
            return;
        }
        draft.grid[selectedSlot] = Choice.of(stack.getItem());
        if (draft.mode.usesGrid()) {
            for (int step = 1; step <= 9; step++) {
                int next = (selectedSlot + step) % 9;
                if (draft.grid[next] == null) {
                    selectSlot(next);
                    return;
                }
            }
        }
        valueBox.setValue(slotText(selectedSlot));
    }

    /** JEI drag and drop onto a specific slot. */
    public void placeAt(int index, ItemStack stack) {
        if (draft == null) {
            return;
        }
        selectSlot(index);
        place(stack);
    }

    private void applyValue() {
        if (draft == null) {
            return;
        }
        String text = valueBox.getValue().trim();
        if (text.isEmpty()) {
            clearSlot(selectedSlot);
            return;
        }
        if (selectedSlot == RESULT_INDEX) {
            Item result = DraftJson.itemOrNull(text);
            if (result == null || text.startsWith("#")) {
                setStatus("The result has to be one item, like minecraft:stick.", false);
                return;
            }
            draft.result = new ItemStack(result, draft.result.isEmpty() ? 1 : draft.result.getCount());
            setStatus("Result set.", true);
            return;
        }
        Choice choice = Choice.parse(text);
        if (choice == null) {
            setStatus("No item or tag called " + text + ".", false);
            return;
        }
        draft.grid[selectedSlot] = choice;
        setStatus("Slot set to " + choice.toRecipeString() + ".", true);
    }

    private void clearSlot(int index) {
        if (draft == null) {
            return;
        }
        if (index == RESULT_INDEX) {
            draft.result = ItemStack.EMPTY;
        } else {
            draft.grid[index] = null;
        }
        selectSlot(index);
    }

    private void changeCount(int change) {
        if (draft == null || draft.result.isEmpty()) {
            return;
        }
        draft.result.setCount(Math.max(1, Math.min(64, draft.result.getCount() + change)));
    }

    private void changeMode(int step) {
        RecipeDraft.Mode[] modes = RecipeDraft.Mode.values();
        RecipeDraft.Mode previous = draft.mode;
        draft.mode = modes[Math.floorMod(previous.ordinal() + step, modes.length)];
        if (!draft.mode.usesGrid()) {
            if (draft.grid[RecipeDraft.CENTER] == null) {
                draft.grid[RecipeDraft.CENTER] = draft.singleIngredient();
            }
            selectedSlot = selectedSlot == RESULT_INDEX ? RESULT_INDEX : RecipeDraft.CENTER;
        }
        if (draft.mode.isCooking() && (!previous.isCooking() || draft.cookTime == previous.defaultCookTime)) {
            draft.cookTime = draft.mode.defaultCookTime;
        }
        draft.category = null;
        rebuildWidgets();
    }

    private void step(int direction) {
        if (entries.isEmpty()) {
            return;
        }
        int next = current < 0 ? (direction > 0 ? 0 : entries.size() - 1) : Math.floorMod(current + direction, entries.size());
        selectEntry(next);
        statusText = "";
        rebuildWidgets();
    }

    private void save() {
        if (draft == null) {
            return;
        }
        if (draft.result.isEmpty()) {
            setStatus("Pick the item this recipe makes: select the big slot, then an item.", false);
            return;
        }
        if (!draft.hasAnyIngredient()) {
            setStatus("Add at least one ingredient.", false);
            return;
        }
        if (!draft.mode.usesGrid()) {
            Choice single = draft.singleIngredient();
            java.util.Arrays.fill(draft.grid, null);
            draft.grid[RecipeDraft.CENTER] = single;
        }
        JsonObject json = DraftJson.write(draft);
        if (current < 0) {
            json.remove("id");
        }
        ClientPlayNetworking.send(new EditorPayloads.Save(json.toString()));
        setStatus("Saving...", true);
    }

    private void disable() {
        Entry entry = current >= 0 ? entries.get(current) : null;
        if (entry == null) {
            return;
        }
        if (!confirmDisable) {
            confirmDisable = true;
            confirmRestore = false;
            rebuildWidgets();
            return;
        }
        ClientPlayNetworking.send(new EditorPayloads.Action("disable", entry.id().toString()));
        confirmDisable = false;
        setStatus("Turning off " + entry.id() + "...", true);
        rebuildWidgets();
    }

    private void restore() {
        Entry entry = current >= 0 ? entries.get(current) : null;
        if (entry == null) {
            return;
        }
        if (!confirmRestore) {
            confirmRestore = true;
            confirmDisable = false;
            rebuildWidgets();
            return;
        }
        ClientPlayNetworking.send(new EditorPayloads.Action("restore", entry.id().toString()));
        confirmRestore = false;
        setStatus("Restoring " + entry.id() + "...", true);
        rebuildWidgets();
    }

    private void setStatus(String text, boolean ok) {
        statusText = text;
        statusOk = ok;
    }

    // ---------------------------------------------------------------- for JEI

    public int guiLeft() {
        return left;
    }

    public int guiTop() {
        return top;
    }

    public int guiWidth() {
        return WIDTH;
    }

    public int guiHeight() {
        return HEIGHT;
    }

    public boolean isEditable() {
        return draft != null;
    }

    /** Screen areas JEI can drop an item onto: each used grid slot, then the result (index 9). */
    public List<int[]> dropTargets() {
        List<int[]> targets = new ArrayList<>();
        if (draft == null) {
            return targets;
        }
        for (int index = 0; index < 9; index++) {
            if (isSlotUsed(index)) {
                targets.add(new int[] {index, left + GRID_X + (index % 3) * SLOT, top + GRID_Y + (index / 3) * SLOT, SLOT});
            }
        }
        targets.add(new int[] {RESULT_INDEX, left + RESULT_X - 4, top + RESULT_Y - 4, 26});
        return targets;
    }

    // ---------------------------------------------------------------- small helpers

    private static boolean inside(double mouseX, double mouseY, int x, int y, int size) {
        return mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
    }

    private static Double parse(String text) {
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String formatNumber(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(Math.round(value * 100) / 100.0);
    }
}
