package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * Une partie : kit de départ, chrono affiché en barre de boss, puis téléportation dans l'arène
 * avec tous les Pokémon au niveau 50.
 */
public final class GameManager {
    private static boolean running;
    private static long totalTicks;
    private static long ticksLeft;
    private static ServerBossEvent bar;
    /** L'arène copiée a déjà été recollée pour ce décompte. */
    private static boolean arenaPrepared;
    /** Le collage progressif du stade commence au plus tard 60 s avant la fin. */
    private static final int ARENA_LEAD_SECONDS = 60;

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
        totalTicks = minutes * 60L * 20L;
        ticksLeft = totalTicks;
        bar = new ServerBossEvent(barName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            bar.addPlayer(p);
            if (cfg.giveKit) giveKit(p, cfg);
            title(p, Component.translatable("game.cobblemongamble.start.title").withStyle(ChatFormatting.GOLD),
                    Component.translatable("game.cobblemongamble.start.subtitle", minutes));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
            if (cfg.offerStarter) offerStarter(p);
        }
        GameStats.reset();
        if (GambleConfig.get().fun.happyHourEnabled) HappyHour.schedule(totalTicks, new java.util.Random());
        Twists.reset();
        Twists.scheduleEvents();
        if (GambleConfig.get().fun.leaderboard) Leaderboard.show(server);
        CobblemonGamble.LOGGER.info("Partie lancée pour {} min", minutes);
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

    public static void stop(MinecraftServer server, boolean announce) {
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
        HappyHour.reset();
        Twists.reset();
        ArenaBattles.reset();
        arenaPrepared = false;
        if (announce) Leaderboard.hide(server);
        if (running && announce) {
            server.getPlayerList().broadcastSystemMessage(Component.translatable("game.cobblemongamble.stopped"), false);
            GameStats.announce(server);
        }
        running = false;
    }

    /** Un joueur qui rejoint en cours de partie voit le chrono. */
    public static void onJoin(ServerPlayer player) {
        if (running && bar != null) bar.addPlayer(player);
    }

    public static void tick(MinecraftServer server) {
        if (!running) {
            HappyHour.tick(server); // happy hour lancée à la main hors partie
            return;
        }
        HappyHour.tick(server);
        Twists.tick(server);
        if (ticksLeft % 100 == 0) Leaderboard.update(server);
        ticksLeft--;
        if (ticksLeft % 20 == 0) {
            bar.setName(barName());
            bar.setProgress(Math.max(0f, (float) ticksLeft / totalTicks));
            long s = ticksLeft / 20;
            if (s == 600 || s == 300 || s == 60) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    title(p, Component.literal(""), Component.translatable("game.cobblemongamble.warning", s / 60)
                            .withStyle(ChatFormatting.YELLOW));
                    p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.MASTER, 1f, 1f);
                }
            }
            int countdown = countdownSeconds();
            if (!arenaPrepared && s <= Math.max(countdown, ARENA_LEAD_SECONDS)) {
                // Le stade est recollé petit à petit pendant la dernière minute (ou dès le décompte s'il est plus long),
                // pour ne jamais figer le serveur ; il est prêt (chunks chargés) au moment de la TP.
                arenaPrepared = ArenaStructure.start(server);
            }
            if (s > 0 && s <= countdown) {
                bar.setColor(BossEvent.BossBarColor.RED);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    countdownTitle(p, Component.literal(String.valueOf(s)).withStyle(ChatFormatting.RED),
                            Component.translatable("game.cobblemongamble.arena.countdown", s).withStyle(ChatFormatting.GOLD));
                    p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.MASTER, 1f,
                            0.5f + Math.min(10, s) * 0.1f);
                }
            }
        }
        if (ticksLeft <= 0) {
            endPhase(server);
        }
    }

    private static Component barName() {
        long s = Math.max(0, ticksLeft / 20);
        Component base = Component.translatable("game.cobblemongamble.timer", String.format("%d:%02d", s / 60, s % 60));
        if (HappyHour.active()) {
            return Component.empty().append(base).append(Component.literal("  ★ ").withStyle(ChatFormatting.LIGHT_PURPLE))
                    .append(Component.translatable("fun.cobblemongamble.happy_hour.title").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        Component ev = Twists.activeEventName();
        if (ev != null) {
            return Component.empty().append(base).append(Component.literal("  ⚡ ").withStyle(ChatFormatting.AQUA))
                    .append(ev.copy().withStyle(ChatFormatting.AQUA));
        }
        return base;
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
            return;
        }
        stop(server, false);
        running = true;
        totalTicks = ticks;
        ticksLeft = ticks;
        bar = new ServerBossEvent(barName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) bar.addPlayer(p);
    }

    /** Fin du temps : arène + niveau 50. */
    public static void endPhase(MinecraftServer server) {
        Leaderboard.update(server);
        GameStats.announce(server);
        boolean prepared = arenaPrepared;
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
            title(p, Component.translatable("game.cobblemongamble.arena.title").withStyle(ChatFormatting.RED),
                    Component.translatable("game.cobblemongamble.arena.subtitle", cfg.arenaLevel));
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 1f, 1f);
            i++;
        }
        if (arena != null) ArenaBattles.begin(server);
        if (arena == null) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.translatable("game.cobblemongamble.arena.not_set").withStyle(ChatFormatting.GRAY), false);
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

    /** Titre court (pas de fondu) pour que chaque seconde du décompte s'affiche nettement. */
    private static void countdownTitle(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 25, 5));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }

    public static void title(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 15));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }
}
