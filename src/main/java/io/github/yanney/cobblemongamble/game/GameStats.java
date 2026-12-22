package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Statistiques de la partie en cours, annoncées dans le chat à la fin :
 * plus gros gain, plus grosse perte et joueur le plus chanceux
 * (celui qui a gagné le plus de tirages par rapport à ce que ses chances laissaient espérer).
 */
public final class GameStats {
    private static final class PlayerStats {
        Component name;
        int spins;
        int wins;
        int duelsWon;
        double expectedWins;
    }

    private record Highlight(Component player, Component item, double value, double ratio) {}

    private static final Map<UUID, PlayerStats> PLAYERS = new HashMap<>();
    private static Highlight biggestWin;
    private static Highlight biggestLoss;
    /** Bilan déjà annoncé ; les scores restent en mémoire pour le Panthéon. */
    private static boolean announced;

    private GameStats() {}

    public static void reset() {
        PLAYERS.clear();
        biggestWin = null;
        biggestLoss = null;
        announced = false;
    }

    private static PlayerStats of(ServerPlayer player) {
        PlayerStats ps = PLAYERS.computeIfAbsent(player.getUUID(), u -> new PlayerStats());
        ps.name = player.getDisplayName();
        return ps;
    }

    static ScenePayload.Side side(ServerPlayer player) {
        PlayerStats ps = PLAYERS.getOrDefault(player.getUUID(), new PlayerStats());
        return new ScenePayload.Side(player.getGameProfile().getName(), Show.party(player).size(),
                (int) Math.round(TeamValue.of(player)), ps.wins, ps.duelsWon);
    }

    /** Un duel de mise ou un combat de l'arène vient d'être gagné. */
    static void duelWon(ServerPlayer player) {
        of(player).duelsWon++;
    }

    public static int duelsWon(ServerPlayer player) {
        PlayerStats ps = PLAYERS.get(player.getUUID());
        return ps == null ? 0 : ps.duelsWon;
    }

    /** Un tirage vient d'avoir lieu (pendant une partie seulement). */
    public static void record(ServerPlayer player, boolean win, double chance, Component betName, double betValue,
                              Component targetName, double targetValue) {
        if (!GameManager.isRunning()) return;
        PlayerStats ps = of(player);
        ps.spins++;
        ps.expectedWins += chance;
        if (win) {
            ps.wins++;
            if (biggestWin == null || targetValue > biggestWin.value()) {
                biggestWin = new Highlight(ps.name, targetName, targetValue, targetValue / Math.max(1e-9, betValue));
            }
        } else if (biggestLoss == null || betValue > biggestLoss.value()) {
            biggestLoss = new Highlight(ps.name, betName, betValue, 0);
        }
    }

    public static void announce(MinecraftServer server) {
        if (!GambleConfig.get().fun.endOfGameStats || announced) return;
        int spins = 0;
        for (PlayerStats ps : PLAYERS.values()) spins += ps.spins;
        if (spins == 0) return;
        // Une seule fois : un /gamble arena relancé ne redonne pas le même bilan.
        announced = true;
        var list = server.getPlayerList();
        list.broadcastSystemMessage(Component.translatable("game.cobblemongamble.stats.header")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        if (biggestWin != null) {
            list.broadcastSystemMessage(Component.translatable("game.cobblemongamble.stats.biggest_win",
                    biggestWin.player(), biggestWin.item(), Math.round(biggestWin.value()),
                    String.format(java.util.Locale.ROOT, "%.1f", biggestWin.ratio())).withStyle(ChatFormatting.GREEN), false);
        }
        if (biggestLoss != null) {
            list.broadcastSystemMessage(Component.translatable("game.cobblemongamble.stats.biggest_loss",
                    biggestLoss.player(), biggestLoss.item(), Math.round(biggestLoss.value()))
                    .withStyle(ChatFormatting.RED), false);
        }
        PlayerStats lucky = null;
        for (PlayerStats ps : PLAYERS.values()) {
            if (ps.spins == 0) continue;
            if (lucky == null || ps.wins - ps.expectedWins > lucky.wins - lucky.expectedWins) lucky = ps;
        }
        if (lucky != null) {
            list.broadcastSystemMessage(Component.translatable(lucky.spins == 1 ? "game.cobblemongamble.stats.luckiest_one" : "game.cobblemongamble.stats.luckiest",
                    lucky.name, lucky.wins, lucky.spins, String.format(java.util.Locale.ROOT, "%.1f", lucky.expectedWins))
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
        list.broadcastSystemMessage(Component.translatable(spins == 1 ? "game.cobblemongamble.stats.total_one" : "game.cobblemongamble.stats.total", spins)
                .withStyle(ChatFormatting.GRAY), false);
    }
}
