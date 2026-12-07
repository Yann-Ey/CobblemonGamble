package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.network.CatalogPayload;
import io.github.yanney.cobblemongamble.network.QuoteRequestPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Copie côté client de la liste des cibles (objets et espèces), envoyée par le serveur. */
public final class ClientCatalog {
    /** Une cible de la liste. value = valeur unitaire (-1 : dépend de la mise, calculée par le serveur). */
    public record Entry(int type, String id, ItemStack icon, double value, String search, int maxCount) {}

    private static List<Entry> items = List.of();
    private static List<Entry> pokemon = List.of();
    private static float edge = 0.9f, minChance = 0.001f, maxChance = 0.9f;
    /** Réglages du serveur (sur un serveur LAN, la config locale du client peut être différente). */
    private static List<Integer> multipliers = List.of(2, 3, 5, 10);
    private static float tolerance = 0.25f;

    private ClientCatalog() {}

    public static void load(CatalogPayload p) {
        List<Entry> it = new ArrayList<>();
        for (int i = 0; i < p.items().size(); i++) {
            Item item = BuiltInRegistries.ITEM.get(p.items().get(i));
            if (item == Items.AIR) continue;
            ItemStack icon = new ItemStack(item);
            it.add(new Entry(QuoteRequestPayload.TARGET_ITEM, p.items().get(i).toString(), icon, p.itemValues().get(i),
                    searchKey(icon, p.items().get(i).toString()), item.getDefaultMaxStackSize()));
        }
        it.sort(Comparator.comparingDouble(Entry::value));
        List<Entry> pk = new ArrayList<>();
        for (int i = 0; i < p.species().size(); i++) {
            ItemStack icon = p.speciesIcons().get(i);
            pk.add(new Entry(QuoteRequestPayload.TARGET_POKEMON, p.species().get(i).toString(), icon,
                    p.speciesValues().get(i), searchKey(icon, p.species().get(i).toString()), 1));
        }
        pk.sort(Comparator.comparingDouble(Entry::value));
        items = it;
        pokemon = pk;
        edge = p.edge();
        minChance = p.minChance();
        maxChance = p.maxChance();
        multipliers = List.copyOf(p.multipliers());
        tolerance = p.tolerance();
    }

    private static String searchKey(ItemStack icon, String id) {
        return (icon.getHoverName().getString() + " " + id).toLowerCase(Locale.ROOT);
    }

    public static List<Entry> items() {
        return items;
    }

    public static List<Entry> pokemon() {
        return pokemon;
    }

    public static List<Integer> multipliers() {
        return multipliers;
    }

    public static float tolerance() {
        return tolerance;
    }

    public static float edge() {
        return edge;
    }

    /** Chance estimée (la vraie vient du serveur). */
    public static float estimate(double bet, double target) {
        if (bet <= 0 || target <= 0) return 0;
        double c = edge * bet / target;
        if (c < minChance) return 0; // refusée par le serveur : trop chère pour cette mise
        return (float) Math.min(maxChance, c);
    }
}
