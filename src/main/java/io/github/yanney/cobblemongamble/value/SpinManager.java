package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.game.GameStats;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.HappyHour;
import io.github.yanney.cobblemongamble.game.Show;
import io.github.yanney.cobblemongamble.game.Twists;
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
            // Marché noir : les Pokémon coûtent moitié moins cher.
            return new Target(Catalog.icon(species), PokemonValues.speciesValue(species) * Twists.pokemonTargetFactor(),
                    ItemStack.EMPTY, species, 0);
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
        final ItemStack bet;
        final double ratio;
        int ticksLeft;

        Spin(UUID player, boolean win, Target target, Pokemon betPokemon, ItemStack bet, double ratio, int ticksLeft) {
            this.player = player;
            this.win = win;
            this.target = target;
            this.betPokemon = betPokemon;
            this.bet = bet;
            this.ratio = ratio;
            this.ticksLeft = ticksLeft;
        }
    }

    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    private static final Map<UUID, Spin> SPINS = new HashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private SpinManager() {}

    public static boolean isSpinning(Player player) {
        return SPINS.containsKey(player.getUUID());
    }

    public static void clear() {
        OFFERS.clear();
        SPINS.clear();
    }

    /** Avantage maison effectif : jamais au-dessus de 0,98, même en happy hour (sinon le joueur gagne en moyenne). */
    public static double edge() {
        return Math.min(0.98, GambleConfig.get().houseEdge * HappyHour.boost());
    }

    /**
     * Chance brute, plafonnée à maxChance. Pas de plancher : une cible trop chère est refusée (voir quote),
     * sinon 1 cobblestone contre une fortune serait rentable à force de relancer.
     */
    public static double chance(double betValue, double targetValue) {
        GambleConfig cfg = GambleConfig.get();
        if (targetValue <= 0) return cfg.maxChance;
        return Math.min(cfg.maxChance, edge() * betValue / targetValue);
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
                    value = ItemValues.stackValue(bet) * Twists.itemBetFactor(); // krach : -20 %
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
        double chance = valid ? chance(value, target.value()) : 0;
        // Main chaude / poisse : quelques points de chance en plus ou en moins.
        if (valid) chance = Mth.clamp(chance + Twists.chanceDelta(player), 0, GambleConfig.get().maxChance);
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
        SPINS.put(player.getUUID(), new Spin(player.getUUID(), win, target, betPokemon,
                betPokemon == null ? offer.bet().copy() : ItemStack.EMPTY, ratio, ticks));
        Twists.onSpin(player);
        Component betName = betPokemon != null ? PokemonBets.icon(betPokemon, null).getHoverName() : offer.bet().getHoverName();
        GameStats.record(player, win, chance, betName, offer.betValue(), target.display().getHoverName(), target.value());
        ServerPlayNetworking.send(player, new SpinResultPayload(win, roll, (float) chance, ticks, target.display()));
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

    /** Seconde chance : la mise perdue est rendue. */
    private static void refund(ServerPlayer player, Spin s, boolean closing) {
        if (s.betPokemon != null) {
            PokemonBets.give(player, s.betPokemon);
            if (!closing) PokemonBets.sendParty(player);
        } else if (!s.bet.isEmpty()) {
            ItemStack back = s.bet.copy();
            if (!closing && player.containerMenu instanceof GambleMenu menu && menu.getBet().isEmpty()) menu.setBet(back);
            else player.getInventory().placeItemBackInInventory(back);
        }
        player.sendSystemMessage(Component.translatable("twist.cobblemongamble.second_chance.used").withStyle(ChatFormatting.GOLD));
    }

    private static void finish(ServerPlayer player, Spin s, boolean closing) {
        ServerLevel level = player.serverLevel();
        if (!s.win) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
            if (Twists.consumeSecondChance(player)) refund(player, s, closing);
            if (!closing) Twists.maybeTrigger(player);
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
        // Charme chroma : le prochain Pokémon gagné (espèce ou œuf) est shiny.
        if (wonPokemon != null && (t.mutation() == 0 || t.isMystery())) {
            if (!wonPokemon.getShiny() && Twists.consumeShinyCharm(player)) {
                PokemonBets.applyMutation(wonPokemon, PokemonBets.MUTATION_SHINY);
                wonName = PokemonBets.icon(wonPokemon, null).getHoverName();
            }
        }
        // Jackpot : le gain est doublé (un deuxième exemplaire).
        boolean jackpot = (t.mutation() == 0 || t.isMystery()) && Twists.consumeJackpot(player);
        if (jackpot) {
            if (t.species() != null) PokemonBets.give(player, PokemonBets.create(t.species()));
            else if (!t.isMystery()) player.getInventory().placeItemBackInInventory(t.item().copy());
            else if (wonPokemon != null) PokemonBets.give(player, PokemonBets.create(wonPokemon.getSpecies()));
            player.sendSystemMessage(Component.translatable("twist.cobblemongamble.jackpot.paid").withStyle(ChatFormatting.GOLD));
        }
        // Ruée : un objet bonus en plus de chaque gain.
        if (Twists.rush()) {
            Item bonus = ItemValues.randomNear(t.value(), RANDOM);
            if (bonus != null) {
                player.getInventory().placeItemBackInInventory(new ItemStack(bonus));
                player.sendSystemMessage(Component.translatable("event.cobblemongamble.rush.bonus",
                        new ItemStack(bonus).getHoverName()).withStyle(ChatFormatting.AQUA));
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
        if (!closing) Twists.maybeTrigger(player);
        if (big) {
            Show.noticeOthers(player, Component.translatable("notice.cobblemongamble.wins", wonName).withStyle(ChatFormatting.GOLD),
                    Component.translatable("msg.cobblemongamble.broadcast", player.getDisplayName(), wonName,
                            (int) Math.round(s.ratio)));
        }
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
