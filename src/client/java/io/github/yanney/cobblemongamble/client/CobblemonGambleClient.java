package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.menu.ModMenus;
import io.github.yanney.cobblemongamble.network.OpenSetupPayload;
import io.github.yanney.cobblemongamble.network.PartyPayload;
import io.github.yanney.cobblemongamble.network.SpinResultPayload;
import io.github.yanney.cobblemongamble.network.TargetsPayload;
import io.github.yanney.cobblemongamble.network.WinPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.MenuScreens;

public class CobblemonGambleClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MenuScreens.register(ModMenus.GAMBLE, GambleScreen::new);

        ClientPlayNetworking.registerGlobalReceiver(TargetsPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onTargets(payload);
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
        ClientPlayNetworking.registerGlobalReceiver(SpinResultPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof GambleScreen screen) screen.onSpinResult(payload);
                }));
    }
}
