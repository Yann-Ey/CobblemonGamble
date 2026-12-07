package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → serveur : lancer la partie avec ces réglages (start = true) ou l'arrêter (start = false). */
public record StartGamePayload(boolean start, GameOptions options) implements CustomPacketPayload {
    public static final Type<StartGamePayload> TYPE = new Type<>(CobblemonGamble.id("start_game"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StartGamePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, StartGamePayload::start,
            GameOptions.CODEC, StartGamePayload::options,
            StartGamePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
