package io.github.yanney.cobblemongamble.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Bouton en relief façon Pokédex : couleur au choix, s'éclaircit au survol, s'enfonce sous la souris. */
public class PokeButton extends Button {
    public static final int DARK = 0xFF3C3C44;
    public static final int GREEN = 0xFF2FAE4E;
    public static final int GOLD = 0xFFE0A419;
    public static final int WHITE = 0xFFE8E8EE;

    private int color;
    private boolean selected;

    public PokeButton(int x, int y, int w, int h, Component message, OnPress onPress, int color) {
        super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
        this.color = color;
    }

    public void setColor(int color) {
        this.color = color;
    }

    /** Onglet actif : bouton blanc, texte rouge. */
    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    private static int shade(int c, float f) {
        int r = Math.min(255, (int) (((c >> 16) & 0xFF) * f));
        int g = Math.min(255, (int) (((c >> 8) & 0xFF) * f));
        int b = Math.min(255, (int) ((c & 0xFF) * f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        int base = selected ? WHITE : color;
        if (!active && !selected) base = shade(base, 0.55f);
        else if (isHoveredOrFocused() && !selected) base = shade(base, 1.25f);
        boolean pressed = active && isHovered() && Minecraft.getInstance().mouseHandler.isLeftPressed();
        g.fill(x, y, x + w, y + h, 0xFF101014);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, base);
        int light = shade(base, 1.35f), dark = shade(base, 0.6f);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, pressed ? dark : light);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, pressed ? dark : light);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, pressed ? light : dark);
        g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, pressed ? light : dark);
        int text = selected ? 0xFFD6262E : (active ? 0xFFFFFFFF : 0xFFA0A0A0);
        var font = Minecraft.getInstance().font;
        int off = pressed ? 1 : 0;
        g.drawString(font, getMessage(), x + (w - font.width(getMessage())) / 2 + off, y + (h - 8) / 2 + off, text, !selected);
    }
}
