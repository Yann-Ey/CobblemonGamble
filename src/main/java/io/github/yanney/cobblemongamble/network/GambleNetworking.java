package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.value.SpinManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class GambleNetworking {
    private GambleNetworking() {}

    public static void registerCommon() {
        PayloadTypeRegistry.playC2S().register(RequestTargetsPayload.TYPE, RequestTargetsPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SpinPayload.TYPE, SpinPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TargetsPayload.TYPE, TargetsPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SpinResultPayload.TYPE, SpinResultPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(RequestTargetsPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            player.getServer().execute(() -> SpinManager.requestTargets(player, payload.multiplier()));
        });
        ServerPlayNetworking.registerGlobalReceiver(SpinPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            player.getServer().execute(() -> SpinManager.spin(player, payload.index()));
        });
    }
}
