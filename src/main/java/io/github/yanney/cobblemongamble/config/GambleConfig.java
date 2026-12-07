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
    /**
     * Valeur de chaque niveau d'enchantement, multipliée par le coût à l'enclume de l'enchantement (1 à 8).
     * Gardée basse : les enchantements se fabriquent avec de l'XP. Les malédictions ne valent rien.
     */
    public double enchantmentValue = 6.0;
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

    /** Réglages de la partie (menu de départ, chrono, arène). */
    public GameSettings game = new GameSettings();

    /** Happy hour, classement, duels, œuf mystère. */
    public FunSettings fun = new FunSettings();

    public static class FunSettings {
        /** Pendant la happy hour, toutes les chances sont multipliées par ce facteur. */
        /** Bonus de chance pendant la happy hour. Gardé sous 1/houseEdge pour que la maison ne perde pas en moyenne. */
        public double happyHourBoost = 1.1;
        public int happyHourMinutes = 5;
        /** La happy hour démarre au hasard entre ces fractions de la partie. */
        public double happyHourEarliest = 0.2;
        public double happyHourLatest = 0.8;
        /** Classement : valeur de l'équipe dans la barre latérale pendant la partie. */
        public boolean leaderboard = true;
        /** Chance qu'un œuf mystère soit proposé parmi les cibles. */
        public double mysteryEggChance = 0.5;
        /** L'œuf mystère donne un Pokémon valant entre min et max fois la valeur visée. */
        public double mysteryEggMin = 0.5;
        public double mysteryEggMax = 1.5;
        /** Durée de validité d'une demande de duel, en secondes. */
        public int duelTimeoutSeconds = 60;
        /** Résumé de fin de partie (plus gros gain, plus grosse perte, joueur le plus chanceux). */
        public boolean endOfGameStats = true;
        /** Happy hour pendant la partie. */
        public boolean happyHour = true;
        /** Bonus et malus qui tombent sur la roue. */
        public boolean wheelTwists = true;
        /** Un tirage sur N déclenche un bonus ou un malus. */
        public int twistOneIn = 8;
        /** Part des bonus parmi les twists (0 à 1, le reste : malus). */
        public double twistBonusShare = 0.5;
        /** Durée de « Main chaude » et « Malédiction », en secondes. */
        public int twistEffectSeconds = 120;
        /** Chance en plus (Main chaude) ou en moins (Malédiction) : 0.1 = ±10 %. */
        public double twistLuck = 0.10;
        /** Twists désactivés, par identifiant (jackpot, free_spin, shiny, hot_streak, curse, tax, team_rocket, dizzy). */
        public List<String> disabledTwists = new ArrayList<>();
        /** Événements généraux pendant la partie (tempête de twists, pluie d'étoiles, raid Rocket). */
        public boolean globalEvents = true;
        public int eventsPerGame = 2;
        public int eventMinutes = 3;
    }

    public static class GameSettings {
        public int defaultMinutes = 90;
        public int minMinutes = 1;
        public int maxMinutes = 180;
        /** Kit de départ : id d'objet → quantité (ignoré si l'objet n'existe pas). */
        public Map<String, Integer> starterKit = new LinkedHashMap<>(Map.of(
                "cobblemongamble:gamble_dex", 1,
                "cobblemon:poke_ball", 5,
                "cobblemon:potion", 3,
                "minecraft:bread", 8));
        /** Demander le choix du starter Cobblemon aux joueurs sans Pokémon. */
        public boolean offerStarter = true;
        /** Niveau de tous les Pokémon dans l'arène. */
        public int arenaLevel = 50;
        public boolean healInArena = true;
        /** Position de l'arène (définie avec /gamble setarena). */
        public String arenaDimension = "minecraft:overworld";
        public double arenaX = 0;
        public double arenaY = 100;
        public double arenaZ = 0;
        public boolean arenaSet = false;
        /** Décompte (en secondes) affiché avant la téléportation dans l'arène. */
        public int arenaCountdownSeconds = 10;
        /**
         * Arène copiée d'une map (/gamble arena save) : config/cobblemongamble/arenas/&lt;arenaStructure&gt;.nbt.
         * Si le fichier existe, elle est recollée centrée sur arenaStructureX/Z à chaque fin de partie
         * (dans arenaDimension) et les joueurs y sont téléportés ; sinon on utilise /gamble setarena.
         */
        public boolean useArenaStructure = true;
        public String arenaStructure = "arena";
        public int arenaStructureX = 0;
        public int arenaStructureZ = 0;
        /**
         * Hauteur du bas de l'arène recollée. -1 = automatique : dans le ciel (Y 200 si elle tient), pour ne jamais
         * écraser le spawn ou les constructions autour de 0,0.
         */
        public int arenaStructureY = -1;
    }

    public static class PokemonSettings {
        public double valueMultiplier = 1.0;
        public double shinyMultiplier = 10.0;
        public double legendaryMultiplier = 15.0;
        public double mythicalMultiplier = 20.0;
        public double ultraBeastMultiplier = 8.0;
        public boolean allowLegendaryTargets = true;
        /**
         * Niveau des Pokémon gagnés. Il ne compte pas dans leur valeur :
         * tout le monde passe au même niveau dans l'arène.
         */
        public int targetLevel = 50;
        /** Espèces jamais proposées, ex : "cobblemon:arceus". */
        public List<String> blacklist = new ArrayList<>();
    }

    /** Corrige les valeurs impossibles (négatives, min > max…) pour éviter des chances absurdes ou des crashs. */
    private void sanitize() {
        houseEdge = clamp(houseEdge, 0.01, 1.0);
        maxChance = clamp(maxChance, 0.01, 1.0);
        minChance = clamp(minChance, 0.0, maxChance);
        targetTolerance = clamp(targetTolerance, 0.0, 1.0);
        targetCount = Math.max(1, targetCount);
        spinTicks = Math.max(20, spinTicks);
        if (multipliers == null || multipliers.isEmpty()) multipliers = new ArrayList<>(List.of(2, 3, 5, 10));
        multipliers.removeIf(m -> m == null || m < 1);
        if (multipliers.isEmpty()) multipliers.add(2);
        if (fun == null) fun = new FunSettings();
        fun.happyHourBoost = clamp(fun.happyHourBoost, 0.1, 10);
        fun.happyHourMinutes = Math.max(1, fun.happyHourMinutes);
        fun.happyHourEarliest = clamp(fun.happyHourEarliest, 0, 1);
        fun.happyHourLatest = clamp(fun.happyHourLatest, fun.happyHourEarliest, 1);
        fun.mysteryEggChance = clamp(fun.mysteryEggChance, 0, 1);
        fun.mysteryEggMin = clamp(fun.mysteryEggMin, 0.05, 100);
        fun.mysteryEggMax = clamp(fun.mysteryEggMax, fun.mysteryEggMin, 100);
        fun.duelTimeoutSeconds = Math.max(5, fun.duelTimeoutSeconds);
        fun.twistOneIn = Math.max(1, Math.min(1000, fun.twistOneIn));
        fun.twistBonusShare = clamp(fun.twistBonusShare, 0, 1);
        fun.twistEffectSeconds = Math.max(5, Math.min(3600, fun.twistEffectSeconds));
        fun.twistLuck = clamp(fun.twistLuck, 0, 0.5);
        if (fun.disabledTwists == null) fun.disabledTwists = new ArrayList<>();
        fun.eventsPerGame = Math.max(0, Math.min(20, fun.eventsPerGame));
        fun.eventMinutes = Math.max(1, Math.min(60, fun.eventMinutes));
        if (game == null) game = new GameSettings();
        game.minMinutes = Math.max(1, game.minMinutes);
        game.maxMinutes = Math.max(game.minMinutes, game.maxMinutes);
        game.defaultMinutes = Math.max(game.minMinutes, Math.min(game.maxMinutes, game.defaultMinutes));
        game.arenaLevel = Math.max(1, Math.min(100, game.arenaLevel));
        if (pokemon == null) pokemon = new PokemonSettings();
        pokemon.targetLevel = Math.max(1, Math.min(100, pokemon.targetLevel));
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    /** Après une modification depuis le menu : corrige les valeurs puis enregistre. */
    public static void applyAndSave() {
        instance.sanitize();
        save();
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
            instance.sanitize();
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
