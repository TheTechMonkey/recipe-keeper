# Recipe Keeper

A Fabric mod for Minecraft 26.4 that lets operators edit, add and turn off recipes in game. Changes reach every player as soon as you save.

## Editing a recipe

Press the **edit key** (period `.` by default, change it under Controls, Creative, "Edit recipe of item") while the mouse is over an item:

- **In JEI:** hover any item in JEI's item list, bookmarks or a recipe it's showing.
- **In your inventory or the creative inventory:** hover the item.
- **In the world:** hold the item, or run `/editrecipe`.

If the item already has recipes, pick the one to change or add a new one. Then, in the editor:

- **Grid:** pick up any item and click a slot to use it there. Your item is never taken. Click an ingredient empty-handed to remove it. Shift-click an item in your inventory to drop it into the next empty slot.
- **Tags:** right-click an ingredient to accept any item in one of its tags, like any plank or any wool. Keep right-clicking to go through its tags.
- **Result:** click with an item to set what the recipe makes. Click empty-handed to make more or fewer (right-click for fewer).
- **Type:** crafting table, crafting table in any order, furnace, blast furnace, smoker, campfire or stonecutter. Furnace types also get cook time and experience buttons.
- **Save** sends the recipe to everyone. **Disable** turns a recipe off, and **Restore original** undoes your changes. Both ask you to click twice.

## Commands (operators)

- `/editrecipe`: the held item's recipes
- `/editrecipe item <item>` / `/editrecipe recipe <recipe id>`
- `/editrecipe new`: a new recipe
- `/editrecipe list`: every recipe you've changed, clickable
- `/editrecipe disable <recipe id>` / `/editrecipe restore <recipe id>`

## Where edits live

On the server in `config/recipe-keeper/recipe-keeper-edits`, as normal recipe files. You can also edit those by hand and run `/reload`. The first time it runs, the mod fills that folder with the pack's starting recipes.

Only the server needs the mod for the editor and commands. Players need it too for the edit key. JEI is optional.

MIT license.
