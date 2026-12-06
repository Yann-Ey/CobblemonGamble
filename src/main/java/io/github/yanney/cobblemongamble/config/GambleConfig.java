package io.github.yanney.cobblemongamble.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Réglages du mod, lus depuis config/cobblemongamble.json (créé au premier lancement).
 */
public class GambleConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static GambleConfig instance = new GambleConfig();

    /** Multiplicateurs proposés dans la machine. */
    public List<Integer> multipliers = new ArrayList<>(List.of(2, 3, 5, 10));
    /** Chance = houseEdge × (valeur misée ÷ valeur cible). */
    public double houseEdge = 0.9;
    public double minChance = 0.001;
    public double maxChance = 0.9;
    /** Écart toléré entre la valeur visée et la valeur réelle d'une cible (0.25 = ±25 %). */
    public double targetTolerance = 0.25;
    /** Nombre de cibles proposées. */
    public int targetCount = 3;
    /** Annonce à tout le serveur à partir de ce multiplicateur. */
    public int broadcastFromMultiplier = 5;
    /** Durée de l'animation de la roue, en ticks (20 ticks = 1 s). */
    public int spinTicks = 80;
    /** Valeur de repli des objets sans recette ni valeur connue, selon leur rareté. */
    public Map<String, Double> rarityFallback = new LinkedHashMap<>(Map.of(
            "common", 4.0, "uncommon", 40.0, "rare", 250.0, "epic", 1500.0));
    /** Valeurs fixées à la main (prioritaires sur le calcul par recettes). */
    public Map<String, Double> valueOverrides = new LinkedHashMap<>();
    /** Multiplicateurs de valeur par objet. */
    public Map<String, Double> valueMultipliers = new LinkedHashMap<>();
    public double globalValueMultiplier = 1.0;
    /** Objets interdits à la mise et jamais proposés comme cible. Accepte "#tag". */
    public List<String> blacklist = new ArrayList<>(List.of(
            "minecraft:dirt", "minecraft:grass_block", "minecraft:short_grass", "minecraft:tall_grass",
            "minecraft:coarse_dirt", "minecraft:rooted_dirt", "minecraft:sand", "minecraft:gravel",
            "#minecraft:flowers", "#minecraft:leaves", "#minecraft:saplings"));

    /** Réglages des Pokémon. */
    public PokemonSettings pokemon = new PokemonSettings();

    /** Valeur par défaut des objets sans recette, par mod (ex : méga-gemmes de Mega Showdown). */
    public Map<String, Double> namespaceFallback = new LinkedHashMap<>(Map.of(
            "mega_showdown", 1500.0, "cobblemon", 6.0));

    public static class PokemonSettings {
        public double valueMultiplier = 1.0;
        public double shinyMultiplier = 10.0;
        public double legendaryMultiplier = 15.0;
        public double mythicalMultiplier = 20.0;
        public double ultraBeastMultiplier = 8.0;
        public boolean allowLegendaryTargets = true;
        /** Niveaux possibles pour un Pokémon gagné. */
        public int minTargetLevel = 5;
        public int maxTargetLevel = 100;
        /** Gain de niveaux de la mutation « Niveau + ». */
        public int levelUpAmount = 10;
        /** Espèces jamais proposées, ex : "cobblemon:arceus". */
        public List<String> blacklist = new ArrayList<>();
    }

    public static GambleConfig get() {
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve(CobblemonGamble.MOD_ID + ".json");
    }

    public static void load() {
        Path p = path();
        try {
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p)) {
                    GambleConfig loaded = GSON.fromJson(r, GambleConfig.class);
                    if (loaded != null) instance = loaded;
                }
            }
            save();
        } catch (Exception e) {
            CobblemonGamble.LOGGER.error("Impossible de lire {}, valeurs par défaut utilisées", p, e);
            instance = new GambleConfig();
        }
    }

    public static void save() {
        try {
            Files.createDirectories(path().getParent());
            try (Writer w = Files.newBufferedWriter(path())) {
                GSON.toJson(instance, w);
            }
        } catch (Exception e) {
            CobblemonGamble.LOGGER.error("Impossible d'écrire la config", e);
        }
    }
}
