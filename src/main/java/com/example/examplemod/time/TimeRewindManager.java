package com.example.examplemod.time;

import com.example.examplemod.ExampleMod;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 记录持有“时间回溯”道具的玩家周围状态，并在使用时还原到 5 秒前。
 */
public final class TimeRewindManager {

    /** 每 5 tick（0.25 秒）采样一次。 */
    public static final int RECORD_INTERVAL_TICKS = 5;
    /** 保留 21 个采样点，最老的一个正好是 100 tick（5 秒）前。 */
    public static final int SNAPSHOT_COUNT = 21;
    /** 以玩家为中心的还原半径（方块）。 */
    public static final int RADIUS = 16;
    /** 使用冷却由服务端配置 cooldownSeconds 决定（默认 60 秒）。 */

    private static final Map<UUID, Deque<Snapshot>> HISTORIES = new HashMap<>();
    /** 时间沙漏充满所需的记录时长（tick），与回溯窗口一致。 */
    public static final int CHARGE_TICKS = SNAPSHOT_COUNT * RECORD_INTERVAL_TICKS;
    /** 物品 NBT 中已储存时间的键名。 */
    public static final String CHARGE_TAG = "StoredTime";

    private static final MutableBlockPos CURSOR = new MutableBlockPos();
    private static int tickCounter;

    private TimeRewindManager() {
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
        return Math.max(0, Math.min(tag.getInt(CHARGE_TAG), CHARGE_TICKS));
    }

    private static void addStored(ItemStack stack, int ticks) {
        int stored = getStored(stack);
        if (stored >= CHARGE_TICKS) {
            return;
        }
        stack.getOrCreateTag().putInt(CHARGE_TAG, Math.min(CHARGE_TICKS, stored + ticks));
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
        if (!history.isEmpty() && !history.peekLast().dimension().equals(level.dimension())) {
            history.clear();
        }
        history.addLast(capture(player, level));
        while (history.size() > SNAPSHOT_COUNT) {
            history.removeFirst();
        }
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
        if (getStored(stack) < CHARGE_TICKS) {
            return Result.NOT_CHARGED;
        }
        Deque<Snapshot> history = HISTORIES.get(player.getUUID());
        if (history == null || history.size() < SNAPSHOT_COUNT) {
            return Result.NO_HISTORY;
        }
        Snapshot snapshot = history.peekFirst();
        ServerLevel level = player.serverLevel();
        if (!snapshot.dimension().equals(level.dimension())) {
            return Result.WRONG_DIMENSION;
        }

        restoreBlocks(level, snapshot);
        restoreBlockEntities(level, snapshot);
        restoreEntities(level, snapshot);
        restorePlayer(player, snapshot.player());
        resetCharge(player);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.5F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                player.getX(), player.getY() + 1.0D, player.getZ(), 80, 1.2D, 1.2D, 1.2D, 0.3D);
        return Result.SUCCESS;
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
        int windowTicks = SNAPSHOT_COUNT * RECORD_INTERVAL_TICKS;
        AABB area = new AABB(state.x() - 8.0D, state.y() - 8.0D, state.z() - 8.0D,
                state.x() + 8.0D, state.y() + 8.0D, state.z() + 8.0D);
        List<Entity> newLoot = new ArrayList<>();
        for (Entity entity : level.getEntities((Entity) null, area,
                target -> target instanceof ItemEntity || target instanceof ExperienceOrb)) {
            if (entity.tickCount <= windowTicks && !snapshotIds.contains(entity.getUUID())) {
                newLoot.add(entity);
            }
        }
        for (Entity entity : newLoot) {
            entity.discard();
        }
    }

    private static void restorePlayer(ServerPlayer player, PlayerState state) {
        player.teleportTo(state.x(), state.y(), state.z());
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
