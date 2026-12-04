package com.example.examplemod.block;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.menu.ArtifactForgeMenu;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 锻造台逻辑：0 号槽放神器/空沙漏，1 号槽放主材料，2 号槽放辅助材料，3 号槽为产物。
 */
public class ArtifactForgeBlockEntity extends BlockEntity implements Container, MenuProvider {

    public static final int INPUT_SLOTS = 3;
    public static final int RESULT_SLOT = 3;
    public static final int SIZE = 4;

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public ArtifactForgeBlockEntity(BlockPos pos, BlockState state) {
        super(ExampleMod.ARTIFACT_FORGE_BE.get(), pos, state);
    }

    /** 当前锻造台等级（1 初级 / 2 中级 / 3 高级）。 */
    public int getForgeLevel() {
        return getBlockState().getBlock() instanceof ArtifactForgeBlock forge ? forge.getLevel() : 1;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ArtifactForgeBlockEntity forge) {
        forge.recomputeResult();
    }

    /** 依据三个输入槽刷新产物槽。 */
    public void recomputeResult() {
        ItemStack result = computeResult(getForgeLevel(), items.get(0), items.get(1), items.get(2));
        if (!ItemStack.matches(result, items.get(RESULT_SLOT))) {
            items.set(RESULT_SLOT, result);
            setChanged();
        }
    }

    /**
     * 锻造规则（forgeLevel 为锻造台等级，神器品质不能高于锻造台等级）：
     * 1. 空沙漏 + 时之沙 + 神器碎片 → 时间沙漏（破损）
     * 2. 中级台：破损沙漏 + 神器碎片 ×4 → 普通沙漏
     * 3. 高级台：普通沙漏 + 神器碎片 ×8 → 高阶沙漏
     * 4. 时间沙漏 + 时之沙 ×8 → 储存/回溯 +1 秒
     * 5. 时间沙漏 + 时间碎片 ×当前阶数 → 位格 +1
     */
    public static ItemStack computeResult(int forgeLevel, ItemStack base, ItemStack main, ItemStack extra) {
        if (base.is(ExampleMod.EMPTY_HOURGLASS.get())
                && main.is(ExampleMod.TIME_SAND.get())
                && extra.is(ExampleMod.ARTIFACT_SHARD.get())) {
            return new ItemStack(ExampleMod.TIME_REWIND.get());
        }
        if (!base.is(ExampleMod.TIME_REWIND.get())) {
            return ItemStack.EMPTY;
        }
        int quality = TimeRewindManager.getQuality(base);
        if (quality >= forgeLevel) {
            return ItemStack.EMPTY;
        }
        // 品质提升
        if (forgeLevel == 2 && quality == 0 && main.isEmpty()
                && extra.is(ExampleMod.ARTIFACT_SHARD.get()) && extra.getCount() >= 4) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.QUALITY_TAG, 1);
            return result;
        }
        if (forgeLevel == 3 && quality == 1 && main.isEmpty()
                && extra.is(ExampleMod.ARTIFACT_SHARD.get()) && extra.getCount() >= 8) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.QUALITY_TAG, 2);
            return result;
        }
        int tier = TimeRewindManager.getTier(base);
        if (extra.isEmpty() && main.is(ExampleMod.TIME_SAND.get()) && main.getCount() >= 8
                && TimeRewindManager.getUpgrades(base) < TimeRewindManager.maxUpgrades(tier)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.UPGRADES_TAG,
                    TimeRewindManager.getUpgrades(base) + 1);
            return result;
        }
        if (extra.isEmpty() && main.is(ExampleMod.TIME_SHARD.get()) && main.getCount() >= tier
                && tier < TimeRewindManager.MAX_TIER) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.TIER_TAG, tier + 1);
            return result;
        }
        return ItemStack.EMPTY;
    }

    /** 产物被取走时扣除材料。 */
    public void onResultTaken() {
        ItemStack base = items.get(0);
        ItemStack main = items.get(1);
        ItemStack extra = items.get(2);
        if (base.is(ExampleMod.EMPTY_HOURGLASS.get())
                && main.is(ExampleMod.TIME_SAND.get())
                && extra.is(ExampleMod.ARTIFACT_SHARD.get())) {
            base.shrink(1);
            main.shrink(1);
            extra.shrink(1);
        } else if (base.is(ExampleMod.TIME_REWIND.get())) {
            int quality = TimeRewindManager.getQuality(base);
            int forgeLevel = getForgeLevel();
            if (quality < forgeLevel) {
                if (forgeLevel == 2 && quality == 0 && main.isEmpty() && extra.is(ExampleMod.ARTIFACT_SHARD.get())) {
                    base.shrink(1);
                    extra.shrink(4);
                } else if (forgeLevel == 3 && quality == 1 && main.isEmpty() && extra.is(ExampleMod.ARTIFACT_SHARD.get())) {
                    base.shrink(1);
                    extra.shrink(8);
                } else if (main.is(ExampleMod.TIME_SAND.get()) && main.getCount() >= 8) {
                    base.shrink(1);
                    main.shrink(8);
                } else if (main.is(ExampleMod.TIME_SHARD.get())) {
                    int tier = TimeRewindManager.getTier(base);
                    base.shrink(1);
                    main.shrink(tier);
                }
            }
        }
        recomputeResult();
        setChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return switch (slot) {
            case 0 -> stack.is(ExampleMod.TIME_REWIND.get()) || stack.is(ExampleMod.EMPTY_HOURGLASS.get());
            case 1 -> stack.is(ExampleMod.TIME_SAND.get()) || stack.is(ExampleMod.TIME_SHARD.get());
            case 2 -> stack.is(ExampleMod.ARTIFACT_SHARD.get());
            default -> false;
        };
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack result = ContainerHelper.removeItem(items, slot, amount);
        if (!result.isEmpty()) {
            setChanged();
            if (slot < INPUT_SLOTS) {
                recomputeResult();
            }
        }
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
        if (slot < INPUT_SLOTS) {
            recomputeResult();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + 0.5D, worldPosition.getY() + 0.5D,
                worldPosition.getZ() + 0.5D) <= 64.0D;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, items);
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new ArtifactForgeMenu(id, playerInventory, worldPosition);
    }
}
