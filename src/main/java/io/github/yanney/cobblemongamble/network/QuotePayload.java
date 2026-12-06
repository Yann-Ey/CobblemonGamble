package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** Serveur → client : valeur de la mise, valeur de la cible et chance réelle (calculée par le serveur). */
public record QuotePayload(int seq, boolean valid, double betValue, double targetValue, float chance, ItemStack display)
        implements CustomPacketPayload {
    public static final Type<QuotePayload> TYPE = new Type<>(CobblemonGamble.id("quote"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuotePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, QuotePayload::seq,
            ByteBufCodecs.BOOL, QuotePayload::valid,
            ByteBufCodecs.DOUBLE, QuotePayload::betValue,
            ByteBufCodecs.DOUBLE, QuotePayload::targetValue,
            ByteBufCodecs.FLOAT, QuotePayload::chance,
            ItemStack.OPTIONAL_STREAM_CODEC, QuotePayload::display,
            QuotePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
