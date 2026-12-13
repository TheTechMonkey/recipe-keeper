# Recipe Keeper

A Fabric mod for Minecraft 26.4 that lets operators edit, add and turn off recipes in game. Changes reach every player as soon as you save.

## Editing a recipe

Press the **edit key** (period `.` by default; change it under Controls, Creative, "Edit recipe of item") while the mouse is over an item in JEI, your inventory or the creative inventory. In the world, hold the item and press it, or run `/editrecipe`.

The editor opens on that item's recipes:

- **`<` `>`** step through every recipe that makes the item. **+ New** starts another one.
- **Type** switches between crafting table, crafting table in any order, furnace, blast furnace, smoker, campfire and stonecutter. Right-click it to go back.
- **Click a slot** to select it (it turns green), then fill it by clicking an item in the inventory strip, **dragging an item from JEI** onto any slot, or typing an id or `#tag` and pressing Set or Enter. Filling a slot moves on to the next empty one.
- **Right-click a slot** to accept any item in one of its tags, like any plank. Keep right-clicking for the next tag. **Shift-click** clears a slot.
- **The big slot** is the result. Scroll over it, or use - and +, to change how many it makes.
- Furnace types get **Seconds** and **XP** boxes.
- **Save** sends the recipe to everyone right away. **Disable** turns a recipe off and **Restore** undoes your changes; both ask you to click twice.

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
