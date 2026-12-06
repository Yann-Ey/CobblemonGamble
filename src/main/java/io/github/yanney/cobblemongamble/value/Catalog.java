package io.github.yanney.cobblemongamble.value;

import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.HappyHour;
import io.github.yanney.cobblemongamble.network.CatalogPayload;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Liste de tout ce qu'on peut viser (objets + espèces), construite une fois puis gardée en cache. */
public final class Catalog {
    private static List<ResourceLocation> items;
    private static List<Float> itemValues;
    private static List<ResourceLocation> species;
    private static List<ItemStack> speciesIcons;
    private static List<Float> speciesValues;
    private static final Map<ResourceLocation, ItemStack> ICONS = new HashMap<>();

    private Catalog() {}

    public static synchronized void invalidate() {
        items = null;
    }

    private static synchronized void build() {
        if (items != null) return;
        items = new ArrayList<>();
        itemValues = new ArrayList<>();
        for (Item item : ItemValues.targets()) {
            items.add(BuiltInRegistries.ITEM.getKey(item));
            itemValues.add((float) ItemValues.unitValue(item));
        }
        species = new ArrayList<>();
        speciesIcons = new ArrayList<>();
        speciesValues = new ArrayList<>();
        for (Species s : PokemonValues.targetSpecies()) {
            double v = PokemonValues.speciesValue(s);
            if (v <= 0) continue;
            ResourceLocation id = s.getResourceIdentifier();
            species.add(id);
            speciesIcons.add(icon(s));
            speciesValues.add((float) v);
        }
    }

    /** Icône d'une espèce (modèle 3D Cobblemon), mise en cache. */
    public static synchronized ItemStack icon(Species s) {
        return ICONS.computeIfAbsent(s.getResourceIdentifier(), id -> PokemonBets.iconFor(s)).copy();
    }

    public static void send(ServerPlayer player) {
        build();
        GambleConfig cfg = GambleConfig.get();
        ServerPlayNetworking.send(player, new CatalogPayload(items, itemValues, species, speciesIcons, speciesValues,
                (float) (cfg.houseEdge * HappyHour.boost()), (float) cfg.minChance, (float) cfg.maxChance));
    }
}
