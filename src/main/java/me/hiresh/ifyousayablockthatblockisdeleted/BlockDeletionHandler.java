package me.hiresh.ifyousayablockthatblockisdeleted;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class BlockDeletionHandler {

    private static final int RADIUS = 24;
    private static final int BLOCKS_PER_TICK = 2000;
    private static final Deque<PendingDeletion> QUEUE = new ArrayDeque<>();

    private record PendingDeletion(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer triggerPlayer,
            String triggerLabel,
            Deque<BlockPos> positions,
            Set<Block> targets,
            int deletedSoFar
    ) {}

    public static void register() {
        PayloadTypeRegistry.playC2S().register(DeleteBlocksPayload.TYPE, DeleteBlocksPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(DeleteBlocksPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            MinecraftServer server = context.server();
            server.execute(() -> enqueueDeletion(server, player, payload.blockPaths()));
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> tickQueue());
    }

    private static void enqueueDeletion(MinecraftServer server, ServerPlayer player, List<String> blockPaths) {
        if (player == null || blockPaths == null || blockPaths.isEmpty()) {
            return;
        }

        Set<Block> targetBlocks = new HashSet<>();
        for (String blockPath : blockPaths) {
            if (blockPath == null || blockPath.isBlank()) {
                continue;
            }
            Identifier blockId = Identifier.tryParse(blockPath.contains(":") ? blockPath : "minecraft:" + blockPath);
            if (blockId != null && BuiltInRegistries.BLOCK.containsKey(blockId)) {
                Block block = BuiltInRegistries.BLOCK.getValue(blockId);
                if (block != Blocks.AIR && block != Blocks.CAVE_AIR && block != Blocks.VOID_AIR && block != Blocks.BEDROCK) {
                    targetBlocks.add(block);
                }
            }
        }

        if (targetBlocks.isEmpty()) {
            return;
        }

        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        Deque<BlockPos> candidates = new ArrayDeque<>();

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    candidates.add(center.offset(dx, dy, dz));
                }
            }
        }

        String label = blockPaths.size() == 1
                ? blockPaths.get(0).replace('_', ' ')
                : blockPaths.size() + " block types";

        QUEUE.addLast(new PendingDeletion(server, level, player, label, candidates, targetBlocks, 0));
    }

    private static void tickQueue() {
        if (QUEUE.isEmpty()) {
            return;
        }

        int budget = BLOCKS_PER_TICK;

        while (budget > 0 && !QUEUE.isEmpty()) {
            PendingDeletion current = QUEUE.peekFirst();
            int deleted = current.deletedSoFar();

            while (budget > 0 && !current.positions().isEmpty()) {
                BlockPos pos = current.positions().pollFirst();
                budget--;

                BlockState state = current.level().getBlockState(pos);
                if (current.targets().contains(state.getBlock())) {
                    current.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    deleted++;
                }
            }

            if (current.positions().isEmpty()) {
                QUEUE.pollFirst();
                if (deleted > 0) {
                    String playerName = current.triggerPlayer() != null
                            ? current.triggerPlayer().getName().getString()
                            : "Someone";

                    System.out.println("[IfYouSayABlock] Deleted " + deleted + "x (" + current.triggerLabel() + ") near " + playerName);

                    Component message = Component.literal("[Voice Delete] ")
                            .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                            .append(Component.literal(playerName + " wiped " + deleted + " " + current.triggerLabel() + " blocks!")
                                    .withStyle(ChatFormatting.YELLOW));

                    current.server().getPlayerList().broadcastSystemMessage(message, false);
                }
            } else {
                QUEUE.pollFirst();
                QUEUE.addFirst(new PendingDeletion(
                        current.server(),
                        current.level(),
                        current.triggerPlayer(),
                        current.triggerLabel(),
                        current.positions(),
                        current.targets(),
                        deleted
                ));
            }
        }
    }
}