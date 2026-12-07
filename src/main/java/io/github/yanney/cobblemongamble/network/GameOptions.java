package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Réglages choisis dans le menu de départ.
 * twistLevel : 0 = rare (1 tirage sur 15), 1 = normal (1 sur 8), 2 = souvent (1 sur 4).
 * difficulty : 0 = facile, 1 = normal, 2 = difficile (avantage de la maison).
 */
public record GameOptions(int minutes, boolean twists, int twistLevel, boolean events, int eventMinutes,
                          boolean happyHour, boolean leaderboard, boolean kit, boolean starter, boolean stats,
                          int difficulty) {
    public static final double[] TWIST_CHANCES = {1 / 15.0, 1 / 8.0, 1 / 4.0};
    public static final double[] HOUSE_EDGES = {0.95, 0.9, 0.8};
    public static final int[] EVENT_MINUTES = {5, 10, 15};

    public static final StreamCodec<RegistryFriendlyByteBuf, GameOptions> CODEC = StreamCodec.of(
            (buf, o) -> {
                buf.writeVarInt(o.minutes);
                int flags = (o.twists ? 1 : 0) | (o.events ? 2 : 0) | (o.happyHour ? 4 : 0) | (o.leaderboard ? 8 : 0)
                        | (o.kit ? 16 : 0) | (o.starter ? 32 : 0) | (o.stats ? 64 : 0);
                buf.writeVarInt(flags);
                buf.writeVarInt(o.twistLevel);
                buf.writeVarInt(o.eventMinutes);
                buf.writeVarInt(o.difficulty);
            },
            buf -> {
                int minutes = buf.readVarInt();
                int f = buf.readVarInt();
                int level = buf.readVarInt();
                int eventMinutes = buf.readVarInt();
                int difficulty = buf.readVarInt();
                return new GameOptions(minutes, (f & 1) != 0, level, (f & 2) != 0, eventMinutes, (f & 4) != 0,
                        (f & 8) != 0, (f & 16) != 0, (f & 32) != 0, (f & 64) != 0, difficulty);
            });

    private static int nearest(double[] values, double v) {
        int best = 0;
        for (int i = 1; i < values.length; i++) if (Math.abs(values[i] - v) < Math.abs(values[best] - v)) best = i;
        return best;
    }

    /** Réglages actuels de la config (pour préremplir le menu). */
    public static GameOptions fromConfig() {
        GambleConfig c = GambleConfig.get();
        return new GameOptions(c.game.defaultMinutes, c.fun.twistsEnabled, nearest(TWIST_CHANCES, c.fun.twistChance),
                c.fun.eventsEnabled, c.fun.eventEveryMinutes, c.fun.happyHourEnabled, c.fun.leaderboard,
                c.game.giveKit, c.game.offerStarter, c.fun.endOfGameStats, nearest(HOUSE_EDGES, c.houseEdge));
    }

    /** Enregistre ces réglages dans la config (ils restent pour la partie suivante). */
    public void applyToConfig() {
        GambleConfig c = GambleConfig.get();
        c.game.defaultMinutes = Math.max(c.game.minMinutes, Math.min(c.game.maxMinutes, minutes));
        c.fun.twistsEnabled = twists;
        c.fun.twistChance = TWIST_CHANCES[Math.max(0, Math.min(2, twistLevel))];
        c.fun.eventsEnabled = events;
        c.fun.eventEveryMinutes = Math.max(1, eventMinutes);
        c.fun.happyHourEnabled = happyHour;
        c.fun.leaderboard = leaderboard;
        c.game.giveKit = kit;
        c.game.offerStarter = starter;
        c.fun.endOfGameStats = stats;
        c.houseEdge = HOUSE_EDGES[Math.max(0, Math.min(2, difficulty))];
        GambleConfig.save();
    }
}
