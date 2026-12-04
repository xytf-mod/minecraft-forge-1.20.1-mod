package com.example.examplemod.menu;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.block.ArtifactForgeBlockEntity;
import com.example.examplemod.time.TimeRewindManager;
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

    public ArtifactForgeMenu(int id, Inventory playerInventory, FriendlyByteBuf data) {
        this(id, playerInventory, data.readBlockPos());
    }

    public ArtifactForgeMenu(int id, Inventory playerInventory, BlockPos pos) {
        super(ExampleMod.ARTIFACT_FORGE_MENU.get(), id);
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

    /** 界面状态：0 未放神器、1 需要更高级锻造台、2 材料不足、3 可锻造。 */
    public int getForgeStatus() {
        ItemStack base = forge.getItem(ArtifactForgeBlockEntity.ARTIFACT_SLOT);
        if (base.isEmpty()) {
            return 0;
        }
        if (!forge.getItem(ArtifactForgeBlockEntity.RESULT_SLOT).isEmpty()) {
            return 3;
        }
        if (base.is(ExampleMod.TIME_REWIND.get())
                && TimeRewindManager.getQuality(base) >= getForgeLevel()) {
            return 1;
        }
        return 2;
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
                    || stack.is(ExampleMod.ARTIFACT_SHARD.get());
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
