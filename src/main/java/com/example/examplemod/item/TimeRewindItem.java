package com.example.examplemod.item;

import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 时间回溯道具：将使用者及其周围 16 格内的方块、实体还原到 5 秒前。
 */
public class TimeRewindItem extends Item {

    public TimeRewindItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            TimeRewindManager.Result result = TimeRewindManager.rewind(serverPlayer, stack);
            if (result == TimeRewindManager.Result.SUCCESS) {
                serverPlayer.getCooldowns().addCooldown(this, TimeRewindManager.cooldownTicks(stack));
                return InteractionResultHolder.success(stack);
            }
            String messageKey = result == TimeRewindManager.Result.NOT_CHARGED
                    ? "item.examplemod.time_rewind.not_ready"
                    : "item.examplemod.time_rewind.no_history";
            serverPlayer.displayClientMessage(
                    Component.translatable(messageKey).withStyle(ChatFormatting.RED),
                    true);
        }
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int tier = TimeRewindManager.getTier(stack);
        int capacity = TimeRewindManager.capacitySeconds(stack);
        int stored = TimeRewindManager.getStored(stack);
        int threshold = TimeRewindManager.minimumSeconds(stack);
        int rewind = TimeRewindManager.rewindSeconds(stack);
        float cooldown = TimeRewindManager.cooldownTicks(stack) / 20.0F;

        tooltip.add(Component.translatable("item.examplemod.time_rewind.tooltip.usage").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.examplemod.time_rewind.tier", tier, capacity, threshold)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.examplemod.time_rewind.tooltip.cooldown",
                String.format("%.1f", cooldown)).withStyle(ChatFormatting.DARK_GRAY));
        Component charge = stored >= TimeRewindManager.minimumTicks(stack)
                ? Component.translatable("item.examplemod.time_rewind.charged", rewind, rewind)
                : Component.translatable("item.examplemod.time_rewind.charge",
                        String.format("%.1f", stored / 20.0F), String.valueOf(threshold));
        tooltip.add(charge.copy().withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.examplemod.time_rewind.tooltip.lore")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
