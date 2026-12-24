package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.QuotePayload;
import io.github.yanney.cobblemongamble.network.QuoteRequestPayload;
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
    private static final int SEGMENTS = 64;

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
    private int flapTicks;
    private static final int WHEEL_STRIPES = 24;
    private int resultShowTicks;
    /** Pour le mod B-roll : le tirage à annoncer quand la roue s'arrête, la valeur de sa mise et le Pokémon misé, ou {@code null}. */
    private boolean unmarked;
    private double spinBet;
    private Component spinPokemon;
    // Effets : éclat doré + confettis au gain, tremblement à la perte
    private int flashTicks;
    private int shakeTicks;
    private final List<float[]> confetti = new ArrayList<>();
    // Carte de bonus / malus affichée par-dessus la roue
    private io.github.yanney.cobblemongamble.network.TwistPayload twist;
    private int twistTicks;
    // Animation d'ouverture façon Game Boy : l'écran LCD vert s'allume, le logo descend en pixels,
    // « bi-ding », une Poké Ball pixel tremble 3 fois, puis l'interface apparaît en tramage.
    private static final int INTRO_TICKS = 44;
    /** Durée du tramage final (aussi la seule partie jouée aux ouvertures suivantes). */
    private static final int DITHER_TICKS = 8;
    private static final int SHORT_TICKS = 5;
    /** La grande animation n'est jouée qu'à la première ouverture depuis l'entrée dans le monde. */
    private static boolean fullIntroPlayed;
    private final boolean shortIntro;

    public static void resetIntro() {
        fullIntroPlayed = false;
    }
    private int introTick;

    public GambleScreen(GambleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        shortIntro = fullIntroPlayed;
        fullIntroPlayed = true;
        if (shortIntro) introTick = INTRO_TICKS - SHORT_TICKS;
        net.minecraft.client.Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), shortIntro ? 2.0f : 0.5f, 0.5f));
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
        // Retenu ici : la mise a déjà quitté l'équipe quand le résultat arrive.
        spinBet = betValue();
        spinPokemon = source == QuoteRequestPayload.SOURCE_POKEMON && partySlot >= 0 && partySlot < party.size()
                ? party.get(partySlot).getHoverName() : null;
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
        markResult();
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

    public void onTwist(io.github.yanney.cobblemongamble.network.TwistPayload payload) {
        twist = payload;
        twistTicks = 80;
        if (payload.bonus()) celebrate();
        else shakeTicks = 10;
    }

    public void onSpinResult(SpinResultPayload payload) {
        result = payload;
        lastWin = null;
        spinTick = 0;
        spinTotal = payload.ticks();
        lastSegment = -1;
        lastSoundTick = -1;
        resultShowTicks = 0;
        unmarked = true;
        // Le Pokémon misé est parti : il faudra en choisir un autre exprès.
        if (source == QuoteRequestPayload.SOURCE_POKEMON) partySlot = -1;
        updateButtons();
    }

    /** Le gain et l'arrêt de la roue arrivent dans un ordre ou dans l'autre : on attend les deux pour ne rien dévoiler avant l'image. */
    private void markResult() {
        if (!unmarked || result == null || spinning() || result.win() && lastWin == null) return;
        unmarked = false;
        if (!result.win()) {
            if (spinPokemon != null) BrollMarks.lost(spinPokemon);
        } else if (spinBet > 0) {
            BrollMarks.won(lastWin.name(), lastWin.value() / spinBet);
        }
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
        if (introTick < INTRO_TICKS) {
            introTick++;
            if (!shortIntro) {
                var sm = minecraft.getSoundManager();
                // « bi-ding » quand le logo arrive, clics de la Poké Ball qui tremble, bip final
                if (introTick == LOGO_END) sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 1.5f, 0.7f));
                if (introTick == LOGO_END + 2) sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 2.0f, 0.7f));
                for (int k = 0; k < 3; k++)
                    if (introTick == BALL_START + 3 + k * 4) sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.2f, 0.6f));
                if (introTick == INTRO_TICKS - DITHER_TICKS) {
                    sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 1.0f, 0.6f));
                    sm.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), 1.5f, 0.5f));
                }
            }
        }
        if (flashTicks > 0) flashTicks--;
        if (flapTicks > 0) flapTicks--;
        if (twistTicks > 0 && --twistTicks == 0) twist = null;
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
                    markResult();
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

    /** Position du curseur (fraction du tour, 0 à 1), avec 4 tours complets et un ralentissement. */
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
        // La roue reste fixe : c'est l'aiguille qui tourne et s'arrête sur le point « pos ».
        float pos = markerPosition(partialTick);
        boolean blink = result != null && !spinning() && result.win() && (resultShowTicks / 4) % 2 == 0;
        int r2out = WHEEL_R * WHEEL_R, r2in = 15 * 15, r2rim = (WHEEL_R - 3) * (WHEEL_R - 3);
        for (int dy = -WHEEL_R; dy <= WHEEL_R; dy++) {
            int runStart = 0, runColor = 0;
            boolean inRun = false;
            for (int dx = -WHEEL_R; dx <= WHEEL_R + 1; dx++) {
                int color = 0;
                int d2 = dx * dx + dy * dy;
                if (dx <= WHEEL_R && d2 <= r2out && d2 >= r2in) {
                    double a = Math.atan2(dy, dx) + Math.PI / 2;
                    float screen = (float) ((a / (Math.PI * 2) + 1) % 1);
                    float frac = screen;
                    float stripe = frac * WHEEL_STRIPES;
                    float inStripe = stripe - (int) stripe;
                    if (d2 > r2rim) {
                        // Liseré doré avec des plots blancs entre les cases
                        boolean peg = inStripe < 0.18f && d2 > (WHEEL_R - 2) * (WHEEL_R - 2);
                        color = peg ? 0xFFFFFFFF : (blink ? 0xFFFFF4B0 : McGui.GOLD);
                    } else if (inStripe < 0.06f) {
                        color = 0xFF101014; // séparation entre deux cases
                    } else {
                        boolean odd = ((int) stripe) % 2 == 1;
                        if (frac < chance) color = odd ? 0xFF2FAE4E : 0xFF4CD46A;
                        else color = odd ? 0xFF9E1820 : 0xFFC8262E;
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

        int seg = (int) (pos * WHEEL_STRIPES);
        if (spinning() && seg != lastSegment) {
            lastSegment = seg;
            flapTicks = 2;
            // Un seul tic par tick client (sinon, à haut FPS, des dizaines de sons par seconde saturent les canaux).
            if (spinTick != lastSoundTick) {
                lastSoundTick = spinTick;
                float pitch = 0.8f + 0.6f * (1f - spinTick / (float) Math.max(1, spinTotal));
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), pitch, 0.4f));
            }
        }
        // Aiguille : flèche rouge qui part du centre et tourne autour de la roue
        double a = pos * Math.PI * 2 - Math.PI / 2;
        double ux = Math.cos(a), uy = Math.sin(a), px = -uy, py = ux;
        if (flapTicks > 0) {
            // petit recul quand elle passe un plot
            double back = -0.08;
            double nx = ux * Math.cos(back) - uy * Math.sin(back), ny = ux * Math.sin(back) + uy * Math.cos(back);
            ux = nx; uy = ny; px = -uy; py = ux;
        }
        for (int pass = 0; pass < 2; pass++) {
            int col = pass == 0 ? 0xFF101014 : McGui.POKE_RED;
            int grow = pass == 0 ? 1 : 0;
            // tige
            for (double r = 12; r <= 15; r += 0.5) {
                int bx = cx + (int) Math.round(ux * r), by = cy + (int) Math.round(uy * r);
                g.fill(bx - 1 - grow, by - 1 - grow, bx + 1 + grow, by + 1 + grow, col);
            }
            // pointe triangulaire, jusque sur l'anneau
            for (double r = 14; r <= WHEEL_R - 1 + grow; r += 0.5) {
                double half = (WHEEL_R - 1 - r) * 0.45 + grow;
                for (double t = -half; t <= half; t += 0.5) {
                    int bx = cx + (int) Math.round(ux * r + px * t), by = cy + (int) Math.round(uy * r + py * t);
                    g.fill(bx, by, bx + 1, by + 1, col);
                }
            }
        }
        // reflet blanc au milieu de la pointe
        for (double r = 16; r <= WHEEL_R - 4; r += 0.5) {
            int bx = cx + (int) Math.round(ux * r), by = cy + (int) Math.round(uy * r);
            g.fill(bx, by, bx + 1, by + 1, 0xFFFF8A80);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (introTick < INTRO_TICKS) {
            renderIntro(g, mouseX, mouseY, partialTick);
            return;
        }
        g.pose().pushPose();
        if (shakeTicks > 0) {
            float amp = shakeTicks / 3f;
            g.pose().translate((Math.random() - 0.5) * amp * 2, (Math.random() - 0.5) * amp * 2, 0);
        }
        renderScreen(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    // ---------------------------------------------------------------- ouverture façon Game Boy

    /** Les 4 verts de l'écran du Game Boy d'origine, du plus clair au plus foncé. */
    private static final int[] LCD = {0xFF9BBC0F, 0xFF8BAC0F, 0xFF306230, 0xFF0F380F};
    private static final int LOGO_END = 16;
    private static final int BALL_START = 18;
    /** Poké Ball 12×12 : 0 vide, 1-3 = nuances LCD. */
    private static final String[] BALL = {
            "....3333....",
            "..33222233..",
            ".3222222223.",
            ".3222222223.",
            "322222222223",
            "333330033333",
            "333330033333",
            "300000000003",
            ".3000000003.",
            ".3000000003.",
            "..33000033..",
            "....3333...."};
    /** Matrice de Bayer 4×4 : ordre d'apparition des blocs pendant le tramage. */
    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    /**
     * Tout est calé sur les ticks (20 par seconde), sans interpolation : les mouvements avancent
     * par crans de pixels, comme sur une vieille console. Un clic passe l'animation.
     */
    private void renderIntro(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x0 = leftPos, y0 = topPos, x1 = leftPos + W, y1 = topPos + H;
        int ditherStart = INTRO_TICKS - DITHER_TICKS;
        if (shortIntro || introTick >= ditherStart) {
            // Tramage : l'interface apparaît bloc par bloc derrière l'écran LCD.
            renderScreen(g, -1000, -1000, partialTick);
            int total = shortIntro ? SHORT_TICKS : DITHER_TICKS;
            int done = introTick - (INTRO_TICKS - total);
            int level = (done + 1) * 16 / total; // blocs déjà révélés (0-16)
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            int bs = 8;
            for (int by = y0, r = 0; by < y1; by += bs, r++) {
                for (int bx = x0, c = 0; bx < x1; bx += bs, c++) {
                    if (BAYER[(r & 3) * 4 + (c & 3)] < level) continue;
                    g.fill(bx, by, Math.min(bx + bs, x1), Math.min(by + bs, y1), LCD[done * 4 / total >= 2 ? 1 : 0]);
                }
            }
            g.pose().popPose();
            return;
        }

        g.fill(0, 0, width, height, 0x90000000);
        // Coque grise du Game Boy autour de l'écran + voyant rouge
        g.fill(x0 - 10, y0 - 10, x1 + 10, y1 + 10, 0xFF8B8B9A);
        g.fill(x0 - 8, y0 - 8, x1 + 8, y1 + 8, 0xFF5A5A6E);
        g.fill(x0 - 7, y0 + 30, x0 - 3, y0 + 34, introTick > 1 ? 0xFFE02020 : 0xFF501010);
        // L'écran s'allume en 4 crans : noir-vert → vert clair
        int[] power = {LCD[3], LCD[2], LCD[1]};
        int bg = introTick < 3 ? power[introTick] : LCD[0];
        g.fill(x0, y0, x1, y1, bg);
        if (introTick < 3) return;

        int cx = x0 + W / 2, cy = y0 + H / 2;
        // Logo qui descend par crans de 6 pixels, puis s'arrête au centre
        String logo = "GAMBLE DEX";
        int scale = 3;
        int lw = font.width(logo) * scale;
        int targetY = cy - 40;
        int steps = Math.min(introTick, LOGO_END) - 3;
        int ly = Math.min(targetY, y0 + 4 + steps * 6);
        g.pose().pushPose();
        g.pose().translate(cx - lw / 2f, ly, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, logo, 0, 0, LCD[3], false);
        g.pose().popPose();
        // Petit © façon console, puis sous-titre
        if (introTick >= LOGO_END) {
            g.drawString(font, "©", cx + lw / 2 + 2, ly, LCD[2], false);
            String sub = "COBBLEMON";
            g.drawString(font, sub, cx - font.width(sub) / 2, ly + 28, LCD[2], false);
        }
        // Poké Ball pixel qui tremble 3 fois, comme pendant une capture
        if (introTick >= BALL_START) {
            int px = 3;
            int bx = cx - 6 * px, by = cy + 20;
            int k = introTick - BALL_START - 3;
            int shake = 0;
            if (k >= 0 && k < 12 && k % 4 < 2) shake = (k / 4) % 2 == 0 ? -2 : 2;
            bx += shake * px;
            for (int r = 0; r < BALL.length; r++) {
                String row = BALL[r];
                for (int c = 0; c < row.length(); c++) {
                    char ch = row.charAt(c);
                    if (ch == '.') continue;
                    int col = ch == '0' ? LCD[0] : LCD[ch - '0'];
                    g.fill(bx + c * px, by + r * px, bx + (c + 1) * px, by + (r + 1) * px, col);
                }
            }
            // Bouton central qui clignote une fois la capture « réussie »
            if (k >= 12 && (introTick / 2) % 2 == 0) {
                g.fill(bx + 5 * px, by + 5 * px, bx + 7 * px, by + 7 * px, LCD[1]);
            }
        }
    }

    // ---------------------------------------------------------------- Pokémon visé en 3D

    private com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget targetModel;
    private String targetModelId;
    private String targetModelFailed;

    /**
     * Le Pokémon visé est affiché en 3D (le vrai modèle Cobblemon, animé) au-dessus de la case Cible,
     * et tourne lentement sur lui-même. Renvoie false si la cible n'est pas un Pokémon.
     */
    private boolean drawTargetModel(GuiGraphics g, int x, int y, int mouseX, int mouseY, float partialTick) {
        if (target == null || target.type() != QuoteRequestPayload.TARGET_POKEMON) return false;
        if (target.id().equals(targetModelFailed)) return false;
        try {
            if (targetModel == null || !target.id().equals(targetModelId)) {
                ResourceLocation id = ResourceLocation.tryParse(target.id());
                var species = id == null ? null : com.cobblemon.mod.common.api.pokemon.PokemonSpecies.INSTANCE.getByIdentifier(id);
                if (species == null) return false;
                var renderable = new com.cobblemon.mod.common.pokemon.RenderablePokemon(species, java.util.Set.of(), ItemStack.EMPTY);
                targetModel = new com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget(
                        x + RIGHT_X + 4, y + SLOT_Y - 6, SIDE_W - 8, 28, renderable, 0.85f, 325f, -4.0, false, false);
                targetModelId = target.id();
            }
            targetModel.setX(x + RIGHT_X + 4);
            targetModel.setY(y + SLOT_Y - 6);
            float time = (minecraft.level == null ? 0 : minecraft.level.getGameTime()) + partialTick;
            targetModel.getRotationVector().y = 325f + time * 2.5f; // un tour toutes les ~7 s
            targetModel.render(g, mouseX, mouseY, partialTick);
            return true;
        } catch (Throwable t) {
            // Modèle introuvable ou API Cobblemon différente : on retombe sur l'icône.
            targetModel = null;
            targetModelFailed = target.id();
            return false;
        }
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
        boolean model3d = result == null && drawTargetModel(g, x, y, mouseX, mouseY, partialTick);
        if (model3d) {
            if (inside(mouseX, mouseY, tx, ty)) hovered = shown;
        } else if (!shown.isEmpty()) {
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

        if (twist != null) drawTwistCard(g, x, y, partialTick);

        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
        else if (tip != null) g.renderComponentTooltip(font, tip, mouseX, mouseY);
        else renderTooltip(g, mouseX, mouseY);
    }

    /** Carte « BONUS ! » (dorée, étoile) ou « MALUS ! » (violette, tête de mort) qui glisse sur la roue. */
    private void drawTwistCard(GuiGraphics g, int x, int y, float partialTick) {
        boolean bonus = twist.bonus();
        int border = bonus ? McGui.GOLD : 0xFFB45CFF;
        int fill = bonus ? 0xF0402A06 : 0xF0240A36;
        Component head = Component.translatable(bonus ? "twist.cobblemongamble.bonus" : "twist.cobblemongamble.malus");
        Component name = Component.translatable("twist.cobblemongamble." + twist.key());
        Component desc = Component.translatable("twist.cobblemongamble." + twist.key() + ".desc");
        int w = Math.max(120, Math.max(font.width(name) * 3 / 2, font.width(desc)) + 16);
        int h = 46;
        float appear = Math.min(1f, (80 - twistTicks + partialTick) / 6f);
        int cx = x + W / 2, cy = y + 49 - (int) ((1 - appear) * 30);
        int x0 = cx - w / 2, y0 = cy - h / 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xFF101014);
        g.fill(x0, y0, x0 + w, y0 + h, border);
        g.fill(x0 + 2, y0 + 2, x0 + w - 2, y0 + h - 2, fill);
        g.drawCenteredString(font, (bonus ? "★ " : "☠ ") + head.getString() + (bonus ? " ★" : " ☠"), cx, y0 + 5, border);
        g.pose().pushPose();
        g.pose().translate(cx, y0 + 17, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.drawCenteredString(font, name, 0, 0, 0xFFFFFFFF);
        g.pose().popPose();
        g.drawCenteredString(font, desc, cx, y0 + 33, 0xFFD0D0D8);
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
        if (introTick < INTRO_TICKS) {
            introTick = INTRO_TICKS; // un clic passe l'animation
            return true;
        }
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
