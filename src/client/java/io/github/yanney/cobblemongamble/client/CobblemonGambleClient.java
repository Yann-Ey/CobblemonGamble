package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.menu.ModMenus;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.CatalogPayload;
import io.github.yanney.cobblemongamble.network.QuotePayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.MenuScreens;

public class CobblemonGambleClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MenuScreens.register(ModMenus.GAMBLE, GambleScreen::new);
        // La grande animation d'ouverture du Dex rejoue une fois à chaque entrée dans un monde.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((h, sender, client) -> GambleScreen.resetIntro());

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
    }
}
