package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.game.GameStats;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.GlobalEvents;
import io.github.yanney.cobblemongamble.game.HappyHour;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import io.github.yanney.cobblemongamble.network.QuotePayload;
import io.github.yanney.cobblemongamble.network.QuoteRequestPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import net.minecraft.ChatFormatting;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import it.unimi.dsi.fastutil.ints.IntList;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Toute la logique côté serveur : chance d'une cible choisie, tirage, remise du gain.
 * Le joueur choisit lui-même sa cible (objet, Pokémon, mutation ou œuf mystère) ;
 * le tirage n'a lieu que sur le serveur, le client ne fait qu'animer le résultat.
 */
public final class SpinManager {
    /** Une cible : un objet, une espèce de Pokémon, une mutation du Pokémon misé ou l'œuf mystère. */
    private record Target(ItemStack display, double value, ItemStack item, Species species, int mutation) {
        static final int MYSTERY = -1;

        static Target item(ItemStack stack) {
            return new Target(stack, ItemValues.stackValue(stack), stack, null, 0);
        }

        static Target pokemon(Species species) {
            return new Target(Catalog.icon(species), PokemonValues.speciesValue(species), ItemStack.EMPTY, species, 0);
        }

        /** Œuf mystère : un Pokémon au hasard, tiré seulement en cas de victoire. */
        static Target mystery(double value) {
            ItemStack egg = new ItemStack(Items.SNIFFER_EGG);
            egg.set(DataComponents.CUSTOM_NAME, Component.translatable("fun.cobblemongamble.mystery_egg")
                    .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.LIGHT_PURPLE)));
            return new Target(egg, value, ItemStack.EMPTY, null, MYSTERY);
        }

        boolean isMystery() {
            return mutation == MYSTERY;
        }
    }

    private record Offer(int seq, int source, ItemStack bet, UUID pokemonId, int partySlot, double betValue,
                         Target target, double chance) {}

    private static final class Spin {
        final UUID player;
        final boolean win;
        final Target target;
        final Pokemon betPokemon;
        final ItemStack betStack;
        final double ratio;
        final Twist twist;
        int ticksLeft;

        Spin(UUID player, boolean win, Target target, Pokemon betPokemon, ItemStack betStack, double ratio, Twist twist,
             int ticksLeft) {
            this.player = player;
            this.win = win;
            this.target = target;
            this.betPokemon = betPokemon;
            this.betStack = betStack;
            this.ratio = ratio;
            this.twist = twist;
            this.ticksLeft = ticksLeft;
        }
    }

    /** Main chaude (+) ou Malédiction (−) d'un joueur, jusqu'au tick serveur {@code until}. */
    private record Luck(double delta, long until) {}

    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    private static final Map<UUID, Spin> SPINS = new HashMap<>();
    private static final Map<UUID, Luck> LUCK = new HashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private SpinManager() {}

    public static boolean isSpinning(Player player) {
        return SPINS.containsKey(player.getUUID());
    }

    public static void clear() {
        OFFERS.clear();
        SPINS.clear();
        LUCK.clear();
    }

    /** Avantage maison effectif : jamais au-dessus de 0,98, même en happy hour (sinon le joueur gagne en moyenne). */
    public static double edge() {
        return Math.min(0.98, GambleConfig.get().houseEdge * HappyHour.boost() * GlobalEvents.edgeBoost());
    }

    /** Avantage maison pour ce joueur : Main chaude et Malédiction en plus. */
    public static double edge(ServerPlayer player) {
        return Math.min(0.98, edge() * (1 + luck(player)));
    }

    /** Bonus (ou malus, négatif) de chance en cours pour ce joueur. */
    public static double luck(ServerPlayer player) {
        Luck l = LUCK.get(player.getUUID());
        if (l == null) return 0;
        if (player.getServer().getTickCount() >= l.until()) {
            LUCK.remove(player.getUUID());
            return 0;
        }
        return l.delta();
    }

    /** Secondes restantes de l'effet de chance du joueur (0 si aucun). */
    public static long luckSecondsLeft(ServerPlayer player) {
        Luck l = LUCK.get(player.getUUID());
        return l == null ? 0 : Math.max(0, (l.until() - player.getServer().getTickCount()) / 20);
    }

    /**
     * Chance brute, plafonnée à maxChance. Pas de plancher : une cible trop chère est refusée (voir quote),
     * sinon 1 cobblestone contre une fortune serait rentable à force de relancer.
     */
    public static double chance(ServerPlayer player, double betValue, double targetValue) {
        GambleConfig cfg = GambleConfig.get();
        if (targetValue <= 0) return cfg.maxChance;
        return Math.min(cfg.maxChance, edge(player) * betValue / targetValue);
    }

    /** Calcule la chance de la cible choisie et la garde en mémoire jusqu'au lancer. */
    public static void quote(ServerPlayer player, QuoteRequestPayload req) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        OFFERS.remove(player.getUUID());

        ItemStack bet = ItemStack.EMPTY;
        Pokemon betPokemon = null;
        double value = 0;
        if (req.source() == QuoteRequestPayload.SOURCE_ITEM) {
            bet = menu.getBet();
            if (!bet.isEmpty()) {
                if (ItemValues.isBlacklisted(bet)) {
                    player.displayClientMessage(Component.translatable("msg.cobblemongamble.blacklisted"), true);
                } else {
                    value = ItemValues.stackValue(bet);
                    if (value <= 0) player.displayClientMessage(Component.translatable("msg.cobblemongamble.no_value"), true);
                }
            }
        } else {
            betPokemon = PokemonBets.partyPokemon(player, req.partySlot());
            if (betPokemon != null && !PokemonBets.available(player, betPokemon)) {
                player.displayClientMessage(Component.translatable("msg.cobblemongamble.pokemon_busy"), true);
                betPokemon = null;
            }
            if (betPokemon != null) value = PokemonValues.value(betPokemon);
        }

        Target target = switch (req.targetType()) {
            case QuoteRequestPayload.TARGET_ITEM -> {
                ResourceLocation id = ResourceLocation.tryParse(req.id());
                Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                if (item == null || !ItemValues.isTarget(item)) yield null;
                int count = Mth.clamp(req.count(), 1, item.getDefaultMaxStackSize());
                yield Target.item(new ItemStack(item, count));
            }
            case QuoteRequestPayload.TARGET_POKEMON -> {
                ResourceLocation id = ResourceLocation.tryParse(req.id());
                Species species = id == null ? null : PokemonSpecies.INSTANCE.getByIdentifier(id);
                yield PokemonValues.isTarget(species) ? Target.pokemon(species) : null;
            }
            case QuoteRequestPayload.TARGET_MUTATION -> {
                int m;
                try {
                    m = Integer.parseInt(req.id());
                } catch (NumberFormatException e) {
                    yield null;
                }
                if (betPokemon == null || !PokemonBets.canMutate(betPokemon, m)) yield null;
                yield new Target(PokemonBets.icon(betPokemon, PokemonBets.mutationName(m)),
                        PokemonBets.mutatedValue(betPokemon, m), ItemStack.EMPTY, null, m);
            }
            // L'œuf vaut au moins le Pokémon le moins cher : miser un bâton ne donne pas un Pokémon à coup de chance.
            case QuoteRequestPayload.TARGET_MYSTERY -> value > 0
                    ? Target.mystery(Math.max(value * Mth.clamp(req.count(), 2, 10), PokemonValues.cheapestSpeciesValue())) : null;
            default -> null;
        };

        boolean valid = value > 0 && target != null && target.value() > 0;
        double chance = valid ? chance(player, value, target.value()) : 0;
        if (valid && chance < GambleConfig.get().minChance) {
            // Cible hors de portée : on refuse au lieu de remonter la chance au plancher.
            player.displayClientMessage(Component.translatable("msg.cobblemongamble.too_expensive"), true);
            valid = false;
            chance = 0;
        }
        if (valid) {
            OFFERS.put(player.getUUID(), new Offer(req.seq(), req.source(), bet.copy(),
                    betPokemon == null ? null : betPokemon.getUuid(), req.partySlot(), value, target, chance));
        }
        ServerPlayNetworking.send(player, new QuotePayload(req.seq(), valid, value,
                target == null ? 0 : target.value(), (float) chance, target == null ? ItemStack.EMPTY : target.display()));
    }

    /** Espèce dont la valeur est proche de goal (au hasard parmi les plus proches). */
    private static Species pickSpecies(double goal) {
        List<Species> species = new ArrayList<>(PokemonValues.targetSpecies());
        Collections.shuffle(species, new java.util.Random(RANDOM.nextLong()));
        Species best = null;
        double bestGap = Double.MAX_VALUE;
        double tol = GambleConfig.get().targetTolerance;
        for (Species s : species) {
            double v = PokemonValues.speciesValue(s);
            if (v <= 0) continue;
            double gap = Math.abs(v - goal) / goal;
            if (gap <= tol) return s;
            if (gap < bestGap) {
                bestGap = gap;
                best = s;
            }
        }
        return best;
    }

    public static void spin(ServerPlayer player, int seq) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        Offer offer = OFFERS.remove(player.getUUID());
        if (offer == null || offer.seq() != seq) return;

        Pokemon betPokemon = null;
        if (offer.source() == QuoteRequestPayload.SOURCE_ITEM) {
            // La mise a changé depuis la proposition : on refuse.
            if (!ItemStack.matches(menu.getBet(), offer.bet())) return;
        } else {
            betPokemon = PokemonBets.partyPokemon(player, offer.partySlot());
            if (betPokemon == null || !betPokemon.getUuid().equals(offer.pokemonId())) return;
            if (!PokemonBets.available(player, betPokemon)) {
                player.displayClientMessage(Component.translatable("msg.cobblemongamble.pokemon_busy"), true);
                return;
            }
        }

        double chance = offer.chance();
        float roll = RANDOM.nextFloat();
        boolean win = roll < chance;
        Target target = offer.target();

        // La mise est consommée, gagné ou perdu.
        if (betPokemon != null) {
            PokemonBets.party(player).remove(betPokemon);
            PokemonBets.sendParty(player);
        } else {
            menu.setBet(ItemStack.EMPTY);
        }
        int ticks = Math.max(20, GambleConfig.get().spinTicks);
        double ratio = target.value() / Math.max(1e-9, offer.betValue());
        Twist twist = rollTwist(player, win, target);
        SPINS.put(player.getUUID(), new Spin(player.getUUID(), win, target, betPokemon,
                betPokemon == null ? offer.bet().copy() : ItemStack.EMPTY, ratio, twist, ticks));
        Component betName = betPokemon != null ? PokemonBets.icon(betPokemon, null).getHoverName() : offer.bet().getHoverName();
        GameStats.record(player, win, chance, betName, offer.betValue(), target.display().getHoverName(), target.value());
        ServerPlayNetworking.send(player, new SpinResultPayload(win, roll, (float) chance, ticks, target.display(),
                twist == null ? -1 : twist.ordinal()));
    }

    private static int refreshTicks;

    public static void tick(MinecraftServer server) {
        // Toutes les 2 s, l'équipe affichée dans les Gamble Dex ouverts est remise à jour
        // (duel, évolution, capture… pendant que l'écran est ouvert).
        if (++refreshTicks >= 40) {
            refreshTicks = 0;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.containerMenu instanceof GambleMenu && !isSpinning(p)) PokemonBets.sendParty(p);
            }
        }
        if (SPINS.isEmpty()) return;
        Iterator<Spin> it = SPINS.values().iterator();
        List<Spin> done = new ArrayList<>();
        while (it.hasNext()) {
            Spin s = it.next();
            if (--s.ticksLeft <= 0) {
                it.remove();
                done.add(s);
            }
        }
        for (Spin s : done) {
            ServerPlayer player = server.getPlayerList().getPlayer(s.player);
            if (player != null) finish(player, s, false);
        }
    }

    /**
     * Arrêt du serveur : on règle tout de suite les tirages en cours, sinon la mise (déjà retirée)
     * et le gain seraient perdus.
     */
    public static void settleAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) onMenuClosed(player);
        SPINS.clear();
        OFFERS.clear();
    }

    /** Le joueur ferme la roue avant la fin de l'animation (ou se déconnecte) : on règle tout de suite. */
    public static void onMenuClosed(ServerPlayer player) {
        OFFERS.remove(player.getUUID());
        Spin s = SPINS.remove(player.getUUID());
        if (s != null) finish(player, s, true);
    }

    private static void finish(ServerPlayer player, Spin s, boolean closing) {
        ServerLevel level = player.serverLevel();
        if (s.twist != null) announceTwist(player, s.twist);
        applyLuckTwist(player, s.twist);
        if (!s.win) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
            if (s.twist == Twist.FREE_SPIN) refundBet(player, s, closing);
            return;
        }
        ServerPlayer receiver = player;
        if (s.twist == Twist.TEAM_ROCKET) {
            ServerPlayer other = randomOtherPlayer(player);
            if (other != null) {
                receiver = other;
                player.getServer().getPlayerList().broadcastSystemMessage(Component.translatable(
                        "twist.cobblemongamble.team_rocket.broadcast", player.getDisplayName(), other.getDisplayName(),
                        s.target.display().getHoverName()).withStyle(ChatFormatting.DARK_PURPLE), false);
            }
        }
        if (receiver != player) {
            giveReward(receiver, s);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WITCH_CELEBRATE, SoundSource.PLAYERS, 1.0f, 1.0f);
            return;
        }
        Target t = s.target;
        Component wonName = t.display().getHoverName();
        Pokemon wonPokemon = null;
        if (t.isMystery()) {
            GambleConfig.FunSettings fun = GambleConfig.get().fun;
            double lo = Math.log(fun.mysteryEggMin), hi = Math.log(fun.mysteryEggMax);
            double goal = t.value() * Math.exp(lo + RANDOM.nextDouble() * (hi - lo));
            Species got = pickSpecies(goal);
            if (got != null) {
                wonPokemon = PokemonBets.create(got);
                wonName = PokemonBets.icon(wonPokemon, null).getHoverName();
            }
        } else if (t.mutation() != 0 && s.betPokemon != null) {
            PokemonBets.applyMutation(s.betPokemon, t.mutation());
            wonPokemon = s.betPokemon;
        } else if (t.species() != null) {
            wonPokemon = PokemonBets.create(t.species());
        }
        if (wonPokemon != null && s.twist == Twist.SHINY) wonPokemon.setShiny(true);
        if (wonPokemon != null && s.twist == Twist.JACKPOT && t.mutation() == 0) {
            Pokemon second = t.species() != null ? PokemonBets.create(t.species())
                    : PokemonBets.create(wonPokemon.getSpecies());
            if (!PokemonBets.give(player, second)) {
                player.sendSystemMessage(Component.translatable("msg.cobblemongamble.storage_full",
                        PokemonBets.icon(second, null).getHoverName()).withStyle(ChatFormatting.RED));
            }
        }
        int wonSlot = -1;
        boolean inBetSlot = false;
        if (wonPokemon != null) {
            if (!PokemonBets.give(player, wonPokemon)) {
                player.sendSystemMessage(Component.translatable("msg.cobblemongamble.storage_full", wonName)
                        .withStyle(ChatFormatting.RED));
                CobblemonGamble.LOGGER.warn("Équipe et PC pleins : {} n'a pas pu recevoir {}", player.getName().getString(),
                        wonName.getString());
            }
            wonSlot = PokemonBets.slotOf(player, wonPokemon);
        } else if (!t.isMystery()) {
            ItemStack reward = t.item().copy();
            if (s.twist == Twist.TAX) reward.setCount(Math.max(1, reward.getCount() - Math.max(1, reward.getCount() / 4)));
            if (s.twist == Twist.JACKPOT) {
                ItemStack extra = reward.copy();
                if (!player.isAlive() || player.hasDisconnected()) {
                    level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), extra));
                } else {
                    player.getInventory().placeItemBackInInventory(extra);
                }
            }
            if (!closing && player.containerMenu instanceof GambleMenu menu && menu.getBet().isEmpty()) {
                menu.setBet(reward);
                inBetSlot = true;
            } else if (!player.isAlive() || player.hasDisconnected()) {
                // Mort ou déconnecté pendant la roue : l'inventaire n'est plus sûr, on pose le gain au sol.
                level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), reward));
            } else {
                player.getInventory().placeItemBackInInventory(reward);
            }
        }
        if (!closing) {
            PokemonBets.sendParty(player);
            // Permet le « quitte ou double » côté client.
            double wonValue = wonPokemon != null ? PokemonValues.value(wonPokemon) : t.value();
            ServerPlayNetworking.send(player, new WinPayload(inBetSlot, wonSlot, wonValue, wonName));
        }

        boolean big = s.ratio >= GambleConfig.get().broadcastFromMultiplier || t.mutation() == PokemonBets.MUTATION_SHINY;
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                big ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        launchFireworks(level, player, big ? 3 : 1);
        if (big) {
            player.getServer().getPlayerList().broadcastSystemMessage(Component.translatable(
                    "msg.cobblemongamble.broadcast", player.getDisplayName(), wonName,
                    (int) Math.round(s.ratio)), false);
        }
    }

    /** Tire un bonus ou un malus pour ce tirage (ou rien). */
    private static Twist rollTwist(ServerPlayer player, boolean win, Target t) {
        if (!GlobalEvents.twistsOn()) return null;
        if (RANDOM.nextInt(Math.max(1, GlobalEvents.twistOneIn())) != 0) return null;
        boolean bonus = RANDOM.nextDouble() < GlobalEvents.bonusShare();
        List<Twist> pool = new ArrayList<>();
        for (Twist tw : Twist.values()) {
            if (tw.bonus == bonus && !GambleConfig.get().fun.disabledTwists.contains(tw.id) && applicable(tw, player, win, t)) {
                pool.add(tw);
            }
        }
        return pool.isEmpty() ? null : pool.get(RANDOM.nextInt(pool.size()));
    }

    private static boolean applicable(Twist tw, ServerPlayer player, boolean win, Target t) {
        return switch (tw) {
            case JACKPOT -> win && t.mutation() == 0 && (!t.item().isEmpty() || t.species() != null || t.isMystery());
            case FREE_SPIN -> !win;
            case SHINY -> win && (t.species() != null || t.isMystery());
            case TAX -> win && !t.item().isEmpty() && t.item().getCount() >= 2;
            case TEAM_ROCKET -> win && t.mutation() == 0 && player.getServer().getPlayerList().getPlayerCount() >= 2;
            case HOT_STREAK, CURSE, DIZZY -> true;
        };
    }

    private static void announceTwist(ServerPlayer player, Twist tw) {
        GambleConfig.FunSettings fun = GambleConfig.get().fun;
        Component name = Component.translatable("twist.cobblemongamble." + tw.id);
        Component desc = Component.translatable("twist.cobblemongamble." + tw.id + ".desc",
                Math.round(fun.twistLuck * 100), fun.twistEffectSeconds);
        player.sendSystemMessage(Component.literal(tw.bonus ? "★ " : "☠ ")
                .append(Component.translatable(tw.bonus ? "twist.cobblemongamble.bonus" : "twist.cobblemongamble.malus"))
                .append(" : ").append(name).withStyle(tw.bonus ? ChatFormatting.GOLD : ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD)
                .append(Component.literal(" — ").withStyle(ChatFormatting.GRAY))
                .append(desc.copy().withStyle(ChatFormatting.GRAY)));
        player.playNotifySound(tw.bonus ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS,
                tw.bonus ? 1.0f : 0.5f, tw.bonus ? 1.2f : 1.4f);
    }

    private static void applyLuckTwist(ServerPlayer player, Twist tw) {
        if (tw == null) return;
        GambleConfig.FunSettings fun = GambleConfig.get().fun;
        long until = player.getServer().getTickCount() + fun.twistEffectSeconds * 20L;
        switch (tw) {
            case HOT_STREAK -> LUCK.put(player.getUUID(), new Luck(fun.twistLuck, until));
            case CURSE -> LUCK.put(player.getUUID(), new Luck(-fun.twistLuck, until));
            case DIZZY -> {
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 20, 0));
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 20, 1));
            }
            default -> {}
        }
        // La chance estimée dans le Dex ouvert suit le nouvel effet.
        if ((tw == Twist.HOT_STREAK || tw == Twist.CURSE) && player.containerMenu instanceof GambleMenu) Catalog.send(player);
    }

    /** Tirage gratuit : la mise perdue est rendue. */
    private static void refundBet(ServerPlayer player, Spin s, boolean closing) {
        if (s.betPokemon != null) {
            PokemonBets.give(player, s.betPokemon);
            if (!closing) PokemonBets.sendParty(player);
            return;
        }
        if (s.betStack.isEmpty()) return;
        ItemStack back = s.betStack.copy();
        if (!closing && player.containerMenu instanceof GambleMenu menu && menu.getBet().isEmpty()) {
            menu.setBet(back);
        } else if (!player.isAlive() || player.hasDisconnected()) {
            ServerLevel level = player.serverLevel();
            level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), back));
        } else {
            player.getInventory().placeItemBackInInventory(back);
        }
    }

    private static ServerPlayer randomOtherPlayer(ServerPlayer player) {
        List<ServerPlayer> others = new ArrayList<>(player.getServer().getPlayerList().getPlayers());
        others.remove(player);
        return others.isEmpty() ? null : others.get(RANDOM.nextInt(others.size()));
    }

    /** Team Rocket : le gain part chez un autre joueur (objet dans son inventaire, Pokémon dans son équipe ou son PC). */
    private static void giveReward(ServerPlayer receiver, Spin s) {
        Target t = s.target;
        Pokemon p = null;
        if (t.isMystery()) {
            Species got = pickSpecies(t.value());
            if (got != null) p = PokemonBets.create(got);
        } else if (t.species() != null) {
            p = PokemonBets.create(t.species());
        }
        if (p != null) {
            PokemonBets.give(receiver, p);
            return;
        }
        if (!t.item().isEmpty()) receiver.getInventory().placeItemBackInInventory(t.item().copy());
    }

    /**
     * Gerbe de feux d'artifice en particules : même effet visuel que des fusées, mais sans explosion
     * (les vraies fusées à étoiles blessent les joueurs autour, surtout en intérieur).
     */
    public static void launchFireworks(ServerLevel level, ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            double dx = (RANDOM.nextDouble() - 0.5) * 3;
            double dz = (RANDOM.nextDouble() - 0.5) * 3;
            double x = player.getX() + dx, y = player.getY() + 2.5 + i * 0.7, z = player.getZ() + dz;
            level.sendParticles(ParticleTypes.FIREWORK, x, y, z, 40, 0.15, 0.15, 0.15, 0.18);
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, 25, 0.3, 0.3, 0.3, 0.35);
            level.playSound(null, x, y, z, i == 0 ? SoundEvents.FIREWORK_ROCKET_LARGE_BLAST : SoundEvents.FIREWORK_ROCKET_TWINKLE,
                    SoundSource.PLAYERS, 1.5f, 1.0f);
        }
    }
}
