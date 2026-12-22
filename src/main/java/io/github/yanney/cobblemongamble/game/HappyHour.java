package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Quelques minutes pendant lesquelles toutes les chances sont boostées. */
public final class HappyHour {
    private static long startsIn = -1;
    private static long ticksLeft;

    private HappyHour() {}

    public static boolean active() {
        return ticksLeft > 0;
    }

    public static double boost() {
        return active() ? GambleConfig.get().fun.happyHourBoost : 1.0;
    }

    /** Programme la happy hour à un moment au hasard de la partie. */
    public static void schedule(long gameTicks, java.util.Random random) {
        GambleConfig.FunSettings cfg = GambleConfig.get().fun;
        double at = cfg.happyHourEarliest + random.nextDouble() * Math.max(0, cfg.happyHourLatest - cfg.happyHourEarliest);
        startsIn = (long) (gameTicks * at);
        ticksLeft = 0;
    }

    public static void reset() {
        startsIn = -1;
        ticksLeft = 0;
    }

    public static void start(MinecraftServer server) {
        startsIn = -1;
        ticksLeft = GambleConfig.get().fun.happyHourMinutes * 60L * 20L;
        int pct = (int) Math.round((GambleConfig.get().fun.happyHourBoost - 1) * 100);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Show.sign(p, Component.translatable("fun.cobblemongamble.happy_hour.title").withStyle(ChatFormatting.LIGHT_PURPLE),
                    Component.translatable("fun.cobblemongamble.happy_hour.subtitle", pct, GambleConfig.get().fun.happyHourMinutes));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1.4f);
        }
    }

    public static void tick(MinecraftServer server) {
        if (startsIn > 0 && --startsIn == 0) start(server);
        if (ticksLeft > 0 && --ticksLeft == 0) {
            Show.notice(server, NoticePayload.STAR, Component.translatable("notice.cobblemongamble.over", Component.translatable("hud.cobblemongamble.happy_hour")),
                    Component.translatable("fun.cobblemongamble.happy_hour.end").withStyle(ChatFormatting.GRAY));
        }
    }

    static long startsIn() {
        return startsIn;
    }

    static long ticksLeft() {
        return ticksLeft;
    }

    /** Reprise d'une partie sauvegardée. */
    static void restore(long startsIn, long ticksLeft) {
        HappyHour.startsIn = startsIn;
        HappyHour.ticksLeft = ticksLeft;
    }

    public static long secondsLeft() {
        return ticksLeft / 20;
    }
}
