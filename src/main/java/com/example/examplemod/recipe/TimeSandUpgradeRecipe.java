package com.example.examplemod.recipe;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * 时之沙升级：时间沙漏（破损）+ 时之沙 ×8。
 * 储存与回溯时长 +1 秒，冷却 -0.1 秒，最多升到当前位格的储存上限。
 */
public class TimeSandUpgradeRecipe extends CustomRecipe {

    public TimeSandUpgradeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        int sand = 0;
        ItemStack hourglass = ItemStack.EMPTY;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(ExampleMod.TIME_SAND.get())) {
                sand++;
            } else if (stack.is(ExampleMod.TIME_REWIND.get()) && hourglass.isEmpty()) {
                hourglass = stack;
            } else {
                return false;
            }
        }
        if (sand != 8 || hourglass.isEmpty()) {
            return false;
        }
        return TimeRewindManager.getUpgrades(hourglass)
                < TimeRewindManager.maxUpgrades(TimeRewindManager.getTier(hourglass));
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(ExampleMod.TIME_REWIND.get())) {
                ItemStack result = stack.copy();
                result.setCount(1);
                int upgrades = TimeRewindManager.getUpgrades(stack) + 1;
                result.getOrCreateTag().putInt(TimeRewindManager.UPGRADES_TAG, upgrades);
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 9;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registryAccess) {
        return new ItemStack(ExampleMod.TIME_REWIND.get());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ExampleMod.TIME_SAND_UPGRADE_RECIPE.get();
    }
}
