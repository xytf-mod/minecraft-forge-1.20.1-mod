package com.example.examplemod.item;

import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 时间回溯道具：将使用者及其周围 16 格内的方块、实体还原到 5 秒前。
 */
public class TimeRewindItem extends Item {

    private static final ChatFormatting[] RAINBOW = {
            ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.YELLOW,
            ChatFormatting.GREEN, ChatFormatting.AQUA, ChatFormatting.LIGHT_PURPLE
    };

    public TimeRewindItem(Properties properties) {
        super(properties);
    }

    /** 名称按品质变色：破损保持原色，普通金色，高阶逐字炫彩。 */
    @Override
    public Component getName(ItemStack stack) {
        int quality = TimeRewindManager.getQuality(stack);
        if (quality == 1) {
            return Component.translatable("item.examplemod.time_rewind.normal").withStyle(ChatFormatting.GOLD);
        }
        if (quality == 2) {
            return rainbow(Component.translatable("item.examplemod.time_rewind.advanced").getString());
        }
        return super.getName(stack);
    }

    private static String modeKey(int mode) {
        return mode == TimeRewindManager.MODE_STATE
                ? "item.examplemod.time_rewind.mode.state"
                : "item.examplemod.time_rewind.mode.time";
    }

    private static Component rainbow(String text) {
        MutableComponent result = Component.empty();
        int index = 0;
        for (int codePoint : text.codePoints().toArray()) {
            String character = new String(Character.toChars(codePoint));
            if (character.isBlank()) {
                result.append(Component.literal(character));
            } else {
                result.append(Component.literal(character).withStyle(RAINBOW[index++ % RAINBOW.length]));
            }
        }
        return result;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            // 潜行右键：切换模式（普通及以上品质）
            if (player.isShiftKeyDown()) {
                toggleMode(player, stack);
                return InteractionResultHolder.success(stack);
            }
            TimeRewindManager.Result result = TimeRewindManager.rewind(serverPlayer, stack);
            if (result == TimeRewindManager.Result.SUCCESS) {
                serverPlayer.getCooldowns().addCooldown(this, TimeRewindManager.cooldownTicks(stack));
                return InteractionResultHolder.success(stack);
            }
            String messageKey = switch (result) {
                case NOT_CHARGED -> "item.examplemod.time_rewind.not_ready";
                case WRONG_DIMENSION -> "item.examplemod.time_rewind.wrong_dimension";
                default -> "item.examplemod.time_rewind.no_history";
            };
            serverPlayer.displayClientMessage(
                    Component.translatable(messageKey).withStyle(ChatFormatting.RED),
                    false);
        }
        return InteractionResultHolder.fail(stack);
    }

    /** 潜行右键方块时同样切换模式（右键空气由 use 处理）。 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            if (!context.getLevel().isClientSide) {
                toggleMode(player, context.getItemInHand());
            }
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }
        return InteractionResult.PASS;
    }

    private static void toggleMode(Player player, ItemStack stack) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (TimeRewindManager.getQuality(stack) < 1) {
            serverPlayer.displayClientMessage(
                    Component.translatable("item.examplemod.time_rewind.mode.locked")
                            .withStyle(ChatFormatting.RED), true);
            return;
        }
        int mode = TimeRewindManager.getMode(stack) == TimeRewindManager.MODE_TIME
                ? TimeRewindManager.MODE_STATE
                : TimeRewindManager.MODE_TIME;
        TimeRewindManager.setMode(stack, mode);
        serverPlayer.displayClientMessage(
                Component.translatable("item.examplemod.time_rewind.mode.switched",
                        Component.translatable(modeKey(mode))).withStyle(ChatFormatting.AQUA), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int tier = TimeRewindManager.getTier(stack);
        int capacity = TimeRewindManager.capacitySeconds(stack);
        int stored = TimeRewindManager.getStored(stack);
        int threshold = TimeRewindManager.minimumSeconds(stack);
        int rewind = TimeRewindManager.rewindSeconds(stack);
        float cooldown = TimeRewindManager.cooldownTicks(stack) / 20.0F;
        String qualityKey = switch (TimeRewindManager.getQuality(stack)) {
            case 1 -> "quality.examplemod.normal";
            case 2 -> "quality.examplemod.advanced";
            default -> "quality.examplemod.broken";
        };

        tooltip.add(Component.translatable("item.examplemod.time_rewind.tooltip.usage").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.examplemod.time_rewind.quality",
                Component.translatable(qualityKey)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.examplemod.time_rewind.tier", tier, capacity, threshold)
                .withStyle(ChatFormatting.GOLD));
        // 普通及以上品质具备跨维度回溯能力
        if (TimeRewindManager.getQuality(stack) > 0) {
            tooltip.add(Component.translatable("item.examplemod.time_rewind.tooltip.cross_dimension")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("item.examplemod.time_rewind.mode",
                    Component.translatable(modeKey(TimeRewindManager.getMode(stack))))
                    .withStyle(ChatFormatting.AQUA));
        }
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
