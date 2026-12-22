package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import io.github.yanney.cobblemongamble.value.SpinManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Duel de mise : deux joueurs misent chacun un Pokémon, le gagnant prend les deux.
 * Chance de gagner = valeur de son Pokémon ÷ valeur totale des deux.
 */
public final class DuelManager {
    /** pokemonId : le Pokémon annoncé au défi. S'il n'est plus dans cette case à l'acceptation, le duel est annulé. */
    private record Request(UUID challenger, UUID target, int challengerSlot, UUID pokemonId, long expires) {}

    private static final class Duel {
        final UUID a, b;
        final UUID pokemonA, pokemonB;
        int ticks = 0;

        Duel(UUID a, UUID b, UUID pokemonA, UUID pokemonB) {
            this.a = a;
            this.b = b;
            this.pokemonA = pokemonA;
            this.pokemonB = pokemonB;
        }
    }

    /** Demandes en attente, indexées par le joueur défié. */
    private static final Map<UUID, Request> REQUESTS = new HashMap<>();
    private static final Map<UUID, Duel> DUELS = new HashMap<>();
    private static final Random RANDOM = new Random();
    private static long now;

    private DuelManager() {}

    private static boolean busy(UUID id) {
        for (Duel d : DUELS.values()) if (d.a.equals(id) || d.b.equals(id)) return true;
        return false;
    }

    public static int challenge(ServerPlayer from, ServerPlayer to, int slot) {
        if (from == to) {
            from.sendSystemMessage(Component.translatable("duel.cobblemongamble.self").withStyle(ChatFormatting.RED));
            return 0;
        }
        Pokemon pk = PokemonBets.partyPokemon(from, slot - 1);
        if (pk == null) {
            from.sendSystemMessage(Component.translatable("duel.cobblemongamble.no_pokemon", slot).withStyle(ChatFormatting.RED));
            return 0;
        }
        if (!PokemonBets.available(from, pk)) {
            from.sendSystemMessage(Component.translatable("msg.cobblemongamble.pokemon_busy").withStyle(ChatFormatting.RED));
            return 0;
        }
        if (busy(from.getUUID()) || busy(to.getUUID())) {
            from.sendSystemMessage(Component.translatable("duel.cobblemongamble.busy").withStyle(ChatFormatting.RED));
            return 0;
        }
        int timeout = GambleConfig.get().fun.duelTimeoutSeconds;
        REQUESTS.put(to.getUUID(), new Request(from.getUUID(), to.getUUID(), slot - 1, pk.getUuid(), now + timeout * 20L));
        Component name = PokemonBets.icon(pk, null).getHoverName();
        from.sendSystemMessage(Component.translatable("duel.cobblemongamble.sent", to.getDisplayName(), name).withStyle(ChatFormatting.GOLD));
        to.sendSystemMessage(Component.translatable("duel.cobblemongamble.received", from.getDisplayName(), name,
                (int) Math.round(PokemonValues.value(pk)), timeout).withStyle(ChatFormatting.GOLD));
        to.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.MASTER, 1f, 1.2f);
        return 1;
    }

    public static int accept(ServerPlayer target, int slot) {
        Request req = REQUESTS.remove(target.getUUID());
        MinecraftServer server = target.getServer();
        if (req == null || req.expires() < now) {
            target.sendSystemMessage(Component.translatable("duel.cobblemongamble.none").withStyle(ChatFormatting.RED));
            return 0;
        }
        ServerPlayer challenger = server.getPlayerList().getPlayer(req.challenger());
        Pokemon pa = challenger == null ? null : PokemonBets.partyPokemon(challenger, req.challengerSlot());
        Pokemon pb = PokemonBets.partyPokemon(target, slot - 1);
        // Le défieur a déplacé ou changé son Pokémon depuis le défi : on n'accepte pas un autre Pokémon que celui annoncé.
        if (challenger == null || pa == null || !pa.getUuid().equals(req.pokemonId())) {
            target.sendSystemMessage(Component.translatable("duel.cobblemongamble.gone").withStyle(ChatFormatting.RED));
            return 0;
        }
        if (pb != null && (!PokemonBets.available(target, pb) || !PokemonBets.available(challenger, pa))) {
            target.sendSystemMessage(Component.translatable("msg.cobblemongamble.pokemon_busy").withStyle(ChatFormatting.RED));
            REQUESTS.put(target.getUUID(), req);
            return 0;
        }
        if (pb == null) {
            target.sendSystemMessage(Component.translatable("duel.cobblemongamble.no_pokemon", slot).withStyle(ChatFormatting.RED));
            REQUESTS.put(target.getUUID(), req); // il peut réessayer avec une autre case
            return 0;
        }
        // Le défieur a pu lancer d'autres défis entre-temps : un seul duel à la fois par joueur,
        // sinon le même Pokémon serait misé deux fois (et le premier duel écrasé).
        if (busy(challenger.getUUID()) || busy(target.getUUID())) {
            target.sendSystemMessage(Component.translatable("duel.cobblemongamble.busy").withStyle(ChatFormatting.RED));
            return 0;
        }
        DUELS.put(challenger.getUUID(), new Duel(challenger.getUUID(), target.getUUID(), pa.getUuid(), pb.getUuid()));
        double va = PokemonValues.value(pa), vb = PokemonValues.value(pb);
        int pctA = (int) Math.round(100 * va / (va + vb));
        Component msg = Component.translatable("duel.cobblemongamble.start",
                challenger.getDisplayName(), PokemonBets.icon(pa, null).getHoverName(), pctA,
                target.getDisplayName(), PokemonBets.icon(pb, null).getHoverName(), 100 - pctA).withStyle(ChatFormatting.GOLD);
        server.getPlayerList().broadcastSystemMessage(msg, false);
        return 1;
    }

    public static int refuse(ServerPlayer target) {
        Request req = REQUESTS.remove(target.getUUID());
        if (req == null) return 0;
        ServerPlayer challenger = target.getServer().getPlayerList().getPlayer(req.challenger());
        if (challenger != null) {
            challenger.sendSystemMessage(Component.translatable("duel.cobblemongamble.refused", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
        }
        target.sendSystemMessage(Component.translatable("duel.cobblemongamble.refused_self").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    public static void tick(MinecraftServer server) {
        now++;
        REQUESTS.values().removeIf(r -> r.expires() < now);
        Iterator<Duel> it = DUELS.values().iterator();
        while (it.hasNext()) {
            Duel d = it.next();
            d.ticks++;
            ServerPlayer a = server.getPlayerList().getPlayer(d.a);
            ServerPlayer b = server.getPlayerList().getPlayer(d.b);
            if (a == null || b == null) {
                it.remove();
                server.getPlayerList().broadcastSystemMessage(Component.translatable("duel.cobblemongamble.cancelled")
                        .withStyle(ChatFormatting.GRAY), false);
                continue;
            }
            // Le tirage a lieu quand l'écran de duel est fini.
            if (d.ticks == 1) Show.versus(List.of(a, b), a, b);
            if (d.ticks > ScenePayload.VERSUS_TICKS) {
                it.remove();
                resolve(server, a, b, d);
            }
        }
    }

    private static Pokemon find(ServerPlayer p, UUID id) {
        for (int i = 0; i < 6; i++) {
            Pokemon pk = PokemonBets.partyPokemon(p, i);
            if (pk != null && pk.getUuid().equals(id)) return pk;
        }
        return null;
    }

    private static void resolve(MinecraftServer server, ServerPlayer a, ServerPlayer b, Duel d) {
        Pokemon pa = find(a, d.pokemonA), pb = find(b, d.pokemonB);
        if (pa == null || pb == null || !PokemonBets.available(a, pa) || !PokemonBets.available(b, pb)) {
            server.getPlayerList().broadcastSystemMessage(Component.translatable("duel.cobblemongamble.cancelled").withStyle(ChatFormatting.GRAY), false);
            return;
        }
        double va = PokemonValues.value(pa), vb = PokemonValues.value(pb);
        boolean aWins = RANDOM.nextDouble() < va / (va + vb);
        ServerPlayer winner = aWins ? a : b, loser = aWins ? b : a;
        Pokemon lost = aWins ? pb : pa;
        Component lostName = PokemonBets.icon(lost, null).getHoverName();
        PokemonBets.party(loser).remove(lost);
        if (!PokemonBets.give(winner, lost)) {
            // Équipe et PC du gagnant pleins : le Pokémon retourne chez le perdant plutôt que de disparaître.
            PokemonBets.give(loser, lost);
            server.getPlayerList().broadcastSystemMessage(Component.translatable("duel.cobblemongamble.storage_full",
                    winner.getDisplayName()).withStyle(ChatFormatting.GRAY), false);
            return;
        }
        PokemonBets.sendParty(winner);
        PokemonBets.sendParty(loser);
        if (GameManager.isRunning()) GameStats.duelWon(winner);
        Show.sign(winner, Component.translatable("gui.cobblemongamble.win").withStyle(ChatFormatting.GREEN),
                Component.translatable("duel.cobblemongamble.won", lostName));
        Show.sign(loser, Component.translatable("gui.cobblemongamble.lose").withStyle(ChatFormatting.RED),
                Component.translatable("duel.cobblemongamble.lost", lostName));
        winner.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
        loser.playNotifySound(SoundEvents.ITEM_BREAK, SoundSource.MASTER, 1f, 0.6f);
        SpinManager.launchFireworks(winner.serverLevel(), winner, 3);
        Component chat = Component.translatable("duel.cobblemongamble.result",
                winner.getDisplayName(), lostName, loser.getDisplayName()).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p == winner || p == loser) continue;
            Show.notice(p, NoticePayload.FACE, winner, Component.translatable("notice.cobblemongamble.wins", lostName)
                    .withStyle(ChatFormatting.GOLD), chat);
        }
    }
}
