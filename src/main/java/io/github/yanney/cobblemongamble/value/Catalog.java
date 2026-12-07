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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Liste de tout ce qu'on peut viser (objets + espèces), construite une fois puis gardée en cache. */
public final class Catalog {
    private static List<ResourceLocation> items;
    private static List<Float> itemValues;
    private static List<ResourceLocation> species;
    private static List<ItemStack> speciesIcons;
    private static List<Float> speciesValues;
    private static final Map<ResourceLocation, ItemStack> ICONS = new HashMap<>();
    /** Version du catalogue, et la dernière version envoyée à chaque joueur (on n'envoie qu'une fois). */
    private static int version;
    /** Version et avantage maison envoyés à chaque joueur (renvoi si la happy hour change l'avantage). */
    private record Sent(int version, double edge) {}
    private static final Map<UUID, Sent> SENT = new HashMap<>();

    private Catalog() {}

    public static synchronized void invalidate() {
        items = null;
        io.github.yanney.cobblemongamble.pokemon.PokemonValues.invalidate();
    }

    /** Construit le catalogue au démarrage (créer ~1000 icônes Pokémon prend un moment : mieux vaut pas en pleine partie). */
    public static void prebuild(MinecraftServer server) {
        long start = System.currentTimeMillis();
        build();
        CobblemonGamble.LOGGER.info("Catalogue Gamble Dex : {} objets, {} Pokémon en {} ms",
                items.size(), species.size(), System.currentTimeMillis() - start);
    }

    private static synchronized void build() {
        if (items != null) return;
        version++;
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

    public static synchronized void forget(ServerPlayer player) {
        SENT.remove(player.getUUID());
    }

    /** Envoie le catalogue au joueur, sauf s'il a déjà la version actuelle (il fait ~150 ko). */
    public static synchronized void send(ServerPlayer player) {
        build();
        Sent now = new Sent(version, SpinManager.edge(player));
        if (now.equals(SENT.get(player.getUUID()))) return;
        SENT.put(player.getUUID(), now);
        GambleConfig cfg = GambleConfig.get();
        ServerPlayNetworking.send(player, new CatalogPayload(items, itemValues, species, speciesIcons, speciesValues,
                (float) SpinManager.edge(player), (float) cfg.minChance, (float) cfg.maxChance,
                cfg.multipliers, (float) cfg.targetTolerance));
    }
}
