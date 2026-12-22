package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.item.ModItems;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.network.TwistPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Bonus et malus qui tombent au hasard après un tirage, et événements de partie qui touchent tout le monde.
 * Tout est activable depuis le menu de départ.
 */
public final class Twists {
    /** Bonus (true) ou malus (false) tiré après un tirage. */
    public enum Kind {
        SECOND_CHANCE(true), HOT_HAND(true), JACKPOT(true), SHINY_CHARM(true),
        BAD_LUCK(false), DIZZY(false), TEAM_ROCKET(false);

        public final boolean bonus;

        Kind(boolean bonus) {
            this.bonus = bonus;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Événement de partie : durée en minutes (0 = instantané). */
    public enum Event {
        BLACK_MARKET(5), CRASH(3), HEIST(0), RUSH(2);

        public final int minutes;

        Event(int minutes) {
            this.minutes = minutes;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Bonus/malus de chance : en points (0.10 = +10 points), pendant un nombre de tirages. */
    public static final double LUCK = 0.10;
    public static final int LUCK_SPINS = 3;

    private static final class State {
        int luckSpins;
        double luck;
        boolean secondChance;
        boolean jackpot;
        boolean shinyCharm;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static Event event;
    private static long eventTicksLeft;
    private static long nextEventIn = -1;

    private Twists() {}

    private static State state(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), u -> new State());
    }

    public static void reset() {
        STATES.clear();
        event = null;
        eventTicksLeft = 0;
        nextEventIn = -1;
    }

    // ------------------------------------------------------------------ effets sur les tirages

    /** Points de chance en plus ou en moins (main chaude / poisse). */
    public static double chanceDelta(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        return s == null || s.luckSpins <= 0 ? 0 : s.luck;
    }

    /** Un tirage est lancé : la main chaude ou la poisse perd un tirage. */
    public static void onSpin(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s != null && s.luckSpins > 0) s.luckSpins--;
    }

    public static boolean consumeSecondChance(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s == null || !s.secondChance) return false;
        s.secondChance = false;
        return true;
    }

    public static boolean consumeJackpot(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s == null || !s.jackpot) return false;
        s.jackpot = false;
        return true;
    }

    public static boolean consumeShinyCharm(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s == null || !s.shinyCharm) return false;
        s.shinyCharm = false;
        return true;
    }

    /** Marché noir : les Pokémon à gagner coûtent moitié moins cher. */
    public static double pokemonTargetFactor() {
        return event == Event.BLACK_MARKET && eventTicksLeft > 0 ? 0.5 : 1.0;
    }

    /** Krach : les objets misés valent 20 % de moins. */
    public static double itemBetFactor() {
        return event == Event.CRASH && eventTicksLeft > 0 ? 0.8 : 1.0;
    }

    /** Ruée : chaque gain rapporte un objet bonus. */
    public static boolean rush() {
        return event == Event.RUSH && eventTicksLeft > 0;
    }

    // ------------------------------------------------------------------ bonus / malus

    /** Après un tirage : peut-être un twist, selon la fréquence choisie dans le menu. */
    public static void maybeTrigger(ServerPlayer p) {
        GambleConfig.FunSettings cfg = GambleConfig.get().fun;
        if (!GameManager.isRunning() || !cfg.twistsEnabled) return;
        if (RANDOM.nextDouble() >= cfg.twistChance) return;
        java.util.List<Kind> kinds = new java.util.ArrayList<>();
        for (Kind k : Kind.values()) if (!cfg.disabledTwists.contains(k.key())) kinds.add(k);
        if (kinds.isEmpty()) return;
        trigger(p, kinds.get(RANDOM.nextInt(kinds.size())));
    }

    public static void trigger(ServerPlayer p, Kind kind) {
        State s = state(p);
        switch (kind) {
            case SECOND_CHANCE -> s.secondChance = true;
            case HOT_HAND -> {
                s.luck = LUCK;
                s.luckSpins = LUCK_SPINS;
            }
            case JACKPOT -> s.jackpot = true;
            case SHINY_CHARM -> s.shinyCharm = true;
            case BAD_LUCK -> {
                s.luck = -LUCK;
                s.luckSpins = LUCK_SPINS;
            }
            case DIZZY -> {
                p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 20, 0));
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 20, 1));
            }
            case TEAM_ROCKET -> {
                if (!teamRocket(p)) {
                    trigger(p, Kind.DIZZY); // seul en jeu ou rien à voler : vertige à la place
                    return;
                }
            }
        }
        announce(p, kind);
    }

    private static void announce(ServerPlayer p, Kind kind) {
        ChatFormatting color = kind.bonus ? ChatFormatting.GOLD : ChatFormatting.LIGHT_PURPLE;
        Component name = Component.translatable("twist.cobblemongamble." + kind.key()).withStyle(color, ChatFormatting.BOLD);
        // Le Gamble Dex montre déjà la carte au joueur concerné ; les autres ont une notification.
        Component chat = Component.translatable(
                kind.bonus ? "twist.cobblemongamble.got_bonus" : "twist.cobblemongamble.got_malus",
                p.getDisplayName(), name, Component.translatable("twist.cobblemongamble." + kind.key() + ".desc")
                        .withStyle(ChatFormatting.GRAY));
        Show.notice(p, Component.translatable("twist.cobblemongamble." + kind.key()).withStyle(color), chat);
        p.playNotifySound(kind.bonus ? SoundEvents.PLAYER_LEVELUP : SoundEvents.WITHER_AMBIENT, SoundSource.MASTER,
                kind.bonus ? 1f : 0.5f, kind.bonus ? 1.6f : 1.2f);
        ServerPlayNetworking.send(p, new TwistPayload(kind.bonus, kind.key()));
    }

    /** Team Rocket : une pile au hasard de l'inventaire part chez un autre joueur. */
    private static boolean teamRocket(ServerPlayer p) {
        List<ServerPlayer> others = new ArrayList<>(p.getServer().getPlayerList().getPlayers());
        others.remove(p);
        if (others.isEmpty()) return false;
        ServerPlayer to = others.get(RANDOM.nextInt(others.size()));
        ItemStack stolen = takeRandomStack(p);
        if (stolen.isEmpty()) return false;
        to.getInventory().placeItemBackInInventory(stolen);
        Show.notice(to, Component.translatable("notice.cobblemongamble.receives", stolen.getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE),
                Component.translatable("twist.cobblemongamble.team_rocket.moved",
                stolen.getCount(), stolen.getHoverName(), p.getDisplayName(), to.getDisplayName())
                .withStyle(ChatFormatting.DARK_PURPLE));
        return true;
    }

    private static ItemStack takeRandomStack(ServerPlayer p) {
        List<Integer> slots = new ArrayList<>();
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (!st.isEmpty() && !st.is(ModItems.GAMBLE_DEX)) slots.add(i);
        }
        if (slots.isEmpty()) return ItemStack.EMPTY;
        int slot = slots.get(RANDOM.nextInt(slots.size()));
        ItemStack st = inv.items.get(slot);
        inv.items.set(slot, ItemStack.EMPTY);
        return st;
    }

    // ------------------------------------------------------------------ événements de partie

    public static void scheduleEvents() {
        GambleConfig.FunSettings cfg = GambleConfig.get().fun;
        if (!cfg.eventsEnabled) {
            nextEventIn = -1;
            return;
        }
        long base = Math.max(1, cfg.eventEveryMinutes) * 60L * 20L;
        nextEventIn = (long) (base * (0.7 + RANDOM.nextDouble() * 0.6));
    }

    public static void tick(MinecraftServer server) {
        if (eventTicksLeft > 0 && --eventTicksLeft == 0 && event != null) {
            Component name = Component.translatable("event.cobblemongamble." + event.key());
            Show.notice(server, NoticePayload.COIN, Component.translatable("notice.cobblemongamble.over", name),
                    Component.translatable("event.cobblemongamble.end", name).withStyle(ChatFormatting.GRAY));
            event = null;
        }
        if (nextEventIn > 0 && --nextEventIn == 0) {
            java.util.List<Event> all = new java.util.ArrayList<>();
            for (Event e : Event.values()) if (!GambleConfig.get().fun.disabledEvents.contains(e.key())) all.add(e);
            if (!all.isEmpty()) startEvent(server, all.get(RANDOM.nextInt(all.size())));
            scheduleEvents();
        }
    }

    public static void startEvent(MinecraftServer server, Event e) {
        if (e == Event.HEIST && !heist(server)) e = Event.RUSH; // vol impossible à moins de 2 joueurs
        event = e;
        eventTicksLeft = e.minutes * 60L * 20L;
        Component name = Component.translatable("event.cobblemongamble." + e.key());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Show.sign(p, name.copy().withStyle(ChatFormatting.AQUA),
                    Component.translatable("event.cobblemongamble." + e.key() + ".desc"));
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 0.6f, 1.2f);
        }
        if (eventTicksLeft == 0) event = null;
    }

    /** Vol : le premier du classement perd une pile au hasard, donnée au dernier. */
    private static boolean heist(MinecraftServer server) {
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        if (players.size() < 2) return false;
        players.sort(Comparator.comparingDouble(TeamValue::of));
        ServerPlayer last = players.get(0), first = players.get(players.size() - 1);
        ItemStack stolen = takeRandomStack(first);
        if (stolen.isEmpty()) return false;
        last.getInventory().placeItemBackInInventory(stolen);
        Show.notice(last, Component.translatable("notice.cobblemongamble.receives", stolen.getHoverName()).withStyle(ChatFormatting.AQUA),
                Component.translatable("event.cobblemongamble.heist.moved",
                stolen.getCount(), stolen.getHoverName(), first.getDisplayName(), last.getDisplayName())
                .withStyle(ChatFormatting.AQUA));
        return true;
    }

    /** Événement en cours, vide s'il n'y en a pas. */
    public static String activeEvent() {
        return event == null || eventTicksLeft <= 0 ? "" : event.key();
    }

    public static int eventSecondsLeft() {
        return (int) (eventTicksLeft / 20);
    }
}
