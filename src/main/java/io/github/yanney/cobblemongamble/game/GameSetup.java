package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.SetupOption;
import io.github.yanney.cobblemongamble.network.StartGamePayload;
import io.github.yanney.cobblemongamble.value.Twist;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

import static io.github.yanney.cobblemongamble.network.SetupOption.BOOL;
import static io.github.yanney.cobblemongamble.network.SetupOption.MINUTES;
import static io.github.yanney.cobblemongamble.network.SetupOption.NUMBER;
import static io.github.yanney.cobblemongamble.network.SetupOption.ONE_IN;
import static io.github.yanney.cobblemongamble.network.SetupOption.PERCENT;
import static io.github.yanney.cobblemongamble.network.SetupOption.SECONDS;

/** Menu de début de partie : les réglages modifiables au clic, lus et écrits dans la config. */
public final class GameSetup {
    private GameSetup() {}

    private static int b(boolean v) {
        return v ? 1 : 0;
    }

    private static int pct(double v) {
        return (int) Math.round(v * 100);
    }

    public static List<SetupOption> options() {
        GambleConfig c = GambleConfig.get();
        GambleConfig.GameSettings g = c.game;
        GambleConfig.FunSettings f = c.fun;
        List<SetupOption> o = new ArrayList<>();
        // Partie
        o.add(new SetupOption("duration", "game", "minecraft:clock", MINUTES, g.defaultMinutes,
                g.minMinutes, g.maxMinutes, 5));
        o.add(new SetupOption("offer_starter", "game", "cobblemon:poke_ball", BOOL, b(g.offerStarter), 0, 1, 1));
        o.add(new SetupOption("leaderboard", "game", "minecraft:oak_sign", BOOL, b(f.leaderboard), 0, 1, 1));
        o.add(new SetupOption("end_stats", "game", "minecraft:writable_book", BOOL, b(f.endOfGameStats), 0, 1, 1));
        // Roue
        o.add(new SetupOption("generosity", "wheel", "minecraft:gold_ingot", PERCENT, pct(c.houseEdge), 50, 98, 1));
        o.add(new SetupOption("max_chance", "wheel", "minecraft:emerald", PERCENT, pct(c.maxChance), 50, 95, 5));
        o.add(new SetupOption("spin_time", "wheel", "minecraft:compass", SECONDS, Math.round(c.spinTicks / 20f), 1, 10, 1));
        o.add(new SetupOption("mystery_egg", "wheel", "minecraft:sniffer_egg", PERCENT, pct(f.mysteryEggChance), 0, 100, 10));
        // Bonus et malus
        o.add(new SetupOption("twists", "twists", "minecraft:nether_star", BOOL, b(f.wheelTwists), 0, 1, 1));
        o.add(new SetupOption("twist_rate", "twists", "minecraft:ender_eye", ONE_IN, f.twistOneIn, 2, 30, 1));
        o.add(new SetupOption("bonus_share", "twists", "minecraft:golden_apple", PERCENT, pct(f.twistBonusShare), 0, 100, 10));
        o.add(new SetupOption("twist_luck", "twists", "minecraft:rabbit_foot", PERCENT, pct(f.twistLuck), 5, 30, 5));
        o.add(new SetupOption("twist_time", "twists", "minecraft:potion", SECONDS, f.twistEffectSeconds, 30, 600, 30));
        String[] icons = {"minecraft:gold_block", "minecraft:lime_dye", "minecraft:glowstone_dust", "minecraft:blaze_powder",
                "minecraft:wither_rose", "minecraft:gold_nugget", "minecraft:tnt", "minecraft:spider_eye"};
        for (Twist t : Twist.values()) {
            o.add(new SetupOption("twist." + t.id, "twists", icons[t.ordinal()], BOOL,
                    b(!f.disabledTwists.contains(t.id)), 0, 1, 1));
        }
        // Événements
        o.add(new SetupOption("happy_hour", "events", "minecraft:cake", BOOL, b(f.happyHour), 0, 1, 1));
        o.add(new SetupOption("happy_hour_minutes", "events", "minecraft:sugar", MINUTES, f.happyHourMinutes, 1, 30, 1));
        o.add(new SetupOption("events", "events", "minecraft:bell", BOOL, b(f.globalEvents), 0, 1, 1));
        o.add(new SetupOption("events_per_game", "events", "minecraft:firework_rocket", NUMBER, f.eventsPerGame, 0, 10, 1));
        o.add(new SetupOption("event_minutes", "events", "minecraft:recovery_compass", MINUTES, f.eventMinutes, 1, 15, 1));
        // Arène
        o.add(new SetupOption("arena_level", "arena", "minecraft:experience_bottle", NUMBER, g.arenaLevel, 1, 100, 5));
        o.add(new SetupOption("heal", "arena", "minecraft:glistering_melon_slice", BOOL, b(g.healInArena), 0, 1, 1));
        o.add(new SetupOption("countdown", "arena", "minecraft:note_block", SECONDS, g.arenaCountdownSeconds, 0, 60, 5));
        o.add(new SetupOption("arena_structure", "arena", "minecraft:bricks", BOOL, b(g.useArenaStructure), 0, 1, 1));
        return o;
    }

    /** Applique une valeur venue du menu (bornée par la définition du réglage). */
    private static void apply(String key, int value) {
        SetupOption def = null;
        for (SetupOption o : options()) if (o.key().equals(key)) def = o;
        if (def == null) return;
        int v = Math.max(def.min(), Math.min(def.max(), value));
        boolean on = v != 0;
        GambleConfig c = GambleConfig.get();
        GambleConfig.GameSettings g = c.game;
        GambleConfig.FunSettings f = c.fun;
        if (key.startsWith("twist.")) {
            String id = key.substring("twist.".length());
            f.disabledTwists.remove(id);
            if (!on) f.disabledTwists.add(id);
            return;
        }
        switch (key) {
            case "duration" -> g.defaultMinutes = v;
            case "offer_starter" -> g.offerStarter = on;
            case "leaderboard" -> f.leaderboard = on;
            case "end_stats" -> f.endOfGameStats = on;
            case "generosity" -> c.houseEdge = v / 100.0;
            case "max_chance" -> c.maxChance = v / 100.0;
            case "spin_time" -> c.spinTicks = v * 20;
            case "mystery_egg" -> f.mysteryEggChance = v / 100.0;
            case "twists" -> f.wheelTwists = on;
            case "twist_rate" -> f.twistOneIn = v;
            case "bonus_share" -> f.twistBonusShare = v / 100.0;
            case "twist_luck" -> f.twistLuck = v / 100.0;
            case "twist_time" -> f.twistEffectSeconds = v;
            case "happy_hour" -> f.happyHour = on;
            case "happy_hour_minutes" -> f.happyHourMinutes = v;
            case "events" -> f.globalEvents = on;
            case "events_per_game" -> f.eventsPerGame = v;
            case "event_minutes" -> f.eventMinutes = v;
            case "arena_level" -> g.arenaLevel = v;
            case "heal" -> g.healInArena = on;
            case "countdown" -> g.arenaCountdownSeconds = v;
            case "arena_structure" -> g.useArenaStructure = on;
            default -> {}
        }
    }

    public static void open(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        MinecraftServer server = player.getServer();
        List<String> names = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) names.add(p.getGameProfile().getName());
        ServerPlayNetworking.send(player, new OpenSetupPayload(options(), names, GameManager.isRunning(),
                (int) GameManager.secondsLeft()));
    }

    /** Réception du menu : enregistre les réglages puis lance ou arrête la partie. Réservé aux opérateurs. */
    public static void receive(ServerPlayer player, StartGamePayload payload) {
        if (!player.hasPermissions(2)) return;
        int n = Math.min(payload.keys().size(), payload.values().size());
        for (int i = 0; i < n; i++) apply(payload.keys().get(i), payload.values().get(i));
        GambleConfig.applyAndSave();
        MinecraftServer server = player.getServer();
        switch (payload.action()) {
            case StartGamePayload.START -> GameManager.start(server, GambleConfig.get().game.defaultMinutes);
            case StartGamePayload.STOP -> GameManager.stop(server, true);
            default -> {}
        }
    }
}
