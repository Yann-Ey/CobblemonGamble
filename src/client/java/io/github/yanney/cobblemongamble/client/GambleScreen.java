package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.RequestTargetsPayload;
import io.github.yanney.cobblemongamble.network.SpinPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.TargetsPayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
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
    private static final int PARTY_Y = 58;
    private static final int VALUE_Y = 80;
    private static final int TARGET_Y = 91;
    private static final int TARGET_STEP = 22;

    private final List<Button> modeButtons = new ArrayList<>();
    private final List<Button> multiplierButtons = new ArrayList<>();
    private final List<Integer> multiplierValues = new ArrayList<>();
    private Button spinButton;
    private Button doubleButton;
    private WinPayload lastWin;
    private boolean autoSpin;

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
                    .bounds(leftPos + 8 + i * 54, topPos + 19, 52, 16).build()));
        }
        List<Integer> mults = GambleConfig.get().multipliers;
        int x = leftPos + 30;
        for (int m : mults) {
            final int mult = m;
            multiplierButtons.add(addRenderableWidget(Button.builder(Component.literal("x" + m), b -> selectMultiplier(mult))
                    .bounds(x, topPos + 38, 26, 16).build()));
            multiplierValues.add(m);
            x += 28;
        }
        spinButton = addRenderableWidget(Button.builder(Component.translatable("gui.cobblemongamble.spin"), b -> spin())
                .bounds(leftPos + 8, topPos + 158, 80, 16).build());
        doubleButton = addRenderableWidget(Button.builder(Component.translatable("gui.cobblemongamble.double"), b -> doubleOrNothing())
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

    /** Quitte ou double : remise immédiate du gain en x2 sur une cible au hasard. */
    private void doubleOrNothing() {
        if (lastWin == null || spinning()) return;
        if (lastWin.inBetSlot()) mode = RequestTargetsPayload.MODE_ITEM;
        else if (lastWin.partySlot() >= 0) {
            mode = RequestTargetsPayload.MODE_POKEMON;
            partySlot = lastWin.partySlot();
        } else return;
        multiplier = GambleConfig.get().multipliers.contains(2) ? 2 : multiplier;
        lastWin = null;
        result = null;
        resultShowTicks = 0;
        autoSpin = true;
        requestTargets();
    }

    public void onWin(WinPayload payload) {
        lastWin = payload;
        resultShowTicks = Math.max(resultShowTicks, 100);
        updateButtons();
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
        if (autoSpin) {
            autoSpin = false;
            if (!targets.isEmpty()) {
                selected = (int) (Math.random() * targets.size());
                spin();
            }
        }
    }

    public void onSpinResult(SpinResultPayload payload) {
        result = payload;
        lastWin = null;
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
        boolean canDouble = !busy && lastWin != null && result != null && (lastWin.inBetSlot() || lastWin.partySlot() >= 0);
        if (doubleButton != null) doubleButton.visible = canDouble;
        if (spinButton != null) {
            spinButton.visible = !canDouble;
            spinButton.active = !busy && selected >= 0 && selected < targets.size();
        }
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
                lastWin = null;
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
        McGui.panel(g, x, y, W, H);
        McGui.pokeHeader(g, x + 3, y + 3, W - 6);
        // Cases d'inventaire (y compris la case de mise)
        for (var slot : menu.slots) {
            if (slot.index == 0 && mode == RequestTargetsPayload.MODE_ITEM) McGui.selectedSlot(g, x + slot.x - 1, y + slot.y - 1);
            else McGui.slot(g, x + slot.x - 1, y + slot.y - 1);
        }
        // Équipe
        if (mode != RequestTargetsPayload.MODE_ITEM) {
            for (int i = 0; i < 6; i++) {
                if (i == partySlot) McGui.selectedSlot(g, x + 8 + i * 20, y + PARTY_Y);
                else McGui.slot(g, x + 8 + i * 20, y + PARTY_Y);
            }
        }
        // Cibles
        for (int i = 0; i < 3; i++) {
            if (i == selected) McGui.selectedSlot(g, x + 8, y + TARGET_Y + i * TARGET_STEP);
            else McGui.slot(g, x + 8, y + TARGET_Y + i * TARGET_STEP);
        }
        // Roue : fond creusé, zone gagnante dorée, reste gris foncé
        McGui.inset(g, x + WHEEL_X - WHEEL_R - 6, y + WHEEL_Y - WHEEL_R - 6, WHEEL_R * 2 + 13, WHEEL_R * 2 + 13, McGui.SLOT);
        float chance = result != null ? result.chance()
                : (selected >= 0 && selected < chances.size() ? chances.get(selected) : 0f);
        for (int i = 0; i < SEGMENTS; i++) {
            float frac = (i + 0.5f) / SEGMENTS;
            double a = frac * Math.PI * 2 - Math.PI / 2;
            int px = x + WHEEL_X + (int) Math.round(Math.cos(a) * WHEEL_R);
            int py = y + WHEEL_Y + (int) Math.round(Math.sin(a) * WHEEL_R);
            g.fill(px - 2, py - 2, px + 2, py + 2, frac < chance ? McGui.GOLD : McGui.SLOT_DARK);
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
        for (int r = 8; r <= WHEEL_R + 4; r += 2) {
            int px = x + WHEEL_X + (int) Math.round(Math.cos(a) * r);
            int py = y + WHEEL_Y + (int) Math.round(Math.sin(a) * r);
            g.fill(px - 1, py - 1, px + 2, py + 2, McGui.POKE_RED_DARK);
        }
        McGui.pokeball(g, x + WHEEL_X, y + WHEEL_Y, 7);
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
                g.drawString(font, Component.translatable("gui.cobblemongamble.no_party"), x + 8, y + PARTY_Y + 22, McGui.SHADOW, false);
            }
        }
        for (int i = 0; i < targets.size() && i < 3; i++) {
            int tx = x + 9, ty = y + TARGET_Y + i * TARGET_STEP + 1;
            ItemStack t = targets.get(i);
            g.renderItem(t, tx, ty);
            g.renderItemDecorations(font, t, tx, ty);
            g.drawString(font, formatChance(chances.get(i)), x + 30, ty + 4, i == selected ? McGui.POKE_RED : McGui.TEXT, false);
            if (inside(mouseX, mouseY, tx, ty)) hovered = t;
        }
        if (targets.isEmpty() && result == null && betValue == 0 && hasBet()) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.no_targets"), x + 30, y + TARGET_Y + 5, McGui.SHADOW, false);
        }
        if (result != null) {
            ItemStack t = result.target();
            int ix = x + WHEEL_X - 8, iy = y + WHEEL_Y + WHEEL_R + 8;
            g.renderItem(t, ix, iy);
            g.renderItemDecorations(font, t, ix, iy);
            if (inside(mouseX, mouseY, ix, iy)) hovered = t;
            if (!spinning()) {
                Component msg = Component.translatable(result.win() ? "gui.cobblemongamble.win" : "gui.cobblemongamble.lose");
                g.drawCenteredString(font, msg, x + WHEEL_X, y + WHEEL_Y + 11, result.win() ? 0xFF55FF55 : 0xFFFF5555);
            } else {
                g.drawCenteredString(font, formatChance(result.chance()), x + WHEEL_X, y + WHEEL_Y + 11, McGui.GOLD);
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
        g.drawString(font, title, 17, 5, 0xFFFFFFFF, true);
        // Le libellé « Mise » chevaucherait la rangée de l'équipe dans les onglets Pokémon.
        if (mode == RequestTargetsPayload.MODE_ITEM) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.bet"), GambleMenu.BET_X, GambleMenu.BET_Y + 20, McGui.TEXT, false);
        }
        if (betValue > 0) {
            g.drawString(font, Component.translatable("gui.cobblemongamble.value", formatValue(betValue)), 8, VALUE_Y, McGui.TEXT, false);
        }
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, McGui.TEXT, false);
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
