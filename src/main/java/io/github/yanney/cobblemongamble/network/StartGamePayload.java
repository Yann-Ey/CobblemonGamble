package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → serveur : lancer la partie (minutes > 0) ou l'arrêter (minutes = 0). */
public record StartGamePayload(int minutes) implements CustomPacketPayload {
    public static final Type<StartGamePayload> TYPE = new Type<>(CobblemonGamble.id("start_game"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StartGamePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StartGamePayload::minutes,
            StartGamePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
