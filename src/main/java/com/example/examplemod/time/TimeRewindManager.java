package com.example.examplemod.time;

import com.example.examplemod.Config;
import com.example.examplemod.ExampleMod;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;

/**
 * 记录持有“时间回溯”道具的玩家周围状态，并在使用时还原到 5 秒前。
 */
public final class TimeRewindManager {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 每 5 tick（0.25 秒）采样一次。 */
    public static final int RECORD_INTERVAL_TICKS = 5;
    /** 基础储存/回溯时长（秒），一级沙漏可回溯 5 秒。 */
    public static final int BASE_SECONDS = 5;
    /** 每提升一阶位格，储存上限增加 10 秒。 */
    public static final int SECONDS_PER_TIER = 10;
    /** 位格上限：九阶。 */
    public static final int MAX_TIER = 9;
    /** 以玩家为中心的还原半径（方块）。 */
    public static final int RADIUS = 16;

    private static final Map<UUID, Deque<Snapshot>> HISTORIES = new HashMap<>();

    /** 物品 NBT：已储存时间（tick）。 */
    public static final String CHARGE_TAG = "StoredTime";
    /** 物品 NBT：位格等级（1–9）。 */
    public static final String TIER_TAG = "Tier";
    /** 物品 NBT：神器品质（0 破损 / 1 普通 / 2 高阶）。 */
    public static final String QUALITY_TAG = "Quality";
    /** 物品 NBT：时之沙升级次数（每次 +1 秒储存与回溯）。 */
    public static final String UPGRADES_TAG = "Upgrades";
    /** 物品 NBT：使用模式（0 时间回溯 / 1 状态回溯）。 */
    public static final String MODE_TAG = "Mode";
    /** 模式：回溯世界与玩家。 */
    public static final int MODE_TIME = 0;
    /** 模式：只回溯玩家状态。 */
    public static final int MODE_STATE = 1;

    private static final MutableBlockPos CURSOR = new MutableBlockPos();
    private static int tickCounter;

    private TimeRewindManager() {
    }

    /** 当前使用模式：0 时间回溯、1 状态回溯。 */
    public static int getMode(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        int mode = tag == null ? MODE_TIME : tag.getInt(MODE_TAG);
        return mode == MODE_STATE ? MODE_STATE : MODE_TIME;
    }

    public static void setMode(ItemStack stack, int mode) {
        stack.getOrCreateTag().putInt(MODE_TAG, mode == MODE_STATE ? MODE_STATE : MODE_TIME);
    }

    /** 位格等级，默认一阶。 */
    public static int getTier(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        int tier = tag == null ? 1 : tag.getInt(TIER_TAG);
        return tier < 1 ? 1 : Math.min(tier, MAX_TIER);
    }

    /** 神器品质：0 破损、1 普通、2 高阶。 */
    public static int getQuality(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        int quality = tag == null ? 0 : tag.getInt(QUALITY_TAG);
        return Math.max(0, Math.min(quality, 2));
    }

    /** 当前位格允许的最多时之沙升级次数：储存上限 10 × 阶数，减去基础 5 秒。 */
    public static int maxUpgrades(int tier) {
        return SECONDS_PER_TIER * tier - BASE_SECONDS;
    }

    /** 品质对应的最高位格：破损 3 阶、普通 6 阶、高阶 9 阶。 */
    public static int maxTierForQuality(int quality) {
        return switch (quality) {
            case 1 -> 6;
            case 2 -> 9;
            default -> 3;
        };
    }

    /** 是否已达当前品质允许的最高阶与最高级（升品前置条件）。 */
    public static boolean atQualityCap(ItemStack stack) {
        int tier = getTier(stack);
        return tier >= maxTierForQuality(getQuality(stack)) && getUpgrades(stack) >= maxUpgrades(tier);
    }

    /** 时之沙升级次数（受位格上限约束）。 */
    public static int getUpgrades(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        int upgrades = tag == null ? 0 : tag.getInt(UPGRADES_TAG);
        return Math.max(0, Math.min(upgrades, maxUpgrades(getTier(stack))));
    }

    /** 当前储存上限与回溯时长（秒）。 */
    public static int capacitySeconds(ItemStack stack) {
        return BASE_SECONDS + getUpgrades(stack);
    }

    /** 充满所需的采样 tick：容量 × 20，再加一个采样间隔，保证最老快照正好达到回溯深度。 */
    public static int chargeMax(ItemStack stack) {
        return capacitySeconds(stack) * 20 + RECORD_INTERVAL_TICKS;
    }

    /** 回溯到容量秒数之前所需的快照数量。 */
    public static int requiredSnapshots(ItemStack stack) {
        return capacitySeconds(stack) * 20 / RECORD_INTERVAL_TICKS + 1;
    }

    /** 使用门槛（秒）：一阶 5 秒、二阶 10 秒、三阶及以上 15 秒。 */
    public static int minimumSeconds(ItemStack stack) {
        return Math.min(getTier(stack) * 5, 15);
    }

    /** 使用门槛（tick）。 */
    public static int minimumTicks(ItemStack stack) {
        return minimumSeconds(stack) * 20;
    }

    /** 当前储存时间对应的回溯秒数。 */
    public static int rewindSeconds(ItemStack stack) {
        return getStored(stack) / 20;
    }

    /** 冷却 tick：基础冷却 − 0.1 秒 × 升级次数 − 10 秒 × 品质等级。 */
    public static int cooldownTicks(ItemStack stack) {
        return Math.max(0, Config.cooldownSeconds * 20 - getUpgrades(stack) * 2 - getQuality(stack) * 200);
    }

    public static void handleServerTick(MinecraftServer server) {
        if (++tickCounter % RECORD_INTERVAL_TICKS != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!hasCharm(player)) {
                HISTORIES.remove(player.getUUID());
                continue;
            }
            record(player);
            chargeCharms(player);
        }
    }

    /**
     * 物品栏内所有沙漏随记录一起充能，每个记录周期增加一个快照的时长。
     */
    private static void chargeCharms(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isCharm(stack)) {
                addStored(stack, RECORD_INTERVAL_TICKS);
            }
        }
    }

    /** 读取物品中已储存的时间（tick）。 */
    public static int getStored(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return 0;
        }
        return Math.max(0, Math.min(tag.getInt(CHARGE_TAG), chargeMax(stack)));
    }

    private static void addStored(ItemStack stack, int ticks) {
        int max = chargeMax(stack);
        int stored = getStored(stack);
        if (stored >= max) {
            return;
        }
        stack.getOrCreateTag().putInt(CHARGE_TAG, Math.min(max, stored + ticks));
    }

    /** 使用后清空物品栏内沙漏的充能，需要重新吸收 5 秒。 */
    private static void resetCharge(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isCharm(stack)) {
                stack.getOrCreateTag().putInt(CHARGE_TAG, 0);
            }
        }
    }

    /**
     * 只要物品栏内带有回溯道具就持续记录（不要求拿在手上），
     * 这样玩家可以先用武器击杀生物，再切回道具回溯。
     */
    private static boolean hasCharm(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (isCharm(inventory.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCharm(ItemStack stack) {
        return stack.is(ExampleMod.TIME_REWIND.get());
    }

    private static void record(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Deque<Snapshot> history = HISTORIES.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>());
        // 不因切换维度清空历史：普通及以上品质的沙漏可以跨维度回溯
        history.addLast(capture(player, level));
        int limit = snapshotLimit(player);
        while (history.size() > limit) {
            history.removeFirst();
        }
    }

    /** 按物品栏内沙漏的最大储存上限，决定需要保留多少份快照。 */
    private static int snapshotLimit(ServerPlayer player) {
        int capacity = BASE_SECONDS;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isCharm(stack)) {
                capacity = Math.max(capacity, capacitySeconds(stack));
            }
        }
        return capacity * 20 / RECORD_INTERVAL_TICKS + 1;
    }

    private static Snapshot capture(ServerPlayer player, ServerLevel level) {
        BlockPos center = player.blockPosition();
        int side = RADIUS * 2 + 1;
        int[] states = new int[side * side * side];
        BlockPos min = center.offset(-RADIUS, -RADIUS, -RADIUS);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int index = 0;
        List<BlockEntityState> blockEntities = new ArrayList<>();
        for (int dy = 0; dy < side; dy++) {
            int y = min.getY() + dy;
            for (int dz = 0; dz < side; dz++) {
                for (int dx = 0; dx < side; dx++) {
                    int id = -1;
                    if (y >= minY && y <= maxY) {
                        CURSOR.set(min.getX() + dx, y, min.getZ() + dz);
                        BlockState state = level.getBlockState(CURSOR);
                        id = Block.BLOCK_STATE_REGISTRY.getId(state);
                        if (state.hasBlockEntity()) {
                            BlockEntity blockEntity = level.getBlockEntity(CURSOR);
                            if (blockEntity != null) {
                                blockEntities.add(new BlockEntityState(CURSOR.immutable(),
                                        blockEntity.saveWithoutMetadata()));
                            }
                        }
                    }
                    states[index++] = id;
                }
            }
        }

        AABB area = player.getBoundingBox().inflate(RADIUS);
        List<EntityState> entities = new ArrayList<>();
        for (Entity entity : level.getEntities(player, area, target -> target != player)) {
            entities.add(EntityState.of(entity));
        }

        return new Snapshot(level.dimension(), min, side, states, List.copyOf(blockEntities),
                PlayerState.of(player), List.copyOf(entities));
    }

    /** 回溯结果，用于向玩家区分失败原因。 */
    public enum Result {
        SUCCESS,
        NOT_CHARGED,
        NO_HISTORY,
        WRONG_DIMENSION
    }

    public static Result rewind(ServerPlayer player, ItemStack stack) {
        if (getStored(stack) < minimumTicks(stack)) {
            LOGGER.info("Rewind blocked: not charged (stored={}, need={})",
                    getStored(stack), minimumTicks(stack));
            return Result.NOT_CHARGED;
        }
        Deque<Snapshot> history = HISTORIES.get(player.getUUID());
        // 回溯深度由当前储存时间决定
        int depthSeconds = rewindSeconds(stack);
        int needed = depthSeconds * 20 / RECORD_INTERVAL_TICKS + 1;
        if (history == null || history.size() < needed) {
            LOGGER.info("Rewind blocked: history too short (size={}, need={})",
                    history == null ? 0 : history.size(), needed);
            return Result.NO_HISTORY;
        }
        Snapshot snapshot = snapshotAgo(history, needed);
        if (snapshot == null) {
            return Result.NO_HISTORY;
        }
        ServerLevel currentLevel = player.serverLevel();
        if (!snapshot.dimension().equals(currentLevel.dimension())) {
            // 只有普通及以上品质才具备跨维度回溯能力；回溯深度仍是储存的秒数
            if (getQuality(stack) < 1) {
                LOGGER.info("Rewind blocked: broken hourglass cannot cross dimension (target={}, current={})",
                        snapshot.dimension().location(), currentLevel.dimension().location());
                return Result.WRONG_DIMENSION;
            }
            LOGGER.info("Cross-dimension rewind: {} -> {}", currentLevel.dimension().location(),
                    snapshot.dimension().location());
        }
        ServerLevel targetLevel = player.server.getLevel(snapshot.dimension());
        if (targetLevel == null) {
            return Result.NO_HISTORY;
        }
        // 状态回溯只还原玩家，不改变方块与实体
        boolean stateOnly = getQuality(stack) > 0 && getMode(stack) == MODE_STATE;
        if (!stateOnly) {
            restoreBlocks(targetLevel, snapshot);
            restoreBlockEntities(targetLevel, snapshot);
            restoreEntities(targetLevel, snapshot);
        }
        restorePlayer(player, snapshot.player(), targetLevel);
        resetCharge(player);
        // 回溯后的世界与旧记录不再连续，清空历史，重新累积
        HISTORIES.remove(player.getUUID());

        targetLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.5F);
        targetLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                player.getX(), player.getY() + 1.0D, player.getZ(), 80, 1.2D, 1.2D, 1.2D, 0.3D);
        return Result.SUCCESS;
    }

    /** 取距最新快照 count 个采样间隔的那份（count 为 1 时即最新）。 */
    private static Snapshot snapshotAgo(Deque<Snapshot> history, int count) {
        Iterator<Snapshot> iterator = history.descendingIterator();
        Snapshot result = null;
        for (int i = 0; i < count && iterator.hasNext(); i++) {
            result = iterator.next();
        }
        return result;
    }

    private static void restoreBlocks(ServerLevel level, Snapshot snapshot) {
        int side = snapshot.side();
        BlockPos min = snapshot.min();
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int[] states = snapshot.blockStates();
        int index = 0;
        for (int dy = 0; dy < side; dy++) {
            int y = min.getY() + dy;
            for (int dz = 0; dz < side; dz++) {
                for (int dx = 0; dx < side; dx++) {
                    int id = states[index++];
                    if (id < 0 || y < minY || y > maxY) {
                        continue;
                    }
                    BlockState state = Block.stateById(id);
                    CURSOR.set(min.getX() + dx, y, min.getZ() + dz);
                    if (level.getBlockState(CURSOR) != state) {
                        level.setBlock(CURSOR, state, 2);
                    }
                }
            }
        }
    }

    /**
     * 方块本身由 {@link #restoreBlocks} 还原后，再把箱子、熔炉、告示牌等方块实体的内部数据写回。
     */
    private static void restoreBlockEntities(ServerLevel level, Snapshot snapshot) {
        for (BlockEntityState state : snapshot.blockEntities()) {
            BlockEntity blockEntity = level.getBlockEntity(state.pos());
            if (blockEntity == null) {
                continue;
            }
            blockEntity.load(state.tag().copy());
            blockEntity.setChanged();
        }
    }

    private static void restoreEntities(ServerLevel level, Snapshot snapshot) {
        Set<UUID> snapshotIds = new HashSet<>();
        for (EntityState state : snapshot.entities()) {
            snapshotIds.add(state.uuid());
        }
        Map<UUID, Entity> present = new HashMap<>();
        for (Entity entity : level.getAllEntities()) {
            present.put(entity.getUUID(), entity);
        }
        for (EntityState state : snapshot.entities()) {
            Entity entity = present.get(state.uuid());
            boolean dying = entity instanceof LivingEntity living && living.isDeadOrDying();
            if (entity != null && !dying) {
                moveEntity(entity, state);
                if (entity instanceof LivingEntity living && state.health() > 0.0F) {
                    living.setHealth(Math.min(state.health(), living.getMaxHealth()));
                }
                continue;
            }
            if (entity != null) {
                entity.discard();
            }
            if (state.nbt() != null) {
                respawnEntity(level, state, snapshotIds);
            }
        }
        removeNewLootInArea(level, snapshot, snapshotIds);
    }

    /**
     * 清理回溯区域内、快照中不存在的掉落物与经验球（例如玩家在窗口内丢出的物品）。
     * 玩家背包已随回溯还原，这些新生成的实体必须消失，否则会造成物品复制。
     */
    private static void removeNewLootInArea(ServerLevel level, Snapshot snapshot, Set<UUID> snapshotIds) {
        BlockPos min = snapshot.min();
        int side = snapshot.side();
        AABB area = new AABB(min.getX(), min.getY(), min.getZ(),
                min.getX() + side, min.getY() + side, min.getZ() + side);
        List<Entity> newLoot = new ArrayList<>();
        for (Entity entity : level.getEntities((Entity) null, area,
                target -> target instanceof ItemEntity || target instanceof ExperienceOrb)) {
            if (!snapshotIds.contains(entity.getUUID())) {
                newLoot.add(entity);
            }
        }
        for (Entity entity : newLoot) {
            entity.discard();
        }
    }

    private static void moveEntity(Entity entity, EntityState state) {
        entity.teleportTo(state.x(), state.y(), state.z());
        entity.setYRot(state.yRot());
        entity.setXRot(state.xRot());
    }

    /**
     * 用快照 NBT 重新生成实体：死亡/消失的生物复活，被拾取的掉落物重新落地。
     */
    private static void respawnEntity(ServerLevel level, EntityState state, Set<UUID> snapshotIds) {
        if (state.nbt().contains("Health") && state.health() <= 0.0F) {
            return;
        }
        CompoundTag tag = state.nbt().copy();
        tag.remove("DeathTime");
        tag.remove("HurtTime");
        Entity restored = EntityType.loadEntityRecursive(tag, level, entity -> {
            entity.moveTo(state.x(), state.y(), state.z(), state.yRot(), state.xRot());
            return entity;
        });
        if (restored == null) {
            return;
        }
        restored.setUUID(state.uuid());
        if (restored instanceof LivingEntity living && state.health() > 0.0F) {
            living.setHealth(Math.min(state.health(), living.getMaxHealth()));
        }
        level.addFreshEntity(restored);
        removeNewDrops(level, state, snapshotIds);
    }

    /**
     * 删除复活生物在回溯窗口内新产生的掉落物与经验球，避免“生物复活 + 战利品保留”的双份收益。
     * 仅清理该生物快照位置 8 格内、快照中不存在的新实体。
     */
    private static void removeNewDrops(ServerLevel level, EntityState state, Set<UUID> snapshotIds) {
        AABB area = new AABB(state.x() - 8.0D, state.y() - 8.0D, state.z() - 8.0D,
                state.x() + 8.0D, state.y() + 8.0D, state.z() + 8.0D);
        List<Entity> newLoot = new ArrayList<>();
        for (Entity entity : level.getEntities((Entity) null, area,
                target -> target instanceof ItemEntity || target instanceof ExperienceOrb)) {
            if (!snapshotIds.contains(entity.getUUID())) {
                newLoot.add(entity);
            }
        }
        for (Entity entity : newLoot) {
            entity.discard();
        }
    }

    private static void restorePlayer(ServerPlayer player, PlayerState state, ServerLevel targetLevel) {
        if (player.serverLevel() != targetLevel) {
            // 跨维度回溯：连同维度一起回到快照所在世界
            player.teleportTo(targetLevel, state.x(), state.y(), state.z(), state.yRot(), state.xRot());
        } else {
            player.teleportTo(state.x(), state.y(), state.z());
        }
        player.setYRot(state.yRot());
        player.setXRot(state.xRot());
        player.setYHeadRot(state.yRot());
        player.setHealth(Math.min(state.health(), player.getMaxHealth()));
        player.setAbsorptionAmount(state.absorption());
        FoodData food = player.getFoodData();
        food.setFoodLevel(state.food());
        food.setSaturation(state.saturation());
        food.setExhaustion(state.exhaustion());
        player.setAirSupply(state.air());
        player.setRemainingFireTicks(state.fireTicks());
        player.fallDistance = (float) state.fallDistance();
        player.setDeltaMovement(state.motion());
        player.removeAllEffects();
        for (MobEffectInstance effect : state.effects()) {
            player.addEffect(new MobEffectInstance(effect));
        }
        player.getInventory().clearContent();
        player.getInventory().load(state.inventory());
        player.getInventory().selected = Math.max(0, Math.min(8, state.selectedSlot()));
        player.containerMenu.broadcastChanges();
        player.setExperienceLevels(state.experienceLevel());
        player.experienceProgress = state.experienceProgress();
        player.totalExperience = state.totalExperience();
    }

    public static void forget(UUID playerId) {
        HISTORIES.remove(playerId);
    }

    public static void clearAll() {
        HISTORIES.clear();
    }

    /**
     * Forge 事件桥接：主类构造时通过 MinecraftForge.EVENT_BUS.register(EventHandlers.class) 注册。
     */
    public static final class EventHandlers {

        private EventHandlers() {
        }

        @SubscribeEvent
        public static void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                handleServerTick(event.getServer());
            }
        }

        @SubscribeEvent
        public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            forget(event.getEntity().getUUID());
        }

        @SubscribeEvent
        public static void onServerStopped(ServerStoppedEvent event) {
            clearAll();
        }
    }

    private record Snapshot(ResourceKey<Level> dimension, BlockPos min, int side, int[] blockStates,
                            List<BlockEntityState> blockEntities, PlayerState player,
                            List<EntityState> entities) {
    }

    private record BlockEntityState(BlockPos pos, CompoundTag tag) {
    }

    private record PlayerState(double x, double y, double z, float yRot, float xRot, float health,
                               float absorption, int food, float saturation, float exhaustion, int air,
                               int fireTicks, double fallDistance, Vec3 motion, List<MobEffectInstance> effects,
                               ListTag inventory, int selectedSlot, int experienceLevel,
                               float experienceProgress, int totalExperience) {

        static PlayerState of(ServerPlayer player) {
            List<MobEffectInstance> effects = new ArrayList<>();
            for (MobEffectInstance effect : player.getActiveEffects()) {
                effects.add(new MobEffectInstance(effect));
            }
            ListTag inventory = player.getInventory().save(new ListTag());
            return new PlayerState(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
                    player.getHealth(), player.getAbsorptionAmount(), player.getFoodData().getFoodLevel(),
                    player.getFoodData().getSaturationLevel(), player.getFoodData().getExhaustionLevel(),
                    player.getAirSupply(), player.getRemainingFireTicks(), player.fallDistance,
                    player.getDeltaMovement(), List.copyOf(effects), inventory, player.getInventory().selected,
                    player.experienceLevel, player.experienceProgress, player.totalExperience);
        }
    }

    private record EntityState(UUID uuid, double x, double y, double z, float yRot, float xRot,
                               float health, CompoundTag nbt) {

        static EntityState of(Entity entity) {
            float health = entity instanceof LivingEntity living ? living.getHealth() : 0.0F;
            CompoundTag nbt = null;
            if (entity instanceof LivingEntity || entity instanceof ItemEntity) {
                CompoundTag tag = new CompoundTag();
                entity.saveWithoutId(tag);
                tag.putString("id", EntityType.getKey(entity.getType()).toString());
                nbt = tag;
            }
            return new EntityState(entity.getUUID(), entity.getX(), entity.getY(), entity.getZ(),
                    entity.getYRot(), entity.getXRot(), health, nbt);
        }
    }
}
