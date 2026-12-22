package io.github.yanney.cobblemongamble.game;

import net.minecraft.ChatFormatting;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import io.github.yanney.cobblemongamble.value.ItemValues;

/**
 * /gamble menu       → menu de début de partie
 * /gamble start <min> → lance directement
 * /gamble stop       → arrête le chrono
 * /gamble resume     → relance le chrono d'une partie retrouvée, sans attendre les absents
 * /gamble arena      → décompte puis arène (/gamble arena now : sans décompte)
 * /gamble arena save <coin1> <coin2> → copie une zone de la map comme arène (recollée en 0,0 à chaque partie)
 * /gamble arena build → recolle l'arène et y téléporte (vérification)
 * /gamble setarena   → l'arène est ici
 * /gamble debug pantheon → montre l'écran de fin
 * /gamble happyhour  → lance la happy hour tout de suite
 * /gamble value [case] → valeur de l'objet en main, ou du Pokémon de la case 1-6
 */
public final class GambleCommands {
    private GambleCommands() {}

    private static String format(double v) {
        return v >= 100 ? String.format(java.util.Locale.ROOT, "%.0f", v) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }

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
                    GameSetup.open(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("start")
                        .executes(ctx -> {
                            GameManager.start(ctx.getSource().getServer(), GambleConfig.get().game.defaultMinutes);
                            return 1;
                        })
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 1440)).executes(ctx -> {
                            int minutes = IntegerArgumentType.getInteger(ctx, "minutes");
                            GambleConfig.GameSettings g = GambleConfig.get().game;
                            if (minutes < g.minMinutes || minutes > g.maxMinutes) {
                                ctx.getSource().sendSystemMessage(Component.translatable("game.cobblemongamble.clamped",
                                        g.minMinutes, g.maxMinutes).withStyle(ChatFormatting.YELLOW));
                            }
                            GameManager.start(ctx.getSource().getServer(), minutes);
                            return 1;
                        })))
                .then(Commands.literal("stop").executes(ctx -> {
                    GameManager.stop(ctx.getSource().getServer(), true);
                    return 1;
                }))
                .then(Commands.literal("resume").executes(ctx -> {
                    if (GameManager.resume(ctx.getSource().getServer())) return 1;
                    ctx.getSource().sendFailure(Component.translatable("game.cobblemongamble.not_paused"));
                    return 0;
                }))
                .then(Commands.literal("arena")
                        // /gamble arena : décompte puis arène
                        .executes(ctx -> {
                            GameManager.arenaCountdown(ctx.getSource().getServer());
                            return 1;
                        })
                        // /gamble arena now : tout de suite, sans décompte
                        .then(Commands.literal("now").executes(ctx -> {
                            GameManager.endPhase(ctx.getSource().getServer());
                            return 1;
                        }))
                        // /gamble arena save <coin1> <coin2> : copie cette zone de la map comme arène
                        .then(Commands.literal("save")
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(ctx -> {
                                            CommandSourceStack src = ctx.getSource();
                                            BlockPos from = BlockPosArgument.getLoadedBlockPos(ctx, "from");
                                            BlockPos to = BlockPosArgument.getLoadedBlockPos(ctx, "to");
                                            try {
                                                String size = ArenaStructure.save(src.getLevel(), from, to, src.getPosition());
                                                GambleConfig.GameSettings c = GambleConfig.get().game;
                                                c.arenaDimension = src.getLevel().dimension().location().toString();
                                                GambleConfig.save();
                                                src.sendSuccess(() -> Component.translatable("game.cobblemongamble.arena.structure_saved",
                                                        size, ArenaStructure.file().getFileName().toString()), true);
                                                return 1;
                                            } catch (ArenaStructure.TooBigException e) {
                                                src.sendFailure(Component.translatable("game.cobblemongamble.arena.too_big",
                                                        e.volume, ArenaStructure.MAX_VOLUME));
                                                return 0;
                                            } catch (Exception e) {
                                                src.sendFailure(Component.literal(String.valueOf(e.getMessage())));
                                                return 0;
                                            }
                                        }))))
                        // /gamble arena build : recolle l'arène en 0,0 et y téléporte l'exécutant (pour vérifier)
                        .then(Commands.literal("build").executes(ctx -> {
                            CommandSourceStack src = ctx.getSource();
                            if (!ArenaStructure.prepare(src.getServer())) {
                                src.sendFailure(Component.translatable("game.cobblemongamble.arena.no_structure",
                                        ArenaStructure.file().toAbsolutePath().normalize() + " / "
                                                + ArenaStructure.worldFile(src.getServer()).toAbsolutePath().normalize()));
                                return 0;
                            }
                            ServerPlayer p = src.getPlayer();
                            if (p != null) {
                                var spawn = ArenaStructure.preparedSpawn();
                                p.teleportTo(ArenaStructure.preparedLevel(), spawn.x, spawn.y, spawn.z, p.getYRot(), p.getXRot());
                            }
                            ArenaStructure.reset();
                            src.sendSuccess(() -> Component.translatable("game.cobblemongamble.arena.built"), true);
                            return 1;
                        })))
                .then(Commands.literal("value")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ItemStack held = p.getMainHandItem();
                            ctx.getSource().sendSuccess(() -> held.isEmpty()
                                    ? Component.translatable("cmd.cobblemongamble.value.empty")
                                    : Component.translatable("cmd.cobblemongamble.value.item", held.getHoverName(),
                                    held.getCount(), format(ItemValues.stackValue(held)),
                                    ItemValues.isBlacklisted(held) ? Component.translatable("cmd.cobblemongamble.value.blacklisted") : Component.empty()), false);
                            return 1;
                        })
                        .then(Commands.argument("slot", IntegerArgumentType.integer(1, 6)).executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            Pokemon pk = PokemonBets.partyPokemon(p, IntegerArgumentType.getInteger(ctx, "slot") - 1);
                            if (pk == null) {
                                ctx.getSource().sendFailure(Component.translatable("duel.cobblemongamble.no_pokemon",
                                        IntegerArgumentType.getInteger(ctx, "slot")));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.translatable("cmd.cobblemongamble.value.pokemon",
                                    PokemonBets.label(pk.getSpecies(), pk.getShiny()), format(PokemonValues.value(pk)),
                                    format(PokemonValues.rarity(pk.getSpecies())), PokemonValues.bst(pk.getSpecies()),
                                    PokemonValues.ivTotal(pk)), false);
                            return 1;
                        })))
                // /gamble twist <nom> : déclenche un bonus/malus sur soi (pour tester ou pour la vidéo)
                .then(Commands.literal("twist")
                        .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    for (Twists.Kind k : Twists.Kind.values()) b.suggest(k.key());
                                    return b.buildFuture();
                                })
                                .executes(ctx -> {
                                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
                                    for (Twists.Kind k : Twists.Kind.values()) {
                                        if (k.key().equals(n)) {
                                            Twists.trigger(ctx.getSource().getPlayerOrException(), k);
                                            return 1;
                                        }
                                    }
                                    ctx.getSource().sendFailure(Component.literal(n));
                                    return 0;
                                })))
                // /gamble event <nom> : lance un événement de partie
                .then(Commands.literal("event")
                        .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    for (Twists.Event e : Twists.Event.values()) b.suggest(e.key());
                                    return b.buildFuture();
                                })
                                .executes(ctx -> {
                                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
                                    for (Twists.Event e : Twists.Event.values()) {
                                        if (e.key().equals(n)) {
                                            Twists.startEvent(ctx.getSource().getServer(), e);
                                            return 1;
                                        }
                                    }
                                    ctx.getSource().sendFailure(Component.literal(n));
                                    return 0;
                                })))
                // /gamble debug pantheon : montre l'écran de fin avec soi comme champion
                .then(Commands.literal("debug").then(Commands.literal("pantheon").executes(ctx -> {
                    Show.hall(ctx.getSource().getServer(), ctx.getSource().getPlayerOrException());
                    return 1;
                })))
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
                            String.format(java.util.Locale.ROOT, "%.0f %.0f %.0f", c.arenaX, c.arenaY, c.arenaZ)), true);
                    return 1;
                })));
    }
}
