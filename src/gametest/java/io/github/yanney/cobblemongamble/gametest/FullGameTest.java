package io.github.yanney.cobblemongamble.gametest;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.authlib.GameProfile;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.ArenaZone;
import io.github.yanney.cobblemongamble.game.DuelManager;
import io.github.yanney.cobblemongamble.game.GameManager;
import io.github.yanney.cobblemongamble.game.GameStats;
import io.github.yanney.cobblemongamble.game.TeamValue;
import io.github.yanney.cobblemongamble.game.Twists;
import io.github.yanney.cobblemongamble.network.HudPayload;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Une partie entière d'une minute avec deux joueurs simulés : affichage, duel de mise, arène et combat final. */
public class FullGameTest implements FabricGameTest {
    private static final int MAX_TICKS = 300000;
    private static final List<BattleVictoryEvent> VICTORIES = new ArrayList<>();

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = MAX_TICKS)
    public void fullGame(GameTestHelper helper) {
        CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.LOWEST, (Consumer<BattleVictoryEvent>) VICTORIES::add);
        MinecraftServer server = helper.getLevel().getServer();
        GambleConfig cfg = GambleConfig.get();
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Vec3 arena = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 4)));
        cfg.game.useArenaStructure = false;
        cfg.game.arenaSet = true;
        cfg.game.arenaX = arena.x;
        cfg.game.arenaY = arena.y;
        cfg.game.arenaZ = arena.z;
        cfg.fun.eventsEnabled = false;
        ServerPlayer a = join(helper, "Joueur1", 0), b = join(helper, "Joueur2", 1);
        List<ServerPlayer> players = List.of(a, b);
        for (String s : new String[]{"bulbasaur", "pikachu", "eevee"}) give(a, s);
        for (String s : new String[]{"charmander", "squirtle", "machop"}) give(b, s);

        helper.assertFalse(GameManager.hud(server).running(), "rien à afficher avant la partie");
        GameManager.start(server, 1);
        Twists.startEvent(server, Twists.Event.CRASH);
        HudPayload hud = GameManager.hud(server);
        helper.assertTrue(hud.running() && hud.secondsLeft() == 60, "temps affiché : " + hud.secondsLeft());
        helper.assertTrue(hud.event().equals("crash") && hud.eventSeconds() == 180, "événement affiché : " + hud.event());
        helper.assertTrue(hud.rows().contains(new HudPayload.Row("Joueur1", (int) Math.round(TeamValue.of(a)))),
                "valeur d'équipe affichée : " + hud.rows());
        cfg.fun.leaderboard = false;
        helper.assertTrue(GameManager.hud(server).rows().isEmpty(), "classement coupé : aucune ligne");
        cfg.fun.leaderboard = true;

        helper.assertTrue(DuelManager.challenge(a, b, 1) == 1 && DuelManager.accept(b, 1) == 1, "duel de mise refusé");
        // Le tirage attend la fin de l'écran de duel.
        helper.runAfterDelay(ScenePayload.VERSUS_TICKS - 10, () ->
                helper.assertTrue(partySize(a) == 3 && partySize(b) == 3, "tirage pendant l'écran de duel"));
        helper.runAfterDelay(ScenePayload.VERSUS_TICKS + 10, () ->
                helper.assertTrue(Math.abs(partySize(a) - partySize(b)) == 2, "le gagnant doit prendre le Pokémon du perdant"));

        helper.onEachTick(() -> {
            for (ServerPlayer p : players) {
                // Un vrai client confirme ses téléportations : sans ça, les chunks autour du joueur ne tournent pas.
                p.serverLevel().getChunkSource().move(p);
                fallInBattle(helper, p);
                playRandomly(p);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(VICTORIES.size() == 1, "combats gagnés : " + VICTORIES.size() + " sur 1");
            helper.assertFalse(GameManager.isRunning(), "la partie doit être finie");
            helper.assertFalse(GameManager.hud(server).running(), "l'affichage doit disparaître dans l'arène");
            for (ServerPlayer p : players) {
                helper.assertTrue(p.position().distanceTo(arena) < 8, p.getScoreboardName() + " n'est pas dans l'arène");
                for (Pokemon pk : Cobblemon.INSTANCE.getStorage().getParty(p)) {
                    helper.assertTrue(pk.getLevel() == cfg.game.arenaLevel, "niveau d'arène : " + pk.getLevel());
                    // Un combat de la finale ne rapporte rien : un seul point d'expérience suffit à échouer, pas seulement un niveau.
                    helper.assertTrue(pk.getExperience() == pk.getExperienceGroup().getExperience(cfg.game.arenaLevel),
                            "expérience gagnée au stade : " + pk.getSpecies().getName());
                }
            }
            // Cobblemon retire un Pokémon sorti pendant que Minecraft parcourt les entités pour enlever son dresseur :
            // selon leur ordre, le serveur peut planter (vu une fois sur GitHub). On les rappelle donc avant.
            for (ServerPlayer p : players) Cobblemon.INSTANCE.getStorage().getParty(p).forEach(Pokemon::recall);
            for (ServerPlayer p : players) server.getPlayerList().remove(p);
        });
    }

    /** Fin du chrono dans le pire cas : un joueur a tout perdu, l'autre est mort. L'autre doit quand même gagner. */
    @GameTest(template = EMPTY_STRUCTURE, batch = "forfait", timeoutTicks = 2000)
    public void emptyTeamForfeits(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        GambleConfig cfg = GambleConfig.get();
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Vec3 arena = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 4)));
        cfg.game.useArenaStructure = false;
        cfg.game.arenaSet = true;
        cfg.game.arenaX = arena.x;
        cfg.game.arenaY = arena.y;
        cfg.game.arenaZ = arena.z;
        GameStats.reset();
        UUID ruined = join(helper, "SansEquipe", 0).getUUID();
        ServerPlayer dead = join(helper, "Mort", 1);
        UUID winner = dead.getUUID();
        give(dead, "eevee");
        dead.setInvulnerable(false);
        dead.kill();
        helper.assertTrue(dead.isDeadOrDying(), "le joueur doit être mort avant la fin du chrono");
        server.overworld().setDayTime(18000);
        GameManager.endPhase(server);
        helper.assertTrue(server.overworld().getDayTime() == 30000, "midi du lendemain dans l'arène : " + server.overworld().getDayTime());
        ServerPlayer back = server.getPlayerList().getPlayer(winner);
        helper.assertTrue(back.isAlive() && back.position().distanceTo(arena) < 8, "le joueur mort doit réapparaître dans l'arène");
        helper.succeedWhen(() -> {
            helper.assertTrue(GameStats.duelsWon(server.getPlayerList().getPlayer(winner)) == 1, "victoire par forfait attendue");
            helper.assertTrue(GameStats.duelsWon(server.getPlayerList().getPlayer(ruined)) == 0, "une équipe vide ne gagne pas");
            for (UUID id : List.of(ruined, winner)) server.getPlayerList().remove(server.getPlayerList().getPlayer(id));
        });
    }

    /** Le monde se ferme en pleine partie : au retour, le chrono et les joueurs sont retrouvés, et il attend les absents. */
    @GameTest(template = EMPTY_STRUCTURE, batch = "reprise", timeoutTicks = 400)
    public void gameSurvivesRestart(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer a = join(helper, "Hote", 0), b = join(helper, "Ami", 1);
        GameManager.start(server, 1);
        helper.runAfterDelay(100, () -> {
            long left = GameManager.secondsLeft();
            helper.assertTrue(left < 60, "le chrono doit avancer : " + left);
            GameManager.shutdown(server);
            helper.assertFalse(GameManager.isRunning(), "rien ne tourne une fois le monde fermé");
            server.getPlayerList().remove(b);
            GameManager.restore(server);
            helper.assertTrue(GameManager.isRunning() && GameManager.secondsLeft() == left, "chrono retrouvé : " + GameManager.secondsLeft());
            helper.runAfterDelay(60, () -> {
                helper.assertTrue(GameManager.secondsLeft() == left, "le chrono doit attendre le joueur absent");
                helper.assertTrue(GameManager.resume(server), "reprise sans attendre");
                helper.assertFalse(GameManager.resume(server), "déjà repartie");
                helper.runAfterDelay(60, () -> {
                    helper.assertTrue(GameManager.secondsLeft() < left, "le chrono doit repartir");
                    GameManager.stop(server, false);
                    GameManager.restore(server);
                    helper.assertFalse(GameManager.isRunning(), "une partie arrêtée ne revient pas");
                    server.getPlayerList().remove(a);
                    helper.succeed();
                });
            });
        });
    }

    /** Le stade est collé au-dessus du point de départ : personne n'apparaît sur son toit. */
    @GameTest(template = EMPTY_STRUCTURE, batch = "toit", timeoutTicks = 200)
    public void nobodySpawnsOnTheStadiumRoof(GameTestHelper helper) throws IOException {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos corner = helper.absolutePos(new BlockPos(0, 0, 0)), oldSpawn = level.getSharedSpawnPos();
        float oldAngle = level.getSharedSpawnAngle();
        int radius = level.getGameRules().getInt(GameRules.RULE_SPAWN_RADIUS);
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                // Le plafond de barrières de la structure de test servirait de sol.
                for (int y = 1; y < 30; y++) level.setBlockAndUpdate(corner.offset(x, y, z), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(corner.offset(x, 30, z), Blocks.STONE.defaultBlockState());
            }
        }
        level.setDefaultSpawnPos(corner.offset(4, 1, 4), 0);
        level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
        Path zone = server.getWorldPath(LevelResource.ROOT).resolve("cobblemongamble").resolve("stade.json");
        double roof = corner.getY() + 31, ground = corner.getY() + 1;
        try {
            Files.deleteIfExists(zone);
            ServerPlayer before = connect(helper, "SansStade");
            helper.assertTrue(before.getY() == roof, "Minecraft choisit le bloc le plus haut : " + before.getY());

            Files.createDirectories(zone.getParent());
            Files.writeString(zone, "{\"dimension\":\"minecraft:overworld\",\"x\":" + corner.getX() + ",\"y\":" + (corner.getY() + 20)
                    + ",\"z\":" + corner.getZ() + ",\"sizeX\":8,\"sizeY\":11,\"sizeZ\":8}");
            ServerPlayer first = connect(helper, "Nouveau");
            helper.assertTrue(first.getY() == ground, "première arrivée sous le stade : " + first.getY());

            UUID id = before.getUUID();
            before.setInvulnerable(false);
            before.kill();
            before.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            ServerPlayer back = server.getPlayerList().getPlayer(id);
            helper.assertTrue(back.isAlive() && back.getY() == ground, "réapparition sous le stade : " + back.getY());
            ArenaZone.load(server);
            helper.assertTrue(ArenaZone.noSpawn(level, corner.offset(4, 25, 4)), "rien n'apparaît dans le stade");
            helper.assertFalse(ArenaZone.noSpawn(level, corner.offset(4, 1, 4)), "sous le stade, les apparitions continuent");
            for (ServerPlayer p : List.of(first, back)) server.getPlayerList().remove(p);
        } finally {
            Files.deleteIfExists(zone);
            ArenaZone.load(server);
            level.setDefaultSpawnPos(oldSpawn, oldAngle);
            level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(radius, server);
        }
        helper.succeed();
    }

    private static void give(ServerPlayer p, String species) {
        Cobblemon.INSTANCE.getStorage().getParty(p).add(PokemonSpecies.INSTANCE.getByName(species).create(20));
    }

    private static int partySize(ServerPlayer p) {
        int n = 0;
        for (Pokemon ignored : Cobblemon.INSTANCE.getStorage().getParty(p)) n++;
        return n;
    }

    /** Joue un coup au hasard dès que Cobblemon attend le choix de ce joueur. */
    private static void playRandomly(ServerPlayer player) {
        PokemonBattle battle = BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player);
        if (battle == null || battle.getEnded()) return;
        BattleActor actor = battle.getActor(player);
        if (actor == null || !actor.getMustChoose()) return;
        ShowdownActionRequest request = actor.getRequest();
        if (request == null || request.getWait()) return;
        // Cobblemon n'efface ce choix que pour ses dresseurs : sans cela un Pokémon rappelé de force bloque le combat.
        actor.getPokemonList().forEach(p -> p.setWillBeSwitchedIn(false));
        RandomBattleAI ai = new RandomBattleAI();
        actor.setActionResponses(request.iterate(actor.getActivePokemon(),
                (active, moves, force) -> ai.choose(active, battle, actor.getSide(), moves, force)));
    }

    /** Une chute mortelle en pleine finale ne doit pas tuer : le combat serait coupé. */
    private static void fallInBattle(GameTestHelper helper, ServerPlayer p) {
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(p) == null) return;
        p.setInvulnerable(false);
        p.hurt(p.damageSources().fall(), 1000);
        p.setInvulnerable(true);
        helper.assertTrue(p.isAlive(), "personne ne doit mourir pendant la finale");
    }

    /** Un joueur jamais venu entre dans le monde, au point de départ. */
    private static ServerPlayer connect(GameTestHelper helper, String name) {
        MinecraftServer server = helper.getLevel().getServer();
        // Le serveur de test ne simule que le chunk du joueur : un Pokémon envoyé juste à côté y resterait figé, et le combat avec lui.
        server.getPlayerList().setViewDistance(5);
        server.getPlayerList().setSimulationDistance(5);
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        return player;
    }

    private static ServerPlayer join(GameTestHelper helper, String name, int index) {
        ServerPlayer player = connect(helper, name);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + index * 2 % 6, 1, 2 + index)));
        player.teleportTo(helper.getLevel(), at.x, at.y, at.z, 0f, 0f);
        player.setInvulnerable(true);
        return player;
    }
}
