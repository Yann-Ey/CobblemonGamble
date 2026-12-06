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
            giveKit(p, cfg);
            title(p, Component.translatable("game.cobblemongamble.start.title").withStyle(ChatFormatting.GOLD),
                    Component.translatable("game.cobblemongamble.start.subtitle", minutes));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
            if (cfg.offerStarter) offerStarter(p);
        }
        GameStats.reset();
        HappyHour.schedule(totalTicks, new java.util.Random());
        if (GambleConfig.get().fun.leaderboard) Leaderboard.show(server);
        CobblemonGamble.LOGGER.info("Partie lancée pour {} min", minutes);
    }

    public static void stop(MinecraftServer server, boolean announce) {
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
        HappyHour.reset();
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
            if (s > 0 && s <= 10) {
                bar.setColor(BossEvent.BossBarColor.RED);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    title(p, Component.literal(String.valueOf(s)).withStyle(ChatFormatting.RED), Component.literal(""));
                    p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.MASTER, 1f, 0.5f + s * 0.1f);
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
        return base;
    }

    /** Fin du temps : arène + niveau 50. */
    public static void endPhase(MinecraftServer server) {
        Leaderboard.update(server);
        GameStats.announce(server);
        stop(server, false);
        GambleConfig.GameSettings cfg = GambleConfig.get().game;
        ServerLevel arena = null;
        if (cfg.arenaSet) {
            ResourceLocation dim = ResourceLocation.tryParse(cfg.arenaDimension);
            if (dim != null) arena = server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        }
        int i = 0;
        int count = server.getPlayerList().getPlayers().size();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.containerMenu != p.inventoryMenu) p.closeContainer();
            setPartyLevel(p, cfg.arenaLevel, cfg.healInArena);
            if (arena != null) {
                // Les joueurs sont répartis en cercle de 4 blocs autour du point de l'arène.
                double angle = count <= 1 ? 0 : (Math.PI * 2 * i / count);
                double x = cfg.arenaX + Math.cos(angle) * (count <= 1 ? 0 : 4);
                double z = cfg.arenaZ + Math.sin(angle) * (count <= 1 ? 0 : 4);
                p.teleportTo(arena, x, cfg.arenaY, z, p.getYRot(), p.getXRot());
            }
            title(p, Component.translatable("game.cobblemongamble.arena.title").withStyle(ChatFormatting.RED),
                    Component.translatable("game.cobblemongamble.arena.subtitle", cfg.arenaLevel));
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 1f, 1f);
            i++;
        }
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
            if (empty) Cobblemon.INSTANCE.getStarterHandler().requestStarterChoice(player);
        } catch (Exception e) {
            CobblemonGamble.LOGGER.warn("Impossible d'ouvrir le choix du starter", e);
        }
    }

    public static void title(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 15));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }
}
