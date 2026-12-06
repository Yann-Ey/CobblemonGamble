package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.StartGamePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Menu de début de partie : durée de la phase de gambling, puis « Lancer ». */
public class SetupScreen extends Screen {
    private final OpenSetupPayload info;
    private int minutes;

    public SetupScreen(OpenSetupPayload info) {
        super(Component.translatable("setup.cobblemongamble.title"));
        this.info = info;
        this.minutes = info.defaultMinutes();
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int y = height / 2 - 20;
        int[] steps = {-10, -1, 1, 10};
        int x = cx - 110;
        for (int step : steps) {
            final int s = step;
            String label = (s > 0 ? "+" : "") + s;
            addRenderableWidget(Button.builder(Component.literal(label), b -> change(s))
                    .bounds(step < 0 ? x : x + 140, y, 36, 20).build());
            x += 40;
        }
        addRenderableWidget(Button.builder(Component.translatable("setup.cobblemongamble.start"), b -> {
            ClientPlayNetworking.send(new StartGamePayload(minutes));
            onClose();
        }).bounds(cx - 100, y + 40, 200, 20).build());
        if (info.running()) {
            addRenderableWidget(Button.builder(Component.translatable("setup.cobblemongamble.stop"), b -> {
                ClientPlayNetworking.send(new StartGamePayload(0));
                onClose();
            }).bounds(cx - 100, y + 64, 200, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(cx - 100, y + (info.running() ? 88 : 64), 200, 20).build());
    }

    private void change(int delta) {
        minutes = Math.max(info.minMinutes(), Math.min(info.maxMinutes(), minutes + delta));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        int y = height / 2 - 20;
        int top = y - 62;
        int bottom = y + (info.running() ? 116 : 92);
        McGui.panel(g, cx - 124, top, 248, bottom - top);
        McGui.pokeHeader(g, cx - 121, top + 3, 242);
        McGui.inset(g, cx - 30, y, 60, 20, McGui.SLOT_DARK);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int cx = width / 2;
        int y = height / 2 - 20;
        g.drawCenteredString(font, title, cx, y - 59, 0xFFFFFFFF);
        g.drawString(font, Component.translatable("setup.cobblemongamble.duration"),
                cx - font.width(Component.translatable("setup.cobblemongamble.duration")) / 2, y - 20, McGui.TEXT, false);
        g.drawCenteredString(font, Component.literal(minutes + " min"), cx, y + 6, McGui.GOLD);
        if (info.running()) {
            int s = info.secondsLeft();
            g.drawCenteredString(font, Component.translatable("setup.cobblemongamble.running",
                    String.format("%d:%02d", s / 60, s % 60)), cx, y - 36, McGui.POKE_RED);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
