package com.example.examplemod.menu;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.block.ArtifactForgeBlockEntity;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 神器锻造台界面：左侧神器槽、中间三个材料槽、右侧产物槽，下方为玩家背包。
 */
public class ArtifactForgeMenu extends AbstractContainerMenu {

    private static final int FORGE_SLOT_COUNT = 5;
    private static final int PLAYER_INV_START = FORGE_SLOT_COUNT;

    private final Container forge;
    private final BlockPos forgePos;

    public ArtifactForgeMenu(int id, Inventory playerInventory, FriendlyByteBuf data) {
        this(id, playerInventory, data.readBlockPos());
    }

    public ArtifactForgeMenu(int id, Inventory playerInventory, BlockPos pos) {
        super(ExampleMod.ARTIFACT_FORGE_MENU.get(), id);
        this.forgePos = pos;
        BlockEntity blockEntity = playerInventory.player.level().getBlockEntity(pos);
        this.forge = blockEntity instanceof ArtifactForgeBlockEntity found ? found : new SimpleContainer(ArtifactForgeBlockEntity.SIZE);

        // 左侧：神器槽，只允许时间沙漏/空沙漏
        addSlot(new ForgeSlot(forge, ArtifactForgeBlockEntity.ARTIFACT_SLOT, 26, 40, true));
        // 中间：三个材料槽，只允许时之沙/时间碎片/神器碎片
        for (int i = 0; i < ArtifactForgeBlockEntity.MATERIAL_SLOT_COUNT; i++) {
            addSlot(new ForgeSlot(forge, ArtifactForgeBlockEntity.MATERIAL_SLOT_START + i, 62, 18 + i * 22, false));
        }
        // 右侧：产物
        addSlot(new ForgeResultSlot(forge, ArtifactForgeBlockEntity.RESULT_SLOT, 116, 40));

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return forge.stillValid(player);
    }

    /** 当前锻造台等级，供界面显示配色。 */
    public int getForgeLevel() {
        return forge instanceof ArtifactForgeBlockEntity forgeEntity ? forgeEntity.getForgeLevel() : 1;
    }

    /** 锻造台坐标，一键升级请求需要携带。 */
    public BlockPos getForgePos() {
        return forgePos;
    }

    /** 左侧是否放入了可升级的时间沙漏。 */
    public boolean hasArtifact() {
        return forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT).is(ExampleMod.TIME_REWIND.get());
    }

    /** 左侧神器的当前位格。 */
    public int getArtifactTier() {
        return TimeRewindManager.getTier(forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT));
    }

    /** 左侧神器的品质（0 破损 / 1 普通 / 2 高阶）。 */
    public int getArtifactQuality() {
        return TimeRewindManager.getQuality(forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT));
    }

    /** 左侧神器的当前级数（1 + 时之沙强化次数）。 */
    public int getArtifactLevel() {
        return TimeRewindManager.getUpgrades(forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT)) + 1;
    }

    /** 悬浮提示用的详细说明，指出当前缺少什么材料。 */
    public Component getStatusMessage() {
        ItemStack base = forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT);
        if (base.isEmpty()) {
            return Component.translatable("gui.examplemod.forge.no_artifact").withStyle(ChatFormatting.GRAY);
        }
        if (!forge.getItem(ArtifactForgeBlockEntity.RESULT_SLOT).isEmpty()) {
            return Component.translatable("gui.examplemod.forge.ready").withStyle(ChatFormatting.GREEN);
        }
        ItemStack[] materials = {forge.getItem(ArtifactForgeBlockEntity.MATERIAL_SLOT_START),
                forge.getItem(ArtifactForgeBlockEntity.MATERIAL_SLOT_START + 1),
                forge.getItem(ArtifactForgeBlockEntity.MATERIAL_SLOT_START + 2)};
        int sand = count(materials, ExampleMod.TIME_SAND.get());
        int shards = count(materials, ExampleMod.ARTIFACT_SHARD.get());
        int timeShards = count(materials, ExampleMod.TIME_SHARD.get());
        int dayCores = count(materials, ExampleMod.ETERNAL_DAY_CORE.get());
        int remnants = count(materials, ExampleMod.TIME_REMNANT.get());
        int mainKinds = (sand > 0 ? 1 : 0) + (shards > 0 ? 1 : 0) + (timeShards > 0 ? 1 : 0)
                + (dayCores > 0 ? 1 : 0);

        if (base.is(ExampleMod.EMPTY_HOURGLASS.get())) {
            return Component.translatable("gui.examplemod.forge.base_recipe").withStyle(ChatFormatting.GRAY);
        }
        if (!base.is(ExampleMod.TIME_REWIND.get())) {
            return Component.translatable("gui.examplemod.forge.invalid").withStyle(ChatFormatting.RED);
        }
        int level = getForgeLevel();
        int quality = TimeRewindManager.getQuality(base);
        if (quality >= level) {
            return Component.translatable("gui.examplemod.forge.level").withStyle(ChatFormatting.RED);
        }
        // 光阴残骸只能与永昼时芯或神器碎片搭配
        if (mainKinds > 1 || (remnants > 0 && (sand > 0 || timeShards > 0))) {
            return Component.translatable("gui.examplemod.forge.mixed").withStyle(ChatFormatting.GRAY);
        }
        if (dayCores > 0) {
            if (quality == 0) {
                if (level < 2) {
                    return Component.translatable("gui.examplemod.forge.level").withStyle(ChatFormatting.RED);
                }
                if (!TimeRewindManager.atQualityCap(base)) {
                    return Component.translatable("gui.examplemod.forge.need_quality_cap").withStyle(ChatFormatting.GRAY);
                }
                if (remnants < 1) {
                    return Component.translatable("gui.examplemod.forge.need_remnant").withStyle(ChatFormatting.GRAY);
                }
                return Component.translatable("gui.examplemod.forge.need_day_core").withStyle(ChatFormatting.GRAY);
            }
            return Component.translatable("gui.examplemod.forge.invalid").withStyle(ChatFormatting.RED);
        }
        if (timeShards > 0) {
            int tier = TimeRewindManager.getTier(base);
            if (tier >= TimeRewindManager.maxTierForQuality(quality)) {
                if (quality < 2) {
                    return Component.translatable("gui.examplemod.forge.need_quality").withStyle(ChatFormatting.GRAY);
                }
                return Component.translatable("gui.examplemod.forge.tier_max").withStyle(ChatFormatting.GRAY);
            }
            if (TimeRewindManager.getUpgrades(base) < TimeRewindManager.maxUpgrades(tier)) {
                return Component.translatable("gui.examplemod.forge.need_max_level").withStyle(ChatFormatting.GRAY);
            }
            return Component.translatable("gui.examplemod.forge.need_shard", tier).withStyle(ChatFormatting.GRAY);
        }
        if (shards > 0) {
            if ((level == 2 && quality == 0) || (level == 3 && quality == 1)) {
                if (!TimeRewindManager.atQualityCap(base)) {
                    return Component.translatable("gui.examplemod.forge.need_quality_cap").withStyle(ChatFormatting.GRAY);
                }
                if (level == 2 && quality == 0 && remnants < 1) {
                    return Component.translatable("gui.examplemod.forge.need_remnant").withStyle(ChatFormatting.GRAY);
                }
                return Component.translatable("gui.examplemod.forge.need_quality_shard", level == 2 ? 4 : 8)
                        .withStyle(ChatFormatting.GRAY);
            }
            return Component.translatable("gui.examplemod.forge.level").withStyle(ChatFormatting.RED);
        }
        if (sand > 0) {
            int tier = TimeRewindManager.getTier(base);
            if (TimeRewindManager.getUpgrades(base) >= TimeRewindManager.maxUpgrades(tier)) {
                return Component.translatable("gui.examplemod.forge.sand_max").withStyle(ChatFormatting.GRAY);
            }
            return Component.translatable("gui.examplemod.forge.need_sand", 8).withStyle(ChatFormatting.GRAY);
        }
        return Component.translatable("gui.examplemod.forge.put_material").withStyle(ChatFormatting.GRAY);
    }

    private static int count(ItemStack[] stacks, net.minecraft.world.item.Item item) {
        int amount = 0;
        for (ItemStack stack : stacks) {
            if (stack.is(item)) {
                amount += stack.getCount();
            }
        }
        return amount;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        // 产物槽不允许 Shift 快速取出，避免绕过材料扣除逻辑
        if (index == ArtifactForgeBlockEntity.RESULT_SLOT) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved;
        if (index < FORGE_SLOT_COUNT) {
            moved = moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_START + 36, false);
        } else {
            moved = moveItemStackTo(stack, 0, FORGE_SLOT_COUNT - 1, false);
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    /** 锻造台输入槽：神器槽与材料槽各自只接受对应类型的物品。 */
    private class ForgeSlot extends Slot {

        private final boolean artifactSlot;

        ForgeSlot(Container container, int slot, int x, int y, boolean artifactSlot) {
            super(container, slot, x, y);
            this.artifactSlot = artifactSlot;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (artifactSlot) {
                return stack.is(ExampleMod.TIME_REWIND.get()) || stack.is(ExampleMod.EMPTY_HOURGLASS.get());
            }
            return stack.is(ExampleMod.TIME_SAND.get()) || stack.is(ExampleMod.TIME_SHARD.get())
                    || stack.is(ExampleMod.ARTIFACT_SHARD.get()) || stack.is(ExampleMod.ETERNAL_DAY_CORE.get())
                    || stack.is(ExampleMod.TIME_REMNANT.get());
        }
    }

    /** 产物槽：不可放入，取走时消耗神器与材料并刷新产物。 */
    private class ForgeResultSlot extends Slot {

        ForgeResultSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            if (!player.level().isClientSide && forge instanceof ArtifactForgeBlockEntity forgeEntity) {
                forgeEntity.onResultTaken();
            }
            super.onTake(player, stack);
        }
    }
}
