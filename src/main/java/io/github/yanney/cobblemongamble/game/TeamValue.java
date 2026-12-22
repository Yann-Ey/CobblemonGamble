package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Valeur totale de l'équipe Pokémon d'un joueur : le classement de la partie. */
public final class TeamValue {
    private TeamValue() {}

    public static double of(ServerPlayer player) {
        double total = 0;
        for (Pokemon pk : Show.party(player)) total += PokemonValues.value(pk);
        return total;
    }

    /** Jusqu'à la version 0.3, le classement était un tableau de Minecraft, resté dans le monde après un plantage. */
    public static void removeOldBoard(MinecraftServer server) {
        var old = server.getScoreboard().getObjective("gamble_value");
        if (old != null) server.getScoreboard().removeObjective(old);
    }
}
