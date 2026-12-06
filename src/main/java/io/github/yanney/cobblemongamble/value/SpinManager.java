package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.HappyHour;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.cobblemongamble.network.RequestTargetsPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import net.minecraft.ChatFormatting;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.pokemon.PokemonValues;
import io.github.yanney.cobblemongamble.network.TargetsPayload;
import it.unimi.dsi.fastutil.ints.IntList;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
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
 * Toute la logique côté serveur : propositions de cibles, tirage, remise du gain.
 * Le tirage n'a lieu que sur le serveur, le client ne fait qu'animer le résultat.
 */
public final class SpinManager {
    /** Une cible : un objet, un Pokémon (espèce + niveau) ou une mutation du Pokémon misé. */
    private record Target(ItemStack display, double value, ItemStack item, Species species, int level, int mutation) {
        static final int MYSTERY = -1;

        static Target item(ItemStack stack) {
            return new Target(stack, ItemValues.stackValue(stack), stack, null, 0, 0);
        }

        /** Œuf mystère : un Pokémon au hasard, tiré seulement en cas de victoire. */
        static Target mystery(double value) {
            ItemStack egg = new ItemStack(Items.SNIFFER_EGG);
            egg.set(DataComponents.CUSTOM_NAME, Component.translatable("fun.cobblemongamble.mystery_egg")
                    .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.LIGHT_PURPLE)));
            return new Target(egg, value, ItemStack.EMPTY, null, 0, MYSTERY);
        }

        boolean isMystery() {
            return mutation == MYSTERY;
        }
    }

    private record Offer(int mode, ItemStack bet, UUID pokemonId, int partySlot, double betValue, int multiplier,
                         List<Target> targets, List<Double> chances) {}

    private static final class Spin {
        final UUID player;
        final boolean win;
        final Target target;
        final Pokemon betPokemon;
        final int multiplier;
        int ticksLeft;

        Spin(UUID player, boolean win, Target target, Pokemon betPokemon, int multiplier, int ticksLeft) {
            this.player = player;
            this.win = win;
            this.target = target;
            this.betPokemon = betPokemon;
            this.multiplier = multiplier;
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

    private static void sendEmpty(ServerPlayer player, int mode, int multiplier) {
        ServerPlayNetworking.send(player, new TargetsPayload(mode, 0, multiplier, List.of(), List.of()));
    }

    public static void requestTargets(ServerPlayer player, int mode, int multiplier, int partySlot) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        GambleConfig cfg = GambleConfig.get();
        OFFERS.remove(player.getUUID());
        if (mode != RequestTargetsPayload.MODE_MUTATION && !cfg.multipliers.contains(multiplier)) return;

        ItemStack bet = ItemStack.EMPTY;
        UUID pokemonId = null;
        double value;
        List<Target> picked = new ArrayList<>();

        if (mode == RequestTargetsPayload.MODE_ITEM) {
            bet = menu.getBet();
            if (bet.isEmpty()) {
                sendEmpty(player, mode, multiplier);
                return;
            }
            if (ItemValues.isBlacklisted(bet)) {
                player.displayClientMessage(Component.translatable("msg.cobblemongamble.blacklisted"), true);
                sendEmpty(player, mode, multiplier);
                return;
            }
            value = ItemValues.stackValue(bet);
            if (value <= 0) {
                player.displayClientMessage(Component.translatable("msg.cobblemongamble.no_value"), true);
                sendEmpty(player, mode, multiplier);
                return;
            }
            double goal = value * multiplier;
            List<Target> pokemon = pickPokemon(goal, 1, cfg);
            boolean egg = RANDOM.nextDouble() < cfg.fun.mysteryEggChance;
            picked.addAll(pickItems(goal, cfg.targetCount - pokemon.size() - (egg ? 1 : 0), cfg));
            picked.addAll(pokemon);
            if (egg) picked.add(Target.mystery(goal));
        } else {
            PokemonBets.sendParty(player);
            Pokemon p = PokemonBets.partyPokemon(player, partySlot);
            if (p == null) {
                sendEmpty(player, mode, multiplier);
                return;
            }
            pokemonId = p.getUuid();
            value = PokemonValues.value(p);
            if (mode == RequestTargetsPayload.MODE_POKEMON) {
                double goal = value * multiplier;
                boolean egg = RANDOM.nextDouble() < cfg.fun.mysteryEggChance;
                List<Target> pokemon = pickPokemon(goal, cfg.targetCount - 1 - (egg ? 1 : 0), cfg);
                picked.addAll(pokemon);
                if (egg) picked.add(Target.mystery(goal));
                picked.addAll(pickItems(goal, cfg.targetCount - picked.size(), cfg));
            } else {
                int levelUp = cfg.pokemon.levelUpAmount;
                List<Integer> mutations = new ArrayList<>();
                if (!p.getShiny()) mutations.add(PokemonBets.MUTATION_SHINY);
                if (PokemonValues.ivTotal(p) < 186) mutations.add(PokemonBets.MUTATION_PERFECT_IVS);
                if (p.getLevel() < 100) mutations.add(PokemonBets.MUTATION_LEVEL_UP);
                for (int m : mutations) {
                    double v = PokemonBets.mutatedValue(p, m, levelUp);
                    picked.add(new Target(PokemonBets.icon(p, PokemonBets.mutationName(m, levelUp)), v,
                            ItemStack.EMPTY, null, 0, m));
                }
            }
        }

        List<ItemStack> displays = new ArrayList<>();
        List<Double> chances = new ArrayList<>();
        List<Float> chancesF = new ArrayList<>();
        for (Target t : picked) {
            double c = chance(value, t.value());
            displays.add(t.display());
            chances.add(c);
            chancesF.add((float) c);
        }
        OFFERS.put(player.getUUID(), new Offer(mode, bet.copy(), pokemonId, partySlot, value, multiplier, picked, chances));
        ServerPlayNetworking.send(player, new TargetsPayload(mode, value, multiplier, displays, chancesF));
    }

    private static List<Target> pickItems(double goal, int wanted, GambleConfig cfg) {
        if (wanted <= 0) return List.of();
        List<ItemStack> singles = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        double tol = cfg.targetTolerance;
        for (Item item : ItemValues.targets()) {
            double unit = ItemValues.unitValue(item);
            if (unit <= 0) continue;
            if (unit > goal * (1 + tol)) break; // liste triée par valeur
            int max = item.getDefaultMaxStackSize();
            int count = (int) Math.max(1, Math.min(max, Math.round(goal / unit)));
            double total = unit * count;
            if (Math.abs(total - goal) / goal <= tol) (count == 1 ? singles : stacks).add(new ItemStack(item, count));
        }
        if (singles.isEmpty() && stacks.isEmpty()) {
            for (Item item : ItemValues.targets()) {
                if (ItemValues.unitValue(item) >= goal) {
                    singles.add(new ItemStack(item));
                    break;
                }
            }
        }
        java.util.Random rnd = new java.util.Random(RANDOM.nextLong());
        Collections.shuffle(singles, rnd);
        Collections.shuffle(stacks, rnd);
        List<Target> result = new ArrayList<>();
        // Une cible « en quantité » (ex : 2 diamants) et le reste en objets uniques.
        if (!stacks.isEmpty()) result.add(Target.item(stacks.get(0)));
        for (ItemStack s : singles) {
            if (result.size() >= wanted) break;
            result.add(Target.item(s));
        }
        for (int i = 1; i < stacks.size() && result.size() < wanted; i++) result.add(Target.item(stacks.get(i)));
        return result;
    }

    private static List<Target> pickPokemon(double goal, int wanted, GambleConfig cfg) {
        if (wanted <= 0) return List.of();
        List<Species> species = new ArrayList<>(PokemonValues.targetSpecies());
        Collections.shuffle(species, new java.util.Random(RANDOM.nextLong()));
        List<Target> result = new ArrayList<>();
        double avgIv = PokemonValues.ivFactor(93);
        for (Species s : species) {
            if (result.size() >= wanted) break;
            double base = PokemonValues.baseValue(s) * avgIv;
            if (base <= 0) continue;
            int level = (int) Math.round((goal / base - 1) * 100);
            if (level < cfg.pokemon.minTargetLevel || level > cfg.pokemon.maxTargetLevel) continue;
            double v = PokemonValues.value(s, level, 93, false);
            result.add(new Target(PokemonBets.iconFor(s, level), v, ItemStack.EMPTY, s, level, 0));
        }
        return result;
    }

    public static void spin(ServerPlayer player, int index) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        Offer offer = OFFERS.remove(player.getUUID());
        if (offer == null || index < 0 || index >= offer.targets().size()) return;

        Pokemon betPokemon = null;
        if (offer.mode() == RequestTargetsPayload.MODE_ITEM) {
            // La mise a changé depuis la proposition : on refuse.
            if (!ItemStack.matches(menu.getBet(), offer.bet())) return;
        } else {
            betPokemon = PokemonBets.partyPokemon(player, offer.partySlot());
            if (betPokemon == null || !betPokemon.getUuid().equals(offer.pokemonId())) return;
        }

        double chance = offer.chances().get(index);
        float roll = RANDOM.nextFloat();
        boolean win = roll < chance;
        Target target = offer.targets().get(index);

        // La mise est consommée, gagné ou perdu.
        if (betPokemon != null) {
            PokemonBets.party(player).remove(betPokemon);
            PokemonBets.sendParty(player);
        } else {
            menu.setBet(ItemStack.EMPTY);
        }
        int ticks = Math.max(20, GambleConfig.get().spinTicks);
        SPINS.put(player.getUUID(), new Spin(player.getUUID(), win, target, betPokemon, offer.multiplier(), ticks));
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
            List<Target> got = pickPokemon(goal, 1, GambleConfig.get());
            if (got.isEmpty()) got = pickPokemon(t.value(), 1, GambleConfig.get());
            if (!got.isEmpty()) {
                wonPokemon = PokemonBets.create(got.get(0).species(), got.get(0).level());
                if (RANDOM.nextInt(20) == 0) wonPokemon.setShiny(true); // petite surprise
                wonName = PokemonBets.icon(wonPokemon, null).getHoverName();
            }
        } else if (t.mutation() != 0 && s.betPokemon != null) {
            PokemonBets.applyMutation(s.betPokemon, t.mutation(), GambleConfig.get().pokemon.levelUpAmount);
            wonPokemon = s.betPokemon;
        } else if (t.species() != null) {
            wonPokemon = PokemonBets.create(t.species(), t.level());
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
            ServerPlayNetworking.send(player, new WinPayload(inBetSlot, wonSlot, wonName));
        }

        boolean big = s.multiplier >= GambleConfig.get().broadcastFromMultiplier || t.mutation() == PokemonBets.MUTATION_SHINY;
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                big ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        launchFireworks(level, player, big ? 3 : 1);
        if (big) {
            player.getServer().getPlayerList().broadcastSystemMessage(Component.translatable(
                    "msg.cobblemongamble.broadcast", player.getDisplayName(), wonName,
                    s.multiplier), false);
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
