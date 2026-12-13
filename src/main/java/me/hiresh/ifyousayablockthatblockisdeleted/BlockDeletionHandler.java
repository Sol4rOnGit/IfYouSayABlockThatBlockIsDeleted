package me.hiresh.ifyousayablockthatblockisdeleted;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class BlockDeletionHandler {

    private static final int RADIUS = 8;

    public static void register() {
        PayloadTypeRegistry.playC2S().register(DeleteBlocksPayload.TYPE, DeleteBlocksPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(DeleteBlocksPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> deleteNearbyBlocks(player, payload.blockPath()));
        });
    }

    private static void deleteNearbyBlocks(ServerPlayer player, String blockPath) {
        if (player == null || blockPath == null || blockPath.isBlank()) {
            return;
        }

        Identifier blockId = Identifier.tryParse(blockPath.contains(":") ? blockPath : "minecraft:" + blockPath);
        if (blockId == null || !BuiltInRegistries.BLOCK.containsKey(blockId)) {
            return;
        }

        Block targetBlock = BuiltInRegistries.BLOCK.getValue(blockId);
        if (targetBlock == Blocks.AIR || targetBlock == Blocks.CAVE_AIR || targetBlock == Blocks.VOID_AIR || targetBlock == Blocks.BEDROCK) {
            return;
        }

        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        int removed = 0;

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(targetBlock)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                        removed++;
                    }
                }
            }
        }

        if (removed > 0) {
            System.out.println("[IfYouSayABlock] Deleted " + removed + "x " + blockId.getPath() + " near " + player.getName().getString());
        }
    }
}