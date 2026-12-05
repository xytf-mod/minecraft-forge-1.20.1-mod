package com.example.examplemod.event;

import com.example.examplemod.ExampleMod;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 挖沙子时按概率额外掉落时之沙：基础 3%，每级时运或幸运各 +1%。
 */
public final class TimeSandDropHandler {

    private static final float BASE_CHANCE = 0.03F;
    private static final float BONUS_PER_LEVEL = 0.01F;

    private TimeSandDropHandler() {
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        BlockState state = event.getState();
        if (!state.is(Blocks.SAND) && !state.is(Blocks.RED_SAND)) {
            return;
        }
        if (!(event.getLevel() instanceof Level level)) {
            return;
        }
        Player player = event.getPlayer();
        int fortune = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE,
                player.getMainHandItem());
        int luck = 0;
        MobEffectInstance luckEffect = player.getEffect(MobEffects.LUCK);
        if (luckEffect != null) {
            luck = luckEffect.getAmplifier() + 1;
        }
        RandomSource random = level.getRandom();
        if (random.nextFloat() < BASE_CHANCE + BONUS_PER_LEVEL * (fortune + luck)) {
            Block.popResource(level, event.getPos(), new ItemStack(ExampleMod.TIME_SAND.get()));
        }
    }
}
