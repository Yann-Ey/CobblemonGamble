package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.QuotePayload;
import io.github.yanney.cobblemongamble.network.QuoteRequestPayload;
import io.github.yanney.cobblemongamble.value.Twist;
import io.github.yanney.cobblemongamble.network.SpinPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Écran du Gamble Dex, inspiré d'« Item Upgrader » :
 * en haut, la mise (à gauche), la roue de chance (au centre) et la cible (à droite) ;
 * au milieu, la liste des cibles (Objets / Pokémon / Mutation) avec recherche ;
 * à gauche, l'équipe Pokémon (cliquer un Pokémon = le miser) ; en bas, l'inventaire.
 */
public class GambleScreen extends AbstractContainerScreen<GambleMenu> {
    private static final int W = 248;
    private static final int H = 240;

    // Panneaux du haut
    private static final int TOP_Y = 19;
    private static final int TOP_H = 60;
    private static final int LEFT_X = 7;
    private static final int RIGHT_X = 175;
    private static final int SIDE_W = 66;
    private static final int TARGET_SLOT_X = 199;
    private static final int SLOT_Y = 35;
    private static final int WHEEL_X = 124;
    private static final int WHEEL_Y = 49;
    private static final int WHEEL_R = 26;
    /** Quartiers de la roue (et picots qui font claquer le pointeur). */
    private static final int WHEEL_SLICES = 16;

    // Liste des cibles
    private static final int TABS_Y = 81;
    private static final int GRID_X = 7;
    private static final int GRID_Y = 97;
    private static final int COLS = 12;
    private static final int ROWS = 2;
    private static final int BUTTONS_Y = 136;

    // Équipe, sur le côté gauche
    private static final int PARTY_X = -24;
    private static final int PARTY_Y = 19;

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("cobblemongamble", "textures/gui/gamble_dex.png");
    private static final ResourceLocation PARTY_TEXTURE = ResourceLocation.fromNamespaceAndPath("cobblemongamble", "textures/gui/party.png");
    private static final int SCREEN_TEXT = 0xFF7CF29A;
    private static final int SCREEN_DIM = 0xFF4FA86A;
    /** Cadres de rareté selon la valeur : gris, vert, bleu, violet, or. */
    private static final int[] RARITY = {0xFF8E8E96, 0xFF4CD46A, 0xFF4F96FF, 0xFFB45CFF, 0xFFFFC328};

    private final List<Button> tabButtons = new ArrayList<>();
    private final List<Button> quickButtons = new ArrayList<>();
    private EditBox search;
    private Button minusButton;
    private Button plusButton;
    private Button spinButton;
    private Button doubleButton;

    private int source = QuoteRequestPayload.SOURCE_ITEM;
    private int partySlot = -1;
    private List<ItemStack> party = List.of();
    private int tab = QuoteRequestPayload.TARGET_ITEM;
    private List<ClientCatalog.Entry> entries = List.of();
    private int scroll;
    private ClientCatalog.Entry target;
    private int count = 1;

    private int seq;
    private double lastBetValue;
    private QuotePayload quote;
    private ItemStack lastBet = ItemStack.EMPTY;
    private WinPayload lastWin;
    private boolean autoSpin;
    /** La case de mise a déjà reçu le gain (le changement suivant vient du joueur). */
    private boolean winBetSeen;

    // Animation
    private SpinResultPayload result;
    private int spinTick;
    private int spinTotal;
    private int lastSegment = -1;
    private int lastSoundTick = -1;
    private int resultShowTicks;
    // Effets : éclat doré + confettis au gain, tremblement à la perte
    private int flashTicks;
    private int shakeTicks;
    private final List<float[]> confetti = new ArrayList<>();

    public GambleScreen(GambleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = W;
        this.imageHeight = H;
        this.inventoryLabelX = GambleMenu.INV_X;
        this.inventoryLabelY = GambleMenu.INV_Y - 10;
    }

    @Override
    protected void init() {
        super.init();
        tabButtons.clear();
        quickButtons.clear();
        String[] tabKeys = {"gui.cobblemongamble.tab.items", "gui.cobblemongamble.tab.pokemon", "gui.cobblemongamble.tab.mutation"};
        for (int i = 0; i < 3; i++) {
            final int t = i;
            tabButtons.add(addRenderableWidget(new PokeButton(leftPos + 7 + i * 48, topPos + TABS_Y, 46, 14,
                    Component.translatable(tabKeys[i]), b -> selectTab(t), PokeButton.DARK)));
        }
        String previous = search == null ? "" : search.getValue();
        search = new EditBox(font, leftPos + 153, topPos + TABS_Y, 88, 14, Component.translatable("gui.cobblemongamble.search"));
        search.setHint(Component.translatable("gui.cobblemongamble.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(40);
        search.setValue(previous);
        search.setResponder(s -> {
            scroll = 0;
            refreshEntries();
        });
        addRenderableWidget(search);

        int x = leftPos + 7;
        for (int m : ClientCatalog.multipliers()) {
            final int mult = m;
            Button b = addRenderableWidget(new PokeButton(x, topPos + BUTTONS_Y + 1, 21, 16,
                    Component.literal("x" + m), btn -> quickPick(mult), PokeButton.DARK));
            b.setTooltip(Tooltip.create(Component.translatable("gui.cobblemongamble.random", m)));
            quickButtons.add(b);
            x += 22;
            if (x > leftPos + 80) break;
        }
        // Boutons « chance voulue » : 30 %, 50 %, 70 %
        x = leftPos + 97;
        for (int pct : new int[]{30, 50, 70}) {
            final int p = pct;
            Button b = addRenderableWidget(new PokeButton(x, topPos + BUTTONS_Y + 1, 22, 16,
                    Component.literal(pct + "%"), btn -> chancePick(p / 100.0), PokeButton.DARK));
            b.setTooltip(Tooltip.create(Component.translatable("gui.cobblemongamble.chance_pick", pct)));
            quickButtons.add(b);
            x += 24;
        }
        minusButton = addRenderableWidget(new PokeButton(leftPos + RIGHT_X + 6, topPos + 55, 12, 12,
                Component.literal("-"), b -> changeCount(-1), PokeButton.DARK));
        plusButton = addRenderableWidget(new PokeButton(leftPos + RIGHT_X + SIDE_W - 18, topPos + 55, 12, 12,
                Component.literal("+"), b -> changeCount(1), PokeButton.DARK));
        spinButton = addRenderableWidget(new PokeButton(leftPos + 169, topPos + BUTTONS_Y, 72, 18,
                Component.translatable("gui.cobblemongamble.spin"), b -> spin(), PokeButton.GREEN));
        doubleButton = addRenderableWidget(new PokeButton(leftPos + 169, topPos + BUTTONS_Y, 72, 18,
                Component.translatable("gui.cobblemongamble.double_short"), b -> doubleOrNothing(), PokeButton.GOLD));
        doubleButton.setTooltip(Tooltip.create(Component.translatable("gui.cobblemongamble.double_hint")));
        menu.betSlotVisible = source == QuoteRequestPayload.SOURCE_ITEM;
        refreshEntries();
        updateButtons();
    }

    // ---------------------------------------------------------------- état

    private boolean spinning() {
        return result != null && spinTick < spinTotal;
    }

    private boolean quoteReady() {
        return quote != null && quote.seq() == seq && quote.valid();
    }

    public void onCatalog() {
        // Les boutons x2/x3… dépendent des réglages du serveur reçus avec le catalogue.
        rebuildWidgets();
    }

    /** Même cible ? (les entrées œuf et mutation sont recréées à chaque filtrage : on compare type et id.) */
    private static boolean same(ClientCatalog.Entry a, ClientCatalog.Entry b) {
        return a != null && b != null && a.type() == b.type() && a.id().equals(b.id());
    }

    private void refreshEntries() {
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<ClientCatalog.Entry> list = new ArrayList<>();
        if (tab == QuoteRequestPayload.TARGET_MUTATION) {
            list.add(mutationEntry(PokemonBets.MUTATION_SHINY, Items.NETHER_STAR, "gui.cobblemongamble.mutation.shiny"));
            list.add(mutationEntry(PokemonBets.MUTATION_PERFECT_IVS, Items.EXPERIENCE_BOTTLE, "gui.cobblemongamble.mutation.ivs"));
        } else {
            if (tab == QuoteRequestPayload.TARGET_POKEMON) {
                ItemStack egg = new ItemStack(Items.SNIFFER_EGG);
                egg.set(DataComponents.CUSTOM_NAME, Component.translatable("fun.cobblemongamble.mystery_egg")
                        .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.LIGHT_PURPLE)));
                ClientCatalog.Entry e = new ClientCatalog.Entry(QuoteRequestPayload.TARGET_MYSTERY, "", egg, -1,
                        egg.getHoverName().getString().toLowerCase(Locale.ROOT) + " mystery egg", 10);
                if (q.isEmpty() || e.search().contains(q)) list.add(e);
            }
            for (ClientCatalog.Entry e : tab == QuoteRequestPayload.TARGET_ITEM ? ClientCatalog.items() : ClientCatalog.pokemon()) {
                if (q.isEmpty() || e.search().contains(q)) list.add(e);
            }
        }
        entries = list;
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private static ClientCatalog.Entry mutationEntry(int mutation, net.minecraft.world.item.Item icon, String key) {
        ItemStack stack = new ItemStack(icon);
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable(key).withStyle(s -> s.withItalic(false)));
        return new ClientCatalog.Entry(QuoteRequestPayload.TARGET_MUTATION, String.valueOf(mutation), stack, -1,
                key, 1);
    }

    private int maxScroll() {
        int rows = (entries.size() + COLS - 1) / COLS;
        return Math.max(0, rows - ROWS);
    }

    private void selectTab(int t) {
        if (spinning()) return;
        tab = t;
        scroll = 0;
        refreshEntries();
        if (target == null || target.type() != t) scrollToBet();
        updateButtons();
    }

    private void selectTarget(ClientCatalog.Entry e) {
        lastWin = null;
        target = e;
        count = e.type() == QuoteRequestPayload.TARGET_MYSTERY ? 2 : 1;
        requestQuote();
    }

    private void changeCount(int delta) {
        if (target == null || spinning()) return;
        int step = hasShiftDown() ? delta * 10 : delta;
        int min = target.type() == QuoteRequestPayload.TARGET_MYSTERY ? 2 : 1;
        count = Mth.clamp(count + step, min, target.maxCount());
        requestQuote();
    }

    private void selectSource(int s, int slot) {
        if (spinning()) return;
        lastWin = null;
        source = s;
        partySlot = slot;
        menu.betSlotVisible = s == QuoteRequestPayload.SOURCE_ITEM;
        if (s == QuoteRequestPayload.SOURCE_ITEM && target != null && target.type() == QuoteRequestPayload.TARGET_MUTATION) {
            target = null;
        }
        requestQuote();
    }

    private void requestQuote() {
        seq++;
        quote = null;
        int type = target == null ? QuoteRequestPayload.TARGET_NONE : target.type();
        ClientPlayNetworking.send(new QuoteRequestPayload(seq, source, partySlot, type,
                target == null ? "" : target.id(), count));
        updateButtons();
    }

    private double betValue() {
        return quote != null && quote.seq() == seq ? quote.betValue() : 0;
    }

    /** Valeur d'une cible de la liste (quantité comprise), -1 si seul le serveur la connaît. */
    private double entryValue(ClientCatalog.Entry e, int n) {
        if (e.type() == QuoteRequestPayload.TARGET_MYSTERY) return betValue() * n;
        return e.value() < 0 ? -1 : e.value() * n;
    }

    /** Boutons x2, x3… : une cible au hasard de l'onglet, d'une valeur proche de mise × m. */
    private void quickPick(int m) {
        double bet = betValue();
        if (spinning() || bet <= 0) return;
        lastWin = null;
        if (!pickNear(bet * m, tab == QuoteRequestPayload.TARGET_MUTATION ? QuoteRequestPayload.TARGET_ITEM : tab)) return;
        requestQuote();
    }

    /** Boutons 30/50/70 % : la cible dont la chance est la plus proche de celle voulue. */
    private void chancePick(double wanted) {
        double bet = betValue();
        if (spinning() || bet <= 0) return;
        double goal = ClientCatalog.edge() * bet / wanted;
        lastWin = null;
        if (!pickNear(goal, tab == QuoteRequestPayload.TARGET_MUTATION ? QuoteRequestPayload.TARGET_ITEM : tab)) return;
        requestQuote();
    }

    /** Fait défiler la liste jusqu'aux cibles qui valent environ deux fois la mise. */
    private void scrollToBet() {
        double bet = betValue();
        if (bet <= 0 || tab == QuoteRequestPayload.TARGET_MUTATION) return;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).value() >= bet * 2) {
                scroll = Mth.clamp(i / COLS, 0, maxScroll());
                return;
            }
        }
        scroll = maxScroll();
    }

    private boolean pickNear(double goal, int type) {
        List<ClientCatalog.Entry> pool = type == QuoteRequestPayload.TARGET_POKEMON ? ClientCatalog.pokemon() : ClientCatalog.items();
        double tol = ClientCatalog.tolerance();
        List<ClientCatalog.Entry> good = new ArrayList<>();
        List<Integer> goodCounts = new ArrayList<>();
        ClientCatalog.Entry best = null;
        int bestCount = 1;
        double bestGap = Double.MAX_VALUE;
        for (ClientCatalog.Entry e : pool) {
            if (e.value() <= 0) continue;
            int n = (int) Mth.clamp(Math.round(goal / e.value()), 1, e.maxCount());
            double gap = Math.abs(e.value() * n - goal) / goal;
            if (gap <= tol) {
                good.add(e);
                goodCounts.add(n);
            }
            if (gap < bestGap) {
                bestGap = gap;
                best = e;
                bestCount = n;
            }
        }
        if (!good.isEmpty()) {
            int i = (int) (Math.random() * good.size());
            best = good.get(i);
            bestCount = goodCounts.get(i);
        }
        if (best == null) return false;
        target = best;
        count = bestCount;
        if (tab != type) {
            tab = type;
            scroll = 0;
            if (search != null) search.setValue("");
            refreshEntries();
        }
        return true;
    }

    private void spin() {
        if (spinning() || !quoteReady()) return;
        ClientPlayNetworking.send(new SpinPayload(seq));
        spinButton.active = false;
    }

    /** Quitte ou double : on remise aussitôt le gain sur une cible au hasard qui vaut deux fois plus. */
    private void doubleOrNothing() {
        if (lastWin == null || spinning()) return;
        int type;
        if (lastWin.inBetSlot()) {
            source = QuoteRequestPayload.SOURCE_ITEM;
            partySlot = -1;
            type = QuoteRequestPayload.TARGET_ITEM;
        } else if (lastWin.partySlot() >= 0) {
            source = QuoteRequestPayload.SOURCE_POKEMON;
            partySlot = lastWin.partySlot();
            type = QuoteRequestPayload.TARGET_POKEMON;
        } else return;
        menu.betSlotVisible = source == QuoteRequestPayload.SOURCE_ITEM;
        double goal = (lastWin.inBetSlot() && betValue() > 0 ? betValue() : lastWin.value()) * 2;
        lastWin = null;
        result = null;
        resultShowTicks = 0;
        if (!pickNear(goal, type)) return;
        autoSpin = true;
        requestQuote();
    }

    // ---------------------------------------------------------------- réseau

    public void onQuote(QuotePayload payload) {
        if (payload.seq() != seq) return;
        double before = lastBetValue;
        quote = payload;
        lastBetValue = payload.betValue();
        // Nouvelle mise : la liste se place sur les cibles à sa portée.
        if (target == null && payload.betValue() > 0 && Math.abs(payload.betValue() - before) > 1e-6) scrollToBet();
        updateButtons();
        if (autoSpin) {
            autoSpin = false;
            if (quoteReady()) spin();
        }
    }

    public void onWin(WinPayload payload) {
        lastWin = payload;
        winBetSeen = false;
        if (payload.inBetSlot() || payload.partySlot() >= 0) {
            target = null;
            count = 1;
        }
        resultShowTicks = Math.max(resultShowTicks, 100);
        // Le gain est remis : le serveur a fini, la cible choisie peut être recalculée.
        if (!spinning()) requestQuote();
        else updateButtons();
    }

    public void onParty(PartyPayload payload) {
        party = payload.party();
        if (partySlot >= party.size() || (partySlot >= 0 && party.get(partySlot).isEmpty())) {
            partySlot = -1;
            if (source == QuoteRequestPayload.SOURCE_POKEMON && !spinning()) requestQuote();
        }
    }

    public void onSpinResult(SpinResultPayload payload) {
        result = payload;
        lastWin = null;
        spinTick = 0;
        spinTotal = payload.ticks();
        lastSegment = -1;
        lastSoundTick = -1;
        resultShowTicks = 0;
        // Le Pokémon misé est parti : il faudra en choisir un autre exprès.
        if (source == QuoteRequestPayload.SOURCE_POKEMON) partySlot = -1;
        updateButtons();
    }

    private void updateButtons() {
        boolean busy = spinning();
        for (int i = 0; i < tabButtons.size(); i++) {
            tabButtons.get(i).active = !busy && i != tab;
            if (tabButtons.get(i) instanceof PokeButton pb) pb.setSelected(i == tab);
        }
        for (Button b : quickButtons) {
            b.visible = tab != QuoteRequestPayload.TARGET_MUTATION;
            b.active = !busy && betValue() > 0;
        }
        boolean counted = target != null && target.maxCount() > 1;
        if (minusButton != null) {
            minusButton.visible = counted;
            plusButton.visible = counted;
            minusButton.active = !busy;
            plusButton.active = !busy;
        }
        boolean canDouble = !busy && lastWin != null && (lastWin.inBetSlot() || lastWin.partySlot() >= 0);
        if (doubleButton != null) doubleButton.visible = canDouble;
        if (spinButton != null) {
            spinButton.visible = !canDouble;
            spinButton.active = !busy && quoteReady();
        }
    }

    private void celebrate() {
        flashTicks = 12;
        int[] colors = {0xFFFFC328, 0xFFFFFFFF, 0xFFD6262E, 0xFF4CD46A, 0xFF4F96FF};
        for (int i = 0; i < 48; i++) {
            double a = Math.random() * Math.PI * 2;
            float speed = 1.5f + (float) Math.random() * 3f;
            confetti.add(new float[]{WHEEL_X, WHEEL_Y, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed - 2f,
                    colors[i % colors.length], 30 + (float) (Math.random() * 20)});
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (flashTicks > 0) flashTicks--;
        if (shakeTicks > 0) shakeTicks--;
        confetti.removeIf(c -> {
            c[0] += c[2];
            c[1] += c[3];
            c[3] += 0.35f;
            c[2] *= 0.97f;
            return --c[5] <= 0;
        });
        ItemStack bet = menu.getBet();
        if (!spinning() && !ItemStack.matches(bet, lastBet)) {
            boolean added = lastBet.isEmpty() && !bet.isEmpty();
            lastBet = bet.copy();
            if (lastWin != null && lastWin.inBetSlot() && !winBetSeen) winBetSeen = true;
            else if (lastWin != null) {
                lastWin = null;
                updateButtons();
            }
            if (resultShowTicks <= 0) result = null;
            if (added && source != QuoteRequestPayload.SOURCE_ITEM) selectSource(QuoteRequestPayload.SOURCE_ITEM, -1);
            else if (source == QuoteRequestPayload.SOURCE_ITEM) requestQuote();
        }
        if (result != null) {
            if (spinTick < spinTotal) {
                spinTick++;
                if (spinTick >= spinTotal) {
                    resultShowTicks = Math.max(resultShowTicks, 60);
                    if (result.win()) celebrate();
                    else shakeTicks = 8;
                    requestQuote();
                }
            } else if (resultShowTicks > 0 && --resultShowTicks == 0) {
                result = null;
                // Le serveur peut finir le tirage un peu après l'animation : on redemande la chance une fois sûr qu'il a fini.
                requestQuote();
            }
        }
    }

    // ---------------------------------------------------------------- dessin

    /** Rotation de la roue (fraction de tour, 0 à 1) : 4 tours complets puis un ralentissement jusqu’à « roll ». */
    private float markerPosition(float partialTick) {
        if (result == null) return 0;
        float t = Mth.clamp((spinTick + (spinning() ? partialTick : 0)) / (float) spinTotal, 0, 1);
        float eased = 1 - (float) Math.pow(1 - t, 3);
        return (eased * (4 + result.roll())) % 1f;
    }

    private float shownChance() {
        if (result != null) return result.chance();
        return quoteReady() ? quote.chance() : 0f;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        // Volet de l'équipe, glissé sous le côté gauche
        g.blit(PARTY_TEXTURE, x + PARTY_X - 4, y + PARTY_Y, 0, 0, 32, 118, 32, 128);
        for (int i = 0; i < 6; i++) {
            int sx = x + PARTY_X, sy = y + PARTY_Y + 5 + i * 18;
            if (source == QuoteRequestPayload.SOURCE_POKEMON && i == partySlot) McGui.selectedSlot(g, sx, sy);
            else McGui.slot(g, sx, sy);
        }
        // Coque du Pokédex (écrans, cadres et inventaire sont dans la texture)
        g.blit(TEXTURE, x, y, 0, 0, W, H, 256, 256);

        McGui.selectedSlot(g, x + GambleMenu.BET_X - 1, y + GambleMenu.BET_Y - 1);
        if (target != null) McGui.selectedSlot(g, x + TARGET_SLOT_X, y + SLOT_Y);
        else McGui.slot(g, x + TARGET_SLOT_X, y + SLOT_Y);
        drawWheel(g, x, y, partialTick);

        // Liste des cibles : cadre de rareté, teinte de chance, lueur au survol
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int i = (scroll + r) * COLS + c;
                int sx = x + GRID_X + c * 18, sy = y + GRID_Y + r * 18;
                if (i >= entries.size()) {
                    g.fill(sx, sy, sx + 18, sy + 18, 0xFF1A1A20);
                    continue;
                }
                ClientCatalog.Entry e = entries.get(i);
                boolean sel = same(e, target);
                g.fill(sx, sy, sx + 18, sy + 18, sel ? McGui.GOLD : RARITY[rarity(e)]);
                g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF1E2A22);
                int tint = chanceTint(e);
                if (tint != 0) g.fill(sx + 1, sy + 1, sx + 17, sy + 17, tint);
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                    g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x40FFFFFF);
                }
            }
        }
        // Barre de défilement
        int barX = x + GRID_X + COLS * 18 + 4, barY = y + GRID_Y - 1, barH = ROWS * 18 + 2;
        int max = maxScroll();
        int thumbH = 15;
        int thumbY = barY + 1 + (max == 0 ? 0 : (barH - 2 - thumbH) * scroll / max);
        McGui.button(g, barX + 1, thumbY, 10, thumbH, max > 0);
    }

    /** Rang de rareté d'une cible (0 = commun … 4 = légendaire), d'après sa valeur. */
    private static int rarity(ClientCatalog.Entry e) {
        if (e.type() == QuoteRequestPayload.TARGET_MYSTERY || e.type() == QuoteRequestPayload.TARGET_MUTATION) return 4;
        double v = e.value();
        if (v < 8) return 0;
        if (v < 64) return 1;
        if (v < 512) return 2;
        if (v < 4096) return 3;
        return 4;
    }

    private void drawWheel(GuiGraphics g, int x, int y, float partialTick) {
        int cx = x + WHEEL_X, cy = y + WHEEL_Y;
        float chance = shownChance();
        boolean blink = result != null && !spinning() && result.win() && (spinTick / 4 + resultShowTicks / 4) % 2 == 0;
        Twist twist = result != null && !spinning() ? Twist.byOrdinal(result.twist()) : null;
        boolean twistBlink = (resultShowTicks / 3) % 2 == 0;
        int rim = blink ? 0xFFFFFFFF : McGui.GOLD;
        if (twist != null) rim = twist.bonus ? (twistBlink ? 0xFFFFFFFF : 0xFFFFC83D) : (twistBlink ? 0xFFD070FF : 0xFF6A1FA0);
        // La roue tourne sous le pointeur fixe du haut : le point « roll » de la roue finit sous le pointeur.
        float pos = markerPosition(partialTick);
        int r2out = WHEEL_R * WHEEL_R, r2in = 15 * 15, r2rim = (WHEEL_R - 2) * (WHEEL_R - 2);
        int r2hub = 17 * 17;
        // Disque de casino : quartiers verts (ta chance) et rouge/noir (perdu), liseré doré. Une ligne = quelques fill fusionnés.
        for (int dy = -WHEEL_R; dy <= WHEEL_R; dy++) {
            int runStart = 0, runColor = 0;
            boolean inRun = false;
            for (int dx = -WHEEL_R; dx <= WHEEL_R + 1; dx++) {
                int color = 0;
                int d2 = dx * dx + dy * dy;
                if (dx <= WHEEL_R && d2 <= r2out && d2 >= r2in) {
                    if (d2 > r2rim) color = rim;
                    else if (d2 < r2hub) color = 0xFFB8860B;
                    else {
                        double a = Math.atan2(dy, dx) + Math.PI / 2;
                        float screen = (float) ((a / (Math.PI * 2) + 1) % 1);
                        float w = (screen + pos) % 1f;
                        boolean odd = ((int) (w * WHEEL_SLICES)) % 2 == 1;
                        if (w < chance) color = odd ? 0xFF1F9A43 : 0xFF3CCB62;
                        else color = odd ? 0xFF16161C : 0xFFC8262E;
                    }
                }
                if (inRun && color != runColor) {
                    g.fill(cx + runStart, cy + dy, cx + dx, cy + dy + 1, runColor);
                    inRun = false;
                }
                if (!inRun && color != 0) {
                    inRun = true;
                    runStart = dx;
                    runColor = color;
                }
            }
        }
        // Picots dorés entre les quartiers : ils tournent avec la roue et font claquer le pointeur.
        for (int k = 0; k < WHEEL_SLICES; k++) {
            double a = ((k / (float) WHEEL_SLICES) - pos) * Math.PI * 2 - Math.PI / 2;
            int px = cx + (int) Math.round(Math.cos(a) * (WHEEL_R - 4)), py = cy + (int) Math.round(Math.sin(a) * (WHEEL_R - 4));
            g.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFF3B0);
        }
        float slices = pos * WHEEL_SLICES;
        int seg = (int) slices;
        // Un seul tic par tick client (sinon, à haut FPS, des dizaines de sons par seconde saturent les canaux).
        if (spinning() && seg != lastSegment && spinTick != lastSoundTick) {
            lastSegment = seg;
            lastSoundTick = spinTick;
            float pitch = 0.8f + 0.6f * (1f - spinTick / (float) Math.max(1, spinTotal));
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), pitch, 0.4f));
        }
        // Pointeur fixe en haut (la « languette ») : il est repoussé de côté quand un picot passe.
        int flap = 0;
        if (spinning()) {
            float since = slices - seg;
            if (since < 0.35f) flap = since < 0.15f ? 2 : 1;
        }
        int top = cy - WHEEL_R - 5;
        g.fill(cx - 2, top - 2, cx + 3, top + 1, 0xFF101014);
        g.fill(cx - 1, top - 1, cx + 2, top, McGui.GOLD);
        for (int i = 0; i < 7; i++) {
            int half = 4 - (i * 4) / 6;
            int sx = cx - (flap * i) / 6;
            g.fill(sx - half - 1, top + i, sx + half + 2, top + i + 1, 0xFF101014);
            if (half > 0) g.fill(sx - half, top + i, sx + half + 1, top + i + 1, i < 2 ? 0xFFFF6B6B : 0xFFE3262E);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.pose().pushPose();
        if (shakeTicks > 0) {
            float amp = shakeTicks / 3f;
            g.pose().translate((Math.random() - 0.5) * amp * 2, (Math.random() - 0.5) * amp * 2, 0);
        }
        renderScreen(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    private void renderScreen(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = leftPos, y = topPos;
        List<Component> tip = null;
        ItemStack hovered = ItemStack.EMPTY;

        // Équipe
        for (int i = 0; i < party.size() && i < 6; i++) {
            int px = x + PARTY_X + 1, py = y + PARTY_Y + 6 + i * 18;
            ItemStack p = party.get(i);
            if (p.isEmpty()) continue;
            g.renderItem(p, px, py);
            if (inside(mouseX, mouseY, px, py)) {
                tip = List.of(p.getHoverName(), Component.translatable("gui.cobblemongamble.party_hint").withStyle(ChatFormatting.GRAY));
            }
        }

        // Mise : objet (case de l'inventaire) ou Pokémon choisi dans l'équipe
        if (source == QuoteRequestPayload.SOURCE_POKEMON && partySlot >= 0 && partySlot < party.size()) {
            ItemStack p = party.get(partySlot);
            g.renderItem(p, x + GambleMenu.BET_X, y + GambleMenu.BET_Y);
            if (inside(mouseX, mouseY, x + GambleMenu.BET_X, y + GambleMenu.BET_Y)) hovered = p;
        }
        ItemStack shown = targetDisplay();
        int tx = x + TARGET_SLOT_X + 1, ty = y + SLOT_Y + 1;
        if (!shown.isEmpty()) {
            g.renderItem(shown, tx, ty);
            g.renderItemDecorations(font, shown, tx, ty);
            if (inside(mouseX, mouseY, tx, ty)) hovered = shown;
        }

        // Centre de la roue : chance, puis résultat
        String pct = result != null || quoteReady() ? formatChance(shownChance()) : "—";
        int color = McGui.GOLD;
        if (result != null && !spinning()) {
            g.drawCenteredString(font, Component.translatable(result.win() ? "gui.cobblemongamble.win" : "gui.cobblemongamble.lose"),
                    x + WHEEL_X, y + WHEEL_Y - 4, result.win() ? 0xFF55FF55 : 0xFFFF5555);
        } else {
            g.pose().pushPose();
            g.pose().translate(x + WHEEL_X, y + WHEEL_Y - 5, 0);
            g.pose().scale(1.5f, 1.5f, 1f);
            g.drawCenteredString(font, pct, 0, 0, color);
            g.pose().popPose();
            if (!spinning() && target != null && quote != null && quote.seq() == seq && !quote.valid() && betValue() > 0) {
                Component no = Component.translatable("gui.cobblemongamble.impossible");
                g.pose().pushPose();
                g.pose().translate(x + WHEEL_X, y + WHEEL_Y + 8, 0);
                g.pose().scale(0.75f, 0.75f, 1f);
                g.drawCenteredString(font, no, 0, 0, 0xFFFF5555);
                g.pose().popPose();
            }
        }

        // Bonus ou malus tombé sur ce tirage : bandeau sur le bas de la roue
        if (result != null && !spinning() && Twist.byOrdinal(result.twist()) != null) {
            drawTwistBanner(g, x + WHEEL_X, y + WHEEL_Y + WHEEL_R - 4, Twist.byOrdinal(result.twist()));
        }

        // Liste
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int i = (scroll + r) * COLS + c;
                if (i >= entries.size()) break;
                ClientCatalog.Entry e = entries.get(i);
                int ix = x + GRID_X + c * 18 + 1, iy = y + GRID_Y + r * 18 + 1;
                g.renderItem(e.icon(), ix, iy);
                if (inside(mouseX, mouseY, ix, iy)) tip = entryTooltip(e);
            }
        }
        if (entries.isEmpty()) {
            Component msg = tab == QuoteRequestPayload.TARGET_MUTATION
                    ? Component.translatable("gui.cobblemongamble.need_pokemon")
                    : Component.translatable("gui.cobblemongamble.no_targets");
            g.drawCenteredString(font, msg, x + GRID_X + COLS * 9, y + GRID_Y + 14, 0xFFE0E0E0);
        }

        // Éclat doré et confettis au gain
        if (flashTicks > 0) {
            int alpha = (int) (0x70 * (flashTicks - partialTick) / 12f);
            if (alpha > 0) g.fill(x, y, x + W, y + 152, (alpha << 24) | 0xFFC328);
        }
        if (!confetti.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            for (float[] c : confetti) {
                int px = x + (int) (c[0] + c[2] * partialTick), py = y + (int) (c[1] + c[3] * partialTick);
                g.fill(px, py, px + 2, py + 2, (int) c[4]);
            }
            g.pose().popPose();
        }

        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
        else if (tip != null) g.renderComponentTooltip(font, tip, mouseX, mouseY);
        else renderTooltip(g, mouseX, mouseY);
    }

    private void drawTwistBanner(GuiGraphics g, int cx, int cy, Twist tw) {
        Component label = Component.literal(tw.bonus ? "★ " : "☠ ")
                .append(Component.translatable("twist.cobblemongamble." + tw.id).getString().toUpperCase(java.util.Locale.ROOT));
        int w = font.width(label) + 10, h = 12;
        int bx = cx - w / 2, by = cy - h / 2;
        int base = tw.bonus ? 0xFFE0A419 : 0xFF6A1FA0, light = tw.bonus ? 0xFFFFE27A : 0xFFB067E8,
                dark = tw.bonus ? 0xFF8A5A00 : 0xFF3A0B5E;
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        g.fill(bx - 1, by - 1, bx + w + 1, by + h + 1, 0xFF101014);
        g.fill(bx, by, bx + w, by + h, base);
        g.fill(bx, by, bx + w, by + 1, light);
        g.fill(bx, by + h - 1, bx + w, by + h, dark);
        // Petites pointes de ruban de chaque côté
        g.fill(bx - 4, by + 2, bx - 1, by + h - 2, dark);
        g.fill(bx + w + 1, by + 2, bx + w + 4, by + h - 2, dark);
        g.drawString(font, label, bx + 5, by + 2, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    private ItemStack targetDisplay() {
        if (result != null) return result.target();
        if (quote != null && quote.seq() == seq && !quote.display().isEmpty()) return quote.display();
        if (target == null) return ItemStack.EMPTY;
        ItemStack s = target.icon().copy();
        if (target.type() == QuoteRequestPayload.TARGET_ITEM) s.setCount(count);
        return s;
    }

    /** Teinte de la case selon la chance : vert (facile) → jaune → orange → rouge (quasi impossible). */
    private int chanceTint(ClientCatalog.Entry e) {
        double bet = betValue();
        double v = entryValue(e, e.type() == QuoteRequestPayload.TARGET_MYSTERY ? 2 : 1);
        if (bet <= 0 || v <= 0) return 0;
        float c = ClientCatalog.estimate(bet, v);
        if (c >= 0.5f) return 0x3855FF55;
        if (c >= 0.2f) return 0x38FFFF55;
        if (c >= 0.05f) return 0x38FFAA00;
        return 0x38FF5555;
    }

    private List<Component> entryTooltip(ClientCatalog.Entry e) {
        List<Component> lines = new ArrayList<>();
        lines.add(e.icon().getHoverName());
        if (e.type() == QuoteRequestPayload.TARGET_MUTATION && source != QuoteRequestPayload.SOURCE_POKEMON) {
            lines.add(Component.translatable("gui.cobblemongamble.need_pokemon").withStyle(ChatFormatting.RED));
            return lines;
        }
        if (e.type() == QuoteRequestPayload.TARGET_MYSTERY) {
            lines.add(Component.translatable("gui.cobblemongamble.mystery_hint").withStyle(ChatFormatting.GRAY));
        }
        double v = entryValue(e, e.type() == QuoteRequestPayload.TARGET_MYSTERY ? 2 : 1);
        if (v > 0) {
            lines.add(Component.translatable("gui.cobblemongamble.value", formatValue(v)).withStyle(ChatFormatting.GRAY));
            if (betValue() > 0) {
                lines.add(Component.translatable("gui.cobblemongamble.estimate",
                        formatChance(ClientCatalog.estimate(betValue(), v))).withStyle(ChatFormatting.GOLD));
            }
        }
        return lines;
    }

    private static boolean inside(double mx, double my, int x, int y) {
        return mx >= x && mx < x + 16 && my >= y && my < y + 16;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 42, 5, 0xFFFFFFFF, true);
        int lc = LEFT_X + SIDE_W / 2, rc = RIGHT_X + SIDE_W / 2;
        centered(g, Component.translatable("gui.cobblemongamble.bet"), lc, TOP_Y + 4, SCREEN_TEXT);
        centered(g, Component.translatable("gui.cobblemongamble.target"), rc, TOP_Y + 4, SCREEN_TEXT);
        Component src = Component.translatable(source == QuoteRequestPayload.SOURCE_ITEM
                ? "gui.cobblemongamble.source.item" : "gui.cobblemongamble.source.pokemon");
        centered(g, src, lc, 57, SCREEN_DIM);
        if (betValue() > 0) centered(g, Component.translatable("gui.cobblemongamble.value_short", formatValue(betValue())), lc, 68, 0xFFFFFFFF);
        if (target != null && target.maxCount() > 1) centered(g, Component.literal("x" + count), rc, 57, 0xFFFFFFFF);
        double tv = quoteReady() ? quote.targetValue() : (target == null ? -1 : entryValue(target, count));
        if (tv > 0) centered(g, Component.translatable("gui.cobblemongamble.value_short", formatValue(tv)), rc, 68, 0xFFFFFFFF);
    }

    private void centered(GuiGraphics g, Component c, int cx, int y, int color) {
        g.drawString(font, c, cx - font.width(c) / 2, y, color, false);
    }

    // ---------------------------------------------------------------- souris / clavier

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Cliquer ailleurs que dans la recherche lui retire le clavier (pour que E referme l'écran).
        if (search != null && !search.isMouseOver(mouseX, mouseY) && search.isFocused()) {
            search.setFocused(false);
            setFocused(null);
        }
        if (!spinning()) {
            for (int i = 0; i < party.size() && i < 6; i++) {
                int px = leftPos + PARTY_X + 1, py = topPos + PARTY_Y + 6 + i * 18;
                if (!party.get(i).isEmpty() && inside(mouseX, mouseY, px, py)) {
                    selectSource(QuoteRequestPayload.SOURCE_POKEMON, i);
                    return true;
                }
            }
            // En mise Pokémon, cliquer la case de mise repasse en mise d'objet.
            if (source == QuoteRequestPayload.SOURCE_POKEMON
                    && inside(mouseX, mouseY, leftPos + GambleMenu.BET_X, topPos + GambleMenu.BET_Y)) {
                selectSource(QuoteRequestPayload.SOURCE_ITEM, -1);
                return true;
            }
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    int i = (scroll + r) * COLS + c;
                    int ix = leftPos + GRID_X + c * 18, iy = topPos + GRID_Y + r * 18;
                    if (i < entries.size() && mouseX >= ix && mouseX < ix + 18 && mouseY >= iy && mouseY < iy + 18) {
                        ClientCatalog.Entry e = entries.get(i);
                        if (e.type() == QuoteRequestPayload.TARGET_MUTATION && source != QuoteRequestPayload.SOURCE_POKEMON) return true;
                        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
                        selectTarget(e);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int gx = leftPos + GRID_X, gy = topPos + GRID_Y;
        if (mouseX >= gx && mouseX < gx + COLS * 18 + 18 && mouseY >= gy && mouseY < gy + ROWS * 18) {
            scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        boolean onParty = mouseX >= left + PARTY_X - 4 && mouseX < left && mouseY >= top + PARTY_Y && mouseY < top + PARTY_Y + 6 * 18 + 10;
        return !onParty && super.hasClickedOutside(mouseX, mouseY, left, top, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Pendant la recherche, les touches (E, chiffres…) vont dans la barre et ne ferment pas l'écran.
        if (search != null && search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static String formatChance(float c) {
        float pct = c * 100f;
        return pct >= 10 ? String.format(Locale.ROOT, "%.0f %%", pct) : String.format(Locale.ROOT, "%.1f %%", pct);
    }

    private static String formatValue(double v) {
        if (v >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", v / 1_000_000);
        if (v >= 1000) return String.format(Locale.ROOT, "%.1fk", v / 1000);
        return v >= 10 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
    }
}
