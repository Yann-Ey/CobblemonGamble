package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.game.GameStats;
import io.github.yanney.cobblemongamble.config.GambleConfig;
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
        final double ratio;
        int ticksLeft;

        Spin(UUID player, boolean win, Target target, Pokemon betPokemon, double ratio, int ticksLeft) {
            this.player = player;
            this.win = win;
            this.target = target;
            this.betPokemon = betPokemon;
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

    public static double chance(double betValue, double targetValue) {
        GambleConfig cfg = GambleConfig.get();
        if (targetValue <= 0) return cfg.maxChance;
        double c = cfg.houseEdge * HappyHour.boost() * betValue / targetValue;
        return Math.max(cfg.minChance, Math.min(cfg.maxChance, c));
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
            case QuoteRequestPayload.TARGET_MYSTERY -> value > 0
                    ? Target.mystery(value * Mth.clamp(req.count(), 2, 10)) : null;
            default -> null;
        };

        boolean valid = value > 0 && target != null && target.value() > 0;
        double chance = valid ? chance(value, target.value()) : 0;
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
        SPINS.put(player.getUUID(), new Spin(player.getUUID(), win, target, betPokemon, ratio, ticks));
        Component betName = betPokemon != null ? PokemonBets.icon(betPokemon, null).getHoverName() : offer.bet().getHoverName();
        GameStats.record(player, win, chance, betName, offer.betValue(), target.display().getHoverName(), target.value());
        ServerPlayNetworking.send(player, new SpinResultPayload(win, roll, (float) chance, ticks, target.display()));
    }

    public static void tick(MinecraftServer server) {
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

    /** Arrêt du serveur pendant une animation : on règle tous les tirages pour ne rien perdre. */
    public static void settleAll(MinecraftServer server) {
        List<Spin> pending = new ArrayList<>(SPINS.values());
        SPINS.clear();
        OFFERS.clear();
        for (Spin s : pending) {
            ServerPlayer player = server.getPlayerList().getPlayer(s.player);
            if (player != null) finish(player, s, true);
        }
    }

    /** Le joueur ferme la roue avant la fin de l'animation : on règle tout de suite. */
    public static void onMenuClosed(ServerPlayer player) {
        OFFERS.remove(player.getUUID());
        Spin s = SPINS.remove(player.getUUID());
        if (s != null) finish(player, s, true);
    }

    private static void finish(ServerPlayer player, Spin s, boolean closing) {
        ServerLevel level = player.serverLevel();
        if (!s.win) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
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
                if (RANDOM.nextInt(20) == 0) wonPokemon.setShiny(true); // petite surprise
                wonName = PokemonBets.icon(wonPokemon, null).getHoverName();
            }
        } else if (t.mutation() != 0 && s.betPokemon != null) {
            PokemonBets.applyMutation(s.betPokemon, t.mutation());
            wonPokemon = s.betPokemon;
        } else if (t.species() != null) {
            wonPokemon = PokemonBets.create(t.species());
        }
        int wonSlot = -1;
        boolean inBetSlot = false;
        if (wonPokemon != null) {
            PokemonBets.give(player, wonPokemon);
            wonSlot = PokemonBets.slotOf(player, wonPokemon);
        } else if (!t.isMystery()) {
            ItemStack reward = t.item().copy();
            if (!closing && player.containerMenu instanceof GambleMenu menu && menu.getBet().isEmpty()) {
                menu.setBet(reward);
                inBetSlot = true;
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

    public static void launchFireworks(ServerLevel level, ServerPlayer player, int count) {
        int[] palette = {0xFFD700, 0xFF3B3B, 0x3BC8FF, 0x7CFF4A, 0xFF7CF2};
        for (int i = 0; i < count; i++) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            int c1 = palette[RANDOM.nextInt(palette.length)];
            int c2 = palette[RANDOM.nextInt(palette.length)];
            FireworkExplosion explosion = new FireworkExplosion(
                    i == 0 ? FireworkExplosion.Shape.LARGE_BALL : FireworkExplosion.Shape.STAR,
                    IntList.of(c1, c2), IntList.of(0xFFFFFF), true, true);
            rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(explosion)));
            double dx = (RANDOM.nextDouble() - 0.5) * 3;
            double dz = (RANDOM.nextDouble() - 0.5) * 3;
            level.addFreshEntity(new FireworkRocketEntity(level, player.getX() + dx, player.getY() + 1, player.getZ() + dz, rocket));
        }
    }
}
