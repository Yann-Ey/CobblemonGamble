package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Serveur → client : un bonus ou un malus vient de tomber (key = nom du twist, ex : "jackpot"). */
public record TwistPayload(boolean bonus, String key) implements CustomPacketPayload {
    public static final Type<TwistPayload> TYPE = new Type<>(CobblemonGamble.id("twist"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TwistPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TwistPayload::bonus,
            ByteBufCodecs.STRING_UTF8, TwistPayload::key,
            TwistPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
