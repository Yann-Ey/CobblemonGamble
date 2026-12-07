package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.SetupOption;
import io.github.yanney.cobblemongamble.network.StartGamePayload;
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

    private static final String[] TWIST_ICONS = {"minecraft:lime_dye", "minecraft:blaze_powder", "minecraft:gold_block",
            "minecraft:glowstone_dust", "minecraft:wither_rose", "minecraft:spider_eye", "minecraft:tnt"};
    private static final String[] EVENT_ICONS = {"minecraft:emerald", "minecraft:redstone", "minecraft:iron_bars",
            "minecraft:sugar"};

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
        o.add(new SetupOption("kit", "game", "minecraft:bread", BOOL, b(g.giveKit), 0, 1, 1));
        o.add(new SetupOption("leaderboard", "game", "minecraft:oak_sign", BOOL, b(f.leaderboard), 0, 1, 1));
        o.add(new SetupOption("end_stats", "game", "minecraft:writable_book", BOOL, b(f.endOfGameStats), 0, 1, 1));
        // Roue
        o.add(new SetupOption("generosity", "wheel", "minecraft:gold_ingot", PERCENT, pct(c.houseEdge), 50, 98, 1));
        o.add(new SetupOption("max_chance", "wheel", "minecraft:emerald", PERCENT, pct(c.maxChance), 50, 95, 5));
        o.add(new SetupOption("spin_time", "wheel", "minecraft:compass", SECONDS, Math.round(c.spinTicks / 20f), 1, 10, 1));
        o.add(new SetupOption("mystery_egg", "wheel", "minecraft:sniffer_egg", PERCENT, pct(f.mysteryEggChance), 0, 100, 10));
        // Bonus et malus
        o.add(new SetupOption("twists", "twists", "minecraft:nether_star", BOOL, b(f.twistsEnabled), 0, 1, 1));
        int oneIn = f.twistChance <= 0 ? 30 : (int) Math.round(1 / f.twistChance);
        o.add(new SetupOption("twist_rate", "twists", "minecraft:ender_eye", ONE_IN, Math.max(2, Math.min(30, oneIn)), 2, 30, 1));
        Twists.Kind[] kinds = Twists.Kind.values();
        for (int i = 0; i < kinds.length; i++) {
            String id = kinds[i].key();
            o.add(new SetupOption("twist." + id, "twists", TWIST_ICONS[i % TWIST_ICONS.length], BOOL,
                    b(!f.disabledTwists.contains(id)), 0, 1, 1));
        }
        // Événements
        o.add(new SetupOption("happy_hour", "events", "minecraft:cake", BOOL, b(f.happyHourEnabled), 0, 1, 1));
        o.add(new SetupOption("happy_hour_minutes", "events", "minecraft:clock", MINUTES, f.happyHourMinutes, 1, 30, 1));
        o.add(new SetupOption("events", "events", "minecraft:bell", BOOL, b(f.eventsEnabled), 0, 1, 1));
        o.add(new SetupOption("event_every", "events", "minecraft:recovery_compass", MINUTES, f.eventEveryMinutes, 2, 60, 1));
        Twists.Event[] events = Twists.Event.values();
        for (int i = 0; i < events.length; i++) {
            String id = events[i].key();
            o.add(new SetupOption("event." + id, "events", EVENT_ICONS[i % EVENT_ICONS.length], BOOL,
                    b(!f.disabledEvents.contains(id)), 0, 1, 1));
        }
        // Arène
        o.add(new SetupOption("arena_level", "arena", "minecraft:experience_bottle", NUMBER, g.arenaLevel, 1, 100, 5));
        o.add(new SetupOption("heal", "arena", "minecraft:glistering_melon_slice", BOOL, b(g.healInArena), 0, 1, 1));
        o.add(new SetupOption("countdown", "arena", "minecraft:note_block", SECONDS, g.arenaCountdownSeconds, 0, 60, 5));
        o.add(new SetupOption("arena_structure", "arena", "minecraft:bricks", BOOL, b(g.useArenaStructure), 0, 1, 1));
        o.add(new SetupOption("auto_battle", "arena", "cobblemon:poke_ball", BOOL, b(g.autoBattle), 0, 1, 1));
        o.add(new SetupOption("arena_lights", "arena", "minecraft:glowstone", BOOL, b(g.arenaLights), 0, 1, 1));
        return o;
    }

    /** Applique une valeur venue du menu (bornée par la définition du réglage). */
    private static void apply(List<SetupOption> defs, String key, int value) {
        SetupOption def = null;
        for (SetupOption o : defs) if (o.key().equals(key)) def = o;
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
        if (key.startsWith("event.")) {
            String id = key.substring("event.".length());
            f.disabledEvents.remove(id);
            if (!on) f.disabledEvents.add(id);
            return;
        }
        switch (key) {
            case "duration" -> g.defaultMinutes = v;
            case "offer_starter" -> g.offerStarter = on;
            case "kit" -> g.giveKit = on;
            case "leaderboard" -> f.leaderboard = on;
            case "end_stats" -> f.endOfGameStats = on;
            case "generosity" -> c.houseEdge = v / 100.0;
            case "max_chance" -> c.maxChance = v / 100.0;
            case "spin_time" -> c.spinTicks = v * 20;
            case "mystery_egg" -> f.mysteryEggChance = v / 100.0;
            case "twists" -> f.twistsEnabled = on;
            case "twist_rate" -> f.twistChance = 1.0 / v;
            case "happy_hour" -> f.happyHourEnabled = on;
            case "happy_hour_minutes" -> f.happyHourMinutes = v;
            case "events" -> f.eventsEnabled = on;
            case "event_every" -> f.eventEveryMinutes = v;
            case "arena_level" -> g.arenaLevel = v;
            case "heal" -> g.healInArena = on;
            case "countdown" -> g.arenaCountdownSeconds = v;
            case "arena_structure" -> g.useArenaStructure = on;
            case "arena_lights" -> g.arenaLights = on;
            case "auto_battle" -> g.autoBattle = on;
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
        List<SetupOption> defs = options();
        int n = Math.min(payload.keys().size(), payload.values().size());
        for (int i = 0; i < n; i++) apply(defs, payload.keys().get(i), payload.values().get(i));
        GambleConfig.applyAndSave();
        MinecraftServer server = player.getServer();
        switch (payload.action()) {
            case StartGamePayload.START -> GameManager.start(server, GambleConfig.get().game.defaultMinutes);
            case StartGamePayload.STOP -> GameManager.stop(server, true);
            default -> {}
        }
    }
}
