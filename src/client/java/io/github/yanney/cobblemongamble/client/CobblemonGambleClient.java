package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.CobblemonGamble;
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
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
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
    // J et pas H : Accessories (exigé par Mega Showdown) prend déjà H, et deux raccourcis sur une touche s'annulent.
    static final KeyMapping HUD_KEY = new KeyMapping("key.cobblemongamble.hud", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J, "key.categories.cobblemongamble");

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
                context.client().execute(() -> {
                    Scenes.play(payload);
                    BrollMarks.scene(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(NoticePayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Notices.add(payload);
                    BrollMarks.notice(payload);
                }));

        KeyBindingHelper.registerKeyBinding(HUD_KEY);
        ClientLifecycleEvents.CLIENT_STARTED.register(CobblemonGambleClient::freeBattleKey);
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

    /**
     * Minecraft ne garde qu'un raccourci par touche. Iris (recharger les shaders) et Axiom prennent R, la touche qui lance
     * les Pokémon et les combats de Cobblemon : plus aucun combat ne démarre. On retire les raccourcis d'autres mods restés
     * par défaut sur cette touche ; une touche choisie par le joueur n'est pas modifiée.
     */
    private static void freeBattleKey(Minecraft client) {
        KeyMapping battle = null;
        for (KeyMapping key : client.options.keyMappings) {
            if (key.getName().equals("key.cobblemon.throwpartypokemon")) battle = key;
        }
        if (battle == null || battle.isUnbound()) return;
        boolean changed = false;
        for (KeyMapping key : client.options.keyMappings) {
            if (key == battle || !key.isDefault() || !battle.same(key)) continue;
            key.setKey(InputConstants.UNKNOWN);
            changed = true;
            CobblemonGamble.LOGGER.info("Raccourci {} retiré : il bloquait la touche de combat de Cobblemon", key.getName());
        }
        if (!changed) return;
        KeyMapping.resetMapping();
        client.options.save();
    }
}
