package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.RequestTargetsPayload;
import io.github.yanney.cobblemongamble.network.SpinPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.TargetsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran de la roue. Disposition (en pixels, relatifs au coin de la fenêtre) :
 * mise à gauche, multiplicateurs en haut, trois cibles en colonne, roue à droite, inventaire en bas.
 */
public class GambleScreen extends AbstractContainerScreen<GambleMenu> {
    private static final int W = 176;
    private static final int H = 240;
    private static final int WHEEL_X = 126;
    private static final int WHEEL_Y = 92;
    private static final int WHEEL_R = 36;
    private static final int SEGMENTS = 72;
    private static final int TARGET_X = 30;
    private static final int TARGET_Y = 56;
    private static final int TARGET_STEP = 24;

    private final List<Button> multiplierButtons = new ArrayList<>();
    private Button spinButton;

    private int multiplier = 2;
    private double betValue;
    private List<ItemStack> targets = List.of();
    private List<Float> chances = List.of();
    private int selected = -1;
    private ItemStack lastBet = ItemStack.EMPTY;

    // Animation
    private SpinResultPayload result;
    private int spinTick;
    private int spinTotal;
    private int lastSegment = -1;
    private int resultShowTicks;

    public GambleScreen(GambleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = W;
        this.imageHeight = H;
        this.inventoryLabelY = GambleMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        multiplierButtons.clear();
        List<Integer> mults = GambleConfig.get().multipliers;
        int x = leftPos + 30;
        for (int m : mults) {
            final int mult = m;
            Button b = Button.builder(Component.literal("x" + m), btn -> selectMultiplier(mult))
                    .bounds(x, topPos + 16, 26, 16).build();
            multiplierButtons.add(addRenderableWidget(b));
            x += 28;
        }
        spinButton = addRenderableWidget(Button.builder(Component.translatable("gui.cobblemongamble.spin"), btn -> spin())
                .bounds(leftPos + 8, topPos + 130, 72, 16).build());
        if (!mults.isEmpty() && !mults.contains(multiplier)) multiplier = mults.get(0);
        updateButtons();
    }

    private boolean spinning() {
        return result != null && spinTick < spinTotal;
    }

    private void selectMultiplier(int m) {
        if (spinning()) return;
        multiplier = m;
        requestTargets();
    }

    private void requestTargets() {
        selected = -1;
        targets = List.of();
        chances = List.of();
        if (!menu.getBet().isEmpty()) ClientPlayNetworking.send(new RequestTargetsPayload(multiplier));
        updateButtons();
    }

    private void spin() {
        if (spinning() || selected < 0 || selected >= targets.size()) return;
        ClientPlayNetworking.send(new SpinPayload(selected));
        spinButton.active = false;
    }

    public void onTargets(TargetsPayload payload) {
        if (payload.multiplier() != multiplier) return;
        betValue = payload.value();
        targets = payload.targets();
        chances = payload.chances();
        selected = targets.isEmpty() ? -1 : 0;
        updateButtons();
    }

    public void onSpinResult(SpinResultPayload payload) {
        result = payload;
        spinTick = 0;
        spinTotal = payload.ticks();
        lastSegment = -1;
        resultShowTicks = 0;
        updateButtons();
    }

    private void updateButtons() {
        boolean busy = spinning();
        for (Button b : multiplierButtons) {
            b.active = !busy && !b.getMessage().getString().equals("x" + multiplier);
        }
        if (spinButton != null) spinButton.active = !busy && selected >= 0 && selected < targets.size();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ItemStack bet = menu.getBet();
        if (!spinning() && !ItemStack.matches(bet, lastBet)) {
            lastBet = bet.copy();
            if (result != null && resultShowTicks > 0) {
                // le gain vient d'arriver dans l'emplacement : on garde le résultat affiché
            } else {
                result = null;
            }
            requestTargets();
        }
        if (result != null) {
            if (spinTick < spinTotal) {
                spinTick++;
                if (spinTick >= spinTotal) {
                    resultShowTicks = 60;
                    targets = List.of();
                    selected = -1;
                    updateButtons();
                }
            } else if (resultShowTicks > 0 && --resultShowTicks == 0) {
                result = null;
                updateButtons();
            }
        }
    }

    /** Position du curseur (fraction du tour, 0 à 1), avec 4 tours complets et un ralentissement. */
    private float markerPosition(float partialTick) {
        if (result == null) return 0;
        float t = Mth.clamp((spinTick + (spinning() ? partialTick : 0)) / (float) spinTotal, 0, 1);
        float eased = 1 - (float) Math.pow(1 - t, 3);
        return (eased * (4 + result.roll())) % 1f;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        // Cadre
        g.fill(x, y, x + W, y + H, 0xFF2A1A35);
        g.fill(x + 2, y + 2, x + W - 2, y + H - 2, 0xFF3E2650);
        g.fill(x + 4, y + GambleMenu.INV_Y - 14, x + W - 4, y + H - 4, 0xFF2A1A35);
        // Emplacement de mise
        slotBox(g, x + GambleMenu.BET_X - 1, y + GambleMenu.BET_Y - 1, 0xFFFFC83D);
        // Cases des cibles
        for (int i = 0; i < 3; i++) {
            int tx = x + 8, ty = y + TARGET_Y + i * TARGET_STEP;
            int border = i == selected ? 0xFFFFC83D : 0xFF6B4A80;
            slotBox(g, tx - 1, ty - 1, border);
        }
        // Roue
        float chance = result != null ? result.chance()
                : (selected >= 0 && selected < chances.size() ? chances.get(selected) : 0f);
        for (int i = 0; i < SEGMENTS; i++) {
            float frac = (i + 0.5f) / SEGMENTS;
            double a = frac * Math.PI * 2 - Math.PI / 2;
            int px = x + WHEEL_X + (int) Math.round(Math.cos(a) * WHEEL_R);
            int py = y + WHEEL_Y + (int) Math.round(Math.sin(a) * WHEEL_R);
            int color = frac < chance ? 0xFFFFC83D : 0xFF5A3A6E;
            g.fill(px - 2, py - 2, px + 2, py + 2, color);
        }
        // Curseur
        float pos = markerPosition(partialTick);
        int seg = (int) (pos * SEGMENTS);
        if (spinning() && seg != lastSegment) {
            lastSegment = seg;
            float pitch = 0.8f + 0.6f * (1f - spinTick / (float) Math.max(1, spinTotal));
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), pitch, 0.4f));
        }
        double a = pos * Math.PI * 2 - Math.PI / 2;
        for (int r = 6; r <= WHEEL_R + 4; r += 3) {
            int px = x + WHEEL_X + (int) Math.round(Math.cos(a) * r);
            int py = y + WHEEL_Y + (int) Math.round(Math.sin(a) * r);
            g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
        }
        g.fill(x + WHEEL_X - 4, y + WHEEL_Y - 4, x + WHEEL_X + 4, y + WHEEL_Y + 4, 0xFFFFFFFF);
    }

    private static void slotBox(GuiGraphics g, int x, int y, int border) {
        g.fill(x - 1, y - 1, x + 19, y + 19, border);
        g.fill(x, y, x + 18, y + 18, 0xFF1A1020);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = leftPos, y = topPos;
        // Cibles
        for (int i = 0; i < targets.size() && i < 3; i++) {
            int tx = x + 8, ty = y + TARGET_Y + i * TARGET_STEP;
            ItemStack t = targets.get(i);
            g.renderItem(t, tx, ty);
            g.renderItemDecorations(font, t, tx, ty);
            String pct = formatChance(chances.get(i));
            g.drawString(font, pct, x + TARGET_X, ty + 5, i == selected ? 0xFFFFC83D : 0xFFDDDDDD, true);
            if (mouseX >= tx && mouseX < tx + 16 && mouseY >= ty && mouseY < ty + 16) {
                g.renderTooltip(font, t, mouseX, mouseY);
            }
        }
        if (targets.isEmpty() && !menu.getBet().isEmpty() && result == null) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.no_targets"), x + 8, y + TARGET_Y + 4, 0xFFAAAAAA, false);
        }
        // Cible en cours pendant l'animation
        if (result != null) {
            ItemStack t = result.target();
            g.renderItem(t, x + WHEEL_X - 8, y + WHEEL_Y + WHEEL_R + 10);
            g.renderItemDecorations(font, t, x + WHEEL_X - 8, y + WHEEL_Y + WHEEL_R + 10);
            if (!spinning()) {
                Component msg = Component.translatable(result.win() ? "gui.cobblemongamble.win" : "gui.cobblemongamble.lose");
                int color = result.win() ? 0xFF7CFF4A : 0xFFFF5555;
                g.drawCenteredString(font, msg, x + WHEEL_X, y + WHEEL_Y - 4, color);
            } else {
                g.drawCenteredString(font, formatChance(result.chance()), x + WHEEL_X, y + WHEEL_Y + 8, 0xFFFFC83D);
            }
        }
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, 0xFFFFC83D, false);
        g.drawString(font, Component.translatable("gui.cobblemongamble.bet"), GambleMenu.BET_X, GambleMenu.BET_Y - 10, 0xFFDDDDDD, false);
        if (betValue > 0 && !menu.getBet().isEmpty()) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.value", formatValue(betValue)),
                    30, 36, 0xFFDDDDDD, false);
        }
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFDDDDDD, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!spinning()) {
            for (int i = 0; i < targets.size() && i < 3; i++) {
                int tx = leftPos + 8, ty = topPos + TARGET_Y + i * TARGET_STEP;
                if (mouseX >= tx - 1 && mouseX < tx + 70 && mouseY >= ty - 1 && mouseY < ty + 17) {
                    selected = i;
                    updateButtons();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static String formatChance(float c) {
        float pct = c * 100f;
        return pct >= 10 ? String.format("%.0f %%", pct) : String.format("%.1f %%", pct);
    }

    private static String formatValue(double v) {
        if (v >= 1000) return String.format("%.1fk", v / 1000);
        return v >= 10 ? String.format("%.0f", v) : String.format("%.1f", v);
    }
}
