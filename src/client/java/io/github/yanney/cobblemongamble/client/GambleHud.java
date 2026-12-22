package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.client.FairGui.Sprite;
import io.github.yanney.cobblemongamble.network.HudPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Ce qui s'affiche par-dessus le jeu pendant une partie, sans panneau : en bas à droite, la happy hour ou l'événement en
 * cours, le temps avant l'arène, puis la tête de chaque joueur et la valeur de son équipe. La touche J cache tout.
 * En jeu, ni bois ni cadre : la fête foraine est réservée aux menus.
 */
final class GambleHud {
    private static final int MAX_ROWS = 4;

    private GambleHud() {}

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        // En combat, l'interface de Cobblemon prend toute la place ; pendant une scène, il n'y a qu'elle.
        if (mc.options.hideGui || mc.player == null || !ClientGameState.hudVisible || Scenes.playing()
                || ClientGameState.inBattle()) return;
        // Derrière le Gamble Dex, une notification passerait inaperçue : elle attend qu'il soit fermé.
        if (!(mc.screen instanceof GambleScreen)) Notices.render(g, mc.font);
        if (ClientGameState.hud != null) renderGame(g, mc, ClientGameState.hud, mc.options.keyPlayerList.isDown());
    }

    /** Le premier du classement est en haut ; Tab ajoute le nom de l'événement en cours. */
    private static void renderGame(GuiGraphics g, Minecraft mc, HudPayload hud, boolean details) {
        Font font = mc.font;
        String me = mc.player.getGameProfile().getName();
        List<HudPayload.Row> rows = hud.rows().stream()
                .sorted(Comparator.comparingInt(HudPayload.Row::value).reversed()).limit(MAX_ROWS).toList();
        int w = 0;
        for (HudPayload.Row r : rows) w = Math.max(w, font.width(value(r.value())));
        int right = g.guiWidth() - 6, x = right - w, y = g.guiHeight() - 4 - 13 * rows.size();
        for (int i = 0; i < rows.size(); i++) {
            HudPayload.Row r = rows.get(i);
            FairGui.text(g, font, value(r.value()), x, y + i * 13 + 2, r.name().equals(me) ? FairGui.YELLOW : FairGui.CREAM);
            FairGui.face(g, r.name(), x - 14, y + i * 13, 1);
        }
        String time = HudPayload.clock(hud.secondsLeft());
        FairGui.text(g, font, time, right - font.width(time), y - 11, hud.secondsLeft() <= 60 ? FairGui.RED : FairGui.CREAM);
        y -= 24;
        if (hud.happySeconds() > 0) {
            running(g, font, Sprite.STAR, details ? I18n.get("hud.cobblemongamble.happy_hour") : "", hud.happySeconds(), right, y);
            y -= 13;
        }
        if (!hud.event().isEmpty()) {
            running(g, font, Sprite.COIN, details ? I18n.get("event.cobblemongamble." + hud.event()) : "", hud.eventSeconds(), right, y);
        }
    }

    private static void running(GuiGraphics g, Font font, Sprite icon, String name, int seconds, int right, int y) {
        String text = (name.isEmpty() ? "" : name + " ") + HudPayload.clock(seconds);
        int x = right - font.width(text);
        FairGui.text(g, font, text, x, y, FairGui.YELLOW);
        FairGui.sprite(g, icon, x - 12, y - 1);
    }

    /** Valeur courte : « 850 », puis « 12,4k ». */
    static String value(int v) {
        if (v < 1000) return String.valueOf(v);
        Locale locale = Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
        return v < 100000 ? String.format(locale, "%.1fk", v / 1000f) : v / 1000 + "k";
    }
}
