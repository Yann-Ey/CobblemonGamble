package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.PartyPayload;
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
 * Écran de la roue. Trois modes : miser un objet, miser un Pokémon, muter un Pokémon.
 * En haut : modes et multiplicateurs ; à gauche : mise, équipe, cibles ; à droite : la roue ; en bas : inventaire.
 */
public class GambleScreen extends AbstractContainerScreen<GambleMenu> {
    private static final int W = 176;
    private static final int H = 266;
    private static final int WHEEL_X = 132;
    private static final int WHEEL_Y = 118;
    private static final int WHEEL_R = 32;
    private static final int SEGMENTS = 64;
    private static final int PARTY_Y = 56;
    private static final int VALUE_Y = 78;
    private static final int TARGET_Y = 90;
    private static final int TARGET_STEP = 22;

    private final List<Button> modeButtons = new ArrayList<>();
    private final List<Button> multiplierButtons = new ArrayList<>();
    private final List<Integer> multiplierValues = new ArrayList<>();
    private Button spinButton;

    private int mode = RequestTargetsPayload.MODE_ITEM;
    private int multiplier = 2;
    private int partySlot = -1;
    private List<ItemStack> party = List.of();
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
        modeButtons.clear();
        multiplierButtons.clear();
        multiplierValues.clear();
        String[] modeKeys = {"gui.cobblemongamble.mode.item", "gui.cobblemongamble.mode.pokemon", "gui.cobblemongamble.mode.mutation"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            modeButtons.add(addRenderableWidget(Button.builder(Component.translatable(modeKeys[i]), b -> selectMode(m))
                    .bounds(leftPos + 8 + i * 54, topPos + 14, 52, 16).build()));
        }
        List<Integer> mults = GambleConfig.get().multipliers;
        int x = leftPos + 30;
        for (int m : mults) {
            final int mult = m;
            multiplierButtons.add(addRenderableWidget(Button.builder(Component.literal("x" + m), b -> selectMultiplier(mult))
                    .bounds(x, topPos + 34, 26, 16).build()));
            multiplierValues.add(m);
            x += 28;
        }
        spinButton = addRenderableWidget(Button.builder(Component.translatable("gui.cobblemongamble.spin"), b -> spin())
                .bounds(leftPos + 8, topPos + 158, 80, 16).build());
        if (!mults.isEmpty() && !mults.contains(multiplier)) multiplier = mults.get(0);
        updateButtons();
    }

    private boolean spinning() {
        return result != null && spinTick < spinTotal;
    }

    private void selectMode(int m) {
        if (spinning()) return;
        mode = m;
        requestTargets();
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
        betValue = 0;
        boolean hasBet = mode == RequestTargetsPayload.MODE_ITEM ? !menu.getBet().isEmpty() : true;
        if (hasBet) ClientPlayNetworking.send(new RequestTargetsPayload(mode, multiplier, partySlot));
        updateButtons();
    }

    private void spin() {
        if (spinning() || selected < 0 || selected >= targets.size()) return;
        ClientPlayNetworking.send(new SpinPayload(selected));
        spinButton.active = false;
    }

    public void onParty(PartyPayload payload) {
        party = payload.party();
        if (partySlot >= party.size() || (partySlot >= 0 && party.get(partySlot).isEmpty())) partySlot = -1;
        if (partySlot < 0) {
            for (int i = 0; i < party.size(); i++) {
                if (!party.get(i).isEmpty()) {
                    partySlot = i;
                    if (mode != RequestTargetsPayload.MODE_ITEM && !spinning()) requestTargets();
                    break;
                }
            }
        }
    }

    public void onTargets(TargetsPayload payload) {
        if (payload.mode() != mode) return;
        if (mode != RequestTargetsPayload.MODE_MUTATION && payload.multiplier() != multiplier) return;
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
        for (int i = 0; i < modeButtons.size(); i++) modeButtons.get(i).active = !busy && i != mode;
        for (int i = 0; i < multiplierButtons.size(); i++) {
            Button b = multiplierButtons.get(i);
            b.visible = mode != RequestTargetsPayload.MODE_MUTATION;
            b.active = !busy && multiplierValues.get(i) != multiplier;
        }
        if (spinButton != null) spinButton.active = !busy && selected >= 0 && selected < targets.size();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ItemStack bet = menu.getBet();
        if (!spinning() && !ItemStack.matches(bet, lastBet)) {
            lastBet = bet.copy();
            if (resultShowTicks <= 0) result = null;
            if (mode == RequestTargetsPayload.MODE_ITEM) requestTargets();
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
                requestTargets();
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
        g.fill(x, y, x + W, y + H, 0xFF2A1A35);
        g.fill(x + 2, y + 2, x + W - 2, y + H - 2, 0xFF3E2650);
        g.fill(x + 4, y + GambleMenu.INV_Y - 14, x + W - 4, y + H - 4, 0xFF2A1A35);
        // Mise (objet)
        slotBox(g, x + GambleMenu.BET_X - 1, y + GambleMenu.BET_Y - 1,
                mode == RequestTargetsPayload.MODE_ITEM ? 0xFFFFC83D : 0xFF6B4A80);
        // Équipe
        if (mode != RequestTargetsPayload.MODE_ITEM) {
            for (int i = 0; i < 6; i++) {
                slotBox(g, x + 8 + i * 20, y + PARTY_Y, i == partySlot ? 0xFFFFC83D : 0xFF6B4A80);
            }
        }
        // Cibles
        for (int i = 0; i < 3; i++) {
            slotBox(g, x + 8, y + TARGET_Y + i * TARGET_STEP, i == selected ? 0xFFFFC83D : 0xFF6B4A80);
        }
        // Roue
        float chance = result != null ? result.chance()
                : (selected >= 0 && selected < chances.size() ? chances.get(selected) : 0f);
        for (int i = 0; i < SEGMENTS; i++) {
            float frac = (i + 0.5f) / SEGMENTS;
            double a = frac * Math.PI * 2 - Math.PI / 2;
            int px = x + WHEEL_X + (int) Math.round(Math.cos(a) * WHEEL_R);
            int py = y + WHEEL_Y + (int) Math.round(Math.sin(a) * WHEEL_R);
            g.fill(px - 2, py - 2, px + 2, py + 2, frac < chance ? 0xFFFFC83D : 0xFF5A3A6E);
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

    /** Case de 18×18 dont l'intérieur commence en (x+1, y+1). */
    private static void slotBox(GuiGraphics g, int x, int y, int border) {
        g.fill(x - 1, y - 1, x + 19, y + 19, border);
        g.fill(x, y, x + 18, y + 18, 0xFF1A1020);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = leftPos, y = topPos;
        ItemStack hovered = ItemStack.EMPTY;
        if (mode != RequestTargetsPayload.MODE_ITEM) {
            for (int i = 0; i < party.size() && i < 6; i++) {
                int px = x + 9 + i * 20, py = y + PARTY_Y + 1;
                ItemStack p = party.get(i);
                if (p.isEmpty()) continue;
                g.renderItem(p, px, py);
                if (inside(mouseX, mouseY, px, py)) hovered = p;
            }
            if (party.stream().allMatch(ItemStack::isEmpty)) {
                g.drawString(font, Component.translatable("gui.cobblemongamble.no_party"), x + 8, y + PARTY_Y + 22, 0xFFAAAAAA, false);
            }
        }
        for (int i = 0; i < targets.size() && i < 3; i++) {
            int tx = x + 9, ty = y + TARGET_Y + i * TARGET_STEP + 1;
            ItemStack t = targets.get(i);
            g.renderItem(t, tx, ty);
            g.renderItemDecorations(font, t, tx, ty);
            g.drawString(font, formatChance(chances.get(i)), x + 30, ty + 4, i == selected ? 0xFFFFC83D : 0xFFDDDDDD, true);
            if (inside(mouseX, mouseY, tx, ty)) hovered = t;
        }
        if (targets.isEmpty() && result == null && betValue == 0 && hasBet()) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.no_targets"), x + 30, y + TARGET_Y + 5, 0xFFAAAAAA, false);
        }
        if (result != null) {
            ItemStack t = result.target();
            int ix = x + WHEEL_X - 8, iy = y + WHEEL_Y + WHEEL_R + 6;
            g.renderItem(t, ix, iy);
            g.renderItemDecorations(font, t, ix, iy);
            if (inside(mouseX, mouseY, ix, iy)) hovered = t;
            if (!spinning()) {
                Component msg = Component.translatable(result.win() ? "gui.cobblemongamble.win" : "gui.cobblemongamble.lose");
                g.drawCenteredString(font, msg, x + WHEEL_X, y + WHEEL_Y - 4, result.win() ? 0xFF7CFF4A : 0xFFFF5555);
            } else {
                g.drawCenteredString(font, formatChance(result.chance()), x + WHEEL_X, y + WHEEL_Y + 8, 0xFFFFC83D);
            }
        }
        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
        else renderTooltip(g, mouseX, mouseY);
    }

    private boolean hasBet() {
        if (mode == RequestTargetsPayload.MODE_ITEM) return !menu.getBet().isEmpty();
        return partySlot >= 0;
    }

    private static boolean inside(double mx, double my, int x, int y) {
        return mx >= x && mx < x + 16 && my >= y && my < y + 16;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, 4, 0xFFFFC83D, false);
        // Le libellé « Mise » chevaucherait la rangée de l'équipe dans les onglets Pokémon.
        if (mode == RequestTargetsPayload.MODE_ITEM) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.bet"), GambleMenu.BET_X, GambleMenu.BET_Y + 20, 0xFFDDDDDD, false);
        }
        if (betValue > 0) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.value", formatValue(betValue)), 8, VALUE_Y, 0xFFDDDDDD, false);
        }
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFDDDDDD, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!spinning()) {
            if (mode != RequestTargetsPayload.MODE_ITEM) {
                for (int i = 0; i < party.size() && i < 6; i++) {
                    int px = leftPos + 9 + i * 20, py = topPos + PARTY_Y + 1;
                    if (!party.get(i).isEmpty() && inside(mouseX, mouseY, px, py)) {
                        partySlot = i;
                        requestTargets();
                        return true;
                    }
                }
            }
            for (int i = 0; i < targets.size() && i < 3; i++) {
                int tx = leftPos + 8, ty = topPos + TARGET_Y + i * TARGET_STEP;
                if (mouseX >= tx && mouseX < tx + 60 && mouseY >= ty && mouseY < ty + 18) {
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
