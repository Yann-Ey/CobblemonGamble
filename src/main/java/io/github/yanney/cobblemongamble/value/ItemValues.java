package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Calcule la valeur de chaque objet en remontant ses recettes jusqu'aux matières premières.
 * Les matières premières ont une valeur de base (BaseValues), modifiable dans la config.
 */
public final class ItemValues {
    private static final Map<Item, Double> VALUES = new HashMap<>();
    private static final Set<Item> BLACKLIST = new HashSet<>();
    /** Objets pouvant servir de cible, triés par valeur croissante. */
    private static List<Item> targets = List.of();
    private static Set<Item> targetSet = Set.of();

    /** Objets qu'on ne propose jamais comme cible (créatif, admin, NBT). */
    private static final Set<Item> NEVER_TARGET = Set.of(
            Items.AIR, Items.BEDROCK, Items.BARRIER, Items.COMMAND_BLOCK, Items.CHAIN_COMMAND_BLOCK,
            Items.REPEATING_COMMAND_BLOCK, Items.COMMAND_BLOCK_MINECART, Items.STRUCTURE_BLOCK,
            Items.STRUCTURE_VOID, Items.JIGSAW, Items.LIGHT, Items.DEBUG_STICK, Items.KNOWLEDGE_BOOK,
            Items.SPAWNER, Items.TRIAL_SPAWNER, Items.VAULT, Items.END_PORTAL_FRAME, Items.REINFORCED_DEEPSLATE,
            Items.WRITTEN_BOOK, Items.FILLED_MAP, Items.PLAYER_HEAD, Items.PETRIFIED_OAK_SLAB,
            Items.FARMLAND, Items.DIRT_PATH, Items.BUDDING_AMETHYST, Items.FROGSPAWN, Items.SUSPICIOUS_STEW,
            Items.OMINOUS_BOTTLE, Items.BUNDLE);

    private ItemValues() {}

    public static synchronized void recompute(MinecraftServer server) {
        long start = System.currentTimeMillis();
        GambleConfig cfg = GambleConfig.get();
        VALUES.clear();
        Catalog.invalidate();

        Set<Item> fixed = new HashSet<>();
        BaseValues.DEFAULTS.forEach((id, v) -> put(id, v, fixed));
        cfg.valueOverrides.forEach((id, v) -> put(id, v, fixed));

        List<RecipeHolder<?>> recipes = new ArrayList<>(server.getRecipeManager().getRecipes());
        // Plusieurs passes : chaque passe peut valoriser des objets dont les ingrédients viennent d'être valorisés.
        for (int pass = 0; pass < 25; pass++) {
            boolean changed = false;
            for (RecipeHolder<?> holder : recipes) {
                Recipe<?> recipe = holder.value();
                ItemStack result;
                try {
                    result = recipe.getResultItem(server.registryAccess());
                } catch (Exception e) {
                    continue;
                }
                if (result == null || result.isEmpty()) continue;
                Item out = result.getItem();
                if (fixed.contains(out)) continue;

                double cost = 0;
                boolean complete = true;
                int ingredients = 0;
                if (recipe instanceof SmithingTrimRecipe) continue; // ornements : pas un nouvel objet
                if (recipe instanceof SmithingRecipe smithing) {
                    // Table de forgeron (équipement en netherite) : getIngredients() est vide, on cherche chaque
                    // ingrédient (modèle, objet de base, ajout) parmi les objets déjà valorisés.
                    double t = cheapest(smithing::isTemplateIngredient);
                    double b = cheapest(smithing::isBaseIngredient);
                    double a = cheapest(smithing::isAdditionIngredient);
                    if (t < 0 || b < 0 || a < 0) continue;
                    double unit = (t + b + a) / result.getCount();
                    Double previous = VALUES.get(out);
                    if (previous == null || unit < previous - 1e-9) {
                        VALUES.put(out, unit);
                        changed = true;
                    }
                    continue;
                }
                for (Ingredient ing : recipe.getIngredients()) {
                    if (ing.isEmpty()) continue;
                    double best = Double.MAX_VALUE;
                    for (ItemStack option : ing.getItems()) {
                        Double v = VALUES.get(option.getItem());
                        if (v != null && v < best) best = v;
                    }
                    if (best == Double.MAX_VALUE) {
                        complete = false;
                        break;
                    }
                    cost += best;
                    ingredients++;
                }
                if (!complete || ingredients == 0) continue;
                if (recipe instanceof AbstractCookingRecipe) cost += 1.0; // le combustible
                double unit = cost / result.getCount();
                Double previous = VALUES.get(out);
                if (previous == null || unit < previous - 1e-9) {
                    VALUES.put(out, unit);
                    changed = true;
                }
            }
            if (!changed) break;
        }

        // Repli : rareté de l'objet.
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || VALUES.containsKey(item)) continue;
            Double byMod = cfg.namespaceFallback.get(BuiltInRegistries.ITEM.getKey(item).getNamespace());
            if (byMod != null) {
                VALUES.put(item, byMod);
                continue;
            }
            String rarity = item.getDefaultInstance().getRarity().name().toLowerCase();
            VALUES.put(item, cfg.rarityFallback.getOrDefault(rarity, 4.0));
        }

        // Multiplicateurs de la config.
        for (Map.Entry<Item, Double> e : VALUES.entrySet()) {
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(e.getKey());
            double mult = cfg.globalValueMultiplier * cfg.valueMultipliers.getOrDefault(key.toString(), 1.0);
            e.setValue(Math.max(0.01, e.getValue() * mult));
        }

        // Liste noire (ids et tags).
        BLACKLIST.clear();
        for (String entry : cfg.blacklist) {
            if (entry.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(entry.substring(1));
                if (tagId == null) continue;
                TagKey<Item> tag = TagKey.create(Registries.ITEM, tagId);
                for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) BLACKLIST.add(h.value());
            } else {
                ResourceLocation id = ResourceLocation.tryParse(entry);
                if (id != null) BuiltInRegistries.ITEM.getOptional(id).ifPresent(BLACKLIST::add);
            }
        }

        List<Item> list = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (isTargetable(item)) list.add(item);
        }
        list.sort((a, b) -> Double.compare(VALUES.get(a), VALUES.get(b)));
        targets = Collections.unmodifiableList(list);
        targetSet = Set.copyOf(list);

        CobblemonGamble.LOGGER.info("Valeurs calculées pour {} objets ({} cibles possibles) en {} ms",
                VALUES.size(), targets.size(), System.currentTimeMillis() - start);
    }

    /** Valeur de l'objet valorisé le moins cher qui satisfait le test, ou -1. */
    private static final Map<Item, ItemStack> STACKS = new HashMap<>();

    private static double cheapest(java.util.function.Predicate<ItemStack> test) {
        double best = -1;
        for (Map.Entry<Item, Double> e : VALUES.entrySet()) {
            if ((best < 0 || e.getValue() < best)
                    && test.test(STACKS.computeIfAbsent(e.getKey(), Item::getDefaultInstance))) best = e.getValue();
        }
        return best;
    }

    private static void put(String id, double value, Set<Item> fixed) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return;
        BuiltInRegistries.ITEM.getOptional(rl).ifPresent(item -> {
            VALUES.put(item, value);
            fixed.add(item);
        });
    }

    private static boolean isTargetable(Item item) {
        if (NEVER_TARGET.contains(item) || BLACKLIST.contains(item)
                || item == io.github.yanney.cobblemongamble.item.ModItems.GAMBLE_DEX) return false;
        if (item instanceof SpawnEggItem || item instanceof PotionItem || item instanceof EnchantedBookItem
                || item instanceof TippedArrowItem) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (id.getPath().contains("spawn_egg") || id.getPath().endsWith("_command_block")) return false;
        if (id.toString().equals("cobblemon:pokemon_model")) return false;
        return VALUES.containsKey(item);
    }

    /** Objet interdit à la mise. (Le contenu des boîtes de Shulker et des sacs est compté dans stackValue.) */
    public static boolean isBlacklisted(ItemStack stack) {
        return BLACKLIST.contains(stack.getItem()) || stack.is(io.github.yanney.cobblemongamble.item.ModItems.GAMBLE_DEX);
    }

    /** Valeur d'un objet unique. */
    public static double unitValue(Item item) {
        return VALUES.getOrDefault(item, 0.0);
    }

    /** Valeur d'une pile, en tenant compte de l'usure, des enchantements et du contenu (shulker, sac). */
    public static double stackValue(ItemStack stack) {
        return stackValue(stack, 0);
    }

    private static double stackValue(ItemStack stack, int depth) {
        if (stack.isEmpty()) return 0;
        double unit = unitValue(stack.getItem());
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
            unit *= 1.0 - (double) stack.getDamageValue() / stack.getMaxDamage();
        }
        unit += enchantmentValue(stack.get(DataComponents.ENCHANTMENTS));
        unit += enchantmentValue(stack.get(DataComponents.STORED_ENCHANTMENTS));
        double v = unit * stack.getCount();
        if (depth < 4) {
            ItemContainerContents container = stack.get(DataComponents.CONTAINER);
            if (container != null) {
                for (ItemStack inner : container.nonEmptyItems()) v += stackValue(inner, depth + 1);
            }
            BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null) {
                for (ItemStack inner : bundle.items()) v += stackValue(inner, depth + 1);
            }
        }
        return v;
    }

    /** Chaque niveau d'enchantement vaut enchantmentValue × coût à l'enclume (plus cher pour les enchantements rares). */
    private static double enchantmentValue(ItemEnchantments enchantments) {
        if (enchantments == null || enchantments.isEmpty()) return 0;
        double perLevel = GambleConfig.get().enchantmentValue;
        double total = 0;
        for (Object2IntMap.Entry<Holder<Enchantment>> e : enchantments.entrySet()) {
            if (e.getKey().is(EnchantmentTags.CURSE)) continue;
            int anvil = Math.max(1, e.getKey().value().getAnvilCost());
            total += perLevel * e.getIntValue() * anvil;
        }
        return total;
    }

    /** Un objet gagnable au hasard, valant entre 10 et 30 % de goal (le moins cher si aucun). */
    public static Item randomNear(double goal, net.minecraft.util.RandomSource random) {
        List<Item> pool = new java.util.ArrayList<>();
        Item cheapest = null;
        for (Item i : targets) {
            double v = unitValue(i);
            if (v >= goal * 0.1 && v <= goal * 0.3) pool.add(i);
            if (cheapest == null || v < unitValue(cheapest)) cheapest = i;
        }
        return pool.isEmpty() ? cheapest : pool.get(random.nextInt(pool.size()));
    }

    public static List<Item> targets() {
        return targets;
    }

    /** L'objet peut-il être gagné ? (recherche directe, sans parcourir la liste) */
    public static boolean isTarget(Item item) {
        return targetSet.contains(item);
    }
}
