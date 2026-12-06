package io.github.yanney.cobblemongamble.pokemon;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.cobblemongamble.config.GambleConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Valeur d'un Pokémon :
 * V = BST² / 100 × R(rareté) × (1 + niveau / 100) × (0,75 + IV total / 372) × (10 si shiny).
 * La rareté vient des étiquettes Cobblemon (légendaire, fabuleux…) puis du taux de capture.
 */
public final class PokemonValues {
    private static final Stat[] MAIN_STATS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE,
            Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};

    private PokemonValues() {}

    public static int bst(Species species) {
        int total = 0;
        for (Map.Entry<Stat, Integer> e : species.getBaseStats().entrySet()) total += e.getValue();
        return total;
    }

    public static double rarity(Species species) {
        GambleConfig.PokemonSettings cfg = GambleConfig.get().pokemon;
        Set<String> labels = species.getLabels();
        if (labels.contains("mythical")) return cfg.mythicalMultiplier;
        if (labels.contains("legendary")) return cfg.legendaryMultiplier;
        if (labels.contains("ultra_beast") || labels.contains("paradox")) return cfg.ultraBeastMultiplier;
        int catchRate = species.getCatchRate();
        if (catchRate >= 190) return 1.0;   // commun
        if (catchRate >= 120) return 1.5;   // peu commun
        if (catchRate >= 60) return 2.5;    // rare
        return 4.0;                          // ultra-rare
    }

    public static double baseValue(Species species) {
        double bst = bst(species);
        return bst * bst / 100.0 * rarity(species) * GambleConfig.get().pokemon.valueMultiplier;
    }

    public static int ivTotal(Pokemon pokemon) {
        int total = 0;
        for (Stat s : MAIN_STATS) {
            Integer v = pokemon.getIvs().get(s);
            total += v == null ? 0 : v;
        }
        return total;
    }

    public static double ivFactor(int ivTotal) {
        return 0.75 + ivTotal / 372.0;
    }

    public static double value(Species species, int level, int ivTotal, boolean shiny) {
        double v = baseValue(species) * (1 + level / 100.0) * ivFactor(ivTotal);
        if (shiny) v *= GambleConfig.get().pokemon.shinyMultiplier;
        return v;
    }

    public static double value(Pokemon pokemon) {
        return value(pokemon.getSpecies(), pokemon.getLevel(), ivTotal(pokemon), pokemon.getShiny());
    }

    public static Stat[] mainStats() {
        return MAIN_STATS;
    }

    /** Espèces pouvant être gagnées. */
    public static List<Species> targetSpecies() {
        GambleConfig.PokemonSettings cfg = GambleConfig.get().pokemon;
        List<Species> list = new ArrayList<>();
        for (Species s : PokemonSpecies.INSTANCE.getImplemented()) {
            if (cfg.blacklist.contains(s.getResourceIdentifier().toString())) continue;
            if (!cfg.allowLegendaryTargets && (s.getLabels().contains("legendary") || s.getLabels().contains("mythical"))) continue;
            list.add(s);
        }
        return list;
    }
}
