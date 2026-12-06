package io.github.yanney.cobblemongamble.value;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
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
    private record Offer(ItemStack bet, int multiplier, List<ItemStack> targets, List<Double> chances) {}

    private static final class Spin {
        final UUID player;
        final ItemStack reward;
        final int multiplier;
        int ticksLeft;

        Spin(UUID player, ItemStack reward, int multiplier, int ticksLeft) {
            this.player = player;
            this.reward = reward;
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
        double c = cfg.houseEdge * betValue / targetValue;
        return Math.max(cfg.minChance, Math.min(cfg.maxChance, c));
    }

    public static void requestTargets(ServerPlayer player, int multiplier) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        GambleConfig cfg = GambleConfig.get();
        if (!cfg.multipliers.contains(multiplier)) return;

        ItemStack bet = menu.getBet();
        OFFERS.remove(player.getUUID());
        if (bet.isEmpty()) {
            ServerPlayNetworking.send(player, new TargetsPayload(0, multiplier, List.of(), List.of()));
            return;
        }
        if (ItemValues.isBlacklisted(bet)) {
            player.displayClientMessage(Component.translatable("msg.cobblemongamble.blacklisted"), true);
            ServerPlayNetworking.send(player, new TargetsPayload(0, multiplier, List.of(), List.of()));
            return;
        }
        double value = ItemValues.stackValue(bet);
        if (value <= 0) {
            player.displayClientMessage(Component.translatable("msg.cobblemongamble.no_value"), true);
            ServerPlayNetworking.send(player, new TargetsPayload(0, multiplier, List.of(), List.of()));
            return;
        }

        List<ItemStack> picked = pickTargets(value * multiplier, cfg);
        List<Double> chances = new ArrayList<>();
        List<Float> chancesF = new ArrayList<>();
        for (ItemStack t : picked) {
            double c = chance(value, ItemValues.stackValue(t));
            chances.add(c);
            chancesF.add((float) c);
        }
        OFFERS.put(player.getUUID(), new Offer(bet.copy(), multiplier, picked, chances));
        ServerPlayNetworking.send(player, new TargetsPayload(value, multiplier, picked, chancesF));
    }

    private static List<ItemStack> pickTargets(double goal, GambleConfig cfg) {
        List<ItemStack> candidates = new ArrayList<>();
        double tol = cfg.targetTolerance;
        for (Item item : ItemValues.targets()) {
            double unit = ItemValues.unitValue(item);
            if (unit <= 0) continue;
            if (unit > goal * (1 + tol)) break; // liste triée par valeur
            int max = item.getDefaultMaxStackSize();
            int count = (int) Math.max(1, Math.min(max, Math.round(goal / unit)));
            double total = unit * count;
            if (Math.abs(total - goal) / goal <= tol) candidates.add(new ItemStack(item, count));
        }
        // Rien dans la tolérance : on prend l'objet le plus proche au-dessus.
        if (candidates.isEmpty()) {
            for (Item item : ItemValues.targets()) {
                if (ItemValues.unitValue(item) >= goal) {
                    candidates.add(new ItemStack(item));
                    break;
                }
            }
        }
        // On privilégie les cibles en un seul exemplaire (plus excitantes), puis le hasard.
        Collections.shuffle(candidates, new java.util.Random(RANDOM.nextLong()));
        candidates.sort((a, b) -> Integer.compare(a.getCount() == 1 ? 0 : 1, b.getCount() == 1 ? 0 : 1));
        List<ItemStack> singles = new ArrayList<>();
        List<ItemStack> rest = new ArrayList<>();
        for (ItemStack s : candidates) (s.getCount() == 1 ? singles : rest).add(s);
        List<ItemStack> result = new ArrayList<>();
        // Au moins une cible « en quantité » si possible, pour la variété (ex : 2 diamants).
        if (!rest.isEmpty()) result.add(rest.get(0));
        for (ItemStack s : singles) {
            if (result.size() >= cfg.targetCount) break;
            result.add(s);
        }
        for (int i = 1; i < rest.size() && result.size() < cfg.targetCount; i++) result.add(rest.get(i));
        return result;
    }

    public static void spin(ServerPlayer player, int index) {
        if (!(player.containerMenu instanceof GambleMenu menu) || isSpinning(player)) return;
        Offer offer = OFFERS.remove(player.getUUID());
        if (offer == null || index < 0 || index >= offer.targets().size()) return;
        ItemStack bet = menu.getBet();
        // La mise a changé depuis la proposition : on refuse.
        if (!ItemStack.matches(bet, offer.bet())) return;

        double chance = offer.chances().get(index);
        float roll = RANDOM.nextFloat();
        boolean win = roll < chance;
        ItemStack target = offer.targets().get(index).copy();

        menu.setBet(ItemStack.EMPTY); // la mise est consommée, gagné ou perdu
        int ticks = Math.max(20, GambleConfig.get().spinTicks);
        SPINS.put(player.getUUID(), new Spin(player.getUUID(), win ? target : ItemStack.EMPTY, offer.multiplier(), ticks));
        ServerPlayNetworking.send(player, new SpinResultPayload(win, roll, (float) chance, ticks, target));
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
        if (s.reward.isEmpty()) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
            return;
        }
        ItemStack reward = s.reward.copy();
        if (!closing && player.containerMenu instanceof GambleMenu menu && menu.getBet().isEmpty()) {
            menu.setBet(reward);
        } else {
            player.getInventory().placeItemBackInInventory(reward);
        }

        boolean big = s.multiplier >= GambleConfig.get().broadcastFromMultiplier;
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                big ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        launchFireworks(level, player, big ? 3 : 1);
        if (big) {
            player.getServer().getPlayerList().broadcastSystemMessage(Component.translatable(
                    "msg.cobblemongamble.broadcast", player.getDisplayName(), s.reward.getDisplayName(),
                    s.multiplier), false);
        }
    }

    private static void launchFireworks(ServerLevel level, ServerPlayer player, int count) {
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
