package io.github.yanney.cobblemongamble.value;

import java.util.LinkedHashMap;
import java.util.Map;

/** Valeurs de base des matières premières. Tout le reste est déduit des recettes. */
public final class BaseValues {
    public static final Map<String, Double> DEFAULTS = new LinkedHashMap<>();

    private BaseValues() {}

    private static void v(double value, String... ids) {
        for (String id : ids) DEFAULTS.put(id.contains(":") ? id : "minecraft:" + id, value);
    }

    static {
        // Terre, pierre, bois
        v(0.5, "dirt", "sand", "red_sand", "gravel", "cobblestone", "cobbled_deepslate", "netherrack", "stone",
                "deepslate", "granite", "diorite", "andesite", "tuff", "calcite", "end_stone", "clay_ball",
                "snowball", "ice", "short_grass", "wheat_seeds", "stick");
        // Bûche = 4 planches : sinon crafter des planches avant de miser doublait la valeur.
        v(4, "oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "dark_oak_log", "mangrove_log",
                "cherry_log", "crimson_stem", "warped_stem", "bamboo", "sugar_cane", "cactus", "kelp", "vine");
        v(1, "oak_planks", "spruce_planks", "birch_planks", "jungle_planks", "acacia_planks", "dark_oak_planks",
                "mangrove_planks", "cherry_planks", "crimson_planks", "warped_planks", "bamboo_planks");
        // Nourriture et drops de mobs
        v(2, "wheat", "carrot", "potato", "beetroot", "apple", "melon_slice", "pumpkin", "sweet_berries",
                "glow_berries", "cocoa_beans", "egg", "feather", "string", "bone", "rotten_flesh", "leather",
                "white_wool", "ink_sac", "spider_eye", "gunpowder", "slime_ball", "honeycomb", "rabbit_hide",
                "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon", "flint", "red_mushroom",
                "brown_mushroom", "nether_wart", "chorus_fruit", "glow_ink_sac", "phantom_membrane", "scute",
                "armadillo_scute", "turtle_scute");
        v(8, "ender_pearl", "blaze_rod", "ghast_tear", "magma_cream", "prismarine_shard", "prismarine_crystals",
                "rabbit_foot", "nautilus_shell", "breeze_rod");
        // Minerais
        v(4, "coal", "charcoal");
        v(10, "enchanted_book");
        v(3, "redstone", "lapis_lazuli", "glowstone_dust", "quartz", "amethyst_shard");
        v(6, "raw_copper", "copper_ingot");
        v(18, "raw_iron", "iron_ingot");
        v(40, "raw_gold", "gold_ingot");
        v(120, "emerald");
        v(200, "diamond");
        v(900, "netherite_scrap", "ancient_debris");
        v(30, "obsidian", "crying_obsidian");
        // Objets rares sans recette
        v(500, "totem_of_undying", "trident", "heart_of_the_sea", "echo_shard");
        v(2000, "elytra", "nether_star", "heavy_core");
        v(800, "enchanted_golden_apple", "dragon_breath", "shulker_shell", "netherite_upgrade_smithing_template");
        v(15000, "dragon_egg");
        v(150, "saddle", "name_tag", "music_disc_13", "music_disc_cat", "music_disc_blocks", "music_disc_chirp",
                "music_disc_far", "music_disc_mall", "music_disc_mellohi", "music_disc_stal", "music_disc_strad",
                "music_disc_ward", "music_disc_11", "music_disc_wait", "music_disc_otherside", "music_disc_5",
                "music_disc_pigstep", "music_disc_relic", "music_disc_creator", "music_disc_creator_music_box",
                "music_disc_precipice", "trial_key", "goat_horn");
        // Cobblemon (ignoré si l'objet n'existe pas)
        v(5000, "cobblemon:master_ball");
        v(250, "cobblemon:rare_candy", "cobblemon:bottle_cap");
        v(400, "cobblemon:ability_capsule");
        v(1200, "cobblemon:ability_patch", "cobblemon:gold_bottle_cap");
        v(400, "ominous_trial_key", "diamond_horse_armor", "golden_horse_armor", "sniffer_egg");
    }
}
