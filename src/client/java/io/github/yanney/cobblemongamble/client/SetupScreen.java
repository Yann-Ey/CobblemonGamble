package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.network.GameOptions;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.StartGamePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Menu de début de partie, façon Pokédex : durée sur l'écran vert, puis une grille de réglages
 * qu'on change d'un clic (bonus/malus, événements, happy hour, difficulté, kit…), et LANCER.
 */
public class SetupScreen extends Screen {
    private static final int W = 300;
    private static final int H = 236;
    private static final int RED = 0xFFD6262E, RED_L = 0xFFF66864, RED_D = 0xFF840E16;
    private static final int WHITE = 0xFFE8E8EE, WHITE_D = 0xFFA8A8B4;
    private static final int SCREEN = 0xFF1E3628, SCREEN_LINE = 0xFF182C21, SCREEN_TEXT = 0xFF7CF29A;

    private final OpenSetupPayload info;
    private int minutes;
    private boolean twists, events, happyHour, leaderboard, kit, starter, stats;
    private int twistLevel, eventMinutes, difficulty;
    private int left, top;

    public SetupScreen(OpenSetupPayload info) {
        super(Component.translatable("setup.cobblemongamble.title"));
        this.info = info;
        GameOptions o = info.options();
        minutes = o.minutes();
        twists = o.twists();
        twistLevel = o.twistLevel();
        events = o.events();
        eventMinutes = o.eventMinutes();
        happyHour = o.happyHour();
        leaderboard = o.leaderboard();
        kit = o.kit();
        starter = o.starter();
        stats = o.stats();
        difficulty = o.difficulty();
    }

    private GameOptions options() {
        return new GameOptions(minutes, twists, twistLevel, events, eventMinutes, happyHour, leaderboard, kit, starter,
                stats, difficulty);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(2, (height - H) / 2);
        int x = left, y = top;

        // Durée : -10 -1 [ 90 min ] +1 +10, puis des raccourcis
        int[] steps = {-10, -1, 1, 10};
        int[] stepX = {28, 54, 222, 248};
        for (int i = 0; i < 4; i++) {
            final int s = steps[i];
            addRenderableWidget(new PokeButton(x + stepX[i], y + 38, 24, 16, Component.literal((s > 0 ? "+" : "") + s),
                    b -> setMinutes(minutes + s), PokeButton.DARK));
        }
        int[] presets = {30, 60, 90, 120};
        for (int i = 0; i < presets.length; i++) {
            final int m = presets[i];
            addRenderableWidget(new PokeButton(x + 82 + i * 35, y + 58, 33, 12, Component.literal(m + " min"),
                    b -> setMinutes(m), PokeButton.DARK));
        }

        // Grille de réglages (2 colonnes)
        int gx = x + 10, gy = y + 84, cw = 138, ch = 18, gap = 4;
        tile(gx, gy, cw, ch, "twists", () -> twists = !twists, () -> onOff(twists), () -> twists);
        tile(gx + cw + gap, gy, cw, ch, "twist_level", () -> twistLevel = (twistLevel + 1) % 3,
                () -> Component.translatable("setup.cobblemongamble.twist_level." + twistLevel), null);
        gy += ch + gap;
        tile(gx, gy, cw, ch, "events", () -> events = !events, () -> onOff(events), () -> events);
        tile(gx + cw + gap, gy, cw, ch, "event_minutes", () -> eventMinutes = nextEventMinutes(),
                () -> Component.literal(eventMinutes + " min"), null);
        gy += ch + gap;
        tile(gx, gy, cw, ch, "happy_hour", () -> happyHour = !happyHour, () -> onOff(happyHour), () -> happyHour);
        tile(gx + cw + gap, gy, cw, ch, "difficulty", () -> difficulty = (difficulty + 1) % 3,
                () -> Component.translatable("setup.cobblemongamble.difficulty." + difficulty), null);
        gy += ch + gap;
        tile(gx, gy, cw, ch, "kit", () -> kit = !kit, () -> onOff(kit), () -> kit);
        tile(gx + cw + gap, gy, cw, ch, "starter", () -> starter = !starter, () -> onOff(starter), () -> starter);
        gy += ch + gap;
        tile(gx, gy, cw, ch, "leaderboard", () -> leaderboard = !leaderboard, () -> onOff(leaderboard), () -> leaderboard);
        tile(gx + cw + gap, gy, cw, ch, "stats", () -> stats = !stats, () -> onOff(stats), () -> stats);

        // Boutons du bas
        int by = y + H - 30;
        if (info.running()) {
            addRenderableWidget(new PokeButton(x + 10, by, 88, 20, Component.translatable("setup.cobblemongamble.stop"), b -> {
                ClientPlayNetworking.send(new StartGamePayload(false, options()));
                onClose();
            }, 0xFF9E1820));
        } else {
            addRenderableWidget(new PokeButton(x + 10, by, 88, 20, Component.translatable("gui.cancel"), b -> onClose(),
                    PokeButton.DARK));
        }
        addRenderableWidget(new PokeButton(x + 102, by, W - 112, 20,
                Component.translatable(info.running() ? "setup.cobblemongamble.restart" : "setup.cobblemongamble.start"), b -> {
            ClientPlayNetworking.send(new StartGamePayload(true, options()));
            onClose();
        }, PokeButton.GREEN));
    }

    private int nextEventMinutes() {
        int[] opts = GameOptions.EVENT_MINUTES;
        for (int i = 0; i < opts.length; i++) if (opts[i] > eventMinutes) return opts[i];
        return opts[0];
    }

    private static Component onOff(boolean on) {
        return Component.translatable(on ? "setup.cobblemongamble.on" : "setup.cobblemongamble.off");
    }

    /** Une case de réglage : « Nom : valeur ». Verte si activée, dorée si c'est un choix, grise si désactivée. */
    private void tile(int x, int y, int w, int h, String key, Runnable click,
                      java.util.function.Supplier<Component> value, java.util.function.BooleanSupplier on) {
        Tile t = new Tile(x, y, w, h, key, click, value, on);
        t.setTooltip(Tooltip.create(Component.translatable("setup.cobblemongamble." + key + ".hint")));
        addRenderableWidget(t);
    }

    private final class Tile extends PokeButton {
        private final java.util.function.Supplier<Component> value;
        private final java.util.function.BooleanSupplier on;
        private final String key;

        Tile(int x, int y, int w, int h, String key, Runnable click, java.util.function.Supplier<Component> value,
             java.util.function.BooleanSupplier on) {
            super(x, y, w, h, Component.empty(), b -> click.run(), PokeButton.DARK);
            this.key = key;
            this.value = value;
            this.on = on;
            refresh();
        }

        void refresh() {
            setMessage(Component.translatable("setup.cobblemongamble." + key).append(" : ").append(value.get()));
            setColor(on == null ? PokeButton.GOLD : on.getAsBoolean() ? PokeButton.GREEN : PokeButton.DARK);
        }

        @Override
        public void onPress() {
            super.onPress();
            refresh();
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.4f));
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager manager) {
            // son joué dans onPress, plus aigu
        }
    }

    private void setMinutes(int m) {
        minutes = Math.max(info.minMinutes(), Math.min(info.maxMinutes(), m));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int x = left, y = top;
        // Coque rouge, liseré noir
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF101014);
        g.fill(x, y, x + W, y + H, RED);
        g.fill(x, y, x + W, y + 2, RED_L);
        g.fill(x, y, x + 2, y + H, RED_L);
        g.fill(x, y + H - 2, x + W, y + H, RED_D);
        g.fill(x + W - 2, y, x + W, y + H, RED_D);
        // Lentille et voyants
        disc(g, x + 11, y + 10, 6, 0xFF101014);
        disc(g, x + 11, y + 10, 5, 0xFF46AAFA);
        disc(g, x + 10, y + 9, 2, 0xFFAADCFF);
        int[] leds = {0xFFFF4646, 0xFFFFD63C, 0xFF5ADC5A};
        for (int i = 0; i < 3; i++) {
            disc(g, x + 24 + i * 7, y + 7, 2, 0xFF101014);
            disc(g, x + 24 + i * 7, y + 7, 1, leds[i]);
        }
        g.fill(x + 2, y + 19, x + W - 2, y + 21, 0xFF101014);
        // Écran vert de la durée
        g.fill(x + 9, y + 25, x + W - 9, y + 75, 0xFF101014);
        g.fill(x + 10, y + 26, x + W - 10, y + 74, SCREEN);
        for (int yy = y + 28; yy < y + 74; yy += 3) g.fill(x + 11, yy, x + W - 11, yy + 1, SCREEN_LINE);
        // Bas blanc derrière les boutons
        g.fill(x + 2, y + H - 36, x + W - 2, y + H - 2, WHITE);
        g.fill(x + 2, y + H - 36, x + W - 2, y + H - 35, 0xFF101014);
        g.fill(x + 2, y + H - 4, x + W - 2, y + H - 2, WHITE_D);
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.floor(Math.sqrt(r * r + r - dy * dy));
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = left, y = top;
        g.drawString(font, title, x + 46, y + 6, 0xFFFFFFFF, true);
        if (info.running()) {
            int s = info.secondsLeft();
            Component run = Component.translatable("setup.cobblemongamble.running",
                    String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)).withStyle(ChatFormatting.YELLOW);
            g.drawString(font, run, x + W - 8 - font.width(run), y + 6, 0xFFFFFFFF, true);
        }
        Component dur = Component.translatable("setup.cobblemongamble.duration");
        g.drawString(font, dur, x + (W - font.width(dur)) / 2, y + 29, SCREEN_TEXT, false);
        // Grand chiffre de la durée
        String m = minutes + " min";
        g.pose().pushPose();
        g.pose().translate(x + W / 2f, y + 40, 0);
        g.pose().scale(2f, 2f, 1f);
        g.drawString(font, m, -font.width(m) / 2, 0, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
