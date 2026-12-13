package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class BlockSpeechMatcher {

    private final List<PhraseEntry> entries;

    public BlockSpeechMatcher() {
        Map<String, String> spokenToPath = new LinkedHashMap<>();

        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : BuiltInRegistries.BLOCK.entrySet()) {
            Block block = entry.getValue();
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR || block == Blocks.BEDROCK) {
                continue;
            }
            Identifier id = entry.getKey().identifier();
            String path = id.getPath();
            String spoken = path.replace('_', ' ').trim();

            // Skip super short words that cause constant accidental hits in casual speech
            if (spoken.length() < 4) {
                continue;
            }
            spokenToPath.putIfAbsent(spoken, path);
        }

        // Match longer phrases first (e.g. "diamond ore" before "diamond" or "ore")
        this.entries = spokenToPath.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed())
                .map(e -> new PhraseEntry(
                        e.getValue(),
                        Pattern.compile("\\b" + Pattern.quote(e.getKey()) + "\\b")
                ))
                .toList();
    }

    /**
     * Returns the Minecraft block registry path (e.g. "stone", "oak_planks") if matched in transcript, or null.
     */
    public String matchBlockPath(String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return null;
        }
        String normalized = transcript.toLowerCase().replaceAll("[^a-z0-9 ]+", " ");
        for (PhraseEntry entry : entries) {
            if (entry.pattern().matcher(normalized).find()) {
                return entry.blockPath();
            }
        }
        return null;
    }

    private record PhraseEntry(String blockPath, Pattern pattern) {}
}