package io.github.yanney.cobblemongamble.game;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.events.pokemon.ExperienceGainedEvent;
import com.cobblemon.mod.common.api.pokemon.experience.BattleExperienceSource;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Combats automatiques dans l'arène, façon « roi de la colline » :
 * deux joueurs tirés au sort s'affrontent, le gagnant reste et affronte le suivant, jusqu'au champion.
 * À 2 joueurs c'est un simple 1 contre 1. Les deux équipes sont soignées avant chaque combat.
 */
public final class ArenaBattles {
    /** Pause avant chaque combat, pour que les joueurs se voient arriver. */
    private static final int DELAY_TICKS = 60;

    private static final Deque<UUID> waiting = new ArrayDeque<>();
    private static UUID holder;      // joueur qui reste en lice (gagnant du dernier combat)
    private static UUID challenger;
    private static UUID battleId;
    private static UUID lastBattleId; // gardé après la victoire : l'expérience peut arriver juste après
    private static boolean shown;    // écran de duel en cours
    private static int startIn = -1; // ticks avant le prochain combat, -1 = rien de prévu
    private static long noon = -1;    // heure tenue pendant les combats, -1 = le temps passe normalement
    private static boolean missing;  // un joueur attendu n'est plus là
    private static boolean fought;   // au moins un combat ou un forfait a eu lieu
    private static boolean registered;
    private static MinecraftServer server;

    private ArenaBattles() {}

    public static void register() {
        if (registered) return;
        registered = true;
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.NORMAL, (Consumer<BattleVictoryEvent>) ArenaBattles::onVictory);
        // Tout le monde reste au même niveau : sans ça, le gagnant aborde le combat suivant au-dessus des autres.
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.NORMAL, (Consumer<ExperienceGainedEvent.Pre>) event -> {
            if (event.getSource() instanceof BattleExperienceSource source
                    && source.getBattle().getBattleId().equals(lastBattleId)) event.cancel();
        });
        // Une mort coupe le combat, et donc la finale : personne ne prend de dégâts au stade (sauf /kill et le vide).
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) ->
                !(active() && victim instanceof ServerPlayer && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
    }

    private static boolean active() {
        return holder != null || battleId != null || startIn >= 0;
    }

    /** Appelé après la téléportation dans l'arène. expected : nombre de joueurs présents au début de la partie. */
    public static void begin(MinecraftServer srv, int expected) {
        reset();
        server = srv;
        if (GambleConfig.get().game.arenaDaylight) {
            ServerLevel level = server.overworld();
            long time = level.getDayTime();
            noon = time - Math.floorMod(time, 24000L) + 6000;
            if (noon < time) noon += 24000; // toujours vers l'avant
            level.setDayTime(noon);
            level.setWeatherParameters(24000, 0, false, false);
        }
        if (!GambleConfig.get().game.autoBattle) {
            noon = -1;
            return;
        }
        List<UUID> ids = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) ids.add(p.getUUID());
        if (ids.size() < 2) {
            noon = -1;
            if (expected > 1) interrupted();
            return;
        }
        Collections.shuffle(ids);
        holder = ids.get(0);
        waiting.addAll(ids.subList(1, ids.size()));
        startIn = DELAY_TICKS;
    }

    public static void reset() {
        waiting.clear();
        holder = null;
        challenger = null;
        battleId = null;
        startIn = -1;
        shown = false;
        noon = -1;
        missing = false;
        fought = false;
    }

    /** Un joueur a quitté la finale : pas de champion par défaut, on explique comment la relancer. */
    private static void interrupted() {
        CobblemonGamble.LOGGER.info("Finale interrompue : un joueur manque");
        server.getPlayerList().broadcastSystemMessage(Component.translatable("game.cobblemongamble.battle.interrupted")
                .withStyle(ChatFormatting.YELLOW), false);
        reset();
    }

    public static void tick(MinecraftServer srv) {
        server = srv;
        if (noon >= 0) server.overworld().setDayTime(noon);
        if (battleId != null) {
            // Combat terminé sans vainqueur (fuite, déconnexion…) : on arrête le tournoi.
            if (BattleRegistry.INSTANCE.getBattle(battleId) == null && server.getTickCount() % 20 == 0) {
                interrupted();
            }
            return;
        }
        if (startIn < 0) return;
        if (startIn-- > 0) return;
        startIn = -1;
        if (shown) fight(server);
        else startNext(server);
    }

    private static void startNext(MinecraftServer server) {
        ServerPlayer a = holder == null ? null : server.getPlayerList().getPlayer(holder);
        if (a == null) {
            // Le joueur en lice est parti : le suivant prend sa place.
            missing |= holder != null;
            if (waiting.isEmpty()) {
                if (missing) interrupted();
                else reset();
                return;
            }
            holder = waiting.poll();
            startIn = 0;
            return;
        }
        ServerPlayer b = null;
        while (b == null && !waiting.isEmpty()) {
            challenger = waiting.poll();
            b = server.getPlayerList().getPlayer(challenger);
            missing |= b == null;
        }
        if (b == null) {
            if (missing && !fought) {
                interrupted();
                return;
            }
            champion(server, a);
            return;
        }
        // Perdre un Pokémon misé peut laisser une équipe vide : ce joueur perd par forfait, et la partie a quand même un champion.
        boolean aReady = canFight(a), bReady = canFight(b);
        if (!aReady || !bReady) {
            fought = true;
            forfeit(aReady ? b : a);
            if (!aReady && !bReady) forfeit(b);
            if (!aReady) holder = bReady ? challenger : null;
            if (bReady && !aReady) GameStats.duelWon(b);
            else if (aReady) GameStats.duelWon(a);
            startIn = DELAY_TICKS;
            return;
        }
        Show.versus(server.getPlayerList().getPlayers(), a, b);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 1f, 1.2f);
        }
        shown = true;
        startIn = ScenePayload.VERSUS_TICKS;
    }

    private static boolean canFight(ServerPlayer p) {
        for (Pokemon pk : Show.party(p)) if (!pk.isFainted()) return true;
        return false;
    }

    private static void forfeit(ServerPlayer p) {
        Show.notice(p, Component.translatable("notice.cobblemongamble.forfeit").withStyle(ChatFormatting.RED),
                Component.translatable("game.cobblemongamble.battle.forfeit", p.getDisplayName()).withStyle(ChatFormatting.RED));
    }

    /** Arrête le combat en cours de ce joueur, contre un sauvage par exemple. */
    static void stopBattle(ServerPlayer p) {
        PokemonBattle battle = BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(p);
        if (battle != null) battle.stop();
    }

    /** L'écran de duel est fini : le combat commence, si les deux joueurs sont toujours là. */
    private static void fight(MinecraftServer server) {
        shown = false;
        ServerPlayer a = server.getPlayerList().getPlayer(holder), b = server.getPlayerList().getPlayer(challenger);
        if (a == null || b == null) {
            missing = true;
            if (b != null) waiting.addFirst(challenger);
            startNext(server);
            return;
        }
        stopBattle(a);
        stopBattle(b);
        BattleStartResult result = BattleBuilder.INSTANCE.pvp1v1(a, b, null, null, BattleFormat.Companion.getGEN_9_SINGLES(), false, true);
        if (result instanceof SuccessfulBattleStart ok) {
            battleId = lastBattleId = ok.getBattle().getBattleId();
        } else {
            server.getPlayerList().broadcastSystemMessage(Component.translatable("game.cobblemongamble.battle.error",
                    a.getDisplayName(), b.getDisplayName()).withStyle(ChatFormatting.RED), false);
            reset();
        }
    }

    private static void onVictory(BattleVictoryEvent event) {
        if (battleId == null || !battleId.equals(event.getBattle().getBattleId())) return;
        UUID winner = null;
        for (BattleActor actor : event.getWinners()) {
            for (UUID id : actor.getPlayerUUIDs()) { winner = id; break; }
            if (winner != null) break;
        }
        battleId = null;
        fought = true;
        if (winner == null || server == null) { reset(); return; }
        holder = winner;
        ServerPlayer w = server.getPlayerList().getPlayer(winner);
        if (w != null) GameStats.duelWon(w);
        if (waiting.isEmpty()) {
            if (w != null) champion(server, w);
            else reset();
            return;
        }
        if (w != null) {
            Show.notice(w, Component.translatable("notice.cobblemongamble.next"),
                    Component.translatable("game.cobblemongamble.battle.next", w.getDisplayName()).withStyle(ChatFormatting.YELLOW));
        }
        startIn = DELAY_TICKS;
    }

    private static void champion(MinecraftServer server, ServerPlayer w) {
        Show.hall(server, w);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
        }
        reset();
    }
}
