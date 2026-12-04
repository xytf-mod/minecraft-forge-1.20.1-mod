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
 * 位格提升：时间沙漏（破损）+ 时间碎片 × 当前阶数。
 * 从一阶升到二阶需要 1 个碎片，二阶升三阶需要 2 个，以此类推，最高九阶。
 */
public class TierUpgradeRecipe extends CustomRecipe {

    public TierUpgradeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        int shards = 0;
        ItemStack hourglass = ItemStack.EMPTY;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(ExampleMod.TIME_SHARD.get())) {
                shards++;
            } else if (stack.is(ExampleMod.TIME_REWIND.get()) && hourglass.isEmpty()) {
                hourglass = stack;
            } else {
                return false;
            }
        }
        if (hourglass.isEmpty()) {
            return false;
        }
        int tier = TimeRewindManager.getTier(hourglass);
        return tier < TimeRewindManager.MAX_TIER && shards == tier;
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(ExampleMod.TIME_REWIND.get())) {
                ItemStack result = stack.copy();
                result.setCount(1);
                int tier = TimeRewindManager.getTier(stack);
                result.getOrCreateTag().putInt(TimeRewindManager.TIER_TAG, Math.min(tier + 1, TimeRewindManager.MAX_TIER));
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= 3 && height >= 3;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registryAccess) {
        return new ItemStack(ExampleMod.TIME_REWIND.get());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ExampleMod.TIER_UPGRADE_RECIPE.get();
    }
}
