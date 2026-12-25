package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.HudPayload;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Une partie : kit de départ, chrono, puis téléportation dans l'arène
 * avec tous les Pokémon au niveau 50.
 */
public final class GameManager {
    private static boolean running;
    private static long ticksLeft;
    /** L'arène copiée a déjà été recollée pour ce décompte. */
    private static boolean arenaPrepared;
    /** Joueurs présents au lancement (identifiant → pseudo). */
    private static final Map<UUID, String> players = new LinkedHashMap<>();
    /** Partie reprise après un arrêt du monde : le chrono attend que tous les joueurs soient revenus. */
    private static boolean paused;
    private static final int SAVE_EVERY_TICKS = 200;
    /** Le collage progressif du stade commence 90 s avant la fin : chargement des chunks, blocs, puis lumières. */
    private static final int ARENA_LEAD_SECONDS = 90;

    private GameManager() {}

    public static boolean isRunning() {
        return running;
    }

    public static long secondsLeft() {
        return ticksLeft / 20;
    }

    public static void start(MinecraftServer server, int minutes) {
        GambleConfig.GameSettings cfg = GambleConfig.get().game;
        minutes = Math.max(cfg.minMinutes, Math.min(cfg.maxMinutes, minutes));
        stop(server, false);
        running = true;
        ticksLeft = minutes * 60L * 20L;
        rememberPlayers(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (cfg.giveKit) giveKit(p, cfg);
            Show.sign(p, Component.translatable("game.cobblemongamble.start.title").withStyle(ChatFormatting.GOLD),
                    Component.translatable("game.cobblemongamble.start.subtitle", minutes));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
            if (cfg.offerStarter) offerStarter(p);
        }
        GameStats.reset();
        if (GambleConfig.get().fun.happyHourEnabled) HappyHour.schedule(ticksLeft, new java.util.Random());
        Twists.reset();
        Twists.scheduleEvents();
        CobblemonGamble.LOGGER.info("Partie lancée pour {} min", minutes);
        save(server);
        SavedGame.saveWorld(server);
        warnIfArenaMissing(server);
    }

    /**
     * Le stade est activé mais son fichier est introuvable (ex. : partie lancée depuis un autre launcher,
     * dont le dossier config ne contient pas arena.nbt). On prévient l'hôte et les opérateurs tout de suite,
     * plutôt que de le découvrir à la fin du chrono.
     */
    public static void warnIfArenaMissing(MinecraftServer server) {
        if (!ArenaStructure.missing(server)) return;
        String config = ArenaStructure.file().getParent().toAbsolutePath().normalize().toString();
        String world = ArenaStructure.worldFile(server).getParent().toAbsolutePath().normalize().toString();
        CobblemonGamble.LOGGER.warn("Stade introuvable : ni {} ni {}", ArenaStructure.file(), ArenaStructure.worldFile(server));
        Component msg = Component.translatable("game.cobblemongamble.arena.missing", config, world).withStyle(ChatFormatting.RED);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (server.getPlayerList().isOp(p.getGameProfile()) || server.isSingleplayerOwner(p.getGameProfile())) {
                p.sendSystemMessage(msg);
            }
        }
    }

    private static void rememberPlayers(MinecraftServer server) {
        players.clear();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) players.put(p.getUUID(), p.getGameProfile().getName());
    }

    private static void save(MinecraftServer server) {
        SavedGame.write(server, new SavedGame(ticksLeft, HappyHour.startsIn(), HappyHour.ticksLeft(), players, GameStats.save(server)));
    }

    /** Le monde se ferme pendant une partie : elle est gardée et reprendra à la prochaine ouverture. */
    public static void shutdown(MinecraftServer server) {
        boolean keep = running;
        if (keep) save(server);
        clear();
        running = false;
    }

    /** Ouverture du monde : reprend la partie en cours au moment de l'arrêt (ou du plantage). */
    public static void restore(MinecraftServer server) {
        clear();
        running = false;
        SavedGame saved = SavedGame.read(server);
        if (saved == null) return;
        ticksLeft = saved.ticksLeft();
        players.putAll(saved.players());
        GameStats.load(server, saved.stats());
        HappyHour.restore(saved.happyStartsIn(), saved.happyTicksLeft());
        Twists.scheduleEvents();
        paused = true;
        running = true;
        CobblemonGamble.LOGGER.info("Partie en cours retrouvée : {} s restantes, en attente des joueurs", secondsLeft());
    }

    /** Relance le chrono d'une partie retrouvée, sans attendre les absents. */
    public static boolean resume(MinecraftServer server) {
        if (!running || !paused) return false;
        paused = false;
        server.getPlayerList().broadcastSystemMessage(Component.translatable("game.cobblemongamble.resumed",
                Math.max(1, Math.round(ticksLeft / 1200.0))).withStyle(ChatFormatting.GREEN), false);
        return true;
    }

    private static void tickPaused(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0 || server.getPlayerList().getPlayers().isEmpty()) return;
        sendHud(server);
        List<String> missing = new ArrayList<>();
        players.forEach((id, name) -> {
            if (server.getPlayerList().getPlayer(id) == null) missing.add(name);
        });
        if (missing.isEmpty()) {
            resume(server);
            return;
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.displayClientMessage(Component.translatable("game.cobblemongamble.paused", String.join(", ", missing))
                    .withStyle(ChatFormatting.YELLOW), true);
        }
    }

    private static void clear() {
        HappyHour.reset();
        Twists.reset();
        ArenaBattles.reset();
        ArenaStructure.cancelLoading();
        arenaPrepared = false;
        paused = false;
        players.clear();
    }

    public static void stop(MinecraftServer server, boolean announce) {
        clear();
        SavedGame.delete(server);
        if (running && announce) {
            server.getPlayerList().broadcastSystemMessage(Component.translatable("game.cobblemongamble.stopped"), false);
            GameStats.announce(server);
        }
        boolean was = running;
        running = false;
        if (was) sendHud(server);
    }

    /** Temps, happy hour ou événement, et valeur de chaque équipe si le classement est activé. */
    public static HudPayload hud(MinecraftServer server) {
        if (!running) return HudPayload.stopped();
        List<HudPayload.Row> rows = new ArrayList<>();
        if (GambleConfig.get().fun.leaderboard) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!p.isSpectator()) rows.add(new HudPayload.Row(p.getGameProfile().getName(), (int) Math.round(TeamValue.of(p))));
            }
        }
        return new HudPayload(true, (int) Math.max(0, ticksLeft / 20), (int) HappyHour.secondsLeft(),
                Twists.activeEvent(), Twists.eventSecondsLeft(), rows);
    }

    private static void sendHud(MinecraftServer server) {
        HudPayload hud = hud(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(p, HudPayload.TYPE)) ServerPlayNetworking.send(p, hud);
        }
    }

    public static void tick(MinecraftServer server) {
        if (!running) {
            HappyHour.tick(server); // happy hour lancée à la main hors partie
            return;
        }
        if (paused) {
            tickPaused(server);
            return;
        }
        HappyHour.tick(server);
        Twists.tick(server);
        ticksLeft--;
        if (ticksLeft % 20 == 0) {
            sendHud(server);
            long s = ticksLeft / 20;
            if (s == 600 || s == 300 || s == 60) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    Component warning = Component.translatable("game.cobblemongamble.warning", s / 60);
                    Show.notice(p, NoticePayload.BALL, null, warning, warning.copy().withStyle(ChatFormatting.YELLOW));
                    p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 1f, 1f);
                }
            }
            int countdown = countdownSeconds();
            if (!arenaPrepared && s <= Math.max(countdown, ARENA_LEAD_SECONDS)) {
                // Le stade est recollé petit à petit avant la fin (ou dès le décompte s'il est plus long),
                // pour ne jamais figer le serveur ; il est prêt (chunks chargés) au moment de la TP.
                arenaPrepared = ArenaStructure.startWhenLoaded(server);
            }
            if (s > 0 && s <= countdown) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    Show.count(p, (int) s, Component.translatable("game.cobblemongamble.arena.countdown", s).withStyle(ChatFormatting.GOLD));
                    p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.MASTER, 1f,
                            0.5f + Math.min(10, s) * 0.1f);
                }
            }
        }
        if (ticksLeft <= 0) {
            endPhase(server);
        } else if (ticksLeft % SAVE_EVERY_TICKS == 0) {
            save(server);
        }
    }

    private static int countdownSeconds() {
        return Math.max(0, GambleConfig.get().game.arenaCountdownSeconds);
    }

    /**
     * /gamble arena : lance le décompte avant l'arène. Pendant une partie, le chrono saute au décompte ;
     * hors partie, un chrono ne contenant que le décompte est lancé (sans kit).
     */
    public static void arenaCountdown(MinecraftServer server) {
        int countdown = countdownSeconds();
        if (countdown <= 0) {
            endPhase(server);
            return;
        }
        long ticks = countdown * 20L + 1; // +1 : la seconde « countdown » est affichée au tick suivant
        warnIfArenaMissing(server);
        if (running) {
            ticksLeft = Math.min(ticksLeft, ticks);
            paused = false;
            return;
        }
        stop(server, false);
        running = true;
        ticksLeft = ticks;
        rememberPlayers(server);
    }

    /** Fin du temps : arène + niveau 50. */
    public static void endPhase(MinecraftServer server) {
        GameStats.announce(server);
        boolean prepared = arenaPrepared;
        int expected = players.size();
        stop(server, false);
        GambleConfig.GameSettings cfg = GambleConfig.get().game;
        // 1) Arène copiée d'une map, recollée en 0,0 (au début du décompte, ou maintenant s'il n'y en a pas eu).
        if (prepared) ArenaStructure.finishNow(); // termine ce qui reste du collage progressif
        else prepared = ArenaStructure.prepare(server);
        ServerLevel arena = null;
        double ax = cfg.arenaX, ay = cfg.arenaY, az = cfg.arenaZ;
        if (prepared && ArenaStructure.preparedLevel() != null) {
            arena = ArenaStructure.preparedLevel();
            ax = ArenaStructure.preparedSpawn().x;
            ay = ArenaStructure.preparedSpawn().y;
            az = ArenaStructure.preparedSpawn().z;
        } else if (cfg.arenaSet) {
            // 2) Sinon, le point défini avec /gamble setarena.
            ResourceLocation dim = ResourceLocation.tryParse(cfg.arenaDimension);
            if (dim != null) arena = server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        }
        ArenaStructure.reset();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            try {
                makeReady(server, p);
            } catch (Exception e) {
                CobblemonGamble.LOGGER.error("Préparation de {} avant l'arène", p.getName().getString(), e);
            }
        }
        int i = 0;
        int count = server.getPlayerList().getPlayers().size();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            // Chaque étape est protégée : une erreur (roue ouverte, tirage en cours…) ne doit jamais
            // empêcher la téléportation de ce joueur ni des suivants.
            try {
                if (p.containerMenu != p.inventoryMenu) p.closeContainer();
            } catch (Exception e) {
                CobblemonGamble.LOGGER.error("Fermeture du Gamble Dex de {} avant l'arène", p.getName().getString(), e);
                p.containerMenu = p.inventoryMenu;
            }
            try {
                setPartyLevel(p, cfg.arenaLevel, cfg.healInArena);
            } catch (Exception e) {
                CobblemonGamble.LOGGER.error("Niveau d'arène de l'équipe de {}", p.getName().getString(), e);
            }
            if (arena != null) {
                // Les joueurs sont répartis en cercle de 5 blocs autour du point de l'arène, tournés vers le centre :
                // à 2 joueurs, ils se retrouvent face à face.
                double angle = count <= 1 ? 0 : (Math.PI * 2 * i / count);
                double x = ax + Math.cos(angle) * (count <= 1 ? 0 : 5);
                double z = az + Math.sin(angle) * (count <= 1 ? 0 : 5);
                float yaw = count <= 1 ? p.getYRot()
                        : (float) Math.toDegrees(Math.atan2(-(ax - x), az - z));
                p.teleportTo(arena, x, ay, z, yaw, 0f);
                p.setYHeadRot(yaw);
                p.fallDistance = 0;
            }
            Show.sign(p, Component.translatable("game.cobblemongamble.arena.title").withStyle(ChatFormatting.RED),
                    Component.translatable("game.cobblemongamble.arena.subtitle", cfg.arenaLevel));
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 1f, 1f);
            i++;
        }
        if (arena != null) ArenaBattles.begin(server, expected);
        if (arena == null) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.translatable("game.cobblemongamble.arena.not_set").withStyle(ChatFormatting.GRAY), false);
        }
    }

    /** Un joueur mort réapparaît et un combat en cours s'arrête : sinon il raterait l'arène ou le combat final. */
    private static void makeReady(MinecraftServer server, ServerPlayer p) {
        ArenaBattles.stopBattle(p);
        p.stopRiding();
        // Même chemin que le bouton « Réapparaître » : la connexion passe au nouveau joueur.
        if (p.isDeadOrDying()) {
            p.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        }
    }

    public static void setPartyLevel(ServerPlayer player, int level, boolean heal) {
        PlayerPartyStore party = PokemonBets.party(player);
        for (int slot = 0; slot < 6; slot++) {
            Pokemon pk = party.get(slot);
            if (pk == null) continue;
            pk.setLevel(level);
            if (heal) pk.heal();
        }
        // Les Pokémon du PC aussi : un joueur peut en sortir un dans l'arène.
        for (Pokemon pk : Cobblemon.INSTANCE.getStorage().getPC(player)) {
            if (pk == null) continue;
            pk.setLevel(level);
            if (heal) pk.heal();
        }
    }

    private static void giveKit(ServerPlayer player, GambleConfig.GameSettings cfg) {
        for (Map.Entry<String, Integer> e : cfg.starterKit.entrySet()) {
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            if (id == null) continue;
            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item ->
                    player.getInventory().placeItemBackInInventory(new ItemStack(item, e.getValue())));
        }
    }

    private static void offerStarter(ServerPlayer player) {
        try {
            PlayerPartyStore party = PokemonBets.party(player);
            boolean empty = true;
            for (int slot = 0; slot < 6; slot++) if (party.get(slot) != null) empty = false;
            if (empty) {
                // Ferme le Gamble Dex s'il est ouvert, sinon l'écran du starter laisse un menu fantôme (inventaire bloqué).
                if (player.containerMenu != player.inventoryMenu) player.closeContainer();
                Cobblemon.INSTANCE.getStarterHandler().requestStarterChoice(player);
            }
        } catch (Exception e) {
            CobblemonGamble.LOGGER.warn("Impossible d'ouvrir le choix du starter", e);
        }
    }

    /** Titre de Minecraft, pour un client sans le mod ; ailleurs, voir {@link Show}. */
    static void title(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 15));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }
}
