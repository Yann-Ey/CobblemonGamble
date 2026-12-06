package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → serveur : « je lance la roue » sur la proposition n° index (seq du QuotePayload). */
public record SpinPayload(int index) implements CustomPacketPayload {
    public static final Type<SpinPayload> TYPE = new Type<>(CobblemonGamble.id("spin"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpinPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpinPayload::index,
            SpinPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
