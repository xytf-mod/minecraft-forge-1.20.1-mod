package com.example.examplemod.menu;

import com.example.examplemod.ExampleMod;
import com.example.examplemod.block.ArtifactForgeBlockEntity;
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
 * 神器锻造台界面：3 个输入槽 + 1 个产物槽 + 玩家背包。
 */
public class ArtifactForgeMenu extends AbstractContainerMenu {

    private final Container forge;

    public ArtifactForgeMenu(int id, Inventory playerInventory, FriendlyByteBuf data) {
        this(id, playerInventory, data.readBlockPos());
    }

    public ArtifactForgeMenu(int id, Inventory playerInventory, BlockPos pos) {
        super(ExampleMod.ARTIFACT_FORGE_MENU.get(), id);
        BlockEntity blockEntity = playerInventory.player.level().getBlockEntity(pos);
        this.forge = blockEntity instanceof ArtifactForgeBlockEntity found ? found : new SimpleContainer(ArtifactForgeBlockEntity.SIZE);

        addSlot(new Slot(forge, 0, 44, 18));
        addSlot(new Slot(forge, 1, 44, 40));
        addSlot(new Slot(forge, 2, 44, 62));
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

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        if (index == ArtifactForgeBlockEntity.RESULT_SLOT) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved;
        if (index < ArtifactForgeBlockEntity.INPUT_SLOTS) {
            moved = moveItemStackTo(stack, 4, 40, false);
        } else {
            moved = moveItemStackTo(stack, 0, ArtifactForgeBlockEntity.INPUT_SLOTS, false);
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

    /** 产物槽：不可放入，取走时消耗材料并刷新产物。 */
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
