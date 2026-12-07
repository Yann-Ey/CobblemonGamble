package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Événements généraux : pendant quelques minutes, la roue change pour tout le serveur. */
public final class GlobalEvents {
    public enum Type {
        /** Un tirage sur 3 déclenche un twist. */
        TWIST_STORM("twist_storm", ChatFormatting.AQUA),
        /** Un tirage sur 4 déclenche un twist, toujours un bonus. */
        STAR_SHOWER("star_shower", ChatFormatting.GOLD),
        /** Un tirage sur 4 déclenche un twist, toujours un malus, mais +15 % de chance pour compenser. */
        ROCKET_RAID("rocket_raid", ChatFormatting.DARK_PURPLE);

        public final String id;
        public final ChatFormatting color;

        Type(String id, ChatFormatting color) {
            this.id = id;
            this.color = color;
        }

        public static Type byId(String id) {
            for (Type t : values()) if (t.id.equals(id)) return t;
            return null;
        }
    }

    private static final List<Long> STARTS = new ArrayList<>();
    private static Type current;
    private static long ticksLeft;
    private static long elapsed;

    private GlobalEvents() {}

    public static Type current() {
        return ticksLeft > 0 ? current : null;
    }

    /** Programme les événements de la partie à des moments au hasard (entre 15 % et 85 % de la durée). */
    public static void schedule(long gameTicks, Random random) {
        reset();
        GambleConfig.FunSettings cfg = GambleConfig.get().fun;
        if (!cfg.globalEvents) return;
        long length = cfg.eventMinutes * 60L * 20L;
        for (int i = 0; i < cfg.eventsPerGame; i++) {
            STARTS.add((long) (gameTicks * (0.15 + random.nextDouble() * 0.7)));
        }
        Collections.sort(STARTS);
        // Deux événements ne se chevauchent pas.
        for (int i = 1; i < STARTS.size(); i++) {
            STARTS.set(i, Math.max(STARTS.get(i), STARTS.get(i - 1) + length + 20 * 30));
        }
        STARTS.removeIf(t -> t + length > gameTicks);
    }

    public static void reset() {
        STARTS.clear();
        current = null;
        ticksLeft = 0;
        elapsed = 0;
    }

    public static void start(MinecraftServer server, Type type) {
        current = type;
        ticksLeft = GambleConfig.get().fun.eventMinutes * 60L * 20L;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            GameManager.title(p, Component.translatable("event.cobblemongamble." + type.id).withStyle(type.color, ChatFormatting.BOLD),
                    Component.translatable("event.cobblemongamble." + type.id + ".desc", GambleConfig.get().fun.eventMinutes));
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 1f, 0.7f);
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.6f, 1.6f);
        }
        server.getPlayerList().broadcastSystemMessage(Component.literal("» ").withStyle(type.color)
                .append(Component.translatable("event.cobblemongamble." + type.id).withStyle(type.color, ChatFormatting.BOLD))
                .append(Component.literal(" : ").withStyle(ChatFormatting.GRAY))
                .append(Component.translatable("event.cobblemongamble." + type.id + ".desc", GambleConfig.get().fun.eventMinutes)
                        .withStyle(ChatFormatting.GRAY)), false);
    }

    public static void tick(MinecraftServer server) {
        elapsed++;
        if (!STARTS.isEmpty() && elapsed >= STARTS.get(0)) {
            STARTS.remove(0);
            Type[] all = Type.values();
            start(server, all[new Random().nextInt(all.length)]);
        }
        if (ticksLeft > 0 && --ticksLeft == 0 && current != null) {
            server.getPlayerList().broadcastSystemMessage(Component.translatable("event.cobblemongamble.end",
                    Component.translatable("event.cobblemongamble." + current.id)).withStyle(ChatFormatting.GRAY), false);
            current = null;
        }
    }

    /** Un tirage sur N déclenche un twist (N du réglage, ou celui de l'événement en cours). */
    public static int twistOneIn() {
        Type t = current();
        int base = GambleConfig.get().fun.twistOneIn;
        if (t == Type.TWIST_STORM) return Math.min(base, 3);
        if (t != null) return Math.min(base, 4);
        return base;
    }

    /** Les événements forcent les twists, même désactivés dans les réglages. */
    public static boolean twistsOn() {
        return GambleConfig.get().fun.wheelTwists || current() != null;
    }

    public static double bonusShare() {
        Type t = current();
        if (t == Type.STAR_SHOWER) return 1.0;
        if (t == Type.ROCKET_RAID) return 0.0;
        return GambleConfig.get().fun.twistBonusShare;
    }

    public static double edgeBoost() {
        return current() == Type.ROCKET_RAID ? 1.15 : 1.0;
    }

    public static long secondsLeft() {
        return ticksLeft / 20;
    }
}
