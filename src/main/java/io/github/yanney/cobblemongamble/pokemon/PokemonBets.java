package io.github.yanney.cobblemongamble.pokemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.cobblemongamble.config.GambleConfig;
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

    /** Nom affiché : « ★ Pikachu » + suffixe éventuel (pas de niveau : il est harmonisé dans l'arène). */
    public static MutableComponent label(Species species, boolean shiny) {
        MutableComponent name = Component.empty();
        if (shiny) name.append(Component.literal("★ ").withStyle(ChatFormatting.GOLD));
        name.append(species.getTranslatedName());
        return name;
    }

    /** Icône d'objet représentant le Pokémon (modèle 3D de Cobblemon). */
    public static ItemStack icon(Pokemon pokemon, Component suffix) {
        ItemStack stack = PokemonItem.from(pokemon, 1);
        MutableComponent name = label(pokemon.getSpecies(), pokemon.getShiny());
        if (suffix != null) name.append(Component.literal(" — ")).append(suffix);
        stack.set(DataComponents.CUSTOM_NAME, name.withStyle(s -> s.withItalic(false)));
        return stack;
    }

    /** Pokémon « vitrine » non initialisé, uniquement pour l'icône. */
    public static ItemStack iconFor(Species species) {
        Pokemon p = new Pokemon();
        p.setSpecies(species);
        return icon(p, null);
    }

    /** Pokémon gagné, au niveau fixé dans la config (les niveaux sont harmonisés dans l'arène). */
    public static Pokemon create(Species species) {
        Pokemon p = new Pokemon();
        p.setSpecies(species);
        p.setLevel(Math.max(1, Math.min(100, GambleConfig.get().pokemon.targetLevel)));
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

    /** Ajoute à l'équipe (ou au PC si l'équipe est pleine). Renvoie false si l'équipe et le PC sont pleins. */
    public static boolean give(ServerPlayer player, Pokemon pokemon) {
        return party(player).add(pokemon);
    }

    /**
     * Un Pokémon peut-il être misé ou mis en duel ? Pas pendant un combat du joueur, ni s'il est sorti
     * (entité dans le monde) : le retirer de l'équipe laisserait une entité ou un combat orphelin.
     */
    public static boolean available(ServerPlayer player, Pokemon pokemon) {
        if (pokemon == null) return false;
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return false;
        return pokemon.getEntity() == null;
    }

    /** La mutation est-elle possible sur ce Pokémon (pas déjà shiny, IV pas déjà parfaits) ? */
    public static boolean canMutate(Pokemon p, int mutation) {
        return switch (mutation) {
            case MUTATION_SHINY -> !p.getShiny();
            case MUTATION_PERFECT_IVS -> PokemonValues.ivTotal(p) < 186;
            default -> false;
        };
    }

    public static double mutatedValue(Pokemon p, int mutation) {
        return switch (mutation) {
            case MUTATION_SHINY -> PokemonValues.value(p.getSpecies(), PokemonValues.ivTotal(p), true);
            case MUTATION_PERFECT_IVS -> PokemonValues.value(p.getSpecies(), 186, p.getShiny());
            default -> PokemonValues.value(p);
        };
    }

    public static void applyMutation(Pokemon p, int mutation) {
        switch (mutation) {
            case MUTATION_SHINY -> p.setShiny(true);
            case MUTATION_PERFECT_IVS -> {
                for (Stat s : PokemonValues.mainStats()) p.getIvs().set(s, 31);
            }
            default -> {}
        }
    }

    public static Component mutationName(int mutation) {
        return switch (mutation) {
            case MUTATION_SHINY -> Component.translatable("gui.cobblemongamble.mutation.shiny");
            case MUTATION_PERFECT_IVS -> Component.translatable("gui.cobblemongamble.mutation.ivs");
            default -> Component.empty();
        };
    }
}
