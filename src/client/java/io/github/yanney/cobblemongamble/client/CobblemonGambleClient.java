package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.menu.ModMenus;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.CatalogPayload;
import io.github.yanney.cobblemongamble.network.QuotePayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.yanney.cobblemongamble.network.HudPayload;
import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import org.lwjgl.glfw.GLFW;

public class CobblemonGambleClient implements ClientModInitializer {
    static final KeyMapping HUD_KEY = new KeyMapping("key.cobblemongamble.hud", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H, "key.categories.cobblemongamble");

    @Override
    public void onInitializeClient() {
        MenuScreens.register(ModMenus.GAMBLE, GambleScreen::new);
        // La grande animation d'ouverture du Dex rejoue une fois à chaque entrée dans un monde.
        ClientPlayConnectionEvents.JOIN.register((h, sender, client) -> GambleScreen.resetIntro());

        ClientPlayNetworking.registerGlobalReceiver(QuotePayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onQuote(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(CatalogPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    ClientCatalog.load(payload);
                    if (context.client().screen instanceof GambleScreen screen) screen.onCatalog();
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenSetupPayload.TYPE, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new SetupScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(PartyPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onParty(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(WinPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onWin(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(io.github.yanney.cobblemongamble.network.TwistPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onTwist(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(SpinResultPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onSpinResult(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientGameState.onHud(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ScenePayload.TYPE, (payload, context) ->
                context.client().execute(() -> Scenes.play(payload)));
        ClientPlayNetworking.registerGlobalReceiver(NoticePayload.TYPE, (payload, context) ->
                context.client().execute(() -> Notices.add(payload)));

        KeyBindingHelper.registerKeyBinding(HUD_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (HUD_KEY.consumeClick()) ClientGameState.toggleHud();
        });
        HudRenderCallback.EVENT.register(GambleHud::render);
        HudRenderCallback.EVENT.register((g, delta) -> {
            if (!(Minecraft.getInstance().screen instanceof GambleScreen)) Scenes.render(g, delta);
        });
        // On passe la partie dans le Gamble Dex : les annonces se dessinent par-dessus lui, pas derrière.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof GambleScreen) {
                ScreenEvents.afterRender(screen).register((s, g, mouseX, mouseY, partial) -> {
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 500);
                    Scenes.render(g, client.getTimer());
                    g.pose().popPose();
                });
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientGameState.disconnect());
    }
}
