package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public class BlockSpeechMatcher {

    private record PhraseEntry(String blockPath, Pattern pattern) {}
    private record RuleEntry(Pattern pattern, List<String> blockPaths) {}

    private final List<PhraseEntry> phraseEntries;
    private final List<RuleEntry> ruleEntries;

    public BlockSpeechMatcher() {
        Map<String, String> spokenToPath = new LinkedHashMap<>();
        List<String> allPaths = new ArrayList<>();

        for (Map.Entry<ResourceKey<Block>, Block> entry : BuiltInRegistries.BLOCK.entrySet()) {
            Block block = entry.getValue();
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR || block == Blocks.BEDROCK) {
                continue;
            }
            Identifier id = entry.getKey().identifier();
            String path = id.getPath();
            allPaths.add(path);

            String spoken = path.replace('_', ' ').trim();
            if (spoken.length() >= 4) {
                spokenToPath.putIfAbsent(spoken, path);
            }
        }

        this.phraseEntries = spokenToPath.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed())
                .map(e -> new PhraseEntry(
                        e.getValue(),
                        Pattern.compile("\\b" + Pattern.quote(e.getKey()) + "\\b")
                ))
                .toList();

        Map<String, Predicate<String>> predicates = buildCategoryPredicates();
        Map<String, List<String>> synonymsToPaths = buildSynonymDictionary(allPaths, predicates);

        this.ruleEntries = synonymsToPaths.entrySet().stream()
                .filter(e -> !e.getValue().isEmpty())
                .sorted(Comparator.comparingInt((Map.Entry<String, List<String>> e) -> e.getKey().length()).reversed())
                .map(e -> new RuleEntry(
                        Pattern.compile("\\b" + Pattern.quote(e.getKey()) + "\\b"),
                        e.getValue()
                ))
                .toList();
    }

    public List<String> matchBlockPaths(String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return List.of();
        }

        String normalized = transcript.toLowerCase().replaceAll("[^a-z0-9 ]+", " ");
        Set<String> matched = new LinkedHashSet<>();

        for (RuleEntry rule : ruleEntries) {
            if (rule.pattern().matcher(normalized).find()) {
                matched.addAll(rule.blockPaths());
            }
        }

        for (PhraseEntry entry : phraseEntries) {
            if (entry.pattern().matcher(normalized).find()) {
                matched.add(entry.blockPath());
            }
        }

        return List.copyOf(matched);
    }

    private Map<String, Predicate<String>> buildCategoryPredicates() {
        Map<String, Predicate<String>> map = new LinkedHashMap<>();

        map.put("wood", p -> p.contains("_log") || p.contains("_wood") || p.contains("_planks")
                || p.contains("_stem") || p.contains("_hyphae") || p.contains("bamboo_block"));
        map.put("leaves", p -> p.contains("_leaves") || p.contains("azalea_leaves") || p.contains("wart_block") || p.contains("shroomlight"));
        map.put("dirt", p -> p.contains("dirt") || p.contains("mud") || p.contains("podzol") || p.contains("mycelium")
                || p.contains("grass_block") || p.contains("farmland") || p.contains("rooted_dirt") || p.contains("moss_block"));
        map.put("rock", p -> p.equals("stone") || p.contains("cobblestone") || p.contains("deepslate")
                || p.contains("granite") || p.contains("diorite") || p.contains("andesite")
                || p.contains("tuff") || p.contains("basalt") || p.contains("blackstone") || p.contains("netherrack") || p.contains("end_stone"));
        map.put("ore", p -> p.contains("_ore") || p.equals("ancient_debris"));
        map.put("iron", p -> p.contains("iron"));
        map.put("gold", p -> p.contains("gold"));
        map.put("diamond", p -> p.contains("diamond"));
        map.put("emerald", p -> p.contains("emerald"));
        map.put("copper", p -> p.contains("copper"));
        map.put("coal", p -> p.contains("coal"));
        map.put("lapis", p -> p.contains("lapis"));
        map.put("quartz", p -> p.contains("quartz"));
        map.put("redstone", p -> p.contains("redstone") || p.contains("observer") || p.contains("piston")
                || p.contains("comparator") || p.contains("repeater") || p.contains("hopper") || p.contains("dispenser") || p.contains("dropper"));
        map.put("sand", p -> p.contains("sand") || p.equals("gravel") || p.equals("clay"));
        map.put("stone_bricks", p -> p.contains("brick"));
        map.put("glass", p -> p.contains("glass"));
        map.put("wool", p -> p.contains("wool") || p.contains("carpet"));
        map.put("terracotta", p -> p.contains("terracotta") || p.contains("glazed_terracotta"));
        map.put("concrete", p -> p.contains("concrete"));
        map.put("flowers", p -> p.contains("flower") || p.contains("tulip") || p.contains("orchid")
                || p.contains("allium") || p.contains("poppy") || p.contains("dandelion") || p.contains("daisy") || p.contains("rose"));
        map.put("plants", p -> p.contains("grass") || p.contains("fern") || p.contains("vine")
                || p.contains("moss") || p.contains("kelp") || p.contains("bamboo") || p.contains("sapling") || p.contains("mushroom"));
        map.put("water", p -> p.equals("water") || p.contains("ice") || p.contains("snow") || p.contains("coral"));
        map.put("lava", p -> p.equals("lava") || p.contains("magma"));
        map.put("nether", p -> p.contains("nether") || p.contains("crimson") || p.contains("warped")
                || p.contains("basalt") || p.contains("blackstone") || p.contains("soul_") || p.contains("glowstone"));
        map.put("end", p -> p.contains("end_stone") || p.contains("purpur") || p.contains("chorus"));
        map.put("doors", p -> p.contains("door") || p.contains("trapdoor") || p.contains("fence_gate"));
        map.put("fences", p -> p.contains("fence") || p.contains("wall"));
        map.put("stairs_slabs", p -> p.contains("stairs") || p.contains("slab"));
        map.put("lights", p -> p.contains("torch") || p.contains("lantern") || p.contains("lamp")
                || p.contains("glowstone") || p.contains("froglight") || p.contains("sea_lantern") || p.contains("candle"));
        map.put("chests", p -> p.contains("chest") || p.contains("barrel") || p.contains("shulker_box"));
        map.put("crops", p -> p.contains("wheat") || p.contains("carrot") || p.contains("potato")
                || p.contains("beetroot") || p.contains("melon") || p.contains("pumpkin") || p.contains("sugar_cane") || p.contains("cactus"));
        map.put("sculk", p -> p.contains("sculk"));

        return map;
    }

    private Map<String, List<String>> buildSynonymDictionary(List<String> allPaths, Map<String, Predicate<String>> predicates) {
        Map<String, String> termToCategory = new LinkedHashMap<>();

        // Wood & forestry
        addTerms(termToCategory, "wood", "wood", "woods", "log", "logs", "plank", "planks", "timber", "lumber",
                "bark", "tree", "trees", "trunk", "trunks", "board", "boards", "oak", "spruce", "birch", "jungle",
                "acacia", "dark oak", "mangrove", "cherry", "pale oak", "bamboo");
        addTerms(termToCategory, "leaves", "leaves", "leaf", "foliage", "canopy", "bush", "bushes", "hedge", "hedges");

        // Ground, mud & rock
        addTerms(termToCategory, "dirt", "dirt", "mud", "muddy", "soil", "ground", "earth", "sod", "turf", "loam",
                "muck", "sludge", "compost", "topsoil", "podzol", "mycelium", "farmland");
        addTerms(termToCategory, "rock", "rock", "rocks", "stone", "stones", "cobble", "cobblestone", "rubble",
                "boulder", "boulders", "pebble", "pebbles", "crag", "cliff", "cave", "caves", "granite", "diorite",
                "andesite", "deepslate", "slate", "basalt", "blackstone", "tuff");

        // Ores & metals
        addTerms(termToCategory, "ore", "ore", "ores", "vein", "veins", "mineral", "minerals", "mining", "mine");
        addTerms(termToCategory, "iron", "iron", "irons", "steel", "metal", "metals", "alloy", "ingot", "hardware");
        addTerms(termToCategory, "gold", "gold", "golds", "golden", "gilded", "bullion", "treasure");
        addTerms(termToCategory, "diamond", "diamond", "diamonds", "gem", "gems", "jewel", "jewels", "bling");
        addTerms(termToCategory, "emerald", "emerald", "emeralds", "jade");
        addTerms(termToCategory, "copper", "copper", "coppers", "bronze", "oxidized", "patina");
        addTerms(termToCategory, "coal", "coal", "coals", "charcoal", "carbon", "fuel", "soot");
        addTerms(termToCategory, "lapis", "lapis", "lazuli", "blue dye");
        addTerms(termToCategory, "quartz", "quartz", "crystal", "crystals");

        // Redstone & tech
        addTerms(termToCategory, "redstone", "redstone", "wire", "wiring", "circuit", "circuits", "machinery",
                "machine", "machines", "automation", " contraption", "piston", "pistons", "observer", "observers",
                "hopper", "hoppers", "repeater", "comparator", "dispenser", "dropper");

        // Sand, gravel, clay, glass, wool, concrete, terracotta
        addTerms(termToCategory, "sand", "sand", "sands", "sandy", "beach", "desert", "dune", "dunes",
                "gravel", "pebbles", "clay", "clays");
        addTerms(termToCategory, "glass", "glass", "glasses", "pane", "panes", "window", "windows", "tinted");
        addTerms(termToCategory, "wool", "wool", "wools", "fabric", "cloth", "yarn", "fleece", "carpet", "carpets", "rug", "rugs");
        addTerms(termToCategory, "concrete", "concrete", "cement", "concretes");
        addTerms(termToCategory, "terracotta", "terracotta", "ceramic", "ceramics", "clayware", "pottery");
        addTerms(termToCategory, "stone_bricks", "brick", "bricks", "masonry", "tiles", "tile");

        // Flora, water, lava, dimensions, structures, lighting, storage, crops, sculk
        addTerms(termToCategory, "flowers", "flower", "flowers", "blossom", "blossoms", "petal", "petals", "floral",
                "tulip", "tulips", "orchid", "orchids", "poppy", "poppies", "dandelion", "daisy", "daisies", "rose", "roses");
        addTerms(termToCategory, "plants", "plant", "plants", "grass", "grasses", "weed", "weeds", "fern", "ferns",
                "vine", "vines", "ivy", "moss", "mossy", "kelp", "seaweed", "algae", "mushroom", "mushrooms", "shroom", "shrooms", "sapling", "saplings");
        addTerms(termToCategory, "water", "water", "waters", "ocean", "sea", "lake", "river", "pond", "wet",
                "ice", "ices", "frozen", "frost", "snow", "snowy", "blizzard", "coral", "corals", "reef");
        addTerms(termToCategory, "lava", "lava", "lavas", "magma", "molten", "heat", "hot", "fire", "inferno");
        addTerms(termToCategory, "nether", "nether", "hell", "underworld", "crimson", "warped", "soul", "souls", "glowstone");
        addTerms(termToCategory, "end", "end", "ender", "void", "purpur", "chorus");
        addTerms(termToCategory, "doors", "door", "doors", "doorway", "trapdoor", "trapdoors", "hatch", "hatches", "gate", "gates");
        addTerms(termToCategory, "fences", "fence", "fences", "wall", "walls", "railing", "railings", "barrier", "barriers");
        addTerms(termToCategory, "stairs_slabs", "stairs", "stair", "steps", "step", "slab", "slabs", "half slab", "ledge");
        addTerms(termToCategory, "lights", "light", "lights", "lighting", "lamp", "lamps", "torch", "torches",
                "lantern", "lanterns", "glow", "bright", "candle", "candles", "froglight");
        addTerms(termToCategory, "chests", "chest", "chests", "storage", "crate", "crates", "box", "boxes",
                "barrel", "barrels", "shulker", "shulkers", "loot");
        addTerms(termToCategory, "crops", "crop", "crops", "farm", "farming", "harvest", "food", "veggies", "vegetables",
                "wheat", "carrots", "carrot", "potatoes", "potato", "melon", "melons", "pumpkin", "pumpkins", "cactus", "cacti");
        addTerms(termToCategory, "sculk", "sculk", "warden", "deep dark", "sensor", "shrieker", "catalyst");

        Map<String, List<String>> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : termToCategory.entrySet()) {
            String term = entry.getKey().trim();
            Predicate<String> pred = predicates.get(entry.getValue());
            if (pred != null) {
                List<String> matching = allPaths.stream().filter(pred).toList();
                resolved.put(term, matching);
            }
        }
        return resolved;
    }

    private void addTerms(Map<String, String> target, String category, String... terms) {
        for (String term : terms) {
            target.putIfAbsent(term.trim(), category);
        }
    }
}