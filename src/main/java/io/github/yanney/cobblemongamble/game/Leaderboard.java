package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/** Classement dans la barre latérale : valeur totale de l'équipe Pokémon de chaque joueur. */
public final class Leaderboard {
    private static final String NAME = "gamble_value";

    private Leaderboard() {}

    public static void show(MinecraftServer server) {
        ServerScoreboard sb = server.getScoreboard();
        Objective obj = sb.getObjective(NAME);
        if (obj == null) {
            obj = sb.addObjective(NAME, ObjectiveCriteria.DUMMY,
                    Component.translatable("fun.cobblemongamble.leaderboard").withStyle(ChatFormatting.GOLD),
                    ObjectiveCriteria.RenderType.INTEGER, true, null);
        }
        sb.setDisplayObjective(DisplaySlot.SIDEBAR, obj);
        update(server);
    }

    public static void hide(MinecraftServer server) {
        ServerScoreboard sb = server.getScoreboard();
        Objective obj = sb.getObjective(NAME);
        if (obj != null) sb.removeObjective(obj);
    }

    public static void update(MinecraftServer server) {
        ServerScoreboard sb = server.getScoreboard();
        Objective obj = sb.getObjective(NAME);
        if (obj == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sb.getOrCreatePlayerScore(p, obj).set((int) Math.round(teamValue(p)));
        }
    }

    public static double teamValue(ServerPlayer player) {
        PlayerPartyStore party = PokemonBets.party(player);
        double total = 0;
        for (int i = 0; i < 6; i++) {
            Pokemon pk = party.get(i);
            if (pk != null) total += PokemonValues.value(pk);
        }
        return total;
    }
}
