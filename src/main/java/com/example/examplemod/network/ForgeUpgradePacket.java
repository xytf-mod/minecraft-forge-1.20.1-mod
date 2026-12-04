package com.example.examplemod.network;

import com.example.examplemod.block.ArtifactForgeBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * 客户端请求：把锻造台里的神器一键升级到指定阶位与强化级数。
 */
public record ForgeUpgradePacket(BlockPos pos, int tier, int level) {

    public static void encode(ForgeUpgradePacket packet, FriendlyByteBuf buf) {
        buf.writeBlockPos(packet.pos);
        buf.writeVarInt(packet.tier);
        buf.writeVarInt(packet.level);
    }

    public static ForgeUpgradePacket decode(FriendlyByteBuf buf) {
        return new ForgeUpgradePacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(ForgeUpgradePacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player == null) {
            return;
        }
        if (!player.blockPosition().closerThan(packet.pos, 64)
                || !(player.level().getBlockEntity(packet.pos) instanceof ArtifactForgeBlockEntity forge)
                || !forge.stillValid(player)) {
            return;
        }
        forge.applyAutoUpgrade(player, packet.tier, packet.level);
    }
}
