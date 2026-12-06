package io.github.yanney.cobblemongamble.game;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /gamble menu       → menu de début de partie
 * /gamble start <min> → lance directement
 * /gamble stop       → arrête le chrono
 * /gamble arena      → passe tout de suite à l'arène
 * /gamble setarena   → l'arène est ici
 * /gamble happyhour  → lance la happy hour tout de suite
 */
public final class GambleCommands {
    private GambleCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // /duel <joueur> <case 1-6>, /duel accept <case 1-6>, /duel refuse : ouvert à tous les joueurs
        dispatcher.register(Commands.literal("duel")
                .then(Commands.literal("accept")
                        .then(Commands.argument("slot", IntegerArgumentType.integer(1, 6)).executes(ctx ->
                                DuelManager.accept(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "slot")))))
                .then(Commands.literal("refuse").executes(ctx -> DuelManager.refuse(ctx.getSource().getPlayerOrException())))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("slot", IntegerArgumentType.integer(1, 6)).executes(ctx ->
                                DuelManager.challenge(ctx.getSource().getPlayerOrException(),
                                        EntityArgument.getPlayer(ctx, "player"), IntegerArgumentType.getInteger(ctx, "slot"))))));

        GambleConfig.GameSettings cfg = GambleConfig.get().game;
        dispatcher.register(Commands.literal("gamble")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("menu").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    GambleConfig.GameSettings c = GambleConfig.get().game;
                    ServerPlayNetworking.send(p, new OpenSetupPayload(c.defaultMinutes, c.minMinutes, c.maxMinutes,
                            GameManager.isRunning(), (int) GameManager.secondsLeft()));
                    return 1;
                }))
                .then(Commands.literal("start")
                        .executes(ctx -> {
                            GameManager.start(ctx.getSource().getServer(), GambleConfig.get().game.defaultMinutes);
                            return 1;
                        })
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 1440)).executes(ctx -> {
                            GameManager.start(ctx.getSource().getServer(), IntegerArgumentType.getInteger(ctx, "minutes"));
                            return 1;
                        })))
                .then(Commands.literal("stop").executes(ctx -> {
                    GameManager.stop(ctx.getSource().getServer(), true);
                    return 1;
                }))
                .then(Commands.literal("arena").executes(ctx -> {
                    GameManager.endPhase(ctx.getSource().getServer());
                    return 1;
                }))
                .then(Commands.literal("happyhour").executes(ctx -> {
                    HappyHour.start(ctx.getSource().getServer());
                    return 1;
                }))
                .then(Commands.literal("setarena").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    GambleConfig.GameSettings c = GambleConfig.get().game;
                    c.arenaDimension = p.level().dimension().location().toString();
                    c.arenaX = p.getX();
                    c.arenaY = p.getY();
                    c.arenaZ = p.getZ();
                    c.arenaSet = true;
                    GambleConfig.save();
                    ctx.getSource().sendSuccess(() -> Component.translatable("game.cobblemongamble.arena.saved",
                            String.format("%.0f %.0f %.0f", c.arenaX, c.arenaY, c.arenaZ)), true);
                    return 1;
                })));
    }
}
