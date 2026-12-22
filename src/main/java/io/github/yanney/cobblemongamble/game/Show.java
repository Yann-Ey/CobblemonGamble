package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import io.github.yanney.cobblemongamble.network.ScenePayload.Mon;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Tout ce que la partie montre aux joueurs : enseignes, duel, Panthéon et notifications.
 * Un client sans le mod reçoit à la place un titre ou un message de Minecraft.
 */
public final class Show {
    private Show() {}

    /** Enseigne qui tombe du haut de l'écran. */
    public static void sign(ServerPlayer p, Component title, Component subtitle) {
        send(p, new ScenePayload(ScenePayload.SIGN, title, subtitle, 0, List.of(), List.of()), title, subtitle);
    }

    static void signAll(MinecraftServer server, Component title, Component subtitle) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sign(p, title, subtitle);
    }

    /** Une seconde du compte à rebours : un grand chiffre, sans rien cacher du jeu. */
    static void count(ServerPlayer p, int seconds, Component subtitle) {
        Component number = Component.literal(String.valueOf(seconds)).withStyle(ChatFormatting.RED);
        send(p, new ScenePayload(ScenePayload.COUNT, number, Component.empty(), 0, List.of(), List.of()), number, subtitle);
    }

    /** Écran de duel ; compter {@link ScenePayload#VERSUS_TICKS} avant la suite. */
    static void versus(List<ServerPlayer> viewers, ServerPlayer a, ServerPlayer b) {
        Component title = Component.translatable("game.cobblemongamble.battle.title").withStyle(ChatFormatting.RED);
        Component names = Component.translatable("game.cobblemongamble.battle.vs", a.getDisplayName(), b.getDisplayName())
                .withStyle(ChatFormatting.GOLD);
        ScenePayload scene = new ScenePayload(ScenePayload.VERSUS, title, names, 0,
                List.of(GameStats.side(a), GameStats.side(b)), List.of());
        for (ServerPlayer p : viewers) send(p, scene, title, names);
    }

    /** Panthéon : le champion, ses Pokémon et les scores de chacun. */
    public static void hall(MinecraftServer server, ServerPlayer winner) {
        List<ServerPlayer> all = new ArrayList<>(List.of(winner));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p != winner && !p.isSpectator()) all.add(p);
        Component title = Component.translatable("scene.cobblemongamble.wins", winner.getGameProfile().getName());
        ScenePayload scene = new ScenePayload(ScenePayload.HALL, title, Component.empty(), 1,
                all.stream().map(GameStats::side).toList(), party(winner).stream().map(Show::mon).toList());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            send(p, scene, Component.translatable("game.cobblemongamble.battle.champion").withStyle(ChatFormatting.GOLD),
                    winner.getDisplayName().copy().withStyle(ChatFormatting.YELLOW));
        }
    }

    private static void send(ServerPlayer p, ScenePayload scene, Component title, Component subtitle) {
        if (ServerPlayNetworking.canSend(p, ScenePayload.TYPE)) ServerPlayNetworking.send(p, scene);
        else GameManager.title(p, title, subtitle);
    }

    static List<Pokemon> party(ServerPlayer p) {
        List<Pokemon> list = new ArrayList<>();
        for (Pokemon pk : Cobblemon.INSTANCE.getStorage().getParty(p)) list.add(pk);
        return list;
    }

    public static Mon mon(Pokemon pk) {
        boolean normal = pk.getForm().getName().equals(pk.getSpecies().getStandardForm().getName());
        return new Mon(pk.getDisplayName(false), pk.getSpecies().getResourceIdentifier(),
                normal ? pk.getSpecies().getNationalPokedexNumber() : 0, List.copyOf(pk.getAspects()), pk.getLevel());
    }

    /** Notification à tout le monde, avec la tête du joueur concerné. */
    public static void notice(ServerPlayer about, Component text, Component chat) {
        for (ServerPlayer p : about.getServer().getPlayerList().getPlayers()) notice(p, NoticePayload.FACE, about, text, chat);
    }

    /** Comme {@link #notice(ServerPlayer, Component, Component)}, sauf au joueur concerné : il l'a vu lui-même. */
    public static void noticeOthers(ServerPlayer about, Component text, Component chat) {
        for (ServerPlayer p : about.getServer().getPlayerList().getPlayers()) {
            if (p != about) notice(p, NoticePayload.FACE, about, text, chat);
        }
    }

    /** Notification à tout le monde, avec une image. */
    public static void notice(MinecraftServer server, int icon, Component text, Component chat) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) notice(p, icon, null, text, chat);
    }

    public static void notice(ServerPlayer to, int icon, ServerPlayer about, Component text, Component chat) {
        if (!ServerPlayNetworking.canSend(to, NoticePayload.TYPE)) {
            to.sendSystemMessage(chat);
            return;
        }
        ServerPlayNetworking.send(to, new NoticePayload(icon, about == null ? "" : about.getGameProfile().getName(), text));
    }
}
