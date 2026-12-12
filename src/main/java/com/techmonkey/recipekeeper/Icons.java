package com.techmonkey.recipekeeper;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ItemLike;

/** Builds the named items used as buttons and labels in the editor screens. */
final class Icons {
    private Icons() {
    }

    static ItemStack button(ItemLike item, String name, ChatFormatting color, String... lore) {
        return name(new ItemStack(item), name, color, lore);
    }

    static ItemStack name(ItemStack stack, String name, ChatFormatting color, String... lore) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(style -> style.withItalic(false).withColor(color)));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) {
            ChatFormatting lineColor = ChatFormatting.GRAY;
            String text = line;
            if (line.startsWith("!")) {
                lineColor = ChatFormatting.YELLOW;
                text = line.substring(1);
            } else if (line.startsWith("~")) {
                lineColor = ChatFormatting.DARK_GRAY;
                text = line.substring(1);
            }
            ChatFormatting finalColor = lineColor;
            lines.add(Component.literal(text).withStyle(style -> style.withItalic(false).withColor(finalColor)));
        }
        stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }

    static ItemStack glint(ItemStack stack) {
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }
}
