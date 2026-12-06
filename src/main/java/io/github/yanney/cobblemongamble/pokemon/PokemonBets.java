package io.github.yanney.cobblemongamble.pokemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Tout ce qui touche à Cobblemon : équipe du joueur, icônes, création et modification de Pokémon. */
public final class PokemonBets {
    public static final int MUTATION_SHINY = 1;
    public static final int MUTATION_PERFECT_IVS = 2;
    public static final int MUTATION_LEVEL_UP = 3;

    private PokemonBets() {}

    public static PlayerPartyStore party(ServerPlayer player) {
        return Cobblemon.INSTANCE.getStorage().getParty(player);
    }

    public static Pokemon partyPokemon(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= 6) return null;
        return party(player).get(slot);
    }

    public static void sendParty(ServerPlayer player) {
        List<ItemStack> icons = new ArrayList<>();
        PlayerPartyStore party = party(player);
        for (int i = 0; i < 6; i++) {
            Pokemon p = party.get(i);
            icons.add(p == null ? ItemStack.EMPTY : icon(p, null));
        }
        ServerPlayNetworking.send(player, new PartyPayload(icons));
    }

    /** Nom affiché : « ★ Pikachu Nv. 20 » + suffixe éventuel. */
    public static MutableComponent label(Species species, int level, boolean shiny) {
        MutableComponent name = Component.empty();
        if (shiny) name.append(Component.literal("★ ").withStyle(ChatFormatting.GOLD));
        name.append(species.getTranslatedName());
        name.append(Component.literal(" Nv. " + level));
        return name;
    }

    /** Icône d'objet représentant le Pokémon (modèle 3D de Cobblemon). */
    public static ItemStack icon(Pokemon pokemon, Component suffix) {
        ItemStack stack = PokemonItem.from(pokemon, 1);
        MutableComponent name = label(pokemon.getSpecies(), pokemon.getLevel(), pokemon.getShiny());
        if (suffix != null) name.append(Component.literal(" — ")).append(suffix);
        stack.set(DataComponents.CUSTOM_NAME, name.withStyle(s -> s.withItalic(false)));
        return stack;
    }

    /** Pokémon « vitrine » non initialisé, uniquement pour l'icône. */
    public static ItemStack iconFor(Species species, int level) {
        Pokemon p = new Pokemon();
        p.setSpecies(species);
        p.setLevel(level);
        return icon(p, null);
    }

    public static Pokemon create(Species species, int level) {
        Pokemon p = new Pokemon();
        p.setSpecies(species);
        p.setLevel(level);
        p.initialize();
        return p;
    }

    /** Case de l'équipe où se trouve ce Pokémon, ou -1 (équipe pleine : il est parti au PC). */
    public static int slotOf(ServerPlayer player, Pokemon pokemon) {
        PlayerPartyStore party = party(player);
        for (int i = 0; i < 6; i++) {
            Pokemon p = party.get(i);
            if (p != null && p.getUuid().equals(pokemon.getUuid())) return i;
        }
        return -1;
    }

    public static void give(ServerPlayer player, Pokemon pokemon) {
        party(player).add(pokemon);
    }

    public static double mutatedValue(Pokemon p, int mutation, int levelUp) {
        return switch (mutation) {
            case MUTATION_SHINY -> PokemonValues.value(p.getSpecies(), p.getLevel(), PokemonValues.ivTotal(p), true);
            case MUTATION_PERFECT_IVS -> PokemonValues.value(p.getSpecies(), p.getLevel(), 186, p.getShiny());
            case MUTATION_LEVEL_UP -> PokemonValues.value(p.getSpecies(), Math.min(100, p.getLevel() + levelUp),
                    PokemonValues.ivTotal(p), p.getShiny());
            default -> PokemonValues.value(p);
        };
    }

    public static void applyMutation(Pokemon p, int mutation, int levelUp) {
        switch (mutation) {
            case MUTATION_SHINY -> p.setShiny(true);
            case MUTATION_PERFECT_IVS -> {
                for (Stat s : PokemonValues.mainStats()) p.getIvs().set(s, 31);
            }
            case MUTATION_LEVEL_UP -> p.setLevel(Math.min(100, p.getLevel() + levelUp));
            default -> {}
        }
    }

    public static Component mutationName(int mutation, int levelUp) {
        return switch (mutation) {
            case MUTATION_SHINY -> Component.translatable("gui.cobblemongamble.mutation.shiny");
            case MUTATION_PERFECT_IVS -> Component.translatable("gui.cobblemongamble.mutation.ivs");
            case MUTATION_LEVEL_UP -> Component.translatable("gui.cobblemongamble.mutation.level", levelUp);
            default -> Component.empty();
        };
    }
}
