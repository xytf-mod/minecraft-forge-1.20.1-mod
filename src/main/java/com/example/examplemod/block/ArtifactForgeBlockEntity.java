package com.example.examplemod.block;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.menu.ArtifactForgeMenu;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 锻造台逻辑：左侧 0 号槽放神器/空沙漏，中间 1–3 号槽放材料，4 号槽为产物。
 */
public class ArtifactForgeBlockEntity extends BlockEntity implements Container, MenuProvider {

    public static final int ARTIFACT_SLOT = 0;
    public static final int MATERIAL_SLOT_START = 1;
    public static final int MATERIAL_SLOT_COUNT = 3;
    public static final int RESULT_SLOT = 4;
    public static final int SIZE = 5;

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

    /** 依据神器槽与三个材料槽刷新产物槽。 */
    public void recomputeResult() {
        ItemStack result = computeResult(getForgeLevel(), items.get(ARTIFACT_SLOT),
                items.get(MATERIAL_SLOT_START), items.get(MATERIAL_SLOT_START + 1),
                items.get(MATERIAL_SLOT_START + 2));
        if (!ItemStack.matches(result, items.get(RESULT_SLOT))) {
            items.set(RESULT_SLOT, result);
            setChanged();
        }
    }

    /**
     * 锻造规则（forgeLevel 为锻造台等级，神器品质不能高于锻造台等级）：
     * 1. 空沙漏 + 时之沙 ×1 + 神器碎片 ×1 → 时间沙漏（破损）
     * 2. 中级台：破损沙漏 + 神器碎片 ×4 + 光阴残骸 ×1 → 普通沙漏
     * 2b. 中级台：破损沙漏 + 永昼时芯 ×1 + 光阴残骸 ×1 → 普通沙漏
     * 3. 高级台：普通沙漏 + 神器碎片 ×8 → 高阶沙漏
     * 4. 时间沙漏 + 时之沙 ×8 → 储存/回溯 +1 秒
     * 5. 时间沙漏 + 时间碎片 ×当前阶数 → 位格 +1
     */
    public static ItemStack computeResult(int forgeLevel, ItemStack base, ItemStack m1, ItemStack m2, ItemStack m3) {
        ItemStack[] materials = {m1, m2, m3};
        int sand = count(materials, ExampleMod.TIME_SAND.get());
        int shards = count(materials, ExampleMod.ARTIFACT_SHARD.get());
        int timeShards = count(materials, ExampleMod.TIME_SHARD.get());
        int dayCores = count(materials, ExampleMod.ETERNAL_DAY_CORE.get());
        int remnants = count(materials, ExampleMod.TIME_REMNANT.get());
        int total = m1.getCount() + m2.getCount() + m3.getCount();
        // 材料槽只接受这几种材料，混入其他物品则无法锻造
        if (sand + shards + timeShards + dayCores + remnants != total) {
            return ItemStack.EMPTY;
        }

        if (base.is(ExampleMod.EMPTY_HOURGLASS.get())) {
            if (sand >= 1 && shards >= 1 && timeShards == 0 && remnants == 0) {
                return new ItemStack(ExampleMod.TIME_REWIND.get());
            }
            return ItemStack.EMPTY;
        }
        if (!base.is(ExampleMod.TIME_REWIND.get())) {
            return ItemStack.EMPTY;
        }
        int quality = TimeRewindManager.getQuality(base);
        if (quality >= forgeLevel) {
            return ItemStack.EMPTY;
        }
        // 品质提升只改变品质与可升阶上限，位格保持不变；需先达到当前品质的最高阶与最高级
        // 永昼时芯 + 光阴残骸：中级及以上锻造台，破损 → 普通
        if (forgeLevel >= 2 && quality == 0 && sand == 0 && shards == 0 && timeShards == 0 && dayCores >= 1
                && remnants >= 1 && TimeRewindManager.atQualityCap(base)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.QUALITY_TAG, 1);
            return result;
        }
        if (forgeLevel == 2 && quality == 0 && sand == 0 && timeShards == 0 && dayCores == 0 && shards >= 4
                && remnants >= 1 && TimeRewindManager.atQualityCap(base)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.QUALITY_TAG, 1);
            return result;
        }
        if (forgeLevel == 3 && quality == 1 && sand == 0 && timeShards == 0 && dayCores == 0 && remnants == 0
                && shards >= 8 && TimeRewindManager.atQualityCap(base)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.QUALITY_TAG, 2);
            return result;
        }
        int tier = TimeRewindManager.getTier(base);
        if (sand >= 8 && shards == 0 && timeShards == 0 && dayCores == 0 && remnants == 0
                && TimeRewindManager.getUpgrades(base) < TimeRewindManager.maxUpgrades(tier)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.UPGRADES_TAG,
                    TimeRewindManager.getUpgrades(base) + 1);
            return result;
        }
        if (timeShards >= tier && sand == 0 && shards == 0 && dayCores == 0 && remnants == 0
                && tier < TimeRewindManager.maxTierForQuality(quality)
                && TimeRewindManager.getUpgrades(base) >= TimeRewindManager.maxUpgrades(tier)) {
            ItemStack result = base.copy();
            result.setCount(1);
            result.getOrCreateTag().putInt(TimeRewindManager.TIER_TAG, tier + 1);
            return result;
        }
        return ItemStack.EMPTY;
    }

    /** 产物被取走时扣除神器与材料。 */
    public void onResultTaken() {
        ItemStack base = items.get(ARTIFACT_SLOT);
        ItemStack[] materials = {items.get(MATERIAL_SLOT_START), items.get(MATERIAL_SLOT_START + 1),
                items.get(MATERIAL_SLOT_START + 2)};
        int sand = count(materials, ExampleMod.TIME_SAND.get());
        int shards = count(materials, ExampleMod.ARTIFACT_SHARD.get());
        int timeShards = count(materials, ExampleMod.TIME_SHARD.get());
        int dayCores = count(materials, ExampleMod.ETERNAL_DAY_CORE.get());
        int remnants = count(materials, ExampleMod.TIME_REMNANT.get());

        if (base.is(ExampleMod.EMPTY_HOURGLASS.get())) {
            if (sand >= 1 && shards >= 1 && timeShards == 0 && remnants == 0) {
                base.shrink(1);
                consume(materials, ExampleMod.TIME_SAND.get(), 1);
                consume(materials, ExampleMod.ARTIFACT_SHARD.get(), 1);
            }
        } else if (base.is(ExampleMod.TIME_REWIND.get())) {
            int quality = TimeRewindManager.getQuality(base);
            int forgeLevel = getForgeLevel();
            if (quality < forgeLevel) {
                if (forgeLevel >= 2 && quality == 0 && sand == 0 && shards == 0 && timeShards == 0
                        && dayCores >= 1 && remnants >= 1 && TimeRewindManager.atQualityCap(base)) {
                    base.shrink(1);
                    consume(materials, ExampleMod.ETERNAL_DAY_CORE.get(), 1);
                    consume(materials, ExampleMod.TIME_REMNANT.get(), 1);
                } else if (forgeLevel == 2 && quality == 0 && sand == 0 && timeShards == 0 && dayCores == 0
                        && shards >= 4 && remnants >= 1 && TimeRewindManager.atQualityCap(base)) {
                    base.shrink(1);
                    consume(materials, ExampleMod.ARTIFACT_SHARD.get(), 4);
                    consume(materials, ExampleMod.TIME_REMNANT.get(), 1);
                } else if (forgeLevel == 3 && quality == 1 && sand == 0 && timeShards == 0 && dayCores == 0
                        && remnants == 0 && shards >= 8 && TimeRewindManager.atQualityCap(base)) {
                    base.shrink(1);
                    consume(materials, ExampleMod.ARTIFACT_SHARD.get(), 8);
                } else if (sand >= 8 && shards == 0 && timeShards == 0 && dayCores == 0 && remnants == 0) {
                    base.shrink(1);
                    consume(materials, ExampleMod.TIME_SAND.get(), 8);
                } else if (timeShards >= TimeRewindManager.getTier(base) && sand == 0 && shards == 0
                        && dayCores == 0 && remnants == 0
                        && TimeRewindManager.getTier(base) < TimeRewindManager
                                .maxTierForQuality(TimeRewindManager.getQuality(base))
                        && TimeRewindManager.getUpgrades(base) >= TimeRewindManager
                                .maxUpgrades(TimeRewindManager.getTier(base))) {
                    int tier = TimeRewindManager.getTier(base);
                    base.shrink(1);
                    consume(materials, ExampleMod.TIME_SHARD.get(), tier);
                }
            }
        }
        recomputeResult();
        setChanged();
    }

    /** 一键升级：先从材料槽、再从玩家背包扣除材料，把左侧神器直接提升到目标阶位与级数。 */
    public void applyAutoUpgrade(ServerPlayer player, int targetTier, int targetLevel) {
        ItemStack base = items.get(ARTIFACT_SLOT);
        if (base.isEmpty() || !base.is(ExampleMod.TIME_REWIND.get())) {
            player.displayClientMessage(Component.translatable("forge.examplemod.auto.no_artifact"), true);
            return;
        }
        if (TimeRewindManager.getQuality(base) >= getForgeLevel()) {
            player.displayClientMessage(Component.translatable("forge.examplemod.auto.need_level"), true);
            return;
        }
        int tier = TimeRewindManager.getTier(base);
        int level = TimeRewindManager.getUpgrades(base) + 1;
        int maxTier = Math.max(tier,
                TimeRewindManager.maxTierForQuality(TimeRewindManager.getQuality(base)));
        int newTier = Mth.clamp(targetTier, tier, maxTier);
        // 升阶前必须先把当前阶位强化到满级，跨阶升级时自动把目标级数抬到所需下限
        int minLevel = newTier > tier
                ? Math.max(level, TimeRewindManager.maxUpgrades(newTier - 1) + 1)
                : level;
        int newLevel = Mth.clamp(targetLevel, minLevel, TimeRewindManager.maxUpgrades(newTier) + 1);
        if (newTier == tier && newLevel == level) {
            player.displayClientMessage(Component.translatable("forge.examplemod.auto.no_change"), true);
            return;
        }
        int shardCost = 0;
        for (int t = tier; t < newTier; t++) {
            shardCost += t;
        }
        int sandCost = (newLevel - level) * 8;
        if (countAvailable(player, ExampleMod.TIME_SHARD.get()) < shardCost
                || countAvailable(player, ExampleMod.TIME_SAND.get()) < sandCost) {
            player.displayClientMessage(Component.translatable("forge.examplemod.auto.missing"), true);
            return;
        }
        takeAvailable(player, ExampleMod.TIME_SHARD.get(), shardCost);
        takeAvailable(player, ExampleMod.TIME_SAND.get(), sandCost);
        ItemStack upgraded = base.copy();
        upgraded.setCount(1);
        upgraded.getOrCreateTag().putInt(TimeRewindManager.TIER_TAG, newTier);
        upgraded.getOrCreateTag().putInt(TimeRewindManager.UPGRADES_TAG, newLevel - 1);
        items.set(ARTIFACT_SLOT, upgraded);
        recomputeResult();
        setChanged();
        player.displayClientMessage(Component.translatable("forge.examplemod.auto.done",
                newTier, newLevel, TimeRewindManager.BASE_SECONDS + newLevel - 1)
                .withStyle(ChatFormatting.GREEN), true);
    }

    /** 统计材料：锻造台材料槽 + 玩家背包 + 副手。 */
    private int countAvailable(Player player, Item item) {
        int amount = 0;
        for (int slot = MATERIAL_SLOT_START; slot < MATERIAL_SLOT_START + MATERIAL_SLOT_COUNT; slot++) {
            ItemStack stack = items.get(slot);
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        return amount;
    }

    /** 扣除材料：优先消耗锻造台材料槽，不足部分再从玩家背包与副手扣除。 */
    private void takeAvailable(Player player, Item item, int amount) {
        int remaining = amount;
        for (int slot = MATERIAL_SLOT_START; slot < MATERIAL_SLOT_START + MATERIAL_SLOT_COUNT
                && remaining > 0; slot++) {
            ItemStack stack = items.get(slot);
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
        for (ItemStack stack : player.getInventory().items) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
    }

    private static int count(ItemStack[] materials, Item item) {
        int amount = 0;
        for (ItemStack stack : materials) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        return amount;
    }

    private static void consume(ItemStack[] materials, Item item, int amount) {
        int remaining = amount;
        for (ItemStack stack : materials) {
            if (remaining <= 0) {
                break;
            }
            if (stack.is(item)) {
                int taken = Math.min(remaining, stack.getCount());
                stack.shrink(taken);
                remaining -= taken;
            }
        }
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == ARTIFACT_SLOT) {
            return stack.is(ExampleMod.TIME_REWIND.get()) || stack.is(ExampleMod.EMPTY_HOURGLASS.get());
        }
        if (slot >= MATERIAL_SLOT_START && slot < MATERIAL_SLOT_START + MATERIAL_SLOT_COUNT) {
            return stack.is(ExampleMod.TIME_SAND.get()) || stack.is(ExampleMod.TIME_SHARD.get())
                    || stack.is(ExampleMod.ARTIFACT_SHARD.get()) || stack.is(ExampleMod.ETERNAL_DAY_CORE.get());
        }
        return false;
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
            if (slot < RESULT_SLOT) {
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
        if (slot < RESULT_SLOT) {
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
    public net.minecraft.network.chat.Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new ArtifactForgeMenu(id, playerInventory, worldPosition);
    }
}
