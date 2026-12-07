package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.game.GameManager;
import io.github.yanney.cobblemongamble.value.SpinManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class GambleNetworking {
    private GambleNetworking() {}

    public static void registerCommon() {
        PayloadTypeRegistry.playC2S().register(QuoteRequestPayload.TYPE, QuoteRequestPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SpinPayload.TYPE, SpinPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(QuotePayload.TYPE, QuotePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(CatalogPayload.TYPE, CatalogPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SpinResultPayload.TYPE, SpinResultPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PartyPayload.TYPE, PartyPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(WinPayload.TYPE, WinPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(OpenSetupPayload.TYPE, OpenSetupPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(StartGamePayload.TYPE, StartGamePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TwistPayload.TYPE, TwistPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(QuoteRequestPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            player.getServer().execute(() -> SpinManager.quote(player, payload));
        });
        ServerPlayNetworking.registerGlobalReceiver(StartGamePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            player.getServer().execute(() -> {
                if (!player.hasPermissions(2)) return;
                if (payload.start()) {
                    payload.options().applyToConfig();
                    GameManager.start(player.getServer(), payload.options().minutes());
                } else {
                    GameManager.stop(player.getServer(), true);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(SpinPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            player.getServer().execute(() -> SpinManager.spin(player, payload.index()));
        });
    }
}
